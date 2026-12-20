package dev.openchannel.client;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.radio.FrequencyInput;
import dev.openchannel.station.StationPayloads;
import dev.openchannel.station.StationView;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;

public class StationScreen extends Screen {
    private static final int PANEL_WIDTH = 236;
    private static final int PANEL_HEIGHT = 266;
    private static final int DISPLAY_TOP = 40;
    private static final int DISPLAY_HEIGHT = 30;
    private static final int STATUS_TOP = 198;
    private static final int PEEK_TICKS = 20;

    private static final int COLOR_PANEL = 0xFFC6C6C6;
    private static final int COLOR_HIGHLIGHT = 0xFFFFFFFF;
    private static final int COLOR_SHADOW = 0xFF555555;
    private static final int COLOR_OUTLINE = 0xFF000000;
    private static final int COLOR_SLOT = 0xFF8B8B8B;
    private static final int COLOR_SLOT_SHADOW = 0xFF373737;
    private static final int COLOR_LABEL = 0xFF404040;
    private static final int COLOR_DIGITS = 0xFFFFFFFF;
    private static final int COLOR_DIGITS_INVALID = 0xFFFF5555;
    private static final int COLOR_TYPING = 0xFFFFFF55;

    private StationView view;
    private final FrequencyBand band;
    private FrequencyInput input;
    private boolean typing;
    private int left;
    private int top;
    private int ticks;
    @Nullable private EditBox nameBox;
    @Nullable private Button sourceButton;
    @Nullable private Button powerButton;
    @Nullable private Button playButton;
    @Nullable private Button previousButton;
    @Nullable private Button nextButton;
    private final java.util.Map<dev.openchannel.station.PlayMode, Button> modeButtons =
            new java.util.EnumMap<>(dev.openchannel.station.PlayMode.class);
    @Nullable private Position positionBar;
    private long viewedAt = net.minecraft.Util.getMillis();

    public StationScreen(StationView view) {
        super(Component.translatable("block.openchannel.station"));
        this.view = view;
        this.band = OpenChannelConfig.bandOrDefault();
        this.input = new FrequencyInput(band.wholeDigits());
    }

