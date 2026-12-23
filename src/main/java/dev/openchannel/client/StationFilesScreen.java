package dev.openchannel.client;

import dev.openchannel.station.Links;
import dev.openchannel.station.StationPayloads;
import dev.openchannel.station.StationView;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class StationFilesScreen extends Screen {
    private static final int PANEL_WIDTH = 256;
    private static final int ROWS = 8;
    private static final int ROW_HEIGHT = 20;
    private static final int LIST_TOP = 64;
    private static final int PANEL_HEIGHT = LIST_TOP + ROWS * ROW_HEIGHT + 34;
    private static final int COLOR_LABEL = 0xFF404040;

    private record Row(String source, String title, boolean link, boolean live) {}

    private final StationScreen parent;
    private final Consumer<String> choose;
    private StationView view;
    private final List<Button> rows = new ArrayList<>();
    @Nullable private EditBox linkBox;
    @Nullable private Button addButton;
    @Nullable private Button folderButton;
    private int left;
    private int top;
    private int scroll;

    public StationFilesScreen(StationScreen parent, StationView view, Consumer<String> choose) {
        super(Component.translatable("screen.openchannel.station_files"));
        this.parent = parent;
        this.view = view;
        this.choose = choose;
        int at = sources().indexOf(view.source());
        this.scroll = Math.max(0, at + 1 - ROWS / 2);
    }

    public StationScreen parent() {
        return parent;
    }

    void update(StationView fresh) {
        view = fresh;
        refresh();
    }

    private List<String> sources() {
        return choices().stream().map(Row::source).toList();
    }

    private List<Row> choices() {
        List<Row> all = new ArrayList<>();
        all.add(new Row("", "", false, false));
        for (String file : view.files()) all.add(new Row(file, file, false, false));
        for (Links.Link link : view.links()) all.add(new Row(link.url(), link.title(), true, link.live()));
        return all;
    }

    @Nullable
    private Path folder() {
        if (view.folder().isBlank()) return null;
        try {
            Path path = Path.of(view.folder());
            return Files.isDirectory(path) ? path : null;
        } catch (InvalidPathException e) {
            return null;
        }
    }

    @Override
    protected void init() {
        left = (width - PANEL_WIDTH) / 2;
        top = (height - PANEL_HEIGHT) / 2;
        Path folder = folder();
        folderButton = addRenderableWidget(Button.builder(Component.translatable("screen.openchannel.station_folder"),
                        b -> {
                            Path here = folder();
                            if (here != null) Util.getPlatform().openFile(here.toFile());
                        })
                .bounds(left + 8, top + 18, 110, 18)
                .tooltip(Tooltip.create(Component.translatable(folder != null
                        ? "screen.openchannel.station_folder_hint"
                        : view.mayAddLinks() ? "screen.openchannel.station_folder_elsewhere"
                        : "screen.openchannel.station_folder_operators")))
                .build());
        folderButton.active = folder != null;
        addButton = addRenderableWidget(Button.builder(Component.literal("+"), b -> send())
                .bounds(left + PANEL_WIDTH - 28, top + 40, 20, 18)
                .tooltip(Tooltip.create(Component.translatable(view.mayAddLinks()
                        ? "screen.openchannel.station_add_link_hint" : "screen.openchannel.station_link_operators")))
                .build());
        addButton.active = view.mayAddLinks();
        String typed = linkBox != null ? linkBox.getValue() : "";
        linkBox = new EditBox(font, left + 9, top + 41, PANEL_WIDTH - 40, 16,
                Component.translatable("screen.openchannel.station_link"));
        linkBox.setMaxLength(Links.URL_LIMIT);
        linkBox.setHint(Component.translatable(view.mayAddLinks() ? "screen.openchannel.station_link_hint"
                : "screen.openchannel.station_link_operators_short").withStyle(ChatFormatting.DARK_GRAY));
        linkBox.setValue(typed);
        linkBox.setEditable(view.mayAddLinks());
        addRenderableWidget(linkBox);
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(left + PANEL_WIDTH / 2 - 50, top + PANEL_HEIGHT - 26, 100, 18).build());
        refresh();
    }

    private void send() {
        if (linkBox == null) return;
        String url = linkBox.getValue().strip();
        if (url.isEmpty() || !view.mayAddLinks()) return;
        PacketDistributor.sendToServer(new StationPayloads.AddLink(view.at(), url, true));
        linkBox.setValue("");
        linkBox.setFocused(false);
    }

    private void refresh() {
        rows.forEach(this::removeWidget);
        rows.clear();
        List<Row> all = choices();
        scroll = Math.clamp(scroll, 0, Math.max(0, all.size() - ROWS));
        for (int row = 0; row < ROWS && row + scroll < all.size(); row++) {
            Row one = all.get(row + scroll);
            boolean current = one.source().equals(view.source());
            boolean removable = one.link() && view.mayAddLinks();
            int width = PANEL_WIDTH - 16 - (removable ? 22 : 0);
            Component tag = Component.translatable("screen.openchannel.station_live_tag");
            int room = width - 20 - (one.live() ? font.width(tag) + 4 : 0);
            Component label = one.source().isEmpty()
                    ? Component.translatable("screen.openchannel.station_source_none").withStyle(ChatFormatting.ITALIC)
                    : Component.literal(font.plainSubstrByWidth(one.title(), room));
            if (one.live()) {
                label = Component.empty().append(tag.copy().withStyle(ChatFormatting.RED)).append(" ").append(label);
            }
            if (current) label = Component.literal("> ").append(label).withStyle(ChatFormatting.GREEN);
            int y = top + LIST_TOP + row * ROW_HEIGHT;
            Button pick = Button.builder(label, b -> {
                choose.accept(one.source());
                onClose();
            }).bounds(left + 8, y, width, 18).build();
            if (one.link()) pick.setTooltip(Tooltip.create(Component.literal(one.source())));
            rows.add(addRenderableWidget(pick));
            if (removable) {
                Button remove = Button.builder(Component.literal("\u2715").withStyle(ChatFormatting.RED),
                                b -> PacketDistributor.sendToServer(new StationPayloads.RemoveLink(view.at(),
                                        one.source())))
                        .bounds(left + PANEL_WIDTH - 28, y, 20, 18)
                        .tooltip(Tooltip.create(Component.translatable("screen.openchannel.station_remove_link")))
                        .build();
                rows.add(addRenderableWidget(remove));
            }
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
        Component counted = Component.translatable("screen.openchannel.station_files_count", view.files().size(),
                view.links().size());
        graphics.drawString(font, counted, left + PANEL_WIDTH - 8 - font.width(counted), top + 6, COLOR_LABEL, false);
        if (view.files().isEmpty() && view.links().isEmpty()) {
            List<net.minecraft.util.FormattedCharSequence> lines = font.split(
                    Component.translatable("screen.openchannel.station_files_empty"), PANEL_WIDTH - 20);
            for (int i = 0; i < lines.size(); i++) {
                graphics.drawString(font, lines.get(i), left + 10, top + LIST_TOP + 26 + i * 10, COLOR_LABEL, false);
            }
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (linkBox != null && linkBox.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                send();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                linkBox.setFocused(false);
                setFocused(null);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.clamp(scroll - (int) Math.signum(scrollY), 0, Math.max(0, choices().size() - ROWS));
        refresh();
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
