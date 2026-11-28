package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.ground.TaureauEntity;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/** skyforce:taureau model: turret, {@code barrel} (elevation + long recoil), tracks. */
public class TaureauRenderer extends TurretVehicleRenderer<TaureauEntity> {
    private static final float RECOIL = 0.8f; // barrel travel in blocks

    public TaureauRenderer(EntityRendererProvider.Context context) {
        super(context, "taureau", 2.2f, 5.0);
        model.add("barrel", (e, yaw, time, pose) -> {
            pose.mulPose(Axis.XP.rotationDegrees(-elevation(e)));
            pose.translate(0.0f, 0.0f, -RECOIL * recoil(e));
        });
    }
}
