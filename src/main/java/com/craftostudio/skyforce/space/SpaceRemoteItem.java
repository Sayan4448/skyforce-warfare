package com.craftostudio.skyforce.space;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.cinema.RemoteTargeting;
import com.craftostudio.skyforce.cinema.SelectableRemote;
import com.craftostudio.skyforce.config.SkyConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Base of the six V5 space remotes (Jupiter cannon, planetary strike, black hole, mothership, cruise missile, MIRV).
 * Everything but the weapon itself lives here, the same as the orbital and airstrike remotes:
 * <ul>
 * <li>power level 1-5 on the stack ({@link #POWER_TAG}, default {@link #DEFAULT_POWER}): sneak + mouse wheel (stops at
 * the ends) or sneak + right click (wraps), through {@code cinema.RemoteSelectMessage}, so it also works while
 * recharging; shown in the action bar and the tooltip;</li>
 * <li>right click on a block up to {@link #range()} blocks (less when the server simulation distance is shorter, and only
 * where entities tick: a weapon spawned elsewhere would never run), or anywhere for {@link #needsTarget()} = false;</li>
 * <li>a per-player recharge of {@link #cooldownTicks()} kept in the persisted player data (survives relog, death and
 * dimension change; the vanilla item cooldown is only its client mirror, restored on login), creative players only get
 * {@link #CREATIVE_COOLDOWN_TICKS} and no durability cost;</li>
 * <li>danger zone: a user within {@link #blastRadius(int)} + {@link #DANGER_MARGIN} of the target gets no cinematic,
 * only a red warning, so he can run ({@code cinematic} = false in {@link #launch}).</li>
 * </ul>
 * Subclasses implement {@link #launch} (server: spawn the weapon, owned by the user) and {@link #blastRadius}; the cost
 * (recharge, durability, stat) is only charged when {@link #launch} returns true.
 */
public abstract class SpaceRemoteItem extends Item implements SelectableRemote {
    public static final int MIN_POWER = 1, MAX_POWER = 5, DEFAULT_POWER = 3;
    public static final String POWER_TAG = "PowerLevel";
    public static final double DEFAULT_RANGE = 256.0;
    /** Creative players: no persisted recharge, only this anti double-click cooldown. */
    public static final int CREATIVE_COOLDOWN_TICKS = 20;
    /** Extra blocks around the blast radius counted as the blast zone (warning, no cinematic). */
    public static final double DANGER_MARGIN = 6.0;

    /** Every space remote, for the recharge mirror sync on login / respawn / dimension change. */
    private static final List<SpaceRemoteItem> ALL = new ArrayList<>();

    protected SpaceRemoteItem(Properties properties) {
        super(properties);
        ALL.add(this);
    }

    // ---- what each weapon defines ----------------------------------------------------------------

    /**
     * Server: launches the weapon on {@code target} (the aimed block hit; for {@link #needsTarget()} = false, the aimed
     * point or {@link #range()} blocks ahead). The user owns it (protections, PvP: use {@link SpaceBlast} or its helpers
     * for anything that hurts or breaks). {@code cinematic}: the user is outside the blast zone and may get the cinematic
     * (his client checks {@code SkyClientConfig.CINEMATIC_SPACE}). Return false to refuse (say why in the action bar):
     * nothing is charged then.
     */
    public abstract boolean launch(ServerLevel level, ServerPlayer user, Vec3 target, int power, boolean cinematic);

    /** Same as {@link #launch(ServerLevel, ServerPlayer, Vec3, int, boolean)}, with the remote stack actually used. */
    protected boolean launch(ServerLevel level, ServerPlayer user, Vec3 target, int power, boolean cinematic, ItemStack used) {
        return launch(level, user, target, power, cinematic);
    }

    /**
     * Blast radius at this power level, {@code SkyConfig.EXPLOSION_SCALE} included (use {@link SpaceBlast#radius}), for
     * the danger zone, the tooltip and the action bar. Safe without a loaded world (config getters fall back).
     */
    public abstract float blastRadius(int power);

    /** English tooltip line used when the lang file has no {@code tooltip.skyforce.<item id>.desc}. */
    protected abstract String descriptionFallback();

    /** Aiming range in blocks (capped by the server simulation distance). */
    public double range() {
        return DEFAULT_RANGE;
    }

    /** False for weapons fired from the user that need no block target (the cruise missile). */
    public boolean needsTarget() {
        return true;
    }

    /** Survival recharge in ticks (server config, synced to clients). */
    public int cooldownTicks() {
        return SkyConfig.spaceCooldownTicks();
    }

    /** Action bar line after a successful launch (outside the blast zone), or null for none (the weapon says it). */
    @Nullable
    protected Component launchedMessage(int power) {
        return Component.translatableWithFallback("message.skyforce.space.launched", "%s: target locked", getDescription())
                .withStyle(ChatFormatting.GOLD);
    }

    // ---- power level ---------------------------------------------------------------------------

    public static int clampPower(int power) {
        return Mth.clamp(power, MIN_POWER, MAX_POWER);
    }

    /** Power level stored on the stack (1-5, default {@link #DEFAULT_POWER}). */
    public static int power(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.contains(POWER_TAG, Tag.TAG_ANY_NUMERIC) ? clampPower(tag.getInt(POWER_TAG)) : DEFAULT_POWER;
    }

    @Override
    public void select(ServerPlayer player, ItemStack stack, int delta, boolean wrap) {
        int old = power(stack);
        int next = old + delta;
        if (wrap) {
            if (next > MAX_POWER) next = MIN_POWER;
            if (next < MIN_POWER) next = MAX_POWER;
        } else {
            next = clampPower(next);
        }
        if (next != old) {
            stack.getOrCreateTag().putInt(POWER_TAG, next);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(),
                    SoundSource.PLAYERS, 0.4f, 0.8f + 0.12f * next);
        }
        player.displayClientMessage(powerLine(next), true);
    }

    /** "Black hole power: [3 full squares, 2 empty] 3/5 (radius 18 blocks)" */
    protected Component powerLine(int level) {
        StringBuilder bars = new StringBuilder();
        for (int i = 1; i <= MAX_POWER; i++) bars.append(i <= level ? '■' : '□');
        ChatFormatting colour = level >= 5 ? ChatFormatting.RED : level >= 3 ? ChatFormatting.GOLD : ChatFormatting.YELLOW;
        return Component.translatableWithFallback("message.skyforce.space.power", "%s power: %s %s/5 (radius %s blocks)",
                        getDescription(), Component.literal(bars.toString()).withStyle(colour), level, Mth.floor(blastRadius(level)))
                .withStyle(ChatFormatting.AQUA);
    }

    // ---- use -----------------------------------------------------------------------------------

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSecondaryUseActive()) {
            // Normally caught client-side (cinema.client.RemoteSelectInput) and sent as a RemoteSelectMessage.
            if (!level.isClientSide) select((ServerPlayer) player, stack, 1, true);
            return InteractionResultHolder.consume(stack);
        }
        if (level.isClientSide) {
            // Swing feedback only; the server result is authoritative.
            if (!needsTarget()) return InteractionResultHolder.success(stack);
            return RemoteTargeting.aim(level, player, range()).getType() == HitResult.Type.BLOCK
                    ? InteractionResultHolder.success(stack) : InteractionResultHolder.fail(stack);
        }
        ServerPlayer user = (ServerPlayer) player;
        ServerLevel serverLevel = user.serverLevel();

        int left = rechargeLeft(user);
        if (left > 0) {
            syncRecharge(user); // the client thought it was ready: its mirror was lost
            user.displayClientMessage(Component.translatableWithFallback("message.skyforce.space.cooldown",
                    "Recharging: %s s", (left + 19) / 20).withStyle(ChatFormatting.YELLOW), true);
            return InteractionResultHolder.fail(stack);
        }

        double range = RemoteTargeting.serverRange(serverLevel, range());
        BlockHitResult hit = RemoteTargeting.aim(level, player, range);
        Vec3 target;
        if (needsTarget()) {
            // A weapon where entities do not tick would never run (no damage, recharge lost): refuse it, charge nothing.
            if (hit.getType() != HitResult.Type.BLOCK || !serverLevel.isPositionEntityTicking(hit.getBlockPos())) {
                user.displayClientMessage(Component.translatableWithFallback("message.skyforce.space.no_target",
                        "No target in range (%s blocks)", (int) range).withStyle(ChatFormatting.GRAY), true);
                return InteractionResultHolder.fail(stack);
            }
            target = hit.getLocation();
        } else {
            target = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation()
                    : user.getEyePosition().add(user.getViewVector(1f).scale(range));
        }

        int power = power(stack);
        // Decided before the launch: a user inside the blast zone gets no cinematic (it would hold him still and hide the
        // DANGER warning), only the warning, so he can run (V4 contract section 3).
        boolean inDanger = needsTarget() && inDangerZone(user.position(), target, power);
        if (!launch(serverLevel, user, target, power, !inDanger, stack)) return InteractionResultHolder.fail(stack);

        startRecharge(user);
        stack.hurtAndBreak(1, user, p -> p.broadcastBreakEvent(hand)); // no-op in creative
        user.awardStat(Stats.ITEM_USED.get(this));
        if (inDanger) {
            user.displayClientMessage(Component.translatableWithFallback("message.skyforce.space.danger",
                    "DANGER: you are in the blast zone!").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), true);
        } else {
            Component launched = launchedMessage(power);
            if (launched != null) user.displayClientMessage(launched, true);
        }
        return InteractionResultHolder.consume(stack);
    }

    /** Whether {@code pos} is in the blast zone of this weapon at {@code power} on {@code target}. */
    public boolean inDangerZone(Vec3 pos, Vec3 target, int power) {
        return withinDanger(pos, target, blastRadius(power));
    }

    /** Same, from a known blast radius (clients: the radius sent with a visual). */
    public static boolean withinDanger(Vec3 pos, Vec3 target, float radius) {
        double danger = radius + DANGER_MARGIN;
        return pos.distanceToSqr(target) < danger * danger;
    }

    // ---- recharge (persisted per player and per remote) ----------------------------------------------

    /** Persisted-data key of this remote's last use: "skyforce:<item id>_used". */
    private String usedKey() {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(this);
        return SkyForce.MOD_ID + ":" + (id == null ? "space_remote" : id.getPath()) + "_used";
    }

    private static long gameTime(ServerPlayer player) {
        return player.server.overworld().getGameTime(); // shared by every dimension
    }

    /** Ticks before this player may use this remote again (0 = ready). */
    public int rechargeLeft(ServerPlayer player) {
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        String key = usedKey();
        if (!persisted.contains(key, Tag.TAG_LONG)) return 0;
        long since = gameTime(player) - persisted.getLong(key);
        if (since < 0) return 0; // saved in another world: its clock means nothing here
        long left = cooldownTicks() - since;
        return left > 0 ? (int) left : 0;
    }

    private void startRecharge(ServerPlayer player) {
        if (player.getAbilities().instabuild) {
            player.getCooldowns().addCooldown(this, CREATIVE_COOLDOWN_TICKS);
            return;
        }
        CompoundTag data = player.getPersistentData();
        CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG); // a detached new tag when missing
        persisted.putLong(usedKey(), gameTime(player));
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        int ticks = cooldownTicks();
        if (ticks > 0) player.getCooldowns().addCooldown(this, ticks);
    }

    /** Re-sends the remaining recharge to the client mirror (the item cooldown), which a new client player has lost. */
    public void syncRecharge(ServerPlayer player) {
        int left = rechargeLeft(player);
        if (left > 0) player.getCooldowns().addCooldown(this, left);
    }

    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class RechargeSync {
        @SubscribeEvent
        public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) syncAll(player);
        }

        @SubscribeEvent
        public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) syncAll(player);
        }

        @SubscribeEvent
        public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) syncAll(player);
        }

        private static void syncAll(ServerPlayer player) {
            for (SpaceRemoteItem remote : ALL) remote.syncRecharge(player);
        }

        private RechargeSync() {}
    }

    // ---- display ---------------------------------------------------------------------------------

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int power = power(stack);
        int radius = Mth.floor(blastRadius(power));
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(this);
        String desc = "tooltip." + SkyForce.MOD_ID + "." + (id == null ? "space_remote" : id.getPath()) + ".desc";
        tooltip.add(Component.translatableWithFallback(desc, descriptionFallback()).withStyle(ChatFormatting.DARK_AQUA));
        tooltip.add((needsTarget()
                ? Component.translatableWithFallback("tooltip.skyforce.space_remote.use",
                        "Right click on a block (up to %s blocks)", (int) range())
                : Component.translatableWithFallback("tooltip.skyforce.space_remote.use_free",
                        "Right click: launch (range %s blocks)", (int) range())).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.space_remote.power",
                "Power: %s/5 (radius %s blocks)", power, radius).withStyle(power >= 5 ? ChatFormatting.RED : ChatFormatting.GOLD));
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.space_remote.power_keys",
                "Sneak + mouse wheel or sneak + right click: change the power").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.space_remote.recharge",
                "Recharge: %s s", cooldownTicks() / 20).withStyle(ChatFormatting.GRAY));
        if (needsTarget()) {
            tooltip.add(Component.translatableWithFallback("tooltip.skyforce.space_remote.warning",
                    "Stay more than %s blocks away from the target!", radius + (int) DANGER_MARGIN).withStyle(ChatFormatting.RED));
        }
    }
}
