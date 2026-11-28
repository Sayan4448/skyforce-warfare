package com.craftostudio.skyforce.guided;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import com.craftostudio.skyforce.util.FarEffects;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * MIRV remote: an ICBM ({@link MirvMissileEntity}) lifts off vertically a few blocks beside the user with a smoke column,
 * leaves the sky, re-enters above the aimed block and its bus releases {@link #warheads} = 4 + 2 x power warheads
 * ({@link WarheadEntity}) one by one onto a ring around the target: a chain of explosions. The blast zone (danger, tooltip,
 * action bar) is the ring plus one warhead radius. Everything shared is in {@link SpaceRemoteItem}.
 */
public class MirvRemoteItem extends SpaceRemoteItem {
    /** Blast radius of ONE warhead at power 5, before SkyConfig.EXPLOSION_SCALE. */
    public static final float RADIUS_AT_MAX_POWER = 9.0f;
    /** Ring radius = RING_BASE + RING_PER_POWER x power, times EXPLOSION_SCALE (so the craters still chain). */
    public static final float RING_BASE = 8.0f, RING_PER_POWER = 4.0f;
    public static final float MAX_RING = 120.0f;
    /** The pad: this far to the user's right and a bit ahead. */
    private static final double PAD_SIDE = 7.0, PAD_AHEAD = 3.0;

    public MirvRemoteItem(Properties properties) {
        super(properties);
    }

    /** Number of warheads at this power. */
    public static int warheads(int power) {
        return 4 + 2 * clampPower(power);
    }

    /** Blast radius of one warhead at this power (EXPLOSION_SCALE included). */
    public static float warheadRadius(int power) {
        return SpaceBlast.radius(RADIUS_AT_MAX_POWER, power);
    }

    /** Radius of the ring the warheads fall on (EXPLOSION_SCALE included). */
    public static float ringRadius(int power) {
        return Mth.clamp(SkyConfig.scaled(RING_BASE + RING_PER_POWER * clampPower(power)), 4.0f, MAX_RING);
    }

    /** Ring + one warhead: the whole zone the chain of explosions covers. */
    public static float zoneRadius(int power) {
        return ringRadius(power) + warheadRadius(power);
    }

    @Override
    public float blastRadius(int power) {
        return zoneRadius(power);
    }

    @Override
    protected String descriptionFallback() {
        return "An ICBM re-enters above the target and splits into a ring of warheads";
    }

    @Nullable
    @Override
    protected Component launchedMessage(int power) {
        return Component.translatableWithFallback("message.skyforce.mirv.launched", "ICBM launched: %s warheads inbound",
                warheads(power)).withStyle(ChatFormatting.GOLD);
    }

    @Override
    public boolean launch(ServerLevel level, ServerPlayer user, Vec3 target, int power, boolean cinematic) {
        Vec3 pad = pad(level, user);
        MirvMissileEntity missile = MirvMissileEntity.launch(level, user, pad, target, power, cinematic);
        if (missile == null) {
            user.displayClientMessage(Component.translatableWithFallback("message.skyforce.mirv.no_pad",
                    "No room for the launch pad here").withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        level.playSound(null, pad.x, pad.y, pad.z, SkySounds.MIRV_LAUNCH.get(), SoundSource.BLOCKS, 8.0f, 1.0f);
        FarEffects.sound(level, FarEffects.fixedRange(SkySounds.MIRV_LAUNCH.get().getLocation(), 512.0f), SoundSource.BLOCKS,
                pad.x, pad.y, pad.z, 2.0f, 0.9f, 128.0, 512.0);
        if (cinematic) {
            NetworkHandler.sendToPlayer(new MirvCinematicMessage(missile.getId(), pad, target, blastRadius(power),
                    ringRadius(power), warheads(power), power), user);
        }
        return true;
    }

    /**
     * Launch pad: a few blocks to the user's right, on the surface there when it is near his height (else at his feet:
     * in a cave the missile still climbs out, it passes through blocks). Always where entities tick (next to him).
     */
    private static Vec3 pad(ServerLevel level, ServerPlayer user) {
        float yaw = user.getYRot() * Mth.DEG_TO_RAD;
        Vec3 look = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
        Vec3 right = new Vec3(-Mth.cos(yaw), 0.0, -Mth.sin(yaw));
        Vec3 p = user.position().add(right.scale(PAD_SIDE)).add(look.scale(PAD_AHEAD));
        double ground = GuidedPhysics.groundY(level, p.x, p.z, user.getY());
        double y = ground >= user.getY() - 8.0 && ground <= user.getY() + 24.0 ? ground : user.getY();
        Vec3 pad = new Vec3(p.x, y, p.z);
        return level.isPositionEntityTicking(BlockPos.containing(pad)) ? pad : user.position();
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        int power = power(stack);
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.mirv_remote.warheads",
                "%s warheads on a ring of %s blocks", warheads(power), Mth.floor(ringRadius(power)))
                .withStyle(ChatFormatting.GRAY));
    }
}
