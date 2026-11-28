package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.bombs.BombChoice;
import com.craftostudio.skyforce.bombs.BombStock;
import com.craftostudio.skyforce.bombs.BombType;
import com.craftostudio.skyforce.bombs.EmpEffect;
import com.craftostudio.skyforce.bombs.HeavyBombEntity;
import com.craftostudio.skyforce.registry.SkyEntities;
import immersive_aircraft.entity.InventoryVehicleEntity;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Map;

/**
 * Bomb rack (DROP, secondary fire key C when selected), 0.5 s between drops. Base of every dropped store: subclasses
 * change the ammo, the cooldown and the entity released.
 * <p>
 * V4: the plain rack drops the bomb TYPE chosen by its gunner among the bombs of the vehicle inventory: the normal
 * {@code skyforce:bomb} or one of the 12 special bombs ({@link BombChoice}; N or the mouse wheel cycles, see
 * bombs.client.BombInput). The server keeps the choice on the vehicle and tells the gunner his stock
 * ({@link BombStock}); only the chosen type ever drops: an empty choice drops nothing (the gunner switches type
 * himself), so holding C never moves on to another type, a nuke least of all. Subclasses (cluster bombs, orbital
 * beacon) keep their fixed ammo. No drop while the vehicle is EMP'd.
 */
public class BombRack extends SkyWeapon {
    private static final Map<String, Integer> AMMO = Map.of("skyforce:bomb", 1);
    public static final int COOLDOWN = 10;

    /** Server: choice of the store being spawned (during {@link #spawn} only), -1 otherwise. */
    private int releasing = -1;

    public BombRack(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public WeaponGroup group() {
        return WeaponGroup.BOMBS;
    }

    /** True for the plain bomb rack: its gunner picks the bomb type (subclasses have a fixed store). */
    public boolean selectsBombType() {
        return group() == WeaponGroup.BOMBS;
    }

    /** Item id -> stores per item. */
    protected Map<String, Integer> ammo() {
        return AMMO;
    }

    /** Server: extra release condition, checked before cooldown and ammo. */
    protected boolean canRelease(ServerPlayer gunner) {
        return true;
    }

    /** Server: called once a store has left the rack. */
    protected void onReleased(ServerPlayer gunner) {
    }

    /** Server: the store to release (position and velocity are set by the caller). */
    @Nullable
    protected Entity createStore(Level level) {
        return SkyEntities.BOMB.get().create(level);
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return modelPoint(0.0f, -0.6f, 0.0f);
    }

    @Override
    protected float getBarrelLength() {
        return 0.0f;
    }

    @Override
    public SoundEvent getSound() {
        return SoundEvents.DISPENSER_LAUNCH;
    }

    @Override
    protected Vector3f aimDirection() {
        return mountToWorld(0.0f, -1.0f, 0.0f);
    }

    @Override
    public void tick() {
        super.tick();
        // Server: keep the gunner's bomb HUD (types and counts) up to date.
        if (selectsBombType() && getEntity() instanceof InventoryVehicleEntity vehicle && !vehicle.level().isClientSide
                && vehicle.getGunner(getGunnerOffset()) instanceof ServerPlayer gunner) {
            BombStock.tick(vehicle, gunner);
        }
    }

    // A store released on the runway would spawn in the ground and blow up the aircraft.
    @Override
    public void clientFire(int index) {
        if (!getEntity().onGround() && !EmpEffect.isDisabled(getEntity())) super.clientFire(index);
    }

    @Override
    public void serverFire(ServerPlayer gunner, @Nullable Vector3f direction) {
        if (getEntity().onGround() || EmpEffect.isDisabled(getEntity())) return;
        if (!selectsBombType()) {
            if (!canRelease(gunner) || !serverReady() || !spentAmmo(ammo(), 1)) return;
            spawn(gunner, aimDirection(), 1, false, getSound(), 1.0f); // the client direction is not needed
            onReleased(gunner);
            return;
        }
        if (!(getEntity() instanceof InventoryVehicleEntity vehicle) || !canRelease(gunner)) return;
        boolean creative = gunner.getAbilities().instabuild; // the player who drops, not the pilot (free bombs only for him)
        int wanted = BombChoice.stored(vehicle);
        int choice = BombChoice.resolve(wanted, BombChoice.count(vehicle), creative);
        if (choice < 0) {
            gunner.displayClientMessage(Component.translatableWithFallback("message.skyforce.bomb.empty",
                    "%s: none left, pick another bomb", BombChoice.name(wanted)).withStyle(ChatFormatting.RED), true);
            BombStock.send(vehicle, gunner, false); // HUD in step with the real stock
            return;
        }
        if (!serverReady()) return;
        if (!creative && !BombChoice.take(vehicle, choice)) return;
        BombType type = BombChoice.type(choice);
        releasing = choice;
        try {
            spawn(gunner, aimDirection(), 1, false, getSound(), type == BombType.NUKE ? 1.6f : 1.0f);
        } finally {
            releasing = -1;
        }
        if (type != null) {
            gunner.displayClientMessage(Component.translatableWithFallback("message.skyforce.bomb.away", "%s away!",
                    type.displayName()).withStyle(ChatFormatting.GOLD), true);
        }
        onReleased(gunner);
        BombStock.send(vehicle, gunner, true);
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        Entity store = createReleasedStore(shooter.level());
        if (store == null) return null;
        store.setPos(position.x(), position.y(), position.z());
        store.setDeltaMovement(direction.x() * 0.1, direction.y() * 0.1, direction.z() * 0.1); // + vehicle speed
        return store;
    }

    /** The plain rack's special bombs, else the subclass store. */
    @Nullable
    private Entity createReleasedStore(Level level) {
        BombType type = releasing > 0 ? BombChoice.type(releasing) : null;
        if (type == null) return createStore(level);
        HeavyBombEntity bomb = SkyEntities.HEAVY_BOMB.get().create(level);
        if (bomb != null) bomb.setBombType(type);
        return bomb;
    }
}
