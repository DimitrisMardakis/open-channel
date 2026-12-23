package dev.openchannel.client;

import com.mojang.math.Axis;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.draft.DraftAntenna;
import dev.openchannel.draft.DraftLink;
import dev.openchannel.draft.DraftLive;
import dev.openchannel.draft.DraftPayloads;
import dev.openchannel.draft.DraftPin;
import dev.openchannel.draft.DraftReach;
import dev.openchannel.draft.DraftSpot;
import dev.openchannel.draft.DraftTower;
import dev.openchannel.draft.DraftingTableBlockEntity;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatching;
import dev.openchannel.signal.AntennaSize;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.PanelPattern;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.TerrainProfile;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public class DraftScreen extends Screen {
    private static final int MOST_WIDTH = 640;
    private static final int MOST_HEIGHT = 420;
    private static final int SIDE = 128;
    private static final int CUT = 44;
    private static final int LOW_CUT = 36;
    private static final int LOW_PANEL = 260;
    private static final int ROW = 17;
    private static final int FIELD = 50;
    private static final int FIELD_WIDTH = SIDE - FIELD;
    private static final int LIST_TOP = ROW * 6 + 20;
    private static final int TOOLTIP_WIDTH = 200;
    private static final int LEAST_ZOOM = -2;
    private static final int MOST_ZOOM = 11;
    private static final int USUAL_ZOOM = 4;
    private static final int GRID_ROOM = 64;
    private static final int LABEL_ROOM = 60;
    private static final int BEAM = 26;
    private static final int HEARING_WIDTH = 120;
    private static final double GRAB = 9;
    private static final double DRAG_SLACK = 2;
    private static final long KEEP_MINE_MILLIS = 1_500;
    private static final long LINK_NANOS = 3_000_000;
    private static final int SEND_EVERY = 4;

    private static final int LABEL = 0xFF404040;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BAD = 0xFFFF5555;
    private static final int TYPED = 0xFFE0E0E0;
    private static final int INK = 0xFF2B2722;
    private static final int GRID = 0xFF8F8778;
    private static final int PICKED = 0xFFB3261E;
    private static final int BEAM_COLOUR = 0xFF2D4F7C;
    private static final int CLEAR = 0xFF1F6B3A;
    private static final int WEAK = 0xFFB0641A;
    private static final int NONE = 0xFF9B2F2F;
    private static final int FAINT = 0x58000000;
    private static final int EARTH = 0xFFB9AE99;
    private static final int GUESSED_EARTH = 0xFFDDD4C1;
    private static final String[] COMPASS = {"N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW",
            "WSW", "W", "WNW", "NW", "NNW"};

    private record Pair(UUID a, UUID b) {}

    private record Known(DraftSpot a, DraftSpot b, int revision, DraftLink link) {}

    private record Drawn(Component text, int x, int y, int colour) {}

    private record LastView(BlockPos at, double x, double z, int zoom) {}

    @Nullable private static LastView lastView;
    private static boolean showHearing = true;

    private final BlockPos at;
    private final DraftGround ground = new DraftGround();
    private final DraftPaper paper = new DraftPaper();
    private final DraftHearing hearing = new DraftHearing();
    private final Map<UUID, Long> edited = new HashMap<>();
    private final Map<UUID, Long> removed = new HashMap<>();
    private final Map<UUID, DraftPin> unsent = new java.util.LinkedHashMap<>();
    private final Map<Pair, Known> known = new HashMap<>();
    private List<DraftPin> pins = new ArrayList<>();
    private List<DraftTower> towers = List.of();
    private List<DraftPin> served;
    private List<DraftLive> live = new ArrayList<>();
    private int nextPair;
    private int ticks;

    private SignalModel signal;
    private PathLossCache.Settings settings;
    private double clearDb;

    private double centreX, centreZ;
    private int zoom = USUAL_ZOOM;
    private boolean placed;
    @Nullable private UUID picked;
    @Nullable private UUID looked;
    private int listScroll;

    private boolean panning;
    private boolean moving;
    private boolean moved;
    private double pressX, pressY, grabX, grabY;

    private int left, top, panelWidth, panelHeight, mapX, mapY, mapWidth, mapHeight, sideX, listY, listHeight, cutY, cutHeight;
    private EditBox nameBox, frequencyBox, heightBox;
    private Button antennaButton, cableButton, newButton, removeButton;
    private Button rangeButton;
    private Aim aimSlider;
    private boolean handheldRange = true;
    private boolean filling;

    private DraftScreen(DraftPayloads.Plan plan) {
        super(Component.translatable("block.openchannel.drafting_table"));
        this.at = plan.at();
        this.served = plan.pins();
        this.pins.addAll(plan.pins());
        this.live.addAll(plan.live());
    }

    static void register() {
        DraftPayloads.planShown = DraftScreen::show;
        DraftPayloads.groundShown = sheet -> {
            if (Minecraft.getInstance().screen instanceof DraftScreen open) open.ground.receive(sheet);
        };
        DraftPayloads.towersShown = shown -> {
            if (!(Minecraft.getInstance().screen instanceof DraftScreen open) || !open.at.equals(shown.at())) return;
            open.towers = shown.towers();
            if (open.picked != null && open.spot(open.picked) == null) open.pick(null);
        };
    }

    private static void show(DraftPayloads.Plan plan) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof DraftScreen open && open.at.equals(plan.at())) {
            open.served = plan.pins();
            open.live = new ArrayList<>(plan.live());
            open.merge();
        } else if (plan.open()) {
            minecraft.setScreen(new DraftScreen(plan));
        }
    }

    private void merge() {
        Map<UUID, DraftPin> mine = new HashMap<>();
        for (DraftPin pin : pins) mine.put(pin.id(), pin);
        List<DraftPin> merged = new ArrayList<>();
        for (DraftPin pin : served) {
            DraftPin here = mine.remove(pin.id());
            if (removed.containsKey(pin.id())) continue;
            merged.add(here != null && (edited.containsKey(pin.id()) || here.equals(pin)) ? here : pin);
        }
        for (DraftPin pin : pins) if (mine.containsKey(pin.id()) && edited.containsKey(pin.id())) merged.add(pin);
        pins = merged;
        if (picked != null && spot(picked) == null) pick(null);
        else fill(false);
    }

    @Override
    protected void init() {
        signal = OpenChannelConfig.signalModel();
        settings = OpenChannelConfig.pathLossSettings();
        clearDb = OpenChannelConfig.CLEAR_MARGIN_DB.get();
        panelWidth = Math.min(width - 8, MOST_WIDTH);
        panelHeight = Math.min(height - 8, MOST_HEIGHT);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        mapX = left + 9;
        mapY = top + 19;
        mapWidth = panelWidth - SIDE - 24;
        cutHeight = panelHeight < LOW_PANEL ? LOW_CUT : CUT;
        cutY = top + panelHeight - 8 - cutHeight;
        mapHeight = cutY - 5 - mapY;
        sideX = left + panelWidth - 8 - SIDE;
        listY = top + 18 + LIST_TOP;
        listHeight = cutY - 4 - listY;
        if (!placed) place();

        int fieldX = sideX + FIELD, y = top + 18;
        nameBox = addRenderableWidget(new EditBox(font, fieldX, y, FIELD_WIDTH, 15,
                Component.translatable("screen.openchannel.draft_name")));
        nameBox.setMaxLength(DraftPin.NAME_LIMIT);
        nameBox.setResponder(text -> edit(pin -> pin.named(text)));
        antennaButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
            edit(pin -> pin.with(pin.antenna().next()));
            fill(true);
        }).bounds(fieldX, y + ROW, FIELD_WIDTH, 16).tooltip(tip("draft_antenna_hint")).build());
        frequencyBox = addRenderableWidget(new EditBox(font, fieldX, y + ROW * 2, FIELD_WIDTH - 24, 15,
                Component.translatable("screen.openchannel.draft_frequency")));
        frequencyBox.setMaxLength(7);
        frequencyBox.setTooltip(tip("draft_frequency_hint"));
        frequencyBox.setResponder(text -> {
            Optional<Frequency> typed = typedFrequency(text);
            frequencyBox.setTextColor(typed.isPresent() ? TYPED : BAD);
            typed.ifPresent(frequency -> edit(pin -> pin.on(frequency)));
        });
        heightBox = addRenderableWidget(new EditBox(font, fieldX, y + ROW * 3, FIELD_WIDTH, 15,
                Component.translatable("screen.openchannel.draft_height")));
        heightBox.setMaxLength(3);
        heightBox.setFilter(text -> text.chars().allMatch(Character::isDigit));
        heightBox.setTooltip(tip("draft_height_hint"));
        heightBox.setResponder(text -> {
            boolean good = goodHeight(text);
            heightBox.setTextColor(good ? TYPED : BAD);
            if (good) edit(pin -> pin.tall(Integer.parseInt(text)));
        });
        cableButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
            edit(pin -> pin.with(DraftPin.CABLES.get((DraftPin.CABLES.indexOf(pin.cable()) + 1)
                    % DraftPin.CABLES.size())));
            fill(true);
        }).bounds(fieldX, y + ROW * 4, FIELD_WIDTH, 16).build());
        aimSlider = addRenderableWidget(new Aim(fieldX, y + ROW * 5, FIELD_WIDTH, 16));
        newButton = addRenderableWidget(Button.builder(Component.translatable("screen.openchannel.draft_new"),
                b -> add(centreX, centreZ)).bounds(sideX, listY - 18, SIDE / 2 - 1, 16).build());
        removeButton = addRenderableWidget(Button.builder(Component.translatable("screen.openchannel.draft_remove"),
                b -> remove()).bounds(sideX + SIDE / 2 + 1, listY - 18, SIDE / 2 - 1, 16).build());
        rangeButton = addRenderableWidget(Button.builder(Component.empty(), b -> {
            handheldRange = !handheldRange;
            updateRangeButton();
        }).bounds(left + panelWidth / 2 - 75, top + 1, 130, 16)
                .tooltip(tip("draft_handheld_range_hint")).build());
        updateRangeButton();
        addRenderableWidget(Button.builder(hearingText(), b -> {
            showHearing = !showHearing;
            b.setMessage(hearingText());
        }).bounds(mapX + mapWidth + 1 - HEARING_WIDTH, top + 4, HEARING_WIDTH, 13).tooltip(tip("draft_hearing_hint")).build());
        fill(true);
    }

    private void updateRangeButton() {
        if (rangeButton != null) {
            rangeButton.setMessage(Component.translatable(handheldRange
                    ? "screen.openchannel.draft_handheld_range_on"
                    : "screen.openchannel.draft_handheld_range_off"));
        }
    }

    private static Component hearingText() {
        return Component.translatable(showHearing ? "screen.openchannel.draft_hearing_on" : "screen.openchannel.draft_hearing_off");
    }

    private static Tooltip tip(String key) {
        return Tooltip.create(Component.translatable("screen.openchannel." + key));
    }

    private void place() {
        placed = true;
        centreX = minecraft.player == null ? at.getX() : minecraft.player.getX();
        centreZ = minecraft.player == null ? at.getZ() : minecraft.player.getZ();
        if (lastView != null && lastView.at().equals(at)) {
            centreX = lastView.x();
            centreZ = lastView.z();
            zoom = lastView.zoom();
        } else if (!pins.isEmpty()) {
            double lowX = Double.MAX_VALUE, lowZ = Double.MAX_VALUE, highX = -Double.MAX_VALUE, highZ = -Double.MAX_VALUE;
            for (DraftPin pin : pins) {
                lowX = Math.min(lowX, pin.x());
                highX = Math.max(highX, pin.x());
                lowZ = Math.min(lowZ, pin.z());
                highZ = Math.max(highZ, pin.z());
            }
            centreX = (lowX + highX) / 2;
            centreZ = (lowZ + highZ) / 2;
            while (zoom < MOST_ZOOM && Math.max((highX - lowX) / mapWidth, (highZ - lowZ) / mapHeight) * 1.3 > blocks()) {
                zoom++;
            }
        }
    }

    private double blocks() {
        return Math.pow(2, zoom / 2.0);
    }

    private double screenX(double x) {
        return mapX + mapWidth / 2.0 + (x - centreX) / blocks();
    }

    private double screenY(double z) {
        return mapY + mapHeight / 2.0 + (z - centreZ) / blocks();
    }

    private double worldX(double x) {
        return centreX + (x - mapX - mapWidth / 2.0) * blocks();
    }

    private double worldZ(double y) {
        return centreZ + (y - mapY - mapHeight / 2.0) * blocks();
    }

    @Nullable
    private DraftPin find(@Nullable UUID id) {
        for (DraftPin pin : pins) if (pin.id().equals(id)) return pin;
        return null;
    }

    @Nullable
    private DraftSpot spot(@Nullable UUID id) {
        for (DraftTower tower : towers) if (tower.id().equals(id)) return tower;
        return find(id);
    }

    private List<DraftSpot> spots() {
        List<DraftSpot> all = new ArrayList<>(pins);
        all.addAll(towers);
        return all;
    }

    private static Component nameOf(DraftSpot spot) {
        return spot instanceof DraftTower && spot.name().isBlank()
                ? Component.translatable("screen.openchannel.draft_unnamed") : Component.literal(spot.name());
    }

    private void pick(@Nullable UUID id) {
        if (id != null && picked != null && !id.equals(picked)) looked = picked;
        picked = id;
        listScroll = 0;
        fill(true);
    }

    private void edit(java.util.function.UnaryOperator<DraftPin> change) {
        DraftPin pin = find(picked);
        if (filling || pin == null) return;
        DraftPin fresh = change.apply(pin);
        if (fresh.equals(pin)) return;
        pins.set(pins.indexOf(pin), fresh);
        changed(fresh);
    }

    private void changed(DraftPin pin) {
        edited.put(pin.id(), Util.getMillis());
        unsent.put(pin.id(), pin);
    }

    private void add(double x, double z) {
        if (full()) return;
        int number = pins.size() + 1;
        while (taken(number)) number++;
        DraftPin pin = DraftPin.at(Component.translatable("screen.openchannel.draft_pin", number).getString(),
                (int) Math.floor(x), (int) Math.floor(z));
        DraftSpot like = spot(picked);
        if (like instanceof DraftPin other) {
            pin = pin.with(other.antenna()).on(other.frequency()).tall(other.height()).with(other.cable());
        } else if (like instanceof DraftTower tower) {
            pin = tower.copiedTo(pin);
        }
        pins.add(pin);
        changed(pin);
        pick(pin.id());
    }

    private boolean taken(int number) {
        String name = Component.translatable("screen.openchannel.draft_pin", number).getString();
        for (DraftPin pin : pins) if (pin.name().equals(name)) return true;
        return false;
    }

    private boolean full() {
        return pins.size() >= DraftingTableBlockEntity.MOST_PINS;
    }

    private void remove() {
        DraftPin pin = find(picked);
        if (pin == null) return;
        pins.remove(pin);
        edited.remove(pin.id());
        unsent.remove(pin.id());
        removed.put(pin.id(), Util.getMillis());
        PacketDistributor.sendToServer(new DraftPayloads.Remove(at, pin.id()));
        picked = null;
        fill(true);
    }

    private void send() {
        for (DraftPin pin : unsent.values()) PacketDistributor.sendToServer(new DraftPayloads.Put(at, pin));
        unsent.clear();
    }

    private Optional<Frequency> typedFrequency(String text) {
        DraftPin pin = find(picked);
        return DraftPin.frequencyOf(text).filter(frequency -> pin != null && pin.antenna().fits(frequency)
                && OpenChannelConfig.bandOrDefault().contains(frequency));
    }

    private static boolean goodHeight(String text) {
        if (text.isEmpty()) return false;
        int height = Integer.parseInt(text);
        return height >= 1 && height <= dev.openchannel.block.AntennaMast.MOST_BLOCKS;
    }

    private static String number(Frequency frequency) {
        return AntennaMatching.mediumWave(frequency) ? Long.toString(Math.round(frequency.hertz() / 1000))
                : frequency.toString();
    }

    private void fill(boolean everything) {
        if (nameBox == null) return;
        DraftPin pin = find(picked);
        boolean here = pin != null;
        nameBox.visible = frequencyBox.visible = heightBox.visible = here;
        antennaButton.visible = cableButton.visible = here;
        aimSlider.visible = here && pin.antenna() == DraftAntenna.PANEL;
        removeButton.active = here;
        newButton.active = !full();
        newButton.setTooltip(tip(full() ? "draft_full" : "draft_new_hint"));
        if (!here) return;
        filling = true;
        if (everything || !nameBox.isFocused()) set(nameBox, pin.name());
        if (everything || !frequencyBox.isFocused()) set(frequencyBox, number(pin.frequency()));
        if (everything || !heightBox.isFocused()) set(heightBox, Integer.toString(pin.height()));
        antennaButton.setMessage(Component.translatable(pin.antenna().translationKey()));
        cableButton.setMessage(Component.translatable("feeder.openchannel." + pin.cable().id()));
        if (!moving) aimSlider.follow(pin);
        filling = false;
    }

    private static void set(EditBox box, String text) {
        if (box.getValue().equals(text)) return;
        box.setValue(text);
        box.moveCursorToStart(false);
    }

    @Override
    public void tick() {
        ticks++;
        if (minecraft == null || minecraft.level == null
                || !(minecraft.level.getBlockEntity(at) instanceof DraftingTableBlockEntity)) {
            onClose();
            return;
        }
        if (ticks % SEND_EVERY == 0) send();
        if (ticks % 20 == 0) PacketDistributor.sendToServer(new DraftPayloads.Refresh(at));
        if (showHearing) {
            hearing.follow(spot(picked), minecraft.level.dimension(), ground, signal, settings, clearDb,
                    minecraft.level.getSeaLevel());
        }
        ground.ask(at);
        long before = Util.getMillis() - KEEP_MINE_MILLIS;
        boolean settled = edited.entrySet().removeIf(one -> one.getValue() < before && !unsent.containsKey(one.getKey()));
        settled |= removed.values().removeIf(when -> when < before);
        if (settled) merge();
        fill(false);
    }

    @Override
    public void removed() {
        send();
        lastView = new LastView(at, centreX, centreZ, zoom);
        paper.close();
        hearing.close();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void work() {
        long until = System.nanoTime() + LINK_NANOS;
        List<DraftSpot> spots = spots();
        Set<UUID> here = new HashSet<>();
        for (DraftSpot one : spots) here.add(one.id());
        known.keySet().removeIf(pair -> !here.contains(pair.a()) || !here.contains(pair.b()));
        DraftSpot spot = spot(picked);
        if (spot != null) {
            for (DraftSpot other : spots) {
                if (other != spot) refresh(spot, other);
                if (System.nanoTime() > until) return;
            }
        }
        int planned = pins.size(), count = spots.size(), all = planned * count;
        for (int step = 0; step < all && System.nanoTime() < until; step++) {
            nextPair = (nextPair + 1) % all;
            int a = nextPair / count, b = nextPair % count;
            if (a < b) refresh(spots.get(a), spots.get(b));
        }
    }

    private void refresh(DraftSpot a, DraftSpot b) {
        boolean turn = a.id().compareTo(b.id()) > 0;
        DraftSpot from = turn ? b : a, to = turn ? a : b;
        Pair pair = new Pair(from.id(), to.id());
        Known had = known.get(pair);
        if (had != null && had.a() == from && had.b() == to && had.revision() == ground.fineRevision()) return;
        if (minecraft == null || minecraft.level == null) return;
        int revision = ground.fineRevision();
        known.put(pair, new Known(from, to, revision,
                DraftLink.between(from, to, minecraft.level.dimension(), ground, signal, settings)));
    }

    @Nullable
    private DraftLink link(DraftSpot from, DraftSpot to) {
        boolean turn = from.id().compareTo(to.id()) > 0;
        Known here = known.get(turn ? new Pair(to.id(), from.id()) : new Pair(from.id(), to.id()));
        return here == null ? null : turn ? here.link().turned() : here.link();
    }

    private List<DraftLink> links() {
        DraftSpot spot = spot(picked);
        List<DraftLink> out = new ArrayList<>();
        if (spot == null) return out;
        for (DraftSpot other : spots()) {
            DraftLink link = other == spot ? null : link(spot, other);
            if (link != null) out.add(link);
        }
        out.sort(Comparator.comparingDouble((DraftLink link) -> -Math.max(0, link.bestDb()))
                .thenComparingDouble(DraftLink::blocks));
        return out;
    }

    @Nullable
    private DraftLink look(List<DraftLink> links) {
        for (DraftLink link : links) if (link.to().id().equals(looked)) return link;
        return links.isEmpty() ? null : links.getFirst();
    }

    private int colour(double db) {
        return db >= clearDb ? CLEAR : db > 0 ? WEAK : NONE;
    }

    private static Component decibels(double db, boolean guess) {
        return db == DraftLink.DEAF ? Component.translatable("screen.openchannel.draft_nothing")
                : Component.translatable(guess ? "screen.openchannel.draft_db_guess" : "screen.openchannel.draft_db", (int) Math.floor(db));
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(graphics);
        StationScreen.panel(graphics, left, top, panelWidth, panelHeight);
        StationScreen.slot(graphics, mapX - 1, mapY - 1, mapWidth + 2, mapHeight + 2);
        StationScreen.slot(graphics, sideX, listY, SIDE, listHeight);
        StationScreen.slot(graphics, left + 8, cutY, panelWidth - 16, cutHeight);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        work();
        List<DraftLink> links = links();
        DraftLink look = look(links);
        graphics.drawString(font, title, left + 8, top + 6, LABEL, false);
        renderMap(graphics, mouseX, mouseY, look);
        renderFields(graphics);
        renderList(graphics, mouseX, mouseY, links, look);
        renderCut(graphics, look);
    }

    private void renderFields(GuiGraphics graphics) {
        DraftPin pin = find(picked);
        int y = top + 18;
        if (spot(picked) instanceof DraftTower tower) {
            renderTower(graphics, tower, y);
            return;
        }
        if (pin == null) {
            y = wrapped(graphics, Component.translatable("screen.openchannel.draft_empty"), sideX, y + 4, SIDE, LABEL);
            if (!towers.isEmpty()) {
                wrapped(graphics, Component.translatable("screen.openchannel.draft_towers"), sideX, y + 4, SIDE, LABEL);
            }
            return;
        }
        String[] rows = {"draft_name", "draft_antenna", "draft_frequency", "draft_height", "draft_cable"};
        for (int i = 0; i < rows.length; i++) {
            graphics.drawString(font, Component.translatable("screen.openchannel." + rows[i]), sideX, y + i * ROW + 4,
                    LABEL, false);
        }
        String unit = DraftPin.frequencyOf(frequencyBox.getValue()).map(AntennaMatching::mediumWave)
                .orElse(AntennaMatching.mediumWave(pin.frequency())) ? "kHz" : "MHz";
        graphics.drawString(font, unit, sideX + SIDE - 21, y + ROW * 2 + 4, LABEL, false);
        if (pin.antenna() == DraftAntenna.PANEL) {
            graphics.drawString(font, Component.translatable("screen.openchannel.draft_aim"), sideX, y + ROW * 5 + 4,
                    LABEL, false);
        } else if (AntennaMatching.mediumWave(pin.frequency())) {
            graphics.drawString(font, Component.translatable("screen.openchannel.draft_best_height",
                    Math.round(AntennaSize.quarterWaveBlocks(pin.frequency()))), sideX, y + ROW * 5 + 4, LABEL, false);
        }
    }

    private void renderTower(GuiGraphics graphics, DraftTower tower, int y) {
        Antenna antenna = tower.antenna();
        y = wrapped(graphics, nameOf(tower), sideX, y + 2, SIDE, PICKED) + 2;
        y = wrapped(graphics, Component.translatable("screen.openchannel.draft_tower_built",
                Component.translatable(tower.kind().translationKey()), antenna.mastBlocks(),
                Component.translatable(antenna.feeder().translationKey())), sideX, y, SIDE, LABEL) + 2;
        if (tower.sends().isEmpty() && tower.hears().isEmpty()) {
            wrapped(graphics, Component.translatable("screen.openchannel.draft_tower_idle"), sideX, y, SIDE, LABEL);
            return;
        }
        if (!tower.sends().isEmpty()) {
            y = wrapped(graphics, Component.translatable("screen.openchannel.draft_tower_sends", list(tower.sends())),
                    sideX, y, SIDE, LABEL) + 2;
        }
        if (!tower.hears().isEmpty()) {
            wrapped(graphics, Component.translatable("screen.openchannel.draft_tower_hears", list(tower.hears())),
                    sideX, y, SIDE, LABEL);
        }
    }

    private static String list(List<Frequency> frequencies) {
        return frequencies.stream().map(frequency -> number(frequency)
                + (AntennaMatching.mediumWave(frequency) ? " kHz" : " MHz")).collect(Collectors.joining(", "));
    }

    private int wrapped(GuiGraphics graphics, Component text, int x, int y, int room, int colour) {
        for (FormattedCharSequence line : font.split(text, room)) {
            graphics.drawString(font, line, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    private void renderMap(GuiGraphics graphics, int mouseX, int mouseY, @Nullable DraftLink look) {
        double guiScale = minecraft.getWindow().getGuiScale();
        paper.draw(graphics, mapX, mapY, new DraftPaper.View(worldX(mapX), worldZ(mapY), mapWidth, mapHeight, blocks(),
                guiScale, TerrainProfile.UNKNOWN_GROUND_Y, ground.revision()), ground);
        graphics.enableScissor(mapX, mapY, mapX + mapWidth, mapY + mapHeight);
        DraftReach heard = showHearing && spot(picked) != null ? hearing.of(spot(picked)) : null;
        if (heard != null) hearing.draw(graphics, screenX(heard.centreX()), screenY(heard.centreZ()), blocks());
        float small = (float) (Math.ceil(guiScale / 2) / guiScale);
        for (DraftPaper.Label label : paper.labels()) {
            String text = Integer.toString(label.height());
            float x = (float) screenX(label.x()) - font.width(text) * small / 2, y = (float) screenY(label.z()) - 4 * small;
            small(graphics, text, x, y, small, 0xFF000000 | DraftPaper.PAPER, 0xFF4C4740);
        }
        renderGrid(graphics, small);
        DraftSpot pin = spot(picked), under = onMap(mouseX, mouseY) ? spotAt(mouseX, mouseY) : null;
        List<DraftSpot> spots = spots();
        if (handheldRange && pin instanceof DraftPin rangePin) renderHandheldRange(graphics, rangePin);
        renderLive(graphics);
        List<ScreenRectangle> taken = new ArrayList<>();
        List<Drawn> names = new ArrayList<>();
        if (under != null && under != pin) name(under, INK, names, taken);
        if (pin != null) name(pin, PICKED, names, taken);
        for (DraftSpot other : spots) if (other != pin && other != under) name(other, INK, names, taken);
        renderLinks(graphics, spots, look, taken);
        for (Drawn name : names) {
            graphics.fill(name.x() - 1, name.y() - 1, name.x() + font.width(name.text()), name.y() + 8,
                    0xCC000000 | DraftPaper.PAPER);
            graphics.drawString(font, name.text(), name.x(), name.y(), name.colour(), false);
        }
        for (DraftTower tower : towers) if (tower != pin) renderSpot(graphics, tower, INK);
        for (DraftPin other : pins) if (other != pin) renderSpot(graphics, other, INK);
        if (pin != null) renderSpot(graphics, pin, PICKED);
        renderNotes(graphics, mouseX, mouseY);
        graphics.disableScissor();
    }

    private void renderLive(GuiGraphics graphics) {
        for (DraftLive one : live) {
            int x = (int) Math.floor(screenX(one.x() + 0.5)), y = (int) Math.floor(screenY(one.z() + 0.5));
            if (!onMap(x, y)) continue;
            int colour = liveColour(one);
            graphics.fill(x - 2, y - 2, x + 3, y + 3, 0xFF1B1B1B);
            graphics.fill(x - 1, y - 1, x + 2, y + 2, colour);
            String text = one.name();
            if (text.isBlank()) text = switch (one.kind()) {
                case ANTENNA -> "Antenna";
                case STATION -> "Station";
                case RADIO -> "Radio";
            };
            int tx = x + 4, ty = y - 7;
            if (tx + font.width(text) < mapX + mapWidth && ty >= mapY) {
                graphics.fill(tx - 1, ty - 1, tx + font.width(text) + 1, ty + 9, 0xAAFFF8E9);
                graphics.drawString(font, text, tx, ty, colour, false);
            }
        }
    }

    private static int liveColour(DraftLive one) {
        if (!one.active()) return 0xFF777777;
        return switch (one.kind()) {
            case ANTENNA -> 0xFF1F6B3A;
            case STATION -> 0xFF1F4F8B;
            case RADIO -> 0xFF6A3D9A;
        };
    }

    private void renderHandheldRange(GuiGraphics graphics, DraftPin pin) {
        double range = OpenChannelConfig.HANDHELD_RANGE_BLOCKS.get();
        double radius = range / blocks();
        if (radius <= 0) return;
        double x = screenX(pin.x() + 0.5), y = screenY(pin.z() + 0.5);
        int from = Math.max(mapY, (int) Math.floor(y - radius));
        int to = Math.min(mapY + mapHeight - 1, (int) Math.ceil(y + radius));
        for (int row = from; row <= to; row++) {
            double dy = row + 0.5 - y;
            double half = Math.sqrt(Math.max(0, radius * radius - dy * dy));
            int left = Math.max(mapX, (int) Math.floor(x - half));
            int right = Math.min(mapX + mapWidth, (int) Math.ceil(x + half));
            if (right > left) graphics.fill(left, row, right, row + 1, 0x402F8B4F);
        }
        int segments = 72;
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2 * i / segments, a1 = Math.PI * 2 * (i + 1) / segments;
            line(graphics, x + Math.cos(a0) * radius, y + Math.sin(a0) * radius,
                    x + Math.cos(a1) * radius, y + Math.sin(a1) * radius, 1, 0xB02F8B4F, 4, 2);
        }
    }

    private void small(GuiGraphics graphics, String text, float x, float y, float scale, int back, int colour) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1);
        if (back != 0) graphics.fill(-1, -1, font.width(text), 8, back);
        graphics.drawString(font, text, 0, 0, colour, false);
        graphics.pose().popPose();
    }

    private void renderGrid(GuiGraphics graphics, float small) {
        int step = 64;
        while (step / blocks() < GRID_ROOM) step *= 2;
        int firstX = Math.ceilDiv((int) Math.floor(worldX(mapX)), step) * step;
        int firstZ = Math.ceilDiv((int) Math.floor(worldZ(mapY)), step) * step;
        for (int x = firstX; screenX(x) < mapX + mapWidth; x += step) {
            int px = (int) Math.round(screenX(x));
            small(graphics, Integer.toString(x), px + 2, mapY + 2, small, 0, GRID);
            graphics.fill(px, mapY, px + 1, mapY + 4, GRID);
            for (int z = firstZ; screenY(z) < mapY + mapHeight; z += step) {
                int py = (int) Math.round(screenY(z));
                graphics.fill(px - 2, py, px + 3, py + 1, GRID);
                graphics.fill(px, py - 2, px + 1, py + 3, GRID);
            }
        }
        for (int z = firstZ; screenY(z) < mapY + mapHeight; z += step) {
            int py = (int) Math.round(screenY(z));
            if (py < mapY + 10) continue;
            small(graphics, Integer.toString(z), mapX + 2, py + 2, small, 0, GRID);
            graphics.fill(mapX, py, mapX + 4, py + 1, GRID);
        }
    }

    private void renderLinks(GuiGraphics graphics, List<DraftSpot> spots, @Nullable DraftLink look, List<ScreenRectangle> taken) {
        List<Drawn> labels = new ArrayList<>();
        graphics.drawManaged(() -> {
            for (int i = 0; i < spots.size(); i++) {
                for (int j = i + 1; j < spots.size(); j++) {
                    DraftSpot a = spots.get(i), b = spots.get(j);
                    boolean mine = a.id().equals(picked) || b.id().equals(picked);
                    if (!mine && a instanceof DraftTower && b instanceof DraftTower) continue;
                    DraftLink link = link(a, b);
                    if (link == null) continue;
                    if (link.bestDb() <= 0 && !mine) continue;
                    boolean bold = look != null && mine && (look.to() == a || look.to() == b);
                    Drawn label = renderLink(graphics, link, mine || picked == null, bold);
                    if (label != null) labels.add(bold ? 0 : labels.size(), label);
                }
            }
        });
        for (Drawn label : labels) {
            ScreenRectangle box = new ScreenRectangle(label.x() - 2, label.y() - 1, font.width(label.text()) + 3, 10);
            if (!free(taken, box)) continue;
            graphics.fill(box.left(), box.top(), box.right(), box.bottom(), 0xFF000000 | DraftPaper.PAPER);
            graphics.drawString(font, label.text(), label.x(), label.y(), label.colour(), false);
        }
    }

    private static boolean free(List<ScreenRectangle> taken, ScreenRectangle box) {
        for (ScreenRectangle other : taken) if (other.intersection(box) != null) return false;
        taken.add(box);
        return true;
    }

    @Nullable
    private Drawn renderLink(GuiGraphics graphics, DraftLink link, boolean strong, boolean bold) {
        double x0 = screenX(link.from().x() + 0.5), y0 = screenY(link.from().z() + 0.5);
        double dx = screenX(link.to().x() + 0.5) - x0, dy = screenY(link.to().z() + 0.5) - y0;
        double start = 0, end = 1;
        double[] slope = {-dx, dx, -dy, dy}, room = {x0 - mapX, mapX + mapWidth - x0, y0 - mapY, mapY + mapHeight - y0};
        for (int side = 0; side < 4; side++) {
            if (slope[side] == 0) {
                if (room[side] < 0) return null;
                continue;
            }
            double hit = room[side] / slope[side];
            if (slope[side] < 0) start = Math.max(start, hit);
            else end = Math.min(end, hit);
        }
        if (start >= end) return null;
        double seen = Math.hypot(dx, dy) * (end - start), db = link.bestDb();
        int colour = colour(db);
        double on = !strong ? seen : db <= 0 ? 1.5 : db < clearDb || link.guess() ? 5 : seen;
        line(graphics, x0 + dx * start, y0 + dy * start, x0 + dx * end, y0 + dy * end, bold ? 2 : 1,
                strong ? colour : colour & 0xFFFFFF | FAINT, on, 3);
        if (!strong || seen < LABEL_ROOM) return null;
        Component text = db > 0 ? decibels(db, link.guess()) : Component.translatable("screen.openchannel.draft_no_link");
        return new Drawn(text, (int) (x0 + dx * (start + end) / 2 - font.width(text) / 2.0),
                (int) (y0 + dy * (start + end) / 2 - 4), colour);
    }

    private static void line(GuiGraphics graphics, double x0, double y0, double x1, double y1, double thick, int colour,
                             double on, double off) {
        double length = Math.hypot(x1 - x0, y1 - y0);
        if (length <= 0) return;
        float grain = 8;
        graphics.pose().pushPose();
        graphics.pose().translate(x0, y0, 0);
        graphics.pose().mulPose(Axis.ZP.rotation((float) Math.atan2(y1 - y0, x1 - x0)));
        graphics.pose().scale(1 / grain, 1 / grain, 1);
        int half = (int) Math.round(thick * grain / 2);
        for (double from = 0; from < length; from += on + off) {
            graphics.fill((int) (from * grain), -half, (int) (Math.min(length, from + on) * grain), half, colour);
        }
        graphics.pose().popPose();
    }

    private void renderSpot(GuiGraphics graphics, DraftSpot spot, int colour) {
        int x = (int) Math.floor(screenX(spot.x() + 0.5)), y = (int) Math.floor(screenY(spot.z() + 0.5));
        if (spot instanceof DraftTower tower) {
            for (Antenna.Panel panel : tower.antenna().panels()) {
                Vec3 aim = panel.boresight();
                renderBeam(graphics, x, y, Math.toDegrees(Math.atan2(aim.x, -aim.z)));
            }
            line(graphics, x + 0.5, y - 12, x - 2.5, y + 1, 1, colour, BEAM, 0);
            line(graphics, x + 0.5, y - 12, x + 3.5, y + 1, 1, colour, BEAM, 0);
            graphics.fill(x - 1, y - 6, x + 2, y - 5, colour);
            graphics.fill(x - 2, y - 2, x + 3, y - 1, colour);
            graphics.fill(x - 1, y - 13, x + 2, y - 11, colour);
            return;
        }
        if (spot instanceof DraftPin pin && pin.antenna() == DraftAntenna.PANEL) renderBeam(graphics, x, y, pin.aimDegrees());
        graphics.fill(x, y - 5, x + 1, y + 1, colour);
        graphics.fill(x - 2, y - 11, x + 3, y - 4, colour);
        graphics.fill(x - 3, y - 10, x + 4, y - 5, colour);
        graphics.fill(x - 1, y - 9, x + 1, y - 7, WHITE);
    }

    private static void renderBeam(GuiGraphics graphics, int x, int y, double aimDegrees) {
        for (int side = -1; side <= 1; side += 2) {
            double angle = Math.toRadians(aimDegrees + side * PanelPattern.BEAMWIDTH_DEGREES / 2);
            line(graphics, x + 0.5, y, x + 0.5 + Math.sin(angle) * BEAM, y - Math.cos(angle) * BEAM, 1, BEAM_COLOUR,
                    BEAM, 1);
        }
    }

    private void name(DraftSpot pin, int colour, List<Drawn> names, List<ScreenRectangle> taken) {
        if (pin.name().isBlank()) return;
        int x = (int) Math.floor(screenX(pin.x() + 0.5)), y = (int) Math.floor(screenY(pin.z() + 0.5));
        int wide = font.width(pin.name());
        int at = x + 6 + wide > mapX + mapWidth && x - 6 - wide > mapX ? x - 5 - wide : x + 6;
        if (at > mapX + mapWidth || at + wide < mapX || y < mapY || y > mapY + mapHeight + 12) return;
        if (free(taken, new ScreenRectangle(at - 1, y - 12, wide + 1, 9))) {
            names.add(new Drawn(Component.literal(pin.name()), at, y - 11, colour));
        }
    }

    private void renderNotes(GuiGraphics graphics, int mouseX, int mouseY) {
        Component middle = minecraft.level.dimensionType().hasCeiling()
                ? Component.translatable("screen.openchannel.draft_no_sky")
                : !OpenChannelConfig.REMEMBER_GROUND.get() ? Component.translatable("screen.openchannel.draft_no_memory")
                : null;
        if (middle != null) {
            List<FormattedCharSequence> lines = font.split(middle, mapWidth - 20);
            int y = mapY + mapHeight / 2 - lines.size() * 5;
            for (FormattedCharSequence line : lines) {
                graphics.drawString(font, line, mapX + (mapWidth - font.width(line)) / 2, y, INK, false);
                y += 10;
            }
        }
        if (onMap(mouseX, mouseY)) {
            int x = (int) Math.floor(worldX(mouseX)), z = (int) Math.floor(worldZ(mouseY));
            int height = ground.surface(x, z);
            corner(graphics, Component.literal(x + ", " + z + "  ").append(height == BlockSource.UNKNOWN
                    ? Component.translatable(ground.waiting() ? "screen.openchannel.draft_loading"
                            : "screen.openchannel.draft_unexplored")
                    : Component.translatable("screen.openchannel.draft_ground", height)));
        } else if (ground.waiting()) {
            corner(graphics, Component.translatable("screen.openchannel.draft_loading"));
        }
    }

    private void corner(GuiGraphics graphics, Component text) {
        int y = mapY + mapHeight - 10;
        graphics.fill(mapX, y - 1, mapX + font.width(text) + 4, y + 10, 0xDD000000 | DraftPaper.PAPER);
        graphics.drawString(font, text, mapX + 2, y + 1, INK, false);
    }

    private List<FormattedCharSequence> rowTitle(DraftLink link) {
        Component blocks = Component.translatable("screen.openchannel.draft_blocks", Math.round(link.blocks()));
        Component name = nameOf(link.to());
        return font.split(name.getString().isBlank() ? blocks : name.copy().append(", ").append(blocks), SIDE - 10);
    }

    private int rowHeight(DraftLink link) {
        return rowTitle(link).size() * 10 + 13;
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY, List<DraftLink> links,
                            @Nullable DraftLink look) {
        if (links.isEmpty()) {
            if (picked != null) {
                wrapped(graphics, Component.translatable("screen.openchannel.draft_alone"), sideX + 5, listY + 5,
                        SIDE - 10, WHITE);
            }
            return;
        }
        int all = 0;
        for (DraftLink link : links) all += rowHeight(link);
        listScroll = Math.clamp(listScroll, 0, Math.max(0, all - (listHeight - 2)));
        graphics.enableScissor(sideX + 1, listY + 1, sideX + SIDE - 1, listY + listHeight - 1);
        int y = listY + 1 - listScroll;
        for (DraftLink link : links) {
            int tall = rowHeight(link);
            boolean over = inList(mouseX, mouseY) && mouseY >= y && mouseY < y + tall;
            if (link == look) graphics.fill(sideX + 1, y, sideX + SIDE - 1, y + tall, 0xFF5A5A5A);
            else if (over) graphics.fill(sideX + 1, y, sideX + SIDE - 1, y + tall, 0xFF777777);
            int line = y + 2;
            for (FormattedCharSequence text : rowTitle(link)) {
                graphics.drawString(font, text, sideX + 5, line, WHITE, true);
                line += 10;
            }
            Component there = Component.translatable("screen.openchannel.draft_out", decibels(link.thereDb(), link.guess()));
            graphics.drawString(font, there, sideX + 5, line, bright(link.thereDb()), true);
            graphics.drawString(font, Component.translatable("screen.openchannel.draft_in", decibels(link.backDb(), link.guess())),
                    sideX + 9 + font.width(there), line, bright(link.backDb()), true);
            if (over) setTooltipForNextRenderPass(about(link));
            y += tall;
        }
        graphics.disableScissor();
        if (all > listHeight - 2) {
            int bar = Math.max(8, (listHeight - 2) * (listHeight - 2) / all);
            int from = listY + 1 + listScroll * (listHeight - 2 - bar) / (all - (listHeight - 2));
            graphics.fill(sideX + SIDE - 3, from, sideX + SIDE - 1, from + bar, 0xFFC6C6C6);
        }
    }

    private int bright(double db) {
        return db >= clearDb ? 0xFF55FF55 : db > 0 ? 0xFFFFC04D : BAD;
    }

    private List<FormattedCharSequence> about(DraftLink link) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("screen.openchannel.draft_link_scale", Math.round(clearDb)));
        if (link.guess()) lines.add(Component.translatable("screen.openchannel.draft_link_guess"));
        lines.add(Component.translatable("screen.openchannel.draft_link_needs"));
        List<FormattedCharSequence> out = new ArrayList<>();
        for (Component line : lines) out.addAll(font.split(line, TOOLTIP_WIDTH));
        return out;
    }

    private void renderCut(GuiGraphics graphics, @Nullable DraftLink link) {
        int x = left + 9, wide = panelWidth - 18, y = cutY + 1, bottom = cutY + cutHeight - 1;
        graphics.fill(x, y, x + wide, bottom, 0xFF000000 | DraftPaper.PAPER);
        double apart = link == null ? 0 : link.blocks();
        if (apart < 1) {
            Component hint = Component.translatable("screen.openchannel.draft_hint");
            graphics.drawString(font, hint, x + (wide - font.width(hint)) / 2, y + cutHeight / 2 - 5, GRID, false);
            return;
        }
        boolean curved = settings.wavelengthBlocks() > 0 && settings.worldRadiusBlocks() > 0
                && Double.isFinite(settings.worldRadiusBlocks());
        double[] tops = new double[wide];
        boolean[] seen = new boolean[wide];
        Antenna from = link.from().standing(minecraft.level.dimension(), ground);
        Antenna to = link.to().standing(minecraft.level.dimension(), ground);
        double fromY = from.controller().y, toY = to.controller().y, fromTip = from.tip().y, toTip = to.tip().y;
        double low = Math.min(TerrainProfile.UNKNOWN_GROUND_Y, Math.min(fromY, toY)), high = Math.max(fromTip, toTip);
        for (int i = 0; i < wide; i++) {
            double part = (i + 0.5) / wide;
            int height = ground.surface((int) Math.floor(link.from().x() + (link.to().x() - link.from().x()) * part),
                    (int) Math.floor(link.from().z() + (link.to().z() - link.from().z()) * part));
            seen[i] = height != BlockSource.UNKNOWN;
            tops[i] = (seen[i] ? height : TerrainProfile.UNKNOWN_GROUND_Y)
                    + (curved ? TerrainProfile.bulge(part * apart, apart, settings.worldRadiusBlocks()) : 0);
            low = Math.min(low, tops[i]);
            high = Math.max(high, tops[i]);
        }
        low -= 4;
        double scale = (bottom - y - 13) / Math.max(1, high - low);
        double floor = low;
        graphics.drawManaged(() -> {
            for (int i = 0; i < wide; i++) {
                graphics.fill(x + i, bottom - (int) Math.round((tops[i] - floor) * scale), x + i + 1, bottom,
                        seen[i] ? EARTH : GUESSED_EARTH);
            }
        });
        int fromTop = bottom - (int) Math.round((fromTip - low) * scale), toTop = bottom - (int) Math.round((toTip - low) * scale);
        graphics.fill(x, fromTop, x + 2, bottom - (int) Math.round((fromY - low) * scale), INK);
        graphics.fill(x + wide - 2, toTop, x + wide, bottom - (int) Math.round((toY - low) * scale), INK);
        line(graphics, x + 1, fromTop, x + wide - 1, toTop, 1, colour(link.bestDb()), wide * 2, 1);
        Component loss = Component.translatable("screen.openchannel.draft_link_ground",
                String.format(Locale.ROOT, "%.1f", link.groundDb()));
        graphics.drawString(font, nameOf(link.from()), x + 4, y + 2, PICKED, false);
        graphics.drawString(font, nameOf(link.to()), x + wide - 3 - font.width(nameOf(link.to())), y + 2, INK, false);
        graphics.drawString(font, loss, x + (wide - font.width(loss)) / 2, y + 2, INK, false);
    }

    private boolean onMap(double x, double y) {
        return x >= mapX && x < mapX + mapWidth && y >= mapY && y < mapY + mapHeight;
    }

    private boolean inList(double x, double y) {
        return x > sideX && x < sideX + SIDE - 1 && y > listY && y < listY + listHeight - 1;
    }

    @Nullable
    private DraftSpot spotAt(double x, double y) {
        DraftSpot best = null;
        double nearest = GRAB;
        for (DraftSpot pin : spots()) {
            double away = Math.hypot(screenX(pin.x() + 0.5) - x, screenY(pin.z() + 0.5) - 6 - y);
            if (away < nearest || away == nearest && pin.id().equals(picked)) {
                nearest = away;
                best = pin;
            }
        }
        return best;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (onMap(x, y)) {
            setFocused(null);
            DraftSpot pin = spotAt(x, y);
            if (button == 1 && pin == null) add(worldX(x), worldZ(y));
            if (button != 0) return true;
            pressX = x;
            pressY = y;
            moved = false;
            if (pin == null) {
                panning = true;
            } else if (pin instanceof DraftTower) {
                panning = true;
                if (!pin.id().equals(picked)) pick(pin.id());
            } else {
                moving = true;
                grabX = screenX(pin.x() + 0.5) - x;
                grabY = screenY(pin.z() + 0.5) - y;
                if (!pin.id().equals(picked)) pick(pin.id());
            }
            return true;
        }
        if (button == 0 && inList(x, y)) {
            double row = listY + 1 - listScroll;
            for (DraftLink link : links()) {
                row += rowHeight(link);
                if (y >= row) continue;
                looked = link.to().id();
                return true;
            }
        }
        boolean used = super.mouseClicked(x, y, button);
        if (!used) setFocused(null);
        return used;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double byX, double byY) {
        if (button == 0 && (panning || moving)) {
            if (!moved && Math.hypot(x - pressX, y - pressY) < DRAG_SLACK) return true;
            if (panning) {
                if (!moved) {
                    byX = x - pressX;
                    byY = y - pressY;
                }
                centreX -= byX * blocks();
                centreZ -= byY * blocks();
            } else {
                double inX = Math.clamp(x + grabX, mapX, mapX + mapWidth - 1.0);
                double inY = Math.clamp(y + grabY, mapY, mapY + mapHeight - 1.0);
                edit(pin -> pin.movedTo((int) Math.floor(worldX(inX)), (int) Math.floor(worldZ(inY))));
            }
            moved = true;
            return true;
        }
        return super.mouseDragged(x, y, button, byX, byY);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button == 0) panning = moving = false;
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double across, double up) {
        if (onMap(x, y)) {
            double heldX = worldX(x), heldZ = worldZ(y);
            zoom = Math.clamp(zoom - (int) Math.signum(up), LEAST_ZOOM, MOST_ZOOM);
            centreX += heldX - worldX(x);
            centreZ += heldZ - worldZ(y);
            return true;
        }
        if (inList(x, y)) {
            listScroll -= (int) Math.round(up * 12);
            return true;
        }
        return super.mouseScrolled(x, y, across, up);
    }

    private final class Aim extends AbstractSliderButton {
        private int aim;

        Aim(int x, int y, int width, int height) {
            super(x, y, width, height, Component.empty(), 0);
        }

        void follow(DraftPin pin) {
            if (aim != pin.aim() || getMessage().getString().isEmpty()) {
                aim = pin.aim();
                value = aim / (double) (DraftPin.AIMS - 1);
                updateMessage();
            }
        }

        @Override
        protected void updateMessage() {
            double degrees = aim * PanelPattern.STEP_DEGREES;
            setMessage(Component.translatable("screen.openchannel.draft_aim_value",
                    degrees == Math.rint(degrees) ? Integer.toString((int) degrees) : Double.toString(degrees),
                    COMPASS[aim]));
        }

        @Override
        protected void applyValue() {
            aim = (int) Math.round(value * (DraftPin.AIMS - 1));
            edit(pin -> pin.aimed(aim));
        }
    }
}
