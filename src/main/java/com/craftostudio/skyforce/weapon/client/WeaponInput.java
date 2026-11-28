package com.craftostudio.skyforce.weapon.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.ground.GroundVehicleEntity;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.weapon.BombRack;
import com.craftostudio.skyforce.weapon.FlareLauncher;
import com.craftostudio.skyforce.weapon.JetGun;
import com.craftostudio.skyforce.weapon.LockTargetMessage;
import com.craftostudio.skyforce.weapon.MissileLauncher;
import com.craftostudio.skyforce.weapon.SkyWeapon;
import com.craftostudio.skyforce.weapon.Targeting;
import immersive_aircraft.cobalt.network.NetworkHandler;
import immersive_aircraft.entity.InventoryVehicleEntity;
import immersive_aircraft.entity.weapon.Weapon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Weapon controls while riding any IA vehicle (except skyforce ground vehicles) that carries skyforce weapons:
 * left click = guns, right click = selected secondary (missiles or bombs), wheel / next-weapon key = switch secondary,
 * G = flares. Also runs the client-side missile lock-on.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WeaponInput {
    public enum Secondary { MISSILES, BOMBS }

    private record Slotted(SkyWeapon weapon, int index) {}

    static final int LOCK_TICKS = 20;
    private static final int LOCK_REFRESH = 20;   // server drops a lock not refreshed for 40 ticks
    private static final int ARM_DELAY = 20;      // same as IA: ignore the click used to board

    // Read by the HUD
    static boolean active;
    static Secondary selected = Secondary.MISSILES;
    static boolean hasMissiles, hasBombs, hasFlares;
    static int candidateId = -1, lockTicks, lockedId = -1;
    static long lastMissile = Long.MIN_VALUE / 2, lastBomb = Long.MIN_VALUE / 2, lastFlares = Long.MIN_VALUE / 2;

    private static final List<Slotted> GUNS = new ArrayList<>(), MISSILES = new ArrayList<>(), BOMBS = new ArrayList<>(), FLARES = new ArrayList<>();
    private static int vehicleId = -1, ticksAboard, rrMissile, rrBomb, lostTicks, sentLockId = -1;
    private static long lastLockSent;

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        InventoryVehicleEntity vehicle = player != null && player.getVehicle() instanceof InventoryVehicleEntity v
                && !(v instanceof GroundVehicleEntity) ? v : null;
        if (vehicle == null) {
            reset();
            return;
        }
        if (vehicle.getId() != vehicleId) {
            reset();
            vehicleId = vehicle.getId();
        }
        collect(vehicle, player);
        active = !GUNS.isEmpty() || hasMissiles || hasBombs || hasFlares;
        if (!active) {
            clearLock();
            drainKeys();
            return;
        }
        ticksAboard++;
        if (selected == Secondary.MISSILES && !hasMissiles && hasBombs) selected = Secondary.BOMBS;
        if (selected == Secondary.BOMBS && !hasBombs && hasMissiles) selected = Secondary.MISSILES;

        long now = vehicle.level().getGameTime();
        boolean ready = mc.screen == null && ticksAboard > ARM_DELAY;

        while (WeaponClientSetup.NEXT_WEAPON.consumeClick()) cycle();
        boolean flarePressed = false;
        while (WeaponClientSetup.FLARES.consumeClick()) flarePressed = true;
        if (ready && flarePressed && hasFlares && elapsed(now, lastFlares, FlareLauncher.COOLDOWN)) {
            for (Slotted s : FLARES) trigger(s);
            lastFlares = now;
        }

        if (ready && mc.options.keyAttack.isDown()) {
            for (Slotted s : GUNS) trigger(s);
        }
        if (ready && mc.options.keyUse.isDown() && freeHand(player)) {
            if (selected == Secondary.MISSILES && hasMissiles && elapsed(now, lastMissile, MissileLauncher.COOLDOWN)) {
                int fired = fireNext(MISSILES, rrMissile);
                if (fired >= 0) { rrMissile = fired + 1; lastMissile = now; }
            } else if (selected == Secondary.BOMBS && hasBombs && elapsed(now, lastBomb, BombRack.COOLDOWN)) {
                int fired = fireNext(BOMBS, rrBomb);
                if (fired >= 0) { rrBomb = fired + 1; lastBomb = now; }
            }
        }
        updateLock(mc, vehicle, player, now);
    }

    /** Vanilla attack / use would break or place blocks and swing the arm while flying: swallow them. */
    @SubscribeEvent
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        if (event.isAttack() || event.isUseItem() && mc.player != null && freeHand(mc.player)) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (!active || !hasMissiles || !hasBombs || Minecraft.getInstance().screen != null) return;
        cycle();
        event.setCanceled(true); // keep the hotbar slot
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (active && event.getStage() == RenderLevelStageEvent.Stage.AFTER_WEATHER) WeaponHud.capture(event);
    }

    /** Right click drives the secondary only with an empty hand or a block (food, remotes, bows keep working). */
    private static boolean freeHand(Player player) {
        ItemStack stack = player.getMainHandItem();
        return stack.isEmpty() || stack.getItem() instanceof BlockItem;
    }

    private static void collect(InventoryVehicleEntity vehicle, Player player) {
        GUNS.clear();
        MISSILES.clear();
        BOMBS.clear();
        FLARES.clear();
        // Sorted by slot for a stable round robin.
        for (Map.Entry<Integer, List<Weapon>> entry : new TreeMap<>(vehicle.getWeapons()).entrySet()) {
            List<Weapon> list = entry.getValue();
            for (int i = 0; i < list.size(); i++) {
                if (!(list.get(i) instanceof SkyWeapon w) || vehicle.getGunner(w.getGunnerOffset()) != player) continue;
                Slotted s = new Slotted(w, i); // i == the index IA's clientFireWeapons would send
                if (w instanceof JetGun) GUNS.add(s);
                else if (w instanceof MissileLauncher) MISSILES.add(s);
                else if (w instanceof BombRack) BOMBS.add(s);
                else if (w instanceof FlareLauncher) FLARES.add(s);
            }
        }
        hasMissiles = !MISSILES.isEmpty();
        hasBombs = !BOMBS.isEmpty();
        hasFlares = !FLARES.isEmpty();
    }

    private static void trigger(Slotted s) {
        s.weapon().arm();
        s.weapon().clientFire(s.index());
    }

    /** Fires the first ready weapon of the group from the round-robin position; returns its position or -1. */
    private static int fireNext(List<Slotted> group, int from) {
        for (int k = 0; k < group.size(); k++) {
            int i = Math.floorMod(from + k, group.size());
            Slotted s = group.get(i);
            if (s.weapon().getCooldownProgress() <= 0.0f) {
                trigger(s);
                return i;
            }
        }
        return -1;
    }

    private static void cycle() {
        if (!hasMissiles || !hasBombs) return;
        selected = selected == Secondary.MISSILES ? Secondary.BOMBS : Secondary.MISSILES;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.4f));
    }

    // ---- lock-on ----

    private static void updateLock(Minecraft mc, InventoryVehicleEntity vehicle, Player player, long now) {
        if (selected != Secondary.MISSILES || !hasMissiles) {
            clearLock();
            return;
        }
        if (lockedId >= 0) {
            Entity t = vehicle.level().getEntity(lockedId);
            double angle = t == null || !Targeting.isTargetable(vehicle, t, player) ? Double.NaN
                    : Targeting.angleTo(vehicle, t, Targeting.LOCK_RANGE * 1.1);
            boolean keep = !Double.isNaN(angle) && angle <= Targeting.LOCK_CONE_DEGREES * 2.0 && Targeting.hasLineOfSight(vehicle, t);
            lostTicks = keep ? 0 : lostTicks + 1;
            if (lostTicks > 10) clearLock();
            else if (now - lastLockSent >= LOCK_REFRESH) send(lockedId, now);
            return;
        }
        Entity best = findTarget(vehicle, player);
        if (best == null || best.getId() != candidateId) {
            candidateId = best == null ? -1 : best.getId();
            lockTicks = 0;
            return;
        }
        lockTicks++;
        if (lockTicks >= LOCK_TICKS) {
            lockedId = candidateId;
            lostTicks = 0;
            send(lockedId, now);
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SkySounds.LOCK_TONE.get(), 1.0f, 0.9f));
        } else if (lockTicks % 4 == 0) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT, 1.8f)); // seeker growl
        }
    }

    /** Best target in the nose cone: smallest angle, closer is better, with line of sight. */
    @Nullable
    private static Entity findTarget(InventoryVehicleEntity vehicle, Player player) {
        Vec3 c = Targeting.center(vehicle);
        AABB box = new AABB(c, c).inflate(Targeting.LOCK_RANGE);
        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        for (Entity e : vehicle.level().getEntities(vehicle, box, e -> Targeting.isTargetable(vehicle, e, player))) {
            double angle = Targeting.angleTo(vehicle, e, Targeting.LOCK_RANGE);
            if (Double.isNaN(angle) || angle > Targeting.LOCK_CONE_DEGREES) continue;
            double score = angle + Targeting.center(e).distanceTo(c) / Targeting.LOCK_RANGE * 3.0;
            if (score < bestScore && Targeting.hasLineOfSight(vehicle, e)) {
                best = e;
                bestScore = score;
            }
        }
        return best;
    }

    private static void send(int id, long now) {
        NetworkHandler.sendToServer(new LockTargetMessage(id));
        sentLockId = id;
        lastLockSent = now;
    }

    private static void clearLock() {
        if (sentLockId >= 0 && Minecraft.getInstance().getConnection() != null) {
            NetworkHandler.sendToServer(new LockTargetMessage(-1));
        }
        sentLockId = -1;
        candidateId = -1;
        lockTicks = 0;
        lockedId = -1;
        lostTicks = 0;
    }

    private static void drainKeys() {
        while (WeaponClientSetup.NEXT_WEAPON.consumeClick()) ;
        while (WeaponClientSetup.FLARES.consumeClick()) ;
    }

    private static void reset() {
        clearLock();
        drainKeys();
        active = false;
        hasMissiles = hasBombs = hasFlares = false;
        GUNS.clear();
        MISSILES.clear();
        BOMBS.clear();
        FLARES.clear();
        vehicleId = -1;
        ticksAboard = 0;
        // Game time belongs to the world: a value from another world or server would block firing for hours.
        lastMissile = lastBomb = lastFlares = Long.MIN_VALUE / 2;
    }

    /** True once the cooldown has passed; a "last" in the future (world changed under us) counts as ready. */
    private static boolean elapsed(long now, long last, int cooldown) {
        return now < last || now - last >= cooldown;
    }

    /** 0 = ready .. 1 = just fired, for the HUD. */
    static float groupCooldown(long now, long last, int cooldown) {
        if (now < last) return 0.0f;
        return Math.max(0.0f, Math.min(1.0f, 1.0f - (now - last) / (float) cooldown));
    }

    private WeaponInput() {}
}
