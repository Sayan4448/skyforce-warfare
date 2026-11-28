package com.craftostudio.skyforce.weapon;

import immersive_aircraft.cobalt.network.Message;
import immersive_aircraft.entity.InventoryVehicleEntity;
import immersive_aircraft.entity.weapon.Weapon;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;

import java.util.List;

/**
 * C2S: fire one skyforce weapon. Replaces IA's FireMessage for our weapons, which trusts any passenger and any
 * slot/index. The server checks the vehicle, the slot and index, the weapon type and that the sender is its gunner.
 */
public class SkyFireMessage extends Message {
    private final int vehicleId;
    private final int slot;
    private final int index;
    private final float x, y, z;

    public SkyFireMessage(int vehicleId, int slot, int index, Vector3f direction) {
        this.vehicleId = vehicleId;
        this.slot = slot;
        this.index = index;
        this.x = direction.x();
        this.y = direction.y();
        this.z = direction.z();
    }

    public SkyFireMessage(FriendlyByteBuf b) {
        this.vehicleId = b.readVarInt();
        this.slot = b.readVarInt();
        this.index = b.readVarInt();
        this.x = b.readFloat();
        this.y = b.readFloat();
        this.z = b.readFloat();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(vehicleId);
        b.writeVarInt(slot);
        b.writeVarInt(index);
        b.writeFloat(x);
        b.writeFloat(y);
        b.writeFloat(z);
    }

    @Override
    public void receive(Player player) {
        if (!(player instanceof ServerPlayer sender) || !sender.isAlive()) return; // c2s only
        if (!(sender.getVehicle() instanceof InventoryVehicleEntity vehicle) || vehicle.getId() != vehicleId || vehicle.isRemoved()) return;
        List<Weapon> weapons = vehicle.getWeapons().get(slot);
        if (weapons == null || index < 0 || index >= weapons.size()) return;
        if (!(weapons.get(index) instanceof SkyWeapon weapon)) return;
        // Same gunner rule as IA's clientFireWeapons: the weapon belongs to getGunner(its offset).
        if (vehicle.getGunner(weapon.getGunnerOffset()) != sender) return;
        if (com.craftostudio.skyforce.bombs.EmpEffect.isDisabled(vehicle)) return; // EMP: weapons dead for its duration

        Vector3f dir = new Vector3f(x, y, z);
        boolean valid = Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z) && dir.lengthSquared() > 1.0e-6f;
        weapon.serverFire(sender, valid ? dir.normalize() : null);
    }
}
