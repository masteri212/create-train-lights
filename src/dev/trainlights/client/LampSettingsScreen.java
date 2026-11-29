package dev.trainlights.client;

import dev.trainlights.LampSettings;
import dev.trainlights.LampType;
import dev.trainlights.TrainLampBlock;
import dev.trainlights.TrainLampBlockEntity;
import dev.trainlights.UpdateLampPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.Function;

/**
 * Lamp settings. Edits preview live on the lamp; Done sends them to the server, Cancel/Esc restores the old values.
 */
public class LampSettingsScreen extends Screen {
    private record Preset(String name, int color) {
    }

    private static final Preset[] PRESETS = {
            new Preset("Warm white", 0xFFEDD0),
            new Preset("Halogen", 0xFFF6E8),
            new Preset("Cool LED", 0xDDEBFF),
            new Preset("Sodium", 0xFFB347),
            new Preset("Red", 0xFF1A10),
            new Preset("Amber", 0xFF8C14),
            new Preset("Green", 0x2CFF5A),
            new Preset("Blue", 0x3C78FF),
    };

    private final TrainLampBlockEntity lamp;
    private final LampType type;
    private final LampSettings original;
    private final LampSettings edit;
    private boolean saved;
    private int presetIndex = -1;

    public LampSettingsScreen(TrainLampBlockEntity lamp) {
        super(Component.translatable("screen.trainlights.settings"));
        this.lamp = lamp;
        this.type = lamp.getBlockState().getBlock() instanceof TrainLampBlock b ? b.type : LampType.HEADLIGHT;
        this.original = lamp.getSettings().copy();
        this.edit = lamp.getSettings().copy();
    }

    @Override
    protected void init() {
        int colW = 150;
        int gap = 6;
        int left = width / 2 - colW - gap / 2;
        int right = width / 2 + gap / 2;
        int y = Math.max(28, height / 2 - 124);
        int row = 24;

        addRenderableWidget(slider(left, y, colW, "Red", 0, 255, () -> (edit.color >> 16) & 0xFF,
                v -> edit.color = (edit.color & 0x00FFFF) | ((int) Math.round(v) << 16), v -> String.valueOf((int) Math.round(v))));
        addRenderableWidget(slider(right, y, colW, "Brightness", 0.1, 6, () -> edit.brightness,
                v -> edit.brightness = (float) v, v -> String.format("%.2f", v)));
        y += row;
        addRenderableWidget(slider(left, y, colW, "Green", 0, 255, () -> (edit.color >> 8) & 0xFF,
                v -> edit.color = (edit.color & 0xFF00FF) | ((int) Math.round(v) << 8), v -> String.valueOf((int) Math.round(v))));
        addRenderableWidget(slider(right, y, colW, "Range", 2, LampSettings.MAX_RANGE, () -> edit.range,
                v -> edit.range = (float) v, v -> Math.round(v) + " blocks"));
        y += row;
        addRenderableWidget(slider(left, y, colW, "Blue", 0, 255, () -> edit.color & 0xFF,
                v -> edit.color = (edit.color & 0xFFFF00) | (int) Math.round(v), v -> String.valueOf((int) Math.round(v))));
        addRenderableWidget(slider(right, y, colW, "Cone angle", 2, 85, () -> edit.cone,
                v -> edit.cone = (float) v, v -> Math.round(v) + "°"));
        y += row;
        addRenderableWidget(Button.builder(presetLabel(), b -> {
            presetIndex = (presetIndex + 1) % PRESETS.length;
            edit.color = PRESETS[presetIndex].color;
            preview();
            rebuildWidgets();
        }).bounds(left, y, colW, 20).build());
        addRenderableWidget(slider(right, y, colW, "Edge softness", 0, 40, () -> edit.softness,
                v -> edit.softness = (float) v, v -> Math.round(v) + "°"));
        y += row;
        addRenderableWidget(slider(left, y, colW, "Beam strength", 0, 1, () -> edit.beam,
                v -> edit.beam = (float) v, v -> Math.round(v * 100) + "%"));
        addRenderableWidget(slider(right, y, colW, "Beam length", 0, 128, () -> edit.beamLength,
                v -> edit.beamLength = (float) v, v -> Math.round(v) + " blocks"));
        y += row;
        addRenderableWidget(slider(left, y, colW, "Lens glow", 0, 3, () -> edit.glow,
                v -> edit.glow = (float) v, v -> String.format("%.2f", v)));
        addRenderableWidget(Button.builder(farLabel(), b -> {
            edit.farLighting = !edit.farLighting;
            b.setMessage(farLabel());
            preview();
        }).bounds(right, y, colW, 20).build());
        y += row;
        addRenderableWidget(Button.builder(nightLabel(), b -> {
            edit.nightOnly = !edit.nightOnly;
            b.setMessage(nightLabel());
            preview();
        }).bounds(left, y, colW * 2 + gap, 20).build());
        y += row + 8;

        int bw = (colW * 2 + gap - 2 * gap) / 3;
        addRenderableWidget(Button.builder(Component.literal("Reset"), b -> {
            edit.set(LampSettings.defaults(type));
            presetIndex = -1;
            preview();
            rebuildWidgets();
        }).bounds(left, y, bw, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose()).bounds(left + bw + gap, y, bw, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> {
            saved = true;
            edit.clamp();
            var tag = edit.save();
            PacketDistributor.sendToServer(new UpdateLampPayload(lamp.getBlockPos(), tag));
            onClose();
        }).bounds(left + 2 * (bw + gap), y, bw, 20).build());
    }

