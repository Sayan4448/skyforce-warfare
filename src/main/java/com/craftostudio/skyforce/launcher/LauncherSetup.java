package com.craftostudio.skyforce.launcher;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.weapon.MissileSalvoMessage;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/** V8 launcher messages (+ V9: the jet salvo size, the visual missile entity), on their own channel (skyforce_launcher:main) so ids never depend on other modules. */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class LauncherSetup {
    public static final String CHANNEL = SkyForce.MOD_ID + "_launcher";
    /** Set by the registry event (an entity type must be built while its registry is open). */
    public static EntityType<LauncherMissileEntity> MISSILE;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ForgeRegistries.Keys.ENTITY_TYPES, helper -> {
            MISSILE = EntityType.Builder.<LauncherMissileEntity>of(LauncherMissileEntity::new, MobCategory.MISC).sized(0.5f, 0.5f)
                    .clientTrackingRange(16).updateInterval(2).noSave().fireImmune().build("launcher_missile");
            helper.register(new ResourceLocation(SkyForce.MOD_ID, "launcher_missile"), MISSILE);
        });
    }

    @SubscribeEvent
    public static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            NetworkHandler.registerMessage(CHANNEL, LauncherFireMessage.class, LauncherFireMessage::new); // 0, c2s
            NetworkHandler.registerMessage(CHANNEL, MissileSalvoMessage.class, MissileSalvoMessage::new); // 1, c2s
        });
    }

    private LauncherSetup() {}
}
