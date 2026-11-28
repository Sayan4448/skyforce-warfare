package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.registry.SkyEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** STUB V4 (owned by the bombs module): a falling special bomb; its BombType decides the effect on impact. */
public class HeavyBombEntity extends ThrowableProjectile {
    public HeavyBombEntity(EntityType<? extends HeavyBombEntity> type, Level level) {
        super(type, level);
    }

    /** Shared API (used by bomb racks and the airstrike plane): spawns a falling bomb. Owner = player responsible. */
    public static HeavyBombEntity drop(ServerLevel level, Vec3 pos, Vec3 velocity, BombType type, @Nullable ServerPlayer owner) {
        HeavyBombEntity bomb = new HeavyBombEntity(SkyEntities.HEAVY_BOMB.get(), level);
        bomb.setPos(pos.x, pos.y, pos.z);
        bomb.setDeltaMovement(velocity);
        bomb.setOwner(owner);
        level.addFreshEntity(bomb);
        return bomb;
    }

    @Override
    protected void defineSynchedData() {
    }
}
