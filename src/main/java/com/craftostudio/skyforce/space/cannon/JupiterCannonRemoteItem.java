package com.craftostudio.skyforce.space.cannon;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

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

    /**
     * The blast zone (danger zone, tooltip, action bar): the damage reach of the plasma blast, not only its crater, so a
     * user who gets the cinematic (held still) is never hurt.
     */
    @Override
    public float blastRadius(int power) {
        return PlasmaBallEntity.dangerRadius(SpaceBlast.radius(RADIUS_AT_MAX_POWER, power));
    }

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
