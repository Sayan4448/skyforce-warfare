package com.craftostudio.skyforce.launcher;

import com.craftostudio.skyforce.weapon.PersistedRecharge;
import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.BombType;
import com.craftostudio.skyforce.cinema.CinemaHooks;
import com.craftostudio.skyforce.bombs.HeavyBombEntity;
import com.craftostudio.skyforce.guided.GuidedPhysics;
import com.craftostudio.skyforce.guided.MirvMissileEntity;
import com.craftostudio.skyforce.guided.WarheadEntity;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import com.craftostudio.skyforce.weapon.MissileStrikes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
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
 * Server side of the launcher: checks a fire request, takes the ammo and launches through the existing gates (the
 * missile strike, the MIRV, a guided warhead, a heavy bomb), always owned by the firing player. Every launch leaves
 * the plate (V8 launcher: the block above it) in a smoke column with visual-only ascent missiles
 * ({@link LauncherMissileEntity}); the cruise missile then comes down on the target from above, and a bomb comes down
 * as its missile version (visual), the real bomb being dropped right above the ground when it lands.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID)
public final class LauncherFire {
    public static final double MAX_RANGE = 2000.0, MIN_RANGE = 16.0, USE_RANGE = 8.0;
    public static final int COOLDOWN = 100;   // ticks between two launches of one block
    private static final java.util.Map<UUID, Long> LAST_REQUEST = new java.util.HashMap<>(); // server thread only
    private static final int HOP = 40;        // ascent ticks before the cruise missile / bomb comes down on the target
    private static final double CRUISE_DROP = 90.0, BOMB_DROP = 60.0, BOMB_SPEED = 1.5;

    /** {@code impact}: the bomb missile is diving, drop the real bomb when it lands. */
    private record Pending(ServerLevel level, long at, int type, Vec3 target, UUID owner, int power, boolean impact) {}

    private static final List<Pending> PENDING = new ArrayList<>(); // server thread only

    /** Who may open and fire a launcher: alive, may build here (spawn protection, adventure mode), next to it. */
    public static boolean mayUse(ServerPlayer p, BlockPos pos) {
        return p.isAlive() && !p.isSpectator() && p.mayBuild() && p.level().mayInteract(p, pos)
                && p.distanceToSqr(Vec3.atCenterOf(pos)) <= USE_RANGE * USE_RANGE;
    }

