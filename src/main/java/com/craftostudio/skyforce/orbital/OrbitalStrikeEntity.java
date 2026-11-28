package com.craftostudio.skyforce.orbital;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Clearable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.level.BlockEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Orbital strike: charge rings -> beam -> dome -> fade (timings in {@link OrbitalTimeline}).
 * The server owns damage, block destruction and sounds; clients only receive the age and radius
 * and draw everything from them (renderer and particles live in orbital.client).
 */
public class OrbitalStrikeEntity extends Entity {
    private static final EntityDataAccessor<Integer> DATA_AGE = SynchedEntityData.defineId(OrbitalStrikeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_RADIUS = SynchedEntityData.defineId(OrbitalStrikeEntity.class, EntityDataSerializers.FLOAT);
    private static final float BEAM_DAMAGE = 20f;
    private static final float DOME_DAMAGE = 100_000f;
    private static final int MIN_RADIUS = 4, MAX_RADIUS = 64;

    /** Ticks since spawn. Authoritative on the server; on clients a local counter re-synced from DATA_AGE. */
    private int age;
    /** Client: tickCount of the last DATA_AGE update (the server sends one every tick while the strike ticks). */
    private int lastSyncTick;
    /** Only a player UUID, resolved through the player list each tick: no online owner means fail closed. */
    @Nullable private UUID ownerId;
    private final SphereShellCursor breaker = new SphereShellCursor();
    private boolean breakDone;
    /**
     * The strike explosion, built once protection mods accepted it at beam landing; every damage pass reuses it for the
     * Detonate hook. Not saved: asked again after a reload.
     */
    @Nullable private Explosion explosion;
    /** Vetoed by a protection mod, or the owner was gone after the beam landed: no entity damage, no block work. Saved. */
    private boolean disarmed;

    public OrbitalStrikeEntity(EntityType<? extends OrbitalStrikeEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    /** Spawns a strike at {@code pos} (server side). The radius comes from the server config. */
    public static OrbitalStrikeEntity spawn(ServerLevel level, Vec3 pos, @Nullable Entity owner) {
        OrbitalStrikeEntity strike = new OrbitalStrikeEntity(SkyEntities.ORBITAL_STRIKE.get(), level);
        strike.setPos(pos.x, pos.y, pos.z);
        strike.setRadius(SkyConfig.ORBITAL_RADIUS.get());
        if (owner != null) strike.ownerId = owner.getUUID();
        level.addFreshEntity(strike);
        return strike;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(DATA_AGE, 0);
        entityData.define(DATA_RADIUS, 22f);
    }

    public float getRadius() {
        return entityData.get(DATA_RADIUS);
    }

    private void setRadius(float radius) {
        entityData.set(DATA_RADIUS, (float) Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, radius)));
    }

    /** Smooth age for rendering ({@code partialTick} in 0..1). */
    public float getRenderAge(float partialTick) {
        return age + partialTick;
    }

    public int getAge() {
        return age;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_AGE.equals(key) && level().isClientSide) {
            lastSyncTick = tickCount;
            // Keep the local counter (smooth) unless it drifted, e.g. when this client started tracking mid-strike.
            if (Math.abs(entityData.get(DATA_AGE) - age) > 2) age = entityData.get(DATA_AGE);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            // No update for a few ticks: the server stopped ticking the strike (outside the simulation distance), so freeze.
            if (tickCount - lastSyncTick <= 3) age++;
            return;
        }
        ServerLevel level = (ServerLevel) level();
        Vec3 c = position();
        float radius = getRadius();
        ServerPlayer owner = getOwner(level);

        if (age == 0) sound(level, SkySounds.ORBITAL_CHARGE.get(), c.add(0, 20, 0), 8f, 1f);
        if (age == OrbitalTimeline.CHARGE_END) sound(level, SkySounds.ORBITAL_BEAM.get(), c, 10f, 1f);
        if (age == OrbitalTimeline.BEAM_END) {
            sound(level, SkySounds.ORBITAL_DOME.get(), c, 16f, 1f);
            sound(level, SoundEvents.GENERIC_EXPLODE, c, 8f, 0.5f);
        }

        // One gate for entities and blocks, decided when the beam lands, before any damage (null: nothing is hurt or broken).
        Explosion blast = armedExplosion(level, owner);
        if (blast != null) {
            if (age < OrbitalTimeline.BEAM_END && (age - OrbitalTimeline.BEAM_LAND) % 5 == 0) {
                damageBeam(level, blast, c, owner);
            }
            if (age >= OrbitalTimeline.BEAM_END && age <= OrbitalTimeline.DOME_END + 4) {
                // +1: the front a client sees at the end of this tick
                damageDome(level, blast, c, OrbitalTimeline.domeRadius(age + 1, radius) + 0.5f, owner);
            }
            breakBlocks(level, OrbitalTimeline.breakFront(age, radius), (int) Math.ceil(radius), owner);
        }

