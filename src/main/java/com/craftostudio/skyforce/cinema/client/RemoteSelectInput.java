package com.craftostudio.skyforce.cinema.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.cinema.RemoteSelectMessage;
import com.craftostudio.skyforce.cinema.SelectableRemote;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Sneak + mouse wheel (main hand) or sneak + right click (either hand) on a {@link SelectableRemote}: sends the change to
 * the server instead of scrolling the hotbar / using the item. One change per right click (holding it does not repeat).
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class RemoteSelectInput {
    private static boolean useArmed = true, attackArmed = true;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        if (!Minecraft.getInstance().options.keyUse.isDown()) useArmed = true;
        if (!Minecraft.getInstance().options.keyAttack.isDown()) attackArmed = true;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        LocalPlayer p = selecting();
        if (p == null || !(p.getMainHandItem().getItem() instanceof SelectableRemote)) return;
        double delta = event.getScrollDelta();
        if (delta == 0) return;
        event.setCanceled(true); // no hotbar scroll
        NetworkHandler.sendToServer(new RemoteSelectMessage(InteractionHand.MAIN_HAND, delta > 0 ? 1 : -1, false));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        if (event.isAttack()) {
            onLeftClick(event);
            return;
        }
        if (!event.isUseItem()) return;
        LocalPlayer p = selecting();
        if (p == null || !(p.getItemInHand(event.getHand()).getItem() instanceof SelectableRemote)) return;
        event.setCanceled(true); // no use, no block interaction
        event.setSwingHand(false);
        if (!useArmed) return;
        useArmed = false;
        NetworkHandler.sendToServer(new RemoteSelectMessage(event.getHand(), 1, true));
    }

    /** Left click with the missile strike remote: next salvo size (1..12, wraps), one step per click. */
    private static void onLeftClick(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.screen != null || CinematicDirector.active()) return;
        if (!(p.getMainHandItem().getItem() instanceof com.craftostudio.skyforce.weapon.StrikeRemoteItem)) return;
        event.setCanceled(true); // no punch, no block breaking
        event.setSwingHand(false);
        if (!attackArmed) return;
        attackArmed = false;
        NetworkHandler.sendToServer(new RemoteSelectMessage(InteractionHand.MAIN_HAND, 1, true));
    }

    /** The local player when he is sneaking on foot with no screen and no cinematic, else null. */
    private static LocalPlayer selecting() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.screen != null || CinematicDirector.active()) return null;
        if (!p.isShiftKeyDown() || p.isPassenger() || p.isSpectator()) return null;
        return p;
    }

    private RemoteSelectInput() {}
}
