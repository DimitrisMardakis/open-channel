package dev.openchannel.client;

import dev.openchannel.network.AntennaPayloads;
import dev.openchannel.radio.AntennaView;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.AntennaMode;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

public class AntennaScreen extends Screen {
    private static final int PANEL_WIDTH = 248;
    private static final int PANEL_HEIGHT = 222;

    private static final int COLOR_PANEL = 0xFFC6C6C6;
    private static final int COLOR_HIGHLIGHT = 0xFFFFFFFF;
    private static final int COLOR_SHADOW = 0xFF555555;
    private static final int COLOR_OUTLINE = 0xFF000000;
    private static final int COLOR_SLOT = 0xFF8B8B8B;
    private static final int COLOR_SLOT_SHADOW = 0xFF373737;
    private static final int COLOR_LABEL = 0xFF404040;
    private static final int COLOR_WHITE = 0xFFFFFFFF;
    private static final int COLOR_DIM = 0xFFA0A0A0;

    private AntennaView view;
    private int left;
    private int top;
    @Nullable private EditBox nameBox;
    @Nullable private EditBox keyBox;
    @Nullable private EditBox frequencyBox;
    private int scroll;

    public AntennaScreen(AntennaView view) {
        super(Component.translatable("screen.openchannel.antenna"));
        this.view = view;
    }

    public void update(AntennaView fresh) {
        boolean sameAntenna = fresh.at().equals(view.at());
        this.view = fresh;
        if (!sameAntenna) {
            scroll = 0;
            rebuildWidgets();
            return;
        }
        if (nameBox != null && !nameBox.isFocused()) nameBox.setValue(fresh.name());
        if (keyBox != null && !keyBox.isFocused()) keyBox.setValue(fresh.key());
        rebuildWidgets();
    }

    public AntennaView view() {
        return view;
    }

