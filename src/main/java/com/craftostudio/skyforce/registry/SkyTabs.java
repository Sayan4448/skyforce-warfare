package com.craftostudio.skyforce.registry;

import com.craftostudio.skyforce.SkyForce;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class SkyTabs {
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, SkyForce.MOD_ID);

    public static final RegistryObject<CreativeModeTab> MAIN = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.skyforce.main"))
            .icon(() -> new ItemStack(SkyItems.FAUCON.get()))
            .displayItems((params, out) -> SkyItems.ORDER.forEach(ro -> out.accept(ro.get())))
            .build());

    private SkyTabs() {}
}
