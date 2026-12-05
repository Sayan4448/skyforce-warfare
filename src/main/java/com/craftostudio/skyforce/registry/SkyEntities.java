package com.craftostudio.skyforce.registry;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.BombEffectEntity;
import com.craftostudio.skyforce.bombs.HeavyBombEntity;
import com.craftostudio.skyforce.strike.StrikePlaneEntity;
import com.craftostudio.skyforce.ground.ArtilleryShellEntity;
import com.craftostudio.skyforce.heli.FrelonEntity;
import com.craftostudio.skyforce.weapon.TvMissileEntity;
import com.craftostudio.skyforce.ground.HydreEntity;
import com.craftostudio.skyforce.ground.MuleEntity;
import com.craftostudio.skyforce.ground.TaureauEntity;
import com.craftostudio.skyforce.jet.CorbeauEntity;
import com.craftostudio.skyforce.jet.GerfautEntity;
import com.craftostudio.skyforce.jet.MarteauEntity;
import com.craftostudio.skyforce.weapon.BeaconEntity;
import com.craftostudio.skyforce.weapon.BombletEntity;
import com.craftostudio.skyforce.weapon.RocketEntity;
import com.craftostudio.skyforce.ground.RhinoEntity;
import com.craftostudio.skyforce.ground.ShellEntity;
import com.craftostudio.skyforce.jet.FauconEntity;
import com.craftostudio.skyforce.orbital.OrbitalStrikeEntity;
import com.craftostudio.skyforce.weapon.BombEntity;
import com.craftostudio.skyforce.weapon.FlareEntity;
import com.craftostudio.skyforce.weapon.MissileEntity;
import com.craftostudio.skyforce.guided.CruiseMissileEntity;
import com.craftostudio.skyforce.guided.MirvMissileEntity;
import com.craftostudio.skyforce.guided.WarheadEntity;
import com.craftostudio.skyforce.space.blackhole.BlackHoleEntity;
import com.craftostudio.skyforce.space.cannon.PlasmaBallEntity;
import com.craftostudio.skyforce.space.meteor.MeteorEntity;
import com.craftostudio.skyforce.space.mothership.MothershipEntity;
import com.craftostudio.skyforce.space.WormholeEntity;
import com.craftostudio.skyforce.aliens.AlienDroneEntity;
import com.craftostudio.skyforce.aliens.AlienTripodEntity;
import immersive_aircraft.entity.bullet.BulletEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class SkyEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, SkyForce.MOD_ID);

    // Vehicles. Terrain collision uses these sizes; projectile hits use the JSON boundingBoxes.
    public static final RegistryObject<EntityType<FauconEntity>> FAUCON = ENTITIES.register("faucon", () -> EntityType.Builder
            .<FauconEntity>of(FauconEntity::new, MobCategory.MISC).sized(3.0f, 1.5f).clientTrackingRange(16).fireImmune()
            .build(SkyForce.MOD_ID + ":faucon"));
    public static final RegistryObject<EntityType<RhinoEntity>> RHINO = ENTITIES.register("rhino", () -> EntityType.Builder
            .<RhinoEntity>of(RhinoEntity::new, MobCategory.MISC).sized(3.6f, 2.2f).clientTrackingRange(12).fireImmune()
            .build(SkyForce.MOD_ID + ":rhino"));
    public static final RegistryObject<EntityType<MuleEntity>> MULE = ENTITIES.register("mule", () -> EntityType.Builder
            .<MuleEntity>of(MuleEntity::new, MobCategory.MISC).sized(2.6f, 1.8f).clientTrackingRange(12)
            .build(SkyForce.MOD_ID + ":mule"));

    // Projectiles. Guided / fast ones need updateInterval(1).
    public static final RegistryObject<EntityType<ShellEntity>> TANK_SHELL = ENTITIES.register("tank_shell", () -> EntityType.Builder
            .<ShellEntity>of(ShellEntity::new, MobCategory.MISC).sized(0.25f, 0.25f).clientTrackingRange(12).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":tank_shell"));
    public static final RegistryObject<EntityType<MissileEntity>> MISSILE = ENTITIES.register("missile", () -> EntityType.Builder
            .<MissileEntity>of(MissileEntity::new, MobCategory.MISC).sized(0.4f, 0.4f).clientTrackingRange(16).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":missile"));
    public static final RegistryObject<EntityType<BombEntity>> BOMB = ENTITIES.register("bomb", () -> EntityType.Builder
            .<BombEntity>of(BombEntity::new, MobCategory.MISC).sized(0.5f, 0.5f).clientTrackingRange(16).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":bomb"));
    public static final RegistryObject<EntityType<FlareEntity>> FLARE = ENTITIES.register("flare", () -> EntityType.Builder
            .<FlareEntity>of(FlareEntity::new, MobCategory.MISC).sized(0.25f, 0.25f).clientTrackingRange(12).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":flare"));
    // V2 vehicles
    public static final RegistryObject<EntityType<GerfautEntity>> GERFAUT = ENTITIES.register("gerfaut", () -> EntityType.Builder
            .<GerfautEntity>of(GerfautEntity::new, MobCategory.MISC).sized(3.4f, 1.7f).clientTrackingRange(16).fireImmune()
            .build(SkyForce.MOD_ID + ":gerfaut"));
    public static final RegistryObject<EntityType<MarteauEntity>> MARTEAU = ENTITIES.register("marteau", () -> EntityType.Builder
            .<MarteauEntity>of(MarteauEntity::new, MobCategory.MISC).sized(3.4f, 1.9f).clientTrackingRange(16).fireImmune()
            .build(SkyForce.MOD_ID + ":marteau"));
    public static final RegistryObject<EntityType<CorbeauEntity>> CORBEAU = ENTITIES.register("corbeau", () -> EntityType.Builder
            .<CorbeauEntity>of(CorbeauEntity::new, MobCategory.MISC).sized(3.8f, 1.4f).clientTrackingRange(16).fireImmune()
            .build(SkyForce.MOD_ID + ":corbeau"));
    // V9 air
    public static final RegistryObject<EntityType<com.craftostudio.skyforce.jet.HarfangEntity>> HARFANG = ENTITIES.register("harfang", () -> EntityType.Builder
            .<com.craftostudio.skyforce.jet.HarfangEntity>of(com.craftostudio.skyforce.jet.HarfangEntity::new, MobCategory.MISC).sized(3.4f, 1.7f).clientTrackingRange(16).fireImmune()
            .build(SkyForce.MOD_ID + ":harfang"));
    public static final RegistryObject<EntityType<com.craftostudio.skyforce.jet.AlbatrosEntity>> ALBATROS = ENTITIES.register("albatros", () -> EntityType.Builder
            .<com.craftostudio.skyforce.jet.AlbatrosEntity>of(com.craftostudio.skyforce.jet.AlbatrosEntity::new, MobCategory.MISC).sized(4.0f, 3.2f).clientTrackingRange(16).fireImmune()
            .build(SkyForce.MOD_ID + ":albatros"));
    public static final RegistryObject<EntityType<HydreEntity>> HYDRE = ENTITIES.register("hydre", () -> EntityType.Builder
            .<HydreEntity>of(HydreEntity::new, MobCategory.MISC).sized(3.6f, 2.4f).clientTrackingRange(12).fireImmune()
            .build(SkyForce.MOD_ID + ":hydre"));
    public static final RegistryObject<EntityType<TaureauEntity>> TAUREAU = ENTITIES.register("taureau", () -> EntityType.Builder
            .<TaureauEntity>of(TaureauEntity::new, MobCategory.MISC).sized(3.6f, 2.4f).clientTrackingRange(12).fireImmune()
            .build(SkyForce.MOD_ID + ":taureau"));
    // V9 heavy tank
    public static final RegistryObject<EntityType<com.craftostudio.skyforce.ground.BisonEntity>> BISON = ENTITIES.register("bison", () -> EntityType.Builder
            .<com.craftostudio.skyforce.ground.BisonEntity>of(com.craftostudio.skyforce.ground.BisonEntity::new, MobCategory.MISC).sized(3.9f, 2.3f).clientTrackingRange(12).fireImmune()
            .build(SkyForce.MOD_ID + ":bison"));

    // V2 projectiles
    public static final RegistryObject<EntityType<RocketEntity>> ROCKET = ENTITIES.register("rocket", () -> EntityType.Builder
            .<RocketEntity>of(RocketEntity::new, MobCategory.MISC).sized(0.3f, 0.3f).clientTrackingRange(16).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":rocket"));
    public static final RegistryObject<EntityType<BombletEntity>> BOMBLET = ENTITIES.register("bomblet", () -> EntityType.Builder
            .<BombletEntity>of(BombletEntity::new, MobCategory.MISC).sized(0.3f, 0.3f).clientTrackingRange(16).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":bomblet"));
    public static final RegistryObject<EntityType<BeaconEntity>> ORBITAL_BEACON = ENTITIES.register("orbital_beacon", () -> EntityType.Builder
            .<BeaconEntity>of(BeaconEntity::new, MobCategory.MISC).sized(0.5f, 0.5f).clientTrackingRange(16).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":orbital_beacon"));
    public static final RegistryObject<EntityType<ArtilleryShellEntity>> ARTILLERY_SHELL = ENTITIES.register("artillery_shell", () -> EntityType.Builder
            .<ArtilleryShellEntity>of(ArtilleryShellEntity::new, MobCategory.MISC).sized(0.3f, 0.3f).clientTrackingRange(16).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":artillery_shell"));

    // V3
    public static final RegistryObject<EntityType<FrelonEntity>> FRELON = ENTITIES.register("frelon", () -> EntityType.Builder
            .<FrelonEntity>of(FrelonEntity::new, MobCategory.MISC).sized(2.6f, 2.0f).clientTrackingRange(16).fireImmune()
            .build(SkyForce.MOD_ID + ":frelon"));
    public static final RegistryObject<EntityType<TvMissileEntity>> TV_MISSILE = ENTITIES.register("tv_missile", () -> EntityType.Builder
            .<TvMissileEntity>of(TvMissileEntity::new, MobCategory.MISC).sized(0.4f, 0.4f).clientTrackingRange(16).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":tv_missile"));

    // V4: special bombs, lingering bomb effects, AI strike plane
    public static final RegistryObject<EntityType<HeavyBombEntity>> HEAVY_BOMB = ENTITIES.register("heavy_bomb", () -> EntityType.Builder
            .<HeavyBombEntity>of(HeavyBombEntity::new, MobCategory.MISC).sized(0.6f, 0.6f).clientTrackingRange(20).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":heavy_bomb"));
    public static final RegistryObject<EntityType<BombEffectEntity>> BOMB_EFFECT = ENTITIES.register("bomb_effect", () -> EntityType.Builder
            .<BombEffectEntity>of(BombEffectEntity::new, MobCategory.MISC).sized(1.0f, 1.0f).clientTrackingRange(32).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":bomb_effect"));
    public static final RegistryObject<EntityType<StrikePlaneEntity>> STRIKE_PLANE = ENTITIES.register("strike_plane", () -> EntityType.Builder
            .<StrikePlaneEntity>of(StrikePlaneEntity::new, MobCategory.MISC).sized(3.0f, 1.5f).clientTrackingRange(32).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":strike_plane"));

    // Jet gun tracer: IA's own BULLET syncs every 10 ticks, too jumpy for 3 b/t jets.
    public static final RegistryObject<EntityType<BulletEntity>> JET_BULLET = ENTITIES.register("jet_bullet", () -> EntityType.Builder
            .<BulletEntity>of(BulletEntity::new, MobCategory.MISC).sized(0.25f, 0.25f).clientTrackingRange(10).updateInterval(2).fireImmune()
            .build(SkyForce.MOD_ID + ":jet_bullet"));
    public static final RegistryObject<EntityType<OrbitalStrikeEntity>> ORBITAL_STRIKE = ENTITIES.register("orbital_strike", () -> EntityType.Builder
            .<OrbitalStrikeEntity>of(OrbitalStrikeEntity::new, MobCategory.MISC).sized(1.0f, 1.0f).clientTrackingRange(32).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":orbital_strike"));

    // V5 space weapons (stubs filled by their modules). Giant visuals: tracked as far as the server view distance allows
    // (far viewers get space.SpaceVisualMessage), positions sent every tick.
    public static final RegistryObject<EntityType<PlasmaBallEntity>> PLASMA_BALL = ENTITIES.register("plasma_ball", () -> EntityType.Builder
            .<PlasmaBallEntity>of(PlasmaBallEntity::new, MobCategory.MISC).sized(2.0f, 2.0f).clientTrackingRange(32).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":plasma_ball"));
    public static final RegistryObject<EntityType<MeteorEntity>> METEOR = ENTITIES.register("meteor", () -> EntityType.Builder
            .<MeteorEntity>of(MeteorEntity::new, MobCategory.MISC).sized(6.0f, 6.0f).clientTrackingRange(32).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":meteor"));
    public static final RegistryObject<EntityType<BlackHoleEntity>> BLACK_HOLE = ENTITIES.register("black_hole", () -> EntityType.Builder
            .<BlackHoleEntity>of(BlackHoleEntity::new, MobCategory.MISC).sized(2.0f, 2.0f).clientTrackingRange(32).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":black_hole"));
    public static final RegistryObject<EntityType<MothershipEntity>> MOTHERSHIP = ENTITIES.register("mothership", () -> EntityType.Builder
            .<MothershipEntity>of(MothershipEntity::new, MobCategory.MISC).sized(8.0f, 4.0f).clientTrackingRange(32).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":mothership"));
    // V7 (fixed names, see docs/V7-REQUESTS.md): wormhole shared by aliens + mothership; alien mobs (aliens module)
    public static final RegistryObject<EntityType<WormholeEntity>> WORMHOLE = ENTITIES.register("wormhole", () -> EntityType.Builder
            .<WormholeEntity>of(WormholeEntity::new, MobCategory.MISC).sized(4.0f, 4.0f).clientTrackingRange(32).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":wormhole"));
    public static final RegistryObject<EntityType<AlienTripodEntity>> ALIEN_TRIPOD = ENTITIES.register("alien_tripod", () -> EntityType.Builder
            .<AlienTripodEntity>of(AlienTripodEntity::new, MobCategory.MONSTER).sized(4.0f, 14.0f).clientTrackingRange(16).fireImmune()
            .build(SkyForce.MOD_ID + ":alien_tripod"));
    public static final RegistryObject<EntityType<AlienDroneEntity>> ALIEN_DRONE = ENTITIES.register("alien_drone", () -> EntityType.Builder
            .<AlienDroneEntity>of(AlienDroneEntity::new, MobCategory.MONSTER).sized(1.2f, 0.8f).clientTrackingRange(16)
            .build(SkyForce.MOD_ID + ":alien_drone"));
    public static final RegistryObject<EntityType<CruiseMissileEntity>> CRUISE_MISSILE = ENTITIES.register("cruise_missile", () -> EntityType.Builder
            .<CruiseMissileEntity>of(CruiseMissileEntity::new, MobCategory.MISC).sized(0.6f, 0.6f).clientTrackingRange(16).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":cruise_missile"));
    public static final RegistryObject<EntityType<MirvMissileEntity>> MIRV_MISSILE = ENTITIES.register("mirv_missile", () -> EntityType.Builder
            .<MirvMissileEntity>of(MirvMissileEntity::new, MobCategory.MISC).sized(1.4f, 6.0f).clientTrackingRange(32).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":mirv_missile"));
    public static final RegistryObject<EntityType<WarheadEntity>> MIRV_WARHEAD = ENTITIES.register("mirv_warhead", () -> EntityType.Builder
            .<WarheadEntity>of(WarheadEntity::new, MobCategory.MISC).sized(0.6f, 0.6f).clientTrackingRange(24).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":mirv_warhead"));

    private SkyEntities() {}
}
