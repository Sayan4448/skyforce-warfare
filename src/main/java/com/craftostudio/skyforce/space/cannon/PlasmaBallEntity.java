package com.craftostudio.skyforce.space.cannon;

import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceEntity;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Giant blue-white plasma sphere fired by the Jupiter cannon station: comes down diagonally from the sky with a long
 * trail, then a plasma explosion and a crater ({@link SpaceBlast}). Registry id {@code skyforce:plasma_ball}.
 * <p>Timeline (server ticks, the same for every power level so the shooter's cinematic can follow it):
 * <ol>
 * <li>0 - {@link #CHARGE_TICKS}: the station on Jupiter's ring charges; in the world a star brightens at the start point,
 * high in the sky;</li>
 * <li>{@link #CHARGE_TICKS} - {@link #IMPACT_AGE}: the ball falls along a straight line from the start to the target,
 * faster and faster ({@link #progress}); terrain in the way makes it burst early;</li>
 * <li>impact: {@link SpaceBlast} (owner = the user: protections, PvP, budgeted crater), then the entity is gone.</li>
 * </ol>
 * The entity itself waits at the target and walks a virtual point (see {@link SkyFall}); clients draw it from the far
 * visual {@link SpaceVisualMessage#PLASMA_BALL}: pos = target, dir = start - target, age; {@code FLAG_A} = impact (pos =
 * where it burst), {@code FLAG_END} = removed without an impact.
 */
public class PlasmaBallEntity extends SpaceEntity {
    public static final int CHARGE_TICKS = 60;
    public static final int DESCENT_TICKS = 64;
    public static final int IMPACT_AGE = CHARGE_TICKS + DESCENT_TICKS;
    /** Start point: this high above the target, this far to the side (see {@link SkyFall#start}). */
    public static final double ALTITUDE = 230.0, HORIZONTAL = 150.0, SIDE_DEGREES = 50.0;
    public static final int VISUAL_SYNC_TICKS = 5;
    /** Far visual flag: the ball burst (pos = impact point). */
    public static final int FLAG_IMPACT = SpaceVisualMessage.FLAG_A;
    /** Damage reaches this x the crater radius ({@link SpaceBlast.Spec#reach}): the blast zone of the remote. */
    public static final float REACH = 1.4f;
    /** Ease-in exponent of the fall (speed grows from 0 to 1.7 x the mean speed). */
    private static final float EASE = 1.7f;
    /** V7: sometimes the station overcharges the shot: this chance of a bigger impact, crater radius x {@link #BIG_SCALE}. */
    public static final float BIG_CHANCE = 0.2f, BIG_SCALE = 1.6f;

    @Nullable private Vec3 start;
    private boolean impacted;

    public PlasmaBallEntity(EntityType<? extends PlasmaBallEntity> type, Level level) {
        super(type, level);
    }

    /** Server, before spawning: where the fall starts (high in the sky). */
    public void setStart(Vec3 start) {
        this.start = start;
    }

    // ---- shared timeline (also used by the client visual and cinematic) --------------------------------

    /** Fraction of the path covered at this age: 0 while charging, then eased in to 1 at {@link #IMPACT_AGE}. */
    public static float progress(float age) {
        if (age <= CHARGE_TICKS) return 0.0f;
        float u = Mth.clamp((age - CHARGE_TICKS) / (float) DESCENT_TICKS, 0.0f, 1.0f);
        return (float) Math.pow(u, EASE);
    }

    /** Visual radius of the plasma sphere (blocks). */
    public static float ballRadius(int power) {
        return 2.5f + 1.1f * SpaceRemoteItem.clampPower(power);
    }

    /** Crater radius (EXPLOSION_SCALE included). */
    public static float blastRadius(int power) {
        return SpaceBlast.radius(JupiterCannonRemoteItem.RADIUS_AT_MAX_POWER, power);
    }

    /** Everything that can hurt (the damage reach), from a crater radius: the danger zone of the remote. */
    public static float dangerRadius(float craterRadius) {
        return craterRadius * REACH;
    }

    static SpaceBlast.Spec spec() {
        return spec(1.0f);
    }

    /** The blast, its radius scaled by {@code scale} (still capped by SpaceBlast.MAX_RADIUS). */
    static SpaceBlast.Spec spec(float scale) {
        return SpaceBlast.spec(JupiterCannonRemoteItem.RADIUS_AT_MAX_POWER * scale)
                .damage(70.0f).reach(REACH).knockback(1.8f).squash(1.15f).fire(0.04f)
                .style(SpaceBlast.STYLE_PLASMA)
                .sound(SkySounds.PLASMA_IMPACT.get(), 12.0f, 1.0f, 3.0f);
    }

    // ---- server --------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide || isRemoved() || !(level() instanceof ServerLevel level)) return;
        if (start == null) {
            // Summoned without a launch (op command): straight down onto where it stands, no owner = cosmetic only.
            target = position();
            start = target.add(0.0, ALTITUDE, 0.0);
        }
        if (age > CHARGE_TICKS) {
            Vec3 from = SkyFall.at(start, target, progress(age - 1)), to = SkyFall.at(start, target, progress(age));
            Vec3 hit = SkyFall.firstHit(level, from, to);
            if (hit != null) {
                impact(level, hit);
                return;
            }
            if (age >= IMPACT_AGE) {
                impact(level, target);
                return;
            }
        }
        if (age == 1 || age % VISUAL_SYNC_TICKS == 0) visual(level, target, 0, age == 1);
    }

    private void impact(ServerLevel level, Vec3 at) {
        impacted = true;
        ServerPlayer owner = getOwner(level); // offline = cosmetic only (SpaceBlast fails closed)
        int power = getPower();
        boolean big = level.random.nextFloat() < BIG_CHANCE;
        float scale = big ? BIG_SCALE : 1.0f;
        if (big && owner != null) {
            owner.displayClientMessage(Component.translatableWithFallback("message.skyforce.jupiter_cannon.overcharged",
                    "Overcharged shot: impact x%s!", BIG_SCALE).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        }
        visual(level, at, FLAG_IMPACT, false, Math.min(SpaceBlast.MAX_RADIUS, blastRadius(power) * scale));
        SpaceBlast.start(level, at, owner, this, power, spec(scale));
        discard();
    }

    private void visual(ServerLevel level, Vec3 pos, int flags, boolean first) {
        visual(level, pos, flags, first, blastRadius(getPower()));
    }

    private void visual(ServerLevel level, Vec3 pos, int flags, boolean first, float radius) {
        Vec3 s = start != null ? start : target.add(0.0, ALTITUDE, 0.0);
        int power = getPower();
        SpaceVisualMessage.broadcast(level, SpaceVisualMessage.DEFAULT_RANGE, SpaceVisualMessage.PLASMA_BALL, getId(), pos,
                radius, power, age, flags, s.subtract(target), 0, first ? ownerId : null,
                SpaceVisualMessage.FLAG_USER | (cinematic ? SpaceVisualMessage.FLAG_CINEMATIC : 0));
    }

    @Override
    public void remove(RemovalReason reason) {
        // Killed or discarded before it burst: clients drop the ball now (a chunk unload keeps it: it resumes later).
        if (!impacted && reason.shouldDestroy() && level() instanceof ServerLevel level && !level.isClientSide) {
            visual(level, target, SpaceVisualMessage.FLAG_END, false);
        }
        super.remove(reason);
    }

    @Override
    protected float cullRadius() {
        return 16.0f;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("StartX")) {
            Vec3 s = new Vec3(tag.getDouble("StartX"), tag.getDouble("StartY"), tag.getDouble("StartZ"));
            start = Double.isFinite(s.x) && Double.isFinite(s.y) && Double.isFinite(s.z) ? s : null;
        } else {
            start = null;
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (start != null) {
            tag.putDouble("StartX", start.x);
            tag.putDouble("StartY", start.y);
            tag.putDouble("StartZ", start.z);
        }
    }
}
