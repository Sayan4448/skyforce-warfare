package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.config.SkyConfig;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Server lag guard shared by every bomb effect: at most {@code orbitalMaxBlocksPerTick} (server config) block checks or
 * edits per server tick in total, whatever the number of bombs going off at once. Effects resume on the next tick.
 * V5: public, shared with space.SpaceBlast and the space weapons.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BlockBudget {
    private static int left;

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) left = perTick();
    }

    private static int perTick() {
        try {
            return SkyConfig.ORBITAL_MAX_BLOCKS_PER_TICK.get();
        } catch (IllegalStateException notLoaded) {
            return 4000;
        }
    }

    /** Work units still allowed this tick. */
    public static int left() {
        return left;
    }

    /** Spends {@code units}; false (and nothing spent) once the tick's budget is gone. */
    public static boolean take(int units) {
        if (left < units) return false;
        left -= units;
        return true;
    }

    /** Spends what a resumable walk used (it may overshoot by one column). */
    public static void spend(int units) {
        left = Math.max(0, left - units);
    }

    private BlockBudget() {}
}
