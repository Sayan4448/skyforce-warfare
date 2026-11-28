package com.craftostudio.skyforce.guided;

import com.craftostudio.skyforce.guided.client.CruiseMissileHud;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import com.craftostudio.skyforce.util.FarEffects;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.util.thread.EffectiveSide;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Launches a big cruise missile ({@link CruiseMissileEntity}) from the user's eyes and puts his camera in its nose; he
 * flies it with the keyboard (guided.client.CruiseMissileControl). Everything shared (power 1-5 = warhead size,
 * persisted recharge, durability, tooltip, action bar) is in {@link SpaceRemoteItem}. On foot and on the ground only
 * (aboard, the vehicle keys would fly both; in mid-air a server without allow-flight would kick the motionless pilot),
 * one missile in flight per player. Nothing is charged when the launch is refused.
 */
public class CruiseMissileRemoteItem extends SpaceRemoteItem {
    /** Warhead blast radius at power 5, before SkyConfig.EXPLOSION_SCALE. */
    public static final float RADIUS_AT_MAX_POWER = 12.0f;

    public CruiseMissileRemoteItem(Properties properties) {
        super(properties);
    }

    /** Warhead radius at this power (EXPLOSION_SCALE included). */
    public static float radiusFor(int power) {
        return SpaceBlast.radius(RADIUS_AT_MAX_POWER, power);
    }

    @Override
    public float blastRadius(int power) {
        return radiusFor(power);
    }

    @Override
    protected String descriptionFallback() {
        return "Launches a big cruise missile you pilot from its nose camera";
    }

    /** Fired from the user and piloted: no block target, no danger zone (the impact view checks the impact point). */
    @Override
    public boolean needsTarget() {
        return false;
    }

    /**
     * On the client (the tooltip line "range N blocks"): the signal range this server really gives, the same limit as
     * the TV missile (the pilot's client only has the world within the view distance). On the server: the cap (the
     * launch needs no target; the missile computes its own range, CruiseMissileEntity#signalRange).
     */
    @Override
    public double range() {
        if (EffectiveSide.get().isClient()) {
            Double here = DistExecutor.unsafeCallWhenOn(Dist.CLIENT, () -> CruiseMissileHud::estimatedSignalRange);
            if (here != null) return here;
        }
        return CruiseMissileEntity.SIGNAL_RANGE;
    }

    @Nullable
    @Override
    protected Component launchedMessage(int power) {
        return Component.translatableWithFallback("message.skyforce.cruise.launched",
                "Cruise missile away: you are flying it").withStyle(ChatFormatting.GOLD);
    }

    @Override
    public boolean launch(ServerLevel level, ServerPlayer user, Vec3 target, int power, boolean cinematic) {
        if (user.isPassenger()) {
            refuse(user, "message.skyforce.cruise.dismount", "Get out of the vehicle to fly the cruise missile");
            return false;
        }
        // While the camera rides the missile the client sends no movement: a pilot left in mid-air would be kicked for
        // flying by a server without allow-flight. So: feet on something.
        if (!user.onGround() && !user.isInWater() && !user.onClimbable() && !user.getAbilities().mayfly) {
            refuse(user, "message.skyforce.cruise.ground", "Stand on the ground to fly the cruise missile");
            return false;
        }
        if (CruiseMissileEntity.pilotedBy(user) != null) {
            refuse(user, "message.skyforce.cruise.busy", "You are already flying a cruise missile");
            return false;
        }
        CruiseMissileEntity missile = CruiseMissileEntity.launch(level, user, power);
        if (missile == null) {
            refuse(user, "message.skyforce.cruise.blocked", "No room to launch: aim at the open sky");
            return false;
        }
        level.playSound(null, user.getX(), user.getEyeY(), user.getZ(), SkySounds.CRUISE_BOOST.get(), SoundSource.PLAYERS,
                4.0f, 0.95f + level.random.nextFloat() * 0.1f);
        FarEffects.sound(level, FarEffects.fixedRange(SkySounds.CRUISE_BOOST.get().getLocation(), 256.0f), SoundSource.PLAYERS,
                user.getX(), user.getEyeY(), user.getZ(), 1.0f, 0.9f, 64.0, 256.0);
        NetworkHandler.sendToPlayer(CruiseViewMessage.attach(missile.getId()), user);
        return true;
    }

    private static void refuse(ServerPlayer user, String key, String fallback) {
        user.displayClientMessage(Component.translatableWithFallback(key, fallback).withStyle(ChatFormatting.GRAY), true);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.cruise_missile_remote.range",
                "Signal range set by the server view distance (at most %s blocks)", (int) CruiseMissileEntity.SIGNAL_RANGE)
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.cruise_missile_remote.keys",
                "Forward/back: pitch · Left/right: turn · Jump: boost · F or right click: detonate · Sneak: abort")
                .withStyle(ChatFormatting.GRAY));
    }
}
