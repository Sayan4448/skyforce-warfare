package com.craftostudio.skyforce.jet;

import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;

/**
 * Attitude maths shared by the flight models and the cockpit camera (common code, no client class).
 * Convention of IA's vehicle transform and of the vanilla camera: orientation = Ry(-yaw) Rx(pitch) Rz(roll), in
 * degrees, local +Z forward, +Y up, +X left; + pitch = nose down, + roll = right wing down.
 * Every attitude has two Euler triples: (yaw, pitch, roll) and (yaw + 180, 180 - pitch, roll + 180). The canonical one
 * keeps |pitch| <= 90: it is what the server stores (Entity.absMoveTo clamps the pitch to ±90) and what the vanilla
 * rotation packets carry; past the vertical a looping jet therefore switches triple once.
 */
public final class Attitude {
    private static final float DEG = Mth.DEG_TO_RAD;

    /** Orientation quaternion of an Euler triple (any triple, canonical or not). */
    public static Quaternionf of(float yaw, float pitch, float roll, Quaternionf dest) {
        return dest.rotationYXZ(-yaw * DEG, pitch * DEG, roll * DEG);
    }

    /**
     * The vehicle's orientation between the previous and the current tick, interpolated exactly like IA's renderer
     * draws the model (plain lerp of yRotO/xRotO/prevRoll to yRot/xRot/roll), so a camera built on it never drifts
     * against the cockpit. Callers keep those pairs continuous (see JetEntity#flipFamily).
     */
    public static Quaternionf interpolated(VehicleEntity v, float partialTick, Quaternionf dest) {
        return of(Mth.lerp(partialTick, v.yRotO, v.getYRot()),
                Mth.lerp(partialTick, v.xRotO, v.getXRot()),
                Mth.lerp(partialTick, v.prevRoll, v.roll), dest);
    }

    /** Pitch of the other Euler triple: 180 - pitch, in [-180, 180). */
    public static float flipPitch(float pitch) {
        return Mth.wrapDegrees(180.0f - pitch);
    }

    /**
     * Canonical Euler triple of an orientation: out = {yaw, pitch, roll}, pitch in [-90, 90], roll in (-180, 180].
     * Nose (almost) straight up or down, yaw and roll turn about the same axis: {@code yawHint} is kept as the yaw and
     * the roll takes the rest, so the result does not jitter there.
     */
    public static float[] euler(Quaternionfc q, float yawHint, float[] out) {
        Vector3f f = q.transform(new Vector3f(0.0f, 0.0f, 1.0f));
        Vector3f u = q.transform(new Vector3f(0.0f, 1.0f, 0.0f));
        double horizontal = Math.sqrt(f.x * f.x + f.z * f.z);
        double pitch = Math.atan2(-f.y, horizontal);
        double yaw = horizontal > 1.0e-4 ? Math.atan2(-f.x, f.z) : Math.toRadians(yawHint);
        // Up and left of the same yaw/pitch with no roll; the roll turns the up vector away from them.
        double sy = Math.sin(yaw);
        double cy = Math.cos(yaw);
        double sp = Math.sin(pitch);
        double cp = Math.cos(pitch);
        double upDot = u.x * (-sp * sy) + u.y * cp + u.z * (sp * cy);
        double leftDot = u.x * cy + u.z * sy;
        double roll = Math.atan2(-leftDot, upDot);
        out[0] = (float) Math.toDegrees(yaw);
        out[1] = (float) Math.toDegrees(pitch);
        out[2] = (float) Math.toDegrees(roll);
        return out;
    }

    /** World forward of an orientation. */
    public static Vector3f forward(Quaternionfc q) {
        return q.transform(new Vector3f(0.0f, 0.0f, 1.0f));
    }

    /** Yaw of a direction (vanilla convention: 0 = +Z / south, 90 = -X / west). */
    public static float yawOf(Vector3f dir) {
        return (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
    }

    /** Pitch of a direction (+ = looking down), in [-90, 90]. */
    public static float pitchOf(Vector3f dir) {
        return (float) Math.toDegrees(Math.atan2(-dir.y, Math.sqrt(dir.x * dir.x + dir.z * dir.z)));
    }

    /**
     * Keeps a client-interpolated yaw pair continuous: Entity.setRot (IA's remote interpolation) stores the yaw modulo
     * 360, so crossing ±360 would make the plain yRotO -> yRot lerp of the renderer (and of a camera) spin the whole
     * turn for one tick.
     */
    public static void keepYawContinuous(VehicleEntity v) {
        float delta = v.getYRot() - v.yRotO;
        if (Math.abs(delta) > 180.0f) {
            v.yRotO += 360.0f * Math.round(delta / 360.0f);
        }
    }

    private Attitude() {}
}
