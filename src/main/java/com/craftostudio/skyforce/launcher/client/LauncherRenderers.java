package com.craftostudio.skyforce.launcher.client;

import com.craftostudio.skyforce.guided.client.GuidedDraw;
import com.craftostudio.skyforce.launcher.LauncherBlockEntity;
import com.craftostudio.skyforce.launcher.LauncherMissileEntity;
import com.craftostudio.skyforce.launcher.LauncherOrdnance;
import com.craftostudio.skyforce.launcher.MissileLauncherBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The loaded missile standing on the plate, and the flying visual missile (same models: {@link LauncherMissileDraw}). */
public final class LauncherRenderers {
    /** Plate: the type picked in the menu when the block holds some, else the first ammo present; nothing when empty. */
    public static final class Plate implements BlockEntityRenderer<LauncherBlockEntity> {
        @Override
        public void render(LauncherBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
            if (be.getLevel() == null) return;
            BlockState state = be.getBlockState();
            BlockPos plate = MissileLauncherBlock.plate(be.getLevel(), be.getBlockPos(), state);
            int type = LauncherOrdnance.shown(be.items, LauncherScreen.selected());
            if (plate == null || type < 0) return; // V8 launcher (no plate) or empty: only the plate
            Direction f = state.getValue(MissileLauncherBlock.FACING);
            pose.pushPose();
            pose.translate(0.5 + f.getStepX(), 0.125 + LauncherMissileDraw.length(type) * 0.5, 0.5 + f.getStepZ());
            pose.mulPose(Axis.XP.rotationDegrees(-90.0f)); // nose (+Z) up
            // lit from the free space above the plate (the tower block itself is opaque)
            LauncherMissileDraw.draw(type, pose, buffers, LevelRenderer.getLightColor(be.getLevel(), plate.above()));
            pose.popPose();
        }

        @Override
        public boolean shouldRenderOffScreen(LauncherBlockEntity be) {
            return true;
        }

        @Override
        public int getViewDistance() {
            return 128;
        }
    }

    public static final class Missile extends EntityRenderer<LauncherMissileEntity> {
        public Missile(EntityRendererProvider.Context ctx) {
            super(ctx);
        }

        @Override
        public void render(LauncherMissileEntity e, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
            Vec3 v = e.getDeltaMovement();
            pose.pushPose();
            pose.translate(0.0, LauncherMissileDraw.length(e.ordnance()) * 0.5, 0.0); // stands on its position, like on the plate
            GuidedDraw.face(pose, v.lengthSqr() < 1.0e-6 ? new Vec3(0.0, 1.0, 0.0) : v);
            LauncherMissileDraw.draw(e.ordnance(), pose, buffers, light);
            pose.popPose();
            super.render(e, yaw, partialTick, pose, buffers, light);
        }

        @Override
        public ResourceLocation getTextureLocation(LauncherMissileEntity e) {
            return InventoryMenu.BLOCK_ATLAS; // unused
        }
    }

    private LauncherRenderers() {}
}
