package dev.openchannel.client;

import dev.openchannel.station.StationView;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class StationFilesScreen extends Screen {
    private static final int PANEL_WIDTH = 236;
    private static final int ROWS = 8;
    private static final int ROW_HEIGHT = 20;
    private static final int LIST_TOP = 20;
    private static final int PANEL_HEIGHT = LIST_TOP + ROWS * ROW_HEIGHT + 34;
    private static final int COLOR_LABEL = 0xFF404040;

    private final StationScreen parent;
    private final Consumer<String> choose;
    private StationView view;
    private final List<Button> rows = new ArrayList<>();
    private int left;
    private int top;
    private int scroll;

    public StationFilesScreen(StationScreen parent, StationView view, Consumer<String> choose) {
        super(Component.translatable("screen.openchannel.station_files"));
        this.parent = parent;
        this.view = view;
        this.choose = choose;
        int at = view.files().indexOf(view.source());
        this.scroll = Math.max(0, at + 1 - ROWS / 2);
    }

    public StationScreen parent() {
        return parent;
    }

    void update(StationView fresh) {
        view = fresh;
        rebuild();
    }

    private List<String> choices() {
        List<String> all = new ArrayList<>();
        all.add("");
        all.addAll(view.files());
        return all;
    }

    @Override
    protected void init() {
        left = (width - PANEL_WIDTH) / 2;
        top = (height - PANEL_HEIGHT) / 2;
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(left + PANEL_WIDTH / 2 - 50, top + PANEL_HEIGHT - 26, 100, 18).build());
        rebuild();
    }

    private void rebuild() {
        rows.forEach(this::removeWidget);
        rows.clear();
        List<String> all = choices();
        scroll = Math.clamp(scroll, 0, Math.max(0, all.size() - ROWS));
        for (int row = 0; row < ROWS && row + scroll < all.size(); row++) {
            String file = all.get(row + scroll);
            boolean current = file.equals(view.source());
            Component label = file.isBlank()
                    ? Component.translatable("screen.openchannel.station_source_none").withStyle(ChatFormatting.ITALIC)
                    : Component.literal(font.plainSubstrByWidth(file, PANEL_WIDTH - 40));
            if (current) label = Component.literal("> ").append(label).withStyle(ChatFormatting.GREEN);
            Button button = Button.builder(label, b -> {
                choose.accept(file);
                onClose();
            }).bounds(left + 8, top + LIST_TOP + row * ROW_HEIGHT, PANEL_WIDTH - 16, 18).build();
            rows.add(addRenderableWidget(button));
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
        StationScreen.panel(graphics, left, top, PANEL_WIDTH, PANEL_HEIGHT);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawString(font, title, left + 8, top + 6, COLOR_LABEL, false);
        int count = view.files().size();
        Component counted = Component.translatable("screen.openchannel.station_files_count", count);
        graphics.drawString(font, counted, left + PANEL_WIDTH - 8 - font.width(counted), top + 6, COLOR_LABEL, false);
        if (count == 0) {
            List<net.minecraft.util.FormattedCharSequence> lines = font.split(
                    Component.translatable("screen.openchannel.station_files_empty"), PANEL_WIDTH - 20);
            for (int i = 0; i < lines.size(); i++) {
                graphics.drawString(font, lines.get(i), left + 10, top + LIST_TOP + 26 + i * 10, COLOR_LABEL, false);
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.clamp(scroll - (int) Math.signum(scrollY), 0, Math.max(0, choices().size() - ROWS));
        rebuild();
        return true;
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
