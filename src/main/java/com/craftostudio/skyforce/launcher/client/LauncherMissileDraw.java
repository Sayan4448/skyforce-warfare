package com.craftostudio.skyforce.launcher.client;

import com.craftostudio.skyforce.bombs.BombType;
import com.craftostudio.skyforce.guided.client.GuidedDraw;
import com.craftostudio.skyforce.launcher.LauncherOrdnance;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import immersive_aircraft.resources.bbmodel.BBModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * The 3D model of each launcher ordnance, centred on the pose origin, nose along +Z: the missile, cruise missile and
 * MIRV use their own bbmodel; every bomb has a missile version drawn here from boxes (grey body, fins, and a warhead
 * in the bomb's colour whose shape depends on the type; the nuclear one is bigger with a black band).
 */
public final class LauncherMissileDraw {
    private static final ResourceLocation WHITE = new ResourceLocation("textures/misc/white.png");
    private static final ResourceLocation[] MODELS = {GuidedDraw.id("missile_projectile"), GuidedDraw.id("cruise_missile"),
            GuidedDraw.id("mirv_missile")};
    private static final float[] LENGTHS = {1.4f, 2.6f, 2.9f};

    /** Length in blocks (the plate has 3 blocks of room). */
    public static float length(int type) {
        if (type < LauncherOrdnance.FIRST_BOMB) return LENGTHS[Math.max(0, type)];
        return LauncherOrdnance.bomb(type) == BombType.NUKE ? 2.9f : 2.5f;
    }

    public static void draw(int type, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!LauncherOrdnance.valid(type)) return;
        if (type < LauncherOrdnance.FIRST_BOMB) {
            BBModel model = GuidedDraw.model(MODELS[type], GuidedDraw.FALLBACK_MODEL);
            if (model != null) GuidedDraw.model(model, pose, buffers, light, true, LENGTHS[type]);
            return;
        }
        BombType bomb = LauncherOrdnance.bomb(type);
        boolean nuke = bomb == BombType.NUKE;
        float l = length(type) * 0.5f, w = nuke ? 0.22f : 0.17f;
        int c = bomb.color(), dark = shade(c, 0.6f);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        PoseStack.Pose p = pose.last();
        box(vc, p, light, 0xFF303030, w * 0.6f, -l, -l + 0.15f);                    // nozzle
        box(vc, p, light, nuke ? 0xFFE8E4D0 : 0xFFD0D2D8, w, -l + 0.15f, l - 0.55f); // body
        box(vc, p, light, c, w + 0.02f, l - 0.75f, l - 0.6f);                        // band
        if (nuke) box(vc, p, light, 0xFF202020, w + 0.02f, l - 1.0f, l - 0.85f);
        switch (bomb.ordinal() % 3) {                                                // warhead
            case 0 -> { // pointed
                box(vc, p, light, c, w, l - 0.55f, l - 0.35f);
                box(vc, p, light, c, w * 0.7f, l - 0.35f, l - 0.15f);
                box(vc, p, light, dark, w * 0.4f, l - 0.15f, l);
            }
            case 1 -> { // blunt
                box(vc, p, light, c, w, l - 0.55f, l - 0.2f);
                box(vc, p, light, dark, w * 0.75f, l - 0.2f, l - 0.05f);
            }
            default -> { // spike
                box(vc, p, light, c, w * 0.8f, l - 0.55f, l - 0.3f);
                box(vc, p, light, dark, w * 0.25f, l - 0.3f, l);
            }
        }
        box(vc, p, light, dark, -w * 2.4f, -0.02f, -l + 0.1f, w * 2.4f, 0.02f, -l + 0.55f); // fins
        box(vc, p, light, dark, -0.02f, -w * 2.4f, -l + 0.1f, 0.02f, w * 2.4f, -l + 0.55f);
    }

    private static int shade(int argb, float k) {
        return 0xFF000000 | (int) ((argb >> 16 & 255) * k) << 16 | (int) ((argb >> 8 & 255) * k) << 8 | (int) ((argb & 255) * k);
    }

    /** Square section of half width {@code w} from z0 to z1. */
    private static void box(VertexConsumer vc, PoseStack.Pose p, int light, int argb, float w, float z0, float z1) {
        box(vc, p, light, argb, -w, -w, z0, w, w, z1);
    }

    private static void box(VertexConsumer vc, PoseStack.Pose p, int light, int argb, float x0, float y0, float z0, float x1, float y1, float z1) {
        quad(vc, p, light, argb, 0, 0, -1, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        quad(vc, p, light, argb, 0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        quad(vc, p, light, argb, -1, 0, 0, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        quad(vc, p, light, argb, 1, 0, 0, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
        quad(vc, p, light, argb, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(vc, p, light, argb, 0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose p, int light, int argb, float nx, float ny, float nz, float... v) {
        for (int i = 0; i < 12; i += 3) {
            vc.vertex(p.pose(), v[i], v[i + 1], v[i + 2]).color(argb >> 16 & 255, argb >> 8 & 255, argb & 255, 255).uv(0.5f, 0.5f)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(p.normal(), nx, ny, nz).endVertex();
        }
    }

    private LauncherMissileDraw() {}
}
