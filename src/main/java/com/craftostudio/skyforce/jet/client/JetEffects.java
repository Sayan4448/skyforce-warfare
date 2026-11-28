package com.craftostudio.skyforce.jet.client;

import com.craftostudio.skyforce.jet.JetEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Client-only nozzle effects of the jets. Called from JetEntity's client tick only. */
public final class JetEffects {
    private static final double MAX_DISTANCE_SQR = 32.0 * 32.0;  // same cut-off as vanilla particles

    /**
     * Short flame licks around the tip of one afterburner cone (JetRenderer draws the cone itself).
     * Vanilla flames live 12-44 ticks with 0.96 friction: shed by a jet flying 2-7 b/t they piled up into a solid column
     * many blocks long behind it. These live 3-5 ticks, start with the jet's own velocity and drift back slowly.
     *
     * @param nozzleIndex index of this nozzle in the jet type's nozzle list
     * @param nozzleCount nozzles lit this tick: twin-engine jets share the single-nozzle particle budget (2 licks per tick,
     *                    1 on DECREASED). The remainder goes to the nozzles in turn, starting one further along each tick,
     *                    so a twin jet on DECREASED alternates its single lick between both nozzles.
     */
    public static void afterburnerFlames(JetEntity jet, RandomSource random, Vector4f nozzle, Vector3f back,
                                         int nozzleIndex, int nozzleCount) {
        float thrust = JetRenderer.flameThrust(jet);
        com.craftostudio.skyforce.fx.client.SkyFx.diamonds(jet, nozzle, back, thrust, JetRenderer.flameLength(thrust));  // V6 shock diamonds
        Minecraft mc = Minecraft.getInstance();
        ParticleStatus status = mc.options.particles().get();
        if (status == ParticleStatus.MINIMAL
                || mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(nozzle.x(), nozzle.y(), nozzle.z()) > MAX_DISTANCE_SQR) {
            return;
        }
        int total = status == ParticleStatus.DECREASED ? 1 : 2;
        int nozzles = Math.max(1, nozzleCount);
        int count = total / nozzles + (Math.floorMod(nozzleIndex - jet.tickCount, nozzles) < total % nozzles ? 1 : 0);
        if (count == 0) {
            return;  // this nozzle's turn comes on another tick
        }
        double vx = jet.getX() - jet.xo;
        double vy = jet.getY() - jet.yo;
        double vz = jet.getZ() - jet.zo;
        float length = JetRenderer.flameLength(thrust);
        for (int i = 0; i < count; i++) {
            float along = length * (0.6f + random.nextFloat() * 0.45f);  // blocks behind the nozzle
            float push = 0.04f + random.nextFloat() * 0.08f;            // b/t backward, relative to the jet
            double x = nozzle.x() + back.x() * along;
            double y = nozzle.y() + back.y() * along;
            double z = nozzle.z() + back.z() * along;
            // Created where that point was at the start of the tick, then moved onto it: its first tick interpolates
            // like the jet does, instead of being drawn one tick of travel ahead of the nozzle.
            Particle flame = mc.particleEngine.createParticle(ParticleTypes.FLAME, x - vx, y - vy, z - vz,
                    vx + back.x() * push, vy + back.y() * push, vz + back.z() * push);
            if (flame != null) {
                flame.setPos(x, y, z);
                flame.setLifetime(2 + random.nextInt(3));
                flame.scale(1.5f + random.nextFloat() * 0.5f);
            }
        }
    }

    private JetEffects() {}
}
