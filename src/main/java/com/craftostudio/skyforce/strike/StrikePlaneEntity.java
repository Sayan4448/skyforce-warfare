package com.craftostudio.skyforce.strike;

import com.craftostudio.skyforce.bombs.BombType;
import com.craftostudio.skyforce.bombs.HeavyBombEntity;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkyItems;
import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Airstrike heavy bomber (no pilot, no hitbox, cannot be hurt). It flies in from behind the caller at about
 * {@link #ALTITUDE} blocks above the target, opens its bomb bay and carpet-bombs: its whole load ({@link #capacity} bombs
 * of the chosen type at most, the caller's stock) falls in a line along its path, centred on the target, one bomb per
 * {@link #spacing} blocks ({@link HeavyBombEntity#drop}, owner = the caller: protections, PvP and block budgets are the
 * bomb's). Each bomb is kept on its own aim point with small corrections while it falls; then the bay closes and the
 * bomber climbs away and disappears. Never saved: a chunk unload or a server stop before the last release gives the
 * bombs not yet dropped back to the caller. Model: {@code skyforce:heavy_bomber}, drawn big.
 */
public class StrikePlaneEntity extends Entity {
    private static final EntityDataAccessor<Byte> DATA_TYPE = SynchedEntityData.defineId(StrikePlaneEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_BAY = SynchedEntityData.defineId(StrikePlaneEntity.class, EntityDataSerializers.BOOLEAN);
    public static final double ALTITUDE = 60.0;
    /** Bombs leave from the bay, under the (big) fuselage. */
    private static final double DROP_OFFSET = 4.0;
    /** A heavy bomber is slow: a long, visible run over the target. */
    private static final double[] SPEEDS = {1.8, 1.5, 1.2, 1.0};
    private static final double CLIMB_SPEED = 3.0, MAX_RUN_IN = 340.0, MIN_RUN_IN = 70.0;
    private static final int MAX_LIFE = 1200, GUIDE_TICKS = 400;
    /** Vanilla ThrowableProjectile physics (the bomb's base class): drag per tick and gravity. */
    private static final double DRAG = 0.99, GRAVITY = 0.03;

    // Server state. Not saved (shouldBeSaved is false).
    private Vec3 target = Vec3.ZERO;
    private Vec3 dir = new Vec3(0, 0, 1);
    private double speed = SPEEDS[0];
    private double releaseLead;
    private int etaTicks;
    @Nullable private UUID ownerId;
    private boolean released, refunded;
    private int life, sinceRelease;
    private int load = 1, dropped;
    private double spacing, half;
    private final List<Drop> bombs = new ArrayList<>();
    private double gravityEstimate = GRAVITY;
    private float turn = 1f;
    // Client: smoothed bank angle, bomb bay doors (0 shut, 1 open)
    private float roll, rollO, bay, bayO;

    /** One dropped bomb and the ground point it is steered to. */
    private static final class Drop {
        final Entity bomb;
        final Vec3 aim;
        final int releasedAt;
        double lastVy = Double.NaN;

        Drop(Entity bomb, Vec3 aim, int releasedAt) {
            this.bomb = bomb;
            this.aim = aim;
            this.releasedAt = releasedAt;
        }
    }

    public StrikePlaneEntity(EntityType<? extends StrikePlaneEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    /**
     * Plans and spawns a carpet strike of {@code load} bombs on {@code target} for {@code caller}, or returns null when
     * there is no room for the run-in (entity-ticking chunks all along the path are required: elsewhere the plane would
     * freeze).
     */
    @Nullable
    public static StrikePlaneEntity launch(ServerLevel level, ServerPlayer caller, Vec3 target, BombType type, int load) {
        Vec3 d = horizontalDir(caller.position(), target, caller.getYRot());
        load = Mth.clamp(load, 1, capacity(type));
        double space = spacing(type), half = (load - 1) * space / 2.0;
        double distToTarget = Math.sqrt(Mth.square(target.x - caller.getX()) + Mth.square(target.z - caller.getZ()));
        double runIn = -1;
        for (double l = Math.min(MAX_RUN_IN, distToTarget + 230.0); l >= MIN_RUN_IN; l -= 10.0) {
            if (pathTicks(level, target, d, l, half)) {
                runIn = l;
                break;
            }
        }
        if (runIn < 0) return null;

        double cruise = Math.max(target.y + ALTITUDE, caller.getY() + 30.0);
        cruise = Math.max(cruise, terrainTop(level, target, d, runIn, half) + 25.0);
        cruise = Math.min(cruise, level.getMaxBuildHeight() + 64.0);
        double chosenSpeed = -1, lead = 0;
        int fall = 0;
        for (int attempt = 0; attempt < 2 && chosenSpeed < 0; attempt++) {
            double drop = cruise - DROP_OFFSET - target.y;
            for (double s : SPEEDS) {
                double[] f = fall(drop, s);
                if (f[0] + half + 25.0 <= runIn) { // the first bomb (nearest aim point) leaves half a line early
                    chosenSpeed = s;
                    lead = f[0];
                    fall = (int) f[1];
                    break;
                }
            }
            if (chosenSpeed < 0) cruise = Math.max(target.y + 30.0, cruise - 30.0); // lower, shorter fall
        }
        if (chosenSpeed < 0) return null;

        StrikePlaneEntity plane = new StrikePlaneEntity(SkyEntities.STRIKE_PLANE.get(), level);
        Vec3 start = new Vec3(target.x - d.x * runIn, cruise, target.z - d.z * runIn);
        plane.setPos(start.x, start.y, start.z);
        plane.target = target;
        plane.dir = d;
        plane.speed = chosenSpeed;
        plane.releaseLead = lead;
        plane.etaTicks = (int) Math.ceil((runIn - lead - half) / chosenSpeed) + fall;
        plane.ownerId = caller.getUUID();
        plane.load = load;
        plane.spacing = space;
        plane.half = half;
        plane.entityData.set(DATA_TYPE, (byte) type.ordinal());
        plane.setDeltaMovement(d.scale(chosenSpeed));
        plane.faceVelocity();
        plane.setOldPosAndRot();
        // turn away from the caller's side after the drop
        plane.turn = (d.x * (caller.getZ() - target.z) - d.z * (caller.getX() - target.x)) > 0 ? -1f : 1f;
        level.addFreshEntity(plane);
        level.playSound(null, plane, SkySounds.JET_FLYBY.get(), SoundSource.NEUTRAL, 10f, 0.6f);
        return plane;
    }

    /** Bombs a full bomber load holds: few of the huge ones, more of the others. */
    public static int capacity(BombType type) {
        return switch (type) {
            case NUKE, SINGULARITY -> 3;
            case TITAN, BUNKER_BUSTER, THERMOBARIC -> 5;
            default -> 8;
        };
    }

    /** Distance between two aim points of the carpet: about the blast size, so the craters join up. */
    public static double spacing(BombType type) {
        return Mth.clamp(AirstrikeRemoteItem.dangerRadius(type) * 0.7, 6.0, 18.0);
    }

    /** Half the length of the bombed line (target at its middle). */
    public double halfLine() {
        return half;
    }

    public int load() {
        return load;
    }

    /**
     * Horizontal distance a bomb released at {@code speed} travels while falling {@code drop} blocks with vanilla
     * projectile physics (pos += v, then v = v * 0.99 - 0.03), and the ticks it takes: {distance, ticks}.
     */
    static double[] fall(double drop, double speed) {
        double y = 0, vy = 0, sum = 0, f = 1;
        int n = 0;
        while (y > -drop && n < 600) {
            y += vy;
            vy = vy * DRAG - GRAVITY;
            sum += f;
            f *= DRAG;
            n++;
        }
        return new double[]{speed * sum, n};
    }

    static Vec3 horizontalDir(Vec3 from, Vec3 to, float fallbackYaw) {
        double dx = to.x - from.x, dz = to.z - from.z, len = Math.sqrt(dx * dx + dz * dz);
        if (len < 4.0) {
            float rad = fallbackYaw * Mth.DEG_TO_RAD;
            return new Vec3(-Mth.sin(rad), 0, Mth.cos(rad));
        }
        return new Vec3(dx / len, 0, dz / len);
    }

    /** Every 16 blocks from the start to 40 blocks past the end of the line must be in entity-ticking chunks. */
    private static boolean pathTicks(ServerLevel level, Vec3 target, Vec3 d, double runIn, double half) {
        for (double s = -runIn; s <= 40.0 + half; s += 16.0) {
            if (!level.isPositionEntityTicking(BlockPos.containing(target.x + d.x * s, target.y, target.z + d.z * s))) return false;
        }
        return true;
    }

    /** Highest terrain under the path (loaded chunks only: never loads one). */
    private static double terrainTop(ServerLevel level, Vec3 target, Vec3 d, double runIn, double half) {
        double top = target.y;
        for (double s = -runIn; s <= 40.0 + half; s += 8.0) {
            int x = Mth.floor(target.x + d.x * s), z = Mth.floor(target.z + d.z * s);
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            top = Math.max(top, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z));
        }
        return top;
    }

    /** Ticks from the call to the impact (estimate for the caller's message). */
    public int etaTicks() {
        return etaTicks;
    }

    public BombType getBombType() {
        BombType[] all = BombType.values();
        int i = entityData.get(DATA_TYPE);
        return i >= 0 && i < all.length ? all[i] : BombType.NUKE;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(DATA_TYPE, (byte) 0);
        entityData.define(DATA_BAY, false);
    }

    public boolean bayOpen() {
        return entityData.get(DATA_BAY);
    }

    private void setBay(boolean open) {
        if (bayOpen() == open) return;
        entityData.set(DATA_BAY, open);
        level().playSound(null, getX(), getY(), getZ(), open ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE,
                SoundSource.NEUTRAL, 6f, 0.5f);
    }

    // ---- flight ----------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            clientTick();
            return;
        }
        ServerLevel level = (ServerLevel) level();
        if (++life > MAX_LIFE) {
            discard();
            return;
        }
        Vec3 vel = getDeltaMovement();
        if (!released) {
            double along = (target.x - getX()) * dir.x + (target.z - getZ()) * dir.z;
            if (along <= releaseLead + half + speed * 30) setBay(true); // 1.5 s before the first bomb
            // aim point i lies (i * spacing - half) past the target: released when the plane is the lead short of it
            while (dropped < load && along <= releaseLead + half - dropped * spacing) releaseOne(level);
            if (dropped >= load) released = true;
            guideBombs();
        } else {
            sinceRelease++;
            if (sinceRelease == 20) setBay(false);
            vel = climbAndTurn(vel);
            setDeltaMovement(vel);
            guideBombs();
            boolean bombDone = sinceRelease > GUIDE_TICKS || bombs.stream().allMatch(b -> b.bomb.isRemoved());
            double away = Math.sqrt(Mth.square(getX() - target.x) + Mth.square(getZ() - target.z));
            if (sinceRelease > 40 && bombDone && (away > 140.0 || getY() > target.y + 180.0)) {
                discard();
                return;
            }
        }
        Vec3 next = position().add(vel);
        // An entity outside entity-ticking chunks freezes in mid-air: leave before that.
        if (!level.isPositionEntityTicking(BlockPos.containing(next))) {
            discard();
            return;
        }
        setPos(next.x, next.y, next.z);
        faceVelocity();
    }

    /** Client: same straight-line motion between server updates (they arrive every tick), nose along the velocity. */
    private void clientTick() {
        Vec3 vel = getDeltaMovement();
        setPos(getX() + vel.x, getY() + vel.y, getZ() + vel.z);
        faceVelocity();
        rollO = roll;
        bayO = bay;
        bay = Mth.approach(bay, bayOpen() ? 1f : 0f, 0.06f);
        float yawRate = Mth.wrapDegrees(getYRot() - yRotO);
        roll += (Mth.clamp(-yawRate * 14f, -50f, 50f) - roll) * 0.15f;
    }

    public float getRoll(float partialTick) {
        return Mth.lerp(partialTick, rollO, roll);
    }

    /** Client: bomb bay doors, 0 shut to 1 fully open. */
    public float getBay(float partialTick) {
        return Mth.lerp(partialTick, bayO, bay);
    }

    private void faceVelocity() {
        Vec3 v = getDeltaMovement();
        double h = Math.sqrt(v.x * v.x + v.z * v.z);
        if (h < 1e-4 && Math.abs(v.y) < 1e-4) return;
        setYRot((float) (Mth.atan2(-v.x, v.z) * Mth.RAD_TO_DEG));
        setXRot((float) (-Mth.atan2(v.y, h) * Mth.RAD_TO_DEG));
    }

    /** After the drop: pull up to 30 degrees, speed up and break away to one side. */
    private Vec3 climbAndTurn(Vec3 vel) {
        double h = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        double yaw = Math.atan2(vel.z, vel.x);
        if (sinceRelease > 8) yaw += turn * Math.toRadians(Math.min(1.6, (sinceRelease - 8) * 0.08));
        double pitch = Math.toRadians(Math.min(30.0, sinceRelease * 1.2));
        double s = Math.min(CLIMB_SPEED, Math.sqrt(h * h + vel.y * vel.y) + 0.03);
        double hs = s * Math.cos(pitch);
        return new Vec3(Math.cos(yaw) * hs, s * Math.sin(pitch), Math.sin(yaw) * hs);
    }

    /** Drops the next bomb of the load toward its aim point on the line. */
    private void releaseOne(ServerLevel level) {
        int i = dropped++;
        ServerPlayer owner = ownerId == null ? null : level.getServer().getPlayerList().getPlayer(ownerId);
        Vec3 from = position().add(0, -DROP_OFFSET, 0);
        double off = i * spacing - half;
        double ax = target.x + dir.x * off, az = target.z + dir.z * off;
        int bx = Mth.floor(ax), bz = Mth.floor(az);
        // the line crosses the real ground (loaded chunks only: never loads one)
        double ay = level.hasChunk(bx >> 4, bz >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz) : target.y;
        if (Math.abs(ay - target.y) > 40.0) ay = target.y;
        Vec3 aim = new Vec3(ax, ay, az);
        // exact horizontal velocity for the remaining distance (vanilla projectile physics); the plane's speed otherwise
        double[] f = fall(from.y - aim.y, 1.0);
        double dx = aim.x - from.x, dz = aim.z - from.z;
        Vec3 vel = f[0] > 1e-3 ? new Vec3(dx / f[0], 0, dz / f[0]) : dir.scale(speed);
        if (vel.length() > speed * 1.5) vel = vel.normalize().scale(speed * 1.5);
        Entity bomb = HeavyBombEntity.drop(level, from, vel, getBombType(), owner);
        bombs.add(new Drop(bomb, aim, life));
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.DISPENSER_LAUNCH, SoundSource.NEUTRAL, 4f, 0.6f);
        if (i == 0) level.playSound(null, this, SkySounds.JET_FLYBY.get(), SoundSource.NEUTRAL, 10f, 0.55f);
        if (owner != null) AirstrikeCinematicMessage.release(owner, this, bomb, dropped >= load);
    }

    /**
     * Keeps each falling bomb on its aim point: from the measured fall (whatever the real gravity and drag) estimate the
     * ticks left, then nudge its horizontal velocity toward what reaches the aim in that time (at most 0.08 per tick).
     */
    private void guideBombs() {
        for (Drop d : bombs) {
            Entity b = d.bomb;
            int age = life - d.releasedAt;
            if (b.isRemoved() || age > GUIDE_TICKS) continue;
            Vec3 v = b.getDeltaMovement();
            if (!Double.isNaN(d.lastVy)) {
                double g = d.lastVy * DRAG - v.y; // this tick's pull, if drag is vanilla
                if (g > 0.001 && g < 0.5) gravityEstimate = gravityEstimate * 0.9 + g * 0.1; // shared: same bomb type
            }
            d.lastVy = v.y;
            if (age < 2) continue;
            double height = b.getY() - d.aim.y;
            if (height < 1.0) continue;
            double down = Math.max(0.0, -v.y), g = Math.max(0.005, gravityEstimate);
            double ticks = Math.max(1.0, (-down + Math.sqrt(down * down + 2 * g * height)) / g);
            double reach = (1 - Math.pow(DRAG, ticks)) / (1 - DRAG);
            double wantX = (d.aim.x - b.getX()) / reach, wantZ = (d.aim.z - b.getZ()) / reach;
            double nx = v.x + Mth.clamp(wantX - v.x, -0.08, 0.08), nz = v.z + Mth.clamp(wantZ - v.z, -0.08, 0.08);
            b.setDeltaMovement(nx, v.y, nz);
        }
    }

    /** Gone before the last drop (chunk unloaded, no airspace left...): the caller gets the bombs not dropped back. */
    private void refund() {
        if (refunded || dropped >= load || !(level() instanceof ServerLevel level) || ownerId == null) return;
        refunded = true;
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerId);
        if (owner == null || owner.getAbilities().instabuild) return;
        ItemStack stack = new ItemStack(SkyItems.BOMBS.get(getBombType()).get(), load - dropped);
        if (!owner.getInventory().add(stack)) owner.drop(stack, false);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide) refund();
        super.remove(reason);
    }

    // ---- entity plumbing -------------------------------------------------------------------------

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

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
        return distanceSq < 640.0 * 640.0;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
