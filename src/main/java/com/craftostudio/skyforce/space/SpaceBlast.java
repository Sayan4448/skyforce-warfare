package com.craftostudio.skyforce.space;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.BlockBudget;
import com.craftostudio.skyforce.bombs.EllipsoidCursor;
import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.util.FarEffects;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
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
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Server: the impact of a space weapon. One call to {@link #start} does the whole thing, spread over the next ticks:
 * <ol>
 * <li>impact effects at once: sound (near, plus a fixed-range copy for players up to {@link #FAR_RANGE}), particles (near,
 * plus forced far copies) and the shared far visual ({@link SpaceVisualMessage#BLAST}: flash, shock ring, glow, shake)
 * for every player within {@link #FAR_RANGE};</li>
 * <li>one protection veto for the whole blast ({@code ForgeEventFactory.onExplosionStart}); vetoed, or no online owner =
 * disarmed: nothing is hurt or broken (fail closed, docs/INTEGRATION-TODO.md);</li>
 * <li>a damage wave growing to {@code reach x radius} over {@code grow} ticks: every target is hit once when the front
 * reaches it, after the Detonate hook removed protected entities; PvP gate ({@link #mayAffect}), the owner is at his own
 * risk, creative / spectator players are skipped; damage and knockback fall off with distance;</li>
 * <li>a spherical (or flattened, {@code squash}) crater carved shell by shell behind the front within the shared
 * per-tick {@link BlockBudget}, each block checked (loaded, world border, {@code mayInteract}, a BreakEvent with the
 * owner's fake player), no drops, containers emptied; blast-proof blocks stay unless {@link Spec#nuclear()};
 * optional fire on the floor and debris (falling blocks) thrown from the rim.</li>
 * </ol>
 * Radius and damage scale with the power level (1-5) and {@code SkyConfig.EXPLOSION_SCALE} ({@link #radius},
 * {@link #damage}). Running blasts are saved with the level and resume after a restart; they pause while their centre
 * is outside the entity simulation distance. Static helpers ({@link #veto}, {@link #targets}, {@link #hurt},
 * {@link #mayEdit}...) give the same rules to continuous effects (black hole pull, mothership beam).
 */
public final class SpaceBlast {
    /** Damage type (armour, death messages). */
    public enum Kind {
        BLAST(null), FIRE(DamageTypes.IN_FIRE), LIGHTNING(DamageTypes.LIGHTNING_BOLT);

        @Nullable private final ResourceKey<DamageType> type;

        Kind(@Nullable ResourceKey<DamageType> type) {
            this.type = type;
        }

        static Kind byOrdinal(int i) {
            Kind[] all = values();
            return i >= 0 && i < all.length ? all[i] : BLAST;
        }
    }

    /** Colour of the shared blast visual ({@link SpaceVisualMessage#data()} of a BLAST visual). */
    public static final int STYLE_FIRE = 0, STYLE_PLASMA = 1, STYLE_ALIEN = 2, STYLE_VOID = 3, STYLE_ROCK = 4;

    public static final double FAR_RANGE = 512.0;
    public static final float MIN_RADIUS = 3.0f, MAX_RADIUS = 160.0f;
    /** Block flags inside a crater (their neighbours vanish too), and on its rim (fluids flow, sand falls). */
    public static final int INNER_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    public static final int RIM_FLAGS = Block.UPDATE_ALL;
    /** Explosion resistance from which a block withstands every blast but a {@link Spec#nuclear()} one. */
    public static final float BLAST_PROOF = 1200.0f;
    private static final double NEAR_PARTICLES = 32.0;

    // ---- scaling -----------------------------------------------------------------------------------

    /**
     * Radius of a weapon whose power-5 radius is {@code radiusAtMaxPower} at power {@code power}: x power / 5 (at least
     * {@link #MIN_RADIUS}), times {@code SkyConfig.EXPLOSION_SCALE}, capped at {@link #MAX_RADIUS}. Use it for visuals too.
     */
    public static float radius(float radiusAtMaxPower, int power) {
        int p = SpaceRemoteItem.clampPower(power);
        float r = Math.max(MIN_RADIUS, radiusAtMaxPower * p / (float) SpaceRemoteItem.MAX_POWER);
        return Mth.clamp(SkyConfig.scaled(r), 1.0f, MAX_RADIUS);
    }

    /** Damage at the centre at power {@code power}: 20 % of the power-5 value at power 1, 100 % at power 5. */
    public static float damage(float damageAtMaxPower, int power) {
        int p = SpaceRemoteItem.clampPower(power);
        return damageAtMaxPower * (0.2f + 0.8f * (p - 1) / 4.0f);
    }

    // ---- spec ------------------------------------------------------------------------------------

    /** Starts a spec for a weapon whose radius at power 5 (before EXPLOSION_SCALE) is {@code radiusAtMaxPower}. */
    public static Spec spec(float radiusAtMaxPower) {
        return new Spec(radiusAtMaxPower);
    }

    /** What a blast does. Every setter returns the spec (chain them); defaults in brackets. */
    public static final class Spec {
        float radiusAtMax;
        float reach = 1.3f;
        float damageAtMax = 60.0f;
        float knockback = 1.5f;
        float squash = 1.0f;
        int grow = -1;
        boolean breakBlocks = true;
        boolean nuclear;
        float fireChance;
        int debris;
        Kind kind = Kind.BLAST;
        int style = STYLE_FIRE;
        @Nullable SoundEvent sound;
        float volume = 8.0f, pitch = 0.9f, farVolume = 2.0f;

        private Spec(float radiusAtMax) {
            this.radiusAtMax = Math.max(1.0f, radiusAtMax);
        }

        /** Damage reaches {@code reach} x the crater radius [1.3]. */
        public Spec reach(float reach) {
            this.reach = Math.max(0.1f, reach);
            return this;
        }

        /** Damage at the centre at power 5 [60], linear falloff to 10 % at the edge of the reach. */
        public Spec damage(float damageAtMax) {
            this.damageAtMax = Math.max(0.0f, damageAtMax);
            return this;
        }

        /** Push away from the centre, in blocks/tick at the centre [1.5]; 0 = none. */
        public Spec knockback(float knockback) {
            this.knockback = Math.max(0.0f, knockback);
            return this;
        }

        /** Horizontal / vertical crater radius ratio [1 = ball; 2 = half as deep]. */
        public Spec squash(float squash) {
            this.squash = Math.max(1.0f, squash);
            return this;
        }

        /** Ticks for the front to reach full size [-1 = radius / 2, 4 to 40]. */
        public Spec grow(int ticks) {
            this.grow = ticks;
            return this;
        }

        /** No crater (damage only). */
        public Spec noBlocks() {
            this.breakBlocks = false;
            return this;
        }

        /** Blast-proof blocks (obsidian, reinforced deepslate...) go too; unbreakable ones (bedrock) never do. */
        public Spec nuclear() {
            this.nuclear = true;
            return this;
        }

        /** Chance (0-1) for each crater floor block to catch fire; also sets hit creatures on fire [0]. */
        public Spec fire(float chance) {
            this.fireChance = Mth.clamp(chance, 0.0f, 1.0f);
            return this;
        }

        /**
         * Up to {@code max} surface blocks of the crater rim thrown as falling blocks [0]. They land as blocks (no drops)
         * near the crater; only blocks the owner could break are thrown.
         */
        public Spec debris(int max) {
            this.debris = Math.max(0, Math.min(256, max));
            return this;
        }

        public Spec kind(Kind kind) {
            this.kind = kind;
            return this;
        }

        /** Colour of the shared far visual: {@link #STYLE_FIRE} (default), PLASMA, ALIEN, VOID, ROCK. */
        public Spec style(int style) {
            this.style = style;
            return this;
        }

        /**
         * Impact sound [big_explosion]: near at {@code volume}, plus a fixed-range copy for players up to FAR_RANGE at
         * {@code farVolume} (it fades over farVolume x the sounds.json attenuation_distance: use the V5 sounds).
         */
        public Spec sound(SoundEvent sound, float volume, float pitch, float farVolume) {
            this.sound = sound;
            this.volume = volume;
            this.pitch = pitch;
            this.farVolume = farVolume;
            return this;
        }
    }

    // ---- start -------------------------------------------------------------------------------------

    /**
     * Server: blows up at {@code center} now and keeps carving over the next ticks.
     * @param owner  the user (null = cosmetic only)
     * @param direct the weapon entity (damage source, explosion source for protection mods; may be removed right after),
     *               or null (the owner is then the explosion source)
     * @param power  1-5
     */
    public static SpaceBlast start(ServerLevel level, Vec3 center, @Nullable ServerPlayer owner, @Nullable Entity direct,
                                   int power, Spec spec) {
        SpaceBlast blast = new SpaceBlast(center, owner == null ? null : owner.getUUID(), power, spec, level.random.nextInt());
        blast.direct = direct;
        blast.impactEffects(level, spec);
        if (!blast.tick(level)) Jobs.get(level).add(blast);
        return blast;
    }

    // ---- state ---------------------------------------------------------------------------------

    private final int key;
    private final Vec3 center;
    private final BlockPos centerPos;
    @Nullable private final UUID ownerId;
    private final int power;
    private final float radius, reach, damage, knockback, squash, fireChance;
    private final int grow;
    private final boolean breakBlocks, nuclear;
    private final Kind kind;
    private final int style;
    private int debrisLeft;
    private int age;
    private final int shells;
    private final long r2;
    private final double k2;
    private final EllipsoidCursor cursor;
    private boolean craterDone, disarmed;
    /** Not saved: the veto is asked again after a reload; the weapon entity is gone by then. */
    @Nullable private Explosion explosion;
    @Nullable private Entity direct;
    private final Set<UUID> hit = new HashSet<>();

    private SpaceBlast(Vec3 center, @Nullable UUID ownerId, int power, Spec spec, int key) {
        this(key, center, ownerId, SpaceRemoteItem.clampPower(power), radius(spec.radiusAtMax, power), spec.reach,
                damage(spec.damageAtMax, power), spec.knockback, spec.squash, spec.fireChance,
                spec.grow >= 0 ? spec.grow : -1, spec.breakBlocks, spec.nuclear, spec.kind, spec.style, spec.debris);
    }

    private SpaceBlast(int key, Vec3 center, @Nullable UUID ownerId, int power, float radius, float reach, float damage,
                       float knockback, float squash, float fireChance, int grow, boolean breakBlocks, boolean nuclear,
                       Kind kind, int style, int debris) {
        this.key = key;
        this.center = center;
        this.centerPos = BlockPos.containing(center);
        this.ownerId = ownerId;
        this.power = power;
        this.radius = radius;
        this.reach = reach;
        this.damage = damage;
        this.knockback = knockback;
        this.squash = squash;
        this.fireChance = fireChance;
        this.grow = grow >= 0 ? grow : Mth.clamp(Math.round(radius / 2.0f), 4, 40);
        this.breakBlocks = breakBlocks;
        this.nuclear = nuclear;
        this.kind = kind;
        this.style = style;
        this.debrisLeft = debris;
        this.shells = Math.max(1, (int) Math.ceil(radius));
        this.r2 = (long) shells * shells;
        this.k2 = (double) squash * squash;
        this.cursor = new EllipsoidCursor(squash);
        this.craterDone = !breakBlocks;
    }

    /** Crater radius in blocks (power and EXPLOSION_SCALE included). */
    public float radius() {
        return radius;
    }

    public Vec3 center() {
        return center;
    }

    public int power() {
        return power;
    }

    /** False once vetoed by a protection mod or left without an online owner: nothing more is hurt or broken. */
    public boolean armed() {
        return !disarmed;
    }

    /** Key of its {@link SpaceVisualMessage#BLAST} visual. */
    public int visualKey() {
        return key;
    }

    // ---- tick ----------------------------------------------------------------------------------

    /** One server tick (age 0 = the impact tick); true when finished. */
    private boolean tick(ServerLevel level) {
        ServerPlayer owner = owner(level);
        Explosion blast = armed(level, owner);
        float p = Mth.clamp((age + 1) / (float) Math.max(1, grow), 0.0f, 1.0f);
        float ease = 1.0f - (1.0f - p) * (1.0f - p) * (1.0f - p);
        if (blast != null && owner != null) {
            if (age <= grow) wave(level, blast, owner, reach * radius * ease);
            carve(level, owner, radius * ease);
        } else {
            craterDone = true;
        }
        age++;
        return age > grow + 1 && craterDone;
    }

    @Nullable
    private ServerPlayer owner(ServerLevel level) {
        return ownerId == null ? null : level.getServer().getPlayerList().getPlayer(ownerId);
    }

    /** The blast's explosion once protection mods accepted it, else null (and disarmed for good). */
    @Nullable
    private Explosion armed(ServerLevel level, @Nullable ServerPlayer owner) {
        if (disarmed) return null;
        if (owner == null) return disarm();
        if (explosion == null) {
            Entity source = direct != null && !direct.isRemoved() ? direct : owner;
            explosion = veto(level, source, center, radius, breakBlocks && SkyConfig.spaceBreaksBlocks(), fireChance > 0);
            if (explosion == null) return disarm();
        }
        return explosion;
    }

    @Nullable
    private Explosion disarm() {
        disarmed = true;
        craterDone = true;
        explosion = null;
        return null;
    }

    /** Hits every target once as the front passes it. */
    private void wave(ServerLevel level, Explosion blast, ServerPlayer owner, double front) {
        if (front <= 0.0) return;
        List<Entity> list = targets(level, blast, center, front, e -> !hit.contains(e.getUUID()));
        double reachRadius = Math.max(1.0, reach * radius);
        for (Entity e : list) {
            hit.add(e.getUUID());
            if (!mayAffect(owner, e)) continue;
            double d = distToBox(center, e.getBoundingBox());
            float f = (float) Math.max(0.1, 1.0 - d / reachRadius);
            // damage refused (spared, immune, vetoed): no fire or knockback either
            if (damage > 0.0f && !hurt(level, kind, direct, e, owner, damage * f)) continue;
            if (fireChance > 0.0f || kind == Kind.FIRE) e.setSecondsOnFire(3 + power);
            if (knockback > 0.0f) push(e, away(center, e).scale(knockback * f).add(0.0, 0.3 * knockback * f, 0.0));
        }
    }

    /** True if this offset is inside the crater. */
    private boolean inside(int dx, int dy, int dz) {
        return (long) dx * dx + (long) dz * dz + k2 * dy * dy < r2;
    }

    /** True if one of the 6 neighbours of this offset is outside the crater (it needs neighbour and shape updates). */
    private boolean rim(int dx, int dy, int dz) {
        return !inside(dx + (dx >= 0 ? 1 : -1), dy, dz) || !inside(dx, dy, dz + (dz >= 0 ? 1 : -1))
                || !inside(dx, dy + (dy >= 0 ? 1 : -1), dz);
    }

    /** Carves the shells inside {@code front} within the shared budget. */
    private void carve(ServerLevel level, ServerPlayer owner, float front) {
        if (craterDone) return;
        if (!breakBlocks || !SkyConfig.spaceBreaksBlocks()) {
            craterDone = true;
            return;
        }
        int maxShell = Math.min(shells, (int) Math.ceil(front));
        int budget = BlockBudget.left();
        if (maxShell <= 0 || budget <= 0) return;
        FakePlayer fake = fake(level, owner); // once per tick, not per block
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int spent = cursor.advance(maxShell, budget, (dx, dy, dz, shell) -> {
            pos.set(centerPos.getX() + dx, centerPos.getY() + dy, centerPos.getZ() + dz);
            if (!level.isLoaded(pos)) return; // never loads chunks (getBlockState would)
            BlockState state = level.getBlockState(pos);
            if (!breakable(level, pos, state) || !nuclear && blastProof(state)) return;
            if (!mayEdit(level, pos, state, owner, fake)) return;
            boolean rim = rim(dx, dy, dz);
            if (rim && debrisLeft > 0 && dy >= 0 && throwDebris(level, pos, state)) return;
            remove(level, pos, state, rim ? RIM_FLAGS : INNER_FLAGS);
            if (fireChance > 0.0f && !inside(dx, dy - 1, dz) && level.random.nextFloat() < fireChance) {
                BlockState fire = BaseFireBlock.getState(level, pos);
                if (fire.canSurvive(level, pos)) level.setBlock(pos, fire, Block.UPDATE_ALL);
            }
        });
        BlockBudget.spend(spent);
        if (cursor.doneBelow(shells)) {
            craterDone = true;
            com.craftostudio.skyforce.bombs.Collapse.watch(level, centerPos, shells, (int) Math.ceil(shells / squash) + 2, Math.min(48, shells + 8), owner.getUUID());
        }
    }

    /** Throws a surface block of the rim as a falling block (no drops); false if it is not a candidate. */
    private boolean throwDebris(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.hasBlockEntity() || !state.getFluidState().isEmpty() || level.random.nextFloat() > 0.25f) return false;
        if (!level.getBlockState(pos.above()).isAir()) return false;
        FallingBlockEntity block = FallingBlockEntity.fall(level, pos.immutable(), state);
        block.dropItem = false;
        block.disableDrop(); // vanishes on landing: never re-placed outside the checked crater (protected land)
        Vec3 out = Vec3.atCenterOf(pos).subtract(center).multiply(1.0, 0.0, 1.0);
        out = out.lengthSqr() < 1.0e-4 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
        double speed = 0.4 + level.random.nextDouble() * 0.6;
        block.setDeltaMovement(out.scale(speed).add(0.0, 0.6 + level.random.nextDouble() * 0.6, 0.0));
        block.hurtMarked = true;
        debrisLeft--;
        return true;
    }

    /** Sound, particles and the shared far visual of the impact (players up to FAR_RANGE). */
    private void impactEffects(ServerLevel level, Spec spec) {
        SoundEvent sound = spec.sound != null ? spec.sound : SkySounds.BIG_EXPLOSION.get();
        level.playSound(null, center.x, center.y, center.z, sound, SoundSource.BLOCKS, spec.volume, spec.pitch);
        double near = 16.0 * spec.volume;
        if (near < FAR_RANGE) {
            FarEffects.sound(level, FarEffects.fixedRange(sound.getLocation(), (float) FAR_RANGE), SoundSource.BLOCKS,
                    center.x, center.y, center.z, spec.farVolume, spec.pitch, near, FAR_RANGE);
        }
        float r = radius;
        int bursts = 1 + (int) (r / 6.0f);
        ParticleOptions flame = style == STYLE_ALIEN || style == STYLE_VOID || style == STYLE_PLASMA
                ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME;
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y + 1.0, center.z, bursts, r * 0.35, r * 0.15, r * 0.35, 0.0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, center.x, center.y + 1.0, center.z, 40 + (int) (r * 3), r * 0.4, r * 0.25, r * 0.4, 0.05);
        level.sendParticles(flame, center.x, center.y + 0.5, center.z, 30 + (int) (r * 2), r * 0.35, r * 0.2, r * 0.35, 0.08);
        // far viewers: forced flash and a dust column, drawn at any distance
        FarEffects.particles(level, ParticleTypes.EXPLOSION_EMITTER, center.x, center.y + 1.0, center.z, Math.min(6, bursts),
                r * 0.3, r * 0.15, r * 0.3, 0.0, NEAR_PARTICLES, FAR_RANGE);
        FarEffects.particles(level, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, center.x, center.y + 2.0, center.z, 12 + (int) r,
                r * 0.3, r * 0.4, r * 0.3, 0.02, 0.0, FAR_RANGE);
        SpaceVisualMessage.broadcast(level, FAR_RANGE, SpaceVisualMessage.BLAST, key, center, r, power, 0, 0,
                new Vec3(0.0, 1.0, 0.0), style, null, 0);
    }

    // ---- shared rules (also for continuous effects of the modules) ---------------------------------------

    /**
     * The one protection veto of an effect: builds its explosion and fires {@code ForgeEventFactory.onExplosionStart}.
     * Null = vetoed (do nothing that hurts or breaks). {@code blocks}: the effect will break blocks (DESTROY), else KEEP
     * (mods that only guard terrain can still allow the damage). Call it once per effect, keep the result.
     */
    @Nullable
    public static Explosion veto(ServerLevel level, @Nullable Entity source, Vec3 c, float radius, boolean blocks, boolean fire) {
        Explosion candidate = new Explosion(level, source, c.x, c.y, c.z, radius, fire,
                blocks ? Explosion.BlockInteraction.DESTROY : Explosion.BlockInteraction.KEEP);
        return ForgeEventFactory.onExplosionStart(level, candidate) ? null : candidate;
    }

    /** Entities a blast may affect: alive, no items / XP / falling blocks / lightning, no creative or spectator player, nothing that ignores explosions (our own space entities). */
    public static boolean isTarget(Entity e) {
        return e.isAlive() && !(e instanceof ItemEntity) && !(e instanceof ExperienceOrb) && !(e instanceof FallingBlockEntity)
                && !(e instanceof LightningBolt) && !e.ignoreExplosion() && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(e);
    }

    /**
     * Targets within {@code radius} of {@code c} (box distance) passing {@code filter}, after the Detonate hook removed
     * the protected ones (the list is edited in place). Empty when nothing is left.
     */
    public static List<Entity> targets(ServerLevel level, Explosion blast, Vec3 c, double radius, Predicate<Entity> filter) {
        List<Entity> list = level.getEntities((Entity) null, new AABB(c, c).inflate(radius),
                e -> isTarget(e) && distToBox(c, e.getBoundingBox()) <= radius && filter.test(e));
        if (!list.isEmpty()) ForgeEventFactory.onExplosionDetonate(level, blast, list, radius * 2.0);
        return list;
    }

    /** True if the owner may affect this entity at all (PvP for players and for any mount carrying players: boats, horses, vehicles). */
    public static boolean mayAffect(ServerPlayer owner, Entity target) {
        if (target instanceof Player player) return player == owner || owner.canHarmPlayer(player);
        for (Entity passenger : target.getIndirectPassengers()) {
            if (passenger instanceof Player p && p != owner && !owner.canHarmPlayer(p)) return false;
        }
        return true;
    }

    /**
     * Damage source for {@code target}, or null to spare it (PvP). The owner hurting himself gets no player causer
     * (vanilla's PvP check would refuse it); IA deletes a vehicle hurt by a creative player, so a creative owner is not
     * the causer of vehicle damage.
     */
    @Nullable
    public static DamageSource source(ServerLevel level, Kind kind, @Nullable Entity direct, Entity target, ServerPlayer owner) {
        if (!mayAffect(owner, target)) return null;
        Entity causer = owner;
        if (target == owner || target instanceof VehicleEntity && owner.getAbilities().instabuild) causer = null;
        if (kind.type == null) return level.damageSources().explosion(direct, causer);
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(kind.type), direct, causer);
    }

    /** Hurts with a fresh hit (pulses faster than the 10-tick hurt cooldown still land). False when spared or immune. */
    public static boolean hurt(ServerLevel level, Kind kind, @Nullable Entity direct, Entity target, ServerPlayer owner, float amount) {
        DamageSource source = source(level, kind, direct, target, owner);
        if (source == null) return false;
        target.invulnerableTime = 0;
        return target.hurt(source, amount);
    }

    /** Adds velocity (synced to players and to the pilots of the vehicles it moves). */
    public static void push(Entity e, Vec3 velocity) {
        e.setDeltaMovement(e.getDeltaMovement().add(velocity));
        e.hurtMarked = true;
    }

    /** Unit vector from {@code c} to the entity's centre (straight up when on top of it). */
    public static Vec3 away(Vec3 c, Entity e) {
        Vec3 d = e.getBoundingBox().getCenter().subtract(c);
        return d.lengthSqr() < 1.0e-4 ? new Vec3(0.0, 1.0, 0.0) : d.normalize();
    }

    /** Distance from {@code p} to the box (0 inside). */
    public static double distToBox(Vec3 p, AABB b) {
        double dx = Math.max(Math.max(b.minX - p.x, 0), p.x - b.maxX);
        double dy = Math.max(Math.max(b.minY - p.y, 0), p.y - b.maxY);
        double dz = Math.max(Math.max(b.minZ - p.z, 0), p.z - b.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Fake player of the owner, for the per-block protection events (get it once per tick, not per block). */
    public static FakePlayer fake(ServerLevel level, ServerPlayer owner) {
        return FakePlayerFactory.get(level, owner.getGameProfile());
    }

    /** May the owner change this block? Loaded, inside the border, mayInteract, and no claim veto. */
    public static boolean mayEdit(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer owner, FakePlayer fake) {
        if (!level.isLoaded(pos)) return false; // also false outside the build height; never force-loads chunks
        if (!level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(owner, pos)) return false;
        return !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos.immutable(), state, fake));
    }

    /** Breakable by a blast: not air, not unbreakable (bedrock, barriers, end portals...). */
    public static boolean breakable(ServerLevel level, BlockPos pos, BlockState state) {
        return !state.isAir() && state.getDestroySpeed(level, pos) >= 0;
    }

    /** Obsidian, crying obsidian, netherite, ancient debris, reinforced deepslate, anvils...: only a nuclear blast removes it. */
    public static boolean blastProof(BlockState state) {
        return state.getBlock().getExplosionResistance() >= BLAST_PROOF;
    }

    /** Removes a block without drops (containers emptied first: no item dupes). */
    public static void remove(ServerLevel level, BlockPos pos, BlockState state, int flags) {
        if (state.hasBlockEntity()) Clearable.tryClear(level.getBlockEntity(pos));
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), flags);
    }

    // ---- persistence -------------------------------------------------------------------------------

    private CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("Key", key);
        t.putDouble("X", center.x);
        t.putDouble("Y", center.y);
        t.putDouble("Z", center.z);
        if (ownerId != null) t.putUUID("Owner", ownerId);
        t.putInt("Power", power);
        t.putFloat("Radius", radius);
        t.putFloat("Reach", reach);
        t.putFloat("Damage", damage);
        t.putFloat("Knockback", knockback);
        t.putFloat("Squash", squash);
        t.putFloat("Fire", fireChance);
        t.putInt("Grow", grow);
        t.putBoolean("Break", breakBlocks);
        t.putBoolean("Nuclear", nuclear);
        t.putInt("Kind", kind.ordinal());
        t.putInt("Style", style);
        t.putInt("Debris", debrisLeft);
        t.putInt("Age", age);
        t.putInt("Shell", cursor.shell);
        t.putInt("Column", cursor.column);
        t.putBoolean("CraterDone", craterDone);
        t.putBoolean("Disarmed", disarmed);
        return t;
    }

    private static SpaceBlast load(CompoundTag t) {
        SpaceBlast b = new SpaceBlast(t.getInt("Key"), new Vec3(t.getDouble("X"), t.getDouble("Y"), t.getDouble("Z")),
                t.hasUUID("Owner") ? t.getUUID("Owner") : null, SpaceRemoteItem.clampPower(t.getInt("Power")),
                Mth.clamp(t.getFloat("Radius"), 1.0f, MAX_RADIUS), Math.max(0.1f, t.getFloat("Reach")),
                Math.max(0.0f, t.getFloat("Damage")), Math.max(0.0f, t.getFloat("Knockback")), Math.max(1.0f, t.getFloat("Squash")),
                Mth.clamp(t.getFloat("Fire"), 0.0f, 1.0f), Mth.clamp(t.getInt("Grow"), 0, 200), t.getBoolean("Break"),
                t.getBoolean("Nuclear"), Kind.byOrdinal(t.getInt("Kind")), t.getInt("Style"), Mth.clamp(t.getInt("Debris"), 0, 256));
        b.age = Math.max(0, t.getInt("Age"));
        b.cursor.shell = Math.max(0, t.getInt("Shell"));
        b.cursor.column = Math.max(0, t.getInt("Column"));
        b.craterDone = t.getBoolean("CraterDone") || !b.breakBlocks;
        b.disarmed = t.getBoolean("Disarmed");
        return b;
    }

    /** The running blasts of one level, saved with it (data/skyforce_space_blasts.dat). */
    static final class Jobs extends SavedData {
        private static final String NAME = SkyForce.MOD_ID + "_space_blasts";
        private final List<SpaceBlast> running = new ArrayList<>();

        static Jobs get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(Jobs::load, Jobs::new, NAME);
        }

        private static Jobs load(CompoundTag tag) {
            Jobs jobs = new Jobs();
            ListTag list = tag.getList("Blasts", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) jobs.running.add(SpaceBlast.load(list.getCompound(i)));
            return jobs;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag list = new ListTag();
            for (SpaceBlast b : running) list.add(b.save());
            tag.put("Blasts", list);
            return tag;
        }

        void add(SpaceBlast blast) {
            running.add(blast);
            setDirty();
        }

        void tick(ServerLevel level) {
            if (running.isEmpty()) return;
            List<SpaceBlast> now = new ArrayList<>(running);
            for (SpaceBlast b : now) {
                // Like an entity: paused where the server does not simulate entities.
                if (!level.isPositionEntityTicking(b.centerPos)) continue;
                if (b.tick(level)) running.remove(b);
            }
            setDirty();
        }
    }

    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class Ticker {
        @SubscribeEvent
        public static void onLevelTick(TickEvent.LevelTickEvent event) {
            if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) Jobs.get(level).tick(level);
        }

        private Ticker() {}
    }
}
