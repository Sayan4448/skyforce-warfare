package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.weapon.client.BBProjectileRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GroundClientSetup {
    private static final ResourceLocation ARTILLERY_SHELL_MODEL = new ResourceLocation(SkyForce.MOD_ID, "artillery_shell_projectile");

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SkyEntities.RHINO.get(), RhinoRenderer::new);
        event.registerEntityRenderer(SkyEntities.BISON.get(), BisonRenderer::new);
        event.registerEntityRenderer(SkyEntities.MULE.get(), MuleRenderer::new);
        event.registerEntityRenderer(SkyEntities.HYDRE.get(), HydreRenderer::new);
        event.registerEntityRenderer(SkyEntities.TAUREAU.get(), TaureauRenderer::new);
        event.registerEntityRenderer(SkyEntities.TANK_SHELL.get(), ShellRenderer::new);
        // weapon.client's projectile renderer: nose along the flight path, nothing drawn while the model is missing
        event.registerEntityRenderer(SkyEntities.ARTILLERY_SHELL.get(), ctx -> new BBProjectileRenderer<>(ctx, ARTILLERY_SHELL_MODEL, (shell, partialTick) -> {
            Vec3 v = shell.getDeltaMovement();
            return v.lengthSqr() < 1.0e-6 ? null : v.normalize();
        }, 0.0f));
    }

    @SubscribeEvent
    public static void registerOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("turret_hud", TurretHud::render);
    }

    private GroundClientSetup() {}
}
