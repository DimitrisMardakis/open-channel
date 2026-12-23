package dev.openchannel.client;

import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.station.StationPayloads;
import dev.openchannel.station.StationView;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;

public class StationScreen extends Screen {
    private static final int PANEL_WIDTH = 236;
    private static final int PANEL_HEIGHT = 244;
    private static final int DISPLAY_TOP = 40;
    private static final int DISPLAY_HEIGHT = 30;
    private static final int STATUS_TOP = 176;
    private static final int PEEK_TICKS = 20;

    private static final int COLOR_PANEL = 0xFFC6C6C6;
    private static final int COLOR_HIGHLIGHT = 0xFFFFFFFF;
    private static final int COLOR_SHADOW = 0xFF555555;
    private static final int COLOR_OUTLINE = 0xFF000000;
    private static final int COLOR_SLOT = 0xFF8B8B8B;
    private static final int COLOR_SLOT_SHADOW = 0xFF373737;
    private static final int COLOR_LABEL = 0xFF404040;
    private static final int COLOR_DIGITS = 0xFFFFFFFF;
    private static final int COLOR_NO_TRANSMITTER = 0xFF888888;
    private static final int COLOR_WORKS = 0xFF55FF55;
    private static final int COLOR_TROUBLE = 0xFFFF5555;
    private static final float[] DIGIT_SCALES = {2.0f, 1.5f, 1.0f};
    private static final int TOOLTIP_WIDTH = 200;

