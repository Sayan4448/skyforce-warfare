package com.craftostudio.skyforce.client.lang;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.config.SkyClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** First launch: pick Francais or English once; it sets the game language (so every text of the mod follows). */
public final class LanguageChoiceScreen extends Screen {
    private final Screen next;

    private LanguageChoiceScreen(Screen next) {
        super(Component.literal("SkyForce Warfare"));
        this.next = next;
    }

    @Override
    protected void init() {
        int x = width / 2 - 100, y = height / 2 - 10;
        addRenderableWidget(Button.builder(Component.literal("Fran\u00e7ais"), b -> choose("fr_fr")).bounds(x, y, 200, 20).build());
        addRenderableWidget(Button.builder(Component.literal("English"), b -> choose("en_us")).bounds(x, y + 26, 200, 20).build());
    }

    private void choose(String code) {
        Minecraft.getInstance().setScreen(next);
        apply(code);
    }

    /** Sets the game language (also from the settings screen) and remembers that the choice was made. */
    public static void apply(String code) {
        Minecraft mc = Minecraft.getInstance();
        try {
            SkyClientConfig.LANGUAGE_CHOSEN.set(true);
            SkyClientConfig.LANGUAGE_CHOSEN.save();
        } catch (IllegalStateException notLoaded) {
            // config file not loaded yet: nothing to save
        }
        if (!code.equals(mc.options.languageCode)) {
            mc.getLanguageManager().setSelected(code);
            mc.options.languageCode = code;
            mc.options.save();
            mc.reloadResourcePacks();
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        g.drawCenteredString(font, "SkyForce Warfare", width / 2, height / 2 - 60, 0xFFC440);
        g.drawCenteredString(font, "Choisis ta langue / Choose your language", width / 2, height / 2 - 36, 0xFFFFFF);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT)
    public static final class Hook {
        @SubscribeEvent
        public static void onOpen(ScreenEvent.Opening event) {
            if (!(event.getNewScreen() instanceof TitleScreen title)) return;
            try {
                if (SkyClientConfig.LANGUAGE_CHOSEN.get()) return;
            } catch (IllegalStateException notLoaded) {
                return;
            }
            event.setNewScreen(new LanguageChoiceScreen(title));
        }
    }
}
