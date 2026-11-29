package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Server: the missile salvos called by the strike remote. Each strike waits {@link #DELAY} ticks (the laser marker,
 * drawn by the clients from a {@link StrikeMarkerMessage}), then {@link #MISSILES} missiles start {@link #HEIGHT}
 * blocks above the area, one every {@link #STAGGER} ticks, and dive on random points within {@link #SPREAD} blocks.
 * Fail closed: when its caller is offline, or the area no longer ticks, the rest of the salvo is cancelled.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MissileStrikes {
    public static final int DELAY = 60;        // 3 s
    public static final int MISSILES = 6, MAX_MISSILES = 12; // default / max salvo (left click on the remote)
    public static final double SPREAD = 6.0;
    public static final double HEIGHT = 80.0;
    private static final int STAGGER = 3;
    private static final float LAUNCH_SPEED = 3.0f;
    private static final float DAMAGE = 8.0f;
    private static final double MARKER_RANGE = 512.0;
    /** Marker duration on the clients: wait, salvo, and the fall of the last missile. */

    private static final class Strike {
        final ServerLevel level;
        final Vec3 target;
        final UUID caller;
        final long fireAt;
        final int count;
        int fired;

        Strike(ServerLevel level, Vec3 target, UUID caller, long fireAt, int count) {
            this.level = level;
            this.target = target;
            this.caller = caller;
            this.fireAt = fireAt;
            this.count = count;
        }
    }

    private static final List<Strike> PENDING = new ArrayList<>(); // server thread only

    /** Calls a strike on {@code target}; the caller's remote has checked range, recharge and that the area ticks. */
    public static void schedule(ServerLevel level, Vec3 target, ServerPlayer caller, int count) {
        PENDING.add(new Strike(level, target, caller.getUUID(), level.getGameTime() + DELAY, count));
        StrikeMarkerMessage marker = new StrikeMarkerMessage(target, caller.getId(), DELAY + count * STAGGER + 25, (float) SPREAD);
        for (ServerPlayer p : level.players()) {
            if (p == caller || p.position().distanceToSqr(target) < MARKER_RANGE * MARKER_RANGE) NetworkHandler.sendToPlayer(marker, p);
        }
        level.playSound(null, caller.getX(), caller.getEyeY(), caller.getZ(), SkySounds.LOCK_TONE.get(), SoundSource.PLAYERS, 1.0f, 1.2f);
        level.playSound(null, target.x, target.y, target.z, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.BLOCKS, 3.0f, 1.8f);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || PENDING.isEmpty()) return;
        long now = level.getGameTime();
        for (Iterator<Strike> it = PENDING.iterator(); it.hasNext(); ) {
            Strike s = it.next();
            if (s.level != level) continue;
            if (now < s.fireAt) {
                if ((s.fireAt - now) % 20 == 0) {
                    level.playSound(null, s.target.x, s.target.y, s.target.z, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.BLOCKS, 3.0f, 1.8f);
                }
                continue;
            }
            ServerPlayer caller = level.getServer().getPlayerList().getPlayer(s.caller);
            if (caller == null || !level.isPositionEntityTicking(BlockPos.containing(s.target))) {
                if (caller != null) {
                    caller.displayClientMessage(Component.translatableWithFallback("message.skyforce.strike_remote.lost",
                            "Strike cancelled: target out of range").withStyle(ChatFormatting.GRAY), true);
                }
                it.remove();
                continue;
            }
            while (s.fired < s.count && now >= s.fireAt + (long) s.fired * STAGGER) {
                launch(level, s, caller);
                s.fired++;
            }
            if (s.fired >= s.count) it.remove();
        }
    }

    /** One missile from the sky above a random point of the area, diving on it. */
    private static void launch(ServerLevel level, Strike s, ServerPlayer caller) {
        RandomSource r = level.random;
        double angle = r.nextDouble() * Math.PI * 2.0, dist = SPREAD * Math.sqrt(r.nextDouble());
        Vec3 aim = s.target.add(Math.cos(angle) * dist, 0.0, Math.sin(angle) * dist);
        double y = Math.min(s.target.y + HEIGHT, level.getMaxBuildHeight() - 2.0);
        Vec3 from = new Vec3(aim.x + (r.nextDouble() - 0.5) * 8.0, Math.max(y, s.target.y + 8.0), aim.z + (r.nextDouble() - 0.5) * 8.0);
        MissileEntity missile = SkyEntities.MISSILE.get().create(level);
        if (missile == null) return;
        Vec3 dir = aim.subtract(from).normalize();
        missile.setPos(from.x, from.y, from.z);
        missile.setDamage(DAMAGE);
        missile.shoot(dir.x, dir.y, dir.z, LAUNCH_SPEED, 0.0f);
        WeaponRules.bindPlayer(missile, caller);
        level.addFreshEntity(missile);
        if (s.fired == 0) {
            level.playSound(null, s.target.x, s.target.y + 20.0, s.target.z, SkySounds.BOMB_WHISTLE.get(), SoundSource.BLOCKS, 4.0f, 1.2f);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PENDING.clear();
    }

    private MissileStrikes() {}
}
