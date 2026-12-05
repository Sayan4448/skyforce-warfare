package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.registry.SkyItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

/**
 * V9 heavy battle tank: a Rhino with thicker armour, more health (data/skyforce/aircraft/bison.json), a slower hull
 * and turret, and a stronger, slower-loading main gun ({@link BisonCannon}). The model keeps the Rhino's turret,
 * barrel and mg pivots, so the mounts are inherited. Two rear exhausts smoke while the engine runs.
 */
public class BisonEntity extends RhinoEntity {
    public static final int RELOAD_TICKS = 80;
    private static final float S = GroundScale.TANK;
    /** Barrel pivot to muzzle (model: pivot z 11.2 px, muzzle z 62.4 px). */
    public static final float BARREL_LENGTH = S * 3.2f;
    /** Share of every hit that gets through the armour. */
    private static final float ARMOR = 0.6f;
    // Exhaust pipes of the model, hull-relative blocks: (+-16.5, 17, -43) px x S
    private static final float EXHAUST_X = S * 1.03f, EXHAUST_Y = S * 1.06f, EXHAUST_Z = S * -2.75f;

    public BisonEntity(EntityType<? extends BisonEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public Item asItem() {
        return SkyItems.BISON.get();
    }

    @Override
    protected TankCannon createCannon() {
        return new BisonCannon(this);
    }

    @Override
    public int reloadTicks() {
        return RELOAD_TICKS;
    }

    @Override
    public float barrelLength() {
        return BARREL_LENGTH;
    }

    @Override
    protected float tiltHalfLength() {
        return S * 2.2f;
    }

    @Override
    protected float tiltHalfWidth() {
        return S * 1.4f;
    }

    @Override
    protected float traverseSpeed() {
        return 4.5f; // heavier turret than the Rhino's 6 degrees per tick
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        return super.hurt(source, amount * ARMOR);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide && getEnginePower() > 0.05f) {
            exhaustSmoke();
        }
    }

    /** Client: a puff per pipe every other tick, thicker and faster when the engine works hard. */
    private void exhaustSmoke() {
        float power = getEnginePower();
        if (tickCount % 2 != 0 && power < 0.6f) {
            return;
        }
        Vec3 back = flatForward().scale(EXHAUST_Z), left = flatLeft().scale(EXHAUST_X);
        Vec3 push = flatForward().scale(-0.04 - 0.06 * power);
        for (int side = -1; side <= 1; side += 2) {
            level().addParticle(power > 0.6f ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                    getX() + back.x + left.x * side, getY() + EXHAUST_Y, getZ() + back.z + left.z * side,
                    push.x, 0.03 + 0.03 * power, push.z);
        }
    }
}
