package com.craftostudio.skyforce.bombs;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Ammo item for one bomb type (bomb racks and the airstrike remote use it). */
public class BombItem extends Item {
    private final BombType type;

    public BombItem(Properties properties, BombType type) {
        super(properties);
        this.type = type;
    }

    public BombType getBombType() {
        return type;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatableWithFallback("item.skyforce." + type.id() + ".description", BombTexts.description(type))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.bomb.use",
                "Ammo for the bomb rack (aircraft inventory). Aboard: N or the mouse wheel picks the bomb type.")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
