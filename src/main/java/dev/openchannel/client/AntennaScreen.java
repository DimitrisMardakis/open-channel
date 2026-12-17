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
    private static final int PANEL_WIDTH = 276;
    private static final int PANEL_HEIGHT = 286;
    private static final int STATUS_TOP = 97;
    private static final int STATUS_LINES = 3;
    private static final int STATUS_HEIGHT = STATUS_LINES * 10 + 5;
    private static final int LIST_TOP = STATUS_TOP + STATUS_HEIGHT + 15;
    private static final int LIST_HEIGHT = PANEL_HEIGHT - LIST_TOP - 52;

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
    private final java.util.List<Button> modeButtons = new java.util.ArrayList<>();
    @Nullable private Button everythingButton;
    @Nullable private Button addButton;
    @Nullable private Button lockButton;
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
        refreshWidgets();
    }

    private void refreshWidgets() {
        boolean may = view.mayChange();
        AntennaMode[] modes = AntennaMode.values();
        for (int i = 0; i < modeButtons.size() && i < modes.length; i++) {
            modeButtons.get(i).active = may && view.mode() != modes[i];
        }
        if (everythingButton != null) {
            everythingButton.setMessage(Component.translatable(view.passesEverything()
                    ? "screen.openchannel.antenna_passes_everything"
                    : "screen.openchannel.antenna_passes_listed"));
            everythingButton.active = may;
        }
        if (frequencyBox != null) frequencyBox.setEditable(may && !view.passesEverything());
        if (addButton != null) addButton.active = may && !view.passesEverything();
        if (lockButton != null) {
            lockButton.setMessage(Component.translatable(view.locked()
                    ? "screen.openchannel.antenna_locked"
                    : "screen.openchannel.antenna_open"));
            lockButton.active = may;
        }
        if (nameBox != null) nameBox.setEditable(may);
        if (keyBox != null) keyBox.setEditable(may);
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
        modeButtons.clear();
        for (AntennaMode mode : AntennaMode.values()) {
            int index = mode.ordinal();
            Button button = Button.builder(Component.translatable(mode.translationKey()), b -> send(
                            new AntennaPayloads.SetMode(view.at(), mode)))
                    .bounds(left + 8 + index * modeWidth, modeTop, modeWidth - 2, 18)
                    .tooltip(Tooltip.create(Component.translatable(mode.translationKey() + ".hint")))
                    .build();
            modeButtons.add(button);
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
        everythingButton = everything;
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
        addButton = add;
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
        lockButton = lock;
        addRenderableWidget(lock);

        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(left + PANEL_WIDTH / 2 - 50, top + PANEL_HEIGHT - 24, 100, 18).build());
        refreshWidgets();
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
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
        panel(graphics, left, top, PANEL_WIDTH, PANEL_HEIGHT);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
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
        fitted(graphics, mast, left + 8, top + 86, COLOR_LABEL);

        status(graphics);

        listHeading(graphics);
        neighbours(graphics, mouseX, mouseY);
    }

    private java.util.List<Component> statusLines() {
        java.util.List<Component> lines = new java.util.ArrayList<>();
        if (view.structure() == AntennaView.Structure.GONE) return lines;
        if (view.duplexed()) {
            lines.add(Component.translatable("screen.openchannel.antenna_status_duplexer")
                    .withStyle(ChatFormatting.GREEN));
        }
        if (view.siteRacks() >= 0) {
            int twoWay = view.siteWired() - view.siteListen() - view.siteTransmit();
            if (!view.onSite()) {
                lines.add(Component.translatable("screen.openchannel.antenna_status_left_off", view.siteWired(),
                        view.siteRacks()).withStyle(ChatFormatting.GOLD));
            } else if (twoWay > 0) {
                lines.add(Component.translatable("screen.openchannel.antenna_status_site_two_way",
                        view.siteListen(), view.siteTransmit(), twoWay).withStyle(ChatFormatting.GREEN));
            } else {
                lines.add(Component.translatable("screen.openchannel.antenna_status_site", view.siteListen(),
                        view.siteTransmit()).withStyle(ChatFormatting.GREEN));
            }
        } else if (view.mode() == AntennaMode.TRANSMITTING) {
            lines.add(Component.translatable("screen.openchannel.antenna_status_transmit_alone")
                    .withStyle(ChatFormatting.GOLD));
        } else if (!view.duplexed() && view.mode().carriesOnward()) {
            lines.add(Component.translatable("screen.openchannel.antenna_status_half_duplex")
                    .withStyle(ChatFormatting.GOLD));
        }
        if (lines.isEmpty()) {
            lines.add(Component.translatable("screen.openchannel.antenna_status_plain").withStyle(ChatFormatting.GRAY));
        }
        return lines;
    }

    private void status(GuiGraphics graphics) {
        int boxTop = top + STATUS_TOP;
        slot(graphics, left + 8, boxTop, PANEL_WIDTH - 16, STATUS_HEIGHT);
        int y = boxTop + 4;
        for (Component line : statusLines()) {
            for (net.minecraft.util.FormattedCharSequence part : font.split(line, PANEL_WIDTH - 28)) {
                graphics.drawString(font, part, left + 14, y, COLOR_WHITE, false);
                y += 10;
            }
        }
    }

    private void listHeading(GuiGraphics graphics) {
        int listTop = top + LIST_TOP;
        slot(graphics, left + 8, listTop, PANEL_WIDTH - 16, LIST_HEIGHT);
        graphics.drawString(font, Component.translatable("screen.openchannel.antenna_connected",
                view.neighbours().size()), left + 8, listTop - 11, COLOR_LABEL, false);
        if (view.panels() > 0) {
            Component aimed = Component.translatable("screen.openchannel.antenna_aimed_count", view.aims().size(),
                    view.panels());
            graphics.drawString(font, aimed, left + PANEL_WIDTH - 8 - font.width(aimed), listTop - 11, COLOR_LABEL,
                    false);
        }
    }

    private int listRows() {
        return LIST_HEIGHT / 12 - (view.panels() > 0 ? 3 : 0);
    }

    private void neighbours(GuiGraphics graphics, int mouseX, int mouseY) {
        int listTop = top + LIST_TOP;
        int rows = listRows();
        if (view.panels() > 0) {
            graphics.fill(left + 12, listTop + 1 + rows * 12, left + PANEL_WIDTH - 12, listTop + 2 + rows * 12,
                    COLOR_SLOT_SHADOW);
            aim(graphics, listTop + 5 + rows * 12, mouseX, mouseY);
        }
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
            boolean aimed = aimFor(one.id()) != null;
            boolean hovered = view.panels() > 0 && mouseX >= left + 10 && mouseX < left + PANEL_WIDTH - 10
                    && mouseY >= y - 2 && mouseY < y + 10;
            if (hovered) graphics.fill(left + 10, y - 2, left + PANEL_WIDTH - 10, y + 10, 0x30FFFFFF);
            graphics.drawString(font, (aimed ? "> " : "") + font.plainSubstrByWidth(name, aimed ? 108 : 118),
                    left + 14, y, aimed ? 0xFF55FFFF : COLOR_WHITE, false);
            graphics.drawString(font, blocks(one.distanceBlocks()), left + 140, y, COLOR_DIM, false);
            Component strength = one.quality() < 0
                    ? Component.translatable("screen.openchannel.antenna_if_aimed").withStyle(ChatFormatting.GRAY)
                    : Component.literal(Math.round(one.quality() * 100) + "%")
                            .withStyle(strengthColour(one.quality()));
            graphics.drawString(font, strength, left + PANEL_WIDTH - 20 - font.width(strength), y, COLOR_WHITE,
                    false);
        }
    }

    @Nullable
    private AntennaView.Aim aimFor(java.util.UUID id) {
        for (AntennaView.Aim one : view.aims()) {
            if (one.target().equals(id)) return one;
        }
        return null;
    }

    @Nullable
    private AntennaView.Neighbour hoveredRow(int mouseX, int mouseY) {
        if (view.panels() <= 0 || mouseX < left + 10 || mouseX >= left + PANEL_WIDTH - 10) return null;
        int listTop = top + LIST_TOP;
        if (mouseY < listTop + 1) return null;
        int row = (int) Math.floor((mouseY - (listTop + 1)) / 12.0);
        if (row < 0 || row >= listRows() || row + scroll >= view.neighbours().size()) return null;
        return view.neighbours().get(row + scroll);
    }

    private void aim(GuiGraphics graphics, int y, int mouseX, int mouseY) {
        AntennaView.Neighbour hovered = hoveredRow(mouseX, mouseY);
        AntennaView.Aim focus = hovered == null ? null : aimFor(hovered.id());
        if (focus == null) {
            for (AntennaView.Aim one : view.aims()) {
                if (!one.linedUp()) {
                    focus = one;
                    break;
                }
            }
        }
        if (focus == null && !view.aims().isEmpty()) focus = view.aims().getFirst();

        Component first, second = null, third = null;
        if (focus == null) {
            first = Component.translatable("screen.openchannel.antenna_panels", view.panels());
            second = Component.translatable("screen.openchannel.antenna_pick_aim").withStyle(ChatFormatting.GRAY);
        } else {
            String name = focus.name().isBlank()
                    ? Component.translatable("screen.openchannel.antenna_unnamed").getString() : focus.name();
            first = Component.translatable("screen.openchannel.antenna_aim", font.plainSubstrByWidth(name, 80),
                    String.format(Locale.ROOT, "%03.0f", focus.bearing()),
                    String.format(Locale.ROOT, "%+.1f", focus.elevation()),
                    String.format(Locale.ROOT, "%+.1f", focus.gainTowardDb()));
            if (focus.panelFace() < 0 || !focus.reachable()) {
                second = Component.translatable("screen.openchannel.antenna_aim_wrong_side",
                        Component.translatable("direction.openchannel."
                                + net.minecraft.core.Direction.from2DDataValue(focus.betterFace()).getName()))
                        .withStyle(ChatFormatting.GOLD);
            } else {
                Component panel = Component.translatable("screen.openchannel.antenna_aim_panel",
                        Component.translatable("direction.openchannel."
                                + net.minecraft.core.Direction.from2DDataValue(focus.panelFace()).getName()),
                        focus.panelHeight());
                if (focus.linedUp()) {
                    second = Component.translatable("screen.openchannel.antenna_aim_lined_up", panel)
                            .withStyle(ChatFormatting.GREEN);
                } else {
                    second = Component.translatable("screen.openchannel.antenna_aim_turn_panel", panel)
                            .withStyle(ChatFormatting.YELLOW);
                    third = Component.translatable("screen.openchannel.antenna_aim_turn", focus.swingUses(),
                            focus.tiltUses(), String.format(Locale.ROOT, "%+.1f", focus.peakGainDb()))
                            .withStyle(ChatFormatting.YELLOW);
                }
            }
        }
        if (third == null && hovered != null && aimFor(hovered.id()) == null && view.mayChange()
                && view.aims().size() >= view.panels()) {
            third = Component.translatable("screen.openchannel.antenna_aims_full").withStyle(ChatFormatting.GRAY);
        }
        fitted(graphics, first, left + 14, y, COLOR_WHITE);
        if (second != null) fitted(graphics, second, left + 14, y + 12, COLOR_WHITE);
        if (third != null) fitted(graphics, third, left + 14, y + 24, COLOR_WHITE);
    }

    private void fitted(GuiGraphics graphics, Component text, int x, int y, int colour) {
        int room = left + PANEL_WIDTH - 12 - x;
        if (font.width(text) <= room) {
            graphics.drawString(font, text, x, y, colour, false);
            return;
        }
        String dots = "...";
        net.minecraft.network.chat.FormattedText cut = font.substrByWidth(text, room - font.width(dots));
        graphics.drawString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(
                net.minecraft.network.chat.FormattedText.composite(cut, Component.literal(dots)
                        .withStyle(text.getStyle()))), x, y, colour, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && view.panels() > 0 && view.mayChange() && mouseX >= left + 10
                && mouseX < left + PANEL_WIDTH - 10) {
            AntennaView.Neighbour row = hoveredRow((int) mouseX, (int) mouseY);
            if (row != null) {
                send(new AntennaPayloads.SetAim(view.at(), java.util.Optional.of(row.id())));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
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
        int r = x + width, b = y + height;
        graphics.fill(x + 2, y, r - 2, y + 1, COLOR_OUTLINE);
        graphics.fill(x + 2, b - 1, r - 2, b, COLOR_OUTLINE);
        graphics.fill(x, y + 2, x + 1, b - 2, COLOR_OUTLINE);
        graphics.fill(r - 1, y + 2, r, b - 2, COLOR_OUTLINE);
        graphics.fill(x + 1, y + 1, x + 2, y + 2, COLOR_OUTLINE);
        graphics.fill(r - 2, y + 1, r - 1, y + 2, COLOR_OUTLINE);
        graphics.fill(x + 1, b - 2, x + 2, b - 1, COLOR_OUTLINE);
        graphics.fill(r - 2, b - 2, r - 1, b - 1, COLOR_OUTLINE);
        graphics.fill(x + 2, y + 1, r - 2, b - 1, COLOR_PANEL);
        graphics.fill(x + 1, y + 2, r - 1, b - 2, COLOR_PANEL);
        graphics.fill(x + 2, y + 1, r - 3, y + 3, COLOR_HIGHLIGHT);
        graphics.fill(x + 1, y + 2, x + 3, b - 3, COLOR_HIGHLIGHT);
        graphics.fill(x + 3, b - 3, r - 2, b - 1, COLOR_SHADOW);
        graphics.fill(r - 3, y + 3, r - 1, b - 2, COLOR_SHADOW);
    }

    private static void slot(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, COLOR_SLOT);
        graphics.fill(x, y, x + width - 1, y + 1, COLOR_SLOT_SHADOW);
        graphics.fill(x, y, x + 1, y + height - 1, COLOR_SLOT_SHADOW);
        graphics.fill(x + 1, y + height - 1, x + width, y + height, COLOR_HIGHLIGHT);
        graphics.fill(x + width - 1, y + 1, x + width, y + height, COLOR_HIGHLIGHT);
    }
}
