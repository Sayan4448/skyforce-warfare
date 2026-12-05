package com.craftostudio.skyforce.registry;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.heli.FrelonEntity;
import com.craftostudio.skyforce.weapon.MissileRemoteItem;
import com.craftostudio.skyforce.weapon.StrikeRemoteItem;
import com.craftostudio.skyforce.ground.HydreEntity;
import com.craftostudio.skyforce.ground.MuleEntity;
import com.craftostudio.skyforce.ground.TaureauEntity;
import com.craftostudio.skyforce.jet.CorbeauEntity;
import com.craftostudio.skyforce.jet.GerfautEntity;
import com.craftostudio.skyforce.jet.MarteauEntity;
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

import com.craftostudio.skyforce.bombs.BombItem;
import com.craftostudio.skyforce.bombs.BombType;
import com.craftostudio.skyforce.strike.AirstrikeRemoteItem;
import com.craftostudio.skyforce.guided.CruiseMissileRemoteItem;
import com.craftostudio.skyforce.guided.MirvRemoteItem;
import com.craftostudio.skyforce.space.blackhole.BlackHoleRemoteItem;
import com.craftostudio.skyforce.space.cannon.JupiterCannonRemoteItem;
import com.craftostudio.skyforce.space.meteor.MeteorRemoteItem;
import com.craftostudio.skyforce.space.mothership.MothershipRemoteItem;
import com.craftostudio.skyforce.aliens.AlienInvasionRemoteItem;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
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

    // V2 vehicles
    public static final RegistryObject<Item> GERFAUT = reg("gerfaut", () -> new AircraftItem(vehicle(),
            level -> new GerfautEntity(SkyEntities.GERFAUT.get(), level)));
    public static final RegistryObject<Item> MARTEAU = reg("marteau", () -> new AircraftItem(vehicle(),
            level -> new MarteauEntity(SkyEntities.MARTEAU.get(), level)));
    public static final RegistryObject<Item> CORBEAU = reg("corbeau", () -> new AircraftItem(vehicle(),
            level -> new CorbeauEntity(SkyEntities.CORBEAU.get(), level)));
    // V9 air
    public static final RegistryObject<Item> HARFANG = reg("harfang", () -> new AircraftItem(vehicle(),
            level -> new com.craftostudio.skyforce.jet.HarfangEntity(SkyEntities.HARFANG.get(), level)));
    public static final RegistryObject<Item> ALBATROS = reg("albatros", () -> new AircraftItem(vehicle(),
            level -> new com.craftostudio.skyforce.jet.AlbatrosEntity(SkyEntities.ALBATROS.get(), level)));
    public static final RegistryObject<Item> HYDRE = reg("hydre", () -> new VehicleItem(vehicle(),
            level -> new HydreEntity(SkyEntities.HYDRE.get(), level), false));
    public static final RegistryObject<Item> TAUREAU = reg("taureau", () -> new VehicleItem(vehicle(),
            level -> new TaureauEntity(SkyEntities.TAUREAU.get(), level), false));
    // V9 heavy tank
    public static final RegistryObject<Item> BISON = reg("bison", () -> new VehicleItem(vehicle(),
            level -> new com.craftostudio.skyforce.ground.BisonEntity(SkyEntities.BISON.get(), level), false));

    // V2 weapons
    public static final RegistryObject<Item> ROCKET_POD = reg("rocket_pod", () -> new WeaponItem(single(), WeaponMount.Type.FRONT));
    public static final RegistryObject<Item> HEAVY_GUN = reg("heavy_gun", () -> new WeaponItem(single(), WeaponMount.Type.FRONT));
    public static final RegistryObject<Item> CLUSTER_BOMB_RACK = reg("cluster_bomb_rack", () -> new WeaponItem(single(), WeaponMount.Type.DROP));
    public static final RegistryObject<Item> ORBITAL_BEACON_RACK = reg("orbital_beacon_rack", () -> new WeaponItem(
            new Item.Properties().stacksTo(1).rarity(Rarity.EPIC), WeaponMount.Type.DROP));

    // V2 ammo
    public static final RegistryObject<Item> ROCKET = reg("rocket", () -> new Item(new Item.Properties().stacksTo(32)));
    public static final RegistryObject<Item> CLUSTER_BOMB = reg("cluster_bomb", () -> new Item(new Item.Properties().stacksTo(16)));
    public static final RegistryObject<Item> ORBITAL_BEACON = reg("orbital_beacon", () -> new Item(new Item.Properties().stacksTo(4).rarity(Rarity.EPIC)));
    public static final RegistryObject<Item> ARTILLERY_SHELL = reg("artillery_shell", () -> new Item(new Item.Properties().stacksTo(16)));

    // V2 parts
    public static final RegistryObject<Item> STEALTH_PANEL = reg("stealth_panel", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> RADAR_UNIT = reg("radar_unit", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> HOWITZER_BARREL = reg("howitzer_barrel", () -> new Item(new Item.Properties()));

    // V3
    public static final RegistryObject<Item> FRELON = reg("frelon", () -> new AircraftItem(vehicle(),
            level -> new FrelonEntity(SkyEntities.FRELON.get(), level)));
    public static final RegistryObject<Item> MISSILE_REMOTE = reg("missile_remote", () -> new MissileRemoteItem(
            new Item.Properties().durability(16).rarity(Rarity.RARE)));
    public static final RegistryObject<Item> STRIKE_REMOTE = reg("strike_remote", () -> new StrikeRemoteItem(
            new Item.Properties().durability(8).rarity(Rarity.EPIC)));

    // V4: 12 special bombs (ammo for bomb racks and the airstrike remote) + airstrike remote
    public static final Map<BombType, RegistryObject<Item>> BOMBS = new EnumMap<>(BombType.class);
    static {
        for (BombType type : BombType.values()) {
            Rarity rarity = type == BombType.NUKE || type == BombType.SINGULARITY ? Rarity.EPIC : Rarity.UNCOMMON;
            BOMBS.put(type, reg(type.id(), () -> new BombItem(new Item.Properties().stacksTo(type == BombType.NUKE ? 1 : 8).rarity(rarity), type)));
        }
    }
    public static final RegistryObject<Item> AIRSTRIKE_REMOTE = reg("airstrike_remote", () -> new AirstrikeRemoteItem(
            new Item.Properties().durability(12).rarity(Rarity.EPIC)));

    // V5: space remotes (space.SpaceRemoteItem; launch() written by each module)
    public static final RegistryObject<Item> JUPITER_CANNON_REMOTE = reg("jupiter_cannon_remote", () -> new JupiterCannonRemoteItem(spaceRemote()));
    public static final RegistryObject<Item> METEOR_REMOTE = reg("meteor_remote", () -> new MeteorRemoteItem(spaceRemote()));
    public static final RegistryObject<Item> BLACK_HOLE_REMOTE = reg("black_hole_remote", () -> new BlackHoleRemoteItem(spaceRemote()));
    public static final RegistryObject<Item> MOTHERSHIP_REMOTE = reg("mothership_remote", () -> new MothershipRemoteItem(spaceRemote()));
    public static final RegistryObject<Item> CRUISE_MISSILE_REMOTE = reg("cruise_missile_remote", () -> new CruiseMissileRemoteItem(spaceRemote()));
    public static final RegistryObject<Item> MIRV_REMOTE = reg("mirv_remote", () -> new MirvRemoteItem(spaceRemote()));
    // V7: aliens module (aliens.AlienInvasionRemoteItem)
    public static final RegistryObject<Item> ALIEN_INVASION_REMOTE = reg("alien_invasion_remote", () -> new AlienInvasionRemoteItem(spaceRemote()));
    // V8: missile launcher block (launcher.*)
    public static final RegistryObject<Item> MISSILE_LAUNCHER = reg("missile_launcher",
            () -> new net.minecraft.world.item.BlockItem(SkyBlocks.MISSILE_LAUNCHER.get(), new Item.Properties()));

    private static Item.Properties vehicle() { return new Item.Properties().stacksTo(1); }
    private static Item.Properties spaceRemote() { return new Item.Properties().durability(8).rarity(Rarity.EPIC); }
    private static Item.Properties single() { return new Item.Properties().stacksTo(1); }

    private static <T extends Item> RegistryObject<T> reg(String id, Supplier<T> sup) {
        RegistryObject<T> ro = ITEMS.register(id, sup);
        ORDER.add(ro);
        return ro;
    }

    private SkyItems() {}
}
