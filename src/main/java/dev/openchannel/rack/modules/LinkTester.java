package dev.openchannel.rack.modules;

import dev.openchannel.block.AntennaMast;
import dev.openchannel.block.PanelAim;
import dev.openchannel.block.PanelBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.ControlAction;
import dev.openchannel.rack.ControlLink;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.Gauge;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.ModulePanel;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.LinkCheck;
import dev.openchannel.radio.LinkCheck.Culprit;
import dev.openchannel.radio.LinkCheck.Found;
import dev.openchannel.radio.LinkCheck.Hop;
import dev.openchannel.radio.LinkCheck.Ping;
import dev.openchannel.radio.LinkCheck.Way;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.TowerEnd;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Relay;
import dev.openchannel.world.BlockAnchors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class LinkTester {
    public static final int TEST = 0;
    private static final int TEST_TICKS = 20;
    private static final int GIVE_UP_TICKS = 600;
    private static final int LISTED = 4;
    private static final int HOPS_SHOWN = 6;
    private static final double AIM_DISTANCE = 8.0;
    public static final int MOST_DB = 24;
    private static final int CULPRITS = Culprit.values().length + 1;
    private static final float KNOBS_V = 5.65f;
    private static final String MODE = "mode";
    private static final String TURNED = "select";
    private static final String KEY = "screen.openchannel.tester_";
    private static final ModuleBehaviour BEHAVIOUR = panel();

    public enum Mode {
        SCAN, PING, TRACE, AIM;

        private static Mode at(double knob) {
            return values()[Math.clamp(Math.round(knob), 0, values().length - 1)];
        }
    }

    private record Own(Relay relay, Map<UUID, TowerEnd> ends, UUID tower, BlockPos base) {}

    private LinkTester() {}

    public static ModuleBehaviour behaviour() {
        return BEHAVIOUR;
    }

    private static ModuleBehaviour panel() {
        ModuleBehaviour.Builder panel = ModuleBehaviour.builder()
                .jack("Test", 8f, 4f)
                .note(5.6f, 2.55f, readout -> readout)
                .button("Band", 2.35f, KNOBS_V, RadioPanel.bandButton())
                .knob("Tune", 4.5f, KNOBS_V, RadioPanel.tuneKnob())
                .knob("Fine", 6.6f, KNOBS_V, RadioPanel.fineKnob())
                .knob(MODE, "Mode", 8.9f, KNOBS_V, 0, Mode.values().length - 1, 1, 0, value -> Mode.at(value).name())
                .knob("Select", 11f, KNOBS_V, new Select())
                .button("Go", 13.4f, KNOBS_V, LinkTester::go)
                .gauge("Signal", 12.12f, 1.95f, 0.8f, Gauge.Scale.SIGNAL, (stack, status) -> (double) dbOf(status) / MOST_DB,
                        (stack, status) -> signal(status));
        for (Culprit culprit : Culprit.values()) {
            String name = culprit.name().charAt(0) + culprit.name().substring(1).toLowerCase(Locale.ROOT);
            panel.lamp(name, Lamp.Color.RED, 10.55f + 1.05f * culprit.ordinal(), 3.95f,
                    (stack, status) -> culpritOf(status) == culprit);
        }
        return panel.surplus()
                .panel(LinkTester::shown)
                .routing((port, in, config, out) -> {})
                .unchained()
                .build();
    }

    public static int status(@Nullable Culprit culprit, double db) {
        int shown = db > 0 ? Math.clamp(Math.round(db), 1, MOST_DB) : 0;
        return Lamp.WORKING | (shown * CULPRITS + (culprit == null ? 0 : culprit.ordinal() + 1)) << 1;
    }

    @Nullable
    public static Culprit culpritOf(int status) {
        int culprit = (status >> 1) % CULPRITS;
        return culprit == 0 ? null : Culprit.values()[culprit - 1];
    }

    public static int dbOf(int status) {
        return (status >> 1) / CULPRITS;
    }

    private static Component signal(int status) {
        int db = dbOf(status);
        return !Lamp.working(status) ? Component.translatable("message.openchannel.signal_off")
                : db == 0 ? Component.translatable("message.openchannel.link_none")
                : Component.translatable("message.openchannel.link_" + (db == MOST_DB ? "most" : "db"), db);
    }

    public static boolean isTester(@Nullable ItemStack stack) {
        return stack != null && stack.is(ModItems.LINK_TESTER.get());
    }

    public static Mode modeOf(ItemStack stack) {
        CustomData values = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        return values.contains(MODE) ? Mode.at(values.copyTag().getDouble(MODE)) : Mode.SCAN;
    }

    private static final class Select implements ControlLink {
        @Override
        public double read(ItemStack stack) {
            CustomData values = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
            return values.contains(TURNED) ? values.copyTag().getInt(TURNED) : 0;
        }

        @Override
        public String show(ItemStack stack) {
            return BandPlan.DEFAULT.display(ModuleRadio.frequencyOf(stack));
        }

        @Override
        public boolean turn(RackBlockEntity rack, int bay, int steps, @Nullable Player player) {
            LinkTest test = rack.linkTest(bay);
            ItemStack stack = rack.moduleAt(bay);
            if (modeOf(stack) == Mode.TRACE) {
                if (test.trace == null || test.trace.ways().size() < 2) return false;
                test.way = Math.floorMod(test.way + steps, test.trace.ways().size());
            } else {
                if (test.found.isEmpty()) return false;
                int from = test.selected < 0 && steps > 0 ? -1 : Math.max(0, test.selected);
                test.selected = Math.floorMod(from + steps, test.found.size());
                test.best = LinkCheck.LOST;
                test.problem = null;
                stack.set(ModDataComponents.FREQUENCY.get(), test.found.get(test.selected).frequency());
            }
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(TURNED, tag.getInt(TURNED) + steps));
            rack.moduleChanged();
            return true;
        }
    }

    private static boolean go(ControlAction.Press press) {
        RackBlockEntity rack = press.rack();
        if (!(rack.getLevel() instanceof ServerLevel level) || !rack.powered()) return false;
        LinkTest test = rack.linkTest(press.bay());
        Mode mode = modeOf(rack.moduleAt(press.bay()));
        long now = level.getGameTime();
        if (mode == Mode.AIM && test.aiming) {
            test.aiming = false;
        } else {
            if (now < test.readyAt) return false;
            test.readyAt = now + TEST_TICKS;
            test.giveUpAt = now + GIVE_UP_TICKS;
            test.aiming = mode == Mode.AIM;
            test.best = LinkCheck.LOST;
            run(level, rack, press.bay(), test, mode);
            if (test.problem != null) Controls.refuse(press.player(), test.problem);
        }
        rack.refreshPanels();
        return true;
    }

    public static void eachSecond(ServerLevel level, RackBlockEntity rack, int bay) {
        LinkTest test = rack.linkTest(bay);
        Mode mode = modeOf(rack.moduleAt(bay));
        if (mode != Mode.AIM) test.aiming = false;
        if (test.aiming) {
            if (attended(level, rack.getBlockPos())) run(level, rack, bay, test, mode);
        } else if (test.waitingFor != null) {
            if (test.waitingFor != mode || level.getGameTime() >= test.giveUpAt) test.waitingFor = null;
            else run(level, rack, bay, test, mode);
        }
    }

    private static boolean attended(ServerLevel level, BlockPos rack) {
        return level.players().stream().anyMatch(player -> !player.isSpectator()
                && BlockAnchors.within(player, rack, AIM_DISTANCE));
    }

    @Nullable
    private static Own ownTower(ServerLevel level, ModuleNode.Id id, LinkTest test) {
        RackModuleStore racks = RackModuleStore.of(level);
        ModuleNode.Id line = racks.landlineRackTestedBy(id);
        ItemStack stack = line == null ? null : racks.moduleAt(line);
        BlockPos base = stack == null ? null : LandlineRack.bound(stack);
        AntennaStore antennas = AntennaStore.of(level);
        UUID tower = base == null ? null : antennas.idAt(base);
        if (tower == null) {
            test.problem = Component.translatable(KEY + (line == null ? "no_cable" : "no_tower"));
            return null;
        }
        if (!antennas.powered(base)) test.problem = Component.translatable("screen.openchannel.landline_rack_no_power");
        else if (antennas.leftOffSite(level, base)) test.problem = Component.translatable("screen.openchannel.landline_rack_left_off");
        if (test.problem != null) return null;
        Map<UUID, TowerEnd> ends = new HashMap<>();
        racks.towerEnds().forEach((at, end) -> {
            UUID one = antennas.idAt(at);
            if (one != null) ends.put(one, end);
        });
        return new Own(RadioNetwork.snapshot().relays().getOrDefault(level.dimension(), Relay.NONE), ends, tower, base);
    }

    private static void run(ServerLevel level, RackBlockEntity rack, int bay, LinkTest test, Mode mode) {
        test.waitingFor = null;
        test.problem = null;
        Frequency tuned = ModuleRadio.frequencyOf(rack.moduleAt(bay));
        test.problemIn = mode;
        test.problemOn = tuned;
        Own own = ownTower(level, new ModuleNode.Id(rack.getBlockPos(), bay), test);
        if (own == null) {
            test.aiming = false;
            return;
        }
        switch (mode) {
            case SCAN -> scan(test, own, tuned);
            case PING -> ping(level, test, own, tuned);
            case TRACE -> trace(level, test, own, tuned);
            case AIM -> aim(level, rack.getBlockPos(), test, own, tuned);
        }
        if (test.waitingFor != null || test.ping != null && test.ping.answer() == LinkCheck.Answer.WAIT) {
            RadioNetwork.measureFirst(level.dimension(), own.tower());
        }
    }

    private static void scan(LinkTest test, Own own, Frequency tuned) {
        Found had = test.target();
        BandPlan.Band band = BandPlan.DEFAULT.band(tuned);
        LinkCheck.Scan scan = LinkCheck.scan(own.relay(), own.ends(), own.tower(), band);
        test.found = scan.found();
        test.scanned = band;
        test.selected = -1;
        for (int i = 0; i < test.found.size(); i++) if (test.found.get(i).is(had)) test.selected = i;
        if (scan.waiting()) test.waitingFor = Mode.SCAN;
        Antenna mine = towerOf(own.relay(), own.tower());
        if (test.found.isEmpty() && mine != null && !LinkCheck.usable(mine, own.ends().get(own.tower()), tuned)) {
            test.problem = Component.translatable(KEY + "not_from_here");
            test.scanned = null;
        }
    }

    private static void ping(ServerLevel level, LinkTest test, Own own, Frequency tuned) {
        Found target = test.target();
        test.pinged = target;
        test.pingedOn = tuned;
        test.ping = null;
        if (target == null) {
            test.aiming = false;
            test.problem = Component.translatable(KEY + "no_target");
            return;
        }
        test.ping = target.named() ? LinkCheck.ping(own.relay(), own.ends(), own.tower(), target.tower(), tuned)
                : LinkCheck.unknown(own.relay(), own.ends(), own.tower(), tuned);
        if (test.ping.answer() == LinkCheck.Answer.WAIT) test.waitingFor = Mode.PING;
        arrive(level, own, test.ping.arrivedAt());
    }

    private static void arrive(ServerLevel level, Own own, @Nullable UUID tower) {
        TowerEnd end = tower == null ? null : own.ends().get(tower);
        if (end == null || !level.isLoaded(end.landlineRack().rack())) return;
        if (level.getBlockEntity(end.landlineRack().rack()) instanceof RackBlockEntity there) there.pinged();
    }

    private static void trace(ServerLevel level, LinkTest test, Own own, Frequency tuned) {
        test.way = 0;
        test.tracedOn = tuned;
        test.trace = null;
        Antenna mine = towerOf(own.relay(), own.tower());
        if (mine != null && !LinkCheck.usable(mine, own.ends().get(own.tower()), tuned)) {
            test.problem = Component.translatable(KEY + "not_from_here");
            return;
        }
        test.trace = LinkCheck.trace(own.relay(), own.ends(), own.tower(), tuned);
        if (test.trace.waiting()) {
            test.waitingFor = Mode.TRACE;
            return;
        }
        test.trace.ways().stream().flatMap(way -> way.hops().stream()).filter(Hop::named).map(Hop::tower).distinct()
                .forEach(tower -> arrive(level, own, tower));
    }

    private static void aim(ServerLevel level, BlockPos at, LinkTest test, Own own, Frequency tuned) {
        if (!tuned.equals(test.pingedOn)) test.best = LinkCheck.LOST;
        ping(level, test, own, tuned);
        test.waitingFor = null;
        test.advice = null;
        Found target = test.target();
        if (test.ping == null || target == null || !target.named()) return;
        test.advice = advice(level, own, target.tower(), tuned);
        double db = test.ping.worst();
        if (test.ping.answer() != LinkCheck.Answer.ANSWERED) return;
        test.best = Math.max(test.best, db);
        level.playSound(null, at, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.4f, beep(db));
    }

    public static float beep(double db) {
        return 0.5f + 1.5f * (float) Math.clamp(db / MOST_DB, 0.0, 1.0);
    }

    @Nullable
    private static Component advice(ServerLevel level, Own own, UUID target, Frequency tuned) {
        AntennaStore.Snapshot tower = AntennaStore.of(level).snapshotOf(own.base());
        Antenna mine = towerOf(own.relay(), own.tower()), other = towerOf(own.relay(), target);
        if (tower == null || mine == null || other == null) return null;
        List<AntennaMast.MountedPanel> aimed = tower.panels().stream()
                .filter(panel -> panel.carries(tuned)).toList();
        if (aimed.isEmpty()) return null;
        Vec3 foot = BlockAnchors.current().worldPosition(level, own.base());
        if (foot == null || foot.distanceToSqr(own.base().getCenter()) > 1) return null;
        PanelAim.Advice advice = PanelAim.best(aimed, PanelAim.bearing(mine.tip(), other.tip()),
                PanelAim.elevation(mine.tip(), other.tip()));
        if (!advice.reachable()) {
            return Component.translatable(KEY + "panel_face", Component.translatable(KEY + advice.betterFace().getName()));
        }
        return advice.linedUp() ? Component.translatable(KEY + "panel_right")
                : advice.tilts() ? Component.translatable(KEY + "panel_tilt", PanelBlock.degrees(advice.bearing()), PanelBlock.lean(advice.tilt()))
                : Component.translatable(KEY + "panel", PanelBlock.degrees(advice.bearing()));
    }

    @Nullable
    private static Antenna towerOf(Relay relay, UUID id) {
        int at = relay.indexOf(id);
        return at < 0 ? null : relay.antennas().get(at);
    }

    private static ModulePanel.Shown shown(ServerLevel level, ModuleNode.Id id, ItemStack stack, int page) {
        if (!(level.getBlockEntity(id.rack()) instanceof RackBlockEntity rack)) return ModulePanel.Shown.DARK;
        LinkTest test = rack.linkTest(id.bay());
        Mode mode = modeOf(stack);
        Frequency tuned = ModuleRadio.frequencyOf(stack);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(KEY + "head", mode.name(), BandPlan.DEFAULT.display(tuned)));
        int lamps = Lamp.WORKING;
        Component problem = test.problemAt(mode, tuned);
        if (problem != null) {
            lines.add(red(problem.copy()));
        } else {
            switch (mode) {
                case SCAN -> scanLines(test, tuned, lines);
                case TRACE -> traceLines(test, tuned, lines);
                case PING, AIM -> {
                    pingLines(test, tuned, mode, lines);
                    if (current(test, tuned)) {
                        lamps = status(test.ping.culprit(), test.ping.answer() == LinkCheck.Answer.ANSWERED ? test.ping.worst() : 0);
                    }
                }
            }
        }
        return new ModulePanel.Shown(lamps, lines);
    }

    private static Component red(net.minecraft.network.chat.MutableComponent text) {
        return text.withStyle(ChatFormatting.RED);
    }

    private static Component db(double db) {
        return db <= 0 ? Component.translatable(KEY + "lost")
                : Component.translatable(KEY + "db", Long.toString(Math.max(1, Math.round(db))));
    }

    private static Component name(boolean named, String name) {
        return !named ? Component.translatable(KEY + "unknown")
                : name.isBlank() ? Component.translatable("screen.openchannel.landline_rack_unnamed_base") : Component.literal(name);
    }

    private static void scanLines(LinkTest test, Frequency tuned, List<Component> lines) {
        boolean waiting = test.waitingFor == Mode.SCAN;
        if (test.scanned == null || test.scanned != BandPlan.DEFAULT.band(tuned)) {
            lines.add(Component.translatable(KEY + "press_go_scan"));
            return;
        }
        if (waiting) lines.add(Component.translatable(KEY + "wait"));
        if (test.found.isEmpty()) {
            if (!waiting) lines.add(Component.translatable(KEY + "nothing"));
            return;
        }
        int first = Math.clamp(test.selected - 1, 0, Math.max(0, test.found.size() - LISTED));
        for (int i = first; i < Math.min(test.found.size(), first + LISTED); i++) {
            Found one = test.found.get(i);
            lines.add(Component.translatable(KEY + (i == test.selected ? "chosen" : "listed"), name(one.named(), one.name()),
                    BandPlan.DEFAULT.format(one.frequency()), one.fits() ? db(one.db()) : Component.translatable(KEY + "cant")));
        }
        Found target = test.target();
        String many = Integer.toString(test.found.size());
        lines.add(target == null ? Component.translatable(KEY + "found", many)
                : target.named() ? Component.translatable(KEY + "place_far", Integer.toString(test.selected + 1), many, blocks(target))
                : Component.translatable(KEY + "place", Integer.toString(test.selected + 1), many));
    }

    private static String blocks(Found target) {
        return Long.toString(Math.round(target.blocks()));
    }

    private static boolean current(LinkTest test, Frequency tuned) {
        Found target = test.target();
        return test.ping != null && target != null && target.is(test.pinged) && tuned.equals(test.pingedOn);
    }

    private static void pingLines(LinkTest test, Frequency tuned, Mode mode, List<Component> lines) {
        Found target = test.target();
        if (target == null) {
            lines.add(Component.translatable(KEY + "no_target"));
            return;
        }
        lines.add(target.named() ? Component.translatable(KEY + "target", name(true, target.name()), blocks(target))
                : name(false, ""));
        if (!current(test, tuned)) {
            lines.add(Component.translatable(KEY + (test.aiming ? "wait" : "press_go")));
            return;
        }
        Ping ping = test.ping;
        switch (ping.answer()) {
            case WAIT -> lines.add(Component.translatable(KEY + "wait"));
            case NO_ANSWER -> lines.add(red(Component.translatable(KEY + "no_answer")));
            case NOT_FROM_HERE -> lines.add(red(Component.translatable(KEY + "not_from_here")));
            case NOT_THERE -> lines.add(red(Component.translatable(KEY + "not_there")));
            case LOST_THERE -> lines.add(red(Component.translatable(KEY + "lost_there", culprit(ping))));
            case ANSWERED, LOST_BACK -> {
                lines.add(!ping.sendsBack() ? Component.translatable(KEY + "only_there", db(ping.there()))
                        : Component.translatable(KEY + "both", db(ping.there()), db(ping.back())));
                if (ping.sendsBack() && !ping.out().equals(ping.returned())) {
                    lines.add(Component.translatable(KEY + "split", BandPlan.DEFAULT.format(ping.out()),
                            BandPlan.DEFAULT.format(ping.returned())));
                }
                lines.add(Component.translatable(KEY + "most_lost", culprit(ping)));
            }
        }
        if (mode != Mode.AIM) return;
        if (test.best > 0) lines.add(Component.translatable(KEY + "best", db(test.best)));
        if (test.advice != null) lines.add(test.advice);
        if (!test.aiming) lines.add(Component.translatable(KEY + "press_go"));
    }

    private static Component culprit(Ping ping) {
        return Component.translatable(KEY + ping.culprit().name().toLowerCase(Locale.ROOT));
    }

    private static void traceLines(LinkTest test, Frequency tuned, List<Component> lines) {
        if (test.waitingFor == Mode.TRACE) {
            lines.add(Component.translatable(KEY + "wait"));
            return;
        }
        if (test.trace == null || !tuned.equals(test.tracedOn)) {
            lines.add(Component.translatable(KEY + "press_go"));
            return;
        }
        List<Way> ways = test.trace.ways();
        if (ways.isEmpty()) {
            lines.add(Component.translatable(KEY + "nobody"));
            return;
        }
        Way way = ways.get(Math.floorMod(test.way, ways.size()));
        lines.add(Component.translatable(KEY + "way", Integer.toString(Math.floorMod(test.way, ways.size()) + 1),
                Integer.toString(ways.size())));
        int weakest = way.weakest();
        int first = way.hops().size() <= HOPS_SHOWN ? 0 : Math.clamp(weakest - HOPS_SHOWN / 2, 0, way.hops().size() - HOPS_SHOWN);
        for (int i = first; i < Math.min(way.hops().size(), first + HOPS_SHOWN); i++) {
            Hop hop = way.hops().get(i);
            Component name = name(hop.named(), hop.name());
            String number = Integer.toString(i + 1), on = BandPlan.DEFAULT.format(hop.frequency());
            lines.add(!hop.named() ? Component.translatable(KEY + "hop_unknown", number, name, on)
                    : Component.translatable(KEY + (i == weakest && way.hops().size() > 1 ? "hop_weakest" : "hop"), number, name, on, db(hop.db())));
        }
    }
}