        age++;
        entityData.set(DATA_AGE, age);
        if ((age >= OrbitalTimeline.FADE_END && breakDone)
                || age > OrbitalTimeline.maxAge(radius, SkyConfig.ORBITAL_MAX_BLOCKS_PER_TICK.get())) discard();
    }

    private static void sound(ServerLevel level, SoundEvent sound, Vec3 at, float volume, float pitch) {
        // volume > 1 widens the broadcast range (16 * volume blocks)
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, volume, pitch);
    }

    /** Online owner, or null (offline, unknown, not a player): the strike then fails closed. */
    @Nullable
    private ServerPlayer getOwner(ServerLevel level) {
        return ownerId == null ? null : level.getServer().getPlayerList().getPlayer(ownerId);
    }

    /**
     * The strike explosion once it may act, else null. From beam landing on, the owner must be online and protection
     * mods get one explosion-start veto for the whole strike (entities and blocks alike). Fails closed for good: a
     * veto or a missing owner disarms the strike, like the block work always did.
     */
    @Nullable
    private Explosion armedExplosion(ServerLevel level, @Nullable ServerPlayer owner) {
        if (disarmed || age < OrbitalTimeline.BEAM_LAND) return null;
        if (owner == null) return disarm();
        if (explosion == null) {
            Vec3 c = position();
            // KEEP when the config disables block breaking, so mods that only guard terrain can still allow the damage.
            Explosion.BlockInteraction blocks = SkyConfig.ORBITAL_BREAK_BLOCKS.get()
                    ? Explosion.BlockInteraction.DESTROY : Explosion.BlockInteraction.KEEP;
            Explosion candidate = new Explosion(level, this, c.x, c.y, c.z, getRadius(), false, blocks);
            if (ForgeEventFactory.onExplosionStart(level, candidate)) return disarm();
            explosion = candidate;
        }
        return explosion;
    }

    @Nullable
    private Explosion disarm() {
        disarmed = true;
        breakDone = true; // no crater, and the entity leaves once the visuals have faded
        explosion = null;
        return null;
    }

    /**
     * Lets protection mods drop protected entities from {@code targets} (vanilla's Detonate hook, the list is edited in
     * place); false when nothing is left. Skipped when empty: dome passes run every tick.
     */
    private static boolean detonate(ServerLevel level, Explosion blast, List<Entity> targets, double diameter) {
        if (targets.isEmpty()) return false;
        ForgeEventFactory.onExplosionDetonate(level, blast, targets, diameter);
        return !targets.isEmpty();
    }

    /** Damage source for {@code target}, or null to spare it (PvP rules, unknown owner). */
    @Nullable
    private DamageSource sourceFor(Entity target, @Nullable ServerPlayer owner) {
        if (target instanceof Player player) {
            if (owner == null) return null; // fail closed: an unknown owner never hurts players
            if (player == owner) return damageSources().explosion(this, null); // own risk; a player causer would hit vanilla's PvP check
            // ServerPlayer.canHarmPlayer also requires server PvP (javap: isPvpAllowed() first)
            return owner.canHarmPlayer(player) ? damageSources().explosion(this, owner) : null;
        }
        // IA discards a vehicle hit by a creative player, with no destruction and no drop (VehicleEntity.hurt)
        boolean creativeOnVehicle = target instanceof VehicleEntity && owner != null && owner.getAbilities().instabuild;
        return damageSources().explosion(this, creativeOnVehicle ? null : owner);
    }

    /** Heavy periodic damage inside the vertical beam column, up to the sky (catches aircraft too). */
    private void damageBeam(ServerLevel level, Explosion blast, Vec3 c, @Nullable ServerPlayer owner) {
        float r = OrbitalTimeline.BEAM_RADIUS;
        AABB box = new AABB(c.x - r, c.y - 4, c.z - r, c.x + r, c.y + OrbitalTimeline.BEAM_TOP, c.z + r);
        List<Entity> targets = level.getEntities(this, box, e -> {
            double dx = e.getX() - c.x, dz = e.getZ() - c.z, rr = r + e.getBbWidth() / 2;
            return isTarget(e) && dx * dx + dz * dz <= rr * rr;
        });
        if (!detonate(level, blast, targets, 2 * r)) return;
        for (Entity e : targets) {
            DamageSource source = sourceFor(e, owner);
            if (source == null) continue;
            boolean living = e instanceof LivingEntity;
            if (living) e.invulnerableTime = 0; // 5-tick pulses: the 10-tick hurt cooldown would drop every other one
            e.hurt(source, BEAM_DAMAGE);
            if (living) e.setSecondsOnFire(6);
        }
    }

    /** Kills everything touching the dome (IA vehicles break through their own hurt(), with drops per IA config). */
    private void damageDome(ServerLevel level, Explosion blast, Vec3 c, float r, @Nullable ServerPlayer owner) {
        List<Entity> targets = level.getEntities(this, new AABB(c, c).inflate(r),
                e -> isTarget(e) && distSqToBox(c, e.getBoundingBox()) <= r * r);
        if (!detonate(level, blast, targets, 2 * r)) return;
        for (Entity e : targets) {
            DamageSource source = sourceFor(e, owner);
            if (source != null) e.hurt(source, DOME_DAMAGE);
        }
    }

    /** Dropped items and XP survive, so loot of killed players and mobs can be recovered. Creative/spectator players are skipped as vanilla does. */
    private static boolean isTarget(Entity e) {
        return e.isAlive() && !(e instanceof OrbitalStrikeEntity) && !(e instanceof ItemEntity) && !(e instanceof ExperienceOrb)
                && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(e);
    }

    private static double distSqToBox(Vec3 p, AABB b) {
        double dx = Math.max(Math.max(b.minX - p.x, 0), p.x - b.maxX);
        double dy = Math.max(Math.max(b.minY - p.y, 0), p.y - b.maxY);
        double dz = Math.max(Math.max(b.minZ - p.z, 0), p.z - b.maxZ);
        return dx * dx + dy * dy + dz * dz;
    }

    /** Destroys blocks shell by shell from the centre, never past {@code front}, within the per-tick budget. */
    private void breakBlocks(ServerLevel level, float front, int shells, @Nullable ServerPlayer owner) {
        if (breakDone || front < 0) return;
        // Fail closed: no online owner, no block damage. The strike-wide protection veto already ran in armedExplosion.
        Vec3 c = position();
        if (!SkyConfig.ORBITAL_BREAK_BLOCKS.get() || owner == null) {
            breakDone = true;
            return;
        }
        int maxShell = Math.min(shells, (int) Math.ceil(front));
        BlockPos center = BlockPos.containing(c);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        FakePlayer fake = FakePlayerFactory.get(level, owner.getGameProfile()); // once per tick, not per block
        BlockState air = Blocks.AIR.defaultBlockState();
        breaker.advance(maxShell, SkyConfig.ORBITAL_MAX_BLOCKS_PER_TICK.get(), (dx, dy, dz, shell) -> {
            pos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
            if (!level.isLoaded(pos)) return; // also false outside the build height; never force-load chunks
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.getDestroySpeed(level, pos) < 0) return; // unbreakable: bedrock, barriers...
            if (!level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(owner, pos)) return;
            // Claim and protection mods veto per block through the owner's fake player (cheap checks above run first).
            if (MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos.immutable(), state, fake))) return;
            if (state.hasBlockEntity()) Clearable.tryClear(level.getBlockEntity(pos)); // no container drops: no dupes
            // Inner shells skip neighbour updates (their neighbours vanish too); the rim updates normally so fluids flow and sand falls.
            int flags = shell >= shells - 2 ? Block.UPDATE_ALL : Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
            level.setBlock(pos, air, flags);
        });
        if (breaker.shell >= shells) breakDone = true;
    }

    // ---- entity plumbing ---------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean ignoreExplosion() {
        return true;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean canChangeDimensions() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distanceSq) {
        return true; // the beam is 150 blocks tall: visible as long as the entity is tracked
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        age = Math.max(0, tag.getInt("Age"));
        entityData.set(DATA_AGE, age);
        setRadius(tag.contains("Radius") ? tag.getFloat("Radius") : 22f);
        ownerId = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        breaker.shell = Math.max(0, tag.getInt("BreakShell"));
        breaker.column = Math.max(0, tag.getInt("BreakColumn"));
        breakDone = tag.getBoolean("BreakDone");
        disarmed = tag.getBoolean("Disarmed");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("Age", age);
        tag.putFloat("Radius", getRadius());
        if (ownerId != null) tag.putUUID("Owner", ownerId);
        tag.putInt("BreakShell", breaker.shell);
        tag.putInt("BreakColumn", breaker.column);
        tag.putBoolean("BreakDone", breakDone);
        tag.putBoolean("Disarmed", disarmed);
    }
}
