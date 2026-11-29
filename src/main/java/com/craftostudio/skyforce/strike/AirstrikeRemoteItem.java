package com.craftostudio.skyforce.strike;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.BombItem;
import com.craftostudio.skyforce.bombs.BombType;
import com.craftostudio.skyforce.cinema.RemoteTargeting;
import com.craftostudio.skyforce.cinema.SelectableRemote;
import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkyItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Inventory;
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
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Airstrike remote: right click on a block (up to {@link #RANGE} blocks, less when the server simulation distance is
 * shorter) sends a heavy bomber ({@link StrikePlaneEntity}) that carpet-bombs a line across it with the selected bomb;
 * the caller owns the bombs (protections, PvP). Its load is every bomb of that type in the inventory, up to
 * {@link StrikePlaneEntity#capacity} (a full load, free, in creative), all consumed; 1 durability, and a
 * {@link #COOLDOWN}-tick recharge kept in the player's persisted data (survives relog and death; the item cooldown is only
 * its client mirror). Sneak + right click or sneak + mouse wheel: next bomb type among those in the inventory
 * (all 12 in creative), stored on the stack ({@link #BOMB_TAG}).
 */
public class AirstrikeRemoteItem extends Item implements SelectableRemote {
    public static final double RANGE = 300.0;
    public static final int COOLDOWN = 900;           // 45 s
    public static final int CREATIVE_COOLDOWN = 40;   // anti double click
    public static final String BOMB_TAG = "Bomb";
    private static final String USED_KEY = "skyforce:airstrike_used";

    public AirstrikeRemoteItem(Properties properties) {
        super(properties);
    }

    // ---- bomb selection ------------------------------------------------------------------------

    @Nullable
    public static BombType selected(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(BOMB_TAG, Tag.TAG_STRING)) return null;
        String id = tag.getString(BOMB_TAG);
        for (BombType type : BombType.values()) if (type.id().equals(id)) return type;
        return null;
    }

    private static void setSelected(Player player, ItemStack stack, BombType type) {
        stack.getOrCreateTag().putString(BOMB_TAG, type.id()); // tooltip
        // server truth on the player: a stack NBT edit can be overwritten by the client (creative slot sync)
        player.getPersistentData().putString("skyforce_airstrike_bomb", type.id());
    }

    @Nullable
    private static BombType selected(Player player, ItemStack stack) {
        String id = player.getPersistentData().getString("skyforce_airstrike_bomb");
        for (BombType type : BombType.values()) if (type.id().equals(id)) return type;
        return selected(stack);
    }

    /** Bombs of this type in the player's inventory (main, armour and offhand slots). */
    public static int count(Player player, BombType type) {
        Inventory inv = player.getInventory();
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.getItem() instanceof BombItem bomb && bomb.getBombType() == type) n += s.getCount();
        }
        return n;
    }

    /** Types the player can call: those in his inventory, or all of them in creative. */
    public static List<BombType> available(Player player) {
        List<BombType> list = new ArrayList<>();
        for (BombType type : BombType.values()) {
            if (player.getAbilities().instabuild || count(player, type) > 0) list.add(type);
        }
        return list;
    }

    /** The selected type if available, else the first available one, else null. */
    @Nullable
    private static BombType resolve(ItemStack stack, Player player) {
        List<BombType> list = available(player);
        if (list.isEmpty()) return null;
        BombType sel = selected(player, stack);
        return sel != null && list.contains(sel) ? sel : list.get(0);
    }

    @Override
    public void select(ServerPlayer player, ItemStack stack, int delta, boolean wrap) {
        List<BombType> list = available(player);
        if (list.isEmpty()) {
            player.displayClientMessage(Component.translatableWithFallback("message.skyforce.airstrike.no_bombs",
                    "No bombs in your inventory").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        BombType current = resolve(stack, player);
        int i = current == null ? 0 : list.indexOf(current);
        int next = i + delta;
        if (wrap) next = Math.floorMod(next, list.size());
        else next = Math.max(0, Math.min(list.size() - 1, next));
        BombType type = list.get(next);
        if (type != selected(player, stack)) {
            setSelected(player, stack, type);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(),
                    SoundSource.PLAYERS, 0.4f, 1.2f);
        }
        player.displayClientMessage(Component.translatableWithFallback("message.skyforce.airstrike.selected",
                "Bomb: %s (%s/%s) x%s", bombName(type), next + 1, list.size(), countText(player, type))
                .withStyle(ChatFormatting.GOLD), true);
    }

    private static Component bombName(BombType type) {
        return Component.translatable(SkyItems.BOMBS.get(type).get().getDescriptionId());
    }

    private static Object countText(Player player, BombType type) {
        return player.getAbilities().instabuild ? "∞" : count(player, type);
    }

    /** Removes {@code n} bombs of {@code type} (inventory slot order); returns how many it found. */
    private static int consume(Player player, BombType type, int n) {
        Inventory inv = player.getInventory();
        int taken = 0;
        for (int i = 0; i < inv.getContainerSize() && taken < n; i++) {
            ItemStack s = inv.getItem(i);
            if (s.getItem() instanceof BombItem bomb && bomb.getBombType() == type && !s.isEmpty()) {
                int k = Math.min(n - taken, s.getCount());
                s.shrink(k);
                taken += k;
            }
        }
        return taken;
    }

    // ---- use -----------------------------------------------------------------------------------

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            // Feedback only (swing); sneak + right click is sent as a RemoteSelectMessage by cinema.client.RemoteSelectInput.
            if (player.isSecondaryUseActive()) return InteractionResultHolder.consume(stack);
            return RemoteTargeting.aim(level, player, RANGE).getType() == HitResult.Type.BLOCK
                    ? InteractionResultHolder.success(stack) : InteractionResultHolder.fail(stack);
        }
        ServerPlayer server = (ServerPlayer) player;
        ServerLevel serverLevel = server.serverLevel();
        if (player.isSecondaryUseActive()) {
            select(server, stack, 1, true);
            return InteractionResultHolder.consume(stack);
        }
        int left = rechargeLeft(server);
        if (left > 0) {
            syncRecharge(server); // the client thought it was ready: its mirror was lost
            player.displayClientMessage(Component.translatableWithFallback("message.skyforce.airstrike.cooldown",
                    "Air support rearming: %s s", (left + 19) / 20).withStyle(ChatFormatting.YELLOW), true);
            return InteractionResultHolder.fail(stack);
        }
        BombType type = resolve(stack, player);
        if (type == null) {
            player.displayClientMessage(Component.translatableWithFallback("message.skyforce.airstrike.no_bombs",
                    "No bombs in your inventory").withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(stack);
        }
        double range = RemoteTargeting.serverRange(serverLevel, RANGE);
        BlockHitResult hit = RemoteTargeting.aim(level, player, range);
        if (hit.getType() != HitResult.Type.BLOCK || !serverLevel.isPositionEntityTicking(hit.getBlockPos())) {
            player.displayClientMessage(Component.translatableWithFallback("message.skyforce.airstrike.no_target",
                    "No target in range (%s blocks)", (int) range).withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(stack);
        }
        Vec3 target = hit.getLocation();
        boolean creative = player.getAbilities().instabuild;
        int cap = StrikePlaneEntity.capacity(type);
        int load = creative ? cap : Math.min(cap, count(player, type));
        StrikePlaneEntity plane = StrikePlaneEntity.launch(serverLevel, server, target, type, load);
        if (plane == null) {
            player.displayClientMessage(Component.translatableWithFallback("message.skyforce.airstrike.no_airspace",
                    "No room for the bomber's run (load more of the area around the target)").withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(stack);
        }
        if (!creative) consume(player, type, plane.load()); // count() just saw them: all found
        setSelected(player, stack, type);
        startRecharge(server);
        stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand)); // no-op in creative
        player.awardStat(Stats.ITEM_USED.get(this));

        // A caller inside the blast zone gets no cinematic (it would hold him still and hide the DANGER warning until
        // the bomb lands on him), only the warning, so he can run (V4 contract section 3).
        Vec3 dir = plane.getDeltaMovement().multiply(1, 0, 1).normalize();
        boolean inDanger = inDangerZone(player.position(), target, type, dir, plane.halfLine());
        if (!inDanger) AirstrikeCinematicMessage.start(server, plane, target);
        if (inDanger) {
            player.displayClientMessage(Component.translatableWithFallback("message.skyforce.airstrike.danger",
                    "DANGER: you are in the blast zone!").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), true);
        } else {
            player.displayClientMessage(Component.translatableWithFallback("message.skyforce.airstrike.inbound_carpet",
                    "Air support inbound: %s x%s, impact in %s s", bombName(type), plane.load(), Math.max(1, Math.round(plane.etaTicks() / 20f)))
                    .withStyle(ChatFormatting.GOLD), true);
        }
        return InteractionResultHolder.consume(stack);
    }

    /**
     * Whether {@code pos} is within the rough blast zone of a carpet of {@code type} bombs along {@code dir} (unit,
     * horizontal), {@code half} blocks each side of {@code target} (warning, no cinematic).
     */
    public static boolean inDangerZone(Vec3 pos, Vec3 target, BombType type, Vec3 dir, double half) {
        double danger = dangerRadius(type);
        double t = Math.max(-half, Math.min(half, pos.subtract(target).dot(dir)));
        return pos.distanceToSqr(target.add(dir.scale(t))) < danger * danger;
    }

    /** Rough blast radius per bomb, for the "you are in the blast zone" warning and the cinematic skip. */
    public static double dangerRadius(BombType type) {
        return SkyConfig.scaled(switch (type) { // V5: explosionScale
            case NUKE -> nukeRadius() + 8.0;
            case TITAN -> 24.0;
            case SHRAPNEL -> 20.0;
            case THERMOBARIC, SINGULARITY, NAPALM -> 16.0;
            default -> 12.0;
        });
    }

    private static int nukeRadius() {
        try {
            return SkyConfig.NUKE_RADIUS.get();
        } catch (IllegalStateException notLoaded) {
            return 40;
        }
    }

    // ---- recharge (persisted per player) ----------------------------------------------------------

    private static long gameTime(ServerPlayer player) {
        return player.server.overworld().getGameTime(); // shared by every dimension
    }

    static int rechargeLeft(ServerPlayer player) {
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (!persisted.contains(USED_KEY, Tag.TAG_LONG)) return 0;
        long since = gameTime(player) - persisted.getLong(USED_KEY);
        if (since < 0) return 0; // saved in another world: its clock means nothing here
        long left = COOLDOWN - since;
        return left > 0 ? (int) left : 0;
    }

    private void startRecharge(ServerPlayer player) {
        if (player.getAbilities().instabuild) {
            player.getCooldowns().addCooldown(this, CREATIVE_COOLDOWN);
            return;
        }
        CompoundTag data = player.getPersistentData();
        CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG); // a detached new tag when missing
        persisted.putLong(USED_KEY, gameTime(player));
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        player.getCooldowns().addCooldown(this, COOLDOWN);
    }

    /** Re-sends the remaining recharge to the client mirror (the item cooldown), which a new client player has lost. */
    static void syncRecharge(ServerPlayer player) {
        int left = rechargeLeft(player);
        if (left > 0) player.getCooldowns().addCooldown(SkyItems.AIRSTRIKE_REMOTE.get(), left);
    }

    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class RechargeSync {
        @SubscribeEvent
        public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) syncRecharge(player);
        }

        @SubscribeEvent
        public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) syncRecharge(player);
        }

        @SubscribeEvent
        public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) syncRecharge(player);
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
        BombType sel = selected(stack);
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.airstrike_remote.use_carpet",
                "Right click on a block (up to %s blocks): a heavy bomber carpet-bombs it with the selected bomb", (int) RANGE)
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.airstrike_remote.bomb", "Selected bomb: %s",
                sel == null ? Component.translatableWithFallback("tooltip.skyforce.airstrike_remote.bomb_auto", "first one in your inventory")
                        : bombName(sel)).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.airstrike_remote.select",
                "Sneak + mouse wheel or sneak + right click: next bomb type").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.airstrike_remote.cost_carpet",
                "Uses all your bombs of that type (a full load at most). Recharge: %s s", COOLDOWN / 20).withStyle(ChatFormatting.GRAY));
    }
}
