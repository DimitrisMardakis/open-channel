package dev.openchannel.client;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.network.RadioPayloads;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.radio.FrequencyInput;
import dev.openchannel.radio.RadioPresets;
import dev.openchannel.radio.RadioState;
import dev.openchannel.radio.RadioTarget;
import dev.openchannel.radio.ScrambleCode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public class FrequencyScreen extends Screen {
    private static final int PANEL_WIDTH = 176;
    private static final int PANEL_HEIGHT = 146;
    private static final int DISPLAY_TOP = 18;
    private static final int DISPLAY_HEIGHT = 30;
    private static final int PRESET_TOP = 64;
    private static final int PRESET_HEIGHT = 20;
    private static final int PRESET_GAP = 3;
    private static final int CODE_TOP = 90;
    private static final int CODE_SIZE = 18;

    private static final int COLOR_PANEL = 0xFFC6C6C6;
    private static final int COLOR_HIGHLIGHT = 0xFFFFFFFF;
    private static final int COLOR_SHADOW = 0xFF555555;
    private static final int COLOR_OUTLINE = 0xFF000000;
    private static final int COLOR_SLOT = 0xFF8B8B8B;
    private static final int COLOR_SLOT_SHADOW = 0xFF373737;
    private static final int COLOR_SLOT_HOVER = 0x80FFFFFF;

    private static final int COLOR_LABEL = 0xFF404040;
    private static final int COLOR_LABEL_INVALID = 0xFFAA0000;
    private static final int COLOR_DIGITS = 0xFFFFFFFF;
    private static final int COLOR_DIGITS_INVALID = 0xFFFF5555;
    private static final int COLOR_PRESET_ACTIVE = 0xFFFFFF55;
    private static final int COLOR_PRESET_EMPTY = 0xFF555555;

    private final RadioTarget target;
    private final Supplier<RadioState> view;
    private final FrequencyBand band;
    private final FrequencyInput input;
    private boolean typed;
    private Button setButton;
    @Nullable
    private Button powerButton;
    @Nullable
    private ScrambleCode code;
    private boolean codeTurned;

    public FrequencyScreen(RadioTarget target, Supplier<RadioState> view) {
        super(Component.translatable("screen.openchannel.frequency"));
        this.target = target;
        this.view = view;
        this.band = OpenChannelConfig.bandOrDefault();
        this.input = new FrequencyInput(band.wholeDigits());
    }

    private int left() { return (width - PANEL_WIDTH) / 2; }
    private int top() { return (height - PANEL_HEIGHT) / 2; }

    @Nullable
    private RadioState radio() {
        return view.get();
    }

    private Frequency currentFrequency(RadioState radio) {
        return band.clamp(radio.storedFrequency());
    }

    @Override
    protected void init() {
        int slotWidth = (PANEL_WIDTH - 14 - PRESET_GAP * (RadioPresets.SLOTS - 1)) / RadioPresets.SLOTS;
        for (int slot = 0; slot < RadioPresets.SLOTS; slot++) {
            addRenderableWidget(new PresetSlot(left() + 7 + slot * (slotWidth + PRESET_GAP), top() + PRESET_TOP,
                    slotWidth, PRESET_HEIGHT, slot));
        }

        for (int wheel = 0; wheel < ScrambleCode.WHEELS; wheel++) {
            addRenderableWidget(new CodeWheel(left() + PANEL_WIDTH - 7 - (ScrambleCode.WHEELS - wheel) * CODE_SIZE,
                    top() + CODE_TOP, wheel));
        }
        if (code == null) PacketDistributor.sendToServer(new RadioPayloads.AskCode(target));

        boolean placed = !(target instanceof RadioTarget.Carried);
        int buttons = placed ? 3 : 2;
        int buttonGap = 4;
        int buttonWidth = (PANEL_WIDTH - 16 - buttonGap * (buttons - 1)) / buttons;
        int buttonY = top() + PANEL_HEIGHT - 28;
        int buttonX = left() + 8;
        setButton = addRenderableWidget(Button.builder(Component.translatable("screen.openchannel.set"), b -> confirm())
                .bounds(buttonX, buttonY, buttonWidth, 20).build());
        if (placed) {
            buttonX += buttonWidth + buttonGap;
            powerButton = addRenderableWidget(Button.builder(Component.empty(), b -> togglePower())
                    .bounds(buttonX, buttonY, buttonWidth, 20).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(left() + PANEL_WIDTH - 8 - buttonWidth, buttonY, buttonWidth, 20).build());
        updateButtons();
    }

    public void showCode(UUID radioId, ScrambleCode code) {
        if (radioId.equals(target.radioId()) && !codeTurned) this.code = code;
    }

    private void sendCode() {
        if (code == null || !codeTurned) return;
        codeTurned = false;
        PacketDistributor.sendToServer(new RadioPayloads.SetCode(target, code));
    }

    @Override
    public void removed() {
        sendCode();
        super.removed();
    }

    private boolean inputValid() {
        return band.contains(input.frequency());
    }

    private void updateButtons() {
        if (setButton != null) setButton.active = inputValid();
        RadioState radio = radio();
        if (powerButton != null && radio != null) {
            powerButton.setMessage(Component.translatable(radio.isOn() ? "screen.openchannel.turn_off" : "screen.openchannel.turn_on"));
        }
    }

    private void confirm() {
        if (!inputValid()) return;
        PacketDistributor.sendToServer(new RadioPayloads.SetFrequency(target, input.frequency()));
        onClose();
    }

    private void togglePower() {
        RadioState radio = radio();
        if (radio != null) PacketDistributor.sendToServer(new RadioPayloads.SetPower(target, !radio.isOn()));
    }

    private void edited() {
        typed = true;
        updateButtons();
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        if (character >= '0' && character <= '9') {
            input.typeDigit(character - '0');
            edited();
            return true;
        }
        return super.charTyped(character, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                confirm();
                return true;
            }
            case GLFW.GLFW_KEY_BACKSPACE -> {
                input.backspace();
                edited();
                return true;
            }
            case GLFW.GLFW_KEY_DELETE -> {
                input.clear();
                edited();
                return true;
            }
            default -> {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
        int x = left(), y = top();
        drawContainerPanel(graphics, x, y, PANEL_WIDTH, PANEL_HEIGHT);
        drawRecessed(graphics, x + 7, y + DISPLAY_TOP, PANEL_WIDTH - 14, DISPLAY_HEIGHT);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        int centerX = x + PANEL_WIDTH / 2;

        graphics.drawString(font, title, centerX - font.width(title) / 2, y + 6, COLOR_LABEL, false);

        RadioState radio = radio();
        Frequency shown = inputValid() ? input.frequency() : radio == null ? null : currentFrequency(radio);
        String digits = inputValid() && shown != null ? BandPlan.DEFAULT.display(shown) : input.display();
        float scale = 2.0f;
        graphics.pose().pushPose();
        graphics.pose().translate(centerX - font.width(digits) * scale / 2f + 1,
                y + DISPLAY_TOP + (DISPLAY_HEIGHT - font.lineHeight * scale) / 2f + 1, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, digits, 0, 0, inputValid() ? COLOR_DIGITS : COLOR_DIGITS_INVALID, true);
        graphics.pose().popPose();

        Component info = inputValid()
                ? Component.translatable("screen.openchannel.current",
                        radio == null ? "-" : BandPlan.DEFAULT.display(currentFrequency(radio)))
                : Component.translatable("screen.openchannel.band", BandPlan.DEFAULT.format(band.minimum()),
                BandPlan.DEFAULT.format(band.maximum()));
        graphics.drawString(font, info, centerX - font.width(info) / 2, y + DISPLAY_TOP + DISPLAY_HEIGHT + 4,
                inputValid() ? COLOR_LABEL : COLOR_LABEL_INVALID, false);
        graphics.drawString(font, Component.translatable("screen.openchannel.scrambler"), x + 8,
                y + CODE_TOP + (CODE_SIZE - font.lineHeight) / 2 + 1, COLOR_LABEL, false);
    }

    @Override
    public void tick() {
        if (radio() == null) {
            onClose();
            return;
        }
        updateButtons();
        sendCode();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static void drawContainerPanel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 2, y, x + w - 2, y + 1, COLOR_OUTLINE);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, COLOR_OUTLINE);
        g.fill(x, y + 2, x + 1, y + h - 2, COLOR_OUTLINE);
        g.fill(x + w - 1, y + 2, x + w, y + h - 2, COLOR_OUTLINE);
        g.fill(x + 1, y + 1, x + 2, y + 2, COLOR_OUTLINE);
        g.fill(x + w - 2, y + 1, x + w - 1, y + 2, COLOR_OUTLINE);
        g.fill(x + 1, y + h - 2, x + 2, y + h - 1, COLOR_OUTLINE);
        g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, COLOR_OUTLINE);
        g.fill(x + 2, y + 1, x + w - 2, y + h - 1, COLOR_PANEL);
        g.fill(x + 1, y + 2, x + w - 1, y + h - 2, COLOR_PANEL);
        g.fill(x + 2, y + 1, x + w - 3, y + 3, COLOR_HIGHLIGHT);
        g.fill(x + 1, y + 2, x + 3, y + h - 3, COLOR_HIGHLIGHT);
        g.fill(x + 3, y + h - 3, x + w - 2, y + h - 1, COLOR_SHADOW);
        g.fill(x + w - 3, y + 3, x + w - 1, y + h - 2, COLOR_SHADOW);
    }

    private static void drawRecessed(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, COLOR_SLOT);
        g.fill(x, y, x + w - 1, y + 1, COLOR_SLOT_SHADOW);
        g.fill(x, y, x + 1, y + h - 1, COLOR_SLOT_SHADOW);
        g.fill(x + 1, y + h - 1, x + w, y + h, COLOR_HIGHLIGHT);
        g.fill(x + w - 1, y + 1, x + w, y + h, COLOR_HIGHLIGHT);
    }

    private final class CodeWheel extends AbstractWidget {
        private final int wheel;

        CodeWheel(int x, int y, int wheel) {
            super(x, y, CODE_SIZE, CODE_SIZE, Component.translatable("screen.openchannel.scrambler"));
            this.wheel = wheel;
            setTooltip(Tooltip.create(Component.translatable("screen.openchannel.scrambler_hint")));
        }

        private boolean turn(int steps) {
            if (code == null || steps == 0) return false;
            code = code.turned(wheel, steps);
            codeTurned = true;
            playDownSound(Minecraft.getInstance().getSoundManager());
            return true;
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            drawRecessed(graphics, getX(), getY(), width, height);
            if (isHovered()) graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 1, COLOR_SLOT_HOVER);
            String text = code == null ? "-" : Integer.toString(code.digit(wheel));
            graphics.drawString(font, text, getX() + (width - font.width(text)) / 2 + 1,
                    getY() + (height - font.lineHeight) / 2 + 1,
                    code == null || code.isNone() ? COLOR_PRESET_EMPTY : COLOR_DIGITS, code != null && !code.isNone());
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!active || !visible || !isMouseOver(mouseX, mouseY)) return false;
            return button == GLFW.GLFW_MOUSE_BUTTON_LEFT ? turn(1)
                    : button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && turn(-1);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
            return isMouseOver(mouseX, mouseY) && turn((int) Math.signum(scrollY));
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    private final class PresetSlot extends AbstractWidget {
        private final int slot;
        private Component lastTooltip;

        PresetSlot(int x, int y, int width, int height, int slot) {
            super(x, y, width, height, Component.translatable("screen.openchannel.preset", slot + 1));
            this.slot = slot;
        }

        private Optional<Frequency> saved() {
            RadioState radio = radio();
            return radio == null ? Optional.empty() : radio.presets().get(slot);
        }

        private Optional<Frequency> toSave() {
            if (typed) return inputValid() ? Optional.of(input.frequency()) : Optional.empty();
            RadioState radio = radio();
            return radio == null ? Optional.empty() : Optional.of(currentFrequency(radio));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            drawRecessed(graphics, getX(), getY(), width, height);
            if (isHovered()) graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 1, COLOR_SLOT_HOVER);

            Optional<Frequency> saved = saved();
            RadioState radio = radio();
            boolean tunedHere = saved.isPresent() && radio != null && saved.get().equals(currentFrequency(radio));
            String text = saved.map(BandPlan.DEFAULT::formatNumber).orElse("-");
            int color = saved.isEmpty() ? COLOR_PRESET_EMPTY : tunedHere ? COLOR_PRESET_ACTIVE : COLOR_DIGITS;
            graphics.drawString(font, text, getX() + (width - font.width(text)) / 2 + 1,
                    getY() + (height - font.lineHeight) / 2 + 1, color, saved.isPresent());

            updateTooltip(saved);
        }

        private void updateTooltip(Optional<Frequency> saved) {
            String save = toSave().map(BandPlan.DEFAULT::display).orElse("-");
            Component tooltip = saved.isPresent()
                    ? Component.translatable("screen.openchannel.preset_filled", slot + 1,
                    BandPlan.DEFAULT.display(saved.get()), save)
                    : Component.translatable("screen.openchannel.preset_empty", slot + 1, save);
            if (!tooltip.equals(lastTooltip)) {
                setTooltip(Tooltip.create(tooltip));
                lastTooltip = tooltip;
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!active || !visible || !isMouseOver(mouseX, mouseY)) return false;
            Optional<Frequency> saved = saved();

            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                if (saved.isEmpty()) return false;
                PacketDistributor.sendToServer(new RadioPayloads.SetPreset(target, slot, Optional.empty()));
            } else if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                if (saved.isPresent() && !Screen.hasShiftDown()) {
                    PacketDistributor.sendToServer(new RadioPayloads.SetFrequency(target, saved.get()));
                    playDownSound(Minecraft.getInstance().getSoundManager());
                    onClose();
                    return true;
                }
                Optional<Frequency> value = toSave();
                if (value.isEmpty()) return false;
                PacketDistributor.sendToServer(new RadioPayloads.SetPreset(target, slot, value));
            } else {
                return false;
            }
            playDownSound(Minecraft.getInstance().getSoundManager());
            return true;
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
