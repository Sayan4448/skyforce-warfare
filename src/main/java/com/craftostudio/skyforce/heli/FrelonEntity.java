package com.craftostudio.skyforce.heli;

import com.craftostudio.skyforce.jet.Attitude;
import com.craftostudio.skyforce.jet.CockpitView;
import com.craftostudio.skyforce.registry.SkyItems;
import com.google.common.collect.Iterables;
import immersive_aircraft.entity.AircraftEntity;
import immersive_aircraft.entity.Rotorcraft;
import immersive_aircraft.entity.inventory.VehicleInventoryDescription;
import immersive_aircraft.entity.inventory.slots.SlotDescription;
import immersive_aircraft.entity.weapon.Weapon;
import immersive_aircraft.item.upgrade.VehicleStat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Frelon attack helicopter (V3-CONTRACT §7), keyboard only:
 * Space / Shift = climb / descend, Z / S (forward / back keys) = tilt forward / back, Q / D (left / right keys) = yaw.
 * With no key pressed it holds its altitude and levels out (hover hold); near the ground it flares on its own and sits
 * on its skids until the up key. The rotor spins up over about 5 s: no lift before ~70 % rotor.
 * <p>
 * Flight runs on the pilot's client like every IA vehicle (updateVelocity / updateController / move). The rotor is
 * derived on every side from the synced engine target and fuel, so all players see and hear the same spin-up.
 * Roll is cosmetic and comes from the real yaw rate, so remote players see the bank too. No extra network message.
 * Speeds in blocks per tick (b/t): 1 b/t = 20 m/s = 72 km/h. Per-vehicle stats live in data/skyforce/aircraft/frelon.json:
 * engineSpeed = horizontal acceleration at full tilt, verticalSpeed = climb rate, yawSpeed = deg/tick,
 * pitchSpeed = max tilt rate (deg/tick), rollFactor = bank in turns (deg).
 * <p>
 * V4: both seats get the per-frame cockpit camera (jet.client.CockpitCamera, {@link CockpitView}): the rider's own
 * rotation is the look relative to the cabin, its yaw turned with the helicopter's here, and the camera adds the
 * interpolated tilt and bank every frame instead of IA's camera hook.
 */
public class FrelonEntity extends Rotorcraft implements CockpitView {
    private static final float DEG = (float) Math.PI / 180.0f;

    // Rotor: 0 -> 100 % in 100 ticks (5 s, scaled by the acceleration stat); spin-down takes 10 s.
    private static final float ROTOR_SPIN_UP = 0.01f;
    private static final float ROTOR_SPIN_DOWN = 0.005f;
    /** Upward acceleration (b/t per tick) at full rotor, scaled by rotor². Gravity is 0.04, so lift-off needs ~67 %. */
    private static final float MAX_LIFT = 0.09f;
    /** Rotor fraction the HUD calls "ready": lift exceeds gravity with a small margin. */
    public static final float LIFTOFF_ROTOR = 0.7f;
    private static final float ROTOR_DEG_PER_TICK = 38.0f;        // main rotor at 100 % (~2 rev/s, no strobing)
    private static final float TAIL_ROTOR_DEG_PER_TICK = 97.0f;

    // Controls
    private static final float INPUT_RESPONSE = 0.3f;     // key smoothing per tick
    private static final float COLLECTIVE_GAIN = 0.25f;   // share of the vertical speed error corrected per tick
    private static final float DESCENT_RATE = 0.5f;       // b/t with the down key (the climb rate is the verticalSpeed stat)
    private static final float UNMANNED_DESCENT = 0.3f;   // nobody aboard: settles down while the rotor winds down
    private static final float LANDED_SINK = 0.1f;        // landed and no up key: keeps weight on the skids
    private static final float FLOAT_RISE = 0.04f;        // skids in water or lava: back up to the surface (never sinks)
    private static final double FLARE_BASE = 0.12;        // auto-flare: max sink 0.12 b/t at the ground ...
    private static final double FLARE_PER_BLOCK = 0.13;   // ... plus 0.13 b/t per block of height
    private static final double LANDED_HEIGHT = 0.25;     // blocks: skids considered on the ground below this
    private static final float MAX_TILT_FORWARD = 20.0f;  // degrees, nose down (+xRot)
    private static final float MAX_TILT_BACK = 12.0f;
    private static final float TILT_RESPONSE = 0.15f;
    private static final float MIN_TILT_ROTOR = 0.3f;     // no cyclic below this rotor speed
    private static final double TURN_COORDINATION = 0.1;  // share of the velocity turned toward the nose per tick in cruise
    private static final double COORDINATION_SPEED = 0.25;
    private static final double HOVER_BRAKE_SPEED = 0.35; // no cyclic input and slower than this: drift is damped
    private static final double HOVER_BRAKE = 0.9;
    private static final double MAX_SPEED = 2.0;          // hard cap, upgrades included
    private static final float BANK_SMOOTHING = 0.15f;

