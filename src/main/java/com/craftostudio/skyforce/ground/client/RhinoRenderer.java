package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.ground.GroundScale;
import com.craftostudio.skyforce.ground.RhinoEntity;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/** skyforce:rhino model: turret / barrel / mg hooks, recoil, and one of track_0..3 shown by distance driven. */
public class RhinoRenderer extends TurretVehicleRenderer<RhinoEntity> {
    private static final float S = GroundScale.TANK;
    private static final float RECOIL = S * 0.4f; // barrel travel in blocks

    public RhinoRenderer(EntityRendererProvider.Context context) {
        super(context, "rhino", S * 2.0f, S * 3.0);
        model.add("barrel", (e, yaw, time, pose) -> {
                    pose.mulPose(Axis.XP.rotationDegrees(-elevation(e)));
                    pose.translate(0.0f, 0.0f, -RECOIL * recoil(e));
                })
                .add("mg", (e, yaw, time, pose) -> pose.mulPose(Axis.XP.rotationDegrees(-elevation(e))));
    }
}
