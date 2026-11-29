package com.craftostudio.skyforce.space.mothership;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceEntity;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.craftostudio.skyforce.util.FarEffects;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Gigantic alien mothership (54-80 blocks wide, V7): comes out of a wormhole right in front of the target, glides above the
 * target, opens its core, charges, fires a massive green beam (continuous burn on the beam column, then a giant
 * {@link SpaceBlast}), then rises back into the portal, which closes. Script in {@link MothershipTimeline}.
 * <p>Purely a spectacle entity: invulnerable, no collisions. Its position follows the script every tick; clients draw the
 * portal, ship, rings and beam from {@link SpaceVisualMessage#MOTHERSHIP} on the same script (see
 * {@code space.mothership.client.MothershipVisuals}), so it is seen up to 512 blocks away.
 * <p>Rules: the owner is resolved through the player list (offline = the beam hurts nobody and the blast is cosmetic);
 * the beam asks one protection veto ({@link SpaceBlast#veto}) when it fires, then each damage pulse goes through
 * {@link SpaceBlast#targets} (Detonate hook) and {@link SpaceBlast#hurt} (PvP gate). The explosion is a SpaceBlast.
 */
public class MothershipEntity extends SpaceEntity {
    /** Server ticks between two far-visual messages. */
    public static final int SYNC_TICKS = 5;
    private static final int PULSE_TICKS = 4;
    /** Beam burn at power 5 per pulse (every 4 ticks), before the falloff. */
    private static final float BEAM_DAMAGE = 10.0f;

    /** Centre of the portal disc. */
    private Vec3 portal = Vec3.ZERO;
    private int hoverHeight = 60;
    private float blastRadius = 20.0f;
    private boolean blasted, beamDisarmed;
    /** {@link MothershipTimeline#MODE_PRECISE} or {@link MothershipTimeline#MODE_WIDE} (V7, from the remote). */
    private int mode = MothershipTimeline.MODE_PRECISE;
    /**
     * Set up by its remote ({@link #init}) or from saved data. False for a {@code /summon} or a spawn egg (no target nor
     * portal in the data): it then sets itself up on its first tick ({@link #selfSetup}).
     */
    private boolean initialized;
    /** The beam's protection veto (not saved: asked again after a reload). */
    @Nullable private Explosion beam;

    public MothershipEntity(EntityType<? extends MothershipEntity> type, Level level) {
        super(type, level);
    }

    /** Portal centre, hover height and the remote's blast radius; call before {@code addFreshEntity}. */
    public MothershipEntity init(Vec3 portal, int hoverHeight, float blastRadius, int mode) {
        this.initialized = true;
        this.mode = mode == MothershipTimeline.MODE_WIDE ? MothershipTimeline.MODE_WIDE : MothershipTimeline.MODE_PRECISE;
        this.portal = portal;
        this.hoverHeight = Mth.clamp(hoverHeight, 16, 160);
        this.blastRadius = Mth.clamp(blastRadius, SpaceBlast.MIN_RADIUS, SpaceBlast.MAX_RADIUS);
        Vec3 start = MothershipTimeline.shipPosition(portal, hover(), 0.0f, MothershipTimeline.width(getPower()));
        setPos(start.x, start.y, start.z);
        return this;
    }

    public Vec3 portal() {
        return portal;
    }

    private Vec3 hover() {
        return target.add(0.0, hoverHeight, 0.0);
    }

    @Override
    protected float cullRadius() {
        return MothershipTimeline.width(getPower()) * 0.75f;
    }

    @Override
    protected int maxAge() {
        return MothershipTimeline.END + 200;
    }

    // ---- tick ----------------------------------------------------------------------------------

    /**
     * Summoned, not launched (vanilla loads the data, with no target, before moving it to the summoned spot): the
     * summoned spot is the aimed point, the portal opens straight above it (same column: the ship ticks wherever the
     * spot does). No owner: cosmetic, as always without one.
     */
    private void selfSetup() {
        initialized = true;
        target = position();
        portal = target.add(0.0, hoverHeight + MothershipTimeline.PORTAL_LIFT, 0.0);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || isRemoved()) return;
        if (!initialized) selfSetup();
        int t = age - 1;
        float width = MothershipTimeline.width(getPower());
        Vec3 ship = MothershipTimeline.shipPosition(portal, hover(), t, width);
        setPos(ship.x, ship.y, ship.z);
        setDeltaMovement(Vec3.ZERO);

        boolean first = t == 0;
        if (first || t % SYNC_TICKS == 0 || t == MothershipTimeline.CHARGE_END || t == MothershipTimeline.ENTER_END) {
            visual(level, t, first);
        }
        sounds(level, t, ship);

        if (MothershipTimeline.beamOn(t)) {
            if (t == MothershipTimeline.CHARGE_END) armBeam(level);
            if (t >= MothershipTimeline.BEAM_LAND && (t - MothershipTimeline.BEAM_LAND) % PULSE_TICKS == 0) burn(level, ship, width);
            if (t >= MothershipTimeline.BEAM_LAND) {
                Vec3 hit = beamPoint(t);
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, hit.x, hit.y + 0.5, hit.z, 6, 2.0, 0.4, 2.0, 0.05);
            }
        }
        if (t >= MothershipTimeline.BLAST_AT && !blasted) {
            blasted = true;
            ServerPlayer owner = beamDisarmed ? null : getOwner(level);
            boolean wide = mode == MothershipTimeline.MODE_WIDE;
            // precise: a smaller, deep and deadlier crater; wide: the full radius, wide and shallow, weaker
            SpaceBlast.start(level, target, owner, this, getPower(),
                    SpaceBlast.spec(MothershipRemoteItem.RADIUS_AT_MAX_POWER * (wide ? 1.0f : 0.75f))
                    .style(SpaceBlast.STYLE_ALIEN)
                    .sound(SkySounds.BIG_EXPLOSION.get(), 12.0f, 0.65f, 3.0f)
                    .damage(wide ? 60.0f : 100.0f)
                    .squash(wide ? 1.8f : 1.0f)
                    .reach(MothershipRemoteItem.REACH)
                    .knockback(2.0f)
                    .fire(0.06f)
                    .debris(40));
        }
        if (t >= MothershipTimeline.END) discard();
    }

    /** Where the beam hits now (the target, or the sweeping point in wide mode). */
    private Vec3 beamPoint(float t) {
        return MothershipTimeline.beamPoint(portal, target, mode, MothershipTimeline.sweep(blastRadius), t);
    }

    private float beamRadius() {
        return SkyConfig.scaled(MothershipTimeline.beamRadius(getPower(), mode));
    }

    /**
     * One-shot sounds only. The hum is a client loop that follows the ship and stops when it has left (V7 fix: the
     * server hum, replayed every 3 s, kept ringing after the ship was gone).
     */
    private void sounds(ServerLevel level, int t, Vec3 ship) {
        if (t == 0) sound(level, portal, SkySounds.PORTAL_OPEN.get(), 10.0f, 1.0f, 2.5f);
        if (t == MothershipTimeline.GLIDE_END) sound(level, ship, SoundEvents.BEACON_ACTIVATE, 8.0f, 0.5f, 0.0f);
        if (t == MothershipTimeline.CORE_END) sound(level, ship, SkySounds.ORBITAL_CHARGE.get(), 8.0f, 0.8f, 0.0f);
        if (t == MothershipTimeline.CHARGE_END) {
            sound(level, ship, SkySounds.MOTHERSHIP_BEAM.get(), 12.0f, 1.0f, 3.0f);
            sound(level, target, SkySounds.MOTHERSHIP_BEAM.get(), 6.0f, 0.8f, 0.0f);
        }
        if (t == MothershipTimeline.ENTER_END) sound(level, portal, SkySounds.PORTAL_OPEN.get(), 10.0f, 0.7f, 2.5f);
    }

    /** The beam's one protection veto (no owner or vetoed = it hurts nobody, and the blast is cosmetic too). */
    private void armBeam(ServerLevel level) {
        if (beam != null || beamDisarmed) return;
        if (getOwner(level) == null) {
            beamDisarmed = true;
            return;
        }
        float sweep = mode == MothershipTimeline.MODE_WIDE ? MothershipTimeline.sweep(blastRadius) : 0.0f;
        beam = SpaceBlast.veto(level, this, target, beamRadius() + sweep, false, true);
        if (beam == null) beamDisarmed = true;
    }

    /** One damage pulse on the beam column (from under the ship down to the target). */
    private void burn(ServerLevel level, Vec3 ship, float width) {
        if (beamDisarmed) return;
        ServerPlayer owner = getOwner(level);
        if (owner == null) return;
        if (beam == null) armBeam(level); // reloaded mid-beam
        if (beam == null) return;
        float r = beamRadius();
        Vec3 hit = beamPoint(age - 1);
        double top = ship.y - width * 0.12, bottom = hit.y - 2.0;
        if (top <= bottom) return;
        double half = (top - bottom) / 2.0;
        Vec3 mid = new Vec3(hit.x, bottom + half, hit.z);
        // precise burns hard on a thin column; the wide sweep burns less but over a whole strip
        float amount = SpaceBlast.damage(BEAM_DAMAGE, getPower()) * (mode == MothershipTimeline.MODE_WIDE ? 0.6f : 1.5f);
        for (Entity e : SpaceBlast.targets(level, beam, mid, half + r, e -> {
            double dx = e.getX() - hit.x, dz = e.getZ() - hit.z;
            double reach = r + e.getBbWidth() * 0.5;
            return dx * dx + dz * dz <= reach * reach && e.getY() <= top && e.getBoundingBox().maxY >= bottom;
        })) {
            if (!SpaceBlast.mayAffect(owner, e)) continue;
            if (SpaceBlast.hurt(level, SpaceBlast.Kind.FIRE, this, e, owner, amount)) e.setSecondsOnFire(5);
        }
    }

    // ---- far visual, sounds ------------------------------------------------------------------------

    /**
     * pos = portal centre, dir = target - portal, data = hover height, radius = blast radius (client danger check). The
     * user gets FLAG_USER (+ FLAG_CINEMATIC) on the first message.
     */
    private void visual(ServerLevel level, int t, boolean first) {
        SpaceVisualMessage.broadcast(level, SpaceVisualMessage.DEFAULT_RANGE + MothershipTimeline.width(getPower()),
                SpaceVisualMessage.MOTHERSHIP, getId(), portal, blastRadius, getPower(), t,
                mode == MothershipTimeline.MODE_WIDE ? SpaceVisualMessage.FLAG_A : 0, target.subtract(portal), hoverHeight,
                first ? ownerId : null, SpaceVisualMessage.FLAG_USER | (cinematic ? SpaceVisualMessage.FLAG_CINEMATIC : 0));
    }

    private static void sound(ServerLevel level, Vec3 p, SoundEvent sound, float volume, float pitch, float farVolume) {
        level.playSound(null, p.x, p.y, p.z, sound, SoundSource.HOSTILE, volume, pitch);
        double near = 16.0 * volume;
        if (farVolume > 0.0f && near < SpaceVisualMessage.DEFAULT_RANGE) {
            FarEffects.sound(level, FarEffects.fixedRange(sound.getLocation(), (float) SpaceVisualMessage.DEFAULT_RANGE),
                    SoundSource.HOSTILE, p.x, p.y, p.z, farVolume, pitch, near, SpaceVisualMessage.DEFAULT_RANGE);
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        if (level() instanceof ServerLevel level && reason.shouldDestroy()) {
            SpaceVisualMessage.broadcast(level, SpaceVisualMessage.DEFAULT_RANGE + MothershipTimeline.width(getPower()),
                    SpaceVisualMessage.MOTHERSHIP, getId(), portal, blastRadius, getPower(), age, SpaceVisualMessage.FLAG_END,
                    Vec3.ZERO, hoverHeight, null, 0);
        }
        super.remove(reason);
    }

    // ---- save ----------------------------------------------------------------------------------

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        portal = new Vec3(tag.getDouble("PortalX"), tag.getDouble("PortalY"), tag.getDouble("PortalZ"));
        if (!Double.isFinite(portal.x) || !Double.isFinite(portal.y) || !Double.isFinite(portal.z)
                || portal.distanceToSqr(target) > 512.0 * 512.0) {
            portal = target.add(0.0, MothershipTimeline.hoverHeight(getPower()) + MothershipTimeline.PORTAL_LIFT, 0.0);
        }
        hoverHeight = Mth.clamp(tag.contains("HoverHeight") ? tag.getInt("HoverHeight") : MothershipTimeline.hoverHeight(getPower()), 16, 160);
        blastRadius = Mth.clamp(tag.contains("BlastRadius") ? tag.getFloat("BlastRadius") : MothershipRemoteItem.dangerRadius(getPower()),
                SpaceBlast.MIN_RADIUS, SpaceBlast.MAX_RADIUS);
        blasted = tag.getBoolean("Blasted");
        beamDisarmed = tag.getBoolean("BeamDisarmed");
        mode = tag.getInt("Mode") == MothershipTimeline.MODE_WIDE ? MothershipTimeline.MODE_WIDE : MothershipTimeline.MODE_PRECISE;
        // saved ones carry "Init" (false = summoned but never ticked yet); summon data giving a target counts as set up
        initialized = tag.contains("Init") ? tag.getBoolean("Init") : tag.contains("TargetX");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putDouble("PortalX", portal.x);
        tag.putDouble("PortalY", portal.y);
        tag.putDouble("PortalZ", portal.z);
        tag.putInt("HoverHeight", hoverHeight);
        tag.putFloat("BlastRadius", blastRadius);
        tag.putBoolean("Blasted", blasted);
        tag.putBoolean("BeamDisarmed", beamDisarmed);
        tag.putInt("Mode", mode);
        tag.putBoolean("Init", initialized);
    }
}
