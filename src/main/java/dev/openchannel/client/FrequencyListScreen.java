package dev.openchannel.client;

import dev.openchannel.block.AntennaBlockEntity;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.network.AntennaPayloads;
import dev.openchannel.radio.AntennaView;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.radio.FrequencyInput;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class FrequencyListScreen extends Screen {
    private static final int PANEL_WIDTH = 276;
    private static final int PANEL_HEIGHT = 230;
    private static final int LIST_TOP = 54;
    private static final int ROW_HEIGHT = 20;
    private static final int LIST_HEIGHT = PANEL_HEIGHT - LIST_TOP - 32;
    private static final int ROWS = (LIST_HEIGHT - 4) / ROW_HEIGHT;
    private static final int FLASH_TICKS = 16;

    private static final int COLOR_PANEL = 0xFFC6C6C6;
    private static final int COLOR_HIGHLIGHT = 0xFFFFFFFF;
    private static final int COLOR_SHADOW = 0xFF555555;
    private static final int COLOR_OUTLINE = 0xFF000000;
    private static final int COLOR_SLOT = 0xFF8B8B8B;
    private static final int COLOR_SLOT_SHADOW = 0xFF373737;
    private static final int COLOR_LABEL = 0xFF404040;
    private static final int COLOR_WHITE = 0xFFFFFFFF;
    private static final int COLOR_INVALID = 0xFFFF5555;
    private static final int COLOR_PLACEHOLDER = 0xFFD0D0D0;
    private static final int COLOR_EDITING = 0x40FFFFFF;
    private static final int COLOR_FLASH = 0xA0FFFF55;

    public record Entry(Frequency frequency, boolean blocked) {}

    private final AntennaScreen parent;
    private final FrequencyBand band;
    private AntennaView view;
    private List<Entry> entries = List.of();
    private int left;
    private int top;
    private int scroll;
    private int editing = -1;
    private FrequencyInput input;
    @Nullable private Frequency flashing;
    private int flashTicks;
    @Nullable private Button everythingButton;
    private final List<Button> rowButtons = new ArrayList<>();
    private String shown = "";

    public FrequencyListScreen(AntennaScreen parent, AntennaView view) {
        super(Component.translatable("screen.openchannel.frequency_list"));
        this.parent = parent;
        this.view = view;
        this.band = OpenChannelConfig.bandOrDefault();
        this.input = new FrequencyInput(band.wholeDigits());
        this.entries = entriesOf(view);
    }

    public static List<Entry> entriesOf(AntennaView view) {
        List<Entry> out = new ArrayList<>(view.frequencies().size() + view.blocked().size());
        for (Frequency one : view.frequencies()) out.add(new Entry(one, false));
        for (Frequency one : view.blocked()) out.add(new Entry(one, true));
        out.sort(java.util.Comparator.comparing(Entry::frequency));
        return List.copyOf(out);
    }

    public AntennaScreen parent() {
        return parent;
    }

    public void update(AntennaView fresh) {
        if (!fresh.at().equals(view.at())) {
            view = fresh;
            onClose();
            return;
        }
        boolean onNew = editing >= entries.size();
        Frequency editedWas = editing >= 0 && !onNew ? entries.get(editing).frequency() : null;
        view = fresh;
        entries = entriesOf(fresh);
        if (onNew) {
            editing = full() ? -1 : entries.size();
        } else if (editedWas != null) {
            editing = indexOf(editedWas);
            if (editing < 0) input.clear();
        }
        refresh();
    }

    private int indexOf(Frequency frequency) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).frequency().equals(frequency)) return i;
        }
        return -1;
    }

    private boolean full() {
        return entries.size() >= AntennaBlockEntity.MOST_ENTRIES;
    }

    private int rowCount() {
        return entries.size() + (full() ? 0 : 1);
    }

    @Override
    protected void init() {
        left = (width - PANEL_WIDTH) / 2;
        top = (height - PANEL_HEIGHT) / 2;
        everythingButton = addRenderableWidget(Button.builder(Component.empty(),
                        b -> send(new AntennaPayloads.SetEverything(view.at(), !view.passesEverything())))
                .bounds(left + 8, top + 18, PANEL_WIDTH - 16, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.openchannel.frequency_list_mode_hint")))
                .build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(left + PANEL_WIDTH / 2 - 50, top + PANEL_HEIGHT - 26, 100, 18).build());
        shown = "";
        refresh();
    }

    private void refresh() {
        if (everythingButton != null) {
            everythingButton.setMessage(Component.translatable(view.passesEverything()
                    ? "screen.openchannel.frequency_list_everything"
                    : "screen.openchannel.frequency_list_listed"));
        }
        scroll = Math.clamp(scroll, 0, Math.max(0, rowCount() - ROWS));
        String now = entries + "|" + scroll;
        if (now.equals(shown)) return;
        shown = now;
        for (Button one : rowButtons) removeWidget(one);
        rowButtons.clear();
        for (int row = 0; row < ROWS && row + scroll < entries.size(); row++) {
            Entry entry = entries.get(row + scroll);
            int y = rowTop(row) + 1;
            Button toggle = Button.builder(Component.translatable(entry.blocked()
                                    ? "screen.openchannel.frequency_list_blocked"
                                    : "screen.openchannel.frequency_list_allowed")
                                    .withStyle(entry.blocked() ? ChatFormatting.RED : ChatFormatting.GREEN),
                            b -> send(new AntennaPayloads.BlockFrequency(view.at(), entry.frequency(),
                                    !entry.blocked())))
                    .bounds(left + PANEL_WIDTH - 102, y, 64, 18)
                    .tooltip(Tooltip.create(Component.translatable("screen.openchannel.frequency_list_toggle_hint")))
                    .build();
            Button delete = Button.builder(Component.literal("✕"),
                            b -> send(new AntennaPayloads.RemoveFrequency(view.at(), entry.frequency())))
                    .bounds(left + PANEL_WIDTH - 36, y, 18, 18)
                    .tooltip(Tooltip.create(Component.translatable("screen.openchannel.frequency_list_delete")))
                    .build();
            rowButtons.add(addRenderableWidget(toggle));
            rowButtons.add(addRenderableWidget(delete));
        }
    }

    private int rowTop(int row) {
        return top + LIST_TOP + 2 + row * ROW_HEIGHT;
    }

    private void send(CustomPacketPayload payload) {
        PacketDistributor.sendToServer(payload);
    }

    private void startEditing(int index) {
        editing = index;
        input = new FrequencyInput(band.wholeDigits());
        if (index < entries.size()) {
            for (char digit : Integer.toString(entries.get(index).frequency().hundredths()).toCharArray()) {
                input.typeDigit(digit - '0');
            }
        }
    }

    private void stopEditing() {
        editing = -1;
        input.clear();
    }

    private void commit() {
        if (editing < 0) return;
        Frequency typed = input.frequency();
        if (!band.contains(typed)) return;
        Frequency replacing = editing < entries.size() ? entries.get(editing).frequency() : null;
        if (typed.equals(replacing)) {
            stopEditing();
            return;
        }
        int already = indexOf(typed);
        if (already >= 0) {
            flashing = typed;
            flashTicks = FLASH_TICKS;
            scroll = Math.clamp(already - ROWS / 2, 0, Math.max(0, rowCount() - ROWS));
            refresh();
            return;
        }
        send(new AntennaPayloads.PutFrequency(view.at(), Optional.ofNullable(replacing), typed));
        stopEditing();
    }

    @Override
    public void tick() {
        if (flashTicks > 0 && --flashTicks == 0) flashing = null;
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
        Component count = Component.translatable("screen.openchannel.frequency_list_count", entries.size(),
                AntennaBlockEntity.MOST_ENTRIES);
        graphics.drawString(font, count, left + PANEL_WIDTH - 8 - font.width(count), top + 6, COLOR_LABEL, false);
        Component whose = view.siteList()
                ? Component.translatable("screen.openchannel.frequency_list_site", view.siteWired())
                        .withStyle(ChatFormatting.DARK_GREEN)
                : Component.translatable("screen.openchannel.frequency_list_own");
        graphics.drawString(font, whose, left + 8, top + 41, COLOR_LABEL, false);

        for (int row = 0; row < ROWS && row + scroll < rowCount(); row++) {
            int index = row + scroll;
            int y = rowTop(row);
            boolean hovered = mouseX >= left + 10 && mouseX < textRight() && mouseY >= y && mouseY < y + ROW_HEIGHT;
            if (index < entries.size() && entries.get(index).frequency().equals(flashing)) {
                graphics.fill(left + 10, y, left + PANEL_WIDTH - 10, y + ROW_HEIGHT, COLOR_FLASH);
            } else if (index == editing) {
                graphics.fill(left + 10, y, left + PANEL_WIDTH - 10, y + ROW_HEIGHT, COLOR_EDITING);
            } else if (hovered) {
                graphics.fill(left + 10, y, textRight(), y + ROW_HEIGHT, 0x30FFFFFF);
            }
            int textY = y + (ROW_HEIGHT - font.lineHeight) / 2 + 1;
            if (index == editing) {
                boolean valid = band.contains(input.frequency());
                String digits = (valid ? BandPlan.DEFAULT.display(input.frequency()) : input.display())
                        + ((System.currentTimeMillis() / 500) % 2 == 0 ? "_" : " ");
                graphics.drawString(font, digits, left + 16, textY, valid ? COLOR_WHITE : COLOR_INVALID, true);
                Component hint = valid
                        ? Component.translatable("screen.openchannel.frequency_list_enter")
                        : Component.translatable("screen.openchannel.band", BandPlan.DEFAULT.format(band.minimum()),
                        BandPlan.DEFAULT.format(band.maximum()));
                int hintRight = index < entries.size() ? left + PANEL_WIDTH - 106 : left + PANEL_WIDTH - 16;
                graphics.drawString(font, hint, hintRight - font.width(hint), textY,
                        valid ? COLOR_PLACEHOLDER : COLOR_INVALID, false);
            } else if (index < entries.size()) {
                graphics.drawString(font, BandPlan.DEFAULT.display(entries.get(index).frequency()), left + 16, textY,
                        COLOR_WHITE, true);
            } else {
                graphics.drawString(font, Component.translatable("screen.openchannel.frequency_list_new")
                        .withStyle(ChatFormatting.ITALIC), left + 16, textY, COLOR_PLACEHOLDER, false);
            }
        }
        if (full()) {
            Component note = Component.translatable("screen.openchannel.frequency_list_full")
                    .withStyle(ChatFormatting.GRAY);
            graphics.drawString(font, note, left + 8, top + PANEL_HEIGHT - 38, COLOR_LABEL, false);
        }
    }

    private int textRight() {
        return left + PANEL_WIDTH - 106;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0 && mouseX >= left + 10 && mouseX < left + PANEL_WIDTH - 10 && mouseY >= top + LIST_TOP + 2) {
            int row = (int) Math.floor((mouseY - (top + LIST_TOP + 2)) / ROW_HEIGHT);
            if (row >= 0 && row < ROWS && row + scroll < rowCount()) {
                int index = row + scroll;
                if (index == editing) return true;
                startEditing(index);
                return true;
            }
        }
        stopEditing();
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll -= (int) Math.signum(scrollY);
        refresh();
        return true;
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        if (editing >= 0 && character >= '0' && character <= '9') {
            input.typeDigit(character - '0');
            return true;
        }
        return super.charTyped(character, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (editing >= 0) {
            switch (keyCode) {
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                    commit();
                    return true;
                }
                case GLFW.GLFW_KEY_BACKSPACE -> {
                    input.backspace();
                    return true;
                }
                case GLFW.GLFW_KEY_DELETE -> {
                    input.clear();
                    return true;
                }
                case GLFW.GLFW_KEY_ESCAPE -> {
                    stopEditing();
                    return true;
                }
                default -> {}
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (minecraft == null) return;
        parent.update(view);
        minecraft.setScreen(parent);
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
