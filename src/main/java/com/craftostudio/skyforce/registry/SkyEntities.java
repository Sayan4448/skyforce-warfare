package com.craftostudio.skyforce.registry;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.ground.MuleEntity;
import com.craftostudio.skyforce.ground.RhinoEntity;
import com.craftostudio.skyforce.ground.ShellEntity;
import com.craftostudio.skyforce.jet.FauconEntity;
import com.craftostudio.skyforce.orbital.OrbitalStrikeEntity;
import com.craftostudio.skyforce.weapon.BombEntity;
import com.craftostudio.skyforce.weapon.FlareEntity;
import com.craftostudio.skyforce.weapon.MissileEntity;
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
            .<FauconEntity>of(FauconEntity::new, MobCategory.MISC).sized(2.5f, 1.3f).clientTrackingRange(16).fireImmune()
            .build(SkyForce.MOD_ID + ":faucon"));
    public static final RegistryObject<EntityType<RhinoEntity>> RHINO = ENTITIES.register("rhino", () -> EntityType.Builder
            .<RhinoEntity>of(RhinoEntity::new, MobCategory.MISC).sized(3.0f, 1.9f).clientTrackingRange(12).fireImmune()
            .build(SkyForce.MOD_ID + ":rhino"));
    public static final RegistryObject<EntityType<MuleEntity>> MULE = ENTITIES.register("mule", () -> EntityType.Builder
            .<MuleEntity>of(MuleEntity::new, MobCategory.MISC).sized(2.2f, 1.6f).clientTrackingRange(12)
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
    // Jet gun tracer: IA's own BULLET syncs every 10 ticks, too jumpy for 3 b/t jets.
    public static final RegistryObject<EntityType<BulletEntity>> JET_BULLET = ENTITIES.register("jet_bullet", () -> EntityType.Builder
            .<BulletEntity>of(BulletEntity::new, MobCategory.MISC).sized(0.25f, 0.25f).clientTrackingRange(10).updateInterval(2).fireImmune()
            .build(SkyForce.MOD_ID + ":jet_bullet"));
    public static final RegistryObject<EntityType<OrbitalStrikeEntity>> ORBITAL_STRIKE = ENTITIES.register("orbital_strike", () -> EntityType.Builder
            .<OrbitalStrikeEntity>of(OrbitalStrikeEntity::new, MobCategory.MISC).sized(1.0f, 1.0f).clientTrackingRange(32).updateInterval(1).fireImmune()
            .build(SkyForce.MOD_ID + ":orbital_strike"));

    private SkyEntities() {}
}
