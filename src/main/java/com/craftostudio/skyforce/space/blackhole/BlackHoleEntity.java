package com.craftostudio.skyforce.space.blackhole;

import com.craftostudio.skyforce.bombs.BlockBudget;
import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceEntity;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.craftostudio.skyforce.util.FarEffects;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Black hole opened above the target: black core, spinning accretion disk, photon ring, lensing halo (drawn by the
 * client from {@link SpaceVisualMessage#BLACK_HOLE}, see {@code space.blackhole.client.BlackHoleVisuals}).
 * <p>Timeline (ticks, {@code t} = 0 on the first tick):
 * <ol>
 * <li>0 - {@link #OPEN_TICKS}: the hole opens (sound {@code black_hole_open});</li>
 * <li>{@link #OPEN_TICKS}/2 - {@link #collapseAt()}: it pulls creatures and unmanned vehicles toward the core and crushes
 * those that reach it; loose blocks (dirt, sand, leaves, plants, wood... no block entities, no fluids) are torn from the
 * surface and swallowed (display-only falling blocks that never land nor drop); the core and the pull radius grow;</li>
 * <li>the last {@link #UNSTABLE_TICKS} before the collapse: unstable (electric arcs on the client);</li>
 * <li>{@link #collapseAt()}: the core shrinks for {@link #SHRINK_TICKS}, then implodes: {@link SpaceBlast} on the target
 * (void style, sound {@code black_hole_collapse}), crater and shockwave.</li>
 * </ol>
 * Pull duration = {@link #pullTicks(int)}; pull radius = the remote's blast radius (power and EXPLOSION_SCALE included).
 * Same rules as {@code bombs.SingularityBehavior}, on the shared {@link SpaceBlast} helpers: one protection veto for the
 * pull ({@link SpaceBlast#veto}), Detonate hook before each pass ({@link SpaceBlast#targets}), PvP
 * ({@link SpaceBlast#mayAffect}), blocks through {@link BlockBudget} and {@link SpaceBlast#mayEdit} (BreakEvent with
 * the owner's fake player). No online owner or vetoed = nothing is pulled, hurt nor torn (the collapse is then cosmetic).
 */
public class BlackHoleEntity extends SpaceEntity {
    public static final int OPEN_TICKS = 30, UNSTABLE_TICKS = 40, SHRINK_TICKS = 8, AFTER_TICKS = 45;
    /** Server ticks between two far-visual messages. */
    public static final int SYNC_TICKS = 5;
    /** Pull starts while it opens. */
    public static final int PULL_START = OPEN_TICKS / 2;
    private static final int MAX_PULLED_PER_TICK = 64;
    private static final float LOOSE_HARDNESS = 2.0f;
    /** Crushing damage at power 5 (every 10 ticks at the core). */
    private static final float CRUSH_DAMAGE = 12.0f;

    private float pullRadius = 12.0f;
    private int collapseAt = OPEN_TICKS + pullTicks(SpaceRemoteItem.DEFAULT_POWER);
    private boolean imploded, disarmed;
    /**
     * Set up by its remote ({@link #init}) or from saved data. False for a {@code /summon} or a spawn egg (no target in
     * the data): it then sets itself up on its first tick ({@link #selfSetup}).
     */
    private boolean initialized;
    /** The pull's protection veto (not saved: asked again after a reload). */
    @Nullable private Explosion pull;
    /** Torn blocks spiralling in (not saved: they vanish by themselves, they never land nor drop). */
    private final List<FallingBlockEntity> debris = new ArrayList<>();

    public BlackHoleEntity(EntityType<? extends BlackHoleEntity> type, Level level) {
        super(type, level);
    }

    // ---- shared math (server and client) ----------------------------------------------------------

    /** Pull phase length at this power (several seconds: 7 s at power 1 to 11 s at power 5). */
    public static int pullTicks(int power) {
        return 120 + 20 * SpaceRemoteItem.clampPower(power);
    }

    /** Core (event horizon) radius once fully grown, for a pull radius. */
    public static float coreRadius(float pullRadius) {
        return 0.6f + 0.1f * pullRadius;
    }

    /** Height of the core above the aimed point. */
    public static double coreHeight(float pullRadius) {
        return 3.0 + 0.35 * pullRadius;
    }

    /** Pull radius at time {@code t}: 55 % when the pull starts, 100 % at the collapse. */
    public static float pullRadiusAt(float pullRadius, float t, int collapseAt) {
        float g = Mth.clamp((t - PULL_START) / Math.max(1.0f, collapseAt - PULL_START), 0.0f, 1.0f);
        return pullRadius * (0.55f + 0.45f * g);
    }

    /** Sets the pull radius (the remote's blast radius) and the timeline; call before {@code addFreshEntity}. */
    public BlackHoleEntity init(float pullRadius) {
        this.initialized = true;
        this.pullRadius = Mth.clamp(pullRadius, SpaceBlast.MIN_RADIUS, SpaceBlast.MAX_RADIUS);
        this.collapseAt = OPEN_TICKS + pullTicks(getPower());
        return this;
    }

    /**
     * Summoned, not launched (vanilla loads the data, with no target, before moving it to the summoned spot): the
     * summoned spot is the aimed point and the core rises {@link #coreHeight} above it, as with the remote (same column).
     * No owner: cosmetic, as always without one.
     */
    private void selfSetup() {
        initialized = true;
        collapseAt = OPEN_TICKS + pullTicks(getPower());
        target = position();
        Vec3 core = target.add(0.0, coreHeight(pullRadius), 0.0);
        setPos(core.x, core.y, core.z);
    }

    public int collapseAt() {
        return collapseAt;
    }

    public float pullRadius() {
        return pullRadius;
    }

    @Override
    protected float cullRadius() {
        return Math.max(24.0f, coreRadius(pullRadius) * 7.0f);
    }

    @Override
    protected int maxAge() {
        return collapseAt + SHRINK_TICKS + AFTER_TICKS + 200;
    }

    // ---- tick ----------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || isRemoved()) return;
        if (!initialized) selfSetup();
        int t = age - 1;
        Vec3 core = position();
        boolean first = t == 0;

        if (first) {
            sound(level, core, SkySounds.BLACK_HOLE_OPEN.get(), 8.0f, 1.0f, 2.0f);
            sound(level, core, SoundEvents.WARDEN_SONIC_CHARGE, 4.0f, 0.5f, 0.0f);
        } else if (t > OPEN_TICKS && t < collapseAt && t % 40 == 0) {
            sound(level, core, SkySounds.SINGULARITY_HUM.get(), 5.0f, 0.8f + 0.4f * t / collapseAt, 0.0f);
        }
        if (t > 0 && t < collapseAt) { // V9: low rumble loop, and a suction that swells and rises as the hole grows
            float size = Mth.clamp(t / (float) collapseAt, 0.0f, 1.0f);
            if (t % 50 == 10) sound(level, core, SkySounds.QUAKE_RUMBLE.get(), 3.0f + 3.0f * size, 0.5f, 0.0f);
            if (t % 30 == 5) sound(level, core, SoundEvents.PORTAL_AMBIENT, 1.0f + 4.0f * size, 0.5f + 0.7f * size, 0.0f);
            if (t % 20 == 0) sound(level, core, SkySounds.SMOKE_HISS.get(), 0.5f + 2.5f * size, 0.5f + 0.4f * size, 0.0f);
        }
        if (t == collapseAt - UNSTABLE_TICKS) sound(level, core, SoundEvents.WARDEN_SONIC_CHARGE, 6.0f, 0.7f, 0.0f);
        if (t == collapseAt) sound(level, core, SoundEvents.BEACON_DEACTIVATE, 6.0f, 0.5f, 0.0f);
        if (first || t % SYNC_TICKS == 0 || t == collapseAt || t == collapseAt + SHRINK_TICKS) visual(level, t, first);

        if (t < collapseAt) {
            if (t >= PULL_START) {
                ServerPlayer owner = getOwner(level);
                Explosion blast = armed(level, owner);
                if (blast != null && owner != null) {
                    float r = pullRadiusAt(pullRadius, t, collapseAt);
                    float coreR = coreRadius(pullRadius);
                    pull(level, blast, owner, core, r, coreR, t);
                    if (t % 2 == 0 && t < collapseAt - 10 && SkyConfig.spaceBreaksBlocks()) tear(level, owner, core, r);
                } else {
                    clearDebris();
                }
            }
            steerDebris(core, coreRadius(pullRadius));
        } else if (t == collapseAt) {
            clearDebris();
        } else if (t == collapseAt + SHRINK_TICKS && !imploded) {
            imploded = true;
            implode(level, core);
        }
        if (t >= collapseAt + SHRINK_TICKS + AFTER_TICKS) discard();
    }

    /** The pull's veto once (vetoed or no owner = disarmed for good: nothing is pulled, hurt nor torn). */
    @Nullable
    private Explosion armed(ServerLevel level, @Nullable ServerPlayer owner) {
        if (disarmed) return null;
        if (owner == null) {
            disarmed = true;
            return null;
        }
        if (pull == null) {
            pull = SpaceBlast.veto(level, this, position(), pullRadius, SkyConfig.spaceBreaksBlocks(), false);
            if (pull == null) disarmed = true;
        }
        return pull;
    }

    /** Accelerates targets toward the core with a swirl; crushes those touching it. */
    private void pull(ServerLevel level, Explosion blast, ServerPlayer owner, Vec3 core, float r, float coreR, int t) {
        boolean crush = t % 10 == 0;
        float strength = 0.8f + 0.1f * getPower();
        int n = 0;
        // any mount carrying a player (IA vehicle, boat, horse...) is left alone: its rider may be PvP-protected
        for (Entity e : SpaceBlast.targets(level, blast, core, r, e -> !e.isPassenger() && !carriesPlayer(e))) {
            if (n++ >= MAX_PULLED_PER_TICK) break;
            if (!SpaceBlast.mayAffect(owner, e)) continue;
            Vec3 to = core.subtract(e.getBoundingBox().getCenter());
            double d = Math.max(0.5, to.length());
            double accel = (0.04 + 0.28 * Mth.square(Math.max(0.0, 1.0 - d / r))) * strength;
            Vec3 swirl = new Vec3(-to.z, 0.0, to.x);
            swirl = swirl.lengthSqr() < 1.0e-6 ? Vec3.ZERO : swirl.normalize().scale(accel * 0.6);
            Vec3 v = e.getDeltaMovement().scale(0.9).add(to.scale(accel / d)).add(swirl);
            if (v.length() > 1.4) v = v.normalize().scale(1.4);
            e.setDeltaMovement(v);
            e.hurtMarked = true;
            e.fallDistance = 0.0f;
            if (crush && d < coreR + 1.5) {
                SpaceBlast.hurt(level, SpaceBlast.Kind.BLAST, this, e, owner, SpaceBlast.damage(CRUSH_DAMAGE, getPower()));
            }
        }
    }

    private static boolean carriesPlayer(Entity v) {
        for (Entity passenger : v.getIndirectPassengers()) {
            if (passenger instanceof Player) return true;
        }
        return false;
    }

    private int maxDebris() {
        return 16 + 8 * getPower();
    }

    /** Tears a few loose surface blocks around the core (shared block budget, each block checked). */
    private void tear(ServerLevel level, ServerPlayer owner, Vec3 core, float r) {
        if (debris.size() >= maxDebris()) return;
        RandomSource random = level.getRandom();
        FakePlayer fake = SpaceBlast.fake(level, owner);
        double tearRadius = Math.max(3.0, r * 0.75);
        int tries = 2 + getPower() / 2;
        for (int i = 0; i < tries && debris.size() < maxDebris() && BlockBudget.take(8); i++) {
            double a = random.nextDouble() * Math.PI * 2.0;
            double dist = 1.5 + Math.sqrt(random.nextDouble()) * (tearRadius - 1.5);
            int x = Mth.floor(core.x + Math.cos(a) * dist), z = Mth.floor(core.z + Math.sin(a) * dist);
            if (!level.hasChunk(x >> 4, z >> 4)) continue; // getHeight would load it
            BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
            if (Math.abs(pos.getY() - core.y) > tearRadius + 2.0) continue;
            BlockState state = level.getBlockState(pos);
            if (!isLoose(level, pos, state) || !SpaceBlast.mayEdit(level, pos, state, owner, fake)) continue;
            FallingBlockEntity block = FallingBlockEntity.fall(level, pos, state);
            block.disableDrop();    // lands nowhere: vanishes on contact
            block.dropItem = false; // and never drops an item on timeout
            block.setNoGravity(true);
            block.setDeltaMovement(0.0, 0.35, 0.0);
            block.hasImpulse = true;
            debris.add(block);
        }
    }

    /** Dirt, sand, gravel, leaves, plants, wood... soft blocks with no block entity and no fluid. */
    private static boolean isLoose(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()) return false;
        float hardness = state.getDestroySpeed(level, pos);
        return hardness >= 0.0f && hardness <= LOOSE_HARDNESS;
    }

    /** Debris spiral into the core and are swallowed there. */
    private void steerDebris(Vec3 core, float coreR) {
        Iterator<FallingBlockEntity> it = debris.iterator();
        while (it.hasNext()) {
            FallingBlockEntity block = it.next();
            if (block.isRemoved()) {
                it.remove();
                continue;
            }
            Vec3 to = core.subtract(block.position());
            double d = to.length();
            if (d < coreR + 0.8) {
                block.discard();
                it.remove();
                continue;
            }
            Vec3 tangent = new Vec3(-to.z, 0.0, to.x);
            tangent = tangent.lengthSqr() < 1.0e-6 ? Vec3.ZERO : tangent.normalize().scale(0.3);
            Vec3 v = to.scale(Math.min(1.3, 0.2 + 3.0 / d) / d).add(tangent).scale(0.6).add(block.getDeltaMovement().scale(0.4));
            block.setDeltaMovement(v);
            block.hasImpulse = true; // synced every tick (falling blocks only update every 20 ticks)
        }
    }

    private void clearDebris() {
        for (FallingBlockEntity block : debris) block.discard();
        debris.clear();
    }

    /** The core is gone: implosion on the target (SpaceBlast: veto, damage wave, crater, far visual, sounds). */
    private void implode(ServerLevel level, Vec3 core) {
        clearDebris();
        sound(level, core, SoundEvents.WARDEN_SONIC_BOOM, 6.0f, 0.6f, 0.0f);
        sound(level, core, SoundEvents.GENERIC_EXPLODE, 6.0f, 0.4f, 0.0f); // V9: deeper implosion
        sound(level, core, SkySounds.QUAKE_RUMBLE.get(), 8.0f, 0.4f, 0.0f);
        ServerPlayer owner = disarmed ? null : getOwner(level); // vetoed pull: cosmetic collapse too
        SpaceBlast.start(level, target, owner, this, getPower(), SpaceBlast.spec(BlackHoleRemoteItem.RADIUS_AT_MAX_POWER)
                .style(SpaceBlast.STYLE_VOID)
                .sound(SkySounds.BLACK_HOLE_COLLAPSE.get(), 10.0f, 0.9f, 2.5f)
                .damage(55.0f)
                .reach(1.4f)
                .knockback(2.2f));
    }

    // ---- far visual, sounds ------------------------------------------------------------------------

    /** State for every player within 512 blocks; the user gets FLAG_USER (+ FLAG_CINEMATIC) on the first one. */
    private void visual(ServerLevel level, int t, boolean first) {
        SpaceVisualMessage.broadcast(level, SpaceVisualMessage.DEFAULT_RANGE, SpaceVisualMessage.BLACK_HOLE, getId(), position(),
                pullRadius, getPower(), t, 0, target.subtract(position()), collapseAt, first ? ownerId : null,
                SpaceVisualMessage.FLAG_USER | (cinematic ? SpaceVisualMessage.FLAG_CINEMATIC : 0));
    }

    /** Near sound, plus a fixed-range copy for players up to 512 blocks when {@code farVolume} > 0. */
    private static void sound(ServerLevel level, Vec3 p, SoundEvent sound, float volume, float pitch, float farVolume) {
        level.playSound(null, p.x, p.y, p.z, sound, SoundSource.HOSTILE, volume, pitch);
        double near = 16.0 * volume;
        if (farVolume > 0.0f && near < SpaceVisualMessage.DEFAULT_RANGE) {
            FarEffects.sound(level, FarEffects.fixedRange(sound.getLocation(), (float) SpaceVisualMessage.DEFAULT_RANGE),
                    SoundSource.HOSTILE, p.x, p.y, p.z, farVolume, pitch, near, SpaceVisualMessage.DEFAULT_RANGE);
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        if (level() instanceof ServerLevel level && reason.shouldDestroy()) {
            clearDebris();
            SpaceVisualMessage.broadcast(level, SpaceVisualMessage.DEFAULT_RANGE, SpaceVisualMessage.BLACK_HOLE, getId(), position(),
                    pullRadius, getPower(), age, SpaceVisualMessage.FLAG_END, Vec3.ZERO, collapseAt, null, 0);
        }
        super.remove(reason);
    }

    // ---- save ----------------------------------------------------------------------------------

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        pullRadius = Mth.clamp(tag.contains("PullRadius") ? tag.getFloat("PullRadius") : BlackHoleRemoteItem.pullRadius(getPower()),
                SpaceBlast.MIN_RADIUS, SpaceBlast.MAX_RADIUS);
        int expected = OPEN_TICKS + pullTicks(getPower());
        collapseAt = tag.contains("CollapseAt") ? Mth.clamp(tag.getInt("CollapseAt"), OPEN_TICKS, expected) : expected;
        imploded = tag.getBoolean("Imploded");
        disarmed = tag.getBoolean("Disarmed");
        // saved ones carry "Init" (false = summoned but never ticked yet); summon data giving a target counts as set up
        initialized = tag.contains("Init") ? tag.getBoolean("Init") : tag.contains("TargetX");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("PullRadius", pullRadius);
        tag.putInt("CollapseAt", collapseAt);
        tag.putBoolean("Imploded", imploded);
        tag.putBoolean("Disarmed", disarmed);
        tag.putBoolean("Init", initialized);
    }
}