    /** C2S fire request, untrusted: every field is checked here. */
    static void handle(ServerPlayer p, BlockPos pos, int type, int count, double x, double z) {
        if (!(p.containerMenu instanceof LauncherMenu menu) || !menu.pos.equals(pos) || !menu.stillValid(p) || !mayUse(p, pos)) return;
        ServerLevel level = p.serverLevel();
        if (!(level.getBlockEntity(pos) instanceof LauncherBlockEntity be)) return;
        if (!LauncherOrdnance.valid(type) || !Double.isFinite(x) || !Double.isFinite(z)) return;
        if (count < 1 || count > MissileStrikes.MAX_MISSILES) return;
        // fires from the plate; a V8 launcher (no plate) from the block above it
        BlockPos plate = MissileLauncherBlock.plate(level, pos, level.getBlockState(pos));
        BlockPos clear = plate != null ? plate.above() : pos.above();
        Vec3 pad = plate != null ? Vec3.atBottomCenterOf(plate).add(0.0, 0.2, 0.0) : Vec3.atBottomCenterOf(clear);
        double d2 = (x - pad.x) * (x - pad.x) + (z - pad.z) * (z - pad.z);
        if (d2 > MAX_RANGE * MAX_RANGE || !level.getWorldBorder().isWithinBounds(x, z)) {
            refuse(p, "range", "Target out of range (max %s blocks)", (int) MAX_RANGE);
            return;
        }
        if (d2 < MIN_RANGE * MIN_RANGE) {
            refuse(p, "too_close", "Target too close to the launcher (min %s blocks)", (int) MIN_RANGE);
            return;
        }
        long now = level.getGameTime();
        Long last = LAST_REQUEST.put(p.getUUID(), now); // every request, refused ones too
        if (last != null && now >= last && now - last < 4) return;
        long wait = be.lastFire + COOLDOWN - now;
        if (wait > 0) {
            refuse(p, "cooldown", "Reloading: %s s", (wait + 19) / 20);
            return;
        }
        boolean heavy = type == LauncherOrdnance.CRUISE || type == LauncherOrdnance.MIRV;
        int left = Math.max(PersistedRecharge.LAUNCHER.left(p), heavy ? PersistedRecharge.LAUNCHER_HEAVY.left(p) : 0);
        if (left > 0) {
            refuse(p, "cooldown", "Reloading: %s s", (left + 19) / 20);
            return;
        }
        // ammo counted and consumed on the block's own container (never a stale menu copy)
        if (menu.items != be.items) return;
        int ammo = count(be.items, type);
        if (ammo <= 0) {
            refuse(p, "no_ammo", "No ammo for %s in the launcher", LauncherOrdnance.name(type, count));
            return;
        }
        if (!level.getBlockState(clear).getCollisionShape(level, clear).isEmpty()) {
            refuse(p, "blocked", "The launcher is blocked: clear the block above it");
            return;
        }
        // Impact only where entities tick; refused with the same generic text as range (no loaded-chunk oracle).
        if (!level.isPositionEntityTicking(BlockPos.containing(x, pad.y, z))) {
            PersistedRecharge.LAUNCHER.start(p); // each probe costs a reload: no free loaded-chunk scanning
            refuse(p, "range", "Target out of range (max %s blocks)", (int) MAX_RANGE);
            return;
        }
        Vec3 target = new Vec3(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)), z);
        int used = type == LauncherOrdnance.SALVO_TYPE ? Math.min(ammo, count) : 1;
        ItemStack round = first(be.items, type);
        int power = type == LauncherOrdnance.CRUISE || type == LauncherOrdnance.MIRV ? SpaceRemoteItem.power(round) : 1;

        if (type == LauncherOrdnance.MIRV) {
            if (MirvMissileEntity.launch(level, p, pad, target, power, false) == null) {
                refuse(p, "blocked", "The launcher is blocked: clear the block above it");
                return;
            }
            level.playSound(null, pad.x, pad.y, pad.z, SkySounds.MIRV_LAUNCH.get(), SoundSource.BLOCKS, 8.0f, 1.0f);
        } else {
            // visual only, one after the other
            for (int i = 0; i < used; i++) LauncherMissileEntity.spawn(level, pad, new Vec3(0.0, 0.6, 0.0), type, HOP, i * 3);
            if (type == LauncherOrdnance.SALVO_TYPE) MissileStrikes.schedule(level, target, p, used); // flies on its own
            else PENDING.add(new Pending(level, now + HOP, type, target, p.getUUID(), power, false));
            level.playSound(null, pad.x, pad.y, pad.z, SkySounds.CRUISE_BOOST.get(), SoundSource.BLOCKS, 6.0f, 0.9f);
        }
        take(be.items, type, used);
        PersistedRecharge.LAUNCHER.start(p);
        if (heavy) PersistedRecharge.LAUNCHER_HEAVY.start(p);
        be.lastFire = now;
        be.setChanged();
        level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, pad.x, pad.y + 0.5, pad.z, 40, 0.3, 1.5, 0.3, 0.04);
        level.sendParticles(ParticleTypes.FLAME, pad.x, pad.y + 0.2, pad.z, 20, 0.3, 0.1, 0.3, 0.05);
        p.displayClientMessage(Component.translatableWithFallback("message.skyforce.launcher.fired", "%s launched at %s / %s",
                LauncherOrdnance.name(type, used), Mth.floor(x), Mth.floor(z)).withStyle(ChatFormatting.GOLD), true);
        CinemaHooks.launcherFired(p, pad, target, type, HOP);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || PENDING.isEmpty()) return;
        long now = level.getGameTime();
        List<Pending> next = new ArrayList<>();
        for (Iterator<Pending> it = PENDING.iterator(); it.hasNext(); ) {
            Pending pd = it.next();
            if (pd.level != level || now < pd.at) continue;
            it.remove();
            ServerPlayer owner = level.getServer().getPlayerList().getPlayer(pd.owner);
            // Fail closed: the owner left, or the target area stopped ticking during the ascent.
            if (owner == null || !GuidedPhysics.ticks(level, pd.target)) {
                if (owner != null) refuse(owner, "lost", "Launch lost: the target area is no longer loaded");
                continue;
            }
            Vec3 t = pd.target;
            if (pd.type == LauncherOrdnance.CRUISE) {
                Vec3 from = new Vec3(t.x, Math.min(t.y + CRUISE_DROP, level.getMaxBuildHeight() - 4.0), t.z);
                WarheadEntity.spawn(level, from, pd.owner, pd.power, t, new Vec3(0.0, -2.0, 0.0), 0);
            } else if (!pd.impact) {
                // the missile version dives (visual), the real bomb is dropped when it lands
                Vec3 from = new Vec3(t.x, Math.min(t.y + BOMB_DROP, level.getMaxBuildHeight() - 4.0), t.z);
                int fall = Math.max(1, (int) Math.ceil((from.y - t.y - 2.0) / BOMB_SPEED));
                LauncherMissileEntity.spawn(level, from, new Vec3(0.0, -BOMB_SPEED, 0.0), pd.type, fall, 0);
                next.add(new Pending(level, now + fall, pd.type, t, pd.owner, pd.power, true));
            } else {
                BombType bomb = LauncherOrdnance.bomb(pd.type);
                HeavyBombEntity.drop(level, t.add(0.0, 2.0, 0.0), new Vec3(0.0, -BOMB_SPEED, 0.0), bomb, owner);
            }
        }
        PENDING.addAll(next);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PENDING.clear();
    }

    private static ItemStack first(Container c, int type) {
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (LauncherOrdnance.isAmmo(type, s)) return s.copy();
        }
        return ItemStack.EMPTY;
    }

    private static int count(Container c, int type) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) if (LauncherOrdnance.isAmmo(type, c.getItem(i))) n += c.getItem(i).getCount();
        return n;
    }

    private static void take(Container c, int type, int n) {
        for (int i = 0; i < c.getContainerSize() && n > 0; i++) {
            ItemStack s = c.getItem(i);
            if (!LauncherOrdnance.isAmmo(type, s)) continue;
            int k = Math.min(n, s.getCount());
            c.removeItem(i, k);
            n -= k;
        }
    }

    private static void refuse(ServerPlayer p, String key, String fallback, Object... args) {
        p.displayClientMessage(Component.translatableWithFallback("message.skyforce.launcher." + key, fallback, args)
                .withStyle(ChatFormatting.RED), true);
    }

    private LauncherFire() {}
}
