package com.craftostudio.skyforce.weapon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import immersive_aircraft.entity.bullet.BulletEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * skyforce:jet_bullet (jet guns, heavy gun, Hydre flak): a bright tracer instead of IA's tiny, world-lit sprite.
 * <p>
 * Drawn full bright: an additive glow and a hot core facing the camera, never smaller than a fixed angle on screen (a
 * round seen along its path, from the cockpit or from behind the jet, stays a clear dot as it flies away), and a streak
 * behind it along its flight that never reaches back past the muzzle.
 * <p>
 * The client gets the round's position only every 2 ticks, and its speed clamped to 3.9 blocks/tick per axis, so the
 * client copy stutters. The head is extrapolated instead from the last two positions the server sent.
 */
public class TracerRenderer extends EntityRenderer<BulletEntity> {
    private static final double MAX_DISTANCE = 256.0;
    private static final double MAX_STREAK = 7.0;          // blocks
    private static final double STREAK_TICKS = 1.6;        // streak length in ticks of flight
    private static final double MAX_AHEAD = 3.0;           // ticks of extrapolation past the last server position
    private static final double CENTER = 0.125;            // half the 0.25 block hitbox
    private static final float GLOW_MIN = 0.35f, GLOW_PER_BLOCK = 0.011f;     // glow radius
    private static final float CORE_SHARE = 0.38f;                            // core radius / glow radius
    private static final float STREAK_MIN = 0.06f, STREAK_PER_BLOCK = 0.0035f; // streak half width
    private static final int FAN = 8;
    private static final float[] COS = new float[FAN + 1], SIN = new float[FAN + 1];

    static {
        for (int i = 0; i <= FAN; i++) {
            float a = i * Mth.TWO_PI / FAN;
            COS[i] = Mth.cos(a);
            SIN[i] = Mth.sin(a);
        }
    }

    /** Client estimate of one round's real flight, from the positions the server sent. */
    private static final class Track {
        final Vec3 spawn;
        Vec3 last;
        long changed;
        Vec3 velocity = Vec3.ZERO;
        boolean moving;

        Track(Vec3 at, long now) {
            spawn = at;
            last = at;
            changed = now;
        }
    }

    // Render thread only. Weak keys: removed rounds drop their track.
    private final Map<BulletEntity, Track> tracks = new WeakHashMap<>();

