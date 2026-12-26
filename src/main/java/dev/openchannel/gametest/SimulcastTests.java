package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.rack.modules.Combiner;
import dev.openchannel.rack.modules.Diplexer;
import dev.openchannel.rack.modules.FullBlockRack;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.Receiver;
import dev.openchannel.rack.modules.RobotVoice;
import dev.openchannel.rack.modules.Scrambler;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.station.PlayMode;
import dev.openchannel.station.Station;
import dev.openchannel.station.StationBlockEntity;
import dev.openchannel.station.StationBroadcaster;
import dev.openchannel.station.StationRouting;
import dev.openchannel.station.StationStore;
import dev.openchannel.station.StationView;
import dev.openchannel.voice.AudioRouting;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;
import static dev.openchannel.gametest.RebroadcastTests.CABINET;
import static dev.openchannel.gametest.RebroadcastTests.FAR_FOOT;
import static dev.openchannel.gametest.RebroadcastTests.FAR_LINE;
import static dev.openchannel.gametest.RebroadcastTests.HEAR;
import static dev.openchannel.gametest.RebroadcastTests.LOWER;
import static dev.openchannel.gametest.RebroadcastTests.NEAR_FOOT;
import static dev.openchannel.gametest.RebroadcastTests.NEAR_LINE;
import static dev.openchannel.gametest.RebroadcastTests.TOP;
import static dev.openchannel.gametest.RebroadcastTests.UPPER;
import static dev.openchannel.gametest.RebroadcastTests.cable;
import static dev.openchannel.gametest.RebroadcastTests.port;
import static dev.openchannel.gametest.RebroadcastTests.rack;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SimulcastTests {
    private static final BlockPos SPLITTER = TOP.above(), EXTRA = SPLITTER.above();
    private static final BlockPos STUDIO = new BlockPos(2, 1, 0), SIDE = new BlockPos(2, 2, 0);
    private static final Frequency FM = Frequency.ofHundredths(9830), AM = Frequency.ofHundredths(100);
    private static final Frequency[] USED = {FM, AM, Frequency.ofHundredths(9950), Frequency.ofHundredths(10010),
            Frequency.ofHundredths(10070)};

    private SimulcastTests() {}

    private static void site(GameTestHelper helper) {
        RebroadcastTests.tower(helper, NEAR_FOOT);
        Checks.mainframe(helper, CABINET);
        RackBlockEntity radios = rack(helper, LOWER);
        radios.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        radios.insert(2, new ItemStack(ModItems.TRANSMITTER.get()));
        rack(helper, UPPER).insert(0, new ItemStack(ModItems.DIPLEXER.get()));
        rack(helper, TOP);
        rack(helper, SPLITTER).insert(0, new ItemStack(ModItems.FULL_BLOCK_RACK.get()));
        RebroadcastTests.nearLine(helper);
        helper.setBlock(STUDIO, ModBlocks.STATION.get());
    }

    private static StationBlockEntity studio(GameTestHelper helper) {
        return (StationBlockEntity) helper.getBlockEntity(STUDIO);
    }

    private static Cabling.Station plug(GameTestHelper helper) {
        return new Cabling.Station(helper.absolutePos(STUDIO));
    }

    private static ModuleNode.Id radio(GameTestHelper helper, int number) {
        return new ModuleNode.Id(helper.absolutePos(LOWER), number * 2);
    }

    private static void tune(GameTestHelper helper, int number, Frequency frequency) {
        ModuleRadio.stateOf((RackBlockEntity) helper.getBlockEntity(LOWER), number * 2).setFrequency(frequency);
    }

    private static Cabling.ModulePort audio(GameTestHelper helper, int number) {
        return port(helper, LOWER, number * 2, Transmitter.behaviour(), "Audio");
    }

    private static Cabling.ModulePort rf(GameTestHelper helper, int number) {
        return port(helper, LOWER, number * 2, Transmitter.behaviour(), "RF");
    }

    private static Cabling.ModulePort split(GameTestHelper helper, String jack) {
        return port(helper, SPLITTER, 0, FullBlockRack.behaviour(), jack);
    }

    private static Cabling.ModulePort diplexer(GameTestHelper helper, String jack) {
        return port(helper, UPPER, 0, Diplexer.behaviour(), jack);
    }

    private static Cabling.ModulePort line(GameTestHelper helper, BlockPos at) {
        return port(helper, at, 0, LandlineRack.behaviour(), "RF");
    }

    private static void play(GameTestHelper helper) {
        studio(helper).apply("Jazz", FM, "jazz.mp3", true);
        cable(helper, plug(helper), split(helper, "In"), "the station into the splitter");
        for (int i = 0; i < 2; i++) {
            tune(helper, i, USED[i]);
            cable(helper, split(helper, "Out " + (i + 1)), audio(helper, i), "the splitter into transmitter " + i);
        }
    }

    private static void oneTower(GameTestHelper helper) {
        play(helper);
        cable(helper, rf(helper, 0), diplexer(helper, "A"), "FM into A");
        cable(helper, rf(helper, 1), diplexer(helper, "B"), "AM into B");
        cable(helper, diplexer(helper, "Common"), line(helper, NEAR_LINE), "and up the tower");
    }

    private static List<StationRouting.Airing> airings(GameTestHelper helper) {
        return Transmitter.airings(helper.getLevel(), studio(helper).station());
    }

    private static List<Frequency> frequencies(GameTestHelper helper) {
        return airings(helper).stream().map(airing -> airing.station().frequency()).toList();
    }

    private static RadioNetwork.RadioDevice hand(GameTestHelper helper, UUID holder, Frequency on) {
        Vec3 near = Vec3.atCenterOf(helper.absolutePos(NEAR_FOOT)).add(5, 0, 0);
        return new RadioNetwork.RadioDevice(UUID.randomUUID(), holder, helper.getLevel().dimension(), near, on, false,
                true);
    }

    private static RadioNetwork.Snapshot snapshot(GameTestHelper helper, RadioNetwork.RadioDevice... radios) {
        SignalModel model = OpenChannelConfig.signalModel();
        Relay relay = new Relay(AntennaStore.of(helper.getLevel()).antennas(helper.getLevel()),
                helper.getLevel().dimension(), model, PathLosses.NONE, Relay.Settings.DEFAULTS)
                .withCircuits(RackModuleStore.of(helper.getLevel()).circuits());
        return RadioNetwork.Snapshot.of(List.of(radios), List.of(), model)
                .withRelays(Map.of(helper.getLevel().dimension(), relay));
    }

    private static List<StationRouting.Programme> programmes(GameTestHelper helper, RadioNetwork.Snapshot snapshot) {
        return StationRouting.programmes(snapshot, List.of(studio(helper).station()), airings(helper));
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aStationPlaysOnFmAndAmFromOneTower(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            oneTower(helper);
            check(helper, frequencies(helper).equals(List.of(FM, AM)), "on both frequencies: " + frequencies(helper));
            RadioNetwork.RadioDevice fm = hand(helper, UUID.randomUUID(), FM), am = hand(helper, UUID.randomUUID(), AM);
            RadioNetwork.RadioDevice other = hand(helper, UUID.randomUUID(), Frequency.ofHundredths(9500));
            List<StationRouting.Programme> sent = programmes(helper, snapshot(helper, fm, am, other));
            check(helper, sent.size() == 1, "one station is sent once, not once per transmitter: " + sent.size());
            List<UUID> hearing = sent.getFirst().links().stream().map(link -> link.receiver().id()).toList();
            check(helper, hearing.size() == 2 && hearing.contains(fm.id()) && hearing.contains(am.id()),
                    "an FM and an AM radio hear it: " + hearing.size());

            UUID both = UUID.randomUUID();
            RadioNetwork.Snapshot pockets = snapshot(helper, hand(helper, both, FM), hand(helper, both, AM));
            StationRouting.Programme one = programmes(helper, pockets).getFirst();
            AudioRouting.Plan plan = AudioRouting.fromLinks(pockets, one.links(), 24);
            check(helper, one.links().size() == 2 && plan.inEar().keySet().equals(java.util.Set.of(both))
                    && plan.speakers().isEmpty(), "somebody with both radios hears it once");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aStationPlaysFromTwoTowers(GameTestHelper helper) {
        site(helper);
        RebroadcastTests.tower(helper, FAR_FOOT);
        RebroadcastTests.farLine(helper);
        helper.runAfterDelay(10, () -> {
            play(helper);
            cable(helper, rf(helper, 0), line(helper, NEAR_LINE), "the first tower");
            cable(helper, rf(helper, 1), line(helper, FAR_LINE), "the second tower");
            AntennaStore antennas = AntennaStore.of(helper.getLevel());
            List<StationRouting.Airing> airings = airings(helper);
            check(helper, airings.size() == 2
                    && airings.get(0).feed().antennas().equals(java.util.Set.of(antennas.idAt(helper.absolutePos(NEAR_FOOT))))
                    && airings.get(1).feed().antennas().equals(java.util.Set.of(antennas.idAt(helper.absolutePos(FAR_FOOT)))),
                    "each transmitter uses its own tower: " + airings.size());
            tune(helper, 1, FM);
            check(helper, frequencies(helper).equals(List.of(FM, FM)), "one frequency on two towers is allowed");
            RadioNetwork.Snapshot listening = snapshot(helper, hand(helper, UUID.randomUUID(), FM));
            check(helper, programmes(helper, listening).getFirst().links().size() == 1, "and a radio hears it once");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void oneTransmitterOffAirLeavesTheOtherAndTheScreenSaysWhich(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            oneTower(helper);
            outlets(helper, "both", Transmitter.Status.ON_AIR, null, Transmitter.Status.ON_AIR, null);
            ModuleRadio.stateOf((RackBlockEntity) helper.getBlockEntity(LOWER), 2).setOn(false);
            outlets(helper, "AM off", Transmitter.Status.ON_AIR, null, Transmitter.Status.SWITCHED_OFF, null);
            check(helper, frequencies(helper).equals(List.of(FM)), "FM keeps playing");
            ModuleRadio.stateOf((RackBlockEntity) helper.getBlockEntity(LOWER), 2).setOn(true);

            Cabling.unplug(helper.getLevel(), rf(helper, 0));
            outlets(helper, "FM not cabled", Transmitter.Status.NOT_WIRED, null, Transmitter.Status.ON_AIR, null);
            check(helper, frequencies(helper).equals(List.of(AM)), "AM keeps playing");
            cable(helper, rf(helper, 0), diplexer(helper, "A"), "FM back into A");

            helper.setBlock(NEAR_FOOT.above(5), Blocks.AIR);
            helper.runAfterDelay(4, () -> {
                outlets(helper, "no dipole", Transmitter.Status.ON_AIR, StationView.Status.NO_DIPOLE,
                        Transmitter.Status.ON_AIR, null);
                RadioNetwork.Snapshot listening = snapshot(helper, hand(helper, UUID.randomUUID(), FM),
                        hand(helper, UUID.randomUUID(), AM));
                List<RadioNetwork.Link> links = programmes(helper, listening).getFirst().links();
                check(helper, links.size() == 1 && links.getFirst().receiver().frequency().equals(AM),
                        "only AM is heard: " + links.size());
                helper.succeed();
            });
        });
    }

    private static void outlets(GameTestHelper helper, String what, Transmitter.Status fm, StationView.Status fmProblem,
                                Transmitter.Status am, StationView.Status amProblem) {
        List<StationView.Outlet> outlets = StationView.outletsOf(studio(helper));
        check(helper, outlets.size() == 2 && outlets.get(0).frequency().equals(FM) && outlets.get(1).frequency().equals(AM)
                && outlets.get(0).route() == fm && outlets.get(0).problem() == fmProblem
                && outlets.get(1).route() == am && outlets.get(1).problem() == amProblem, what + ": " + outlets);
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void anEffectOnlyChangesTheOutputsBehindIt(GameTestHelper helper) {
        site(helper);
        RackBlockEntity effects = rack(helper, EXTRA);
        effects.insert(0, new ItemStack(ModItems.ROBOT_VOICE.get()));
        helper.runAfterDelay(10, () -> {
            oneTower(helper);
            Cabling.ModulePort in = port(helper, EXTRA, 0, RobotVoice.behaviour(), "A");
            Cabling.ModulePort out = port(helper, EXTRA, 0, RobotVoice.behaviour(), "B");
            check(helper, !robotic(helper, 0) && !robotic(helper, 1), "no effect yet");
            Cabling.unplug(helper.getLevel(), split(helper, "Out 2"));
            cable(helper, split(helper, "Out 2"), in, "Out 2 into the robot voice");
            cable(helper, out, audio(helper, 1), "and on to AM");
            check(helper, !robotic(helper, 0) && robotic(helper, 1), "after the splitter only AM changes");

            Cabling.unplug(helper.getLevel(), in);
            Cabling.unplug(helper.getLevel(), out);
            Cabling.unplug(helper.getLevel(), plug(helper));
            cable(helper, split(helper, "Out 2"), audio(helper, 1), "AM straight from the splitter");
            cable(helper, plug(helper), in, "the station into the robot voice");
            cable(helper, out, split(helper, "In"), "and on to the splitter");
            check(helper, robotic(helper, 0) && robotic(helper, 1), "before the splitter both change");
            helper.succeed();
        });
    }

    private static boolean robotic(GameTestHelper helper, int number) {
        return airings(helper).get(number).feed().audio().stream()
                .anyMatch(step -> step.item().equals(OpenChannel.id("robot_voice")));
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void pullingACableOnlyTakesAwayWhatWasBehindIt(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            oneTower(helper);
            check(helper, studio(helper).transmitters().equals(List.of(radio(helper, 0), radio(helper, 1))), "both");
            Cabling.unplug(helper.getLevel(), split(helper, "Out 1"));
            check(helper, studio(helper).transmitters().equals(List.of(radio(helper, 1))) && frequencies(helper)
                    .equals(List.of(AM)), "without Out 1 only AM is left");
            cable(helper, split(helper, "Out 1"), audio(helper, 0), "Out 1 again");
            ((RackBlockEntity) helper.getBlockEntity(LOWER)).removeAt(2);
            check(helper, studio(helper).transmitters().equals(List.of(radio(helper, 0))) && frequencies(helper)
                    .equals(List.of(FM)), "taking the AM transmitter out leaves FM");
            Cabling.unplug(helper.getLevel(), split(helper, "In"));
            check(helper, studio(helper).transmitters().isEmpty() && airings(helper).isEmpty(), "without In nothing is left");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void soundOnlyGoesForwardsThroughASplitter(GameTestHelper helper) {
        site(helper);
        rack(helper, EXTRA).insert(0, new ItemStack(ModItems.RECEIVER.get()));
        helper.runAfterDelay(10, () -> {
            studio(helper).apply("Jazz", FM, "jazz.mp3", true);
            Cabling.ModulePort heard = port(helper, EXTRA, 0, Receiver.behaviour(), "Audio");
            for (int i = 1; i <= 4; i++) {
                for (Cabling.Plug from : new Cabling.Plug[]{plug(helper), heard}) {
                    Cabling.Result one = Cabling.connect(helper.getLevel(), from, split(helper, "Out " + i));
                    Cabling.Result two = Cabling.connect(helper.getLevel(), split(helper, "Out " + i), from);
                    check(helper, one == Cabling.Result.SPLITTER_IN && two == one, "Out " + i + ": " + one + ", " + two);
                }
            }
            RackModuleStore store = RackModuleStore.of(helper.getLevel());
            ModuleNode.Id splitter = new ModuleNode.Id(helper.absolutePos(SPLITTER), 0);
            store.addWire(store.siteOf(helper.absolutePos(LOWER)), Wire.of(
                    Wire.End.stationAt(helper.absolutePos(STUDIO)), Wire.End.of(splitter, 1)));
            cable(helper, split(helper, "Out 2"), audio(helper, 0), "a transmitter on Out 2");
            cable(helper, split(helper, "In"), audio(helper, 1), "and one on In");
            check(helper, studio(helper).transmitters().isEmpty(), "an old cable on Out 1 reaches neither");
            check(helper, Cabling.unplug(helper.getLevel(), plug(helper)) == 1, "but it can be pulled out");
            Cabling.unplug(helper.getLevel(), split(helper, "In"));
            cable(helper, heard, split(helper, "In"), "a receiver goes into In");
            helper.succeed();
        });
    }

    private static void repeaterSite(GameTestHelper helper) {
        site(helper);
        RebroadcastTests.tower(helper, FAR_FOOT);
        RebroadcastTests.farLine(helper);
        RackBlockEntity extra = rack(helper, EXTRA);
        extra.insert(0, new ItemStack(ModItems.RECEIVER.get()));
        extra.insert(2, new ItemStack(ModItems.SCRAMBLER.get()));
        extra.insert(3, new ItemStack(ModItems.ROBOT_VOICE.get()));
    }

    private static void repeater(GameTestHelper helper) {
        ModuleRadio.stateOf((RackBlockEntity) helper.getBlockEntity(EXTRA), 0).setFrequency(HEAR);
        cable(helper, line(helper, FAR_LINE), port(helper, EXTRA, 0, Receiver.behaviour(), "RF"), "a tower to the receiver");
        cable(helper, port(helper, EXTRA, 0, Receiver.behaviour(), "Audio"), split(helper, "In"), "and into the splitter");
        for (int i = 0; i < 2; i++) {
            tune(helper, i, USED[i]);
            cable(helper, split(helper, "Out " + (i + 1)), audio(helper, i), "the splitter into transmitter " + i);
            cable(helper, rf(helper, i), diplexer(helper, i == 0 ? "A" : "B"), "transmitter " + i + " into the diplexer");
        }
        cable(helper, diplexer(helper, "Common"), line(helper, NEAR_LINE), "and up the other tower");
    }

    private static List<Frequency> repeated(GameTestHelper helper) {
        return RebroadcastTests.translatorsHere(helper).stream().map(SiteCircuits.Translator::sends).toList();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aReceiverRepeatsOnEveryTransmitter(GameTestHelper helper) {
        repeaterSite(helper);
        helper.runAfterDelay(10, () -> {
            repeater(helper);
            check(helper, repeated(helper).equals(List.of(FM, AM)), "on both frequencies: " + repeated(helper));
            UUID talker = UUID.randomUUID(), both = UUID.randomUUID();
            Vec3 near = Vec3.atCenterOf(helper.absolutePos(FAR_FOOT)).add(-10, 0, 0);
            RadioNetwork.RadioDevice caller = new RadioNetwork.RadioDevice(UUID.randomUUID(), talker,
                    helper.getLevel().dimension(), near, HEAR, true, true);
            RadioNetwork.RadioDevice fm = hand(helper, both, FM), am = hand(helper, both, AM);
            RadioNetwork.Snapshot snapshot = snapshot(helper, caller, fm, am);
            List<RadioNetwork.Link> links = snapshot.linksOf(talker);
            check(helper, links.size() == 2 && links.stream().map(link -> link.receiver().id()).toList()
                    .containsAll(List.of(fm.id(), am.id())), "a caller is heard on both: " + links.size());
            AudioRouting.Plan plan = AudioRouting.fromLinks(snapshot, links, 24);
            check(helper, plan.inEar().keySet().equals(java.util.Set.of(both)) && plan.speakers().isEmpty(),
                    "and once by somebody with both radios");

            RackBlockEntity radios = (RackBlockEntity) helper.getBlockEntity(LOWER);
            ModuleRadio.stateOf(radios, 0).setOn(false);
            check(helper, repeated(helper).equals(List.of(AM)), "with FM off, AM keeps going: " + repeated(helper));
            ModuleRadio.stateOf(radios, 0).setOn(true);
            Cabling.unplug(helper.getLevel(), rf(helper, 1));
            check(helper, repeated(helper).equals(List.of(FM)), "with AM off its tower, FM does: " + repeated(helper));
            cable(helper, rf(helper, 1), diplexer(helper, "B"), "AM back");
            Cabling.unplug(helper.getLevel(), split(helper, "Out 1"));
            check(helper, repeated(helper).equals(List.of(AM)), "without Out 1 only AM is left: " + repeated(helper));
            Cabling.unplug(helper.getLevel(), split(helper, "In"));
            check(helper, repeated(helper).isEmpty(), "without In nothing is: " + repeated(helper));
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aRepeatersEffectsStayOnTheirOwnOutput(GameTestHelper helper) {
        repeaterSite(helper);
        helper.runAfterDelay(10, () -> {
            ScramblerTests.turn(helper, EXTRA, 2, "1234");
            repeater(helper);
            Cabling.unplug(helper.getLevel(), split(helper, "Out 1"));
            Cabling.unplug(helper.getLevel(), split(helper, "Out 2"));
            cable(helper, split(helper, "Out 1"), new Cabling.ModulePort(new ModuleNode.Id(helper.absolutePos(EXTRA), 2), 0), "Out 1 to a scrambler");
            cable(helper, new Cabling.ModulePort(new ModuleNode.Id(helper.absolutePos(EXTRA), 2), 1), audio(helper, 0), "and on to FM");
            cable(helper, split(helper, "Out 2"), port(helper, EXTRA, 3, RobotVoice.behaviour(), "A"), "Out 2 to a robot voice");
            cable(helper, port(helper, EXTRA, 3, RobotVoice.behaviour(), "B"), audio(helper, 1), "and on to AM");
            List<SiteCircuits.Translator> found = RebroadcastTests.translatorsHere(helper);
            check(helper, found.size() == 2, "both are repeated: " + found);
            for (SiteCircuits.Translator one : found) {
                boolean fm = one.sends().equals(FM);
                check(helper, one.unlocks().equals(fm ? List.of(new ScrambleCode(1234)) : List.of()),
                        "only FM opens the code: " + one);
                check(helper, one.audio().stream().anyMatch(step -> step.item().equals(OpenChannel.id("robot_voice"))) != fm,
                        "only AM is a robot: " + one);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aStationStopsAtTheMostTransmittersItMayHave(GameTestHelper helper) {
        site(helper);
        rack(helper, EXTRA).insert(0, new ItemStack(ModItems.FULL_BLOCK_RACK.get()));
        for (int bay : new int[]{0, 2}) {
            ((RackBlockEntity) helper.getBlockEntity(TOP)).insert(bay, new ItemStack(ModItems.TRANSMITTER.get()));
        }
        RackBlockEntity upper = (RackBlockEntity) helper.getBlockEntity(UPPER);
        upper.removeAt(0);
        upper.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        upper.insert(2, new ItemStack(ModItems.RECEIVER.get()));
        rack(helper, SIDE).insert(0, new ItemStack(ModItems.COMBINER.get()));
        RebroadcastTests.tower(helper, FAR_FOOT);
        RebroadcastTests.farLine(helper);
        helper.runAfterDelay(10, () -> {
            int most = OpenChannelConfig.stationTransmitters();
            check(helper, most == 4, "this test counts on the default of 4: " + most);
            BlockPos[] racks = {LOWER, LOWER, TOP, TOP, UPPER};
            int[] bays = {0, 2, 0, 2, 0};
            studio(helper).apply("Jazz", FM, "jazz.mp3", true);
            cable(helper, plug(helper), split(helper, "In"), "the station into the splitter");
            cable(helper, split(helper, "Out 1"), port(helper, EXTRA, 0, FullBlockRack.behaviour(), "In"), "a second one");
            for (int i = 0; i < 5; i++) {
                ModuleRadio.stateOf((RackBlockEntity) helper.getBlockEntity(racks[i]), bays[i]).setFrequency(USED[i]);
                cable(helper, i == 4 ? split(helper, "Out 2")
                                : port(helper, EXTRA, 0, FullBlockRack.behaviour(), "Out " + (i + 1)),
                        port(helper, racks[i], bays[i], Transmitter.behaviour(), "Audio"), "transmitter " + i);
                if (i < 4) {
                    cable(helper, port(helper, racks[i], bays[i], Transmitter.behaviour(), "RF"),
                            port(helper, SIDE, 0, Combiner.behaviour(), "In " + (i + 1)), "combiner " + i);
                }
            }
            cable(helper, port(helper, SIDE, 0, Combiner.behaviour(), "Antenna"), line(helper, NEAR_LINE), "the tower");
            check(helper, studio(helper).transmitters().size() == 5, "all five are cabled");
            check(helper, StationView.outletsOf(studio(helper)).stream().map(StationView.Outlet::frequency).toList()
                    .equals(List.of(USED[4], USED[0], USED[1], USED[2])), "the screen shows the nearest four");
            check(helper, frequencies(helper).equals(List.of(USED[0], USED[1], USED[2])),
                    "and the fifth doesn't play, although it has a tower: " + frequencies(helper));

            Cabling.unplug(helper.getLevel(), plug(helper));
            ModuleRadio.stateOf(upper, 2).setFrequency(HEAR);
            cable(helper, port(helper, UPPER, 2, Receiver.behaviour(), "RF"), line(helper, FAR_LINE), "a tower to a receiver");
            cable(helper, port(helper, UPPER, 2, Receiver.behaviour(), "Audio"), split(helper, "In"), "and that instead");
            check(helper, repeated(helper).equals(List.of(USED[0], USED[1], USED[2])),
                    "a repeater has the same limit: " + repeated(helper));
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void severalTransmittersSurviveASaveAndAnOldSaveCatchesUp(GameTestHelper helper) {
        site(helper);
        helper.runAfterDelay(10, () -> {
            oneTower(helper);
            List<ModuleNode.Id> both = List.of(radio(helper, 0), radio(helper, 1)), first = List.of(radio(helper, 0));
            HolderLookup.Provider registries = helper.getLevel().registryAccess();
            StationStore stations = StationStore.of(helper.getLevel().getServer());
            CompoundTag saved = stations.save(new CompoundTag(), registries);
            UUID id = studio(helper).stationId();
            check(helper, StationStore.load(saved, registries).get(id).transmitters().equals(both), "the store keeps both");
            CompoundTag block = studio(helper).saveWithFullMetadata(registries);
            check(helper, loaded(helper, block, registries).transmitters().equals(both), "and so does the block");

            for (Tag one : saved.getList("stations", Tag.TAG_COMPOUND)) old((CompoundTag) one, helper);
            old(block, helper);
            Station before = StationStore.load(saved, registries).get(id);
            check(helper, before.transmitters().equals(first), "an old save has one");
            check(helper, loaded(helper, block, registries).transmitters().equals(first), "in the block too");
            check(helper, Transmitter.airings(helper.getLevel(), before).size() == 2, "but it plays on both at once");

            studio(helper).feedTransmitters(first);
            check(helper, StationBroadcaster.transmittersChanged(helper.getLevel().getServer(), stations.get(id)),
                    "the list catches up");
            check(helper, studio(helper).transmitters().equals(both) && stations.get(id).transmitters().equals(both),
                    "in the block and in the store");
            check(helper, !StationBroadcaster.transmittersChanged(helper.getLevel().getServer(), stations.get(id)),
                    "and then it is left alone");
            helper.succeed();
        });
    }

    private static void old(CompoundTag tag, GameTestHelper helper) {
        tag.remove("transmitters");
        tag.putLong("transmitter", helper.absolutePos(LOWER).asLong());
        tag.putInt("transmitter_bay", 0);
    }

    private static StationBlockEntity loaded(GameTestHelper helper, CompoundTag tag, HolderLookup.Provider registries) {
        StationBlockEntity station = new StationBlockEntity(helper.absolutePos(STUDIO), helper.getBlockState(STUDIO));
        station.loadWithComponents(tag, registries);
        return station;
    }

    @GameTest(template = "empty")
    public static void theStationScreenGetsEveryTransmitter(GameTestHelper helper) {
        List<StationView.Outlet> outlets = List.of(
                new StationView.Outlet(FM, Transmitter.Status.ON_AIR, "one", null),
                new StationView.Outlet(FM, Transmitter.Status.ON_AIR, "two", StationView.Status.OFF),
                new StationView.Outlet(AM, Transmitter.Status.ON_AIR, "three", StationView.Status.OFF_TUNE),
                new StationView.Outlet(AM, Transmitter.Status.SWITCHED_OFF, "", null));
        StationView view = new StationView(BlockPos.ZERO, "Jazz", outlets, 2, "jazz.mp3", true, List.of("jazz.mp3"),
                StationView.Status.ON_AIR, 3, 4, true, 5, 6, PlayMode.LOOP_ALL, List.of(), true, "folder");
        ByteBuf buffer = Unpooled.buffer();
        StationView.STREAM_CODEC.encode(buffer, view);
        check(helper, view.equals(StationView.STREAM_CODEC.decode(buffer)) && !buffer.isReadable(), "it arrives as it left");
        check(helper, view.anyWorks() && outlets.stream().filter(StationView.Outlet::works).count() == 1, "one works");
        check(helper, view.movedTo(9).positionMillis() == 9 && view.movedTo(5).equals(view), "seeking changes nothing else");
        helper.succeed();
    }
}