    private Component presetLabel() {
        return Component.literal("Preset: " + (presetIndex < 0 ? "Custom" : PRESETS[presetIndex].name));
    }

    private Component nightLabel() {
        return Component.literal("Night only: " + (edit.nightOnly ? "On" : "Off"));
    }

    private Component farLabel() {
        return Component.literal("Light DH terrain: " + (edit.farLighting ? "On" : "Off"));
    }

    private void preview() {
        lamp.getSettings().set(edit);
    }

    @Override
    public void removed() {
        if (!saved) {
            lamp.getSettings().set(original);
        }
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int top = Math.max(28, height / 2 - 124);
        g.drawCenteredString(font, Component.translatable("block.trainlights." + blockName()).append(" settings"), width / 2, top - 18, 0xFFFFFF);
        // Colour swatch
        int sx = width / 2 - 153 - 26;
        g.fill(sx - 1, top - 1, sx + 21, top + 69, 0xFF000000);
        g.fill(sx, top, sx + 20, top + 68, 0xFF000000 | edit.color);
        g.drawCenteredString(font, Component.literal("Sneak + right-click the lamp to switch it on/off"), width / 2, height - 16, 0xA0A0A0);
    }

    private String blockName() {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(lamp.getBlockState().getBlock()).getPath();
    }

    private Slider slider(int x, int y, int w, String label, double min, double max, DoubleSupplier get,
                          java.util.function.DoubleConsumer set, Function<Double, String> fmt) {
        return new Slider(x, y, w, label, min, max, get.getAsDouble(), v -> {
            set.accept(v);
            presetIndex = label.equals("Red") || label.equals("Green") || label.equals("Blue") ? -1 : presetIndex;
            preview();
        }, fmt);
    }

    private static final class Slider extends AbstractSliderButton {
        private final String label;
        private final double min, max;
        private final java.util.function.DoubleConsumer onChange;
        private final Function<Double, String> fmt;

        Slider(int x, int y, int w, String label, double min, double max, double current,
               java.util.function.DoubleConsumer onChange, Function<Double, String> fmt) {
            super(x, y, w, 20, Component.empty(), Mth.clamp((current - min) / (max - min), 0, 1));
            this.label = label;
            this.min = min;
            this.max = max;
            this.onChange = onChange;
            this.fmt = fmt;
            updateMessage();
        }

        private double real() {
            return min + (max - min) * value;
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(label + ": " + fmt.apply(real())));
        }

        @Override
        protected void applyValue() {
            onChange.accept(real());
        }
    }
}