    // Damage (like the repaired jets: soft touchdowns are free, bumps ignored, crashes softened but still dangerous)
    /** Touchdowns slower than this (b/t) never hurt. */
    public static final double SOFT_LANDING_SPEED = 0.6;
    /** Blocked part left to a soft touchdown: inside IA's 0.05 collision dead zone, so onGround still turns true. */
    private static final double TOUCHDOWN_MARGIN = 0.04;
    /** IA collision damage below this is ignored (impacts slower than ~0.3 b/t). IA sends ~40 per b/t of impact. */
    private static final float BUMP_THRESHOLD = 10.0f;
    /** Collision damage is quartered up to the knee (~0.85 b/t impacts), then counts in full: real crashes stay dangerous. */
    private static final float CRASH_FACTOR = 0.25f;
    private static final float CRASH_KNEE = 30.0f;

    // Ground probe: the pilot's (and gunner's) client needs the HUD range, other clients only the downwash range.
    public static final double HUD_PROBE = 256.0;
    private static final double SHORT_PROBE = 8.0;
    private static final double DOWNWASH_HEIGHT = 7.0;

    // Rotor, same on every side
    private float rotor, prevRotor;

    // Pilot's client: smoothed keys
    private float yawInput, liftInput, tiltInput;

    // Visual state, computed on clients each tick after super.tick() (renderer, HUD, sound)
    public float rotorAngle, prevRotorAngle;
    public float tailRotorAngle, prevTailRotorAngle;
    public double heightAboveGround = HUD_PROBE;  // blocks from the skids down to a collider or fluid, probe range if none
    private boolean overFluid;                     // the probe hit a fluid surface, not a collider

    // True only while super.tick() runs: getWeapons() then lists every weapon slot (see getWeapons)
    private boolean padWeaponSlots;

    // Motion from own position samples, every side (on the server, client-driven moves land between ticks)
    public double visualSpeed;                     // horizontal b/t
    public double visualVerticalSpeed;             // b/t, + = climbing
    private double sampleX = Double.NaN, sampleY, sampleZ;
    private float bankYaw = Float.NaN;             // yaw at the previous setZRot call

    public FrelonEntity(EntityType<? extends AircraftEntity> type, Level level) {
        super(type, level, true);
    }

    @Override
    public Item asItem() {
        return SkyItems.FRELON.get();
    }

    @Override
    public double getZoom() {
        return 7.0;  // added to the vanilla 4-block third-person distance (the Frelon is ~10 blocks long)
    }

    @Override
    protected float getInputInterpolationSteps() {
        return 5.0f;  // called from the super constructor: constant only
    }

    @Override
    protected SoundEvent getEngineSound() {
        return SoundEvents.EMPTY;  // HeliRotorSound plays a continuous loop instead of IA's one-shots
    }

    @Override
    protected SoundEvent getEngineStartSound() {
        return SoundEvents.EMPTY;  // no piston crank: the rotor loop rises with the spin-up
    }

    /** The real nose direction, tilt included: lock-on cones and the gunner's crosshair match where the weapons point. */
    @Override
    public Vector3f getForwardDirection() {
        return transformVector(0.0f, 0.0f, 1.0f);
    }

    /** Flat heading, for the cyclic thrust. */
    private Vec3 heading() {
        float yaw = getYRot() * DEG;
        return new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
    }

    // --- Rotor ---------------------------------------------------------------------------------

    /** Rotor speed 0..1 (lift scales with its square). */
    public float getRotorPower() {
        return rotor;
    }

    public float getRotorPower(float tickDelta) {
        return Mth.lerp(tickDelta, prevRotor, rotor);
    }

    /** The engine is asked to run but the rotor has no drive (no fuel, drowned): the HUD warns the pilot. */
    public boolean isRotorStarved() {
        return isVehicle() && rotorTarget() <= 0.0f;
    }

    private float rotorTarget() {
        if (getEngineTarget() <= 0.0f || isUnderWater()) {
            return 0.0f;
        }
        return getEngineTarget() * Mth.sqrt(Mth.clamp(getFuelUtilization(), 0.0f, 1.0f));
    }

