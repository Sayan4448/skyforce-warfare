package com.craftostudio.skyforce.weapon;

import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.bullet.BulletEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import org.joml.Vector4f;

import java.util.List;
import java.util.Map;

/**
 * Heavy rotary cannon (FRONT, primary fire key F, ground attack): 20 rounds per second, 1 gunpowder = 30 rounds, deep
 * cannon_burst. Each round bursts on impact: a small blast (no block damage) that splashes nearby mobs and vehicles.
 * The burst runs from {@link WeaponRules#onImpact} once the PvP / team rules let the round through.
 */
public class HeavyGun extends GunWeapon {
    private static final Map<String, Integer> AMMO = Map.of("minecraft:gunpowder", 30);
    private static final String ROUND_TAG = "skyforce_heavy_round";
    private static final int INTERVAL = 1;
    private static final float SPLASH_RADIUS = 1.6f;
    private static final float SPLASH_DAMAGE = 3.0f;
    // A mob hit by the stream takes a round every 3 ticks instead of every 10 (vanilla hurt cooldown); players keep vanilla.
    private static final int MOB_HIT_EVERY = 3;

    public HeavyGun(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
    }

    @Override
    public int getCooldown() {
        return INTERVAL;
    }

    @Override
    protected Map<String, Integer> ammo() {
        return AMMO;
    }

    @Override
    protected float damage() {
        return 6.0f;
    }

    @Override
    protected float velocity() {
        return 5.5f;
    }

    @Override
    protected float spread() {
        return 1.4f;
    }

    @Override
    protected float soundVolume() {
        return 2.2f;
    }

    @Override
    protected float soundPitch() {
        return 0.6f + getEntity().level().random.nextFloat() * 0.08f; // deep growl
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return modelPoint(0.0f, 0.0f, 0.8f);
    }

    @Override
    protected float getBarrelLength() {
        return modelLength(0.8f);
    }

    @Override
    protected void configure(BulletEntity bullet) {
        bullet.getPersistentData().putBoolean(ROUND_TAG, true); // server-only tag
    }

    /** Server: true for a round fired by a heavy gun. */
    static boolean isRound(Entity projectile) {
        return projectile.getPersistentData().getBoolean(ROUND_TAG);
    }

    /**
     * Server, before the round's own hit: sparks and debris, a quiet crack, a short hurt cooldown on a hit mob, and a
     * small splash on mobs and vehicles around (never the shooter's own vehicle or crew, nor riders of a vehicle).
     * Protection mods get the usual explosion start and detonate hooks; the Detonate hook also applies the gunner's
     * PvP rules ({@link WeaponRules#onDetonate}).
     */
    static void burst(ServerLevel level, Projectile round, HitResult hit) {
        Vec3 at = hit.getLocation();
        level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
        level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 4, 0.2, 0.2, 0.2, 0.02);
        if (hit instanceof BlockHitResult bh) {
            BlockState state = level.getBlockState(bh.getBlockPos());
            if (!state.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.x, at.y, at.z, 6, 0.15, 0.15, 0.15, 0.1);
        }
        if (level.random.nextFloat() < 0.3f) {
            level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.NEUTRAL, 0.5f, 1.7f + level.random.nextFloat() * 0.2f);
        }

        Entity direct = hit instanceof EntityHitResult eh ? eh.getEntity() : null;
        // LivingEntity.hurt sets the cooldown to 20 and refuses a weaker hit while it is above 10.
        if (direct instanceof LivingEntity living && !(direct instanceof Player)
                && living.invulnerableTime > 10 && living.invulnerableTime <= 20 - MOB_HIT_EVERY) {
            living.invulnerableTime = 10;
        }

        Explosion blast = new Explosion(level, round, at.x, at.y, at.z, SPLASH_RADIUS, false, Explosion.BlockInteraction.KEEP);
        if (ForgeEventFactory.onExplosionStart(level, blast)) return;
        Entity owner = round.getOwner();
        Entity ownRoot = owner == null ? null : owner.getRootVehicle();
        List<Entity> targets = level.getEntities(round, new AABB(at, at).inflate(SPLASH_RADIUS), e -> e != direct && e.isAlive()
                && !e.isSpectator() && (e instanceof VehicleEntity || e instanceof LivingEntity && !(e.getVehicle() instanceof VehicleEntity))
                && e.getRootVehicle() != ownRoot && e.getBoundingBox().distanceToSqr(at) <= SPLASH_RADIUS * SPLASH_RADIUS);
        if (targets.isEmpty()) return;
        ForgeEventFactory.onExplosionDetonate(level, blast, targets, SPLASH_RADIUS * 2.0);
        DamageSource source = level.damageSources().explosion(round, owner);
        for (Entity e : targets) e.hurt(source, SPLASH_DAMAGE);
    }
}
