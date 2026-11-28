package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyEntities;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Who a skyforce projectile belongs to, and whom it may hurt.
 * <p>
 * The projectile owner is the gunner, so vanilla applies PvP / team rules and credits kills. A creative gunner is
 * replaced by the vehicle, because IA deletes any vehicle hit by a creative player. Every projectile also remembers its
 * gunner (server-only tag), and the two event hooks below apply the same rules whatever the owner: no damage to a
 * player the gunner may not harm, nor to a vehicle carrying one (direct hits pass through, blasts skip them).
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WeaponRules {
    private static final String GUNNER_TAG = "skyforce_gunner";

    /** Owner to give a projectile: the gunner, or the vehicle for a creative (or missing) gunner. */
    public static Entity owner(VehicleEntity vehicle, @Nullable Player gunner) {
        return gunner != null && !gunner.getAbilities().instabuild ? gunner : vehicle;
    }

    /** Server: sets the owner and remembers the gunner on a freshly built projectile. */
    public static void bind(Entity projectile, VehicleEntity vehicle, @Nullable Player gunner) {
        bind(projectile, owner(vehicle, gunner), gunner);
    }

    /**
     * Server: a projectile fired by a player without a vehicle (remotes). He is its owner, except in creative: no owner
     * then, or IA would delete every vehicle it hits. The gunner tag keeps his PvP rules either way.
     */
    public static void bindPlayer(Entity projectile, Player player) {
        bind(projectile, player.getAbilities().instabuild ? null : player, player);
    }

    private static void bind(Entity projectile, @Nullable Entity owner, @Nullable Player gunner) {
        if (projectile instanceof Projectile p) p.setOwner(owner);
        if (gunner != null) projectile.getPersistentData().putUUID(GUNNER_TAG, gunner.getUUID());
    }

    /** Server: a sub-munition gets the owner and the gunner of its carrier. */
    public static void inherit(Entity carrier, Entity child) {
        if (carrier instanceof Projectile from && child instanceof Projectile to) to.setOwner(from.getOwner());
        if (carrier.getPersistentData().hasUUID(GUNNER_TAG)) {
            child.getPersistentData().putUUID(GUNNER_TAG, carrier.getPersistentData().getUUID(GUNNER_TAG));
        }
    }

    /** Server: the online player who fired this projectile, or null (unknown, offline, or client side). */
    @Nullable
    public static ServerPlayer gunner(Entity projectile) {
        if (!(projectile.level() instanceof ServerLevel server) || !projectile.getPersistentData().hasUUID(GUNNER_TAG)) return null;
        return server.getServer().getPlayerList().getPlayer(projectile.getPersistentData().getUUID(GUNNER_TAG));
    }

    /** True if the gunner may damage this entity. A null gunner (unknown or offline) may not harm players. */
    public static boolean mayHarm(@Nullable Player gunner, Entity target) {
        if (target instanceof Player p) return mayHarmPlayer(gunner, p);
        if (target instanceof VehicleEntity) {
            for (Entity passenger : target.getIndirectPassengers()) {
                if (passenger instanceof Player p && !mayHarmPlayer(gunner, p)) return false;
            }
        }
        return true;
    }

    // ServerPlayer.canHarmPlayer checks the server PvP setting and teams; on the client only teams are known.
    private static boolean mayHarmPlayer(@Nullable Player gunner, Player target) {
        return gunner != null && (gunner == target || gunner.canHarmPlayer(target));
    }

    private static boolean isOurs(Entity e) {
        return e instanceof MissileEntity || e instanceof RocketEntity || e instanceof FallingOrdnance
                || e.getType() == SkyEntities.JET_BULLET.get();
    }

    /** Server: true if the projectile carries a gunner tag; {@code out[0]} receives the online gunner or null. */
    private static boolean tagged(Entity projectile, Player[] out) {
        if (!isOurs(projectile) || !(projectile.level() instanceof ServerLevel server)) return false;
        if (!projectile.getPersistentData().hasUUID(GUNNER_TAG)) return false;
        UUID id = projectile.getPersistentData().getUUID(GUNNER_TAG);
        out[0] = server.getServer().getPlayerList().getPlayer(id);
        return true;
    }

    @SubscribeEvent
    public static void onImpact(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        Player[] gunner = new Player[1];
        if (!tagged(projectile, gunner)) return;
        HitResult hit = event.getRayTraceResult();
        if (hit instanceof EntityHitResult entityHit && !mayHarm(gunner[0], entityHit.getEntity())) {
            event.setImpactResult(ProjectileImpactEvent.ImpactResult.SKIP_ENTITY); // fly through
            return;
        }
        if (event.getImpactResult() == ProjectileImpactEvent.ImpactResult.DEFAULT && HeavyGun.isRound(projectile)) {
            HeavyGun.burst((ServerLevel) projectile.level(), projectile, hit);
        }
    }

    @SubscribeEvent
    public static void onDetonate(ExplosionEvent.Detonate event) {
        Entity source = event.getExplosion().getDirectSourceEntity();
        Player[] gunner = new Player[1];
        if (source != null && tagged(source, gunner)) {
            event.getAffectedEntities().removeIf(e -> !mayHarm(gunner[0], e));
        }
    }

    private WeaponRules() {}
}
