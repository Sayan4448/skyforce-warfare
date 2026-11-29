package com.craftostudio.skyforce.orbital;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.util.FarEffects;
import immersive_aircraft.cobalt.network.NetworkHandler;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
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
 * Orbital strike: charge rings -> beam -> dome -> fade (timings in {@link OrbitalTimeline}, per power level 1-5).
 * The server owns damage, block destruction and sounds. Visuals do NOT depend on entity tracking (V4): every
 * {@link #VISUAL_SYNC_TICKS} ticks the strike sends its state ({@link OrbitalVisualMessage}) to every player of the level
 * within {@link #VISUAL_RANGE} blocks, and clients draw it from that (orbital.client.OrbitalVisuals). Far players also get
 * fixed-range copies of the strike sounds.
 */
public class OrbitalStrikeEntity extends Entity {
    public static final double VISUAL_RANGE = 512.0;
    /** Server ticks between two visual messages (clients pace their local clock on it, orbital.client.OrbitalVisual). */
    public static final int VISUAL_SYNC_TICKS = 10;
    /** V5: up to 128 so SkyConfig.EXPLOSION_SCALE can grow the dome past the config's 64 (clients clamp the same). */
    public static final int MIN_RADIUS = 4, MAX_RADIUS = 128;

    /** Ticks since spawn (server). */
    private int age;
    private float radius = 22f;
    private int power = OrbitalTimeline.MAX_LEVEL;
    /** Only a player UUID, resolved through the player list each tick: no online owner means fail closed. */
    @Nullable private UUID ownerId;
    /** Player who gets the cinematic cue with the first visual message (remote shots only). Not saved. */
    @Nullable private UUID cinematicFor;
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

    /** Spawns a full-power strike at {@code pos} (server side; orbital beacon). The radius comes from the server config. */
    public static OrbitalStrikeEntity spawn(ServerLevel level, Vec3 pos, @Nullable Entity owner) {
        return spawn(level, pos, owner, OrbitalTimeline.MAX_LEVEL, false);
    }

    /**
     * Spawns a strike of power {@code power} (1-5): radius = config radius x power / 5, longer beam and dome and more
     * damage with power. {@code cinematic}: the owner (a player) gets the cinematic cue.
     */
    public static OrbitalStrikeEntity spawn(ServerLevel level, Vec3 pos, @Nullable Entity owner, int power, boolean cinematic) {
        OrbitalStrikeEntity strike = new OrbitalStrikeEntity(SkyEntities.ORBITAL_STRIKE.get(), level);
        strike.setPos(pos.x, pos.y, pos.z);
        strike.power = OrbitalTimeline.clampLevel(power);
        strike.setRadius(SkyConfig.scaled(OrbitalTimeline.radiusFor(strike.power, SkyConfig.ORBITAL_RADIUS.get()))); // V5: explosionScale
        if (owner != null) {
            strike.ownerId = owner.getUUID();
            if (cinematic && owner instanceof Player) strike.cinematicFor = owner.getUUID();
        }
        level.addFreshEntity(strike);
        return strike;
    }

    @Override
    protected void defineSynchedData() {
        // Nothing synced through the entity: clients get OrbitalVisualMessage instead (works beyond tracking range).
    }

    public float getRadius() {
        return radius;
    }

    public int getPower() {
        return power;
    }

    public OrbitalTimeline timeline() {
        return OrbitalTimeline.of(power);
    }

    private void setRadius(float radius) {
        this.radius = (float) Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, radius));
    }

    public int getAge() {
        return age;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return; // drawn from OrbitalVisualMessage, not from this entity
        ServerLevel level = (ServerLevel) level();
        OrbitalTimeline t = timeline();
        Vec3 c = position();
        ServerPlayer owner = getOwner(level);

        if (age == 0) sound(level, SkySounds.ORBITAL_CHARGE.get(), SkySounds.ORBITAL_CHARGE.getId(), c.add(0, 20, 0), 8f, 1f);
        if (age == OrbitalTimeline.CHARGE_END) sound(level, SkySounds.ORBITAL_BEAM.get(), SkySounds.ORBITAL_BEAM.getId(), c, 10f, 1f);
        if (age == t.beamEnd) {
            sound(level, SkySounds.ORBITAL_DOME.get(), SkySounds.ORBITAL_DOME.getId(), c, 16f, 1f);
            sound(level, SoundEvents.GENERIC_EXPLODE, SoundEvents.GENERIC_EXPLODE.getLocation(), c, 8f, 0.5f);
        }

        // One gate for entities and blocks, decided when the beam lands, before any damage (null: nothing is hurt or broken).
        Explosion blast = armedExplosion(level, owner);
        if (blast != null) {
            if (age < t.beamEnd && (age - OrbitalTimeline.BEAM_LAND) % 5 == 0) {
                damageBeam(level, blast, c, owner);
            }
            if (age >= t.beamEnd && age <= t.domeEnd + 4) {
                // +1: the front a client sees at the end of this tick
                damageDome(level, blast, c, t.domeRadius(age + 1, radius) + 0.5f, owner);
            }
            breakBlocks(level, t.breakFront(age, radius), (int) Math.ceil(radius), owner);
        }

        if (age <= t.fadeEnd && age % VISUAL_SYNC_TICKS == 0) broadcastVisual(level, 0);

        age++;
        if ((age >= t.fadeEnd && breakDone) || age > t.maxAge(radius, SkyConfig.ORBITAL_MAX_BLOCKS_PER_TICK.get())) discard();
    }

    /** Sends the visual state to every player of the level within VISUAL_RANGE (the cinematic cue only on the first send). */
    private void broadcastVisual(ServerLevel level, int extraFlags) {
        double r2 = VISUAL_RANGE * VISUAL_RANGE;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(getX(), getY(), getZ()) > r2) continue;
            int flags = extraFlags;
            if (age == 0 && cinematicFor != null && cinematicFor.equals(player.getUUID())) flags |= OrbitalVisualMessage.SHOOTER;
            NetworkHandler.sendToPlayer(new OrbitalVisualMessage(getId(), getX(), getY(), getZ(), radius, power, age, flags), player);
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        // Killed early (commands...): clients drop the visual now instead of playing it out. Unloaded: it resumes later.
        if (!level().isClientSide && reason.shouldDestroy() && age < timeline().fadeEnd) {
            broadcastVisual((ServerLevel) level(), OrbitalVisualMessage.END);
        }
        super.remove(reason);
    }

    /**
     * Normal broadcast (16 x volume blocks), plus a fixed-range copy for players up to VISUAL_RANGE: it fades linearly
     * over volume x 16 blocks on the client (sounds.json has no attenuation_distance for these), hence VISUAL_RANGE / 16.
     */
    private static void sound(ServerLevel level, SoundEvent sound, ResourceLocation id, Vec3 at, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, volume, pitch);
        double near = 16.0 * volume;
        if (near < VISUAL_RANGE) {
            FarEffects.sound(level, FarEffects.fixedRange(id, (float) VISUAL_RANGE), SoundSource.BLOCKS, at.x, at.y, at.z,
                    (float) (VISUAL_RANGE / 16.0), pitch, near, VISUAL_RANGE);
        }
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
        float damage = OrbitalTimeline.beamDamage(power);
        for (Entity e : targets) {
            DamageSource source = sourceFor(e, owner);
            if (source == null) continue;
            boolean living = e instanceof LivingEntity;
            if (living) e.invulnerableTime = 0; // 5-tick pulses: the 10-tick hurt cooldown would drop every other one
            e.hurt(source, damage);
            if (living) e.setSecondsOnFire(2 + power);
        }
    }

    /** Hurts everything touching the dome (level 5 kills; IA vehicles break through their own hurt(), with drops per IA config). */
    private void damageDome(ServerLevel level, Explosion blast, Vec3 c, float r, @Nullable ServerPlayer owner) {
        List<Entity> targets = level.getEntities(this, new AABB(c, c).inflate(r),
                e -> isTarget(e) && distSqToBox(c, e.getBoundingBox()) <= r * r);
        if (!detonate(level, blast, targets, 2 * r)) return;
        float damage = OrbitalTimeline.domeDamage(power);
        for (Entity e : targets) {
            DamageSource source = sourceFor(e, owner);
            if (source != null) e.hurt(source, damage);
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
        if (breaker.shell >= shells) {
            breakDone = true;
            com.craftostudio.skyforce.bombs.Collapse.watch(level, center, shells, shells + 2, Math.min(48, shells + 8), owner.getUUID());
        }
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
    protected void readAdditionalSaveData(CompoundTag tag) {
        age = Math.max(0, tag.getInt("Age"));
        power = tag.contains("Power") ? OrbitalTimeline.clampLevel(tag.getInt("Power")) : OrbitalTimeline.MAX_LEVEL;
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
        tag.putInt("Power", power);
        tag.putFloat("Radius", getRadius());
        if (ownerId != null) tag.putUUID("Owner", ownerId);
        tag.putInt("BreakShell", breaker.shell);
        tag.putInt("BreakColumn", breaker.column);
        tag.putBoolean("BreakDone", breakDone);
        tag.putBoolean("Disarmed", disarmed);
    }
}
