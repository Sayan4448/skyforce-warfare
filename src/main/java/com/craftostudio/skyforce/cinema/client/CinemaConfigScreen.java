package com.craftostudio.skyforce.cinema.client;

import com.craftostudio.skyforce.client.lang.LanguageChoiceScreen;
import com.craftostudio.skyforce.config.SkyClientConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.controls.KeyBindsScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;
import org.jetbrains.annotations.Nullable;

/**
 * Mods > SkyForce Warfare > Config, or the settings key (O): every client option of {@link SkyClientConfig}, in tabs,
 * saved as soon as it changes.
 */
public class CinemaConfigScreen extends Screen {
    private static final int BUTTON_WIDTH = 260, BUTTON_HEIGHT = 20, SPACING = 24, TOP = 58;
    // {key suffix, English label}
    private static final String[][] TABS = {{"cinematics", "Cinematics"}, {"effects", "Effects"}, {"explosions", "Explosions"},
            {"controls", "Controls"}, {"sounds", "Sounds"}, {"language", "Language"}};

    @Nullable private final Screen parent;
    private int tab;
    private int row;

    public CinemaConfigScreen(@Nullable Screen parent) {
        super(Component.translatableWithFallback("config.skyforce.title", "SkyForce Warfare: settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int tabWidth = Math.min(76, (width - 8) / TABS.length);
        int left = width / 2 - tabWidth * TABS.length / 2;
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            Button button = Button.builder(Component.translatableWithFallback("config.skyforce.tab." + TABS[i][0], TABS[i][1]), b -> {
                tab = index;
                rebuildWidgets();
            }).bounds(left + i * tabWidth, 30, tabWidth - 2, BUTTON_HEIGHT).build();
            button.active = i != tab;
            addRenderableWidget(button);
        }
        row = 0;
        switch (tab) {
            case 0 -> {
                toggle(SkyClientConfig.CINEMATIC_ORBITAL, "cinematic_orbital", "Orbital strike cinematic",
                        "The player who fires sees the satellite charge in space, then the impact.");
                toggle(SkyClientConfig.CINEMATIC_AIRSTRIKE, "cinematic_airstrike", "Airstrike cinematic",
                        "The caller watches the plane arrive, the bomb fall and the impact.");
                toggle(SkyClientConfig.CINEMATIC_SPACE, "cinematic_space", "Space weapon cinematics",
                        "The player who fires a space remote watches it from space, then the impact (never inside the blast zone).");
                toggle(SkyClientConfig.CINEMATIC_NUKE, "cinematic_nuke", "Nuclear bomb cinematic",
                        "The player who drops the nuclear bomb watches it fall and go off.");
                toggle(SkyClientConfig.CINEMATIC_LAUNCHER, "cinematic_launcher", "Missile launcher cinematic",
                        "The player who fires the missile launcher follows the missile to its target.");
                toggle(SkyClientConfig.CINEMATIC_ALIENS, "cinematic_aliens", "Alien invasion cinematic",
                        "The player who calls the invasion watches the wormhole open.");
            }
            case 1 -> toggle(SkyClientConfig.DISTORTION, "distortion", "Space distortion",
                    "The wormhole and the black hole really bend the picture behind them. Switched off by itself with a shader pack.");
            case 2 -> {
                toggle(SkyClientConfig.BLAST_EFFECTS, "blast_effects", "Blast effects",
                        "White flash, blurred view and ringing ears when a big explosion goes off near you.");
                toggle(SkyClientConfig.SCREEN_SHAKE, "screen_shake", "Screen shake", "The camera shakes near big explosions.");
            }
            case 3 -> {
                toggle(SkyClientConfig.ROLL_ARROWS, "roll_arrows", "Roll with the arrow keys",
                        "Off: left/right bank and turn the jet. On: left/right turn it flat, the arrow keys roll and pitch. "
                                + "Barrel roll and auto-landing work either way.");
                button(Component.translatableWithFallback("config.skyforce.keys", "Key bindings..."), () -> {
                    if (minecraft != null) minecraft.setScreen(new KeyBindsScreen(this, minecraft.options));
                });
            }
            case 4 -> toggle(SkyClientConfig.COCKPIT_MUFFLE, "cockpit_muffle", "Muffled cockpit",
                    "In a plane or helicopter seen in first person, the outside sounds are muffled.");
            default -> {
                button(Component.literal("Français"), () -> LanguageChoiceScreen.apply("fr_fr"));
                button(Component.literal("English"), () -> LanguageChoiceScreen.apply("en_us"));
            }
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(width / 2 - 100, Math.min(height - 28, TOP + 7 * SPACING), 200, BUTTON_HEIGHT).build());
    }

    private void button(Component label, Runnable action) {
        addRenderableWidget(Button.builder(label, b -> action.run())
                .bounds(width / 2 - BUTTON_WIDTH / 2, TOP + row++ * SPACING, BUTTON_WIDTH, BUTTON_HEIGHT).build());
    }

    private void toggle(ForgeConfigSpec.BooleanValue value, String id, String label, String tooltip) {
        String key = "config.skyforce." + id;
        Tooltip tip = Tooltip.create(Component.translatableWithFallback(key + ".tooltip", tooltip));
        addRenderableWidget(CycleButton.onOffBuilder(SkyClientConfig.on(value))
                .withTooltip(v -> tip)
                .create(width / 2 - BUTTON_WIDTH / 2, TOP + row++ * SPACING, BUTTON_WIDTH, BUTTON_HEIGHT,
                        Component.translatableWithFallback(key, label), (button, on) -> {
                            try {
                                value.set(on);
                                value.save();
                            } catch (IllegalStateException notLoaded) {
                                // config file not loaded yet: nothing to save
                            }
                        }));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }
}
