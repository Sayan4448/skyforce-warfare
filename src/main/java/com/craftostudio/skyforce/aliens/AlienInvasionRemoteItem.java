package com.craftostudio.skyforce.aliens;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import com.craftostudio.skyforce.space.WormholeEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Calls an alien invasion: a {@link WormholeEntity} opens on the far side of the target, then tripod walkers and a drone
 * swarm come through, fight around the target, and leave through the wormhole.
 * <p>Settings: sneak + mouse wheel = power (1-5: area, squad size, duration); sneak + right click = attack mode
 * ({@link AlienEntity#MODE_PRECISE} deep focused heat ray and focus fire, or {@link AlienEntity#MODE_WIDE} sweeping ray,
 * spread-out swarm, more drones).
 */
public class AlienInvasionRemoteItem extends SpaceRemoteItem {
    public static final String MODE_TAG = "AlienMode";

    public AlienInvasionRemoteItem(Properties properties) {
        super(properties);
    }

    /** Fighting area radius in blocks (also the danger zone: the squad does not leave it). */
    public static float areaRadius(int power) {
        return 16.0f + 4.0f * clampPower(power);
    }

    public static int tripodCount(int power, int mode) {
        return mode == AlienEntity.MODE_WIDE && clampPower(power) >= 4 ? 2 : 1;
    }

    public static int droneCount(int power, int mode) {
        int p = clampPower(power);
        return mode == AlienEntity.MODE_WIDE ? 3 + 2 * p : p - 1;
    }

    /** Ticks of fighting before the squad heads home. */
    public static int fightTicks(int power) {
        return 20 * (40 + 5 * clampPower(power));
    }

    public static int mode(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.getInt(MODE_TAG) == AlienEntity.MODE_WIDE ? AlienEntity.MODE_WIDE : AlienEntity.MODE_PRECISE;
    }

    @Override
    public float blastRadius(int power) {
        return areaRadius(power);
    }

    @Override
    protected String descriptionFallback() {
        return "Opens a wormhole: alien tripods and drones invade the target area";
    }

    // ---- settings --------------------------------------------------------------------------------

    /** Sneak + right click (wrap) toggles the attack mode; sneak + wheel changes the power. */
    @Override
    public void select(ServerPlayer player, ItemStack stack, int delta, boolean wrap) {
        if (!wrap) {
            super.select(player, stack, delta, false);
            return;
        }
        int next = mode(stack) == AlienEntity.MODE_WIDE ? AlienEntity.MODE_PRECISE : AlienEntity.MODE_WIDE;
        stack.getOrCreateTag().putInt(MODE_TAG, next);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(),
                SoundSource.PLAYERS, 0.4f, next == AlienEntity.MODE_WIDE ? 1.2f : 0.8f);
        player.displayClientMessage(modeLine(next).copy().append(" ").append(powerLine(power(stack))), true);
    }

    public static Component modeName(int mode) {
        return mode == AlienEntity.MODE_WIDE
                ? Component.translatableWithFallback("message.skyforce.alien.mode.wide", "WIDE (spread)").withStyle(ChatFormatting.LIGHT_PURPLE)
                : Component.translatableWithFallback("message.skyforce.alien.mode.precise", "PRECISE (deep)").withStyle(ChatFormatting.GREEN);
    }

    private static Component modeLine(int mode) {
        return Component.translatableWithFallback("message.skyforce.alien.mode", "Attack mode: %s", modeName(mode))
                .withStyle(ChatFormatting.AQUA);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(modeLine(mode(stack)));
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.alien.mode_hint",
                "Sneak + wheel: power, sneak + right click: attack mode").withStyle(ChatFormatting.DARK_GRAY));
    }

    // ---- launch ----------------------------------------------------------------------------------

    @Override
    public boolean launch(ServerLevel level, ServerPlayer user, Vec3 target, int power, boolean cinematic) {
        ItemStack held = user.getMainHandItem().getItem() == this ? user.getMainHandItem() : user.getOffhandItem();
        int mode = mode(held);
        // wormhole on the far side of the target, facing the user: the squad walks out toward him
        Vec3 flat = new Vec3(target.x - user.getX(), 0, target.z - user.getZ());
        Vec3 dir = flat.lengthSqr() < 1.0e-4 ? new Vec3(0, 0, 1) : flat.normalize();
        Vec3 ground = surface(level, target.add(dir.scale(areaRadius(power) * 0.75)));
        if (!level.isPositionEntityTicking(BlockPos.containing(ground))) ground = surface(level, target);
        if (!level.isPositionEntityTicking(BlockPos.containing(ground))) {
            user.displayClientMessage(Component.translatableWithFallback("message.skyforce.space.no_target",
                    "No target in range (%s blocks)", 0).withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        Vec3 portal = ground.add(0, 7.0, 0);
        WormholeEntity hole = SkyEntities.WORMHOLE.get().create(level);
        if (hole == null) return false;
        hole.setup(portal, user, power, target, false);
        hole.setYRot(AlienEntity.yawTo(portal, target));
        level.addFreshEntity(hole);
        level.playSound(null, portal.x, portal.y, portal.z, com.craftostudio.skyforce.registry.SkySounds.PORTAL_OPEN.get(),
                SoundSource.HOSTILE, 10.0f, 1.0f);

        Invasion.schedule(level, new Invasion(user.getUUID(), ground, target, power, mode, cinematic));
        return true;
    }

    private static Vec3 surface(ServerLevel level, Vec3 p) {
        return new Vec3(p.x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(p.x), Mth.floor(p.z)), p.z);
    }

    /** Spawns the squad one by one out of the wormhole (tripods first), then is done. */
    static final class Invasion {
        private static final java.util.Map<ServerLevel, List<Invasion>> RUNNING = new java.util.WeakHashMap<>();
        final java.util.UUID owner;
        final Vec3 home, center;
        final int power, mode;
        final boolean cinematic;
        int tick, spawned;

        Invasion(java.util.UUID owner, Vec3 home, Vec3 center, int power, int mode, boolean cinematic) {
            this.owner = owner;
            this.home = home;
            this.center = center;
            this.power = power;
            this.mode = mode;
            this.cinematic = cinematic;
        }

        static void schedule(ServerLevel level, Invasion invasion) {
            RUNNING.computeIfAbsent(level, l -> new java.util.ArrayList<>()).add(invasion);
        }

        /** Server level tick (AlienSetup). Not saved: a restart mid-arrival just ends the arrival. */
        static void tickAll(ServerLevel level) {
            List<Invasion> list = RUNNING.get(level);
            if (list != null) list.removeIf(i -> i.tick(level));
        }

        /** True when the whole squad is out. */
        boolean tick(ServerLevel level) {
            tick++;
            int tripods = tripodCount(power, mode), drones = droneCount(power, mode);
            if (tick < 30 || tick % 12 != 0) return false; // the wormhole opens first
            if (!level.isPositionEntityTicking(BlockPos.containing(home))) return true;
            int fight = fightTicks(power);
            if (spawned < tripods) {
                spawn(level, SkyEntities.ALIEN_TRIPOD.get(), home, spawned == 0 && cinematic, fight, spawned);
                spawned++;
            } else {
                Vec3 gate = home.add(0, 7.0, 0); // drones fly straight out of the wormhole
                for (int i = 0; i < 2 && spawned < tripods + drones; i++, spawned++) {
                    spawn(level, SkyEntities.ALIEN_DRONE.get(), gate, false, fight - 40, spawned - tripods);
                }
            }
            return spawned >= tripods + drones;
        }

        private void spawn(ServerLevel level, EntityType<? extends AlienEntity> type, Vec3 at, boolean cine, int fight, int slot) {
            AlienEntity e = type.create(level);
            if (e == null) return;
            e.moveTo(at.x, at.y, at.z, AlienEntity.yawTo(at, center), 0f);
            e.init(at, center, owner, power, mode, cine, fight, slot);
            level.addFreshEntity(e);
        }
    }
}
