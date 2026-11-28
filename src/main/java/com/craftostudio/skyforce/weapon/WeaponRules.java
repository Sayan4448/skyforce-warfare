package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyEntities;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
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
        if (projectile instanceof Projectile p) p.setOwner(owner(vehicle, gunner));
        if (gunner != null) projectile.getPersistentData().putUUID(GUNNER_TAG, gunner.getUUID());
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
        return e instanceof MissileEntity || e instanceof BombEntity || e.getType() == SkyEntities.JET_BULLET.get();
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
        if (!(event.getRayTraceResult() instanceof EntityHitResult hit)) return;
        Player[] gunner = new Player[1];
        if (tagged(event.getProjectile(), gunner) && !mayHarm(gunner[0], hit.getEntity())) {
            event.setImpactResult(ProjectileImpactEvent.ImpactResult.SKIP_ENTITY); // fly through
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
