package com.craftostudio.skyforce.bombs;

import net.minecraft.world.item.Item;

/** STUB V4 (owned by the bombs module): ammo item for one bomb type (bomb racks and the airstrike remote use it). */
public class BombItem extends Item {
    private final BombType type;

    public BombItem(Properties properties, BombType type) {
        super(properties);
        this.type = type;
    }

    public BombType getBombType() {
        return type;
    }
}
