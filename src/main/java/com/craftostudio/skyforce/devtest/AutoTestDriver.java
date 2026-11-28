package com.craftostudio.skyforce.devtest;

import com.craftostudio.skyforce.SkyForce;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * DEV ONLY (excluded from the release jar): scripted client driver for in-game tests.
 * Active only if <gameDir>/autotest.txt exists. One command per line, '#' = comment:
 * wait N | cmd <command> | look yaw pitch | turn dyaw dpitch | key forward|back|left|right|jump|sneak|sprint|attack|use down|up
 * | press <keymapping name> | persp 1|3|3f | hud on|off | shot name | burst name count interval | mount | pos | log text | quit
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AutoTestDriver {
    private static Deque<String> script;
    private static int waitTicks = 60; // let the world settle after joining
    private static boolean checked;
    private static final Map<KeyMapping, Integer> releaseLater = new HashMap<>();
    private static String burstName;
    private static int burstLeft, burstInterval, burstIndex, burstTimer;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (!checked) {
            checked = true;
            load(mc);
        }
        if (script == null) return;

        releaseLater.entrySet().removeIf(e -> {
            int left = e.getValue() - 1;
            if (left <= 0) { e.getKey().setDown(false); return true; }
            e.setValue(left);
            return false;
        });

        if (burstLeft > 0 && --burstTimer <= 0) {
            shot(mc, String.format("%s_%02d", burstName, burstIndex++));
            burstLeft--;
            burstTimer = burstInterval;
        }
        if (waitTicks > 0) { waitTicks--; return; }

        // run commands until the next wait
        while (!script.isEmpty() && waitTicks == 0) {
            String line = script.poll().trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            try {
                run(mc, line);
            } catch (Exception ex) {
                SkyForce.LOGGER.error("[AUTOTEST] failed: {}", line, ex);
            }
        }
        if (script.isEmpty() && waitTicks == 0 && burstLeft == 0) {
            SkyForce.LOGGER.info("[AUTOTEST] script finished");
            script = null;
        }
    }

    private static void load(Minecraft mc) {
        File file = new File(mc.gameDirectory, "autotest.txt");
        if (!file.isFile()) return;
        try {
            script = new ArrayDeque<>(Files.readAllLines(file.toPath(), StandardCharsets.UTF_8));
            File done = new File(mc.gameDirectory, "autotest.done.txt");
            Files.deleteIfExists(done.toPath());
            if (!file.renameTo(done)) SkyForce.LOGGER.warn("[AUTOTEST] could not rename script");
            mc.options.pauseOnLostFocus = false;
            SkyForce.LOGGER.info("[AUTOTEST] loaded {} lines", script.size());
        } catch (IOException e) {
            SkyForce.LOGGER.error("[AUTOTEST] cannot read script", e);
        }
    }

    private static void run(Minecraft mc, String line) {
        String[] a = line.split("\\s+", 2);
        String arg = a.length > 1 ? a[1] : "";
        String[] p = arg.split("\\s+");
        SkyForce.LOGGER.info("[AUTOTEST] > {}", line);
        switch (a[0]) {
            case "wait" -> waitTicks = Integer.parseInt(p[0]);
            case "cmd" -> mc.player.connection.sendCommand(arg.startsWith("/") ? arg.substring(1) : arg);
            case "look" -> setLook(mc, Float.parseFloat(p[0]), Float.parseFloat(p[1]));
            case "turn" -> setLook(mc, mc.player.getYRot() + Float.parseFloat(p[0]), mc.player.getXRot() + Float.parseFloat(p[1]));
            case "key" -> {
                KeyMapping k = vanillaKey(mc, p[0]);
                boolean down = p[1].equals("down");
                k.setDown(down);
                if (down) KeyMapping.click(k.getKey());
            }
            case "press" -> {
                for (KeyMapping k : mc.options.keyMappings) {
                    if (k.getName().equals(p[0])) {
                        KeyMapping.click(k.getKey());
                        k.setDown(true);
                        releaseLater.put(k, 3);
                    }
                }
            }
            case "hold" -> { // hold <keymapping name> down|up : any binding (e.g. key.skyforce.fire_primary)
                boolean down = p[1].equals("down");
                for (KeyMapping k : mc.options.keyMappings) {
                    if (k.getName().equals(p[0])) {
                        k.setDown(down);
                        if (down) KeyMapping.click(k.getKey());
                    }
                }
            }
            case "persp" -> mc.options.setCameraType(switch (p[0]) {
                case "3" -> CameraType.THIRD_PERSON_BACK;
                case "3f" -> CameraType.THIRD_PERSON_FRONT;
                default -> CameraType.FIRST_PERSON;
            });
            case "hud" -> mc.options.hideGui = p[0].equals("off");
            case "shot" -> shot(mc, p[0]);
            case "burst" -> {
                burstName = p[0];
                burstLeft = Integer.parseInt(p[1]);
                burstInterval = Integer.parseInt(p[2]);
                burstIndex = 0;
                burstTimer = 0;
            }
            case "mount" -> mc.level.getEntitiesOfClass(Entity.class, mc.player.getBoundingBox().inflate(10),
                            e -> e instanceof VehicleEntity)
                    .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(mc.player)))
                    .ifPresent(e -> mc.gameMode.interact(mc.player, e, InteractionHand.MAIN_HAND));
            case "pos" -> {
                Entity root = mc.player.getRootVehicle();
                SkyForce.LOGGER.info("[AUTOTEST] pos {} {} {} vehicle={} speed={} b/t", String.format("%.1f", root.getX()),
                        String.format("%.1f", root.getY()), String.format("%.1f", root.getZ()),
                        root == mc.player ? "none" : root.getType().toShortString(),
                        String.format("%.2f", root.getDeltaMovement().length()));
            }
            case "trace" -> { // trace <entity type substring>: position + velocity of matching entities near the player
                for (Entity e : mc.level.entitiesForRendering()) {
                    String type = e.getType().toShortString();
                    if (!type.contains(p[0]) || e.distanceTo(mc.player) > 256) continue;
                    Vec3 v = e.getDeltaMovement();
                    SkyForce.LOGGER.info("[AUTOTEST] trace {}#{} pos {} {} {} vel {} {} {}", type, e.getId(),
                            String.format("%.1f", e.getX()), String.format("%.1f", e.getY()), String.format("%.1f", e.getZ()),
                            String.format("%.2f", v.x), String.format("%.2f", v.y), String.format("%.2f", v.z));
                }
            }
            case "log" -> SkyForce.LOGGER.info("[AUTOTEST] {}", arg);
            case "quit" -> {
                if (burstLeft > 0) { // let a running burst finish first
                    script.addFirst(line);
                    waitTicks = burstInterval * burstLeft + 1;
                } else {
                    mc.stop();
                }
            }
            default -> SkyForce.LOGGER.warn("[AUTOTEST] unknown command {}", a[0]);
        }
    }

    private static void setLook(Minecraft mc, float yaw, float pitch) {
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
        mc.player.setYHeadRot(yaw);
    }

    private static KeyMapping vanillaKey(Minecraft mc, String name) {
        return switch (name) {
            case "forward" -> mc.options.keyUp;
            case "back" -> mc.options.keyDown;
            case "left" -> mc.options.keyLeft;
            case "right" -> mc.options.keyRight;
            case "jump" -> mc.options.keyJump;
            case "sneak" -> mc.options.keyShift;
            case "sprint" -> mc.options.keySprint;
            case "attack" -> mc.options.keyAttack;
            case "use" -> mc.options.keyUse;
            default -> throw new IllegalArgumentException("unknown key " + name);
        };
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(),
                msg -> SkyForce.LOGGER.info("[AUTOTEST] screenshot {}", name));
    }

    private AutoTestDriver() {}
}
