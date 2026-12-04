package com.craftostudio.skyforce.aliens;

import com.craftostudio.skyforce.cinema.CinemaHooks;
import com.craftostudio.skyforce.cinema.RemoteTargeting;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import com.craftostudio.skyforce.space.WormholeEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Calls an alien invasion: a {@link WormholeEntity} opens on the far side of the target, then tripod walkers and a drone
 * swarm come through, fight around the target, and leave through the wormhole.
 * <p>Settings: sneak + mouse wheel = power (1-5: area, squad size, duration); sneak + right click = attack mode
 * ({@link AlienEntity#MODE_PRECISE} deep focused heat ray and focus fire, {@link AlienEntity#MODE_WIDE} sweeping ray,
 * spread-out swarm, more drones, or V9 {@link AlienEntity#MODE_CONTROL}: right click on a block or an entity orders the
 * user's own squad there instead of calling an invasion; no recharge, see {@link #order}).
 */
public class AlienInvasionRemoteItem extends SpaceRemoteItem {
    public static final String MODE_TAG = "AlienMode";
    /** Control mode: at most one order every this many ticks per player. */
    private static final int ORDER_INTERVAL = 10;
    private static final String ORDER_KEY = "skyforce.alien_order_tick";
    private static final DustParticleOptions MARK = new DustParticleOptions(new org.joml.Vector3f(0.35f, 1.0f, 0.45f), 2.0f);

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
        return tag == null ? AlienEntity.MODE_PRECISE : Mth.clamp(tag.getInt(MODE_TAG), AlienEntity.MODE_PRECISE, AlienEntity.MODE_CONTROL);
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

    /** Sneak + right click (wrap) cycles the 3 modes; sneak + wheel changes the power. */
    @Override
    public void select(ServerPlayer player, ItemStack stack, int delta, boolean wrap) {
        if (!wrap) {
            super.select(player, stack, delta, false);
            return;
        }
        int next = (mode(stack) + 1) % 3;
        stack.getOrCreateTag().putInt(MODE_TAG, next);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(),
                SoundSource.PLAYERS, 0.4f, 0.8f + 0.4f * next);
        player.displayClientMessage(modeLine(next).copy().append(" ").append(powerLine(power(stack))), true);
    }

    public static Component modeName(int mode) {
        if (mode == AlienEntity.MODE_CONTROL) {
            return Component.translatableWithFallback("message.skyforce.alien.mode.control", "CONTROL (orders)").withStyle(ChatFormatting.GOLD);
        }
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
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.alien.control_hint",
                "Control mode: aim at a block or an entity, right click sends your aliens there").withStyle(ChatFormatting.DARK_GRAY));
    }

    // ---- control mode (V9) -----------------------------------------------------------------------

    /** Control mode: a plain right click is an order to the squad, not a launch (so it ignores the recharge). */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSecondaryUseActive() || mode(stack) != AlienEntity.MODE_CONTROL) return super.use(level, player, hand);
        if (level.isClientSide) return InteractionResultHolder.success(stack);
        order((ServerPlayer) player);
        return InteractionResultHolder.consume(stack);
    }

    /**
     * Server only, nothing comes from the client but the click: the remote is in the hand that clicked (checked by
     * {@link #use}), the aim is ray-cast here (block or living entity, {@link #range()} capped by the simulation
     * distance, never through unloaded chunks), the target must be where entities tick, one order per
     * {@link #ORDER_INTERVAL} ticks, and only the aliens owned by this player obey (drones and tripods).
     */
    private void order(ServerPlayer user) {
        if (!user.isAlive() || user.isSpectator()) return;
        ServerLevel level = user.serverLevel();
        long now = level.getGameTime();
        CompoundTag data = user.getPersistentData();
        long last = data.getLong(ORDER_KEY);
        if (now >= last && now - last < ORDER_INTERVAL) return;
        data.putLong(ORDER_KEY, now);

        double range = RemoteTargeting.serverRange(level, range());
        BlockHitResult block = RemoteTargeting.aim(level, user, range);
        Vec3 eye = user.getEyePosition(), end = block.getLocation();
        EntityHitResult aimed = ProjectileUtil.getEntityHitResult(level, user, eye, end, new AABB(eye, end).inflate(1.0),
                e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator() && !(e instanceof AlienEntity), 0.6f);
        LivingEntity foe = aimed == null ? null : (LivingEntity) aimed.getEntity();
        Vec3 point = foe != null ? foe.position() : end;
        if ((foe == null && block.getType() != HitResult.Type.BLOCK) || !level.isPositionEntityTicking(BlockPos.containing(point))) {
            user.displayClientMessage(Component.translatableWithFallback("message.skyforce.space.no_target",
                    "No target in range (%s blocks)", (int) range).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        int sent = 0;
        for (AlienEntity alien : level.getEntities(EntityTypeTest.forClass(AlienEntity.class),
                a -> a.isAlive() && !a.leaving() && user.getUUID().equals(a.ownerId()))) {
            alien.order(point, foe);
            sent++;
        }
        if (sent == 0) {
            user.displayClientMessage(Component.translatableWithFallback("message.skyforce.alien.order.none",
                    "No aliens under your command: call an invasion first (Precise or Wide mode)").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        // short marker, for the caller only: a ring on the target and a rising line
        double y = point.y + (foe != null ? foe.getBbHeight() * 0.5 : 0.2);
        for (int i = 0; i < 16; i++) {
            double a = i * (Math.PI / 8.0);
            level.sendParticles(user, MARK, true, point.x + Math.cos(a) * 1.5, y, point.z + Math.sin(a) * 1.5, 1, 0, 0, 0, 0);
        }
        level.sendParticles(user, ParticleTypes.END_ROD, true, point.x, y + 1.5, point.z, 12, 0.05, 1.2, 0.05, 0.01);
        user.playNotifySound(SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 0.6f, 1.6f);
        user.displayClientMessage(Component.translatableWithFallback("message.skyforce.alien.order",
                "Order sent: %s aliens attacking", sent).withStyle(ChatFormatting.GOLD), true);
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

        // V9: the cinematic is the cinema module's (its own s2c message), no longer the first tripod's flag
        Invasion.schedule(level, new Invasion(user.getUUID(), ground, target, power, mode, false));
        if (cinematic) CinemaHooks.alienInvasion(user, target, portal, mode);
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
