package com.craftostudio.skyforce.cinema.client;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** A timed shot built from a camera function, for cinematics that follow a script and not world events. */
public final class SimpleShot implements Shot {
    /** Places the camera for render time {@code t} (ticks since the shot started). */
    public interface Cam {
        void place(float t, float partialTick, CameraState out);
    }

    /** Called once per client tick while the shot plays (entity tracking). */
    public interface Ticker {
        void tick(int t);
    }

    private final int ticks;
    private final Cam cam;
    @Nullable private Ticker ticker;
    @Nullable private Component title;
    private float shake, shakeFade, slow = 1f;
    private int slowTicks;
    private int inColor, inTicks = 5, outColor, outTicks = 4;

    private SimpleShot(int ticks, Cam cam) {
        this.ticks = Math.max(1, ticks);
        this.cam = cam;
    }

    public static SimpleShot of(int ticks, Cam cam) {
        return new SimpleShot(ticks, cam);
    }

    public SimpleShot onTick(Ticker ticker) {
        this.ticker = ticker;
        return this;
    }

    public SimpleShot title(String key, String english) {
        this.title = Component.translatableWithFallback(key, english);
        return this;
    }

    /** Camera tremble in degrees; {@code fadeTicks} > 0 = it dies out over that many ticks, < 0 = it swells then dies. */
    public SimpleShot shake(float degrees, float fadeTicks) {
        this.shake = degrees;
        this.shakeFade = fadeTicks;
        return this;
    }

    /** Slow motion ({@code scale} of normal speed) during the first {@code ticks} ticks of the shot. */
    public SimpleShot slow(float scale, int ticks) {
        this.slow = scale;
        this.slowTicks = ticks;
        return this;
    }

    public SimpleShot fadeIn(int rgb, int ticks) {
        this.inColor = rgb;
        this.inTicks = ticks;
        return this;
    }

    public SimpleShot fadeOut(int rgb, int ticks) {
        this.outColor = rgb;
        this.outTicks = ticks;
        return this;
    }

    @Override
    public int maxTicks() {
        return ticks;
    }

    @Override
    public boolean tick(int t) {
        if (ticker != null) ticker.tick(t);
        return false;
    }

    @Override
    public void camera(float t, float partialTick, CameraState out) {
        out.roll(0f).fov(70f);
        cam.place(t, partialTick, out);
    }

    @Override
    public Component title() {
        return title;
    }

    @Override
    public float shake(float t) {
        if (shakeFade < 0f) return shake * net.minecraft.util.Mth.sin((float) Math.PI * Math.min(1f, t / ticks)); // swells, then dies
        return shakeFade == 0f ? shake : shake * Math.max(0f, 1f - t / shakeFade);
    }

    @Override
    public float timeScale(int t) {
        return t < slowTicks ? slow : 1f;
    }

    @Override
    public int fadeInColor() {
        return inColor;
    }

    @Override
    public int fadeInTicks() {
        return inTicks;
    }

    @Override
    public int fadeOutColor() {
        return outColor;
    }

    @Override
    public int fadeOutTicks() {
        return outTicks;
    }
}
