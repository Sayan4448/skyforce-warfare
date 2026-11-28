package com.craftostudio.skyforce.bombs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Tesla bomb: an electric storm over the area for 5 s. Lightning strikes every 4 to 8 ticks, half of them on a creature
 * the owner may harm. Bolts are vanilla visual-only lightning (no vanilla damage, fire or mob conversion), kept off
 * lightning rods and copper ({@link #boltSpot}); the damage, the burn and the odd fire block are applied here with the
 * bomb rules.
 */
final class TeslaBehavior extends BombBehavior {
    static final int STORM_START = 8, STORM_END = 108;
    private static final double STRIKE_RADIUS = 3.5;

    private int nextStrike = STORM_START;

    TeslaBehavior(BombEffectEntity fx) {
        super(fx);
    }

    @Override
    void tick(ServerLevel level, @Nullable ServerPlayer owner, int age) {
        Vec3 c = center();
        if (age == 0) fx.sound(level, c, SoundEvents.LIGHTNING_BOLT_THUNDER, 6.0f, 1.2f, 320.0);
        Explosion blast = fx.armed(level, owner);
        if (blast == null || owner == null) return;
        if (age >= STORM_START && age < STORM_END && age >= nextStrike) {
            RandomSource random = level.getRandom();
            nextStrike = age + 4 + random.nextInt(5);
            strike(level, blast, owner, c, random);
        }
    }

    private void strike(ServerLevel level, Explosion blast, ServerPlayer owner, Vec3 c, RandomSource random) {
        float r = radius();
        Vec3 point = null;
        if (random.nextBoolean()) {
            List<Entity> living = BombRules.targets(level, fx, blast, c, r, e -> e instanceof LivingEntity && BombRules.mayAffect(owner, e));
            if (!living.isEmpty()) point = living.get(random.nextInt(living.size())).position();
        }
        if (point == null) {
            double a = random.nextDouble() * Math.PI * 2.0, d = Math.sqrt(random.nextDouble()) * r;
            int x = Mth.floor(c.x + Math.cos(a) * d), z = Mth.floor(c.z + Math.sin(a) * d);
            double y = level.hasChunk(x >> 4, z >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) : c.y;
            if (Math.abs(y - c.y) > r) y = c.y;
            point = new Vec3(x + 0.5, y, z + 0.5);
        }
        Vec3 spot = boltSpot(level, point);
        LightningBolt bolt = spot == null ? null : EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(spot.x, spot.y, spot.z);
            bolt.setVisualOnly(true);
            bolt.setCause(owner);
            level.addFreshEntity(bolt);
        }
        for (Entity e : BombRules.targets(level, fx, blast, point, STRIKE_RADIUS, e -> true)) {
            if (BombRules.hurt(level, BombRules.Kind.LIGHTNING, fx, e, owner, 9.0f)) e.setSecondsOnFire(4);
        }
        if (BombRules.blocksAllowed() && random.nextFloat() < 0.25f) {
            BlockPos pos = BlockPos.containing(point);
            if (level.isLoaded(pos)) {
                BlockState state = level.getBlockState(pos);
                if (state.isAir() && BaseFireBlock.canBePlacedAt(level, pos, Direction.UP)
                        && BombRules.mayEdit(level, pos, state, owner, BombRules.fake(level, owner))) {
                    level.setBlock(pos, BaseFireBlock.getState(level, pos), BombRules.RIM_FLAGS);
                }
            }
        }
    }

    /**
     * Where a bolt may land without touching the world. Vanilla lightning, even visual-only, still powers the
     * lightning rod it strikes and resets the oxidation of the copper it hits (LightningBolt.tick calls
     * powerLightningRod and clearCopperOnLightningStrike without a visualOnly check), with no claim or config check.
     * So the bolt is raised just above such a block (the strike block is the one under the bolt's feet); null when no
     * clear spot is found within a few blocks (the strike's damage still applies, without the bolt).
     */
    @Nullable
    private static Vec3 boltSpot(ServerLevel level, Vec3 point) {
        Vec3 p = point;
        for (int k = 0; k < 4; k++) {
            BlockPos strike = BlockPos.containing(p.x, p.y - 1.0E-6, p.z); // = LightningBolt.getStrikePosition()
            if (!level.isLoaded(strike)) return null;
            BlockState state = level.getBlockState(strike);
            if (!state.is(Blocks.LIGHTNING_ROD) && !(state.getBlock() instanceof WeatheringCopper)) return p;
            p = new Vec3(p.x, strike.getY() + 1.001, p.z);
        }
        return null;
    }

    @Override
    boolean finished(int age) {
        return age >= STORM_END + 10;
    }
}
