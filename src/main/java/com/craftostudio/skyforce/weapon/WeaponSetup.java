package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.WeaponRegistry;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/** Registers the weapon module's IA weapons (keyed by item id) and network messages, on both sides. */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WeaponSetup {
    @SubscribeEvent
    public static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            WeaponRegistry.register(SkyItems.JET_GUN.getId(), JetGun::new);
            WeaponRegistry.register(SkyItems.MISSILE_POD.getId(), MissileLauncher::new);
            WeaponRegistry.register(SkyItems.BOMB_RACK.getId(), BombRack::new);
            WeaponRegistry.register(SkyItems.FLARE_LAUNCHER.getId(), FlareLauncher::new);
            WeaponRegistry.register(SkyItems.ROCKET_POD.getId(), RocketPod::new);
            WeaponRegistry.register(SkyItems.HEAVY_GUN.getId(), HeavyGun::new);
            WeaponRegistry.register(SkyItems.CLUSTER_BOMB_RACK.getId(), ClusterBombRack::new);
            WeaponRegistry.register(SkyItems.ORBITAL_BEACON_RACK.getId(), OrbitalBeaconRack::new);
            // Every weapon message, here only, in this fixed order: ids on skyforce:main follow registration order.
            NetworkHandler.registerMessage(SkyForce.MOD_ID, LockTargetMessage.class, LockTargetMessage::new);
            NetworkHandler.registerMessage(SkyForce.MOD_ID, SkyFireMessage.class, SkyFireMessage::new);
            // V3: missile remote (c2s keys, s2c camera) and strike remote (s2c marker)
            NetworkHandler.registerMessage(SkyForce.MOD_ID, TvMissileControlMessage.class, TvMissileControlMessage::new);
            NetworkHandler.registerMessage(SkyForce.MOD_ID, TvMissileViewMessage.class, TvMissileViewMessage::new);
            NetworkHandler.registerMessage(SkyForce.MOD_ID, StrikeMarkerMessage.class, StrikeMarkerMessage::new);
        });
    }

    private WeaponSetup() {}
}