    public TracerRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0f;
    }

    @Override
    public boolean shouldRender(BulletEntity bullet, Frustum frustum, double camX, double camY, double camZ) {
        double dx = bullet.getX() - camX, dy = bullet.getY() - camY, dz = bullet.getZ() - camZ;
        if (dx * dx + dy * dy + dz * dz > MAX_DISTANCE * MAX_DISTANCE) return false;
        // the head may be extrapolated ahead of the client copy, the streak trails behind it
        Vec3 v = bullet.getDeltaMovement().scale(4.0);
        AABB box = bullet.getBoundingBox().expandTowards(v.x, v.y, v.z).expandTowards(-v.x, -v.y, -v.z).inflate(2.0);
        return frustum.isVisible(box);
    }

    @Override
    public void render(BulletEntity bullet, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        Vec3 origin = new Vec3(Mth.lerp(partialTick, bullet.xOld, bullet.getX()), Mth.lerp(partialTick, bullet.yOld, bullet.getY()),
                Mth.lerp(partialTick, bullet.zOld, bullet.getZ()));
        Track track = track(bullet);
        Vec3 head = track.moving
                ? track.last.add(track.velocity.scale(Math.min(MAX_AHEAD, bullet.level().getGameTime() - track.changed + partialTick)))
                : origin;
        Vec3 flight = track.moving ? track.velocity : bullet.getDeltaMovement();

        Vec3 camera = entityRenderDispatcher.camera.getPosition();
        Vec3 headWorld = head.add(0.0, CENTER, 0.0);
        Vec3 toHead = headWorld.subtract(camera);
        double distance = toHead.length();
        if (distance < 0.5) return; // passing through the camera
        // a round passing right by the camera (out of the cockpit) would flash a huge disk: fade it in over 3 blocks
        float fade = (float) Mth.clamp((distance - 0.5) / 2.5, 0.0, 1.0);
        Vec3 view = toHead.scale(1.0 / distance);
        Vec3 h = headWorld.subtract(origin); // the head in the pose's local space (world axes, origin = entity)

        // billboard axes facing the camera
        Vec3 right = view.cross(new Vec3(0.0, 1.0, 0.0));
        if (right.lengthSqr() < 1.0e-6) right = view.cross(new Vec3(1.0, 0.0, 0.0));
        right = right.normalize();
        Vec3 up = right.cross(view);

        Matrix4f m = pose.last().pose();
        // one buffer for the whole tracer (glow, streak, core in that order): consecutive rounds stay in one batch
        VertexConsumer vc = buffers.getBuffer(TracerRenderTypes.TRACER);
        // every 3rd round is a bright tracer (V6): bigger glow, longer and wider streak
        float hot = Math.floorMod(bullet.getId(), 3) == 0 ? 1.0f : 0.0f;
        float glow = (float) Math.max(GLOW_MIN, distance * GLOW_PER_BLOCK) * (1.0f + 0.6f * hot);
        fan(vc, m, h, right, up, glow, true, 255, 170, 60, (int) (170 * fade), 255, 110, 20, 0);

        double speed = flight.length();
        double length = Math.min(Math.min(MAX_STREAK * (1.0 + 0.5 * hot), speed * STREAK_TICKS * (1.0 + 0.5 * hot)), headWorld.subtract(track.spawn).length());
        if (speed > 1.0e-3 && length > 0.05) {
            Vec3 axis = flight.scale(1.0 / speed);
            Vec3 side = axis.cross(view);
            double sideLength = side.length();
            if (sideLength > 0.05) { // not seen exactly along its path
                side = side.scale(Math.max(STREAK_MIN, distance * STREAK_PER_BLOCK) * (1.0 + 0.4 * hot) / sideLength);
                Vec3 tail = h.subtract(axis.scale(length));
                int a = (int) ((200 + 55 * hot) * fade);
                vertex(vc, m, h.add(side), false, 255, 225, 140, a);
                vertex(vc, m, h.subtract(side), false, 255, 225, 140, a);
                vertex(vc, m, tail.subtract(side), false, 255, 130, 30, 0);
                vertex(vc, m, tail.add(side), false, 255, 130, 30, 0);
            }
        }
        fan(vc, m, h, right, up, glow * CORE_SHARE, false, 255, 252, 230, (int) (255 * fade), 255, 215, 120, (int) (235 * fade));
    }

    /** The server's positions of this round: where it is going and how fast. */
    private Track track(BulletEntity bullet) {
        Vec3 server = bullet.getPositionCodec().decode(0L, 0L, 0L); // last position the server sent
        long now = bullet.level().getGameTime();
        Track track = tracks.get(bullet);
        if (track == null) {
            track = new Track(server, now);
            tracks.put(bullet, track);
        } else if (!server.equals(track.last)) {
            long dt = now - track.changed;
            if (dt >= 1 && dt <= 6) {
                track.velocity = server.subtract(track.last).scale(1.0 / dt);
                track.moving = true;
            }
            track.last = server;
            track.changed = now;
        }
        return track;
    }

    /** A soft disk facing the camera: centre colour fading to the rim colour. */
    private static void fan(VertexConsumer vc, Matrix4f m, Vec3 c, Vec3 right, Vec3 up, float radius, boolean additive,
                            int r0, int g0, int b0, int a0, int r1, int g1, int b1, int a1) {
        for (int i = 0; i < FAN; i++) {
            Vec3 p = c.add(right.scale(COS[i] * radius)).add(up.scale(SIN[i] * radius));
            Vec3 q = c.add(right.scale(COS[i + 1] * radius)).add(up.scale(SIN[i + 1] * radius));
            vertex(vc, m, c, additive, r0, g0, b0, a0);
            vertex(vc, m, p, additive, r1, g1, b1, a1);
            vertex(vc, m, q, additive, r1, g1, b1, a1);
            vertex(vc, m, c, additive, r0, g0, b0, a0);
        }
    }

    /**
     * One vertex, colour premultiplied for {@link TracerRenderTypes#TRACER}: additive keeps alpha at 1/255 (adds the
     * colour times {@code a}, the position_color shader discards alpha 0), otherwise ordinary alpha blending by {@code a}.
     */
    private static void vertex(VertexConsumer vc, Matrix4f m, Vec3 p, boolean additive, int r, int g, int b, int a) {
        vc.vertex(m, (float) p.x, (float) p.y, (float) p.z)
                .color(r * a / 255, g * a / 255, b * a / 255, additive ? 1 : a).endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(BulletEntity bullet) {
        return TextureAtlas.LOCATION_BLOCKS; // untextured
    }
}
