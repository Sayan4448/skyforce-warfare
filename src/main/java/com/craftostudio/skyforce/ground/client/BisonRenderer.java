package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.ground.BisonEntity;
import com.craftostudio.skyforce.ground.GroundScale;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/** skyforce:bison model: same hooks as the Rhino (turret / barrel / mg, track_0..3), longer recoil stroke. */
public class BisonRenderer extends TurretVehicleRenderer<BisonEntity> {
    private static final float S = GroundScale.TANK;
    private static final float RECOIL = S * 0.5f; // barrel travel in blocks

    public BisonRenderer(EntityRendererProvider.Context context) {
        super(context, "bison", S * 2.2f, S * 3.4);
        model.add("barrel", (e, yaw, time, pose) -> {
                    pose.mulPose(Axis.XP.rotationDegrees(-elevation(e)));
                    pose.translate(0.0f, 0.0f, -RECOIL * recoil(e));
                })
                .add("mg", (e, yaw, time, pose) -> pose.mulPose(Axis.XP.rotationDegrees(-elevation(e))));
    }
}