    private void tickRotor() {
        prevRotor = rotor;
        float target = rotorTarget();
        if (rotor < target) {
            rotor = Math.min(target, rotor + ROTOR_SPIN_UP * Math.max(0.1f, getProperties().get(VehicleStat.ACCELERATION)));
        } else {
            rotor = Math.max(target, rotor - ROTOR_SPIN_DOWN);
        }
    }

    // --- Flight model --------------------------------------------------------------------------

    /** Skids on (or within a quarter block of) the ground. */
    public boolean isLanded() {
        return onGround() || heightAboveGround < LANDED_HEIGHT;
    }

    /** Pilot's client: airborne with no climb/descend or tilt key, i.e. the automatic hover hold is flying. */
    public boolean isHoverHold() {
        return !isLanded() && rotor >= LIFTOFF_ROTOR && Math.abs(liftInput) < 0.1f && Math.abs(tiltInput) < 0.1f;
    }

    @Override
    protected float getGroundDecay() {
        // AircraftEntity blends in the acceleration stat here; skids just grip.
        return getProperties().get(VehicleStat.GROUND_FRICTION);
    }

    @Override
    protected void updateVelocity() {
        // Velocity decay and gravity only: no glide, no airplane power conversion, no wind push.
        applyFriction();
    }

    @Override
    protected void updateController() {
        Entity pilot = getControllingPassenger();
        boolean piloted = pilot instanceof Player;
        if (piloted && canTurnOnEngine(pilot)) {
            setEngineTarget(1.0f);
        }

        // Keys (only the local pilot's client gets non-zero values): x = yaw (+1 = left), y = up/down, z = tilt (+1 = forward)
        yawInput += (movementX - yawInput) * INPUT_RESPONSE;
        liftInput += (movementY - liftInput) * INPUT_RESPONSE;
        tiltInput += (movementZ - tiltInput) * INPUT_RESPONSE;

        boolean ground = onGround();
        float liftSquare = rotor * rotor;

        // Yaw (tail rotor), authority grows with the rotor. Decreasing yaw turns left.
        float authority = Mth.clamp(rotor * 1.5f, 0.0f, 1.0f);
        setYRot(getYRot() - getProperties().get(VehicleStat.YAW_SPEED) * yawInput * authority);

        // Tilt (cyclic). No key: back to level = attitude hold. Never on the skids.
        float targetPitch = 0.0f;
        if (!ground && rotor >= MIN_TILT_ROTOR) {
            targetPitch = tiltInput >= 0.0f ? tiltInput * MAX_TILT_FORWARD : tiltInput * MAX_TILT_BACK;
        }
        float maxRate = Math.max(0.1f, getProperties().get(VehicleStat.PITCH_SPEED));
        setXRot(getXRot() + Mth.clamp((targetPitch - getXRot()) * TILT_RESPONSE, -maxRate, maxRate));

        // Collective with altitude hold: aim for a vertical speed, thrust limited by the rotor.
        boolean inLava = isInLava();
        boolean inFluid = inLava || wasTouchingWater;
        double vyTarget;
        if (!piloted) {
            vyTarget = -UNMANNED_DESCENT;
        } else if (isLanded() && liftInput < 0.2f) {
            // Sit on the skids until the up key. On water (or lava) there is nothing to sit on: hold at the surface
            // instead of sinking until the rotor drowns. The down key cannot push the skids under either.
            vyTarget = inFluid ? FLOAT_RISE : overFluid ? 0.0 : -LANDED_SINK;
        } else {
            vyTarget = liftInput >= 0.0f ? liftInput * getProperties().get(VehicleStat.VERTICAL_SPEED) : liftInput * DESCENT_RATE;
            if (vyTarget < 0.0) {
                vyTarget = Math.max(vyTarget, -(FLARE_BASE + FLARE_PER_BLOCK * heightAboveGround));  // auto-flare
            }
        }
        Vec3 v = getDeltaMovement();
        // Negative; applyFriction has just added it, scaled down in lava and water exactly like this.
        double gravity = getGravity() * (inLava ? 0.125 : wasTouchingWater ? 0.25 : 1.0);
        double vyFree = v.y - gravity;  // vertical speed before this tick's gravity
        double thrust = Mth.clamp(-gravity + (vyTarget - vyFree) * COLLECTIVE_GAIN, 0.0, MAX_LIFT * liftSquare);

        // Cyclic thrust along the flat heading: engineSpeed b/t per tick at full forward tilt and full rotor.
        double hx = v.x;
        double hz = v.z;
        Vec3 nose = heading();
        if (!ground) {
            double accel = getProperties().get(VehicleStat.ENGINE_SPEED) * liftSquare
                    * Mth.sin(getXRot() * DEG) / Mth.sin(MAX_TILT_FORWARD * DEG);
            hx += nose.x * accel;
            hz += nose.z * accel;

            double speed = Math.sqrt(hx * hx + hz * hz);
            double forward = hx * nose.x + hz * nose.z;
            if (forward > COORDINATION_SPEED) {
                // Cruise: the velocity follows the nose through turns (keeps its magnitude).
                hx += (nose.x * speed - hx) * TURN_COORDINATION;
                hz += (nose.z * speed - hz) * TURN_COORDINATION;
            } else if (Math.abs(tiltInput) < 0.05f && speed < HOVER_BRAKE_SPEED) {
                // Hover hold: kill the slow drift.
                hx *= HOVER_BRAKE;
                hz *= HOVER_BRAKE;
            }
        }
        double speed = Math.sqrt(hx * hx + hz * hz);
        if (speed > MAX_SPEED) {
            hx *= MAX_SPEED / speed;
            hz *= MAX_SPEED / speed;
        }
        setDeltaMovement(hx, v.y + thrust, hz);
    }

