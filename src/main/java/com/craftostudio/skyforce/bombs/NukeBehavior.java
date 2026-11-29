package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Nuclear bomb: blinding flash, fireball and mushroom cloud (clients). Server: a shockwave front out to 1.8 R that kills
 * everything inside R and hurts / throws / burns beyond, a spherical crater of radius R ({@code nukeRadius}) carved
 * behind the front within the block budget, a scorched rim set on fire, then (nukeRadiation) a radioactive zone for
 * 60 s over the wide crater: radiation sickness from the accumulated dose (V7), lethal for whoever stays.
 */
final class NukeBehavior extends BombBehavior {
    private static final int WAVE_TICKS = 30;
    private static final int RADIATION_START = 40, RADIATION_TICKS = 1200;
    private static final int SCORCH_TRIES = 1500, SCORCH_PER_TICK = 60;
    /** Sayan V7: crater 3x wider than the kill radius but only ~6 blocks deep, floor turned to irradiated ground. */
    private static final float WIDE = 3.0f;
    private static final double DEPTH = 6.0;
    /** Irradiated floor: scorched stone, green trinitite glass (as at real test sites), magma, glowing patches. */
    private static final BlockState[] ATOMIC = {Blocks.BLACKSTONE.defaultBlockState(), Blocks.BLACKSTONE.defaultBlockState(),
            Blocks.BLACKSTONE.defaultBlockState(), Blocks.COAL_BLOCK.defaultBlockState(), Blocks.LIME_STAINED_GLASS.defaultBlockState(),
            Blocks.LIME_STAINED_GLASS.defaultBlockState(), Blocks.MAGMA_BLOCK.defaultBlockState(), Blocks.VERDANT_FROGLIGHT.defaultBlockState()};

    /** Radiation zone radius in units of R (the wide crater plus a margin; the client draws the same, BombVisuals). */
    static final float ZONE = 1.1f * WIDE;
    /** Accumulated dose (1-4 per second in the zone) at which each symptom starts. */
    private static final int DOSE_NAUSEA = 6, DOSE_WEAK = 12, DOSE_LETHAL = 24;

    private final Wave wave = new Wave();
    // shortcut: doses are not saved, a server restart mid-zone resets them; save them if that ever matters
    private final Map<UUID, Integer> doses = new HashMap<>();
    @Nullable private Crater crater;
    private int scorched;

    NukeBehavior(BombEffectEntity fx) {
        super(fx);
    }

    private static boolean radiation() {
        return SkyConfig.NUKE_RADIATION.get();
    }

    private static boolean breaks() {
        return SkyConfig.NUKE_BREAK_BLOCKS.get() && BombRules.blocksAllowed();
    }

    @Override
    int visualFlags() {
        return radiation() ? BombVisualMessage.FLAG_RADIATION : 0;
    }

    private float front(int age) {
        return 1.8f * radius() * easeOut(age, WAVE_TICKS);
    }

    @Override
    void tick(ServerLevel level, @Nullable ServerPlayer owner, int age) {
        Vec3 c = center();
        float r = radius();
        if (age == 0) {
            fx.sound(level, c, SkySounds.NUKE_BLAST.get(), 16.0f, 1.0f, 640.0);
            fx.sound(level, c, SkySounds.BIG_EXPLOSION.get(), 10.0f, 0.5f, 320.0);
        }
        if (age == 12) fx.sound(level, c, SoundEvents.GENERIC_EXPLODE, 10.0f, 0.4f, 200.0); // rolling echo
        Explosion blast = fx.armed(level, owner);
        if (blast == null || owner == null) return;

        if (age <= WAVE_TICKS + 1) {
            float front = front(age + 1);
            wave.step(level, fx, blast, c, front, (e, d) -> shock(level, owner, c, r, e, d));
        }
        if (crater == null) crater = new Crater(centerPos(), WIDE * r, WIDE * r / DEPTH).nuclear();
        crater.step(level, fx, owner, Math.min(WIDE * r + 1.0f, front(age + 1) * (WIDE / 1.8f)), breaks());
        if (crater.done() && scorched < SCORCH_TRIES && breaks()) scorch(level, owner, c, r);
        if (radiation() && age >= RADIATION_START && age < RADIATION_START + RADIATION_TICKS && age % 20 == 0) {
            radiate(level, blast, owner, c, r, age);
        }
    }

