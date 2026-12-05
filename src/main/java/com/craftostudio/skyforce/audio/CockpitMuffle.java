package com.craftostudio.skyforce.audio;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.config.SkyClientConfig;
import com.craftostudio.skyforce.heli.FrelonEntity;
import com.craftostudio.skyforce.jet.JetEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * V7 cockpit muffling (client only): while the local player flies a jet or the Frelon in first person
 * ({@link SkyClientConfig#cockpitMuffle()}), sounds from outside their own vehicle play at {@link #FACTOR} of their
 * loudness. Hearing range is kept (the wrapper widens the attenuation distance by what the volume above 1 bought).
 * <p>
 * Only one-shot world sounds are wrapped: tickable loops (engines, minecarts...) and records / music are stopped by
 * instance identity elsewhere, a wrapper would make them linger. Our own engine loops ask {@link #factor} instead.
 * LOWEST priority: other listeners (SkyFx reads explosion volumes) see the original sound first.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT)
public final class CockpitMuffle {
    public static final float FACTOR = 0.35f;
    /** V9: 0..1 deafness after a big blast (bombs.client.BlastShockClient): world one-shots play that much quieter. */
    public static float deaf;

    private CockpitMuffle() {}

    /** The local player's vehicle while muffling applies, else null. */
    @Nullable
    private static Entity cockpit() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.options.getCameraType().isFirstPerson() || !SkyClientConfig.cockpitMuffle()) return null;
        Entity root = mc.player.getRootVehicle();
        return root instanceof JetEntity || root instanceof FrelonEntity ? root : null;
    }

    /** Volume factor for a sound emitted by {@code source}: {@link #FACTOR} inside another cockpit, else 1. */
    public static float factor(Entity source) {
        Entity own = cockpit();
        return own == null || own == source ? 1.0f : FACTOR;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onSound(PlaySoundEvent event) {
        SoundInstance s = event.getSound();
        if (s == null || s instanceof Muffled || s instanceof TickableSoundInstance || s.isRelative()) return;
        SoundSource src = s.getSource();
        if (src == SoundSource.MASTER || src == SoundSource.MUSIC || src == SoundSource.RECORDS || src == SoundSource.VOICE) return;
        Entity own = cockpit();
        if (own != null) {
            double near = own.getBbWidth() + 4.0;  // the vehicle's own guns, gear, warnings
            if (s.getAttenuation() != SoundInstance.Attenuation.NONE && own.distanceToSqr(s.getX(), s.getY(), s.getZ()) < near * near) own = null;
        }
        float factor = (own != null ? FACTOR : 1.0f) * (1.0f - 0.9f * Math.min(1.0f, Math.max(0.0f, deaf)));
        if (factor > 0.98f) return;
        event.setSound(new Muffled(s, factor));
    }

    /** Delegating one-shot with a lower gain and the original hearing range. */
    private static final class Muffled implements SoundInstance {
        private final SoundInstance in;
        private final float factor;
        @Nullable private Sound from, widened;

        Muffled(SoundInstance in, float factor) {
            this.in = in;
            this.factor = factor;
        }

        @Override public ResourceLocation getLocation() { return in.getLocation(); }
        @Override public WeighedSoundEvents resolve(SoundManager manager) { return in.resolve(manager); }
        @Override public SoundSource getSource() { return in.getSource(); }
        @Override public boolean isLooping() { return in.isLooping(); }
        @Override public boolean isRelative() { return in.isRelative(); }
        @Override public int getDelay() { return in.getDelay(); }
        @Override public float getPitch() { return in.getPitch(); }
        @Override public double getX() { return in.getX(); }
        @Override public double getY() { return in.getY(); }
        @Override public double getZ() { return in.getZ(); }
        @Override public Attenuation getAttenuation() { return in.getAttenuation(); }
        @Override public boolean canStartSilent() { return in.canStartSilent(); }
        @Override public boolean canPlaySound() { return in.canPlaySound(); }

        @Override
        public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean looping) {
            return in.getStream(library, sound, looping);
        }

        /** The engine clamps the gain to 1 and uses max(volume, 1) x distance as range: lower the first only. */
        @Override
        public float getVolume() {
            return Math.min(in.getVolume(), 1.0f) * factor;
        }

        @Override
        public Sound getSound() {
            Sound s = in.getSound();
            if (s == null || s == SoundManager.EMPTY_SOUND || s == SoundManager.INTENTIONALLY_EMPTY_SOUND) return s;
            if (s != from) {
                from = s;
                int range = Math.round(s.getAttenuationDistance() * Math.max(in.getVolume(), 1.0f));
                widened = new Sound(s.getLocation().toString(), s.getVolume(), s.getPitch(), s.getWeight(), s.getType(),
                        s.shouldStream(), s.shouldPreload(), range);
            }
            return widened;
        }
    }
}
