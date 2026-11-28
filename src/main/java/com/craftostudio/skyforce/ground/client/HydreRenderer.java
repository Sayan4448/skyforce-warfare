package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.ground.GroundScale;
import com.craftostudio.skyforce.ground.HydreEntity;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;

/** skyforce:hydre model: turret, {@code guns} (elevation + a short kick per round), spinning {@code radar}, tracks. */
public class HydreRenderer extends TurretVehicleRenderer<HydreEntity> {
    private static final float S = GroundScale.TANK;
    private static final float KICK = S * 0.12f; // gun travel per round, in blocks

    public HydreRenderer(EntityRendererProvider.Context context) {
        super(context, "hydre", S * 2.0f, S * 3.0);
        model.add("guns", (e, yaw, time, pose) -> {
                    pose.mulPose(Axis.XP.rotationDegrees(-elevation(e)));
                    pose.translate(0.0f, 0.0f, -KICK * recoil(e));
                })
                .add("radar", (e, yaw, time, pose) -> pose.mulPose(Axis.YP.rotationDegrees(-Mth.lerp(tickDelta, e.prevRadarAngle, e.radarAngle))));
    }
}