    /** Shockwave hit: death inside R, heavy damage beyond, fire, and a throw outward. */
    private void shock(ServerLevel level, ServerPlayer owner, Vec3 c, float r, Entity e, double d) {
        if (!BombRules.mayAffect(owner, e)) return;
        float damage = d <= r ? 2000.0f : (float) Mth.lerp(Mth.clamp((d - r) / (0.8 * r), 0.0, 1.0), 60.0, 6.0);
        BombRules.hurt(level, BombRules.Kind.BLAST, fx, e, owner, damage);
        if (d < 1.2 * r) e.setSecondsOnFire(10);
        double strength = 0.4 + 2.6 * Math.max(0.0, 1.0 - d / (1.8 * r));
        BombRules.push(e, away(c, e).scale(strength).add(0.0, 0.4 * strength, 0.0));
    }

    /** Irradiated crater floor (random surface blocks -> {@link #ATOMIC}) and fires on the rim, a few tries per tick. */
    private void scorch(ServerLevel level, ServerPlayer owner, Vec3 c, float r) {
        RandomSource random = level.getRandom();
        FakePlayer fake = BombRules.fake(level, owner);
        float wide = WIDE * r;
        for (int i = 0; i < SCORCH_PER_TICK && scorched < SCORCH_TRIES && BlockBudget.take(4); i++, scorched++) {
            double a = random.nextDouble() * Math.PI * 2.0, dist = wide * 1.15 * Math.sqrt(random.nextDouble());
            int x = Mth.floor(c.x + Math.cos(a) * dist), z = Mth.floor(c.z + Math.sin(a) * dist);
            if (!level.hasChunk(x >> 4, z >> 4)) continue; // getHeight would load it
            BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (Math.abs(top.getY() - c.y) > wide) continue;
            boolean floor = dist < wide;
            BlockPos pos = floor ? top.below() : top;
            BlockState state = level.getBlockState(pos);
            BlockState to;
            if (floor) {
                if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty() || state.getDestroySpeed(level, pos) < 0) continue;
                to = ATOMIC[random.nextInt(ATOMIC.length)];
            } else {
                if (!state.isAir() || !BaseFireBlock.canBePlacedAt(level, pos, Direction.UP)) continue;
                to = BaseFireBlock.getState(level, pos);
            }
            if (!BombRules.mayEdit(level, pos, state, owner, fake)) continue;
            level.setBlock(pos, to, BombRules.RIM_FLAGS);
        }
    }

    /**
     * Radiation pulse (once a second, living creatures the owner may harm): radiation sickness from the dose taken so
     * far, more per second near ground zero. Poison always; then nausea, weakness and hunger; past {@link #DOSE_LETHAL}
     * wither II, which kills whoever stays (poison alone never does).
     */
    private void radiate(ServerLevel level, Explosion blast, ServerPlayer owner, Vec3 c, float r, int age) {
        double zone = ZONE * r;
        List<Entity> targets = BombRules.targets(level, fx, blast, c, zone, e -> e instanceof LivingEntity);
        for (Entity e : targets) {
            if (!(e instanceof LivingEntity living) || !BombRules.mayAffect(owner, e)) continue;
            float near = (float) Mth.clamp(1.0 - BombRules.distToBox(c, e.getBoundingBox()) / zone, 0.0, 1.0);
            int add = 1 + Math.round(3.0f * near);
            int dose = doses.merge(e.getUUID(), add, Integer::sum);
            living.addEffect(new MobEffectInstance(MobEffects.POISON, 80, near > 0.6f ? 1 : 0), owner);
            if (dose >= DOSE_NAUSEA) living.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 160, 0), owner);
            if (dose >= DOSE_WEAK) {
                living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200, 0), owner);
                living.addEffect(new MobEffectInstance(MobEffects.HUNGER, 200, 1), owner);
            }
            if (dose >= DOSE_LETHAL) living.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 1), owner);
            if (dose - add < DOSE_NAUSEA && dose >= DOSE_NAUSEA && e instanceof ServerPlayer p) {
                p.displayClientMessage(Component.translatableWithFallback("message.skyforce.nuke.radiation",
                        "Radiation sickness! Leave the zone.").withStyle(ChatFormatting.GREEN), true);
            }
        }
    }

    @Override
    boolean finished(int age) {
        boolean blocksDone = fx.isDisarmed() || crater != null && crater.done() && (scorched >= SCORCH_TRIES || !breaks());
        int minAge = radiation() && !fx.isDisarmed() ? RADIATION_START + RADIATION_TICKS : WAVE_TICKS + 20;
        return age >= minAge && blocksDone;
    }

    @Override
    void save(CompoundTag tag) {
        if (crater != null) crater.save(tag, "Crater");
        tag.putInt("Scorched", scorched);
    }

    @Override
    void load(CompoundTag tag) {
        scorched = tag.getInt("Scorched");
        if (tag.contains("Crater")) {
            crater = new Crater(centerPos(), WIDE * radius(), WIDE * radius() / DEPTH).nuclear();
            crater.load(tag, "Crater");
        }
    }
}