    private StationView view;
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
        powerButton = addRenderableWidget(Button.builder(Component.empty(), b -> apply(view.source(), !view.on()))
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
            view = view.movedTo(at);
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
            minecraft.setScreen(new StationFilesScreen(this, view, file -> apply(file, view.on())));
        }
    }

    private void skip(boolean forward) {
        PacketDistributor.sendToServer(new StationPayloads.Skip(view.at(), forward));
    }

    private void apply(String source, boolean on) {
        String name = nameBox != null ? nameBox.getValue() : view.name();
        PacketDistributor.sendToServer(new StationPayloads.Apply(view.at(), name, source, on));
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

        List<StationView.Outlet> outlets = view.outlets();
        if (outlets.isEmpty()) {
            digits(graphics, "--.--", COLOR_NO_TRANSMITTER, DIGIT_SCALES[0], cell(0));
        }
        float scale = digitScale();
        for (int i = 0; i < outlets.size(); i++) {
            digits(graphics, BandPlan.DEFAULT.display(outlets.get(i).frequency()), colourOf(outlets.get(i)), scale, cell(i));
        }
        Component hint = view.leftOut() > 0
                ? Component.translatable("screen.openchannel.station_left_out", outlets.size())
                : Component.translatable(outlets.isEmpty() ? "screen.openchannel.station_no_transmitter_frequency"
                        : outlets.size() == 1 ? "screen.openchannel.station_frequency_from_transmitter"
                        : "screen.openchannel.station_frequency_from_transmitters");
        graphics.drawString(font, hint, left + PANEL_WIDTH / 2 - font.width(hint) / 2,
                top + DISPLAY_TOP + DISPLAY_HEIGHT + 2, COLOR_LABEL, false);

        List<net.minecraft.util.FormattedCharSequence> lines = new java.util.ArrayList<>();
        for (Component line : statusLines()) lines.addAll(font.split(line, PANEL_WIDTH - 28));
        int shown = Math.min(3, lines.size());
        int y = top + STATUS_TOP + (34 - shown * 10) / 2 + 1;
        for (int i = 0; i < shown; i++) {
            graphics.drawString(font, lines.get(i), left + 14, y + i * 10, 0xFFFFFFFF, false);
        }
        for (int i = 0; i < outlets.size(); i++) {
            if (!cell(i).containsPoint(mouseX, mouseY)) continue;
            graphics.renderTooltip(font, tooltip(outlets.get(i)), mouseX, mouseY);
        }
    }

    private ScreenRectangle cell(int index) {
        int count = view.outlets().size(), width = PANEL_WIDTH - 16;
        int rows = Math.max(1, (count + 1) / 2), height = DISPLAY_HEIGHT / rows;
        boolean alone = count < 2 || index == count - 1 && count % 2 == 1;
        return new ScreenRectangle(left + 8 + (alone ? 0 : index % 2 * width / 2),
                top + DISPLAY_TOP + index / 2 * height, alone ? width : width / 2, height);
    }

    private float digitScale() {
        for (float scale : DIGIT_SCALES) {
            boolean fits = true;
            for (int i = 0; i < view.outlets().size(); i++) {
                ScreenRectangle cell = cell(i);
                String text = BandPlan.DEFAULT.display(view.outlets().get(i).frequency());
                fits &= font.width(text) * scale <= cell.width() - 6 && font.lineHeight * scale <= cell.height();
            }
            if (fits) return scale;
        }
        return DIGIT_SCALES[DIGIT_SCALES.length - 1];
    }

    private void digits(GuiGraphics graphics, String text, int colour, float scale, ScreenRectangle cell) {
        graphics.pose().pushPose();
        graphics.pose().translate(cell.left() + cell.width() / 2 - font.width(text) * scale / 2f + 1,
                cell.top() + (cell.height() - font.lineHeight * scale) / 2f + 1, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, text, 0, 0, colour, true);
        graphics.pose().popPose();
    }

    private int colourOf(StationView.Outlet outlet) {
        if (view.outlets().size() == 1 || !view.on()) return COLOR_DIGITS;
        if (outlet.route() == Transmitter.Status.SWITCHED_OFF) return COLOR_NO_TRANSMITTER;
        return outlet.works() ? COLOR_WORKS : COLOR_TROUBLE;
    }

    private List<net.minecraft.util.FormattedCharSequence> tooltip(StationView.Outlet outlet) {
        List<net.minecraft.util.FormattedCharSequence> lines = new java.util.ArrayList<>();
        lines.add(Component.literal(BandPlan.DEFAULT.display(outlet.frequency())).getVisualOrderText());
        lines.addAll(font.split(route(outlet), TOOLTIP_WIDTH));
        if (outlet.problem() != null) lines.addAll(font.split(status(outlet.problem()), TOOLTIP_WIDTH));
        return lines;
    }

    private List<Component> statusLines() {
        Component status = status(view.status());
        if (view.landline() == StationView.NOT_CONNECTED) {
            return List.of(Component.translatable("screen.openchannel.station_not_wired").withStyle(ChatFormatting.RED),
                    status);
        }
        List<StationView.Outlet> outlets = view.outlets();
        if (outlets.isEmpty()) {
            return List.of(Component.translatable("screen.openchannel.station_route_no_transmitter")
                    .withStyle(ChatFormatting.GOLD), status);
        }
        if (outlets.size() == 1) return List.of(route(outlets.getFirst()), status);
        List<Component> lines = new java.util.ArrayList<>();
        StationView.Outlet trouble = outlets.stream().filter(outlet -> !outlet.works()).findFirst().orElse(null);
        if (trouble == null) {
            lines.add(Component.translatable("screen.openchannel.station_outlets", outlets.size())
                    .withStyle(ChatFormatting.GREEN));
        } else {
            Component why = trouble.problem() == null ? route(trouble) : status(trouble.problem());
            lines.add(Component.translatable("screen.openchannel.station_outlet_trouble",
                    BandPlan.DEFAULT.display(trouble.frequency()), why).withStyle(why.getStyle()));
        }
        boolean wholeStation = switch (view.status()) {
            case OFF, NO_SOURCE, MISSING, NOT_CONNECTED -> true;
            default -> false;
        };
        if (wholeStation || view.anyWorks()) lines.add(status);
        return lines;
    }

    private Component status(StationView.Status status) {
        return switch (status) {
            case OFF -> Component.translatable("screen.openchannel.station_status_off").withStyle(ChatFormatting.GRAY);
            case NO_SOURCE -> Component.translatable("screen.openchannel.station_status_no_source")
                    .withStyle(ChatFormatting.GOLD);
            case MISSING -> Component.translatable("screen.openchannel.station_status_missing", view.source())
                    .withStyle(ChatFormatting.RED);
            case NOT_CONNECTED -> Component.translatable("screen.openchannel.station_status_not_connected")
                    .withStyle(ChatFormatting.RED);
            case LEFT_OFF -> Component.translatable("screen.openchannel.station_status_left_off")
                    .withStyle(ChatFormatting.GOLD);
            case QUIET -> (view.outlets().size() > 1
                    ? Component.translatable("screen.openchannel.station_status_quiet_all")
                    : Component.translatable("screen.openchannel.station_status_quiet", view.outlets().isEmpty() ? "--.--"
                            : BandPlan.DEFAULT.display(view.outlets().getFirst().frequency())))
                    .withStyle(ChatFormatting.YELLOW);
            case ON_AIR -> Component.translatable("screen.openchannel.station_status_on_air", view.listeners())
                    .withStyle(ChatFormatting.GREEN);
            case NO_POWER -> Component.translatable("screen.openchannel.station_status_no_power")
                    .withStyle(ChatFormatting.RED);
            case NO_DIPOLE -> Component.translatable("screen.openchannel.station_status_no_dipole")
                    .withStyle(ChatFormatting.RED);
            case OUTSIDE_COLLINEAR -> Component.translatable("screen.openchannel.station_status_outside_collinear")
                    .withStyle(ChatFormatting.RED);
            case OFF_TUNE -> Component.translatable("screen.openchannel.station_status_off_tune")
                    .withStyle(ChatFormatting.RED);
        };
    }

    private Component route(StationView.Outlet outlet) {
        return switch (outlet.route()) {
            case NO_TRANSMITTER -> Component.translatable("screen.openchannel.station_route_no_transmitter")
                    .withStyle(ChatFormatting.GOLD);
            case SWITCHED_OFF -> Component.translatable("screen.openchannel.station_route_switched_off")
                    .withStyle(ChatFormatting.GOLD);
            case NOT_WIRED -> Component.translatable("screen.openchannel.station_route_not_wired")
                    .withStyle(ChatFormatting.GOLD);
            case NO_BASE -> Component.translatable("screen.openchannel.station_route_no_base")
                    .withStyle(ChatFormatting.GOLD);
            case TOO_CLOSE -> Component.translatable("screen.openchannel.station_route_too_close")
                    .withStyle(ChatFormatting.GOLD);
            case ON_AIR -> Component.translatable("screen.openchannel.station_route_on_air", outlet.via())
                    .withStyle(ChatFormatting.GREEN);
        };
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && nameBox != null
                && nameBox.isFocused()) {
            apply(view.source(), view.on());
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (nameBox != null && !nameBox.getValue().equals(view.name())) apply(view.source(), view.on());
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
