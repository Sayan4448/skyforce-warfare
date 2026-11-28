package com.craftostudio.skyforce.weapon;

import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector4f;

import java.util.Map;

/** Fast-firing nose cannon (FRONT, primary fire key F). 1 gunpowder = 24 rounds, about 10 rounds per second. */
public class JetGun extends GunWeapon {
    private static final Map<String, Integer> AMMO = Map.of("minecraft:gunpowder", 24);
    private static final int INTERVAL = 2;          // ticks between rounds

    public JetGun(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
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
        return 4.0f;
    }

    @Override
    protected float velocity() {
        return 5.0f;
    }

    @Override
    protected float spread() {
        return 0.75f;
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return modelPoint(0.0f, 0.0f, 0.4f);
    }

    @Override
    protected float getBarrelLength() {
        return modelLength(0.6f);
    }
}
