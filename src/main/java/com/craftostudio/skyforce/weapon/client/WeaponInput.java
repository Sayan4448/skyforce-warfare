package com.craftostudio.skyforce.weapon.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.client.SkyKeys;
import com.craftostudio.skyforce.ground.GroundVehicleEntity;
import com.craftostudio.skyforce.registry.SkyItems;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.weapon.LockTargetMessage;
import com.craftostudio.skyforce.weapon.MissileLauncher;
import com.craftostudio.skyforce.weapon.MissileSalvoMessage;
import com.craftostudio.skyforce.weapon.SkyWeapon;
import com.craftostudio.skyforce.weapon.Targeting;
import com.craftostudio.skyforce.weapon.WeaponGroup;
import com.mojang.blaze3d.platform.InputConstants;
import immersive_aircraft.cobalt.network.NetworkHandler;
import immersive_aircraft.entity.InventoryVehicleEntity;
import immersive_aircraft.entity.weapon.Weapon;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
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
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Weapon controls, keyboard only ({@link SkyKeys}), while riding any IA vehicle except skyforce ground vehicles (jets,
 * the Frelon, IA aircraft carrying skyforce weapons): F = guns (jet gun, heavy gun), C = selected secondary (missiles,
 * rockets, bombs, cluster bombs or orbital beacon), X = next secondary, G = flares, H = next target. Mouse clicks no
 * longer fire and stay cancelled aboard (no block broken or placed, no swing). Also runs the client-side lock-on.
 * <p>
 * SkyKeys are only active aboard skyforce vehicles; aboard an IA aircraft the same physical keys are read directly.
 * Ground vehicles keep their own input (the ground module): nothing here touches the keys there.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WeaponInput {
    private record Slotted(SkyWeapon weapon, int index) {}

    /** A tap key: clicks counted by its KeyMapping (skyforce vehicles) or a fresh physical press (IA vehicles). */
    private static final class Tap {
        private final KeyMapping key;
        private boolean was;

        Tap(KeyMapping key) {
            this.key = key;
        }

        boolean poll(boolean enabled) {
            boolean clicked = false;
            while (key.consumeClick()) clicked = true;
            boolean down = enabled && down(key);
            boolean pressed = down && !was;
            was = down;
            return enabled && (clicked || pressed);
        }
    }

    /** Secondary groups, in switching order. */
    static final List<WeaponGroup> SECONDARIES = Arrays.stream(WeaponGroup.values()).filter(WeaponGroup::isSecondary).toList();
    static final int BEACON_AWAY_TICKS = 100;     // HUD "beacon away" notice
    private static final int ARM_DELAY = 20;      // same as IA: ignore the key used to board
    private static final int CYCLE_MEMORY = 60;   // ticks an H cycling order is kept
    private static final int MAX_CANDIDATES = 8;  // line-of-sight checks per tick
    private static final long NEVER = Long.MIN_VALUE / 2;

    // Read by the HUD
    static boolean active;   // the local player mans skyforce weapons aboard a handled vehicle
    static boolean aboard;   // riding a handled vehicle (clicks cancelled)
    static WeaponGroup selected = WeaponGroup.MISSILES;
    static int salvo = 1;    // missiles per shot (mouse wheel while missiles are selected), re-sent on boarding
    static int candidateId = -1, lockTicks, lockRequired = Targeting.LOCK_TICKS, lockedId = -1, candidateCount;
    static boolean stealthTarget;
    static long beaconReleased = NEVER;

    private static final Map<WeaponGroup, List<Slotted>> GROUPS = new EnumMap<>(WeaponGroup.class);
    private static final long[] LAST = new long[WeaponGroup.values().length];
    private static final int[] ROUND_ROBIN = new int[WeaponGroup.values().length];
    private static final Tap NEXT = new Tap(SkyKeys.NEXT_WEAPON), FLARE = new Tap(SkyKeys.FLARES),
            CYCLE = new Tap(SkyKeys.CYCLE_TARGET), SECONDARY = new Tap(SkyKeys.FIRE_SECONDARY);
    private static int vehicleId = -1, ticksAboard, lostTicks, sentLockId = -1, preferredId = -1;
    private static long lastLockSent, lastSeekSent, cycleTime = NEVER;
    private static List<Integer> cycleOrder = List.of();

    static {
        for (WeaponGroup g : WeaponGroup.values()) GROUPS.put(g, new ArrayList<>());
        Arrays.fill(LAST, NEVER);
    }

    /** Entity id of the target the local player's missiles are locked on, or -1 (for the minimap). */
    public static int lockedTargetId() {
        return lockedId;
    }

    /** Entity id of the target being locked or locked, or -1. */
    public static int trackedTargetId() {
        return lockedId >= 0 ? lockedId : lockTicks > 0 ? candidateId : -1;
    }

    /** The vehicle whose weapon keys this class handles: any IA vehicle but the skyforce ground vehicles. */
    @Nullable
    static InventoryVehicleEntity handledVehicle(@Nullable Player player) {
        return player != null && player.getVehicle() instanceof InventoryVehicleEntity v && !(v instanceof GroundVehicleEntity) ? v : null;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase == TickEvent.Phase.START) {
            guardVanillaSwap(mc);
            return;
        }
        LocalPlayer player = mc.player;
        InventoryVehicleEntity vehicle = handledVehicle(player);
        if (vehicle == null) {
            if (aboard || vehicleId >= 0) reset();
            return;
        }
        if (vehicle.getId() != vehicleId) {
            reset();
            vehicleId = vehicle.getId();
            NetworkHandler.sendToServer(new MissileSalvoMessage(salvo));
        }
        aboard = true;
        boolean keys = mc.screen == null;
        boolean nextPressed = NEXT.poll(keys), flarePressed = FLARE.poll(keys), cyclePressed = CYCLE.poll(keys),
                secondaryFresh = SECONDARY.poll(keys);
        collect(vehicle, player);
        active = GROUPS.values().stream().anyMatch(l -> !l.isEmpty());
        if (!active) {
            clearLock();
            return;
        }
        ticksAboard++;
        if (!has(selected)) selected = firstSecondary(selected);

        long now = vehicle.level().getGameTime();
        boolean ready = keys && ticksAboard > ARM_DELAY;

        if (nextPressed) cycle(1);
        if (ready && flarePressed && has(WeaponGroup.FLARES) && elapsed(now, last(WeaponGroup.FLARES), WeaponGroup.FLARES.cooldown())) {
            for (Slotted s : GROUPS.get(WeaponGroup.FLARES)) trigger(s);
            LAST[WeaponGroup.FLARES.ordinal()] = now;
        }
        if (ready && down(SkyKeys.FIRE_PRIMARY)) {
            for (Slotted s : GROUPS.get(WeaponGroup.GUN)) trigger(s);
        }
        if (ready && down(SkyKeys.FIRE_SECONDARY) && has(selected)) {
            fireSecondary(vehicle, player, selected, now, secondaryFresh);
        }
        updateLock(mc, vehicle, player, now, keys && cyclePressed);
    }

    /** Missiles selected: the wheel sets the salvo size (the server clamps it and takes one ammo per missile). */
    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (!aboard || !active || Minecraft.getInstance().screen != null || event.getScrollDelta() == 0.0
                || selected != WeaponGroup.MISSILES || !has(WeaponGroup.MISSILES)) return;
        event.setCanceled(true); // no hotbar scroll
        int n = Mth.clamp(salvo + (event.getScrollDelta() > 0.0 ? 1 : -1), 1, MissileLauncher.MAX_SALVO);
        if (n == salvo) return;
        salvo = n;
        NetworkHandler.sendToServer(new MissileSalvoMessage(n));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.4f));
    }

    /**
     * Aboard an IA (non-skyforce) aircraft SkyKeys' VanillaGuard does not run: keep F (fire) from swapping hands.
     * Runs before Minecraft#handleKeybinds.
     */
    private static void guardVanillaSwap(Minecraft mc) {
        if (!active || SkyKeys.ridingSkyforce() || !SkyKeys.FIRE_PRIMARY.getKey().equals(mc.options.keySwapOffhand.getKey())) return;
        //noinspection StatementWithEmptyBody
        while (mc.options.keySwapOffhand.consumeClick()) {
        }
    }

    /** Held: the KeyMapping (active aboard skyforce vehicles) or the physical key it is bound to (IA vehicles). */
    static boolean down(KeyMapping key) {
        if (key.isDown()) return true;
        if (key.isUnbound()) return false;
        InputConstants.Key k = key.getKey();
        long window = Minecraft.getInstance().getWindow().getWindow();
        return switch (k.getType()) {
            case KEYSYM -> InputConstants.isKeyDown(window, k.getValue());
            case MOUSE -> GLFW.glfwGetMouseButton(window, k.getValue()) == GLFW.GLFW_PRESS;
            default -> false;
        };
    }

    /**
     * Vanilla attack / use would break or place blocks and swing the arm while flying: swallow them aboard skyforce
     * vehicles and aboard any aircraft armed with skyforce weapons (a plain IA aircraft keeps vanilla behaviour).
     */
    @SubscribeEvent
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (!aboard || !active && !SkyKeys.ridingSkyforce()) return;
        Minecraft mc = Minecraft.getInstance();
        if (event.isAttack() || event.isUseItem() && mc.player != null && freeHand(mc.player)) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (active && event.getStage() == RenderLevelStageEvent.Stage.AFTER_WEATHER) WeaponHud.capture(event);
    }

    static boolean has(WeaponGroup group) {
        return !GROUPS.get(group).isEmpty();
    }

    static long last(WeaponGroup group) {
        return LAST[group.ordinal()];
    }

    /** Number of secondary groups this player mans. */
    static int secondaryCount() {
        int n = 0;
        for (WeaponGroup g : SECONDARIES) if (has(g)) n++;
        return n;
    }

    /** Use stays cancelled with an empty hand or a block (food, remotes, bows keep working aboard). */
    private static boolean freeHand(Player player) {
        ItemStack stack = player.getMainHandItem();
        return stack.isEmpty() || stack.getItem() instanceof BlockItem;
    }

    private static void collect(InventoryVehicleEntity vehicle, Player player) {
        for (List<Slotted> list : GROUPS.values()) list.clear();
        // Sorted by slot for a stable round robin.
        for (Map.Entry<Integer, List<Weapon>> entry : new TreeMap<>(vehicle.getWeapons()).entrySet()) {
            List<Weapon> list = entry.getValue();
            for (int i = 0; i < list.size(); i++) {
                if (!(list.get(i) instanceof SkyWeapon w) || w.group() == WeaponGroup.NONE
                        || vehicle.getGunner(w.getGunnerOffset()) != player) continue;
                GROUPS.get(w.group()).add(new Slotted(w, i)); // i == the index IA's clientFireWeapons would send
            }
        }
    }

    /**
     * One shot of the selected secondary: the next ready launcher of the group, once the group cooldown is over.
     * Dropped stores wait for the vehicle to leave the ground. The orbital beacon needs a fresh press (holding the key
     * never calls a second strike) and the gunner's beacon recharge (vanilla item cooldown, synced by the server).
     */
    private static void fireSecondary(InventoryVehicleEntity vehicle, Player player, WeaponGroup group, long now, boolean freshPress) {
        if (group.isDrop() && vehicle.onGround()) return;
        if (group == WeaponGroup.BEACON && (!freshPress || player.getCooldowns().isOnCooldown(SkyItems.ORBITAL_BEACON_RACK.get()))) return;
        if (!elapsed(now, last(group), group.cooldown())) return;
        int fired = fireNext(GROUPS.get(group), ROUND_ROBIN[group.ordinal()]);
        if (fired < 0) return;
        ROUND_ROBIN[group.ordinal()] = fired + 1;
        LAST[group.ordinal()] = now;
        if (group == WeaponGroup.BEACON) beaconReleased = now;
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

    /** The first manned secondary, or {@code fallback} when there is none. */
    private static WeaponGroup firstSecondary(WeaponGroup fallback) {
        for (WeaponGroup g : SECONDARIES) if (has(g)) return g;
        return fallback;
    }

    /** Selects the next (step +1) or previous (-1) manned secondary group. */
    private static void cycle(int step) {
        if (secondaryCount() < 2) return;
        int n = SECONDARIES.size();
        int at = Math.max(0, SECONDARIES.indexOf(selected));
        for (int k = 1; k <= n; k++) {
            WeaponGroup g = SECONDARIES.get(Math.floorMod(at + step * k, n));
            if (has(g)) {
                selected = g;
                break;
            }
        }
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.4f));
    }

    // ---- lock-on ----

    private static void updateLock(Minecraft mc, InventoryVehicleEntity vehicle, Player player, long now, boolean cyclePressed) {
        if (selected != WeaponGroup.MISSILES || !has(WeaponGroup.MISSILES)) {
            clearLock();
            return;
        }
        List<Entity> candidates = candidates(vehicle, player);
        candidateCount = candidates.size();
        if (cyclePressed) cycleTarget(mc, candidates, now);

        if (lockedId >= 0) {
            Entity t = vehicle.level().getEntity(lockedId);
            double angle = t == null || !Targeting.isTargetable(vehicle, t, player) ? Double.NaN
                    : Targeting.angleTo(vehicle, t, Targeting.LOCK_RANGE * 1.1);
            boolean keep = !Double.isNaN(angle) && angle <= Targeting.LOCK_CONE_DEGREES * 2.0 && Targeting.hasLineOfSight(vehicle, t);
            lostTicks = keep ? 0 : lostTicks + 1;
            if (lostTicks > 10) clearLock();
            else if (keep && now - lastLockSent >= Targeting.LOCK_REFRESH) send(lockedId, true, now);
            return;
        }
        Entity best = pick(candidates);
        if (best == null || best.getId() != candidateId) {
            candidateId = best == null ? -1 : best.getId();
            lockTicks = 0;
            lockRequired = best == null ? Targeting.LOCK_TICKS : Targeting.lockTicks(best);
            stealthTarget = best != null && Targeting.isStealthy(best);
            if (best != null) send(best.getId(), false, now); // the server tracks the seek from here
            else if (sentLockId >= 0) send(-1, false, now);
            return;
        }
        lockTicks++;
        if (lockTicks >= lockRequired) {
            lockedId = candidateId;
            lostTicks = 0;
            send(lockedId, true, now);
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SkySounds.LOCK_TONE.get(), 1.0f, 0.9f));
            return;
        }
        if (now - lastSeekSent >= Targeting.SEEK_REFRESH) send(candidateId, false, now); // keeps the server's track alive
        if (lockTicks % 4 == 0) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT.value(), 1.8f)); // seeker growl
        }
    }

    /**
     * Targets in the nose cone with line of sight, best first (smallest angle, closer is better), within the range this
     * client really tracks ({@link Targeting#inLockRange}: horizontally by view distance and target type, at most
     * {@link Targeting#LOCK_RANGE} in 3D).
     */
    private static List<Entity> candidates(InventoryVehicleEntity vehicle, Player player) {
        int view = Minecraft.getInstance().options.getEffectiveRenderDistance();
        Vec3 c = Targeting.center(vehicle);
        double reach = Targeting.searchRange(view);
        AABB box = new AABB(c, c).inflate(reach, Targeting.LOCK_RANGE, reach);
        List<Entity> inCone = new ArrayList<>();
        List<Double> scores = new ArrayList<>();
        for (Entity e : vehicle.level().getEntities(vehicle, box, e -> Targeting.isTargetable(vehicle, e, player))) {
            if (!Targeting.inLockRange(c, e, view)) continue;
            double angle = Targeting.angleTo(vehicle, e, Targeting.LOCK_RANGE);
            if (Double.isNaN(angle) || angle > Targeting.LOCK_CONE_DEGREES) continue;
            inCone.add(e);
            scores.add(angle + Targeting.center(e).distanceTo(c) / Targeting.LOCK_RANGE * 3.0);
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < inCone.size(); i++) order.add(i);
        order.sort(Comparator.comparingDouble(scores::get));
        List<Entity> result = new ArrayList<>();
        for (int i : order) {
            if (result.size() >= MAX_CANDIDATES) break;
            Entity e = inCone.get(i);
            if (Targeting.hasLineOfSight(vehicle, e) && !Targeting.inSmoke(vehicle, e)) result.add(e);
        }
        return result;
    }

    /** The target chosen with H while it stays a candidate, else the best one. */
    @Nullable
    private static Entity pick(List<Entity> candidates) {
        if (preferredId >= 0) {
            for (Entity e : candidates) if (e.getId() == preferredId) return e;
            preferredId = -1;
        }
        return candidates.isEmpty() ? null : candidates.get(0);
    }

    /**
     * H: switch to the next candidate. The cycling order is kept for a few seconds so repeated presses go through every
     * target instead of bouncing between the two best. A lock is dropped: the new target takes its own lock time.
     */
    private static void cycleTarget(Minecraft mc, List<Entity> candidates, long now) {
        int current = lockedId >= 0 ? lockedId : candidateId;
        List<Integer> ids = candidates.stream().map(Entity::getId).toList();
        if (now - cycleTime > CYCLE_MEMORY || !cycleOrder.contains(current) || !cycleOrder.containsAll(ids)) cycleOrder = ids;
        cycleTime = now;
        int start = cycleOrder.indexOf(current);
        for (int k = 1; k <= cycleOrder.size(); k++) {
            int id = cycleOrder.get(Math.floorMod(start + k, cycleOrder.size()));
            if (id != current && ids.contains(id)) {
                preferredId = id;
                lockedId = -1;
                lostTicks = 0;
                candidateId = -1; // the next update starts the seek on it
                lockTicks = 0;
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.8f));
                return;
            }
        }
    }

    /** Seek ({@code locked} false) or lock / refresh ({@code locked} true); id -1 = lost. */
    private static void send(int id, boolean locked, long now) {
        NetworkHandler.sendToServer(new LockTargetMessage(id, locked));
        sentLockId = id;
        if (locked) lastLockSent = now;
        else lastSeekSent = now;
    }

    private static void clearLock() {
        if (sentLockId >= 0 && Minecraft.getInstance().getConnection() != null) {
            NetworkHandler.sendToServer(new LockTargetMessage(-1, false));
        }
        sentLockId = -1;
        candidateId = -1;
        lockTicks = 0;
        lockRequired = Targeting.LOCK_TICKS;
        stealthTarget = false;
        lockedId = -1;
        lostTicks = 0;
        candidateCount = 0;
        preferredId = -1;
    }

    private static void reset() {
        clearLock();
        active = false;
        aboard = false;
        for (List<Slotted> list : GROUPS.values()) list.clear();
        vehicleId = -1;
        ticksAboard = 0;
        // Game time belongs to the world: a value from another world or server would block firing for hours.
        Arrays.fill(LAST, NEVER);
        Arrays.fill(ROUND_ROBIN, 0);
        beaconReleased = NEVER;
        cycleTime = NEVER;
        cycleOrder = List.of();
    }

    /** True once the cooldown has passed; a "last" in the future (world changed under us) counts as ready. */
    private static boolean elapsed(long now, long last, int cooldown) {
        return now < last || now - last >= cooldown;
    }

    /** 0 = ready .. 1 = just fired, for the HUD. */
    static float groupCooldown(long now, long last, int cooldown) {
        if (now < last || cooldown <= 0) return 0.0f;
        return Math.max(0.0f, Math.min(1.0f, 1.0f - (now - last) / (float) cooldown));
    }

    private WeaponInput() {}
}
