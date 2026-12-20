package dev.openchannel.client;

import dev.openchannel.network.TransmitterPayloads;
import dev.openchannel.station.StationPayloads;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

public class TransmitterPickScreen extends Screen {
    private static final int PANEL_WIDTH = 236;
    private static final int ROWS = 6;
    private static final int ROW_HEIGHT = 20;
    private static final int LIST_TOP = 42;
    private static final int PANEL_HEIGHT = LIST_TOP + ROWS * ROW_HEIGHT + 56;
    private static final int COLOR_LABEL = 0xFF404040;

    private TransmitterPayloads.View view;
    private int left;
    private int top;
    private int scroll;
    private final List<Button> rowButtons = new ArrayList<>();

    public TransmitterPickScreen(TransmitterPayloads.View view) {
        super(Component.translatable(view.kind() == TransmitterPayloads.Kind.STATION
                ? "screen.openchannel.pick_transmitter" : "screen.openchannel.pick_controller"));
        this.view = view;
    }

    public static void show(TransmitterPayloads.View view) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof TransmitterPickScreen open && open.view.kind() == view.kind()
                && open.view.at().equals(view.at()) && open.view.bay() == view.bay()) {
            open.view = view;
            open.rebuildWidgets();
        } else {
            minecraft.setScreen(new TransmitterPickScreen(view));
        }
    }

    @Override
    protected void init() {
        left = (width - PANEL_WIDTH) / 2;
        top = (height - PANEL_HEIGHT) / 2;
        scroll = Math.clamp(scroll, 0, Math.max(0, view.choices().size() - ROWS));
        rowButtons.clear();
        for (int row = 0; row < ROWS; row++) {
            int index = scroll + row;
            if (index >= view.choices().size()) break;
            TransmitterPayloads.Choice choice = view.choices().get(index);
            Button bind = addRenderableWidget(Button.builder(Component.translatable("screen.openchannel.pick_bind"),
                            b -> PacketDistributor.sendToServer(new TransmitterPayloads.Bind(view.kind(), view.at(),
                                    view.bay(), choice.rack(), choice.bay())))
                    .bounds(left + PANEL_WIDTH - 58, top + LIST_TOP + row * ROW_HEIGHT + 1, 48, 18).build());
            bind.active = !choice.bound() && !choice.taken();
            rowButtons.add(bind);
        }
        Button clear = addRenderableWidget(Button.builder(Component.translatable("screen.openchannel.pick_clear"),
                        b -> PacketDistributor.sendToServer(new TransmitterPayloads.Clear(view.kind(), view.at(),
                                view.bay())))
                .bounds(left + 8, top + PANEL_HEIGHT - 26, 100, 18).build());
        clear.active = !view.current().isBlank();
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(left + PANEL_WIDTH - 108, top + PANEL_HEIGHT - 26, 100, 18).build());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int was = scroll;
        scroll = Math.clamp(scroll - (int) Math.signum(scrollY), 0, Math.max(0, view.choices().size() - ROWS));
        if (scroll != was) rebuildWidgets();
        return true;
    }

    @Override
    public void onClose() {
        super.onClose();
        if (view.kind() == TransmitterPayloads.Kind.STATION) {
            PacketDistributor.sendToServer(new StationPayloads.Peek(view.at()));
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
        StationScreen.panel(graphics, left, top, PANEL_WIDTH, PANEL_HEIGHT);
        StationScreen.slot(graphics, left + 8, top + LIST_TOP - 1, PANEL_WIDTH - 16, ROWS * ROW_HEIGHT + 2);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawString(font, title, left + 8, top + 6, COLOR_LABEL, false);
        Component current = view.current().isBlank()
                ? Component.translatable("screen.openchannel.pick_none").withStyle(ChatFormatting.DARK_RED)
                : Component.translatable("screen.openchannel.pick_current", view.current());
        graphics.drawString(font, font.plainSubstrByWidth(current.getString(), PANEL_WIDTH - 16), left + 8, top + 22,
                COLOR_LABEL, false);
        if (view.choices().isEmpty()) {
            Component none = Component.translatable(view.kind() == TransmitterPayloads.Kind.STATION
                    ? "screen.openchannel.pick_no_transmitters" : "screen.openchannel.pick_no_controllers");
            graphics.drawString(font, none, left + 14, top + LIST_TOP + 6, 0xFFFFFFFF, false);
            return;
        }
        for (int row = 0; row < ROWS; row++) {
            int index = scroll + row;
            if (index >= view.choices().size()) break;
            TransmitterPayloads.Choice choice = view.choices().get(index);
            int colour = choice.bound() ? 0xFF55FF55 : choice.taken() ? 0xFFAAAAAA : 0xFFFFFFFF;
            String label = font.plainSubstrByWidth(choice.label(), PANEL_WIDTH - 80);
            graphics.drawString(font, label, left + 14, top + LIST_TOP + row * ROW_HEIGHT + 6, colour, false);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
