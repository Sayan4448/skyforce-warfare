package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.weapon.MissileEntity;
import com.craftostudio.skyforce.weapon.TvMissileEntity;
import com.craftostudio.skyforce.weapon.WeaponRules;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * EMP: a blue wave out to R (32) in 0.75 s. Every vehicle it reaches (except the one carrying the owner, and vehicles
 * carrying players he may not harm) loses its engines and weapons for {@link EmpEffect#DURATION} ticks and its HUD is
 * scrambled; guided missiles in the area are fried, with the same owner / PvP rules. No damage, no blocks.
 */
final class EmpBehavior extends BombBehavior {
    private static final int WAVE_TICKS = 15;

    private final Wave wave = new Wave();

    EmpBehavior(BombEffectEntity fx) {
        super(fx);
    }

    @Override
    void tick(ServerLevel level, @Nullable ServerPlayer owner, int age) {
        Vec3 c = center();
        float r = radius();
        if (age == 0) {
            fx.sound(level, c, SkySounds.EMP_BURST.get(), 8.0f, 1.0f, 400.0);
            fx.sound(level, c, SoundEvents.BEACON_DEACTIVATE, 4.0f, 0.6f, 0.0);
        }
        Explosion blast = fx.armed(level, owner);
        if (blast == null || owner == null || age > WAVE_TICKS + 1) return;
        float front = r * Math.min(1.0f, (age + 1) / (float) WAVE_TICKS);
        // one pass through the Detonate hook (BombRules.targets) for vehicles and missiles alike
        wave.step(level, fx, blast, c, front, (e, d) -> {
            if (e instanceof MissileEntity missile) {
                fry(level, owner, missile);
                return;
            }
            if (!(e instanceof VehicleEntity vehicle) || e.isPassenger()) return;
            if (owner.getRootVehicle() == vehicle || !BombRules.mayAffect(owner, vehicle)) return;
            EmpEffect.apply(level, vehicle, EmpEffect.DURATION);
            Vec3 p = vehicle.getBoundingBox().getCenter();
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 30, vehicle.getBbWidth() * 0.5, 0.6, vehicle.getBbWidth() * 0.5, 0.4);
        });
    }

    /**
     * A guided missile caught by the front loses its electronics, like the vehicles: never the owner's own missiles,
     * nor those of a player he may not harm (PvP off, teams). Not the TV missile either: its pilot's camera rides it.
     */
    private static void fry(ServerLevel level, ServerPlayer owner, MissileEntity missile) {
        if (missile instanceof TvMissileEntity || !missile.isAlive()) return;
        ServerPlayer gunner = WeaponRules.gunner(missile);
        if (gunner == owner || gunner != null && !BombRules.mayAffect(owner, gunner)) return;
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, missile.getX(), missile.getY(), missile.getZ(), 12, 0.3, 0.3, 0.3, 0.3);
        level.sendParticles(ParticleTypes.SMOKE, missile.getX(), missile.getY(), missile.getZ(), 6, 0.2, 0.2, 0.2, 0.02);
        missile.discard();
    }

    @Override
    boolean finished(int age) {
        return age > WAVE_TICKS + 10;
    }
}
