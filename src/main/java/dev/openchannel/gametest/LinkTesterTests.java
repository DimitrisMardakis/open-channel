package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.LinkTest;
import dev.openchannel.rack.modules.LinkTester;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.LinkCheck;
import dev.openchannel.radio.LinkCheck.Answer;
import dev.openchannel.radio.LinkCheck.Culprit;
import dev.openchannel.radio.LinkCheck.Found;
import dev.openchannel.radio.LinkCheck.Hop;
import dev.openchannel.radio.LinkCheck.Ping;
import dev.openchannel.radio.LinkCheck.Way;
import dev.openchannel.radio.TowerEnd;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.signal.BlockLoss;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.BuildingTrace;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.MastLosses;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LinkTesterTests {
    private static final Frequency F = Frequency.ofHundredths(9835), G = Frequency.ofHundredths(10110);
    private static final Frequency H = Frequency.ofHundredths(9050), AM = Frequency.ofHundredths(100);
    private static final Frequency OURS = Frequency.ofHundredths(9137), OTHER = Frequency.ofHundredths(9241);
    private static final ModuleNode.Id NOWHERE = new ModuleNode.Id(BlockPos.ZERO, 0);
    private static final BlockPos FOOT = new BlockPos(0, 1, 0), LINE = new BlockPos(1, 2, 0), RACK = new BlockPos(2, 2, 0);
    private static final int THERE = 4;

    private LinkTesterTests() {}

    private static SignalModel model() {
        return OpenChannelConfig.signalModel();
    }

    private static Antenna tower(double x, int height, AntennaRole role) {
        UUID id = UUID.randomUUID();
        Antenna mast = Checks.fmMast(id, Level.OVERWORLD, new Vec3(x, 64, 0), height, Set.of(), true, Feeder.HARDLINE)
                .cabledTo(UUID.randomUUID(), Feeder.HARDLINE, 4).withRole(role);
        return named(mast, "Tower " + (int) x);
    }

    private static Antenna named(Antenna a, String name) {
        return new Antenna(a.id(), a.dimension(), name, a.role(), a.controller(), a.tip(), a.mastBlocks(), a.frequencies(),
                a.blocked(), a.passesEverything(), a.feeder(), a.cabled(), a.duplexed(), a.panels(), a.match(), a.diplexed(),
                a.fmDipole(), a.tuning(), a.branches(), a.combined(), a.collinear());
    }

    private static Relay relay(PathLosses losses, List<SiteCircuits.Translator> repeaters, Antenna... towers) {
        return new Relay(List.of(towers), Level.OVERWORLD, model(), losses, Relay.Settings.DEFAULTS)
                .withCircuits(new SiteCircuits(Map.of(), Map.of(), repeaters));
    }

    private static TowerEnd end(boolean answers, List<Frequency> sends, List<Frequency> receives) {
        return new TowerEnd(NOWHERE, answers, sends, receives);
    }

    private static SiteCircuits.Translator repeater(int number, Antenna ear, Antenna mouth, Frequency hears, Frequency sends) {
        BlockPos rack = new BlockPos(number, 64, 0);
        return new SiteCircuits.Translator(mouth.cabled().siteId(), new ModuleNode.Id(rack, 2), hears, ear.id(),
                new ModuleNode.Id(rack, 0), sends, mouth.id());
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-4;
    }

    @GameTest(template = "empty")
    public static void itSaysWhatTheRelayUses(GameTestHelper helper) {
        Random random = new Random(7);
        PathLosses ground = (dimension, a, b) -> (float) ((a.tip().x + b.tip().x) % 17);
        for (Frequency frequency : List.of(F, AM)) {
            for (int i = 0; i < 40; i++) {
                Antenna here = tower(0, 8 + random.nextInt(60), AntennaRole.BOTH);
                Antenna there = tower(500 + random.nextInt(9_000), 8 + random.nextInt(60), AntennaRole.BOTH);
                Relay relay = relay(ground, List.of(), here, there);
                float kept = (float) (1 - Relay.Settings.DEFAULTS.hopLoss());
                float out = relay.reachFromAntennasWithPath(Set.of(here.id()), frequency, 0).at(1);
                float back = relay.reachFromAntennasWithPath(Set.of(there.id()), frequency, 0).at(0);
                check(helper, near(out, model().quality(relay.marginDb(here, there, frequency), frequency) * kept)
                        && near(back, model().quality(relay.marginDb(there, here, frequency), frequency) * kept),
                        "the relay uses the same number: " + out + ", " + back);

                Map<UUID, TowerEnd> ends = Map.of(there.id(), end(true, List.of(frequency), List.of()));
                Ping ping = LinkCheck.ping(relay, ends, here.id(), there.id(), frequency);
                check(helper, near(ping.there(), relay.marginDb(here, there, frequency))
                        && near(ping.back(), relay.marginDb(there, here, frequency)), "and a ping shows it: " + ping);
                Relay idle = relay(ground, List.of(), here.withRole(AntennaRole.NOTHING), there);
                check(helper, LinkCheck.ping(idle, ends, here.id(), there.id(), frequency).equals(ping),
                        "a tower with no radio tests the same");
                check(helper, near(idle.reachOfTest(here.id(), frequency).at(1), out), "and so does its trace");
                check(helper, idle.antennas().getFirst().role() == AntennaRole.NOTHING
                        && idle.reachFromAntennasWithPath(Set.of(here.id()), frequency, 0).at(1) == 0f,
                        "but it still sends nothing by itself");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aScanShowsOnlyWhatItMay(GameTestHelper helper) {
        Antenna mine = tower(0, 32, AntennaRole.NOTHING), sender = tower(900, 32, AntennaRole.TRANSMITS);
        Antenna listener = tower(1_200, 32, AntennaRole.RECEIVES), empty = tower(700, 32, AntennaRole.NOTHING);
        Antenna away = tower(500_000, 8, AntennaRole.TRANSMITS), elsewhere = tower(800, 32, AntennaRole.TRANSMITS);
        Relay relay = relay(PathLosses.NONE, List.of(), mine, sender, listener, empty, away, elsewhere);
        BandPlan.Band fm = BandPlan.FM_BROADCAST;
        for (boolean answers : new boolean[]{true, false}) {
            Map<UUID, TowerEnd> ends = Map.of(mine.id(), end(false, List.of(), List.of()),
                    sender.id(), end(answers, List.of(F), List.of(G)), listener.id(), end(answers, List.of(), List.of(G)),
                    empty.id(), end(answers, List.of(), List.of()), away.id(), end(answers, List.of(F), List.of()),
                    elsewhere.id(), end(answers, List.of(AM), List.of()));
            List<Found> found = LinkCheck.scan(relay, ends, mine.id(), fm).found();
            List<UUID> towers = found.stream().map(Found::tower).toList();
            if (answers) {
                check(helper, towers.equals(List.of(sender.id(), listener.id(), away.id())),
                        "who answers is listed, strongest first: " + found);
                check(helper, found.stream().allMatch(one -> one.named() && !one.name().isEmpty() && one.blocks() > 0),
                        "with a name and a distance");
                check(helper, found.get(0).frequency().equals(F) && found.get(1).frequency().equals(G)
                        && near(found.getFirst().db(), relay.marginDb(sender, mine, F)) && found.get(2).db() <= 0,
                        "on its own frequency, with the dB here, also when it is lost: " + found);
            } else {
                check(helper, towers.equals(List.of(sender.id())), "who doesn't is only heard when it arrives: " + found);
                Found one = found.getFirst();
                check(helper, !one.named() && one.name().isEmpty() && one.blocks() < 0 && one.db() > 0
                        && one.frequency().equals(F), "with no name and no distance: " + one);
                check(helper, LinkCheck.ping(relay, ends, mine.id(), sender.id(), F).equals(
                        LinkCheck.unknown(relay, ends, mine.id(), F)), "and a ping to it says no more");
            }
            List<Found> am = LinkCheck.scan(relay, ends, mine.id(), BandPlan.AM_BROADCAST).found();
            check(helper, am.size() == 1 && am.getFirst().tower().equals(elsewhere.id()), "the other band has the other tower: " + am);
        }
        Map<UUID, TowerEnd> ends = Map.of(sender.id(), end(true, List.of(F), List.of()));
        Antenna bare = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(0, 64, 0), 32, Set.of(), true)
                .cabledTo(UUID.randomUUID(), Feeder.HARDLINE, 4);
        check(helper, LinkCheck.scan(relay(PathLosses.NONE, List.of(), bare, sender), ends, bare.id(), fm).found().isEmpty(),
                "without a dipole there is no FM");
        check(helper, LinkCheck.ping(relay(PathLosses.NONE, List.of(), bare, sender), ends, bare.id(), sender.id(), F).answer()
                == Answer.NOT_FROM_HERE, "and a ping says so");
        Antenna neighbour = sender.cabledTo(mine.cabled().siteId(), Feeder.HARDLINE, 2);
        check(helper, LinkCheck.scan(relay(PathLosses.NONE, List.of(), mine, neighbour), ends, mine.id(), fm).found().isEmpty(),
                "a tower on the same site is not looked for");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aHighQMatchOnlyFindsWhatItLetsThrough(GameTestHelper helper) {
        Antenna mine = tower(0, 60, AntennaRole.NOTHING).withMatch(AntennaMatch.HIGH_Q).tunedTo(AM);
        Antenna close = tower(2_000, 60, AntennaRole.TRANSMITS), wide = tower(1_000, 60, AntennaRole.TRANSMITS);
        Antenna motor = tower(1_500, 60, AntennaRole.TRANSMITS).withMatch(AntennaMatch.AUTO).tunedTo(AM);
        Map<UUID, TowerEnd> ends = Map.of(close.id(), end(true, List.of(Frequency.ofHundredths(101)), List.of()),
                wide.id(), end(true, List.of(Frequency.ofHundredths(120)), List.of()),
                motor.id(), end(true, List.of(AM), List.of()));
        Relay relay = relay(PathLosses.NONE, List.of(), mine, close, wide, motor);
        List<Found> found = LinkCheck.scan(relay, ends, mine.id(), BandPlan.AM_BROADCAST).found();
        check(helper, found.stream().map(Found::tower).collect(java.util.stream.Collectors.toSet())
                .equals(Set.of(close.id(), motor.id())), "only within 2%: " + found);
        Antenna open = tower(0, 60, AntennaRole.NOTHING);
        Relay plain = relay(PathLosses.NONE, List.of(), open, motor);
        LinkCheck.ping(plain, ends, open.id(), motor.id(), AM);
        long tuned = dev.openchannel.signal.AutoTune.generation();
        check(helper, LinkCheck.ping(plain, ends, open.id(), motor.id(), Frequency.ofHundredths(130)).answer()
                == Answer.NOT_THERE, "a motor that sits on another frequency can't use this one");
        check(helper, tuned == dev.openchannel.signal.AutoTune.generation(), "and a test never turns it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void itWaitsForTheGroundAndReadsNoBlocks(GameTestHelper helper) {
        Antenna mine = tower(0, 24, AntennaRole.NOTHING), other = tower(1_200, 24, AntennaRole.BOTH);
        Map<UUID, TowerEnd> ends = Map.of(other.id(), end(true, List.of(F), List.of(F)));
        MastLosses losses = new MastLosses();
        Relay relay = relay(losses, List.of(), mine, other);
        check(helper, LinkCheck.ping(relay, ends, mine.id(), other.id(), F).answer() == Answer.WAIT
                && LinkCheck.scan(relay, ends, mine.id(), BandPlan.FM_BROADCAST).equals(new LinkCheck.Scan(List.of(), true))
                && LinkCheck.trace(relay, ends, mine.id(), F).waiting(), "nothing measured yet, so it waits");
        int[] reads = {0};
        BlockSource ground = new BlockSource() {
            @Override
            public net.minecraft.world.level.block.state.BlockState get(int x, int y, int z) {
                reads[0]++;
                return y < 64 ? Blocks.STONE.defaultBlockState() : AIR;
            }

            @Override
            public int surface(int x, int z) {
                reads[0]++;
                return 64;
            }
        };
        losses.update(Level.OVERWORLD, relay.antennas(), model(), ground, new BlockLoss(BlockLoss.Materials.DEFAULTS),
                PathLossCache.Settings.DEFAULTS, new BuildingTrace.Budget(1_000_000));
        int read = reads[0];
        check(helper, read > 0, "the ground is read once, by the network");
        check(helper, LinkCheck.scan(relay, ends, mine.id(), BandPlan.FM_BROADCAST).found().size() == 1
                && LinkCheck.ping(relay, ends, mine.id(), other.id(), F).answer() == Answer.ANSWERED
                && LinkCheck.trace(relay, ends, mine.id(), F).ways().size() == 1, "then it answers");
        check(helper, reads[0] == read, "and reads no block for it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aPingSaysWhatIsLost(GameTestHelper helper) {
        Antenna mine = tower(0, 32, AntennaRole.NOTHING), other = tower(1_000, 32, AntennaRole.RECEIVES);
        Map<UUID, TowerEnd> ends = Map.of(other.id(), end(true, List.of(), List.of(F)));
        Ping open = LinkCheck.ping(relay(PathLosses.NONE, List.of(), mine, other), ends, mine.id(), other.id(), F);
        check(helper, open.answer() == Answer.ANSWERED && !open.sendsBack() && other.id().equals(open.arrivedAt()),
                "one that only receives sends no dB back: " + open);
        Ping hill = LinkCheck.ping(relay((d, a, b) -> 200f, List.of(), mine, other), ends, mine.id(), other.id(), F);
        check(helper, hill.answer() == Answer.LOST_THERE && hill.arrivedAt() == null, "a mountain stops it: " + hill);
        Ping nudge = LinkCheck.ping(relay((d, a, b) -> 15f, List.of(), mine, other), ends, mine.id(), other.id(), F);
        check(helper, nudge.culprit() == Culprit.GROUND, "15 dB of ground is the ground: " + nudge);
        Antenna far = tower(9_000_000, 32, AntennaRole.RECEIVES);
        Ping lost = LinkCheck.ping(relay(PathLosses.NONE, List.of(), mine, far),
                Map.of(far.id(), end(true, List.of(), List.of(F))), mine.id(), far.id(), F);
        check(helper, lost.answer() == Answer.LOST_THERE && lost.culprit() == Culprit.DISTANCE, "too far is DISTANCE: " + lost);
        Antenna stub = tower(0, 5, AntennaRole.NOTHING);
        Map<UUID, TowerEnd> am = Map.of(other.id(), end(true, List.of(AM), List.of(AM)));
        Antenna both = other.withRole(AntennaRole.BOTH);
        Ping small = LinkCheck.ping(relay(PathLosses.NONE, List.of(), stub, both), am, stub.id(), both.id(), AM);
        check(helper, small.culprit() == Culprit.HEIGHT && small.there() < small.back(),
                "a short tower on AM is HEIGHT, and only when it sends: " + small);
        Antenna shared = tower(0, 32, AntennaRole.NOTHING).withCombiner(8);
        Ping line = LinkCheck.ping(relay(PathLosses.NONE, List.of(), shared, other), ends, shared.id(), other.id(), F);
        check(helper, line.culprit() == Culprit.CABLE, "eight radios on one line is CABLE: " + line);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aPingToARepeaterComesBackOnItsOtherFrequency(GameTestHelper helper) {
        Antenna mine = tower(0, 32, AntennaRole.NOTHING), ear = tower(1_000, 32, AntennaRole.RECEIVES);
        Antenna mouth = tower(1_300, 60, AntennaRole.TRANSMITS).cabledTo(ear.cabled().siteId(), Feeder.HARDLINE, 4);
        Relay relay = relay(PathLosses.NONE, List.of(repeater(1, ear, mouth, F, AM)), mine, ear, mouth);
        for (boolean earAnswers : new boolean[]{true, false}) {
            Map<UUID, TowerEnd> ends = Map.of(ear.id(), end(earAnswers, List.of(), List.of(F)),
                    mouth.id(), end(true, List.of(AM), List.of()));
            Ping ping = LinkCheck.ping(relay, ends, mine.id(), mouth.id(), AM);
            Antenna arrives = earAnswers ? ear : mouth;
            Frequency out = earAnswers ? F : AM;
            check(helper, ping.out().equals(out) && ping.returned().equals(AM) && arrives.id().equals(ping.arrivedAt())
                    && near(ping.there(), relay.marginDb(mine, arrives, out))
                    && near(ping.back(), relay.marginDb(mouth, mine, AM)), "out on one, back on the other: " + ping);
        }
        Map<UUID, TowerEnd> ends = Map.of(ear.id(), end(true, List.of(), List.of(F)), mouth.id(), end(true, List.of(AM), List.of()));
        Antenna bare = Antenna.upright(mine.id(), Level.OVERWORLD, new Vec3(0, 64, 0), 32, Set.of(), true)
                .cabledTo(UUID.randomUUID(), Feeder.HARDLINE, 4);
        check(helper, LinkCheck.ping(relay(PathLosses.NONE, List.of(repeater(1, ear, mouth, F, AM)), bare, ear, mouth),
                ends, bare.id(), mouth.id(), AM).answer() == Answer.NOT_FROM_HERE, "my own tower has to handle both");
        Antenna single = tower(1_000, 32, AntennaRole.BOTH).withDuplexer();
        Ping same = LinkCheck.ping(relay(PathLosses.NONE, List.of(), mine, single),
                Map.of(single.id(), end(true, List.of(G), List.of(F))), mine.id(), single.id(), G);
        check(helper, same.out().equals(F) && same.returned().equals(G), "also with both radios on one tower: " + same);
        Ping tried = LinkCheck.ping(relay(PathLosses.NONE, List.of(), mine, single),
                Map.of(single.id(), end(true, List.of(G), List.of(F))), mine.id(), single.id(), H);
        check(helper, tried.out().equals(H) && tried.returned().equals(H), "a frequency nobody uses goes both ways: " + tried);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aTraceFollowsTheRepeaters(GameTestHelper helper) {
        PathLosses ground = (dimension, a, b) -> Math.min(a.tip().x, b.tip().x) == 1_000 ? 9f : 0f;
        Antenna mine = tower(0, 32, AntennaRole.NOTHING), one = tower(1_000, 32, AntennaRole.BOTH);
        Antenna two = tower(2_000, 32, AntennaRole.BOTH), end = tower(3_000, 32, AntennaRole.RECEIVES);
        Antenna quiet = tower(3_100, 32, AntennaRole.RECEIVES);
        Relay relay = relay(ground, List.of(repeater(2, two, two, G, H), repeater(1, one, one, F, G)), mine, one, two, end, quiet);
        for (boolean answers : new boolean[]{true, false}) {
            Map<UUID, TowerEnd> ends = Map.of(one.id(), end(answers, List.of(G), List.of(F)),
                    two.id(), end(true, List.of(H), List.of(G)), end.id(), end(true, List.of(), List.of(H)),
                    quiet.id(), end(false, List.of(), List.of(H)));
            LinkCheck.Trace trace = LinkCheck.trace(relay, ends, mine.id(), F);
            check(helper, trace.ways().size() == 1, "one way, and nothing about the tower that hides: " + trace);
            Way way = trace.ways().getFirst();
            check(helper, way.hops().stream().map(Hop::tower).toList().equals(List.of(one.id(), two.id(), end.id()))
                    && way.hops().stream().map(Hop::frequency).toList().equals(List.of(F, G, H)), "every hop in order: " + way);
            Hop first = way.hops().getFirst(), second = way.hops().get(1);
            check(helper, near(second.db(), relay.marginDb(one, two, G)), "with the relay's dB: " + second);
            check(helper, first.named() == answers && first.name().isEmpty() != answers
                    && (first.db() == LinkCheck.LOST) != answers, "one that hides is only unknown: " + first);
            check(helper, way.weakest() == 1, "the hill makes the second one the weakest: " + way);
        }
        Relay cut = relay(ground, List.of(repeater(2, two, two, H, G)), mine, one, two);
        check(helper, LinkCheck.trace(cut, Map.of(two.id(), end(true, List.of(G), List.of(H))), mine.id(), F).ways().isEmpty(),
                "nobody on this frequency, no way");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aRepeaterWithTwoOutputsAnswersOnBoth(GameTestHelper helper) {
        Antenna mine = tower(0, 32, AntennaRole.NOTHING), ear = tower(1_000, 32, AntennaRole.RECEIVES);
        Antenna fm = tower(1_200, 32, AntennaRole.TRANSMITS).cabledTo(ear.cabled().siteId(), Feeder.HARDLINE, 4);
        Antenna am = tower(1_300, 60, AntennaRole.TRANSMITS).cabledTo(ear.cabled().siteId(), Feeder.HARDLINE, 4);
        Antenna end = tower(2_000, 32, AntennaRole.RECEIVES);
        SiteCircuits.Translator first = repeater(1, ear, fm, F, G), second = repeater(1, ear, am, F, AM);
        Relay relay = relay(PathLosses.NONE, List.of(first, second), mine, ear, fm, am, end);
        Map<UUID, TowerEnd> ends = new java.util.HashMap<>(Map.of(ear.id(), end(true, List.of(), List.of(F)),
                fm.id(), end(true, List.of(G), List.of()), am.id(), end(true, List.of(AM), List.of())));
        for (Antenna mouth : List.of(fm, am)) {
            Frequency back = mouth == fm ? G : AM;
            Ping ping = LinkCheck.ping(relay, ends, mine.id(), mouth.id(), back);
            check(helper, ping.out().equals(F) && ping.returned().equals(back) && ear.id().equals(ping.arrivedAt())
                    && near(ping.back(), relay.marginDb(mouth, mine, back)), "in on one, back on " + back + ": " + ping);
        }
        List<Way> alone = LinkCheck.trace(relay, ends, mine.id(), F).ways();
        check(helper, alone.size() == 1 && alone.getFirst().hops().size() == 1,
                "with nobody behind it, the repeater is in the trace once: " + alone);
        ends.put(end.id(), end(true, List.of(), List.of(G)));
        List<Way> on = LinkCheck.trace(relay, ends, mine.id(), F).ways();
        check(helper, on.size() == 1 && on.getFirst().hops().stream().map(Hop::tower).toList()
                .equals(List.of(ear.id(), end.id())), "the output nobody hears isn't a way of its own: " + on);
        helper.succeed();
    }

    private static BlockPos there(BlockPos at) {
        return at.offset(0, 0, THERE);
    }

    private static void site(GameTestHelper helper, int z) {
        BlockPos foot = FOOT.offset(0, 0, z);
        helper.setBlock(foot, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) {
            helper.setBlock(foot.above(i), ModBlocks.TEST_LATTICE.get().defaultBlockState()
                    .setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE));
        }
        helper.setBlock(foot.above(5), ModBlocks.FM_DIPOLE.get());
        helper.setBlock(foot.east(), ModBlocks.SHIELDED_LANDLINE.get());
        Checks.mainframe(helper, foot.east(2));
        helper.setBlock(RACK.offset(0, 0, z), ModBlocks.EQUIPMENT_RACK.get());
        Checks.landlineRack(helper, LINE.offset(0, 0, z));
    }

    private static RackBlockEntity rack(GameTestHelper helper, BlockPos at) {
        return (RackBlockEntity) helper.getBlockEntity(at);
    }

    private static boolean use(GameTestHelper helper, BlockPos at, String name, int steps) {
        List<Control> controls = ((RackModuleItem) rack(helper, at).moduleAt(0).getItem()).behaviour().controls();
        for (int i = 0; i < controls.size(); i++) {
            if (!controls.get(i).name().equals(name)) continue;
            return Controls.use(helper.getLevel(), new Controls.Place(helper.absolutePos(at), 0, i), steps,
                    helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL));
        }
        throw new IllegalArgumentException(name);
    }

    private static String screen(GameTestHelper helper) {
        return rack(helper, RACK).readoutOf(0).stream().map(line -> Component.Serializer.toJson(line,
                helper.getLevel().registryAccess())).toList().toString();
    }

    private static Found ours(LinkTest test) {
        return test.found().stream().filter(one -> one.frequency().equals(OURS)).findFirst().orElse(null);
    }

    private static void choose(GameTestHelper helper, LinkTest test) {
        for (int i = 0; i <= test.found().size() && (test.target() == null || !test.target().frequency().equals(OURS)); i++) {
            check(helper, use(helper, RACK, "Select", 1), "SELECT turns");
        }
        check(helper, test.target() != null && test.target().frequency().equals(OURS)
                && ModuleRadio.frequencyOf(rack(helper, RACK).moduleAt(0)).equals(OURS), "SELECT tunes the tester to it");
    }

    private static boolean pingLit(GameTestHelper helper) {
        RackBlockEntity rack = rack(helper, there(LINE));
        Lamp lamp = LandlineRack.behaviour().lamps().stream().filter(one -> one.name().equals("Ping")).findFirst().orElseThrow();
        return lamp.lit(rack.moduleAt(0), rack.statusOf(0));
    }

    @GameTest(template = "tall", timeoutTicks = 400)
    public static void aTesterFindsAndPingsTheOtherSite(GameTestHelper helper) {
        site(helper, 0);
        site(helper, THERE);
        RackBlockEntity mine = rack(helper, RACK), theirs = rack(helper, there(RACK));
        check(helper, mine.insert(0, new ItemStack(ModItems.LINK_TESTER.get())), "a tester fits");
        theirs.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        LinkTest[] test = new LinkTest[1];
        AntennaStore store = AntennaStore.of(helper.getLevel());
        helper.startSequence()
                .thenExecuteAfter(30, () -> {
                    store.setAntennaName(helper.absolutePos(there(FOOT)), "Secret Hill");
                    ModuleRadio.stateOf(theirs, 0).setFrequency(OURS);
                    check(helper, Checks.feedLandlineRack(helper, there(RACK), there(LINE)) == Cabling.Result.DONE, "they are on air");
                    test[0] = mine.linkTest(0);
                    check(helper, use(helper, RACK, "Band", 1) && use(helper, RACK, "Go", 1), "GO works with no cable");
                    check(helper, screen(helper).contains("tester_no_cable"), "but asks for one: " + screen(helper));
                    for (String knob : List.of("Mode", "Tune")) {
                        check(helper, use(helper, RACK, knob, 1) && !screen(helper).contains("tester_no_cable"),
                                knob + " leaves the error behind: " + screen(helper));
                        check(helper, use(helper, RACK, knob, -1) && screen(helper).contains("tester_no_cable"),
                                "and it is still there where it happened: " + screen(helper));
                    }
                    Cabling.ModulePort plug = Checks.port(helper, RACK, 0, "Test");
                    check(helper, Cabling.connect(helper.getLevel(), plug, Checks.port(helper, LINE, 0, "RF"))
                            == Cabling.Result.TEST_SOCKET, "it doesn't go into RF");
                    check(helper, Cabling.connect(helper.getLevel(), plug, Checks.port(helper, LINE, 0, "Test"))
                            == Cabling.Result.DONE, "it goes into Test");
                    check(helper, !use(helper, RACK, "Go", 1), "GO waits for the last test");
                })
                .thenExecuteAfter(25, () -> check(helper, use(helper, RACK, "Go", 1), "GO"))
                .thenWaitUntil(() -> check(helper, ours(test[0]) != null, "the other tower is heard: " + screen(helper) + test[0].found()))
                .thenExecute(() -> {
                    check(helper, RebroadcastTests.roleOf(helper, FOOT) == AntennaRole.NOTHING, "a tester gives no role");
                    use(helper, RACK, "Mode", 1);
                })
                .thenExecuteAfter(25, () -> {
                    check(helper, use(helper, RACK, "Go", 1) && screen(helper).contains("tester_no_target"),
                            "PING needs a tower: " + screen(helper));
                    for (int mode = 2; mode <= 4; mode++) {
                        use(helper, RACK, "Mode", mode == 4 ? -3 : 1);
                        check(helper, mode == 3 || !screen(helper).contains("tester_no_target"),
                                "the error stays on PING: " + screen(helper));
                    }
                    check(helper, screen(helper).contains("tester_found"), "SCAN still shows its list: " + screen(helper));
                    use(helper, RACK, "Mode", 1);
                    check(helper, use(helper, RACK, "Select", 1) && !screen(helper).contains("tester_no_target"),
                            "choosing a tower clears it: " + screen(helper));
                    use(helper, RACK, "Mode", -1);
                    choose(helper, test[0]);
                    String sent = screen(helper) + mine.getUpdateTag(helper.getLevel().registryAccess());
                    check(helper, sent.contains("tester_unknown") && !sent.contains("Secret Hill") && !sent.contains("tester_place_far"),
                            "it hides, so nothing about it is sent: " + sent);
                    check(helper, use(helper, RACK, "Mode", 1), "MODE to PING");
                })
                .thenExecuteAfter(25, () -> {
                    check(helper, use(helper, RACK, "Go", 1) && screen(helper).contains("tester_no_answer")
                            && !rack(helper, there(LINE)).pingLit(), "it gives no answer and no lamp: " + screen(helper));
                    check(helper, use(helper, there(LINE), "Answer", 1) && use(helper, RACK, "Mode", -1), "ANSWER on, MODE to SCAN");
                })
                .thenExecuteAfter(25, () -> check(helper, use(helper, RACK, "Go", 1), "GO"))
                .thenWaitUntil(() -> check(helper, ours(test[0]) != null && ours(test[0]).named(), "now it has a name"))
                .thenExecute(() -> {
                    choose(helper, test[0]);
                    check(helper, screen(helper).contains("Secret Hill") && screen(helper).contains("tester_place_far"),
                            "and a distance: " + screen(helper));
                    use(helper, RACK, "Mode", 1);
                })
                .thenExecuteAfter(25, () -> {
                    check(helper, use(helper, RACK, "Go", 1) && test[0].ping().answer() == Answer.ANSWERED,
                            "it answers: " + screen(helper));
                    check(helper, pingLit(helper) && mine.statusOf(0) != Lamp.WORKING, "its lamp is lit, and one of mine");
                    int shown = LinkTester.dbOf(mine.statusOf(0));
                    check(helper, shown > 0 && shown == Math.clamp(Math.round(test[0].ping().worst()), 1, LinkTester.MOST_DB),
                            "the meter shows the weaker way: " + shown + " of " + test[0].ping().worst());
                    use(helper, RACK, "Tune", 1);
                    check(helper, test[0].target() != null && screen(helper).contains("tester_press_go"),
                            "a new frequency keeps the tower but not the old answer: " + screen(helper));
                    check(helper, LinkTester.dbOf(mine.statusOf(0)) == 0, "and the needle goes back");
                    use(helper, RACK, "Mode", 2);
                })
                .thenExecuteAfter(25, () -> {
                    check(helper, use(helper, RACK, "Go", 1) && test[0].aiming(), "AIM runs");
                    Ping once = test[0].ping();
                    check(helper, once.answer() == Answer.ANSWERED, "and shows the number: " + screen(helper));
                    LinkTester.eachSecond(helper.getLevel(), mine, 0);
                    check(helper, test[0].aiming() && test[0].ping() == once, "with nobody there it works nothing out");
                    check(helper, use(helper, RACK, "Go", 1) && !test[0].aiming(), "GO stops it");
                    ModuleRadio.stateOf(theirs, 0).setOn(false);
                    use(helper, RACK, "Mode", -3);
                })
                .thenExecuteAfter(80, () -> {
                    check(helper, !pingLit(helper), "the lamp goes out by itself");
                    check(helper, use(helper, RACK, "Go", 1) && ours(test[0]) == null, "off air it is not found, also with ANSWER on");
                })
                .thenSucceed();
    }

    @GameTest(template = "tall", timeoutTicks = 200)
    public static void aTowerThatOnlyReceivesHidesUntilItAnswers(GameTestHelper helper) {
        site(helper, 0);
        site(helper, THERE);
        RackBlockEntity mine = rack(helper, RACK), theirs = rack(helper, there(RACK));
        mine.insert(0, new ItemStack(ModItems.LINK_TESTER.get()));
        theirs.insert(0, new ItemStack(ModItems.RECEIVER.get()));
        helper.startSequence()
                .thenExecuteAfter(30, () -> {
                    ModuleRadio.stateOf(theirs, 0).setFrequency(OTHER);
                    check(helper, Checks.feedLandlineRack(helper, there(RACK), there(LINE)) == Cabling.Result.DONE
                            && Cabling.connect(helper.getLevel(), Checks.port(helper, LINE, 0, "Test"),
                            Checks.port(helper, RACK, 0, "Test")) == Cabling.Result.DONE, "both cabled, socket end first");
                    use(helper, RACK, "Band", 1);
                })
                .thenExecuteAfter(40, () -> {
                    check(helper, use(helper, RACK, "Go", 1) && mine.linkTest(0).found().stream()
                            .noneMatch(one -> one.frequency().equals(OTHER)), "it is not found");
                    use(helper, there(LINE), "Answer", 1);
                })
                .thenExecuteAfter(25, () -> use(helper, RACK, "Go", 1))
                .thenWaitUntil(() -> check(helper, mine.linkTest(0).found().stream()
                        .anyMatch(one -> one.frequency().equals(OTHER) && one.named()), "now it is: " + screen(helper) + mine.linkTest(0).found()))
                .thenSucceed();
    }

    @GameTest(template = "empty")
    public static void theLampsAndTheMeterShareTheirBits(GameTestHelper helper) {
        var panel = LinkTester.behaviour();
        ItemStack stack = new ItemStack(ModItems.LINK_TESTER.get());
        List<Culprit> all = new ArrayList<>(List.of(Culprit.values()));
        all.add(null);
        for (Culprit culprit : all) {
            for (int db = -5; db <= 60; db++) {
                int status = LinkTester.status(culprit, db);
                check(helper, status <= 0xFF && Lamp.working(status), culprit + " at " + db + " dB fits: " + status);
                check(helper, LinkTester.dbOf(status) == Math.clamp(db, 0, LinkTester.MOST_DB), db + " dB comes back");
                long lit = panel.lamps().stream().filter(lamp -> lamp.lit(stack, status)).count();
                check(helper, LinkTester.culpritOf(status) == culprit && lit == (culprit == null ? 0 : 1), "one lamp for " + culprit);
            }
        }
        var meter = panel.gauges().getFirst();
        check(helper, meter.fraction(stack, LinkTester.status(null, 0.2)) > 0, "a weak answer still moves the needle");
        check(helper, meter.fraction(stack, LinkTester.status(null, 60)) == 1 && meter.fraction(stack, 0) == 0, "from end to end");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theBeepGoesUpWithTheSignal(GameTestHelper helper) {
        float last = 0;
        for (double db = -10; db < 60; db += 1) {
            float pitch = LinkTester.beep(db);
            check(helper, pitch >= last && pitch >= 0.5f && pitch <= 2f, db + " dB beeps at " + pitch);
            last = pitch;
        }
        check(helper, LinkTester.beep(4) < LinkTester.beep(12) && LinkTester.beep(12) < LinkTester.beep(20),
                "also above clear, so there is something to aim for");
        helper.succeed();
    }
}
