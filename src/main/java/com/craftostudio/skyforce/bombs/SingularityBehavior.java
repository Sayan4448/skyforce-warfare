package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Singularity: a black hole 3 blocks above the impact pulls creatures (and unmanned vehicles) toward it for 5 s and
 * crushes those that reach it; loose blocks (dirt, sand, leaves, plants... no containers) are torn from the ground and
 * swallowed. Then it implodes: a blast around the core and a small crater. Torn blocks are display-only falling blocks
 * that never land nor drop (no item dupes, nothing placed elsewhere).
 */
final class SingularityBehavior extends BombBehavior {
    static final int PULL_TICKS = 100;
    static final double CORE_HEIGHT = 3.0;
    private static final int MAX_DEBRIS = 48;
    private static final double DEBRIS_RADIUS = 10.0;
    private static final float LOOSE_HARDNESS = 2.0f;

    private final List<FallingBlockEntity> debris = new ArrayList<>();
    @Nullable private Crater crater;

    SingularityBehavior(BombEffectEntity fx) {
        super(fx);
    }

    private Vec3 core() {
        return center().add(0.0, CORE_HEIGHT, 0.0);
    }

    @Override
    void tick(ServerLevel level, @Nullable ServerPlayer owner, int age) {
        Vec3 core = core();
        if (age == 0) {
            fx.sound(level, core, SkySounds.SINGULARITY_HUM.get(), 6.0f, 1.0f, 300.0);
            fx.sound(level, core, SoundEvents.WARDEN_SONIC_CHARGE, 4.0f, 0.5f, 0.0);
        } else if (age < PULL_TICKS && age % 35 == 0) {
            fx.sound(level, core, SkySounds.SINGULARITY_HUM.get(), 6.0f, 1.0f + age * 0.004f, 0.0);
        }
        Explosion blast = fx.armed(level, owner);
        if (blast == null || owner == null) {
            clearDebris();
            return;
        }
        if (age < PULL_TICKS) {
            pull(level, blast, owner, core, age);
            if (BombRules.blocksAllowed() && age % 2 == 0 && age < PULL_TICKS - 10) tear(level, owner, core);
            steerDebris(core);
        } else if (age == PULL_TICKS) {
            implode(level, blast, owner, core);
        }
        if (crater != null) crater.step(level, fx, owner, (age - PULL_TICKS + 1) * 2.0f, BombRules.blocksAllowed());
    }

    /** Accelerates targets toward the core; crushes those touching it. */
    private void pull(ServerLevel level, Explosion blast, ServerPlayer owner, Vec3 core, int age) {
        float r = radius();
        boolean crush = age % 10 == 0;
        for (Entity e : BombRules.targets(level, fx, blast, core, r, e -> !(e instanceof VehicleEntity v) || !carriesPlayer(v))) {
            if (!BombRules.mayAffect(owner, e) || e.isPassenger()) continue;
            Vec3 to = core.subtract(e.getBoundingBox().getCenter());
            double d = Math.max(0.5, to.length());
            double accel = 0.05 + 0.3 * Mth.square(Math.max(0.0, 1.0 - d / r));
            Vec3 v = e.getDeltaMovement().scale(0.9).add(to.scale(accel / d));
            if (v.length() > 1.4) v = v.normalize().scale(1.4);
            e.setDeltaMovement(v);
            e.hurtMarked = true;
            e.fallDistance = 0.0f;
            if (crush && d < 2.5) BombRules.hurt(level, BombRules.Kind.BLAST, fx, e, owner, 4.0f);
        }
    }

    private static boolean carriesPlayer(VehicleEntity v) {
        for (Entity passenger : v.getIndirectPassengers()) {
            if (passenger instanceof Player) return true;
        }
        return false;
    }

