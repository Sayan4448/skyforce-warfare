package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.cinema.CinemaHooks;
import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Nuclear bomb: blinding flash, fireball and mushroom cloud (clients). Server: a shockwave front out to 1.8 R that kills
 * everything inside R and hurts / throws / burns beyond, a wide scorched bowl ({@link NukeCrater}, V9) carved behind
 * the front within the block budget, then (nukeRadiation) a radioactive zone for 60 s over the wide crater: radiation
 * sickness from the accumulated dose (V7), lethal for whoever stays.
 */
final class NukeBehavior extends BombBehavior {
    private static final int WAVE_TICKS = 30;
    private static final int RADIATION_START = 40, RADIATION_TICKS = 1200;
    /** Sayan V7: crater 3x wider than the kill radius. */
    private static final float WIDE = 3.0f;

    /** Radiation zone radius in units of R (the wide crater plus a margin; the client draws the same, BombVisuals). */
    static final float ZONE = 1.1f * WIDE;
    /** Accumulated dose (1-4 per second in the zone) at which each symptom starts. */
    private static final int DOSE_NAUSEA = 6, DOSE_WEAK = 12, DOSE_LETHAL = 24;

    private final Wave wave = new Wave();
    // shortcut: doses are not saved, a server restart mid-zone resets them; save them if that ever matters
    private final Map<UUID, Integer> doses = new HashMap<>();
    @Nullable private NukeCrater crater;
    private boolean watched;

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
        if (age == 0) {
            CinemaHooks.nukeDetonated(level, owner.getUUID(), c, r);
            BlastShock.apply(level, c, owner, 6.0 * r, 1.0f);
        }
        if (breaks()) {
            if (crater == null) crater = newCrater();
            crater.step(level, owner, crater.reach() * easeOut(age + 1, WAVE_TICKS));
            if (crater.done() && !watched) {
                watched = true;
                // the inside is cleared; what hangs over the ragged edge falls
                Collapse.watch(level, centerPos(), 0.7f * WIDE * r, crater.reach(), 6, NukeCrater.CLEAR_UP + 4, owner.getUUID());
            }
        }
        if (radiation() && age >= RADIATION_START && age < RADIATION_START + RADIATION_TICKS && age % 20 == 0) {
            radiate(level, blast, owner, c, r, age);
        }
    }

    private NukeCrater newCrater() {
        return new NukeCrater(centerPos(), WIDE * radius(), radius(), fx.getUUID().getLeastSignificantBits());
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
        boolean blocksDone = fx.isDisarmed() || !breaks() || crater != null && crater.done();
        int minAge = radiation() && !fx.isDisarmed() ? RADIATION_START + RADIATION_TICKS : WAVE_TICKS + 20;
        return age >= minAge && blocksDone;
    }

    @Override
    void save(CompoundTag tag) {
        if (crater != null) tag.putInt("BowlNext", crater.cursor.next);
        tag.putBoolean("Watched", watched);
    }

    @Override
    void load(CompoundTag tag) {
        watched = tag.getBoolean("Watched");
        if (tag.contains("BowlNext")) {
            crater = newCrater();
            crater.cursor.next = Math.max(0, tag.getInt("BowlNext"));
        }
    }
}
