package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.SkyForce;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Same PvP / team rules as weapon.WeaponRules, for tank and artillery shells: no damage to a player the gunner may not
 * harm, nor to a vehicle carrying one, whoever owns the shell (a creative gunner's shells are owned by the vehicle).
 * Server side: shells only remember their gunner there.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShellRules {
    @SubscribeEvent
    public static void onImpact(ProjectileImpactEvent event) {
        if (event.getProjectile() instanceof ShellEntity shell && !shell.level().isClientSide
                && event.getRayTraceResult() instanceof EntityHitResult hit && !shell.mayHarm(hit.getEntity())) {
            event.setImpactResult(ProjectileImpactEvent.ImpactResult.SKIP_ENTITY); // fly through
        }
    }

    @SubscribeEvent
    public static void onDetonate(ExplosionEvent.Detonate event) {
        Entity source = event.getExplosion().getDirectSourceEntity();
        if (source instanceof ShellEntity shell && !shell.level().isClientSide) {
            event.getAffectedEntities().removeIf(e -> !shell.mayHarm(e));
        }
    }

    private ShellRules() {}
}
