package com.craftostudio.skyforce.registry;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.launcher.LauncherBlockEntity;
import com.craftostudio.skyforce.launcher.LauncherMenu;
import com.craftostudio.skyforce.launcher.MissileLauncherBlock;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** V8: blocks, block entities and menus (the missile launcher). Its item is in {@link SkyItems}. */
public final class SkyBlocks {
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, SkyForce.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, SkyForce.MOD_ID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, SkyForce.MOD_ID);

    public static final RegistryObject<Block> MISSILE_LAUNCHER = BLOCKS.register("missile_launcher", () -> new MissileLauncherBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(5.0f, 1200.0f).sound(SoundType.METAL)));

    @SuppressWarnings("DataFlowIssue") // the data fixer type may be null
    public static final RegistryObject<BlockEntityType<LauncherBlockEntity>> LAUNCHER_BE = BLOCK_ENTITIES.register("missile_launcher",
            () -> BlockEntityType.Builder.of(LauncherBlockEntity::new, MISSILE_LAUNCHER.get()).build(null));

    public static final RegistryObject<MenuType<LauncherMenu>> LAUNCHER_MENU = MENUS.register("missile_launcher",
            () -> IForgeMenuType.create(LauncherMenu::new));

    private SkyBlocks() {}
}