    public static void show(StationView view) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof StationScreen open && open.view.at().equals(view.at())) {
            open.update(view);
        } else if (minecraft.screen instanceof StationFilesScreen files && files.parent().view.at().equals(view.at())) {
            files.parent().update(view);
            files.update(view);
        } else {
            minecraft.setScreen(new StationScreen(view));
        }
    }

    private void update(StationView fresh) {
        view = fresh;
        viewedAt = net.minecraft.Util.getMillis();
        if (nameBox != null && !nameBox.isFocused()) nameBox.setValue(fresh.name());
        refresh();
    }

    @Override
    protected void init() {
        left = (width - PANEL_WIDTH) / 2;
        top = (height - PANEL_HEIGHT) / 2;
        String typedName = nameBox != null ? nameBox.getValue() : view.name();
        nameBox = addRenderableWidget(new EditBox(font, left + 48, top + 18, PANEL_WIDTH - 56, 16,
                Component.translatable("screen.openchannel.station_name")));
        nameBox.setMaxLength(dev.openchannel.station.Station.NAME_LIMIT);
        nameBox.setValue(typedName);

        sourceButton = addRenderableWidget(Button.builder(Component.empty(), b -> openFiles())
                .bounds(left + 8, top + 86, PANEL_WIDTH - 16, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.openchannel.station_source_hint")))
                .build());
        powerButton = addRenderableWidget(Button.builder(Component.empty(), b -> apply(view.frequency(), view.source(),
                        !view.on()))
                .bounds(left + 8, top + 108, PANEL_WIDTH - 16, 18).build());
        previousButton = addRenderableWidget(Button.builder(Component.literal("<"), b -> skip(false))
                .bounds(left + 8, top + 130, 20, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.openchannel.station_previous"))).build());
        playButton = addRenderableWidget(Button.builder(Component.empty(), b -> control(!view.running(), position()))
                .bounds(left + 30, top + 130, 44, 18).build());
        nextButton = addRenderableWidget(Button.builder(Component.literal(">"), b -> skip(true))
                .bounds(left + 76, top + 130, 20, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.openchannel.station_next"))).build());
        positionBar = addRenderableWidget(new Position(left + 100, top + 130, PANEL_WIDTH - 108, 18));
        modeButtons.clear();
        int modeWidth = (PANEL_WIDTH - 16 - 4) / 3;
        dev.openchannel.station.PlayMode[] modes = dev.openchannel.station.PlayMode.values();
        for (int i = 0; i < modes.length; i++) {
            dev.openchannel.station.PlayMode mode = modes[i];
            modeButtons.put(mode, addRenderableWidget(Button.builder(Component.translatable(mode.translationKey()),
                            b -> PacketDistributor.sendToServer(new StationPayloads.Mode(view.at(), mode)))
                    .bounds(left + 8 + i * (modeWidth + 2), top + 152, modeWidth, 18)
                    .tooltip(Tooltip.create(Component.translatable(mode.translationKey() + "_hint"))).build()));
        }
        addRenderableWidget(Button.builder(Component.translatable("screen.openchannel.station_transmitter"),
                        b -> PacketDistributor.sendToServer(new dev.openchannel.network.TransmitterPayloads.Open(
                                dev.openchannel.network.TransmitterPayloads.Kind.STATION, view.at(), 0)))
                .bounds(left + 8, top + 174, PANEL_WIDTH - 16, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(left + PANEL_WIDTH / 2 - 50, top + PANEL_HEIGHT - 26, 100, 18).build());
        refresh();
    }

    private void refresh() {
        if (sourceButton != null) {
            sourceButton.setMessage(Component.translatable("screen.openchannel.station_source",
                    view.source().isBlank() ? Component.translatable("screen.openchannel.station_source_none")
                            : Component.literal(font.plainSubstrByWidth(sourceTitle(), PANEL_WIDTH - 80))));
        }
        if (playButton != null) {
            playButton.active = view.on() && !view.source().isBlank();
            playButton.setMessage(Component.translatable(view.running() ? "screen.openchannel.station_stop"
                    : "screen.openchannel.station_start"));
        }
        if (positionBar != null) positionBar.follow();
        boolean anyFiles = !view.files().isEmpty();
        if (previousButton != null) previousButton.active = anyFiles;
        if (nextButton != null) nextButton.active = anyFiles;
        modeButtons.forEach((mode, button) -> {
            boolean chosen = mode == view.mode();
            button.setMessage(chosen
                    ? Component.literal("> ").append(Component.translatable(mode.translationKey()))
                            .withStyle(ChatFormatting.GREEN)
                    : Component.translatable(mode.translationKey()));
        });
        if (powerButton != null) {
            powerButton.setMessage(Component.translatable(view.on() ? "screen.openchannel.station_on"
                    : "screen.openchannel.station_off").withStyle(view.on() ? ChatFormatting.GREEN : ChatFormatting.RED));
        }
    }

    private long position() {
        long at = view.positionMillis() + (view.running() ? net.minecraft.Util.getMillis() - viewedAt : 0);
        if (view.lengthMillis() <= 0) return at;
        return view.mode() == dev.openchannel.station.PlayMode.LOOP_SAME ? at % view.lengthMillis()
                : Math.min(at, view.lengthMillis());
    }

    private void control(boolean running, long positionMillis) {
        PacketDistributor.sendToServer(new StationPayloads.Control(view.at(), running, positionMillis));
    }

    private static String clock(long millis) {
        long seconds = Math.max(0, millis) / 1000;
        return String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private final class Position extends net.minecraft.client.gui.components.AbstractSliderButton {
        private boolean held;

        Position(int x, int y, int width, int height) {
            super(x, y, width, height, Component.empty(), 0);
        }

        void follow() {
            active = view.on() && !view.source().isBlank() && view.lengthMillis() > 0;
            if (view.lengthMillis() == StationView.LIVE) {
                value = 1;
                setMessage(Component.translatable("screen.openchannel.station_live").withStyle(ChatFormatting.RED));
                return;
            }
            if (!held) value = view.lengthMillis() > 0 ? Math.clamp((double) position() / view.lengthMillis(), 0, 1) : 0;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            if (view.source().isBlank() || !view.on()) {
                setMessage(Component.literal("-:-- / -:--"));
            } else if (view.lengthMillis() <= 0) {
                setMessage(Component.translatable("screen.openchannel.station_loading"));
            } else {
                long at = held ? (long) (value * view.lengthMillis()) : position();
                setMessage(Component.literal(clock(at) + " / " + clock(view.lengthMillis())));
            }
        }

        @Override
        protected void applyValue() {}

        @Override
        public void onClick(double mouseX, double mouseY) {
            held = true;
            super.onClick(mouseX, mouseY);
        }

        @Override
        public void onRelease(double mouseX, double mouseY) {
            super.onRelease(mouseX, mouseY);
            if (!held) return;
            held = false;
            long at = (long) (value * view.lengthMillis());
            viewedAt = net.minecraft.Util.getMillis();
            view = new StationView(view.at(), view.name(), view.frequency(), view.source(), view.on(), view.files(),
                    view.status(), view.listeners(), view.landline(), view.route(), view.via(), view.leftOff(),
                    view.running(), at, view.lengthMillis(), view.mode(), view.links(), view.mayAddLinks(),
                    view.folder());
            control(view.running(), at);
        }
    }

    private String sourceTitle() {
        for (dev.openchannel.station.Links.Link link : view.links()) {
            if (link.url().equals(view.source())) return link.title();
        }
        return view.source();
    }

    private void openFiles() {
        if (minecraft != null) {
            minecraft.setScreen(new StationFilesScreen(this, view, file -> apply(view.frequency(), file, view.on())));
        }
    }

    private void skip(boolean forward) {
        PacketDistributor.sendToServer(new StationPayloads.Skip(view.at(), forward));
    }

    private void apply(Frequency frequency, String source, boolean on) {
        String name = nameBox != null ? nameBox.getValue() : view.name();
        PacketDistributor.sendToServer(new StationPayloads.Apply(view.at(), name, frequency, source, on));
    }

    private boolean inputValid() {
        return band.contains(input.frequency());
    }

    @Override
    public void tick() {
        if (++ticks % PEEK_TICKS == 0) PacketDistributor.sendToServer(new StationPayloads.Peek(view.at()));
        if (positionBar != null) positionBar.follow();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
        panel(graphics, left, top, PANEL_WIDTH, PANEL_HEIGHT);
        slot(graphics, left + 8, top + DISPLAY_TOP, PANEL_WIDTH - 16, DISPLAY_HEIGHT);
        slot(graphics, left + 8, top + STATUS_TOP, PANEL_WIDTH - 16, 34);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawString(font, title, left + 8, top + 6, COLOR_LABEL, false);
        graphics.drawString(font, Component.translatable("screen.openchannel.station_name"), left + 8, top + 22,
                COLOR_LABEL, false);

        String digits = typing
                ? (inputValid() ? BandPlan.DEFAULT.display(input.frequency()) : input.display())
                : BandPlan.DEFAULT.display(view.frequency());
        int colour = typing ? (inputValid() ? COLOR_TYPING : COLOR_DIGITS_INVALID) : COLOR_DIGITS;
        float scale = 2.0f;
        int centerX = left + PANEL_WIDTH / 2;
        graphics.pose().pushPose();
        graphics.pose().translate(centerX - font.width(digits) * scale / 2f + 1,
                top + DISPLAY_TOP + (DISPLAY_HEIGHT - font.lineHeight * scale) / 2f + 1, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, digits, 0, 0, colour, true);
        graphics.pose().popPose();
        Component hint = typing
                ? (inputValid() ? Component.translatable("screen.openchannel.station_enter")
                        : Component.translatable("screen.openchannel.band", BandPlan.DEFAULT.format(band.minimum()),
                        BandPlan.DEFAULT.format(band.maximum())))
                : Component.translatable("screen.openchannel.station_click_to_tune");
        graphics.drawString(font, hint, centerX - font.width(hint) / 2, top + DISPLAY_TOP + DISPLAY_HEIGHT + 2,
                typing && !inputValid() ? 0xFFAA0000 : COLOR_LABEL, false);

        Component status = switch (view.status()) {
            case OFF -> Component.translatable("screen.openchannel.station_status_off").withStyle(ChatFormatting.GRAY);
            case NO_SOURCE -> Component.translatable("screen.openchannel.station_status_no_source")
                    .withStyle(ChatFormatting.GOLD);
            case MISSING -> Component.translatable("screen.openchannel.station_status_missing", view.source())
                    .withStyle(ChatFormatting.RED);
            case NOT_CONNECTED -> Component.translatable("screen.openchannel.station_status_not_connected")
                    .withStyle(ChatFormatting.RED);
            case LEFT_OFF -> Component.translatable("screen.openchannel.station_status_left_off")
                    .withStyle(ChatFormatting.GOLD);
            case QUIET -> Component.translatable("screen.openchannel.station_status_quiet",
                    BandPlan.DEFAULT.display(view.frequency())).withStyle(ChatFormatting.YELLOW);
            case ON_AIR -> Component.translatable("screen.openchannel.station_status_on_air", view.listeners())
                    .withStyle(ChatFormatting.GREEN);
            case NO_POWER -> Component.translatable("screen.openchannel.station_status_no_power")
                    .withStyle(ChatFormatting.RED);
        };
        Component wired = view.landline() == StationView.NOT_CONNECTED
                ? Component.translatable("screen.openchannel.station_not_wired").withStyle(ChatFormatting.RED)
                : switch (view.route()) {
                    case NO_TRANSMITTER -> Component.translatable("screen.openchannel.station_route_no_transmitter")
                            .withStyle(ChatFormatting.GOLD);
                    case NOT_WIRED -> Component.translatable("screen.openchannel.station_route_not_wired")
                            .withStyle(ChatFormatting.GOLD);
                    case NO_BASE -> Component.translatable("screen.openchannel.station_route_no_base")
                            .withStyle(ChatFormatting.GOLD);
                    case ON_AIR -> Component.translatable("screen.openchannel.station_route_on_air", view.via())
                            .withStyle(ChatFormatting.GREEN);
                };
        List<net.minecraft.util.FormattedCharSequence> lines = new java.util.ArrayList<>(
                font.split(wired, PANEL_WIDTH - 28));
        lines.addAll(font.split(status, PANEL_WIDTH - 28));
        int shown = Math.min(3, lines.size());
        int y = top + STATUS_TOP + (34 - shown * 10) / 2 + 1;
        for (int i = 0; i < shown; i++) {
            graphics.drawString(font, lines.get(i), left + 14, y + i * 10, 0xFFFFFFFF, false);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean onDisplay = mouseX >= left + 8 && mouseX < left + PANEL_WIDTH - 8 && mouseY >= top + DISPLAY_TOP
                && mouseY < top + DISPLAY_TOP + DISPLAY_HEIGHT;
        if (button == 0 && onDisplay) {
            if (!typing) {
                typing = true;
                input = new FrequencyInput(band.wholeDigits());
                if (nameBox != null) nameBox.setFocused(false);
                setFocused(null);
            }
            return true;
        }
        typing = false;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        if (typing && character >= '0' && character <= '9') {
            input.typeDigit(character - '0');
            return true;
        }
        return super.charTyped(character, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (typing) {
            switch (keyCode) {
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                    if (inputValid()) {
                        apply(input.frequency(), view.source(), view.on());
                        typing = false;
                    }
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
                    typing = false;
                    return true;
                }
                default -> {}
            }
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && nameBox != null
                && nameBox.isFocused()) {
            apply(view.frequency(), view.source(), view.on());
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (nameBox != null && !nameBox.getValue().equals(view.name())) apply(view.frequency(), view.source(), view.on());
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    static void panel(GuiGraphics graphics, int x, int y, int width, int height) {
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

    static void slot(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x, y, x + width, y + height, COLOR_SLOT);
        graphics.fill(x, y, x + width - 1, y + 1, COLOR_SLOT_SHADOW);
        graphics.fill(x, y, x + 1, y + height - 1, COLOR_SLOT_SHADOW);
        graphics.fill(x + 1, y + height - 1, x + width, y + height, COLOR_HIGHLIGHT);
        graphics.fill(x + width - 1, y + 1, x + width, y + height, COLOR_HIGHLIGHT);
    }
}