    @Override
    protected void init() {
        left = (width - PANEL_WIDTH) / 2;
        top = (height - PANEL_HEIGHT) / 2;
        boolean may = view.mayChange();

        String typedName = nameBox != null ? nameBox.getValue() : view.name();
        nameBox = new EditBox(font, left + 56, top + 18, PANEL_WIDTH - 72, 16,
                Component.translatable("screen.openchannel.antenna_name"));
        nameBox.setMaxLength(32);
        nameBox.setValue(typedName);
        nameBox.setEditable(may);
        nameBox.setResponder(name -> {});
        addRenderableWidget(nameBox);

        int modeTop = top + 40;
        int modeWidth = (PANEL_WIDTH - 16) / AntennaMode.values().length;
        for (AntennaMode mode : AntennaMode.values()) {
            int index = mode.ordinal();
            Button button = Button.builder(Component.translatable(mode.translationKey()), b -> send(
                            new AntennaPayloads.SetMode(view.at(), mode)))
                    .bounds(left + 8 + index * modeWidth, modeTop, modeWidth - 2, 18)
                    .tooltip(Tooltip.create(Component.translatable(mode.translationKey() + ".hint")))
                    .build();
            button.active = may && view.mode() != mode;
            addRenderableWidget(button);
        }

        int passTop = top + 62;
        Button everything = Button.builder(Component.translatable(view.passesEverything()
                        ? "screen.openchannel.antenna_passes_everything"
                        : "screen.openchannel.antenna_passes_listed"),
                        b -> send(new AntennaPayloads.SetEverything(view.at(), !view.passesEverything())))
                .bounds(left + 8, passTop, 118, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.openchannel.antenna_passes_hint")))
                .build();
        everything.active = may;
        addRenderableWidget(everything);

        String typedFrequency = frequencyBox != null ? frequencyBox.getValue() : "";
        frequencyBox = new EditBox(font, left + 130, passTop + 1, 70, 16,
                Component.translatable("screen.openchannel.antenna_frequency"));
        frequencyBox.setMaxLength(6);
        frequencyBox.setValue(typedFrequency);
        frequencyBox.setEditable(may && !view.passesEverything());
        addRenderableWidget(frequencyBox);

        Button add = Button.builder(Component.literal("+"), b -> addTypedFrequency())
                .bounds(left + 204, passTop, 18, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.openchannel.antenna_add_hint")))
                .build();
        add.active = may && !view.passesEverything();
        addRenderableWidget(add);

        Button check = Button.builder(Component.translatable("screen.openchannel.antenna_check"),
                        b -> send(new AntennaPayloads.CheckStructure(view.at())))
                .bounds(left + 224, passTop, 16, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.openchannel.antenna_check_hint")))
                .build();
        addRenderableWidget(check);

        String typedKey = keyBox != null ? keyBox.getValue() : view.key();
        keyBox = new EditBox(font, left + 40, top + PANEL_HEIGHT - 46, 120, 16,
                Component.translatable("screen.openchannel.antenna_key"));
        keyBox.setMaxLength(32);
        keyBox.setValue(typedKey);
        keyBox.setEditable(may);
        addRenderableWidget(keyBox);

        Button lock = Button.builder(Component.translatable(view.locked()
                        ? "screen.openchannel.antenna_locked"
                        : "screen.openchannel.antenna_open"),
                        b -> send(new AntennaPayloads.SetLocked(view.at(), !view.locked())))
                .bounds(left + 166, top + PANEL_HEIGHT - 47, 74, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.openchannel.antenna_lock_hint")))
                .build();
        lock.active = may;
        addRenderableWidget(lock);

        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(left + PANEL_WIDTH / 2 - 50, top + PANEL_HEIGHT - 24, 100, 18).build());
    }

    private void addTypedFrequency() {
        if (frequencyBox == null) return;
        java.util.Optional<Frequency> frequency = Frequency.parse(frequencyBox.getValue());
        if (frequency.isEmpty()) return;
        send(new AntennaPayloads.ToggleFrequency(view.at(), frequency.get()));
        frequencyBox.setValue("");
    }

    private void send(net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        PacketDistributor.sendToServer(payload);
        if (nameBox != null && !nameBox.getValue().equals(view.name())) commitName();
    }

    private void commitName() {
        if (nameBox != null && !nameBox.getValue().equals(view.name())) {
            PacketDistributor.sendToServer(new AntennaPayloads.Rename(view.at(), nameBox.getValue()));
        }
    }

    private void commitKey() {
        if (keyBox != null && !keyBox.getValue().equals(view.key())) {
            PacketDistributor.sendToServer(new AntennaPayloads.SetKey(view.at(), keyBox.getValue()));
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        panel(graphics, left, top, PANEL_WIDTH, PANEL_HEIGHT);
        super.render(graphics, mouseX, mouseY, partialTick);

        graphics.drawString(font, title, left + 8, top + 6, COLOR_LABEL, false);
        graphics.drawString(font, Component.translatable("screen.openchannel.antenna_name"), left + 8, top + 22,
                COLOR_LABEL, false);
        graphics.drawString(font, Component.translatable("screen.openchannel.antenna_key"), left + 8,
                top + PANEL_HEIGHT - 42, COLOR_LABEL, false);

        Component mast = switch (view.structure()) {
            case GONE -> Component.translatable("structure.openchannel.gone").withStyle(ChatFormatting.DARK_RED);
            case NO_MAST -> Component.translatable("structure.openchannel.no_mast").withStyle(ChatFormatting.DARK_RED);
            case NEEDS_STAY -> Component.translatable("structure.openchannel.needs_stay", view.mastBlocks())
                    .withStyle(ChatFormatting.GOLD);
            case GOOD -> Component.translatable("screen.openchannel.antenna_mast", view.mastBlocks(),
                            Component.translatable(view.feeder().translationKey()),
                            String.format(Locale.ROOT, "%.1f", view.gainDb()), blocks(view.fullQualityBlocks()))
                    .withStyle(view.mastBlocks() > view.feeder().bestMastBlocks()
                            ? ChatFormatting.GOLD : ChatFormatting.RESET);
        };
        graphics.drawString(font, mast, left + 8, top + 84, COLOR_LABEL, false);

        if (!view.canRelay() && view.mode().carriesOnward() && view.structure() != AntennaView.Structure.GONE) {
            graphics.drawString(font, Component.translatable("screen.openchannel.antenna_half_duplex")
                    .withStyle(ChatFormatting.GOLD), left + 8, top + 95, COLOR_LABEL, false);
        }

        listHeading(graphics);
        neighbours(graphics, mouseX, mouseY);
    }

    private void listHeading(GuiGraphics graphics) {
        int listTop = top + 98;
        slot(graphics, left + 8, listTop, PANEL_WIDTH - 16, PANEL_HEIGHT - 150);
        graphics.drawString(font, Component.translatable("screen.openchannel.antenna_connected",
                view.neighbours().size()), left + 12, listTop - 10, COLOR_LABEL, false);
    }

    private void neighbours(GuiGraphics graphics, int mouseX, int mouseY) {
        int listTop = top + 98;
        int listHeight = PANEL_HEIGHT - 150;
        int rows = listHeight / 12;
        if (view.neighbours().isEmpty()) {
            graphics.drawString(font, Component.translatable(view.mode() == AntennaMode.OFF
                            ? "screen.openchannel.antenna_switched_off"
                            : "screen.openchannel.antenna_alone"),
                    left + 14, listTop + 5, COLOR_DIM, false);
            return;
        }
        scroll = Math.clamp(scroll, 0, Math.max(0, view.neighbours().size() - rows));
        for (int row = 0; row < rows && row + scroll < view.neighbours().size(); row++) {
            AntennaView.Neighbour one = view.neighbours().get(row + scroll);
            int y = listTop + 3 + row * 12;
            String name = one.name().isBlank()
                    ? Component.translatable("screen.openchannel.antenna_unnamed").getString()
                    : one.name();
            graphics.drawString(font, font.plainSubstrByWidth(name, 118), left + 14, y, COLOR_WHITE, false);
            graphics.drawString(font, blocks(one.distanceBlocks()), left + 140, y, COLOR_DIM, false);
            String percent = Math.round(one.quality() * 100) + "%";
            graphics.drawString(font, Component.literal(percent).withStyle(strengthColour(one.quality())),
                    left + PANEL_WIDTH - 20 - font.width(percent), y, COLOR_WHITE, false);
        }
    }

    private static ChatFormatting strengthColour(float quality) {
        if (quality >= 0.75f) return ChatFormatting.GREEN;
        if (quality >= 0.4f) return ChatFormatting.YELLOW;
        return ChatFormatting.RED;
    }

    private static String blocks(double distance) {
        return distance >= 1000
                ? String.format(Locale.ROOT, "%.2f km", distance / 1000)
                : Math.round(distance) + " m";
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll -= (int) Math.signum(scrollY);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
            if (frequencyBox != null && frequencyBox.isFocused()) {
                addTypedFrequency();
                return true;
            }
            if (nameBox != null && nameBox.isFocused()) {
                commitName();
                return true;
            }
            if (keyBox != null && keyBox.isFocused()) {
                commitKey();
                return true;
            }
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        commitName();
        commitKey();
        PacketDistributor.sendToServer(new AntennaPayloads.CloseWindow(view.at()));
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static void panel(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, COLOR_OUTLINE);
        graphics.fill(x, y, x + width, y + height, COLOR_PANEL);
        graphics.fill(x, y, x + width - 1, y + 1, COLOR_HIGHLIGHT);
        graphics.fill(x, y, x + 1, y + height - 1, COLOR_HIGHLIGHT);
        graphics.fill(x + 1, y + height - 1, x + width, y + height, COLOR_SHADOW);
        graphics.fill(x + width - 1, y + 1, x + width, y + height, COLOR_SHADOW);
    }

    private static void slot(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, COLOR_SLOT);
        graphics.fill(x, y, x + width - 1, y + 1, COLOR_SLOT_SHADOW);
        graphics.fill(x, y, x + 1, y + height - 1, COLOR_SLOT_SHADOW);
        graphics.fill(x + 1, y + height - 1, x + width, y + height, COLOR_HIGHLIGHT);
        graphics.fill(x + width - 1, y + 1, x + width, y + height, COLOR_HIGHLIGHT);
    }
}
