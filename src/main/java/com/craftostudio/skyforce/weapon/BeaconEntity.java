package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.orbital.OrbitalStrikeEntity;
import com.craftostudio.skyforce.orbital.OrbitalTimeline;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Orbital beacon: a blinking red capsule that whistles down, falls through mobs and vehicles, and calls an orbital
 * strike where it lands. The strike's owner is the gunner who dropped it, resolved among online players at impact, so
 * every orbital protection (PvP, teams, claims, fail-closed owner) applies; with no such player there is no strike.
 */
public class BeaconEntity extends FallingOrdnance {
    public static final int BLINK_PERIOD = 10;
    private static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(1.0f, 0.1f, 0.05f), 1.6f);

    public BeaconEntity(EntityType<? extends BeaconEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected int maxAge() {
        return 900; // a beacon lost in the void gives up after 45 s
    }

    @Override
    protected float whistleVolume() {
        return 5.0f;
    }

    @Override
    protected float whistlePitch() {
        return 1.35f;
    }

    // It marks the ground: mobs and vehicles in the way do not stop it.
    @Override
    protected boolean canHitEntity(Entity target) {
        return false;
    }

    @Override
    public boolean ignoreExplosion() {
        return true;
    }

    /** Client: true while the red light is on (first half of each blink period). */
    public boolean isLightOn(float partialTick) {
        return (tickCount + partialTick) % BLINK_PERIOD < BLINK_PERIOD * 0.5f;
    }

    @Override
    protected void clientTick() {
        double y = getY() + getBbHeight() * 0.5;
        level().addParticle(RED, true, getX(), y, getZ(), 0.0, 0.0, 0.0);
        if (tickCount % BLINK_PERIOD == 0) {
            for (int i = 0; i < 6; i++) {
                level().addParticle(RED, true, getX() + (random.nextDouble() - 0.5) * 0.6, y + (random.nextDouble() - 0.5) * 0.6,
                        getZ() + (random.nextDouble() - 0.5) * 0.6, 0.0, 0.0, 0.0);
            }
            level().playLocalSound(getX(), y, getZ(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.NEUTRAL, 2.0f, 1.8f, false);
        }
    }

    @Override
    protected void detonate(HitResult result) {
        if (!(level() instanceof ServerLevel server)) return;
        Vec3 at = result.getLocation();
        ServerPlayer gunner = WeaponRules.gunner(this);
        // A strike where entities do not tick would never run (same rule as the orbital remote).
        if (gunner == null || !server.isPositionEntityTicking(BlockPos.containing(at))) {
            server.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.3, at.z, 8, 0.2, 0.2, 0.2, 0.01);
            server.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 1.0f, 1.0f);
            if (gunner != null) {
                gunner.displayClientMessage(Component.translatable("message.skyforce.beacon.lost").withStyle(ChatFormatting.GRAY), true);
            }
            discard();
            return;
        }
        OrbitalStrikeEntity strike = OrbitalStrikeEntity.spawn(server, at, gunner);
        double danger = strike.getRadius() + 4.0;
        if (gunner.level() == server && gunner.position().distanceToSqr(at) < danger * danger) {
            gunner.displayClientMessage(Component.translatable("message.skyforce.orbital.danger").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), true);
        } else {
            int seconds = Math.round(OrbitalTimeline.BEAM_LAND / 20f);
            gunner.displayClientMessage(Component.translatable("message.skyforce.orbital.locked", seconds).withStyle(ChatFormatting.GOLD), true);
        }
        discard();
    }
}
