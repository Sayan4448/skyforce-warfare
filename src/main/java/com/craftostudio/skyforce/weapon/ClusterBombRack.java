package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.registry.SkyEntities;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Cluster bomb rack (DROP, secondary fire key C when selected). 1 skyforce:cluster_bomb = 1 drop, 1 s between drops. The bomb
 * opens about 12 blocks above the ground (or 2 s after release) into {@link BombEntity#BOMBLETS} bomblets.
 */
public class ClusterBombRack extends BombRack {
    private static final Map<String, Integer> AMMO = Map.of("skyforce:cluster_bomb", 1);
    public static final int COOLDOWN = 20;

    public ClusterBombRack(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public WeaponGroup group() {
        return WeaponGroup.CLUSTER;
    }

    @Override
    protected Map<String, Integer> ammo() {
        return AMMO;
    }

    @Nullable
    @Override
    protected Entity createStore(Level level) {
        BombEntity bomb = SkyEntities.BOMB.get().create(level);
        if (bomb != null) bomb.setCluster(true);
        return bomb;
    }
}
