package com.craftostudio.skyforce.cinema.client;

import com.craftostudio.skyforce.config.SkyClientConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;
import org.jetbrains.annotations.Nullable;

/** Mods > SkyForce Warfare > Config: the client options of {@link SkyClientConfig}, saved as soon as they change. */
public class CinemaConfigScreen extends Screen {
    private static final int BUTTON_WIDTH = 260, BUTTON_HEIGHT = 20, SPACING = 24;

    @Nullable private final Screen parent;

    public CinemaConfigScreen(@Nullable Screen parent) {
        super(Component.translatableWithFallback("config.skyforce.title", "SkyForce Warfare: settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int x = width / 2 - BUTTON_WIDTH / 2;
        int y = height / 4;
        addRenderableWidget(toggle(x, y, SkyClientConfig.CINEMATIC_ORBITAL, "config.skyforce.cinematic_orbital",
                "Orbital strike cinematic", "The player who fires sees the satellite charge in space, then the impact."));
        addRenderableWidget(toggle(x, y + SPACING, SkyClientConfig.CINEMATIC_AIRSTRIKE, "config.skyforce.cinematic_airstrike",
                "Airstrike cinematic", "The caller watches the plane arrive, the bomb fall and the impact."));
        addRenderableWidget(toggle(x, y + 2 * SPACING, SkyClientConfig.SCREEN_SHAKE, "config.skyforce.screen_shake",
                "Screen shake", "The camera shakes near big explosions."));
        addRenderableWidget(toggle(x, y + 3 * SPACING, SkyClientConfig.CINEMATIC_SPACE, "config.skyforce.cinematic_space",
                "Space weapon cinematics",
                "The player who fires a space remote watches it from space, then the impact (never inside the blast zone)."));
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(width / 2 - 100, y + 5 * SPACING, 200, BUTTON_HEIGHT).build());
    }

    private static CycleButton<Boolean> toggle(int x, int y, ForgeConfigSpec.BooleanValue value, String key,
                                               String label, String tooltip) {
        Tooltip tip = Tooltip.create(Component.translatableWithFallback(key + ".tooltip", tooltip));
        return CycleButton.onOffBuilder(read(value))
                .withTooltip(v -> tip)
                .create(x, y, BUTTON_WIDTH, BUTTON_HEIGHT, Component.translatableWithFallback(key, label), (button, on) -> {
                    try {
                        value.set(on);
                        value.save();
                    } catch (IllegalStateException notLoaded) {
                        // config file not loaded yet: nothing to save
                    }
                });
    }

    private static boolean read(ForgeConfigSpec.BooleanValue value) {
        try {
            return value.get();
        } catch (IllegalStateException notLoaded) {
            return value.getDefault();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, height / 4 - 28, 0xFFFFFF);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }
}
