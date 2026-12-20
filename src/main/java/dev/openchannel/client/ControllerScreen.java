package dev.openchannel.client;

import dev.openchannel.network.ControllerPayloads;
import dev.openchannel.rack.AntennaController;
import dev.openchannel.radio.ControllerView;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.AntennaMode;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class ControllerScreen extends Screen implements FrequencyListHost {
    private static final int PANEL_WIDTH = 276;
    private static final int PANEL_HEIGHT = 242;
    private static final int LIST_TOP = 50;
    private static final int LIST_HEIGHT = 64;
    private static final int ROW_HEIGHT = 20;
    private static final int ROWS = LIST_HEIGHT / ROW_HEIGHT;
    private static final int NAME_TOP = 120;
    private static final int MODE_TOP = 141;
    private static final int FREQ_TOP = 164;
    private static final int KEY_TOP = 188;

    private static final int COLOR_PANEL = 0xFFC6C6C6;
    private static final int COLOR_HIGHLIGHT = 0xFFFFFFFF;
    private static final int COLOR_SHADOW = 0xFF555555;
    private static final int COLOR_OUTLINE = 0xFF000000;
    private static final int COLOR_SLOT = 0xFF8B8B8B;
    private static final int COLOR_SLOT_SHADOW = 0xFF373737;
    private static final int COLOR_LABEL = 0xFF404040;
    private static final int COLOR_WHITE = 0xFFFFFFFF;
    private static final int COLOR_DIM = 0xFFA0A0A0;

    private ControllerView view;
    private int left;
    private int top;
    @Nullable private EditBox nameBox;
    @Nullable private EditBox keyBox;
    private final List<Button> modeButtons = new ArrayList<>();
    @Nullable private Button frequenciesButton;
    @Nullable private Button checkButton;
    @Nullable private Button lockButton;
    @Nullable private Button clearButton;
    private final List<Button> baseButtons = new ArrayList<>();
    private String shownBases = "";
    private int scroll;

    public ControllerScreen(ControllerView view) {
        super(Component.translatable("screen.openchannel.antenna"));
        this.view = view;
    }

    public void update(ControllerView fresh) {
        boolean same = fresh.at().equals(view.at()) && fresh.bay() == view.bay();
        this.view = fresh;
        if (!same) {
            scroll = 0;
            rebuildWidgets();
            return;
        }
        if (nameBox != null && !nameBox.isFocused()) nameBox.setValue(fresh.name());
        if (keyBox != null && !keyBox.isFocused()) keyBox.setValue(fresh.key());
        refreshBases();
        refreshWidgets();
    }

    private boolean hasBase() {
        return view.present() && view.bound() != null && view.boundStanding();
    }

    private boolean editable() {
        return hasBase() && view.mayChange();
    }

    private void refreshWidgets() {
        boolean may = view.mayChange();
        boolean edit = editable();
        AntennaMode[] modes = AntennaMode.values();
        for (int i = 0; i < modeButtons.size() && i < modes.length; i++) {
            modeButtons.get(i).active = edit && view.mode() != modes[i];
        }
        if (frequenciesButton != null) {
            frequenciesButton.setMessage(frequencySummary());
            frequenciesButton.active = edit;
        }
        if (checkButton != null) checkButton.active = hasBase();
        if (lockButton != null) {
            lockButton.setMessage(Component.translatable(view.locked()
                    ? "screen.openchannel.antenna_locked"
                    : "screen.openchannel.antenna_open"));
            lockButton.active = may;
        }
        if (clearButton != null) clearButton.active = view.present() && view.bound() != null && may;
        if (nameBox != null) nameBox.setEditable(edit);
        if (keyBox != null) keyBox.setEditable(may && view.present());
    }

    private boolean canBind(ControllerView.Base base) {
        if (!view.present() || !view.mayChange()) return false;
        if (base.at().equals(view.bound())) return false;
        return !base.taken();
    }

    private Component bindLabel(ControllerView.Base base) {
        if (base.at().equals(view.bound())) {
            return Component.translatable("screen.openchannel.controller_bound_tag");
        }
        if (base.taken()) return Component.translatable("screen.openchannel.controller_taken_tag");
        return Component.translatable("screen.openchannel.controller_bind");
    }

    private String baseSignature() {
        StringBuilder out = new StringBuilder();
        out.append(scroll).append('|').append(view.present()).append('|').append(view.mayChange())
                .append('|').append(view.bound());
        for (ControllerView.Base base : view.bases()) {
            out.append('|').append(base.at().asLong()).append(',').append(base.name()).append(',')
                    .append(base.mastBlocks()).append(',').append(base.feeder().id()).append(',')
                    .append(base.taken());
        }
        return out.toString();
    }

    private void refreshBases() {
        scroll = Math.clamp(scroll, 0, Math.max(0, view.bases().size() - ROWS));
        String sig = baseSignature();
        if (sig.equals(shownBases)) return;
        shownBases = sig;
        for (Button one : baseButtons) removeWidget(one);
        baseButtons.clear();
        if (!view.present()) return;
        for (int row = 0; row < ROWS && row + scroll < view.bases().size(); row++) {
            ControllerView.Base base = view.bases().get(row + scroll);
            int y = top + LIST_TOP + 2 + row * ROW_HEIGHT;
            Button bind = Button.builder(bindLabel(base), b -> send(new ControllerPayloads.Bind(
                            view.at(), view.bay(), base.at())))
                    .bounds(left + PANEL_WIDTH - 8 - 54, y + 2, 54, 16)
                    .tooltip(Tooltip.create(Component.translatable(base.at().equals(view.bound())
                            ? "screen.openchannel.controller_bound_tag"
                            : base.taken() ? "screen.openchannel.controller_taken_hint"
                            : "screen.openchannel.controller_bind_hint")))
                    .build();
            bind.active = canBind(base);
            baseButtons.add(bind);
            addRenderableWidget(bind);
        }
    }

    @Override
    protected void init() {
        left = (width - PANEL_WIDTH) / 2;
        top = (height - PANEL_HEIGHT) / 2;
        boolean may = view.mayChange();
        boolean edit = editable();

        String typedName = nameBox != null ? nameBox.getValue() : view.name();
        nameBox = new EditBox(font, left + 56, top + NAME_TOP, PANEL_WIDTH - 64, 16,
                Component.translatable("screen.openchannel.antenna_name"));
        nameBox.setMaxLength(AntennaController.NAME_LIMIT);
        nameBox.setValue(typedName);
        nameBox.setEditable(edit);
        nameBox.setResponder(name -> {});
        addRenderableWidget(nameBox);

        int modeWidth = (PANEL_WIDTH - 16) / AntennaMode.values().length;
        modeButtons.clear();
        for (AntennaMode mode : AntennaMode.values()) {
            int index = mode.ordinal();
            Button button = Button.builder(Component.translatable(mode.translationKey()),
                            b -> send(new ControllerPayloads.SetMode(view.at(), view.bay(), mode)))
                    .bounds(left + 8 + index * modeWidth, top + MODE_TOP, modeWidth - 2, 18)
                    .tooltip(Tooltip.create(Component.translatable(mode.translationKey() + ".hint")))
                    .build();
            modeButtons.add(button);
            addRenderableWidget(button);
        }

        Button frequencies = Button.builder(frequencySummary(), b -> openFrequencies())
                .bounds(left + 8, top + FREQ_TOP, PANEL_WIDTH - 40, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.openchannel.antenna_frequencies_hint")))
                .build();
        frequenciesButton = frequencies;
        addRenderableWidget(frequencies);

        Button check = Button.builder(Component.translatable("screen.openchannel.antenna_check"),
                        b -> send(new ControllerPayloads.CheckStructure(view.at(), view.bay())))
                .bounds(left + PANEL_WIDTH - 26, top + FREQ_TOP, 18, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.openchannel.antenna_check_hint")))
                .build();
        checkButton = check;
        addRenderableWidget(check);

        String typedKey = keyBox != null ? keyBox.getValue() : view.key();
        keyBox = new EditBox(font, left + 40, top + KEY_TOP, 120, 16,
                Component.translatable("screen.openchannel.antenna_key"));
        keyBox.setMaxLength(AntennaController.KEY_LIMIT);
        keyBox.setValue(typedKey);
        keyBox.setEditable(may && view.present());
        addRenderableWidget(keyBox);

        Button lock = Button.builder(Component.translatable(view.locked()
                        ? "screen.openchannel.antenna_locked"
                        : "screen.openchannel.antenna_open"),
                        b -> send(new ControllerPayloads.SetLocked(view.at(), view.bay(), !view.locked())))
                .bounds(left + 166, top + KEY_TOP - 1, 74, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.openchannel.antenna_lock_hint")))
                .build();
        lockButton = lock;
        addRenderableWidget(lock);

        Button clear = Button.builder(Component.translatable("screen.openchannel.controller_clear"),
                        b -> send(new ControllerPayloads.Clear(view.at(), view.bay())))
                .bounds(left + PANEL_WIDTH - 8 - 54, top + 15, 54, 16)
                .tooltip(Tooltip.create(Component.translatable("screen.openchannel.controller_clear_hint")))
                .build();
        clearButton = clear;
        addRenderableWidget(clear);

        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(left + PANEL_WIDTH / 2 - 50, top + PANEL_HEIGHT - 24, 100, 18).build());

        baseButtons.clear();
        shownBases = "";
        refreshBases();
        refreshWidgets();
    }

    private Component frequencySummary() {
        if (!hasBase()) return Component.translatable("screen.openchannel.antenna_frequencies", "-");
        int allowed = view.frequencies().size(), blocked = view.blocked().size();
        Component which;
        if (view.passesEverything()) {
            which = blocked == 0 ? Component.translatable("screen.openchannel.antenna_frequencies_all")
                    : Component.translatable("screen.openchannel.antenna_frequencies_all_but", blocked);
        } else {
            which = Component.translatable("screen.openchannel.antenna_frequencies_only", allowed);
        }
        return Component.translatable(view.siteList() ? "screen.openchannel.antenna_frequencies_site"
                : "screen.openchannel.antenna_frequencies", which);
    }

    private void openFrequencies() {
        if (!hasBase() || minecraft == null) return;
        commitName();
        commitKey();
        minecraft.setScreen(new FrequencyListScreen(this, this));
    }

    private void send(CustomPacketPayload payload) {
        commitName();
        commitKey();
        PacketDistributor.sendToServer(payload);
    }

    private void commitName() {
        if (nameBox != null && hasBase() && !nameBox.getValue().equals(view.name())) {
            PacketDistributor.sendToServer(new ControllerPayloads.Rename(view.at(), view.bay(), nameBox.getValue()));
        }
    }

    private void commitKey() {
        if (keyBox != null && !keyBox.getValue().equals(view.key())) {
            PacketDistributor.sendToServer(new ControllerPayloads.SetKey(view.at(), view.bay(), keyBox.getValue()));
        }
    }

    @Override
    public BlockPos at() {
        return view.at();
    }

    @Override
    public List<Frequency> frequencies() {
        return view.frequencies();
    }

    @Override
    public List<Frequency> blocked() {
        return view.blocked();
    }

    @Override
    public boolean passesEverything() {
        return view.passesEverything();
    }

    @Override
    public boolean siteList() {
        return view.siteList();
    }

    @Override
    public int siteWired() {
        return view.siteWired();
    }

    @Override
    public void putFrequency(Optional<Frequency> replacing, Frequency now) {
        send(new ControllerPayloads.PutFrequency(view.at(), view.bay(), replacing, now));
    }

    @Override
    public void removeFrequency(Frequency frequency) {
        send(new ControllerPayloads.RemoveFrequency(view.at(), view.bay(), frequency));
    }

    @Override
    public void blockFrequency(Frequency frequency, boolean blocked) {
        send(new ControllerPayloads.BlockFrequency(view.at(), view.bay(), frequency, blocked));
    }

    @Override
    public void setEverything(boolean everything) {
        send(new ControllerPayloads.SetEverything(view.at(), view.bay(), everything));
    }

    @Override
    public void refreshParent() {
        update(view);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
        panel(graphics, left, top, PANEL_WIDTH, PANEL_HEIGHT);
        slot(graphics, left + 8, top + LIST_TOP, PANEL_WIDTH - 16, LIST_HEIGHT);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawString(font, title, left + 8, top + 6, COLOR_LABEL, false);
        drawBoundLine(graphics);
        graphics.drawString(font, Component.translatable("screen.openchannel.controller_bases",
                view.bases().size()), left + 8, top + 39, COLOR_LABEL, false);
        drawBases(graphics, mouseX, mouseY);
        graphics.drawString(font, Component.translatable("screen.openchannel.antenna_name"), left + 8,
                top + NAME_TOP + 4, COLOR_LABEL, false);
        graphics.drawString(font, Component.translatable("screen.openchannel.antenna_key"), left + 8,
                top + KEY_TOP + 4, COLOR_LABEL, false);
    }

    private void drawBoundLine(GuiGraphics graphics) {
        Component line;
        if (!view.present()) {
            line = Component.translatable("screen.openchannel.controller_gone")
                    .withStyle(ChatFormatting.DARK_RED);
        } else if (view.bound() == null) {
            line = Component.translatable("screen.openchannel.controller_unbound")
                    .withStyle(ChatFormatting.GRAY);
        } else if (!view.boundStanding()) {
            line = Component.translatable("screen.openchannel.controller_bound_gone")
                    .withStyle(ChatFormatting.DARK_RED);
        } else {
            Component name = view.name().isBlank()
                    ? Component.translatable("screen.openchannel.controller_unnamed_base")
                    : Component.literal(view.name());
            line = view.onSite()
                    ? Component.translatable("screen.openchannel.controller_bound", name, view.mastBlocks(),
                            Component.translatable(view.feeder().translationKey()))
                            .withStyle(ChatFormatting.GREEN)
                    : Component.translatable("screen.openchannel.controller_bound_offsite", name)
                            .withStyle(ChatFormatting.GOLD);
        }
        fitted(graphics, line, left + 8, top + 20, COLOR_LABEL, left + PANEL_WIDTH - 8 - 58);
    }

    private void drawBases(GuiGraphics graphics, int mouseX, int mouseY) {
        if (!view.present()) return;
        if (view.bases().isEmpty()) {
            graphics.drawString(font, Component.translatable("screen.openchannel.controller_no_bases"),
                    left + 14, top + LIST_TOP + 5, COLOR_DIM, false);
            return;
        }
        for (int row = 0; row < ROWS && row + scroll < view.bases().size(); row++) {
            ControllerView.Base base = view.bases().get(row + scroll);
            int y = top + LIST_TOP + 2 + row * ROW_HEIGHT;
            boolean hovered = mouseX >= left + 10 && mouseX < left + PANEL_WIDTH - 8 - 58
                    && mouseY >= y && mouseY < y + ROW_HEIGHT;
            if (hovered) graphics.fill(left + 10, y, left + PANEL_WIDTH - 8 - 58, y + ROW_HEIGHT, 0x30FFFFFF);
            int textY = y + 6;
            String name = base.name().isBlank()
                    ? Component.translatable("screen.openchannel.controller_unnamed_base").getString()
                    : base.name();
            graphics.drawString(font, font.plainSubstrByWidth(name, 84), left + 14, textY,
                    base.at().equals(view.bound()) ? 0xFF55FFFF : COLOR_WHITE, false);
            fitted(graphics, Component.translatable("screen.openchannel.controller_base_detail",
                    base.mastBlocks(), Component.translatable(base.feeder().translationKey())),
                    left + 102, textY, COLOR_DIM, left + PANEL_WIDTH - 8 - 58);
        }
    }

    private void fitted(GuiGraphics graphics, Component text, int x, int y, int colour, int right) {
        int room = right - x;
        if (room <= 0) return;
        if (font.width(text) <= room) {
            graphics.drawString(font, text, x, y, colour, false);
            return;
        }
        String dots = "...";
        FormattedText cut = font.substrByWidth(text, Math.max(0, room - font.width(dots)));
        graphics.drawString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(
                FormattedText.composite(cut, Component.literal(dots).withStyle(text.getStyle()))),
                x, y, colour, false);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.clamp(scroll - (int) Math.signum(scrollY), 0,
                Math.max(0, view.bases().size() - ROWS));
        refreshBases();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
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
        PacketDistributor.sendToServer(new ControllerPayloads.CloseWindow(view.at(), view.bay()));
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