    /**
     * Soft touchdown: on the flying client a descent slower than {@link #SOFT_LANDING_SPEED} is shortened so that only
     * {@link #TOUCHDOWN_MARGIN} of it is blocked by the ground. IA's collision damage (VehicleEntity.move) then sees an
     * impact inside its dead zone and sends nothing, while vanilla still sets onGround. Faster impacts are untouched.
     * The ground is what Entity.collide blocks on: block colliders and entity colliders (other vehicles' roofs).
     */
    @Override
    public void move(@NotNull MoverType type, @NotNull Vec3 movement) {
        if (type == MoverType.SELF && level().isClientSide
                && movement.y < -TOUCHDOWN_MARGIN && movement.y > -SOFT_LANDING_SPEED) {
            AABB box = getBoundingBox();
            AABB sweep = box.expandTowards(0.0, movement.y, 0.0);
            Iterable<VoxelShape> colliders = Iterables.concat(
                    level().getEntityCollisions(this, sweep), level().getBlockCollisions(this, sweep));
            double allowed = Shapes.collide(Direction.Axis.Y, box, colliders, movement.y);
            if (allowed > movement.y) {
                movement = new Vec3(movement.x, Math.max(movement.y, allowed - TOUCHDOWN_MARGIN), movement.z);
            }
        }
        super.move(type, movement);
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        // IA reports collisions as fall damage from the pilot's client (CollisionMessage): ignore bumps, soften crashes.
        if (source.is(DamageTypes.FALL)) {
            if (amount < BUMP_THRESHOLD) {
                return false;
            }
            amount = amount * CRASH_FACTOR + Math.max(0.0f, amount - CRASH_KNEE) * (1.0f - CRASH_FACTOR);
        }
        return super.hurt(source, amount);
    }

    @Override
    public void fireWeapon(int slot, int index, Vector3f direction) {
        // IA's FireMessage trusts the client: ignore slots and indices that do not exist
        List<Weapon> list = getWeapons().get(slot);
        if (list != null && index >= 0 && index < list.size()) {
            super.fireWeapon(slot, index, direction);
        }
    }

    /** Called by AircraftEntity.tick with the input-based roll: bank from the real yaw rate instead, so remote clients see it too. */
    @Override
    public void setZRot(float rot) {
        // Own yaw sample: Level.tickNonPassenger has just set yRotO = yRot, so yRotO gives no rate here.
        float yawRate = Float.isNaN(bankYaw) ? 0.0f : Mth.wrapDegrees(getYRot() - bankYaw);
        bankYaw = getYRot();
        if (onGround()) {
            super.setZRot(rot);  // levels out on the skids
            return;
        }
        float yawSpeed = Math.max(0.1f, getProperties().get(VehicleStat.YAW_SPEED));
        float cruise = 0.4f + 0.6f * (float) Math.min(1.0, visualSpeed / 1.2);  // pedal turns in a hover bank less
        float target = Mth.clamp(yawRate / yawSpeed, -1.0f, 1.0f) * getProperties().get(VehicleStat.ROLL_FACTOR)
                * cruise * (1.0f - inWaterLevel);
        super.setZRot(Mth.lerp(BANK_SMOOTHING, roll, target));
    }

