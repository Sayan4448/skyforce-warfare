package com.craftostudio.skyforce.registry;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.ground.MuleEntity;
import com.craftostudio.skyforce.ground.RhinoEntity;
import com.craftostudio.skyforce.jet.FauconEntity;
import com.craftostudio.skyforce.orbital.OrbitalRemoteItem;
import immersive_aircraft.entity.misc.WeaponMount;
import immersive_aircraft.item.AircraftItem;
import immersive_aircraft.item.VehicleItem;
import immersive_aircraft.item.WeaponItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public final class SkyItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, SkyForce.MOD_ID);
    /** Creative tab order. */
    public static final List<RegistryObject<? extends Item>> ORDER = new ArrayList<>();

    // Vehicles
    public static final RegistryObject<Item> FAUCON = reg("faucon", () -> new AircraftItem(vehicle(),
            level -> new FauconEntity(SkyEntities.FAUCON.get(), level)));
    public static final RegistryObject<Item> RHINO = reg("rhino", () -> new VehicleItem(vehicle(),
            level -> new RhinoEntity(SkyEntities.RHINO.get(), level), false));
    public static final RegistryObject<Item> MULE = reg("mule", () -> new VehicleItem(vehicle(),
            level -> new MuleEntity(SkyEntities.MULE.get(), level), false));

    // Weapons mounted in IA weapon slots (WeaponRegistry key = item id)
    public static final RegistryObject<Item> JET_GUN = reg("jet_gun", () -> new WeaponItem(single(), WeaponMount.Type.FRONT));
    public static final RegistryObject<Item> MISSILE_POD = reg("missile_pod", () -> new WeaponItem(single(), WeaponMount.Type.FRONT));
    public static final RegistryObject<Item> BOMB_RACK = reg("bomb_rack", () -> new WeaponItem(single(), WeaponMount.Type.DROP));
    public static final RegistryObject<Item> FLARE_LAUNCHER = reg("flare_launcher", () -> new WeaponItem(single(), WeaponMount.Type.DROP));

    // Ammo
    public static final RegistryObject<Item> MISSILE = reg("missile", () -> new Item(new Item.Properties().stacksTo(16)));
    public static final RegistryObject<Item> BOMB = reg("bomb", () -> new Item(new Item.Properties().stacksTo(16)));
    public static final RegistryObject<Item> TANK_SHELL = reg("tank_shell", () -> new Item(new Item.Properties().stacksTo(32)));
    public static final RegistryObject<Item> FLARE_CARTRIDGE = reg("flare_cartridge", () -> new Item(new Item.Properties().stacksTo(64)));

    // Crafting parts
    public static final RegistryObject<Item> JET_ENGINE = reg("jet_engine", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> ARMOR_PLATE = reg("armor_plate", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> TANK_TRACK = reg("tank_track", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> WHEEL = reg("wheel", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> TARGETING_COMPUTER = reg("targeting_computer", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> ORBITAL_CORE = reg("orbital_core", () -> new Item(new Item.Properties().rarity(Rarity.EPIC)));

    // Orbital super-weapon
    public static final RegistryObject<Item> ORBITAL_REMOTE = reg("orbital_remote", () -> new OrbitalRemoteItem(
            new Item.Properties().durability(8).rarity(Rarity.EPIC)));

    private static Item.Properties vehicle() { return new Item.Properties().stacksTo(1); }
    private static Item.Properties single() { return new Item.Properties().stacksTo(1); }

    private static <T extends Item> RegistryObject<T> reg(String id, Supplier<T> sup) {
        RegistryObject<T> ro = ITEMS.register(id, sup);
        ORDER.add(ro);
        return ro;
    }

    private SkyItems() {}
}
