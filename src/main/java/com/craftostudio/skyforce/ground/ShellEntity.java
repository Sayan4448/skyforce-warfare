package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.util.SkyExplosions;
import com.craftostudio.skyforce.weapon.WeaponRules;
import immersive_aircraft.entity.bullet.BulletEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Tank shell: fast, slight drop, smoke trail, explodes on impact. */
public class ShellEntity extends BulletEntity {
    private static final double GRAVITY = 0.015;
    private static final int MAX_AGE = 200;

    /** Server: the gunner who fired it, for PvP / team rules whatever the owner is (see {@link ShellRules}). */
    @Nullable private UUID gunner;

    public ShellEntity(EntityType<? extends ShellEntity> type, Level level) {
        super(type, level);
    }

    /** Downward acceleration in blocks/tick², applied on both sides so clients predict the arc. */
    protected double gravity() {
        return GRAVITY;
    }

    /** Ticks before the server removes a shell that hit nothing. */
    protected int maxAge() {
        return MAX_AGE;
    }

    protected float explosionPower() {
        return SkyConfig.SHELL_POWER.get().floatValue();
    }

    /** Server: owner = the gunner (kill credit), or the vehicle for a creative gunner; remembers the gunner. */
    public void bind(GroundVehicleEntity vehicle) {
        setOwner(GroundVehicleEntity.attacker(vehicle));
        gunner = vehicle.getGunner(0) instanceof Player player ? player.getUUID() : null;
    }

    /** Server: true if this shell may damage the entity (PvP and teams of the gunner who fired it). */
    public boolean mayHarm(Entity target) {
        if (gunner == null || !(level() instanceof ServerLevel server)) {
            return true; // fired before this rule existed, or by no player: vanilla rules only
        }
        return WeaponRules.mayHarm(server.getServer().getPlayerList().getPlayer(gunner), target);
    }

    @Override
    protected float getInertia() {
        return 1.0f; // no air drag
    }

    @Override
    protected boolean shouldBurn() {
        return false;
    }

    @Override
    public void tick() {
        setDeltaMovement(getDeltaMovement().add(0.0, -gravity(), 0.0)); // both sides, so clients predict the arc
        super.tick();
        if (level().isClientSide) {
            trail();
        } else if (tickCount > maxAge()) {
            discard();
        }
    }

    /** Client: smoke along the last move. */
    protected void trail() {
        for (int i = 0; i < 3; i++) {
            double t = i / 3.0;
            level().addParticle(ParticleTypes.SMOKE,
                    Mth.lerp(t, xo, getX()), Mth.lerp(t, yo, getY()) + 0.125, Mth.lerp(t, zo, getZ()), 0.0, 0.01, 0.0);
        }
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result); // direct-hit damage, then discard (server)
        if (!level().isClientSide) {
            Vec3 p = result.getLocation();
            detonate(p.x, p.y, p.z);
        }
    }

    /** Server: the impact explosion. */
    protected void detonate(double x, double y, double z) {
        SkyExplosions.explode(level(), this, x, y, z, explosionPower());
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (gunner != null) {
            tag.putUUID("SkyforceGunner", gunner);
        }
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        gunner = tag.hasUUID("SkyforceGunner") ? tag.getUUID("SkyforceGunner") : null;
    }
}