    // --- Cockpit camera (V4) --------------------------------------------------------------------

    @Override
    public boolean cockpitFollows(Entity rider) {
        return true;  // keyboard only: the view always rides with the cabin
    }

    /** Free look for a local rider (no ±105° clamp); its yaw is turned with the helicopter's in positionRider. */
    @Override
    public void copyEntityData(@NotNull Entity entity) {
        if (level().isClientSide && entity instanceof Player player && player.isLocalPlayer()) {
            entity.setYBodyRot(getYRot());
        } else {
            super.copyEntityData(entity);
        }
    }

    /**
     * IA's own yaw follow (adaptPlayerRotation) is off while a local player rides (see tick); this is the same follow
     * for the local rider only, with the half-turn-safe delta. Runs in the rider's tick, after the helicopter's.
     */
    @Override
    public void positionRider(@NotNull Entity passenger, @NotNull MoveFunction positionUpdater) {
        super.positionRider(passenger, positionUpdater);
        if (level().isClientSide && hasPassenger(passenger) && passenger instanceof Player player && player.isLocalPlayer()) {
            float yaw = Mth.wrapDegrees(getYRot() - yRotO);
            passenger.setYRot(passenger.getYRot() + yaw);
            passenger.setYHeadRot(passenger.getYHeadRot() + yaw);
        }
    }

    /** No tilt for IA's camera hook while CockpitCamera sets up this helicopter's camera (CockpitView.Window). */
    @Override
    public float getViewXRot(float partialTick) {
        return CockpitView.Window.isOpenFor(this) ? 0.0f : super.getViewXRot(partialTick);
    }

    /** No bank for IA's camera hook while CockpitCamera sets up this helicopter's camera (CockpitView.Window). */
    @Override
    public float getRoll(float tickDelta) {
        return CockpitView.Window.isOpenFor(this) ? 0.0f : super.getRoll(tickDelta);
    }

    // --- Tick and visuals ----------------------------------------------------------------------

    /**
     * IA hands out gunner offsets in InventoryVehicleEntity.tick by counting the entries of getWeapons(), which only
     * holds filled slots: with the nose-gun slot empty, the rockets in slot 1 would get offset 0 and go to the gunner.
     * While super.tick() runs, every weapon slot is listed (empty ones with no weapon), so each weapon's offset is its
     * slot index: slot 0 (nose gun) belongs to the last passenger (the gunner, or the pilot alone), slots 1-3 to the
     * pilot, whatever is filled. The offsets stick until the next tick, so fire keys, SkyFireMessage and the rocket
     * salvo (which checks it inside the weapon tick) all agree. Outside the tick the real map is returned untouched.
     */
    @Override
    public Map<Integer, List<Weapon>> getWeapons() {
        Map<Integer, List<Weapon>> weapons = super.getWeapons();
        if (!padWeaponSlots) {
            return weapons;
        }
        Map<Integer, List<Weapon>> padded = new LinkedHashMap<>();
        for (SlotDescription slot : getInventoryDescription().getSlots(VehicleInventoryDescription.WEAPON)) {
            padded.put(slot.index(), weapons.getOrDefault(slot.index(), List.of()));
        }
        return padded;
    }

    @Override
    public void tick() {
        tickRotor();  // before the physics of this tick
        if (level().isClientSide) {
            adaptPlayerRotation = !hasLocalRider();  // CockpitCamera builds a local rider's view
        }
        padWeaponSlots = true;
        try {
            super.tick();
        } finally {
            padWeaponSlots = false;
        }
        sampleMotion();
        if (level().isClientSide) {
            Attitude.keepYawContinuous(this);
            tickVisuals();
        }
    }

    /**
     * Speeds from the position change since the previous sample, not from xo/yo/zo: those are reset just before tick()
     * (setOldPosAndRot), and on the server the pilot's moves arrive between ticks. Teleports are clamped.
     */
    private void sampleMotion() {
        if (!Double.isNaN(sampleX)) {
            double dx = getX() - sampleX;
            double dz = getZ() - sampleZ;
            double horizontal = Math.min(MAX_SPEED * 2.0, Math.sqrt(dx * dx + dz * dz));
            double vertical = Mth.clamp(getY() - sampleY, -4.0, 4.0);
            visualSpeed += (horizontal - visualSpeed) * 0.5;
            visualVerticalSpeed += (vertical - visualVerticalSpeed) * 0.5;
        }
        sampleX = getX();
        sampleY = getY();
        sampleZ = getZ();
    }

