package com.craftostudio.skyforce.space.cannon;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A station on Jupiter's ring charges and fires a giant plasma ball at the target. Item
 * {@code skyforce:jupiter_cannon_remote} (registry.SkyItems). Everything shared (power 1-5, targeting, persisted
 * recharge, durability, danger zone, tooltip, action bar) is in {@link SpaceRemoteItem}; this class spawns the
 * {@link PlasmaBallEntity} (owned by the user), which falls from the sky and calls {@link SpaceBlast} on impact.
 */
public class JupiterCannonRemoteItem extends SpaceRemoteItem {
    /** Blast radius at power 5, before SkyConfig.EXPLOSION_SCALE. */
    public static final float RADIUS_AT_MAX_POWER = 20.0f;

    public JupiterCannonRemoteItem(Properties properties) {
        super(properties);
    }

    /** Crater radius (tooltip and action bar "radius"). */
    @Override
    public float blastRadius(int power) {
        return PlasmaBallEntity.blastRadius(power);
    }

    /**
     * Where the user can be hurt: the damage reach of the plasma blast ({@link PlasmaBallEntity#dangerRadius}), not only
     * its crater, so a user who gets the cinematic (held still) is never hurt. Same signature as the
     * {@code SpaceRemoteItem.dangerRadius(int)} hook asked of the architect (it becomes its override).
     */
    public float dangerRadius(int power) {
        return PlasmaBallEntity.dangerRadius(blastRadius(power));
    }

    @Override
    public boolean inDangerZone(Vec3 pos, Vec3 target, int power) {
        return withinDanger(pos, target, dangerRadius(power));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        // The base warning counts from the crater radius: this weapon hurts further out (blast reach).
        for (int i = 0; i < tooltip.size(); i++) {
            if (tooltip.get(i).getContents() instanceof TranslatableContents t && WARNING_KEY.equals(t.getKey())) {
                tooltip.set(i, Component.translatableWithFallback(WARNING_KEY, "Stay more than %s blocks away from the target!",
                        Mth.floor(dangerRadius(power(stack))) + (int) DANGER_MARGIN).withStyle(ChatFormatting.RED));
            }
        }
    }

    private static final String WARNING_KEY = "tooltip.skyforce.space_remote.warning";

    @Override
    protected String descriptionFallback() {
        return "A station on Jupiter's ring charges and fires a giant plasma ball at the target";
    }

    @Override
    public boolean launch(ServerLevel level, ServerPlayer user, Vec3 target, int power, boolean cinematic) {
        PlasmaBallEntity ball = SkyEntities.PLASMA_BALL.get().create(level);
        if (ball == null) return false;
        // The entity waits at the target (entities tick there: the remote checked it) and walks the fall virtually.
        ball.setup(target, user, power, target, cinematic);
        ball.setStart(SkyFall.start(level.random, user.position(), target, PlasmaBallEntity.ALTITUDE,
                PlasmaBallEntity.HORIZONTAL, PlasmaBallEntity.SIDE_DEGREES));
        return level.addFreshEntity(ball);
    }

    @Nullable
    @Override
    protected Component launchedMessage(int power) {
        return Component.translatableWithFallback("message.skyforce.jupiter_cannon.launched",
                "%s: the station is charging, impact in %s s", getDescription(), (PlasmaBallEntity.IMPACT_AGE + 19) / 20)
                .withStyle(ChatFormatting.AQUA);
    }
}
