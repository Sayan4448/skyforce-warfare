package com.craftostudio.skyforce.space.meteor;

import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceEntity;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.craftostudio.skyforce.space.cannon.SkyFall;
import com.craftostudio.skyforce.util.FarEffects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Huge rocky moon fragment pushed out of orbit: slow atmospheric entry with a fire / plasma trail and smoke, then an
 * enormous crater, a ground shockwave, debris and dust. Registry id {@code skyforce:meteor}.
 * <p>Timeline (server ticks, the same for every power level so the shooter's cinematic can follow it):
 * <ol>
 * <li>0 - {@link #PUSH_TICKS}: the fragment breaks off the moon and leaves its orbit (a dim dot high in the sky);</li>
 * <li>{@link #PUSH_TICKS} - {@link #IMPACT_AGE}: atmospheric entry along a straight line, slowly speeding up
 * ({@link #progress}); terrain in the way makes it hit early;</li>
 * <li>impact: {@link SpaceBlast} (flattened crater, rim debris as falling blocks, owner = the user), the quake rumble,
 * then a ground shockwave ring for {@link #SHOCK_TICKS} ticks that throws what stands around the crater outward (one
 * protection veto, Detonate hook, PvP, as SpaceBlast does), then the entity is gone.</li>
 * </ol>
 * Like the plasma ball, the entity waits at the target and walks a virtual point ({@link SkyFall}); clients draw it from
 * the far visual {@link SpaceVisualMessage#METEOR}: pos = target, dir = start - target, age; {@code FLAG_A} = impact
 * (pos = impact point), {@code FLAG_END} = removed without an impact.
 */
public class MeteorEntity extends SpaceEntity {
    public static final int PUSH_TICKS = 40;
    public static final int DESCENT_TICKS = 180;
    public static final int IMPACT_AGE = PUSH_TICKS + DESCENT_TICKS;
    public static final int SHOCK_TICKS = 30;
    /** Start point: this high above the target, this far to the side (see {@link SkyFall#start}). */
    public static final double ALTITUDE = 420.0, HORIZONTAL = 400.0, SIDE_DEGREES = 70.0;
    public static final int VISUAL_SYNC_TICKS = 5;
    /** Far visual flag: the meteor hit (pos = impact point). */
    public static final int FLAG_IMPACT = SpaceVisualMessage.FLAG_A;
    /** The ground shockwave runs from this x crater radius out to {@link #SHOCK_OUTER}. */
    public static final float SHOCK_INNER = 1.2f, SHOCK_OUTER = 2.6f;
    /** Damage of the blast reaches this x the crater radius ({@link SpaceBlast.Spec#reach}). */
    public static final float REACH = 1.5f;

    @Nullable private Vec3 start;
    @Nullable private Vec3 impactPos;
    private int impactAge;
    /** Saved: a fragment saved after its impact must never hit again after a reload. */
    private boolean impacted;
    @Nullable private Explosion shock;
    /** The main blast's verdict (veto, owner online), decided in SpaceBlast.start: a disarmed blast has no shockwave. */
    private boolean blastArmed;
    private boolean shockVetoed;
    private final Set<UUID> shockHit = new HashSet<>();

    public MeteorEntity(EntityType<? extends MeteorEntity> type, Level level) {
        super(type, level);
    }

    /** Server, before spawning: where the fall starts (high in the sky). */
    public void setStart(Vec3 start) {
        this.start = start;
    }

    // ---- shared timeline (also used by the client visual and cinematic) --------------------------------

    /** Fraction of the path covered at this age: 0 while it leaves its orbit, then 0.6 u + 0.4 u^2 (slowly faster). */
    public static float progress(float age) {
        if (age <= PUSH_TICKS) return 0.0f;
        float u = Mth.clamp((age - PUSH_TICKS) / (float) DESCENT_TICKS, 0.0f, 1.0f);
        return 0.6f * u + 0.4f * u * u;
    }

    /** Inverse of {@link #progress}: the age at which the fragment passed this fraction of the path. */
    public static float ageAt(float progress) {
        float q = Mth.clamp(progress, 0.0f, 1.0f);
        float u = (-0.6f + Mth.sqrt(0.36f + 1.6f * q)) / 0.8f;
        return PUSH_TICKS + u * DESCENT_TICKS;
    }

    /** Diameter of the rock (blocks). */
    public static float size(int power) {
        return 9.0f + 3.0f * SpaceRemoteItem.clampPower(power);
    }

    /** Crater radius (EXPLOSION_SCALE included). */
    public static float blastRadius(int power) {
        return SpaceBlast.radius(MeteorRemoteItem.RADIUS_AT_MAX_POWER, power);
    }

    /** Everything that can hurt or throw (blast reach, then the ground shockwave), from a crater radius: the danger zone. */
    public static float dangerRadius(float craterRadius) {
        return craterRadius * Math.max(REACH, SHOCK_OUTER);
    }

    static SpaceBlast.Spec spec(int power) {
        return SpaceBlast.spec(MeteorRemoteItem.RADIUS_AT_MAX_POWER)
                .damage(90.0f).reach(REACH).knockback(2.2f).squash(1.3f).fire(0.05f)
                // Falling-block debris lands without a protection check (SpaceBlast, integration request): kept moderate.
                .debris(30 + 26 * SpaceRemoteItem.clampPower(power))
                .style(SpaceBlast.STYLE_ROCK)
                .sound(SkySounds.METEOR_IMPACT.get(), 14.0f, 0.85f, 4.0f);
    }

    // ---- server --------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide || isRemoved() || !(level() instanceof ServerLevel level)) return;
        if (impactPos != null) {
            shockwave(level);
            return;
        }
        if (impacted) { // saved after its impact (reload during the shockwave): never hit twice
            discard();
            return;
        }
        if (start == null) {
            // Summoned without a launch (op command): falls onto where it stands, no owner = cosmetic only.
            target = position();
            start = target.add(HORIZONTAL * 0.5, ALTITUDE, 0.0);
        }
        if (age > PUSH_TICKS) {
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
        impactPos = at;
        impactAge = age;
        ServerPlayer owner = getOwner(level); // offline = cosmetic only (SpaceBlast fails closed)
        int power = getPower();
        visual(level, at, FLAG_IMPACT, false);
        // start() runs the blast's first tick, which asks the protection veto (or disarms it for an offline owner).
        blastArmed = SpaceBlast.start(level, at, owner, this, power, spec(power)).armed();
        SoundEvent quake = SkySounds.QUAKE_RUMBLE.get();
        level.playSound(null, at.x, at.y, at.z, quake, SoundSource.BLOCKS, 10.0f, 0.6f);
        FarEffects.sound(level, FarEffects.fixedRange(quake.getLocation(), (float) SpaceBlast.FAR_RANGE), SoundSource.BLOCKS,
                at.x, at.y, at.z, 3.0f, 0.6f, 160.0, SpaceBlast.FAR_RANGE);
    }

    /**
     * The ground shockwave: a ring running from {@link #SHOCK_INNER} to {@link #SHOCK_OUTER} x the crater radius that hits
     * every creature or vehicle on the ground once (light damage, thrown outward and up). Same rules as SpaceBlast: one
     * veto, Detonate hook, PvP, creative / spectator spared, offline owner = nothing. Nothing at all when the main blast
     * was vetoed or disarmed (owner offline at the impact), even if the owner comes back during it.
     */
    private void shockwave(ServerLevel level) {
        Vec3 c = impactPos;
        int t = age - impactAge;
        if (c == null || t > SHOCK_TICKS) {
            discard();
            return;
        }
        if (!blastArmed || shockVetoed) return;
        ServerPlayer owner = getOwner(level);
        if (owner == null) return;
        float radius = blastRadius(getPower());
        double inner = radius * SHOCK_INNER, outer = radius * SHOCK_OUTER;
        if (shock == null) {
            shock = SpaceBlast.veto(level, this, c, (float) outer, false, false);
            if (shock == null) {
                shockVetoed = true;
                return;
            }
        }
        float p = Mth.clamp(t / (float) SHOCK_TICKS, 0.0f, 1.0f);
        double front = inner + (outer - inner) * (1.0f - (1.0f - p) * (1.0f - p));
        double low = c.y - radius, high = c.y + radius * 0.8;
        List<Entity> list = SpaceBlast.targets(level, shock, c, front, e -> !shockHit.contains(e.getUUID())
                && e.getY() >= low && e.getY() <= high && SpaceBlast.distToBox(c, e.getBoundingBox()) >= inner * 0.8);
        float damage = SpaceBlast.damage(8.0f, getPower());
        for (Entity e : list) {
            shockHit.add(e.getUUID());
            if (!SpaceBlast.mayAffect(owner, e)) continue;
            double d = SpaceBlast.distToBox(c, e.getBoundingBox());
            float f = (float) Mth.clamp(1.0 - (d - inner) / (outer - inner), 0.15, 1.0);
            SpaceBlast.hurt(level, SpaceBlast.Kind.BLAST, this, e, owner, damage * f);
            Vec3 out = SpaceBlast.away(c, e).multiply(1.0, 0.0, 1.0);
            out = out.lengthSqr() < 1.0e-4 ? Vec3.ZERO : out.normalize();
            SpaceBlast.push(e, out.scale(1.4 * f).add(0.0, 0.55 * f, 0.0));
        }
    }

    private void visual(ServerLevel level, Vec3 pos, int flags, boolean first) {
        Vec3 s = start != null ? start : target.add(0.0, ALTITUDE, 0.0);
        int power = getPower();
        SpaceVisualMessage.broadcast(level, SpaceVisualMessage.DEFAULT_RANGE, SpaceVisualMessage.METEOR, getId(), pos,
                blastRadius(power), power, age, flags, s.subtract(target), 0, first ? ownerId : null,
                SpaceVisualMessage.FLAG_USER | (cinematic ? SpaceVisualMessage.FLAG_CINEMATIC : 0));
    }

    @Override
    public void remove(RemovalReason reason) {
        // Killed or discarded before it hit: clients drop the fragment now (a chunk unload keeps it: it resumes later).
        if (!impacted && reason.shouldDestroy() && level() instanceof ServerLevel level) {
            visual(level, target, SpaceVisualMessage.FLAG_END, false);
        }
        super.remove(reason);
    }

    @Override
    protected float cullRadius() {
        return 64.0f;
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
        impacted = tag.getBoolean("Impacted");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (start != null) {
            tag.putDouble("StartX", start.x);
            tag.putDouble("StartY", start.y);
            tag.putDouble("StartZ", start.z);
        }
        tag.putBoolean("Impacted", impacted);
    }
}
