package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.config.SkyConfig;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Clearable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.level.BlockEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * Server rules shared by every bomb effect, the same as the orbital strike's (docs/INTEGRATION-TODO.md):
 * <ul>
 * <li>the owner is an online player, resolved from his UUID; no owner = fail closed (no block edit, no damage);</li>
 * <li>one explosion-start veto per bomb ({@link ForgeEventFactory#onExplosionStart}), then every damage pass goes through
 * the Detonate hook so protection mods can drop protected entities;</li>
 * <li>every block edit posts a {@link BlockEvent.BreakEvent} with the owner's fake player (claims), after the world
 * border and {@code mayInteract} checks; containers are cleared first (no drops, no dupes);</li>
 * <li>PvP: a player is only hurt (or pulled, frozen, EMP'd...) when the owner may harm him; the owner himself is at his
 * own risk; creative / spectator players are skipped as vanilla does.</li>
 * </ul>
 */
final class BombRules {
    /** Block flags inside a crater (their neighbours vanish too), and on its rim (fluids flow, sand falls). */
    static final int INNER_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    static final int RIM_FLAGS = Block.UPDATE_ALL;

    /** Bombs break blocks only when both the general explosion setting and the effect's own allow it. */
    static boolean blocksAllowed() {
        return SkyConfig.EXPLOSIONS_BREAK_BLOCKS.get();
    }

    /** Entities a bomb may affect: alive, not items / XP / our own effect entities, no creative or spectator player. */
    static boolean isTarget(Entity e) {
        return e.isAlive() && !(e instanceof ItemEntity) && !(e instanceof ExperienceOrb) && !(e instanceof BombEffectEntity)
                && !(e instanceof HeavyBombEntity) && !(e instanceof FallingBlockEntity) && !(e instanceof LightningBolt)
                && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(e);
    }

    /** Distance from {@code p} to the box (0 inside). */
    static double distToBox(Vec3 p, AABB b) {
        double dx = Math.max(Math.max(b.minX - p.x, 0), p.x - b.maxX);
        double dy = Math.max(Math.max(b.minY - p.y, 0), p.y - b.maxY);
        double dz = Math.max(Math.max(b.minZ - p.z, 0), p.z - b.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Targets within {@code radius} of {@code c} (box distance) passing {@code filter}, after the Detonate hook removed
     * the protected ones. Empty when nothing is left.
     */
    static List<Entity> targets(ServerLevel level, BombEffectEntity fx, Explosion blast, Vec3 c, double radius, Predicate<Entity> filter) {
        List<Entity> list = level.getEntities(fx, new AABB(c, c).inflate(radius),
                e -> isTarget(e) && distToBox(c, e.getBoundingBox()) <= radius && filter.test(e));
        if (!list.isEmpty()) ForgeEventFactory.onExplosionDetonate(level, blast, list, radius * 2.0);
        return list;
    }

    /** True if the owner may affect this entity at all (PvP for players and for vehicles carrying players). */
    static boolean mayAffect(ServerPlayer owner, Entity target) {
        if (target instanceof Player player) return player == owner || owner.canHarmPlayer(player);
        if (target instanceof VehicleEntity) {
            for (Entity passenger : target.getIndirectPassengers()) {
                if (passenger instanceof Player p && p != owner && !owner.canHarmPlayer(p)) return false;
            }
        }
        return true;
    }

    /** Kind of damage (armour, death messages): blast, fire, frost or lightning. */
    enum Kind {
        BLAST(null), FIRE(DamageTypes.IN_FIRE), FREEZE(DamageTypes.FREEZE), LIGHTNING(DamageTypes.LIGHTNING_BOLT);

        @Nullable private final ResourceKey<DamageType> type;

        Kind(@Nullable ResourceKey<DamageType> type) {
            this.type = type;
        }
    }

    /**
     * Damage source for {@code target}, or null to spare it (PvP). The owner hurting himself gets no player causer
     * (vanilla's PvP check would otherwise refuse it); IA deletes a vehicle hurt by a creative player, so a creative
     * owner is not the causer of vehicle damage.
     */
    @Nullable
    static DamageSource source(ServerLevel level, Kind kind, BombEffectEntity fx, Entity target, ServerPlayer owner) {
        if (!mayAffect(owner, target)) return null;
        Entity causer = owner;
        if (target == owner || target instanceof VehicleEntity && owner.getAbilities().instabuild) causer = null;
        if (kind.type == null) return level.damageSources().explosion(fx, causer);
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(kind.type), fx, causer);
    }

    /** Hurts with a fresh hit (pulses faster than the 10-tick hurt cooldown still land). False when spared or immune. */
    static boolean hurt(ServerLevel level, Kind kind, BombEffectEntity fx, Entity target, ServerPlayer owner, float amount) {
        DamageSource source = source(level, kind, fx, target, owner);
        if (source == null) return false;
        target.invulnerableTime = 0;
        return target.hurt(source, amount);
    }

    /** Adds velocity (synced to players and to the pilots of the vehicles it moves). */
    static void push(Entity e, Vec3 velocity) {
        e.setDeltaMovement(e.getDeltaMovement().add(velocity));
        e.hurtMarked = true;
    }

    /** Fake player of the owner, for the per-block protection events (get it once per tick, not per block). */
    static FakePlayer fake(ServerLevel level, ServerPlayer owner) {
        return FakePlayerFactory.get(level, owner.getGameProfile());
    }

    /** May the owner change this block? Loaded, inside the border, mayInteract, and no claim veto. */
    static boolean mayEdit(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer owner, FakePlayer fake) {
        if (!level.isLoaded(pos)) return false; // also false outside the build height; never force-loads chunks
        if (!level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(owner, pos)) return false;
        return !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos.immutable(), state, fake));
    }

    /** Breakable by a bomb: not air, not unbreakable (bedrock, barriers, end portals...). */
    static boolean breakable(ServerLevel level, BlockPos pos, BlockState state) {
        return !state.isAir() && state.getDestroySpeed(level, pos) >= 0;
    }

    /** Explosion resistance from which a block withstands every bomb but the nuke, as it withstands vanilla blasts. */
    static final float BLAST_PROOF = 1200.0f;

    /** Obsidian, crying obsidian, netherite, ancient debris, reinforced deepslate, anvils...: no crater removes it. */
    static boolean blastProof(BlockState state) {
        return state.getBlock().getExplosionResistance() >= BLAST_PROOF;
    }

    /** Removes a block without drops (containers emptied first: no item dupes). */
    static void remove(ServerLevel level, BlockPos pos, BlockState state, int flags) {
        if (state.hasBlockEntity()) Clearable.tryClear(level.getBlockEntity(pos));
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), flags);
    }

    private BombRules() {}
}
