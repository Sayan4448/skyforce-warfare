package com.craftostudio.skyforce.space.meteor;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import com.craftostudio.skyforce.space.cannon.SkyFall;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Pushes a huge moon fragment out of orbit onto the target. Item {@code skyforce:meteor_remote} (registry.SkyItems).
 * Everything shared (power 1-5, targeting, persisted recharge, durability, danger zone, tooltip, action bar) is in
 * {@link SpaceRemoteItem}; this class spawns the {@link MeteorEntity} (owned by the user), which enters the atmosphere
 * slowly and calls {@link SpaceBlast} on impact, then sends a ground shockwave.
 */
public class MeteorRemoteItem extends SpaceRemoteItem {
    /** Blast radius at power 5, before SkyConfig.EXPLOSION_SCALE. */
    public static final float RADIUS_AT_MAX_POWER = 30.0f;

    public MeteorRemoteItem(Properties properties) {
        super(properties);
    }

    /**
     * The blast zone (danger zone, tooltip, action bar): out to the end of the ground shockwave, not only the crater, so
     * a user who gets the cinematic (held still) is never hurt nor thrown.
     */
    @Override
    public float blastRadius(int power) {
        return MeteorEntity.dangerRadius(SpaceBlast.radius(RADIUS_AT_MAX_POWER, power));
    }

    @Override
    protected String descriptionFallback() {
        return "Pushes a huge moon fragment out of orbit onto the target";
    }

    @Override
    public boolean launch(ServerLevel level, ServerPlayer user, Vec3 target, int power, boolean cinematic) {
        MeteorEntity meteor = SkyEntities.METEOR.get().create(level);
        if (meteor == null) return false;
        // The entity waits at the target (entities tick there: the remote checked it) and walks the fall virtually.
        meteor.setup(target, user, power, target, cinematic);
        meteor.setStart(SkyFall.start(level.random, user.position(), target, MeteorEntity.ALTITUDE,
                MeteorEntity.HORIZONTAL, MeteorEntity.SIDE_DEGREES));
        return level.addFreshEntity(meteor);
    }

    @Nullable
    @Override
    protected Component launchedMessage(int power) {
        return Component.translatableWithFallback("message.skyforce.meteor.launched",
                "%s: a moon fragment leaves its orbit, impact in %s s", getDescription(), (MeteorEntity.IMPACT_AGE + 19) / 20)
                .withStyle(ChatFormatting.GOLD);
    }
}
