package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.ground.GroundScale;
import com.craftostudio.skyforce.ground.TaureauEntity;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/** skyforce:taureau model: turret, {@code barrel} (elevation + long recoil), tracks. */
public class TaureauRenderer extends TurretVehicleRenderer<TaureauEntity> {
    private static final float S = GroundScale.TANK;
    private static final float RECOIL = S * 0.8f; // barrel travel in blocks

    public TaureauRenderer(EntityRendererProvider.Context context) {
        super(context, "taureau", S * 2.2f, S * 5.0);
        model.add("barrel", (e, yaw, time, pose) -> {
            pose.mulPose(Axis.XP.rotationDegrees(-elevation(e)));
            pose.translate(0.0f, 0.0f, -RECOIL * recoil(e));
        });
    }
}
