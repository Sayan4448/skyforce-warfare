package com.craftostudio.skyforce.cinema.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;

/**
 * A full-screen scene drawn instead of the world (the world is still rendered underneath and hidden). The director sets a
 * perspective projection for {@code camera.fov}, clears the depth buffer and gives a pose holding the camera rotation
 * only: draw each object at (object - camera position). The buffers are flushed after the call.
 */
public interface SceneRenderer {
    void render(PoseStack view, MultiBufferSource.BufferSource buffers, CameraState camera, float partialTick);
}
