package com.craftostudio.skyforce.strike.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.strike.AirstrikeRemoteItem;
import com.craftostudio.skyforce.strike.StrikePlaneEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client: the bomber's engine roar, and the airstrike remote's recharge readout (vanilla cooldowns block use()). */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class StrikeClientEvents {
    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof StrikePlaneEntity plane) {
            Minecraft.getInstance().getSoundManager().play(new EngineSound(plane));
        }
    }

    @SubscribeEvent
    public static void onUseKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem()) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.isShiftKeyDown()) return; // sneak + right click selects the bomb instead
        ItemStack stack = player.getItemInHand(event.getHand());
        if (!(stack.getItem() instanceof AirstrikeRemoteItem item)) return;
        float left = player.getCooldowns().getCooldownPercent(item, 0f);
        if (left <= 0f) return;
        int total = player.getAbilities().instabuild ? AirstrikeRemoteItem.CREATIVE_COOLDOWN : AirstrikeRemoteItem.COOLDOWN;
        int seconds = Math.max(1, Mth.ceil(left * total / 20f));
        player.displayClientMessage(Component.translatableWithFallback("message.skyforce.airstrike.cooldown",
                "Air support rearming: %s s", seconds).withStyle(ChatFormatting.YELLOW), true);
    }

    /** Jet roar following the bomber, heard from far (the jets' engine loop, louder and higher). */
    private static final class EngineSound extends AbstractTickableSoundInstance {
        private static final int RANGE = 192;
        private final StrikePlaneEntity plane;
        private int age;

        EngineSound(StrikePlaneEntity plane) {
            super(SkySounds.JET_ENGINE.get(), SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
            this.plane = plane;
            looping = true;
            delay = 0;
            volume = 0.01f;
            pitch = 1.15f;
            x = plane.getX();
            y = plane.getY();
            z = plane.getZ();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public WeighedSoundEvents resolve(SoundManager manager) {
            WeighedSoundEvents events = super.resolve(manager);
            // The hearing range is fixed when playback starts: widen it so the bomber is heard coming.
            if (sound != null && sound != SoundManager.EMPTY_SOUND && sound != SoundManager.INTENTIONALLY_EMPTY_SOUND) {
                sound = new Sound(sound.getLocation().toString(), sound.getVolume(), sound.getPitch(), sound.getWeight(),
                        sound.getType(), sound.shouldStream(), sound.shouldPreload(), RANGE);
            }
            return events;
        }

        @Override
        public void tick() {
            if (plane.isRemoved()) {
                stop();
                return;
            }
            age++;
            x = plane.getX();
            y = plane.getY();
            z = plane.getZ();
            volume = Mth.clamp(age / 10f, 0f, 1f);
            pitch = Mth.clamp(1.1f + (float) plane.getDeltaMovement().length() * 0.08f, 0.5f, 2f);
        }
    }

    private StrikeClientEvents() {}
}
