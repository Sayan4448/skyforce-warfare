package com.craftostudio.skyforce.bombs.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.SelectBombMessage;
import com.craftostudio.skyforce.client.SkyKeys;
import com.craftostudio.skyforce.weapon.client.WeaponHud;
import com.mojang.blaze3d.platform.InputConstants;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Bomb type selection aboard: N ({@link SkyKeys#NEXT_BOMB}) whenever the vehicle carries a bomb rack the player mans,
 * or the mouse wheel while the bombs are the selected secondary group (the hotbar does not scroll then). Cycles only
 * through the types in stock; the server validates the choice ({@link SelectBombMessage}).
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BombInput {
    private static boolean wasDown;

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        boolean enabled = mc.player != null && mc.screen == null && WeaponHud.bombsAvailable();
        if (poll(SkyKeys.NEXT_BOMB, enabled)) cycle(mc, 1);
    }

    /** A fresh press: the KeyMapping's clicks (skyforce vehicles), or the physical key aboard IA aircraft. */
    private static boolean poll(KeyMapping key, boolean enabled) {
        boolean clicked = false;
        while (key.consumeClick()) clicked = true;
        boolean down = enabled && physicalDown(key);
        boolean pressed = down && !wasDown;
        wasDown = down;
        return enabled && (clicked || pressed && !SkyKeys.ridingSkyforce());
    }

    private static boolean physicalDown(KeyMapping key) {
        if (key.isDown()) return true;
        if (key.isUnbound() || key.getKey().getType() != InputConstants.Type.KEYSYM) return false;
        return InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), key.getKey().getValue());
    }

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || !WeaponHud.bombsSelected() || event.getScrollDelta() == 0.0) return;
        event.setCanceled(true); // no hotbar scroll while choosing bombs
        cycle(mc, event.getScrollDelta() > 0.0 ? -1 : 1);
    }

    private static void cycle(Minecraft mc, int step) {
        Entity vehicle = mc.player == null ? null : mc.player.getVehicle();
        if (vehicle == null || !BombClientState.known(vehicle.getId())) return;
        int next = BombClientState.next(step);
        if (next == BombClientState.choice()) return; // nothing else in stock
        // sent at once, not batched: a C press right after this then reaches the server after the selection
        NetworkHandler.sendToServer(new SelectBombMessage(vehicle.getId(), next, BombClientState.select(next)));
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.6f));
    }

    private BombInput() {}
}
