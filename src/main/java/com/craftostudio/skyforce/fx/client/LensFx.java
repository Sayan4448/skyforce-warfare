package com.craftostudio.skyforce.fx.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.config.SkyClientConfig;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.lang.reflect.Method;

/**
 * V9 real image distortion (gravitational lens / hot air) behind the wormhole and the black hole: after the particles,
 * the scene drawn so far is copied and redrawn bent around each lens centre projected on screen. Effects queue a lens
 * with {@link #add} while they render; anything they draw at {@code AFTER_PARTICLES} comes on top, unbent.
 * <p>Purely additive: with the option off, a shader pack in use, fabulous graphics, or a shader that failed to load,
 * nothing happens here and only the simulated look (sprites) stays. Never throws out of the render event.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT)
public final class LensFx {
    private static final int MAX = 4;
    /** x, y, z, radius, strength per queued lens. */
    private static final float[] QUEUE = new float[MAX * 5];
    private static final double[] POS = new double[MAX * 3];
    private static int count;

    private static ShaderInstance shader;
    private static boolean broken;
    private static TextureTarget copy;

    private static boolean irisLooked;
    private static Object irisApi;
    private static Method irisInUse;

    /** Queues a lens for this frame: world centre, radius of the dark core (blocks), strength (about 0.2 - 0.7). */
    public static void add(Vec3 centre, float radius, float strength) {
        if (count >= MAX || radius <= 0.0f || strength <= 0.0f) return;
        POS[count * 3] = centre.x;
        POS[count * 3 + 1] = centre.y;
        POS[count * 3 + 2] = centre.z;
        QUEUE[count * 5 + 3] = radius;
        QUEUE[count * 5 + 4] = strength;
        count++;
    }

    /** True when the real distortion can run now. */
    public static boolean available() {
        return shader != null && !broken && SkyClientConfig.on(SkyClientConfig.DISTORTION)
                && !Minecraft.useShaderTransparency() && !shaderPack();
    }

    /** Oculus / Iris shader pack in use, by reflection (no dependency); false when the mod is absent. */
    private static boolean shaderPack() {
        try {
            if (!irisLooked) {
                irisLooked = true;
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisApi = api.getMethod("getInstance").invoke(null);
                irisInUse = api.getMethod("isShaderPackInUse");
            }
            return irisInUse != null && Boolean.TRUE.equals(irisInUse.invoke(irisApi));
        } catch (Throwable ex) {
            irisInUse = null;
            return false;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        int n = count;
        count = 0;
        if (n == 0 || !available()) return;
        try {
            pass(event, n);
        } catch (Throwable ex) {
            broken = true; // back to the simulated look until the next resource reload
            SkyForce.LOGGER.warn("SkyForce lens distortion disabled", ex);
            try {
                Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void pass(RenderLevelStageEvent event, int n) {
        Minecraft mc = Minecraft.getInstance();
        Entity viewer = event.getCamera().getEntity();
        if (mc.level == null || viewer == null) return;
        RenderTarget main = mc.getMainRenderTarget();
        int w = main.width, h = main.height;
        if (w <= 0 || h <= 0) return;
        Vec3 cam = event.getCamera().getPosition();
        Matrix4f projection = event.getProjectionMatrix();
        Matrix4f vp = new Matrix4f(projection).mul(event.getPoseStack().last().pose());
        float[] lens = new float[MAX * 4];
        int used = 0;
        Vector4f p = new Vector4f();
        for (int i = 0; i < n; i++) {
            Vec3 c = new Vec3(POS[i * 3], POS[i * 3 + 1], POS[i * 3 + 2]);
            p.set((float) (c.x - cam.x), (float) (c.y - cam.y), (float) (c.z - cam.z), 1.0f).mul(vp);
            if (p.w <= 0.05f) continue; // behind the camera
            float x = p.x / p.w * 0.5f + 0.5f, y = p.y / p.w * 0.5f + 0.5f;
            float radius = QUEUE[i * 5 + 3] * projection.m11() * 0.5f / p.w; // fraction of the screen height
            if (radius < 0.004f || x < -0.5f || x > 1.5f || y < -0.5f || y > 1.5f) continue;
            if (hidden(mc, viewer, cam, c, QUEUE[i * 5 + 3])) continue;
            lens[used * 4] = x;
            lens[used * 4 + 1] = y;
            lens[used * 4 + 2] = Math.min(radius, 0.45f);
            lens[used * 4 + 3] = QUEUE[i * 5 + 4];
            used++;
        }
        if (used == 0) return;

        if (copy == null || copy.width != w || copy.height != h) {
            if (copy != null) copy.destroyBuffers();
            copy = new TextureTarget(w, h, false, Minecraft.ON_OSX);
            copy.setFilterMode(GL11.GL_LINEAR);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        main.bindWrite(false);

        ShaderInstance s = shader;
        RenderSystem.setShaderTexture(0, copy.getColorTextureId()); // drawWithShader rebinds Sampler0 from this slot
        for (int i = 0; i < MAX; i++) {
            s.safeGetUniform("Lens" + i).set(lens[i * 4], lens[i * 4 + 1], lens[i * 4 + 2], lens[i * 4 + 3]);
        }
        s.safeGetUniform("Aspect").set(w / (float) h);
        s.safeGetUniform("Time").set((System.currentTimeMillis() % 1_000_000L) / 50.0f);

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.setShader(() -> s);
        BufferBuilder bb = Tesselator.getInstance().getBuilder();
        bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        bb.vertex(-1.0, -1.0, 0.0).uv(0.0f, 0.0f).endVertex();
        bb.vertex(1.0, -1.0, 0.0).uv(1.0f, 0.0f).endVertex();
        bb.vertex(1.0, 1.0, 0.0).uv(1.0f, 1.0f).endVertex();
        bb.vertex(-1.0, 1.0, 0.0).uv(0.0f, 1.0f).endVertex();
        BufferUploader.drawWithShader(bb.end());
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    /** Blocks between the camera and the lens (first 192 blocks of the ray): no bending of the wall in front. */
    private static boolean hidden(Minecraft mc, Entity viewer, Vec3 cam, Vec3 centre, float radius) {
        Vec3 to = centre.subtract(cam);
        double dist = to.length();
        double reach = Math.min(dist - radius, 192.0);
        if (reach <= 1.0) return false;
        Vec3 end = cam.add(to.scale(reach / dist));
        return mc.level.clip(new ClipContext(cam, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, viewer)).getType()
                != HitResult.Type.MISS;
    }

    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent
        public static void shaders(RegisterShadersEvent event) {
            shader = null;
            broken = false;
            try {
                event.registerShader(new ShaderInstance(event.getResourceProvider(),
                        new ResourceLocation(SkyForce.MOD_ID, "lens_distort"), DefaultVertexFormat.POSITION_TEX), s -> shader = s);
            } catch (Exception ex) {
                SkyForce.LOGGER.warn("SkyForce lens shader not loaded, simulated distortion only", ex);
            }
        }

        private Setup() {}
    }

    private LensFx() {}
}