    /** Tears up to 3 loose blocks from the surface around the core. */
    private void tear(ServerLevel level, ServerPlayer owner, Vec3 core) {
        if (debris.size() >= MAX_DEBRIS) return;
        RandomSource random = level.getRandom();
        FakePlayer fake = BombRules.fake(level, owner);
        for (int i = 0; i < 3 && debris.size() < MAX_DEBRIS && BlockBudget.take(8); i++) {
            double a = random.nextDouble() * Math.PI * 2.0, dist = 2.0 + random.nextDouble() * (DEBRIS_RADIUS - 2.0);
            int x = Mth.floor(core.x + Math.cos(a) * dist), z = Mth.floor(core.z + Math.sin(a) * dist);
            if (!level.hasChunk(x >> 4, z >> 4)) continue; // getHeight would load it
            BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
            if (Math.abs(pos.getY() - core.y) > DEBRIS_RADIUS) continue;
            BlockState state = level.getBlockState(pos);
            if (!isLoose(level, pos, state) || !BombRules.mayEdit(level, pos, state, owner, fake)) continue;
            FallingBlockEntity block = FallingBlockEntity.fall(level, pos, state);
            block.disableDrop();    // lands nowhere: vanishes on contact
            block.dropItem = false; // and never drops an item on timeout
            block.setNoGravity(true);
            block.setDeltaMovement(0.0, 0.3, 0.0);
            block.hasImpulse = true;
            debris.add(block);
        }
    }

    /** Dirt, sand, gravel, leaves, plants, wood... soft blocks with no block entity and no fluid. */
    private static boolean isLoose(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()) return false;
        float hardness = state.getDestroySpeed(level, pos);
        return hardness >= 0.0f && hardness <= LOOSE_HARDNESS;
    }

    /** Debris spiral into the core and are swallowed there. */
    private void steerDebris(Vec3 core) {
        Iterator<FallingBlockEntity> it = debris.iterator();
        while (it.hasNext()) {
            FallingBlockEntity block = it.next();
            if (block.isRemoved()) {
                it.remove();
                continue;
            }
            Vec3 to = core.subtract(block.position());
            double d = to.length();
            if (d < 1.6) {
                block.discard();
                it.remove();
                continue;
            }
            Vec3 tangent = new Vec3(-to.z, 0.0, to.x).normalize().scale(0.25);
            Vec3 v = to.scale(Math.min(1.2, 0.2 + 3.0 / d) / d).add(tangent).scale(0.6).add(block.getDeltaMovement().scale(0.4));
            block.setDeltaMovement(v);
            block.hasImpulse = true; // synced every tick (falling blocks only update every 20 ticks)
        }
    }

    private void clearDebris() {
        for (FallingBlockEntity block : debris) block.discard();
        debris.clear();
    }

    private void implode(ServerLevel level, Explosion blast, ServerPlayer owner, Vec3 core) {
        clearDebris();
        fx.sound(level, core, SoundEvents.WARDEN_SONIC_BOOM, 6.0f, 0.6f, 0.0);
        fx.sound(level, core, SkySounds.BIG_EXPLOSION.get(), 8.0f, 0.7f, 320.0);
        fx.startPhase(level, core);
        double reach = 12.0;
        for (Entity e : BombRules.targets(level, fx, blast, core, reach, e -> true)) {
            double d = BombRules.distToBox(core, e.getBoundingBox());
            if (d < 9.0) BombRules.hurt(level, BombRules.Kind.BLAST, fx, e, owner, 8.0f + 30.0f * (float) (1.0 - d / 9.0));
            if (BombRules.mayAffect(owner, e)) BombRules.push(e, away(core, e).scale(2.2 * (1.0 - d / reach)).add(0.0, 0.4, 0.0));
        }
        crater = new Crater(centerPos(), SkyConfig.scaled(6.0f), 1.0);
    }

    @Override
    boolean finished(int age) {
        return age > PULL_TICKS + 10 && (crater == null || crater.done());
    }

    @Override
    void save(CompoundTag tag) {
        if (crater != null) crater.save(tag, "Crater");
    }

    @Override
    void load(CompoundTag tag) {
        if (tag.contains("Crater")) {
            crater = new Crater(centerPos(), SkyConfig.scaled(6.0f), 1.0);
            crater.load(tag, "Crater");
        }
    }
}
