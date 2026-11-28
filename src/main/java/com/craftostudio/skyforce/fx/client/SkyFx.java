package com.craftostudio.skyforce.fx.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.client.BombDraw;
import com.craftostudio.skyforce.config.SkyClientConfig;
import com.craftostudio.skyforce.ground.ShellEntity;
import com.craftostudio.skyforce.guided.MirvMissileEntity;
import com.craftostudio.skyforce.guided.WarheadEntity;
import com.craftostudio.skyforce.jet.JetEntity;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.weapon.FlareEntity;
import com.craftostudio.skyforce.weapon.MissileEntity;
import com.craftostudio.skyforce.weapon.RocketEntity;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * V6 client VFX director. Purely visual: reads entities and sounds the client already has, never changes gameplay.
 * <ul>
 * <li>Every {@code skyforce:big_explosion} sound (all SkyExplosions blasts) gets a layered explosion: flash core,
 * fireball, rising smoke column (6-10 s), sparks, debris arcs, thin fast shockwave ring with a dust skirt, scorch mark,
 * and a camera shake (honours {@link SkyClientConfig#screenShake()}).</li>
 * <li>Missiles / rockets / warheads: widening puff ribbon and a bright motor glow. Flares: magnesium core, drooping smoke,
 * chaff glints. Guns and cannons: 4-point muzzle star and smoke wisp, impact sparks / dirt / splash.</li>
 * <li>Damaged vehicles (IA health under 30 %): engine smoke and fire. Afterburners: shock diamonds and heat haze.</li>
 * </ul>
 * Particle budget: {@link FxPool#CAP} sprites, every spawn scaled by camera distance and the particle setting.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT)
public final class SkyFx {
    private static final FxPool POOL = new FxPool();
    private static final BombDraw DRAW = new BombDraw();
    private static final RandomSource RAND = RandomSource.create();
    private static final double TRAIL_RANGE = 160.0;
    private static final double FX_RANGE = 360.0;

    private record Shake(double x, double y, double z, float power, long start) {}
    private record Blast(double x, double y, double z, long time) {}
    private record Round(Vec3 pos, Vec3 vel, boolean shell) {}

    private static final List<Shake> SHAKES = new ArrayList<>();
    private static final List<Blast> RECENT = new ArrayList<>();
    private static final Map<Integer, Round> ROUNDS = new HashMap<>();
    private static ClientLevel lastLevel;

    // ---------------------------------------------------------------- triggers

    @SubscribeEvent
    public static void onSound(PlaySoundEvent event) {
        SoundInstance s = event.getSound();
        Minecraft mc = Minecraft.getInstance();
        if (s == null || mc.level == null) return;
        ResourceLocation id = s.getLocation();
        if (!SkySounds.BIG_EXPLOSION.getId().equals(id)) return;
        float volume = 4.0f;
        try {
            s.resolve(mc.getSoundManager()); // the engine resolves it again right after: only a variant re-pick
            volume = s.getVolume();
        } catch (RuntimeException ignored) {
            // unresolvable sound: keep the medium size
        }
        // SkyExplosions plays it at 2 + power / 2 (power already scaled and capped at 40)
        explosion(mc.level, s.getX(), s.getY(), s.getZ(), Mth.clamp((volume - 2.0f) * 2.0f, 1.0f, 40.0f));
    }

    /** Afterburner shock diamonds and heat haze; called from JetEffects for every lit nozzle each client tick. */
    public static void diamonds(JetEntity jet, Vector4f nozzle, Vector3f back, float thrust, float length) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(nozzle.x(), nozzle.y(), nozzle.z()) > TRAIL_RANGE * TRAIL_RANGE) return;
        double vx = jet.getX() - jet.xo, vy = jet.getY() - jet.yo, vz = jet.getZ() - jet.zo;
        float k = Mth.clamp(thrust, 0.0f, 1.0f);
        for (int i = 0; i < 3; i++) {
            float f = 0.22f + 0.2f * i;
            FxPool.P p = POOL.add(FxPool.Kind.GLOW, nozzle.x() + back.x() * length * f, nozzle.y() + back.y() * length * f,
                    nozzle.z() + back.z() * length * f, (0.42f - 0.07f * i) * (0.6f + 0.6f * k), 0.0f, 1, (0.6f - 0.12f * i) * k);
            if (p == null) return;
            p.size1 = p.size0;
            p.color(0.75f + 0.25f * i / 2.0f, 0.85f - 0.1f * i, 1.0f - 0.35f * i).vel(vx, vy, vz).moving();
        }
        if (RAND.nextFloat() < 0.25f) {
            FxPool.P h = POOL.add(FxPool.Kind.PUFF, nozzle.x() + back.x() * length, nozzle.y() + back.y() * length,
                    nozzle.z() + back.z() * length, 0.4f, 1.6f, 12, 0.1f * k);
            if (h != null) h.color(0.85f, 0.85f, 0.88f).vel(vx * 0.3, vy * 0.3 + 0.01, vz * 0.3);
        }
    }

    // ---------------------------------------------------------------- explosion

    private static float lod(Minecraft mc, double dist) {
        float f = dist < 48.0 ? 1.0f : dist < 120.0 ? 0.6f : dist < 240.0 ? 0.32f : 0.15f;
        ParticleStatus status = mc.options.particles().get();
        if (status == ParticleStatus.DECREASED) f *= 0.65f;
        else if (status == ParticleStatus.MINIMAL) f *= 0.35f;
        return f;
    }

    private static int n(float base, float lod) {
        return Math.max(1, Math.round(base * lod));
    }

    private static double floorBelow(ClientLevel level, double x, double y, double z, int depth) {
        BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy <= depth; dy++) {
            bp.set(Mth.floor(x), Mth.floor(y) - dy, Mth.floor(z));
            if (level.getBlockState(bp).isSolid()) return bp.getY() + 1.0;
        }
        return Double.NaN;
    }

    static void explosion(ClientLevel level, double x, double y, double z, float power) {
        Minecraft mc = Minecraft.getInstance();
        long now = level.getGameTime();
        for (Blast b : RECENT) { // near players can hear both the normal and the far copy of one blast
            if (now - b.time <= 3 && Math.abs(b.x - x) < 2.0 && Math.abs(b.y - y) < 2.0 && Math.abs(b.z - z) < 2.0) return;
        }
        RECENT.add(new Blast(x, y, z, now));
        SHAKES.add(new Shake(x, y, z, power, now));
        double dist = mc.gameRenderer.getMainCamera().getPosition().distanceTo(new Vec3(x, y, z));
        if (dist > FX_RANGE) return;
        float lod = lod(mc, dist);
        float s = (float) Math.sqrt(power);   // 1 .. 6.3
        float rad = 1.2f * s;
        double floor = floorBelow(level, x, y + 0.5, z, 10);
        boolean ground = !Double.isNaN(floor);
        boolean water = level.getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER);

        // 1. flash core (2-3 ticks, additive)
        FxPool.P p = POOL.add(FxPool.Kind.GLOW, x, y + 0.3, z, rad * 2.4f, rad * 2.8f, 3, 1.0f);
        if (p != null) p.color(1.0f, 1.0f, 0.92f).to(1.0f, 0.8f, 0.4f);
        p = POOL.add(FxPool.Kind.STAR, x, y + 0.3, z, rad * 3.2f, rad * 3.6f, 2, 0.9f);
        if (p != null) p.color(1.0f, 0.95f, 0.8f);

        // 2. fireball: flame sprites expanding, orange to red
        for (int i = 0, c = n(6 + 4 * s, lod); i < c; i++) {
            double ox = (RAND.nextDouble() - 0.5) * rad, oy = RAND.nextDouble() * rad * 0.6, oz = (RAND.nextDouble() - 0.5) * rad;
            p = POOL.add(FxPool.Kind.FLAME, x + ox, y + oy, z + oz, rad * (0.4f + RAND.nextFloat() * 0.3f),
                    rad * (0.9f + RAND.nextFloat() * 0.5f), 12 + RAND.nextInt(12), 0.95f);
            if (p == null) break;
            double sp = 0.05 + 0.04 * s;
            p.color(1.0f, 0.88f, 0.45f).to(0.85f, 0.2f, 0.04f).vel(ox / rad * sp, 0.04 + oy / rad * sp, oz / rad * sp).phys(-0.004f, 0.9f);
            p.spin = (RAND.nextFloat() - 0.5f) * 0.1f;
        }

        // 3. smoke column: grey to dark, rising, 6-10 s
        for (int i = 0, c = n(6 + 3 * s, lod); i < c; i++) {
            double h = RAND.nextDouble();
            p = POOL.add(FxPool.Kind.PUFF, x + (RAND.nextDouble() - 0.5) * rad * 0.6, y + h * rad * 0.8, z + (RAND.nextDouble() - 0.5) * rad * 0.6,
                    rad * 0.6f, rad * (1.6f + RAND.nextFloat()), 120 + RAND.nextInt(80), 0.8f);
            if (p == null) break;
            p.color(0.42f, 0.4f, 0.38f).to(0.1f, 0.1f, 0.11f).vel((RAND.nextDouble() - 0.5) * 0.03, 0.06 + 0.04 * h * s, (RAND.nextDouble() - 0.5) * 0.03)
                    .phys(0.0f, 0.985f);
            p.fadeIn = 0.06f;
            p.spin = (RAND.nextFloat() - 0.5f) * 0.02f;
        }

        // 4. sparks
        for (int i = 0, c = n(8 + 6 * s, lod); i < c; i++) {
            Vec3 d = new Vec3(RAND.nextGaussian(), Math.abs(RAND.nextGaussian()) + 0.2, RAND.nextGaussian()).normalize()
                    .scale((0.35 + RAND.nextDouble() * 0.6) * Math.sqrt(s));
            p = POOL.add(FxPool.Kind.SPARK, x, y + 0.4, z, 0.06f + 0.015f * s, 0.03f, 10 + RAND.nextInt(12), 1.0f);
            if (p == null) break;
            p.color(1.0f, 0.92f, 0.6f).to(1.0f, 0.4f, 0.08f).vel(d.x, d.y, d.z).phys(0.045f, 0.95f);
            if (ground) p.floor = floor + 0.05;
        }

        // 5. debris chunks with arcs, plus real block bits of the ground
        if (!water) {
            for (int i = 0, c = n(4 + 2 * s, lod); i < c; i++) {
                double a = RAND.nextDouble() * Mth.TWO_PI, hs = (0.12 + RAND.nextDouble() * 0.25) * Math.sqrt(s);
                p = POOL.add(FxPool.Kind.DEBRIS, x, y + 0.5, z, 0.18f + 0.04f * s, 0.14f, 30 + RAND.nextInt(16), 1.0f);
                if (p == null) break;
                p.color(0.16f, 0.13f, 0.1f).vel(Math.cos(a) * hs, 0.3 + RAND.nextDouble() * 0.35 * Math.sqrt(s), Math.sin(a) * hs).phys(0.05f, 0.985f);
                p.trail = true;
                p.spin = (RAND.nextFloat() - 0.5f) * 0.6f;
                if (ground) p.floor = floor + 0.1;
            }
            if (ground && dist < 96.0) {
                BlockState st = level.getBlockState(BlockPos.containing(x, floor - 0.5, z));
                if (!st.isAir()) {
                    BlockParticleOption bits = new BlockParticleOption(ParticleTypes.BLOCK, st);
                    for (int i = 0, c = n(6 + 3 * s, lod); i < c; i++) {
                        double a = RAND.nextDouble() * Mth.TWO_PI, hs = 0.15 + RAND.nextDouble() * 0.3;
                        level.addParticle(bits, x + Math.cos(a) * 0.5, floor + 0.2, z + Math.sin(a) * 0.5,
                                Math.cos(a) * hs, 0.35 + RAND.nextDouble() * 0.4, Math.sin(a) * hs);
                    }
                }
            }
        }

        // 6. shockwave ring: thin, fast, with a dust (or spray) skirt
        double ry = ground && y - floor < rad * 2.0 ? floor + 0.25 : y;
        p = POOL.add(FxPool.Kind.RING, x, ry, z, rad * 0.6f, rad * 6.5f, 9, 0.75f);
        if (p != null) p.color(1.0f, 0.95f, 0.85f).to(1.0f, 0.75f, 0.5f);
        if (ground || water) {
            float dr = water ? 0.85f : 0.55f, dg = water ? 0.9f : 0.5f, db = water ? 0.95f : 0.42f;
            for (int i = 0, c = n(10 + 2 * s, lod); i < c; i++) {
                double a = i * Mth.TWO_PI / c + RAND.nextDouble() * 0.3, sp = (0.3 + RAND.nextDouble() * 0.2) * Math.sqrt(s);
                p = POOL.add(FxPool.Kind.PUFF, x + Math.cos(a) * rad * 0.8, ry + 0.2, z + Math.sin(a) * rad * 0.8,
                        rad * 0.35f, rad * 1.2f, 40 + RAND.nextInt(25), 0.6f);
                if (p == null) break;
                p.color(dr, dg, db).to(dr * 0.8f, dg * 0.8f, db * 0.8f).vel(Math.cos(a) * sp, 0.02, Math.sin(a) * sp).phys(0.0f, 0.88f);
                p.fadeIn = 0.05f;
            }
        }

        // 7. ground scorch (fades after ~30 s)
        if (ground && !water && y - floor < 3.0) {
            p = POOL.add(FxPool.Kind.SCORCH, x, floor + 0.03, z, rad * 1.3f, rad * 1.4f, 600, 0.6f);
            if (p != null) p.color(0.04f, 0.035f, 0.03f);
        }
    }

    // ---------------------------------------------------------------- per-tick emitters

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != lastLevel) {
            POOL.clear();
            SHAKES.clear();
            RECENT.clear();
            ROUNDS.clear();
            lastLevel = mc.level;
        }
        if (mc.level == null || mc.isPaused()) return;
        long now = mc.level.getGameTime();
        RECENT.removeIf(b -> now - b.time > 5);
        SHAKES.removeIf(s -> now - s.start > 120);
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        Set<Integer> seen = new HashSet<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            double d2 = e.distanceToSqr(cam);
            if (d2 > TRAIL_RANGE * TRAIL_RANGE) continue;
            float lod = lod(mc, Math.sqrt(d2));
            if (e instanceof MissileEntity || e instanceof RocketEntity || e instanceof WarheadEntity || e instanceof MirvMissileEntity) {
                motorTrail(e, lod, e instanceof RocketEntity);
            } else if (e instanceof ShellEntity || e.getType() == SkyEntities.JET_BULLET.get()) {
                boolean shell = e instanceof ShellEntity;
                seen.add(e.getId());
                if (!ROUNDS.containsKey(e.getId()) && e.tickCount <= 2) muzzle(e.position().subtract(e.getDeltaMovement().scale(e.tickCount)), e.getDeltaMovement(), shell, lod);
                ROUNDS.put(e.getId(), new Round(e.position(), e.getDeltaMovement(), shell));
            } else if (e instanceof FlareEntity) {
                flare(e, lod);
            } else if (e instanceof VehicleEntity v) {
                damage(v, lod);
            }
        }
        // rounds that vanished next to a block or in water: impact puff
        for (Iterator<Map.Entry<Integer, Round>> it = ROUNDS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Round> en = it.next();
            if (seen.contains(en.getKey())) continue;
            it.remove();
            impact(mc.level, en.getValue(), cam);
        }
        // last, so sprites spawned above go live this tick instead of trailing one tick behind their entity
        POOL.tick();
    }

    private static void motorTrail(Entity e, float lod, boolean rocket) {
        Vec3 v = e.getDeltaMovement();
        double sp = v.length();
        if (sp < 0.05) return;
        Vec3 dir = v.scale(1.0 / sp);
        double cy = e.getY() + e.getBbHeight() * 0.5;
        double tx = e.getX() - dir.x * 0.7, ty = cy - dir.y * 0.7, tz = e.getZ() - dir.z * 0.7;
        // bright motor glow, drawn interpolated with the projectile
        FxPool.P g = POOL.add(FxPool.Kind.GLOW, tx, ty, tz, rocket ? 0.7f : 0.95f, 0.0f, 1, 0.9f);
        if (g != null) {
            g.size1 = g.size0 * (0.85f + RAND.nextFloat() * 0.3f);
            g.color(1.0f, 0.72f, 0.32f).vel(v.x, v.y, v.z).moving();
        }
        FxPool.P c = POOL.add(FxPool.Kind.FLAME, tx, ty, tz, 0.35f, 0.3f, 1, 1.0f);
        if (c != null) c.color(1.0f, 0.97f, 0.85f).vel(v.x, v.y, v.z).moving();
        // puff ribbon that widens and fades; 2 puffs per tick fill the gap of fast missiles
        int puffs = lod >= 0.6f ? 2 : 1;
        for (int i = 0; i < puffs; i++) {
            double f = i / (double) puffs;
            FxPool.P p = POOL.add(FxPool.Kind.PUFF, tx - v.x * f, ty - v.y * f, tz - v.z * f, 0.22f,
                    rocket ? 1.1f : 1.6f, (rocket ? 26 : 40) + RAND.nextInt(14), 0.5f);
            if (p == null) return;
            p.color(0.92f, 0.9f, 0.86f).to(0.6f, 0.6f, 0.62f)
                    .vel((RAND.nextDouble() - 0.5) * 0.02, 0.008, (RAND.nextDouble() - 0.5) * 0.02).phys(0.0f, 0.95f);
            p.fadeIn = 0.04f;
        }
    }

    private static void muzzle(Vec3 pos, Vec3 vel, boolean shell, float lod) {
        float k = shell ? 2.2f : 1.0f;
        FxPool.P p = POOL.add(FxPool.Kind.STAR, pos.x, pos.y, pos.z, 0.7f * k, 0.9f * k, 2, 0.95f);
        if (p != null) p.color(1.0f, 0.86f, 0.5f);
        p = POOL.add(FxPool.Kind.GLOW, pos.x, pos.y, pos.z, 0.5f * k, 0.6f * k, 2, 0.8f);
        if (p != null) p.color(1.0f, 0.7f, 0.3f);
        if (RAND.nextFloat() < lod) {
            p = POOL.add(FxPool.Kind.PUFF, pos.x, pos.y, pos.z, 0.15f * k, 0.8f * k, 18 + RAND.nextInt(10), shell ? 0.5f : 0.3f);
            if (p != null) {
                Vec3 d = vel.lengthSqr() > 1.0e-6 ? vel.normalize().scale(0.05 * k) : Vec3.ZERO;
                p.color(0.8f, 0.8f, 0.8f).to(0.55f, 0.55f, 0.55f).vel(d.x, d.y + 0.015, d.z).phys(0.0f, 0.9f);
            }
        }
    }

    private static void impact(ClientLevel level, Round r, Vec3 cam) {
        if (r.pos.distanceToSqr(cam) > 96.0 * 96.0) return;
        Vec3 at = r.pos.add(r.vel.scale(0.5));
        BlockPos bp = BlockPos.containing(at);
        BlockState st = level.getBlockState(bp);
        if (st.isAir()) { // look one tick of travel further
            bp = BlockPos.containing(r.pos.add(r.vel));
            st = level.getBlockState(bp);
        }
        float k = r.shell ? 2.0f : 1.0f;
        if (level.getFluidState(bp).is(FluidTags.WATER)) {
            for (int i = 0; i < 6 * k; i++) {
                level.addParticle(ParticleTypes.SPLASH, at.x, bp.getY() + 1.0, at.z, (RAND.nextDouble() - 0.5) * 0.2, 0.3, (RAND.nextDouble() - 0.5) * 0.2);
            }
            FxPool.P p = POOL.add(FxPool.Kind.PUFF, at.x, bp.getY() + 1.1, at.z, 0.3f * k, 1.0f * k, 16, 0.5f);
            if (p != null) p.color(0.9f, 0.95f, 1.0f).vel(0.0, 0.06, 0.0).phys(0.004f, 0.9f);
            return;
        }
        if (!st.isSolid()) return;
        SoundType sound = st.getSoundType();
        boolean metal = sound == SoundType.METAL || sound == SoundType.ANVIL || sound == SoundType.NETHERITE_BLOCK
                || sound == SoundType.CHAIN || sound == SoundType.COPPER;
        if (metal) {
            for (int i = 0; i < 5 * k; i++) {
                Vec3 d = r.vel.normalize().scale(-0.25).add(RAND.nextGaussian() * 0.15, 0.1 + RAND.nextDouble() * 0.2, RAND.nextGaussian() * 0.15);
                FxPool.P p = POOL.add(FxPool.Kind.SPARK, at.x, at.y, at.z, 0.04f, 0.02f, 6 + RAND.nextInt(6), 1.0f);
                if (p == null) break;
                p.color(1.0f, 0.95f, 0.7f).to(1.0f, 0.5f, 0.1f).vel(d.x, d.y, d.z).phys(0.04f, 0.92f);
            }
        } else {
            BlockParticleOption bits = new BlockParticleOption(ParticleTypes.BLOCK, st);
            for (int i = 0; i < 4 * k; i++) {
                level.addParticle(bits, at.x, at.y + 0.2, at.z, (RAND.nextDouble() - 0.5) * 0.25, 0.15 + RAND.nextDouble() * 0.2, (RAND.nextDouble() - 0.5) * 0.25);
            }
            FxPool.P p = POOL.add(FxPool.Kind.PUFF, at.x, at.y + 0.2, at.z, 0.25f * k, 0.9f * k, 20, 0.5f);
            if (p != null) p.color(0.5f, 0.44f, 0.36f).to(0.4f, 0.37f, 0.32f).vel(0.0, 0.04, 0.0).phys(0.0f, 0.9f);
        }
    }

    private static void flare(Entity e, float lod) {
        Vec3 v = e.getDeltaMovement();
        double x = e.getX(), y = e.getY() + e.getBbHeight() * 0.5, z = e.getZ();
        float flick = 0.8f + RAND.nextFloat() * 0.2f;
        FxPool.P g = POOL.add(FxPool.Kind.GLOW, x, y, z, 1.5f * flick, 1.5f * flick, 1, 1.0f);
        if (g != null) g.color(1.0f, 1.0f, 0.95f).vel(v.x, v.y, v.z).moving();
        FxPool.P s = POOL.add(FxPool.Kind.STAR, x, y, z, 2.0f * flick, 2.0f * flick, 1, 0.5f);
        if (s != null) s.color(1.0f, 0.95f, 0.85f).vel(v.x, v.y, v.z).moving();
        if (RAND.nextFloat() < lod) {   // drooping smoke arc (the flare falls, its smoke sags behind it)
            FxPool.P p = POOL.add(FxPool.Kind.PUFF, x, y, z, 0.35f, 2.0f, 60 + RAND.nextInt(25), 0.55f);
            if (p != null) {
                p.color(0.95f, 0.95f, 0.95f).to(0.72f, 0.72f, 0.74f).vel(0.0, -0.004, 0.0).phys(0.0015f, 0.96f);
                p.fadeIn = 0.03f;
            }
        }
        if (RAND.nextFloat() < 0.35f * lod) { // chaff glints
            FxPool.P c = POOL.add(FxPool.Kind.GLOW, x + RAND.nextGaussian() * 1.5, y + RAND.nextGaussian() * 1.0, z + RAND.nextGaussian() * 1.5,
                    0.14f, 0.1f, 3, 0.9f);
            if (c != null) c.color(0.85f, 0.9f, 1.0f);
        }
    }

    private static void damage(VehicleEntity v, float lod) {
        float hp = v.getHealth();
        if (hp >= 0.3f || RAND.nextFloat() > lod) return;
        Vec3 m = v.getDeltaMovement();
        double x = v.getX(), y = v.getY() + v.getBbHeight() * 0.6, z = v.getZ();
        float heavy = 1.0f - Mth.clamp(hp / 0.3f, 0.0f, 1.0f);
        FxPool.P p = POOL.add(FxPool.Kind.PUFF, x, y, z, 0.6f, 2.4f + 1.4f * heavy, 50 + RAND.nextInt(30), 0.55f + 0.25f * heavy);
        if (p != null) {
            p.color(0.3f, 0.29f, 0.28f).to(0.08f, 0.08f, 0.09f).vel(m.x * 0.2, 0.05, m.z * 0.2).phys(0.0f, 0.97f);
            p.fadeIn = 0.05f;
        }
        if (hp < 0.15f || hp <= 0.0f) { // engine fire, wreck fire
            FxPool.P f = POOL.add(FxPool.Kind.FLAME, x + RAND.nextGaussian() * 0.3, y, z + RAND.nextGaussian() * 0.3,
                    0.5f + 0.4f * heavy, 0.25f, 6 + RAND.nextInt(5), 0.9f);
            if (f != null) f.color(1.0f, 0.8f, 0.35f).to(0.9f, 0.25f, 0.05f).vel(m.x, m.y + 0.06, m.z).phys(-0.004f, 0.95f);
        }
    }

    // ---------------------------------------------------------------- render + shake

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || POOL.size() == 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = event.getPartialTick();
        DRAW.begin(event.getCamera(), mc.level.getSkyDarken(pt));
        POOL.render(DRAW, mc.isPaused() ? 0.0f : pt);
        DRAW.flush(mc.renderBuffers().bufferSource(), event.getPoseStack().last().pose(), mc.gameRenderer.getDepthFar());
    }

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (SHAKES.isEmpty() || !SkyClientConfig.screenShake()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = event.getCamera().getPosition();
        double now = mc.level.getGameTime() + event.getPartialTick();
        float amp = 0.0f, seed = 0.0f;
        for (Shake s : SHAKES) {
            double dist = cam.distanceTo(new Vec3(s.x, s.y, s.z));
            float sq = (float) Math.sqrt(s.power);
            double reach = 24.0 + 16.0 * sq;
            if (dist > reach) continue;
            double t = now - s.start - dist / 40.0;   // the blast front arrives at about 40 b/t
            if (t < 0.0) continue;
            amp += Math.min(2.8f, 0.3f * sq) * (float) (1.0 - dist / reach) * (float) Math.exp(-t / 7.0);
            seed += s.start;
        }
        if (amp < 0.01f) return;
        float tt = (float) now;
        event.setYaw(event.getYaw() + amp * 0.6f * (Mth.sin(tt * 1.9f + seed) + 0.5f * Mth.sin(tt * 4.3f)));
        event.setPitch(event.getPitch() + amp * 0.6f * (Mth.sin(tt * 2.3f + seed * 0.5f) + 0.5f * Mth.sin(tt * 5.1f)));
        event.setRoll(event.getRoll() + amp * 0.35f * Mth.sin(tt * 3.7f + seed));
    }

    private SkyFx() {}
}
