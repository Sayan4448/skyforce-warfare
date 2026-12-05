package com.craftostudio.skyforce.aliens;

import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceBlast;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Objects;

/**
 * Small saucer of the invasion swarm: flies out of the wormhole into a formation slot and fires plasma bolts (direct
 * hits through the SpaceBlast gates, no crater). Precise mode: a tight ring over the tripod's foe, every drone on the
 * same foe. Wide mode: a wide ring over the whole area, each drone on its own nearest foe, burning bolts.
 */
public class AlienDroneEntity extends AlienEntity {
    /** Ticks a bolt stays drawn (client). */
    public static final int BOLT_TICKS = 4;
    private static final double MAX_SPEED = 0.55, SHOT_RANGE = 40.0;
    private static final DustParticleOptions BOLT = new DustParticleOptions(new Vector3f(0.35f, 1.0f, 0.45f), 1.4f);

    private int cooldown = 40;
    private Vec3 velocity = Vec3.ZERO;

    public AlienDroneEntity(EntityType<? extends AlienDroneEntity> type, Level level) {
        super(type, level);
        xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 24.0).add(Attributes.ARMOR, 4.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FOLLOW_RANGE, 48.0).add(Attributes.FLYING_SPEED, 0.6);
    }

    @Override
    protected double scanRadius() {
        return SHOT_RANGE;
    }

    /** Precise: everyone on the nearest tripod's foe (focus fire); wide: its own nearest foe. */
    @Nullable
    @Override
    protected LivingEntity scan(ServerLevel level) {
        if (!wide()) {
            ServerPlayer owner = owner(level);
            for (AlienTripodEntity t : level.getEntitiesOfClass(AlienTripodEntity.class, getBoundingBox().inflate(64.0))) {
                // only our own squad's tripod, and its foe must pass our own owner/PvP/leash checks
                if (t.foe != null && Objects.equals(t.ownerId(), ownerId()) && isFoe(owner, t.foe)) return t.foe;
            }
        }
        return super.scan(level);
    }

    @Override
    protected void fightTick(ServerLevel level) {
        int count = Math.max(1, AlienInvasionRemoteItem.droneCount(power(), wide() ? MODE_WIDE : MODE_PRECISE));
        double angle = slot * (Math.PI * 2.0 / count) + tickCount * (wide() ? 0.01 : 0.03);
        Vec3 pivot = !wide() && foe != null ? foe.position() : center;
        double ring = wide() ? AlienInvasionRemoteItem.areaRadius(power()) * 0.7 : 7.0;
        double x = pivot.x + Math.cos(angle) * ring, z = pivot.z + Math.sin(angle) * ring;
        double y = Math.max(pivot.y, groundY(x, z)) + 9.0 + (slot % 3) * 2.0 + Math.sin(tickCount * 0.1 + slot) * 0.6;
        fly(new Vec3(x, y, z));
        Vec3 at = foe != null ? foe.getBoundingBox().getCenter() : orderPoint; // V9: an ordered point is fired at too
        if (at != null) turnToward(at, 8.0f);
        if (--cooldown <= 0 && at != null) {
            cooldown = 35 + random.nextInt(30);
            shoot(level, at);
        }
    }

    @Override
    protected boolean leaveTick(ServerLevel level) {
        fly(home);
        return position().distanceTo(home) < 2.0;
    }

    /** Steers toward {@code goal} (capped speed and acceleration); never into a block nor where entities do not tick. */
    private void fly(Vec3 goal) {
        Vec3 want = goal.subtract(position());
        double d = want.length();
        if (d > MAX_SPEED) want = want.scale(MAX_SPEED / d);
        velocity = velocity.add(want.subtract(velocity).scale(0.15));
        Vec3 next = position().add(velocity);
        if (!entityTicking(next) || !level().noCollision(this, getBoundingBox().move(velocity))) {
            // nudge up only into free space; under a ceiling just hold still
            boolean up = level().noCollision(this, getBoundingBox().move(0, 0.05, 0));
            velocity = up ? velocity.scale(0.3).add(0, 0.05, 0) : Vec3.ZERO;
            next = up ? position().add(0, 0.05, 0) : position();
        }
        setPos(next.x, next.y, next.z);
    }

    private void shoot(ServerLevel level, Vec3 to) {
        Vec3 from = position().add(0, -0.2, 0);
        if (from.distanceTo(to) > SHOT_RANGE) return;
        Vec3 hit = clip(from, to);
        boolean clear = hit.distanceToSqr(to) < 1.0;
        markShot();
        setAim(hit);
        level.playSound(null, from.x, from.y, from.z, SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.HOSTILE, 1.5f, 1.8f);
        Vec3 step = hit.subtract(from).scale(1.0 / 8.0);
        for (int i = 1; i <= 8; i++) {
            Vec3 p = from.add(step.scale(i));
            level.sendParticles(BOLT, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        // the bolt ends on the foe, or splashes on the block in the way
        directHit(level, clear ? to : hit, clear ? 1.5f : 2.0f, SpaceBlast.damage(wide() ? 5.0f : 7.0f, power()), wide());
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel level) {
            SpaceBlast.start(level, position(), null, this, 1, SpaceBlast.spec(3.0f).noBlocks().style(SpaceBlast.STYLE_ALIEN)
                    .sound(SkySounds.PLASMA_IMPACT.get(), 2.0f, 1.3f, 0.5f));
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.BEACON_AMBIENT;
    }

    @Override
    public int getAmbientSoundInterval() {
        return 120;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SHULKER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.GENERIC_EXPLODE;
    }

    @Override
    public float getVoicePitch() {
        return 1.6f + Mth.sin(getId()) * 0.1f;
    }
}
