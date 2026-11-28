package com.craftostudio.skyforce.guided.client;

import com.craftostudio.skyforce.guided.CruiseMissileEntity;
import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * Looping engine roar following a cruise missile (the existing jet afterburner loop): louder and higher during the
 * booster and while boosting. Heard by its pilot too (the sound listener is the camera, in the nose). Stops with it.
 */
public final class CruiseEngineSound extends AbstractTickableSoundInstance {
    private final CruiseMissileEntity missile;

    public CruiseEngineSound(CruiseMissileEntity missile) {
        super(SkySounds.JET_AFTERBURNER.get(), SoundSource.PLAYERS, RandomSource.create());
        this.missile = missile;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.01f;
        this.pitch = 1.0f;
        this.x = missile.getX();
        this.y = missile.getY();
        this.z = missile.getZ();
    }

    @Override
    public void tick() {
        if (missile.isRemoved()) {
            stop();
            return;
        }
        x = missile.getX();
        y = missile.getY();
        z = missile.getZ();
        CruiseMissileEntity.Steer s = missile.syncedSteer();
        boolean boosting = missile.clientPiloted ? CruiseMissileControl.boosting() : missile.syncedBoosting();
        float want = s.booster() ? 1.6f : boosting ? 1.4f : 0.9f;
        volume = Mth.lerp(0.2f, volume, want);
        pitch = Mth.clamp(0.75f + s.speed * 0.12f, 0.6f, 1.4f);
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}
