package com.craftostudio.skyforce;

import com.craftostudio.skyforce.config.SkyClientConfig;
import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkyItems;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.registry.SkyTabs;
import com.mojang.logging.LogUtils;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * SkyForce Warfare: Immersive Aircraft addon (jets, ground vehicles, weapons, orbital strike).
 * Feature modules (jet, ground, weapon, orbital) register their IA hooks, messages, renderers and
 * keys themselves through their own @Mod.EventBusSubscriber classes.
 */
@Mod(SkyForce.MOD_ID)
public final class SkyForce {
    public static final String MOD_ID = "skyforce";
    public static final Logger LOGGER = LogUtils.getLogger();

    public SkyForce() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        SkyEntities.ENTITIES.register(bus);
        SkyItems.ITEMS.register(bus);
        SkySounds.SOUNDS.register(bus);
        SkyTabs.TABS.register(bus);
        com.craftostudio.skyforce.registry.SkyBlocks.BLOCKS.register(bus);
        com.craftostudio.skyforce.registry.SkyBlocks.BLOCK_ENTITIES.register(bus);
        com.craftostudio.skyforce.registry.SkyBlocks.MENUS.register(bus);
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, SkyConfig.SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, SkyClientConfig.SPEC);
        // IA statics (WeaponRegistry, NetworkHandler...) must NOT be touched here: CONSTRUCT runs mods in parallel.
        bus.addListener(this::commonSetup);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> LOGGER.info("SkyForce Warfare loaded on top of Immersive Aircraft"));
    }
}
