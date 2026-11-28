package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.registry.SkyItems;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Guided missile remote: right click launches a {@link TvMissileEntity} from the player's eyes and puts his camera on
 * it; he flies it with the keyboard (weapon.client.TvMissileControl). 1 skyforce:missile per launch (free in creative),
 * {@link #COOLDOWN} ticks recharge, 1 durability. Used on foot only: aboard, the vehicle keys would fly both.
 */
public class MissileRemoteItem extends Item {
    public static final int COOLDOWN = 100; // 5 s

    public MissileRemoteItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isPassenger()) {
            if (!level.isClientSide) {
                player.displayClientMessage(text("message.skyforce.missile_remote.dismount",
                        "Get out of the vehicle to fly a missile").withStyle(ChatFormatting.GRAY), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        // While the camera rides the missile the client sends no movement: a pilot left in mid-air would be kicked for
        // flying by a server without allow-flight. So: feet on something.
        if (!player.onGround() && !player.isInWater() && !player.onClimbable() && !player.getAbilities().mayfly) {
            if (!level.isClientSide) {
                player.displayClientMessage(text("message.skyforce.missile_remote.ground",
                        "Stand on the ground to fly a missile").withStyle(ChatFormatting.GRAY), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        boolean creative = player.getAbilities().instabuild;
        int ammoSlot = ammoSlot(player.getInventory());
        if (!creative && ammoSlot < 0) {
            if (!level.isClientSide) {
                player.displayClientMessage(text("message.skyforce.missile_remote.no_ammo",
                        "No missile in your inventory").withStyle(ChatFormatting.RED), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (level.isClientSide) return InteractionResultHolder.success(stack);

        ServerPlayer server = (ServerPlayer) player;
        TvMissileEntity missile = TvMissileEntity.launch(server);
        if (missile == null) return InteractionResultHolder.fail(stack);
        if (!creative) player.getInventory().getItem(ammoSlot).shrink(1);
        player.getCooldowns().addCooldown(this, COOLDOWN);
        stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand)); // no-op in creative
        player.awardStat(Stats.ITEM_USED.get(this));
        level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SkySounds.MISSILE_LAUNCH.get(), SoundSource.PLAYERS,
                1.6f, 1.15f + level.random.nextFloat() * 0.1f);
        NetworkHandler.sendToPlayer(new TvMissileViewMessage(missile.getId()), server);
        return InteractionResultHolder.consume(stack);
    }

    /** First inventory slot holding a skyforce:missile, or -1. */
    private static int ammoSlot(Inventory inventory) {
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).is(SkyItems.MISSILE.get())) return i;
        }
        return -1;
    }

    /** Translatable text that falls back to English when the language file lacks the key. */
    static MutableComponent text(String key, String fallback, Object... args) {
        return Component.translatableWithFallback(key, fallback, args);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.missile_remote.use",
                "Right click: launch a missile and fly it from its camera (1 missile)").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.missile_remote.keys",
                "Forward/back: pitch · Left/right: yaw · Jump: boost · F or right click: detonate · Sneak: let go")
                .withStyle(ChatFormatting.GRAY));
    }
}
