package com.craftostudio.skyforce.weapon.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.ground.GroundVehicleEntity;
import com.craftostudio.skyforce.registry.SkyItems;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.weapon.LockTargetMessage;
import com.craftostudio.skyforce.weapon.SkyWeapon;
import com.craftostudio.skyforce.weapon.Targeting;
import com.craftostudio.skyforce.weapon.WeaponGroup;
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
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Weapon controls while riding any IA vehicle (except skyforce ground vehicles) that carries skyforce weapons:
 * left click = guns (jet gun, heavy gun), right click = selected secondary (missiles, rockets, bombs, cluster bombs or
 * orbital beacon), wheel / next-weapon key = switch secondary, G = flares. Also runs the client-side missile lock-on.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WeaponInput {
    private record Slotted(SkyWeapon weapon, int index) {}

    /** Secondary groups, in switching order. */
    static final List<WeaponGroup> SECONDARIES = Arrays.stream(WeaponGroup.values()).filter(WeaponGroup::isSecondary).toList();
    static final int BEACON_AWAY_TICKS = 100;     // HUD "beacon away" notice
    private static final int LOCK_REFRESH = 20;   // server drops a lock not refreshed for 40 ticks
    private static final int ARM_DELAY = 20;      // same as IA: ignore the click used to board
    private static final long NEVER = Long.MIN_VALUE / 2;

    // Read by the HUD
    static boolean active;
    static WeaponGroup selected = WeaponGroup.MISSILES;
    static int candidateId = -1, lockTicks, lockRequired = Targeting.LOCK_TICKS, lockedId = -1;
    static boolean stealthTarget;
    static long beaconReleased = NEVER;

    private static final Map<WeaponGroup, List<Slotted>> GROUPS = new EnumMap<>(WeaponGroup.class);
    private static final long[] LAST = new long[WeaponGroup.values().length];
    private static final int[] ROUND_ROBIN = new int[WeaponGroup.values().length];
    private static int vehicleId = -1, ticksAboard, lostTicks, sentLockId = -1;
    private static long lastLockSent;
    private static boolean useWasDown;

    static {
        for (WeaponGroup g : WeaponGroup.values()) GROUPS.put(g, new ArrayList<>());
        Arrays.fill(LAST, NEVER);
    }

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
        active = GROUPS.values().stream().anyMatch(l -> !l.isEmpty());
        if (!active) {
            clearLock();
            drainKeys();
            useWasDown = false;
            return;
        }
        ticksAboard++;
        if (!has(selected)) selected = firstSecondary(selected);

        long now = vehicle.level().getGameTime();
        boolean ready = mc.screen == null && ticksAboard > ARM_DELAY;

        while (WeaponClientSetup.NEXT_WEAPON.consumeClick()) cycle(1);
        boolean flarePressed = false;
        while (WeaponClientSetup.FLARES.consumeClick()) flarePressed = true;
        if (ready && flarePressed && has(WeaponGroup.FLARES) && elapsed(now, last(WeaponGroup.FLARES), WeaponGroup.FLARES.cooldown())) {
            for (Slotted s : GROUPS.get(WeaponGroup.FLARES)) trigger(s);
            LAST[WeaponGroup.FLARES.ordinal()] = now;
        }

        if (ready && mc.options.keyAttack.isDown()) {
            for (Slotted s : GROUPS.get(WeaponGroup.GUN)) trigger(s);
        }
        boolean useDown = ready && mc.options.keyUse.isDown();
        if (useDown && freeHand(player) && has(selected)) {
            fireSecondary(vehicle, player, selected, now, !useWasDown);
        }
        useWasDown = useDown;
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
        if (!active || secondaryCount() < 2 || Minecraft.getInstance().screen != null) return;
        cycle(event.getScrollDelta() > 0.0 ? -1 : 1); // wheel up = previous
        event.setCanceled(true); // keep the hotbar slot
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

    /** Right click drives the secondary only with an empty hand or a block (food, remotes, bows keep working). */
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

    private static void updateLock(Minecraft mc, InventoryVehicleEntity vehicle, Player player, long now) {
        if (selected != WeaponGroup.MISSILES || !has(WeaponGroup.MISSILES)) {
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
            else if (now - lastLockSent >= LOCK_REFRESH) send(lockedId, true, now);
            return;
        }
        Entity best = findTarget(vehicle, player);
        if (best == null || best.getId() != candidateId) {
            candidateId = best == null ? -1 : best.getId();
            lockTicks = 0;
            lockRequired = best == null ? Targeting.LOCK_TICKS : Targeting.lockTicks(best);
            stealthTarget = best != null && Targeting.isStealthy(best);
            if (best != null) send(best.getId(), false, now); // the server times the lock from here
            return;
        }
        lockTicks++;
        if (lockTicks >= lockRequired) {
            lockedId = candidateId;
            lostTicks = 0;
            send(lockedId, true, now);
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

    /** Seek ({@code locked} false) or lock / refresh ({@code locked} true). */
    private static void send(int id, boolean locked, long now) {
        NetworkHandler.sendToServer(new LockTargetMessage(id, locked));
        sentLockId = id;
        if (locked) lastLockSent = now;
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
    }

    private static void drainKeys() {
        while (WeaponClientSetup.NEXT_WEAPON.consumeClick()) ;
        while (WeaponClientSetup.FLARES.consumeClick()) ;
    }

    private static void reset() {
        clearLock();
        drainKeys();
        active = false;
        for (List<Slotted> list : GROUPS.values()) list.clear();
        vehicleId = -1;
        ticksAboard = 0;
        useWasDown = false;
        // Game time belongs to the world: a value from another world or server would block firing for hours.
        Arrays.fill(LAST, NEVER);
        Arrays.fill(ROUND_ROBIN, 0);
        beaconReleased = NEVER;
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