    /** Client only, after super.tick(): ground probe, rotor angles, effects. */
    private void tickVisuals() {
        // The pilot's client probes every tick (auto-flare, landed state), riders for the HUD, others for the downwash.
        boolean local = isControlledByLocalInstance();
        boolean rider = local || hasLocalRider();
        if (local || tickCount % 2 == 0) {
            heightAboveGround = probeGround(rider ? HUD_PROBE : SHORT_PROBE);
        }

        prevRotorAngle = rotorAngle;
        prevTailRotorAngle = tailRotorAngle;
        rotorAngle += rotor * ROTOR_DEG_PER_TICK;
        tailRotorAngle += rotor * TAIL_ROTOR_DEG_PER_TICK;
        if (rotorAngle >= 360.0f) {
            rotorAngle -= 360.0f;
            prevRotorAngle -= 360.0f;
        }
        if (tailRotorAngle >= 360.0f) {
            tailRotorAngle -= 360.0f;
            prevTailRotorAngle -= 360.0f;
        }

        if (rotor > 0.05f && isWithinParticleRange()) {
            emitExhaust();
            emitDownwash();
        }
    }

    private boolean hasLocalRider() {
        for (Entity passenger : getPassengers()) {
            if (passenger instanceof Player player && player.isLocalPlayer()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Blocks from the skids down to the first collider or fluid; {@code range} when nothing is within range.
     * Also notes whether that surface is a fluid with nothing solid in it ({@link #overFluid}).
     */
    private double probeGround(double range) {
        Vec3 from = position().add(0.0, 0.5, 0.0);
        BlockHitResult hit = level().clip(new ClipContext(from, from.subtract(0.0, range, 0.0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
        if (hit.getType() == HitResult.Type.MISS) {
            overFluid = false;
            return range;
        }
        BlockPos pos = hit.getBlockPos();
        overFluid = !level().getFluidState(pos).isEmpty()
                && level().getBlockState(pos).getCollisionShape(level(), pos).isEmpty();
        return Math.max(0.0, from.y - hit.getLocation().y - 0.5);
    }

    /** Light turbine smoke from the two exhausts behind the rotor mast. */
    private void emitExhaust() {
        if (random.nextFloat() > 0.35f * rotor) {
            return;
        }
        Matrix4f transform = getVehicleTransform();
        Vector3f back = transformVector(0.0f, 0.1f, -1.0f);
        float side = random.nextBoolean() ? 0.45f : -0.45f;
        Vector4f p = transformPosition(transform, side, 2.55f, -1.1f);
        Vec3 velocity = getDeltaMovement();
        level().addParticle(ParticleTypes.SMOKE, p.x(), p.y(), p.z(),
                velocity.x + back.x() * 0.08, velocity.y + back.y() * 0.08, velocity.z + back.z() * 0.08);
    }

    /** Rotor wash near the ground: dust of the block below (spray over water) blown outward under the disc. */
    private void emitDownwash() {
        if (heightAboveGround >= DOWNWASH_HEIGHT || rotor < 0.4f) {
            return;
        }
        float strength = rotor * (float) (1.0 - heightAboveGround / DOWNWASH_HEIGHT);
        double groundY = getY() - heightAboveGround;
        for (int i = 0; i < 2; i++) {
            if (random.nextFloat() > strength) {
                continue;
            }
            float angle = random.nextFloat() * Mth.TWO_PI;
            float radius = 2.0f + random.nextFloat() * 3.0f;
            double cx = Mth.cos(angle);
            double cz = Mth.sin(angle);
            double px = getX() + cx * radius;
            double pz = getZ() + cz * radius;
            BlockPos below = BlockPos.containing(px, groundY - 0.05, pz);
            double speed = 0.15 + 0.25 * strength;
            if (!level().getFluidState(below).isEmpty()) {
                level().addParticle(ParticleTypes.SPLASH, px, groundY + 0.1, pz, cx * speed, 0.05, cz * speed);
                continue;
            }
            BlockState state = level().getBlockState(below);
            if (state.isAir() || state.getRenderShape() == RenderShape.INVISIBLE) {
                continue;
            }
            level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), px, groundY + 0.1, pz,
                    cx * speed, 0.1, cz * speed);
            if (random.nextFloat() < 0.3f) {
                level().addParticle(ParticleTypes.POOF, px, groundY + 0.2, pz, cx * speed * 0.5, 0.02, cz * speed * 0.5);
            }
        }
    }
}
