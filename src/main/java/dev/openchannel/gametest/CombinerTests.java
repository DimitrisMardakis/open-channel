package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.modules.AntennaTunerModule;
import dev.openchannel.rack.modules.Combiner;
import dev.openchannel.rack.modules.Diplexer;
import dev.openchannel.rack.modules.Duplexer;
import dev.openchannel.rack.modules.FullBlockRack;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.Receiver;
import dev.openchannel.rack.modules.TowerReading;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioState;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.signal.CombinerLoss;
import dev.openchannel.signal.FrequencySplit;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.TowerClash;
import dev.openchannel.station.StationBlockEntity;
import dev.openchannel.station.StationView;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;
import static dev.openchannel.gametest.RebroadcastTests.CABINET;
import static dev.openchannel.gametest.RebroadcastTests.LOWER;
import static dev.openchannel.gametest.RebroadcastTests.NEAR_FOOT;
import static dev.openchannel.gametest.RebroadcastTests.NEAR_LINE;
import static dev.openchannel.gametest.RebroadcastTests.TOP;
import static dev.openchannel.gametest.RebroadcastTests.UPPER;
import static dev.openchannel.gametest.RebroadcastTests.cable;
import static dev.openchannel.gametest.RebroadcastTests.port;
import static dev.openchannel.gametest.RebroadcastTests.rack;
import static dev.openchannel.gametest.RebroadcastTests.roleOf;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CombinerTests {
    private static final BlockPos SPARE = TOP.above(), OTHER = SPARE.above();
    private static final Frequency[] APART = {Frequency.ofHundredths(9830), Frequency.ofHundredths(9890),
            Frequency.ofHundredths(9950), Frequency.ofHundredths(10010)};

    private CombinerTests() {}

    private static void station(GameTestHelper helper) {
        RebroadcastTests.tower(helper, NEAR_FOOT);
        Checks.mainframe(helper, CABINET);
        for (BlockPos at : new BlockPos[]{LOWER, TOP}) {
            RackBlockEntity radios = rack(helper, at);
            radios.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
            radios.insert(2, new ItemStack(ModItems.TRANSMITTER.get()));
        }
        rack(helper, UPPER).insert(0, new ItemStack(ModItems.COMBINER.get()));
        RebroadcastTests.nearLine(helper);
    }

    private static ModuleNode.Id radio(GameTestHelper helper, int number) {
        return new ModuleNode.Id(helper.absolutePos(number < 2 ? LOWER : TOP), number % 2 * 2);
    }

    private static RadioState state(GameTestHelper helper, int number) {
        return ModuleRadio.stateOf((RackBlockEntity) helper.getBlockEntity(number < 2 ? LOWER : TOP), number % 2 * 2);
    }

    private static Cabling.ModulePort rf(GameTestHelper helper, int number) {
        return port(helper, number < 2 ? LOWER : TOP, number % 2 * 2, Transmitter.behaviour(), "RF");
    }

    private static Cabling.ModulePort combiner(GameTestHelper helper, String jack) {
        return port(helper, UPPER, 0, Combiner.behaviour(), jack);
    }

    private static Cabling.ModulePort input(GameTestHelper helper, int number) {
        return combiner(helper, "In " + (number + 1));
    }

    private static Cabling.ModulePort line(GameTestHelper helper) {
        return port(helper, NEAR_LINE, 0, LandlineRack.behaviour(), "RF");
    }

    private static Transmitter.Status status(GameTestHelper helper, int number) {
        return RackModuleStore.of(helper.getLevel()).routeOf(radio(helper, number)).status();
    }

    private static TowerReading shown(GameTestHelper helper) {
        return Checks.reading(helper, NEAR_LINE);
    }

    private static Antenna antenna(GameTestHelper helper, AntennaStore store) {
        UUID id = store.idAt(helper.absolutePos(NEAR_FOOT));
        return store.antennas(helper.getLevel()).stream().filter(one -> one.id().equals(id)).findFirst().orElseThrow();
    }

    private static Antenna antenna(GameTestHelper helper) {
        return antenna(helper, AntennaStore.of(helper.getLevel()));
    }

    private static void refuses(GameTestHelper helper, Cabling.Plug a, Cabling.Plug b, Cabling.Result why, String what) {
        Cabling.Result one = Cabling.connect(helper.getLevel(), a, b), other = Cabling.connect(helper.getLevel(), b, a);
        check(helper, one == why && other == why, what + ": " + one + ", " + other);
    }

    private static void unplug(GameTestHelper helper, Cabling.Plug plug) {
        check(helper, Cabling.unplug(helper.getLevel(), plug) == 1, "it comes off");
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void eachCombinerJackTakesOnlyWhatItShould(GameTestHelper helper) {
        station(helper);
        RackBlockEntity small = rack(helper, SPARE);
        small.insert(0, new ItemStack(ModItems.WIDE_MATCH.get()));
        small.insert(2, new ItemStack(ModItems.RECEIVER.get()));
        RackBlockEntity big = rack(helper, OTHER);
        BlockPos studioAt = new BlockPos(2, 1, 0);
        helper.setBlock(studioAt, ModBlocks.STATION.get());
        helper.runAfterDelay(10, () -> {
            Cabling.Result sides = Cabling.Result.COMBINER_SIDES, two = Cabling.Result.TWO_DIPLEXERS;
            ModuleBehaviour tuner = AntennaTunerModule.behaviour(), receiver = Receiver.behaviour();
            Cabling.ModulePort tunerLine = port(helper, SPARE, 0, tuner, "Line");
            Cabling.ModulePort tunerAntenna = port(helper, SPARE, 0, tuner, "Antenna");
            for (int i = 0; i < Combiner.INPUTS; i++) {
                refuses(helper, input(helper, i), port(helper, SPARE, 2, receiver, "RF"), sides, "no receiver");
                refuses(helper, input(helper, i), port(helper, SPARE, 2, receiver, "Audio"), sides, "no audio");
                refuses(helper, input(helper, i), line(helper), sides, "an input is not the tower side");
                refuses(helper, input(helper, i), tunerLine, sides, "no tuner on an input");
                refuses(helper, input(helper, i), tunerAntenna, sides, "neither side of it");
                check(helper, Cabling.connect(helper.getLevel(), new Cabling.Station(helper.absolutePos(studioAt)),
                        input(helper, i)) == sides, "no station without a transmitter");
            }
            refuses(helper, combiner(helper, "Antenna"), rf(helper, 0), sides, "a transmitter goes on an input");
            refuses(helper, combiner(helper, "Antenna"), tunerAntenna, sides, "a tuner goes Line first");
            big.insert(0, new ItemStack(ModItems.DIPLEXER.get()));
            refuses(helper, combiner(helper, "Antenna"), diplexer(helper, "Common"), two, "not on a diplexer's Common");
            for (String jack : List.of("A", "B")) {
                for (int i = 0; i < Combiner.INPUTS; i++) {
                    refuses(helper, input(helper, i), diplexer(helper, jack), two, "no diplexer on an input");
                }
                cable(helper, combiner(helper, "Antenna"), diplexer(helper, jack), "a combiner on branch " + jack);
                unplug(helper, combiner(helper, "Antenna"));
                cable(helper, diplexer(helper, jack), combiner(helper, "Antenna"), "and the other way around");
                unplug(helper, combiner(helper, "Antenna"));
                cable(helper, tunerAntenna, diplexer(helper, jack), "a tuner on branch " + jack);
                cable(helper, combiner(helper, "Antenna"), tunerLine, "and a combiner behind it");
                unplug(helper, tunerAntenna);
                cable(helper, tunerAntenna, diplexer(helper, jack), "in the other order too");
                unplug(helper, tunerAntenna);
                unplug(helper, tunerLine);
            }
            big.removeAt(0);
            big.insert(0, new ItemStack(ModItems.DUPLEXER.get()));
            for (String jack : List.of("TX", "RX", "Antenna")) {
                refuses(helper, combiner(helper, "Antenna"), port(helper, OTHER, 0, Duplexer.behaviour(), jack), two,
                        "not on a duplexer's " + jack);
            }
            for (int i = 0; i < Combiner.INPUTS; i++) cable(helper, rf(helper, i), input(helper, i), "input " + i);
            cable(helper, combiner(helper, "Antenna"), tunerLine, "a tuner on the combiner");
            cable(helper, tunerAntenna, line(helper), "and that to the landline rack");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void fourTransmittersShareATowerAndEveryDoublingCosts(GameTestHelper helper) {
        station(helper);
        helper.runAfterDelay(10, () -> {
            for (int i = 0; i < 4; i++) state(helper, i).setFrequency(APART[i]);
            double alone = antenna(helper).gainDb();
            cable(helper, combiner(helper, "Antenna"), line(helper), "combiner to the landline rack");
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.NOTHING, "with nothing on it the tower is idle");
            double[] lost = {0.0, 3.0, 6.0, 6.0};
            for (int i = 0; i < 4; i++) {
                cable(helper, rf(helper, i), input(helper, i), "transmitter " + i);
                for (int on = 0; on <= i; on++) {
                    check(helper, status(helper, on) == Transmitter.Status.ON_AIR, on + " is on air: " + status(helper, on));
                    check(helper, antenna(helper).passes(APART[on]), "and the tower sends it");
                }
                double loss = alone - antenna(helper).gainDb();
                check(helper, Math.abs(loss - lost[i]) < 1e-9, (i + 1) + " inputs cost " + lost[i] + ": " + loss);
                check(helper, shown(helper).combined() == i + 1, "the screen counts them: " + shown(helper).combined());
            }
            check(helper, shown(helper).clash() == TowerClash.NONE && roleOf(helper, NEAR_FOOT) == AntennaRole.TRANSMITS,
                    "nothing is in the way");
            state(helper, 3).setOn(false);
            check(helper, Math.abs(alone - antenna(helper).gainDb() - 6.0) < 1e-9, "a cable counts, switched on or not");
            unplug(helper, input(helper, 3));
            unplug(helper, input(helper, 2));
            check(helper, Math.abs(alone - antenna(helper).gainDb() - 3.0) < 1e-9, "pulling cables gives it back");
            unplug(helper, combiner(helper, "Antenna"));
            check(helper, Math.abs(alone - antenna(helper).gainDb()) < 1e-9 && shown(helper).combined() == 0
                    && status(helper, 0) == Transmitter.Status.NOT_WIRED, "without the combiner it is as it was");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void everyDoublingCostsTheSame(GameTestHelper helper) {
        double[] expected = {0, 0, 3, 6, 6, 9, 9, 9, 9, 12};
        for (int inputs = 0; inputs < expected.length; inputs++) {
            check(helper, CombinerLoss.lossDb(inputs) == expected[inputs],
                    inputs + " inputs: " + CombinerLoss.lossDb(inputs));
        }
        helper.succeed();
    }

    private static Relay.Arrival arrival(Relay relay, Antenna tower, Vec3 at, Frequency frequency) {
        return relay.bestArrival(relay.reachFromAntennasWithPath(Set.of(tower.id()), frequency, 0.0), at,
                antenna -> 0.0, frequency);
    }

    @GameTest(template = "empty")
    public static void theLossReachesTheRadioAndACombinerNeverHelps(GameTestHelper helper) {
        SignalModel signal = SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0, BandPlan.DEFAULT,
                new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM,
                        SignalModel.DEFAULT_NOISE_FIGURE_DB, SignalModel.DEFAULT_SENSITIVITY_DBM));
        for (Frequency frequency : List.of(Frequency.ofHundredths(60), Frequency.ofHundredths(100), APART[0],
                Frequency.ofHundredths(12000))) {
            Antenna plain = Checks.fmMast(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, 32, Set.of(), true)
                    .cabledTo(UUID.randomUUID(), dev.openchannel.signal.Feeder.HARDLINE, 1);
            Relay before = new Relay(List.of(plain), Level.OVERWORLD, signal, PathLosses.NONE, Relay.Settings.DEFAULTS);
            float last = Float.POSITIVE_INFINITY;
            for (int inputs = 0; inputs <= Combiner.INPUTS; inputs++) {
                Antenna tower = plain.withCombiner(inputs);
                Relay now = new Relay(List.of(tower), Level.OVERWORLD, signal, PathLosses.NONE, Relay.Settings.DEFAULTS);
                Vec3 at = new Vec3(400, 1, 0);
                float spare = arrival(now, tower, at, frequency).spareDb();
                float bare = arrival(before, plain, at, frequency).spareDb();
                check(helper, Math.abs(bare - spare - CombinerLoss.lossDb(inputs)) < 0.01,
                        inputs + " inputs on " + frequency + ": " + bare + " to " + spare);
                check(helper, spare <= last, "more inputs never help");
                last = spare;
                check(helper, (before.updated(List.of(tower), Set.of()) == null) == (inputs > 0),
                        "a new loss is not taken for the old tower: " + inputs);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void onTheSameFrequencyTheHigherInputIsOffAir(GameTestHelper helper) {
        station(helper);
        helper.runAfterDelay(10, () -> {
            for (int i = 0; i < 4; i++) {
                state(helper, i).setFrequency(APART[0]);
                cable(helper, rf(helper, i), input(helper, i), "transmitter " + i);
            }
            cable(helper, combiner(helper, "Antenna"), line(helper), "combiner to the landline rack");
            Transmitter.Status on = Transmitter.Status.ON_AIR, off = Transmitter.Status.TOO_CLOSE;
            onAir(helper, "all on one frequency", on, off, off, off);
            check(helper, shown(helper).clash() == TowerClash.SAME_CHANNEL, "and the landline rack says why");
            state(helper, 0).setOn(false);
            onAir(helper, "with the first off", Transmitter.Status.SWITCHED_OFF, on, off, off);
            state(helper, 0).setOn(true);
            for (int i = 1; i < 4; i++) state(helper, i).setFrequency(Frequency.ofHundredths(9830 + 19 * i));
            onAir(helper, "190 kHz steps", on, off, on, off);
            for (int i = 1; i < 4; i++) state(helper, i).setFrequency(Frequency.ofHundredths(9830 + 20 * i));
            onAir(helper, "a whole channel apart", on, on, on, on);
            check(helper, shown(helper).clash() == TowerClash.NONE, "and there is nothing to say");
            helper.succeed();
        });
    }

    private static void onAir(GameTestHelper helper, String what, Transmitter.Status... wanted) {
        for (int i = 0; i < wanted.length; i++) {
            check(helper, status(helper, i) == wanted[i], what + ", input " + (i + 1) + ": " + status(helper, i));
        }
    }

    @GameTest(template = "empty")
    public static void aChannelIsAsWideAsItsBandSays(GameTestHelper helper) {
        int[][] pairs = {{9830, 9849, 1}, {9830, 9850, 0}, {100, 100, 1}, {100, 101, 0}, {12000, 12002, 1},
                {12000, 12003, 0}, {100, 9830, 0}};
        for (int[] pair : pairs) {
            Frequency a = Frequency.ofHundredths(pair[0]), b = Frequency.ofHundredths(pair[1]);
            check(helper, FrequencySplit.sameChannel(a, b) == (pair[2] == 1)
                    && FrequencySplit.sameChannel(b, a) == (pair[2] == 1), a + " and " + b);
        }
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aSplitterNoLongerJoinsTransmitters(GameTestHelper helper) {
        station(helper);
        rack(helper, SPARE).insert(0, new ItemStack(ModItems.FULL_BLOCK_RACK.get()));
        RackBlockEntity blanks = rack(helper, OTHER);
        blanks.insert(0, new ItemStack(ModItems.HALF_MODULE.get()));
        helper.runAfterDelay(10, () -> {
            ModuleBehaviour split = FullBlockRack.behaviour(), blank = ModuleBehaviour.NONE;
            for (int i = 1; i <= 4; i++) {
                refuses(helper, rf(helper, 0), port(helper, SPARE, 0, split, "Out " + i), Cabling.Result.SPLITTER_SIDES,
                        "a transmitter doesn't go in through Out " + i);
            }
            cable(helper, port(helper, SPARE, 0, split, "In"), line(helper), "In to the landline rack");
            cable(helper, rf(helper, 0), port(helper, OTHER, 0, blank, "A"), "a transmitter into a blank");
            cable(helper, port(helper, OTHER, 0, blank, "B"), port(helper, SPARE, 0, split, "Out 1"),
                    "and the blank into Out 1");
            check(helper, status(helper, 0) == Transmitter.Status.NOT_WIRED,
                    "a blank in between doesn't get around it: " + status(helper, 0));
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.NOTHING, "so the tower is idle");

            unplug(helper, port(helper, SPARE, 0, split, "In"));
            unplug(helper, port(helper, SPARE, 0, split, "Out 1"));
            unplug(helper, rf(helper, 0));
            cable(helper, rf(helper, 0), port(helper, SPARE, 0, split, "In"), "forwards");
            cable(helper, port(helper, SPARE, 0, split, "Out 3"), line(helper), "Out 3 to the landline rack");
            check(helper, status(helper, 0) == Transmitter.Status.ON_AIR, "forwards it still works");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aSplitterCableFromBeforeStillGoesNowhere(GameTestHelper helper) {
        station(helper);
        rack(helper, SPARE).insert(0, new ItemStack(ModItems.FULL_BLOCK_RACK.get()));
        helper.runAfterDelay(10, () -> {
            RackModuleStore store = RackModuleStore.of(helper.getLevel());
            UUID site = store.siteOf(helper.absolutePos(LOWER));
            ModuleNode.Id splitter = new ModuleNode.Id(helper.absolutePos(SPARE), 0);
            for (int i = 0; i < 2; i++) {
                store.addWire(site, dev.openchannel.rack.circuit.Wire.of(
                        dev.openchannel.rack.circuit.Wire.End.of(radio(helper, i), Transmitter.RF_OUT),
                        dev.openchannel.rack.circuit.Wire.End.of(splitter, i + 1)));
            }
            cable(helper, port(helper, SPARE, 0, FullBlockRack.behaviour(), "In"), line(helper), "to the landline rack");
            check(helper, status(helper, 0) == Transmitter.Status.NOT_WIRED
                    && status(helper, 1) == Transmitter.Status.NOT_WIRED, "both are off air: " + status(helper, 0));
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aSplitterStillSplitsAStationsSound(GameTestHelper helper) {
        station(helper);
        rack(helper, SPARE).insert(0, new ItemStack(ModItems.FULL_BLOCK_RACK.get()));
        BlockPos studioAt = new BlockPos(2, 1, 0);
        helper.setBlock(studioAt, ModBlocks.STATION.get());
        helper.runAfterDelay(10, () -> {
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(studioAt);
            studio.apply("Jazz", APART[0], "jazz.mp3", true);
            ModuleBehaviour split = FullBlockRack.behaviour();
            check(helper, Cabling.connect(helper.getLevel(), new Cabling.Station(helper.absolutePos(studioAt)),
                    port(helper, SPARE, 0, split, "In")) == Cabling.Result.DONE, "the station into the splitter");
            cable(helper, port(helper, SPARE, 0, split, "Out 2"), port(helper, LOWER, 0, Transmitter.behaviour(), "Audio"),
                    "the splitter into a transmitter");
            cable(helper, rf(helper, 0), input(helper, 0), "that into the combiner");
            cable(helper, combiner(helper, "Antenna"), line(helper), "and up the tower");
            check(helper, radio(helper, 0).equals(studio.transmitter())
                    && !Checks.feedOf(helper, studio.station()).antennas().isEmpty(),
                    "the station is on air through both");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aTunerFollowsOneTransmitterAndTheStationSaysWhenItIsTooFarOff(GameTestHelper helper) {
        station(helper);
        RackBlockEntity tuners = rack(helper, SPARE);
        tuners.insert(0, new ItemStack(ModItems.WIDE_MATCH.get()));
        tuners.insert(2, new ItemStack(ModItems.HIGH_Q_MATCH.get()));
        helper.runAfterDelay(10, () -> {
            Frequency first = Frequency.ofHundredths(100), near = Frequency.ofHundredths(106);
            state(helper, 0).setFrequency(first);
            state(helper, 1).setFrequency(near);
            for (int i = 0; i < 2; i++) cable(helper, rf(helper, i), input(helper, i), "transmitter " + i);
            BlockPos foot = helper.absolutePos(NEAR_FOOT);
            for (int bay : new int[]{0, 2}) {
                Cabling.ModulePort in = port(helper, SPARE, bay, AntennaTunerModule.behaviour(), "Line");
                Cabling.ModulePort out = port(helper, SPARE, bay, AntennaTunerModule.behaviour(), "Antenna");
                cable(helper, combiner(helper, "Antenna"), in, "combiner to the tuner");
                cable(helper, out, line(helper), "tuner to the landline rack");
                Checks.tune(helper, SPARE, bay);
                Antenna tower = antenna(helper);
                boolean wide = bay == 0;
                check(helper, tower.match() == (wide ? AntennaMatch.WIDE : AntennaMatch.HIGH_Q)
                        && first.equals(tower.tuned()) && tower.combined() == 2, "tuned to input 1: " + tower.tuned());
                check(helper, tower.passes(first) && tower.passes(near) == wide, "only High-Q refuses 6% off");
                check(helper, !StationView.offTune(helper.getLevel(), foot, first)
                        && StationView.offTune(helper.getLevel(), foot, near) != wide, "and the station says so");
                if (!wide) {
                    state(helper, 0).setOn(false);
                    check(helper, first.equals(antenna(helper).tuned()), "with input 1 off it stays where it was");
                    Checks.tune(helper, SPARE, bay);
                    check(helper, near.equals(antenna(helper).tuned()), "and TUNE then takes input 2");
                    check(helper, !StationView.offTune(helper.getLevel(), foot, near), "which is in tune then");
                }
                unplug(helper, in);
                unplug(helper, out);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aCombinerSurvivesASaveAndAChunkLoad(GameTestHelper helper) {
        station(helper);
        helper.runAfterDelay(10, () -> {
            for (int i = 0; i < 3; i++) {
                state(helper, i).setFrequency(APART[i]);
                cable(helper, rf(helper, i), input(helper, i), "transmitter " + i);
            }
            cable(helper, combiner(helper, "Antenna"), line(helper), "combiner to the landline rack");
            BlockPos foot = helper.absolutePos(NEAR_FOOT);
            var registries = helper.getLevel().registryAccess();
            RackModuleStore racks = RackModuleStore.of(helper.getLevel());
            RackModuleStore back = RackModuleStore.load(racks.save(new CompoundTag(), registries), registries);
            check(helper, back.feedOf(foot).equals(racks.feedOf(foot)) && back.feedOf(foot).combined() == 3,
                    "the cables come back: " + back.feedOf(foot));
            AntennaStore loaded = AntennaStore.load(AntennaStore.of(helper.getLevel())
                    .save(new CompoundTag(), registries), registries);
            check(helper, antenna(helper, loaded).combined() == 3, "and so does the tower");
            Antenna.Cabled cabled = antenna(helper, loaded).cabled();
            loaded.checkAgain(foot.getX() >> 4, foot.getZ() >> 4,
                    at -> new AntennaStore.Standing(3, dev.openchannel.signal.Feeder.THIN));
            check(helper, antenna(helper, loaded).combined() == 3 && antenna(helper, loaded).mastBlocks() == 3
                    && cabled.equals(antenna(helper, loaded).cabled()), "a chunk that loads doesn't wipe it");
            loaded.forget(foot);
            check(helper, loaded.combinedAt(foot) == 0, "a broken tower takes it along");

            TowerReading told = shown(helper);
            check(helper, told.combined() == 3, "and players are told");
            helper.succeed();
        });
    }

    private static Cabling.ModulePort diplexer(GameTestHelper helper, String jack) {
        return port(helper, OTHER, 0, Diplexer.behaviour(), jack);
    }

    private static void sharedStation(GameTestHelper helper) {
        station(helper);
        rack(helper, SPARE);
        rack(helper, OTHER).insert(0, new ItemStack(ModItems.DIPLEXER.get()));
    }

    private static double sends(GameTestHelper helper, Frequency frequency) {
        Antenna tower = antenna(helper);
        return tower.gainDb(tower.tip().add(1000, 0, 0), RADIO, frequency);
    }

    private static final Frequency AM = Frequency.ofHundredths(100);
    private static final SignalModel RADIO = SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0,
            BandPlan.DEFAULT, new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM,
                    SignalModel.DEFAULT_NOISE_FIGURE_DB, SignalModel.DEFAULT_SENSITIVITY_DBM));

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void threeFmStationsAndAnAmStationShareATower(GameTestHelper helper) {
        sharedStation(helper);
        ((RackBlockEntity) helper.getBlockEntity(SPARE)).insert(0, new ItemStack(ModItems.RECEIVER.get()));
        helper.runAfterDelay(10, () -> {
            Frequency[] on = {APART[0], APART[1], APART[2], AM};
            for (int i = 0; i < 4; i++) state(helper, i).setFrequency(on[i]);
            double fmAlone = sends(helper, APART[0]), amAlone = sends(helper, AM);
            cable(helper, diplexer(helper, "Common"), line(helper), "diplexer to the landline rack");
            cable(helper, combiner(helper, "Antenna"), diplexer(helper, "A"), "the combiner on A");
            cable(helper, rf(helper, 3), diplexer(helper, "B"), "AM on B");
            double[] lost = {0.0, 3.0, 6.0};
            for (int i = 0; i < 3; i++) {
                cable(helper, rf(helper, i), input(helper, i), "FM " + i);
                for (int fm = 0; fm <= i; fm++) {
                    check(helper, status(helper, fm) == Transmitter.Status.ON_AIR && antenna(helper).passes(on[fm]),
                            "FM " + fm + " is on air: " + status(helper, fm));
                    check(helper, Math.abs(fmAlone - sends(helper, on[fm]) - lost[i]) < 1e-9,
                            (i + 1) + " inputs cost FM " + fm + " " + lost[i] + " dB: " + (fmAlone - sends(helper, on[fm])));
                }
                check(helper, Math.abs(amAlone - sends(helper, AM)) < 1e-9, "AM pays nothing for them");
                check(helper, shown(helper).branchCombined().equals(List.of(i + 1, 0)) && shown(helper).combined() == 0,
                        "the screen counts them on A: " + shown(helper).branchCombined());
            }
            check(helper, status(helper, 3) == Transmitter.Status.ON_AIR && antenna(helper).passes(AM), "AM is on air");
            check(helper, antenna(helper).frequencies().containsAll(Set.of(on)), "the tower carries all four");
            check(helper, shown(helper).clash() == TowerClash.NONE && roleOf(helper, NEAR_FOOT) == AntennaRole.TRANSMITS,
                    "nothing is in the way");

            unplug(helper, diplexer(helper, "B"));
            Cabling.ModulePort receiver = port(helper, SPARE, 0, Receiver.behaviour(), "RF");
            ModuleRadio.stateOf((RackBlockEntity) helper.getBlockEntity(SPARE), 0).setFrequency(AM);
            cable(helper, receiver, diplexer(helper, "B"), "an AM receiver instead");
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.BOTH && shown(helper).clash() == TowerClash.NONE,
                    "it hears while the three send");
            check(helper, Math.abs(amAlone - sends(helper, AM)) < 1e-9, "and hears as well as before");

            unplug(helper, input(helper, 2));
            check(helper, Math.abs(fmAlone - sends(helper, on[0]) - 3.0) < 1e-9, "pulling a cable gives it back");
            unplug(helper, diplexer(helper, "A"));
            check(helper, Math.abs(fmAlone - sends(helper, on[0])) < 1e-9
                    && AntennaStore.of(helper.getLevel()).branchesAt(helper.absolutePos(NEAR_FOOT)).isEmpty()
                    && status(helper, 0) == Transmitter.Status.NOT_WIRED, "and without the combiner nothing is left");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aClashOnABranchOnlySilencesWhoIsInTheWay(GameTestHelper helper) {
        sharedStation(helper);
        ((RackBlockEntity) helper.getBlockEntity(SPARE)).insert(0, new ItemStack(ModItems.RECEIVER.get()));
        helper.runAfterDelay(10, () -> {
            Transmitter.Status on = Transmitter.Status.ON_AIR, off = Transmitter.Status.TOO_CLOSE;
            cable(helper, diplexer(helper, "Common"), line(helper), "diplexer to the landline rack");
            cable(helper, combiner(helper, "Antenna"), diplexer(helper, "B"), "the combiner on B");
            for (int i = 0; i < 3; i++) cable(helper, rf(helper, i), input(helper, i), "transmitter " + i);
            cable(helper, rf(helper, 3), diplexer(helper, "A"), "AM on A");
            state(helper, 0).setFrequency(APART[0]);
            state(helper, 1).setFrequency(APART[0]);
            state(helper, 2).setFrequency(APART[2]);
            state(helper, 3).setFrequency(AM);
            onAir(helper, "two on one frequency", on, off, on, on);
            check(helper, shown(helper).clash() == TowerClash.SAME_CHANNEL, "and the landline rack says why");
            state(helper, 1).setFrequency(Frequency.ofHundredths(150));
            onAir(helper, "1000 and 1500 kHz don't fit a diplexer", on, off, on, on);
            check(helper, shown(helper).clash() == TowerClash.TWO_TRANSMITTERS, "said too: " + shown(helper).clash());
            state(helper, 3).setOn(false);
            onAir(helper, "with A off", on, on, on, Transmitter.Status.SWITCHED_OFF);

            OpenChannelConfig.NAMED_BANDS_ONLY.set(false);
            try {
                unplug(helper, diplexer(helper, "A"));
                ModuleRadio.stateOf((RackBlockEntity) helper.getBlockEntity(SPARE), 0).setFrequency(Frequency.ofHundredths(200));
                cable(helper, port(helper, SPARE, 0, Receiver.behaviour(), "RF"), diplexer(helper, "A"), "a receiver on A");
                check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.TRANSMITS, "1500 kHz deafens a receiver on 2000");
                state(helper, 0).setFrequency(Frequency.ofHundredths(9810));
                state(helper, 1).setFrequency(Frequency.ofHundredths(9795));
                state(helper, 2).setFrequency(Frequency.ofHundredths(10100));
                ModuleRadio.stateOf((RackBlockEntity) helper.getBlockEntity(SPARE), 0).setFrequency(Frequency.ofHundredths(4900));
                onAir(helper, "98.10 and 97.95 with a receiver on 49.00", on, off, on);
                check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.BOTH,
                        "a transmitter that is off air deafens nobody: " + roleOf(helper, NEAR_FOOT));
            } finally {
                OpenChannelConfig.NAMED_BANDS_ONLY.set(true);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aTunerKnowsWhichBranchAFrequencyIsOn(GameTestHelper helper) {
        sharedStation(helper);
        RackBlockEntity tuners = (RackBlockEntity) helper.getBlockEntity(SPARE);
        tuners.insert(0, new ItemStack(ModItems.HIGH_Q_MATCH.get()));
        tuners.insert(2, new ItemStack(ModItems.WIDE_MATCH.get()));
        helper.runAfterDelay(10, () -> {
            Frequency first = Frequency.ofHundredths(60), near = Frequency.ofHundredths(64), high = Frequency.ofHundredths(150);
            state(helper, 0).setFrequency(first);
            state(helper, 1).setFrequency(near);
            state(helper, 3).setFrequency(high);
            for (int i = 0; i < 2; i++) cable(helper, rf(helper, i), input(helper, i), "transmitter " + i);
            cable(helper, rf(helper, 3), diplexer(helper, "B"), "the high one on B");
            BlockPos foot = helper.absolutePos(NEAR_FOOT);
            ModuleBehaviour tuner = AntennaTunerModule.behaviour();
            for (int bay : new int[]{0, 2}) {
                boolean wide = bay == 2;
                String kind = wide ? "Wide" : "High-Q";
                Cabling.ModulePort in = port(helper, SPARE, bay, tuner, "Line"), out = port(helper, SPARE, bay, tuner, "Antenna");
                cable(helper, combiner(helper, "Antenna"), in, "combiner into the tuner");
                cable(helper, out, diplexer(helper, "A"), "tuner on A");
                cable(helper, diplexer(helper, "Common"), line(helper), "to the tower");
                Checks.tune(helper, SPARE, bay);
                List<Antenna.Branch> branches = antenna(helper).branches();
                check(helper, branches.equals(List.of(new Antenna.Branch(wide ? AntennaMatch.WIDE : AntennaMatch.HIGH_Q, first, 2,
                        Set.of(first, near)), new Antenna.Branch(AntennaMatch.NONE, high))), "each has its own: " + branches);
                check(helper, antenna(helper).passes(first) && antenna(helper).passes(high)
                        && antenna(helper).passes(near) == wide, kind + " on A");
                check(helper, StationView.offTune(helper.getLevel(), foot, near) != wide
                        && !StationView.offTune(helper.getLevel(), foot, first)
                        && !StationView.offTune(helper.getLevel(), foot, high), "and the station says so");
                state(helper, 0).setOn(false);
                Checks.tune(helper, SPARE, bay);
                check(helper, near.equals(antenna(helper).branches().getFirst().tuned()), "with input 1 off TUNE takes input 2");
                state(helper, 0).setOn(true);
                unplug(helper, diplexer(helper, "Common"));
                unplug(helper, in);
                unplug(helper, out);

                cable(helper, combiner(helper, "Antenna"), diplexer(helper, "A"), "straight on A");
                cable(helper, diplexer(helper, "Common"), in, "and the tuner after the diplexer");
                cable(helper, out, line(helper), "to the tower");
                Checks.tune(helper, SPARE, bay);
                check(helper, antenna(helper).passes(first) && antenna(helper).passes(high)
                        && antenna(helper).passes(near) == wide, kind + " after Common has one center for each branch");
                unplug(helper, diplexer(helper, "A"));
                unplug(helper, in);
                unplug(helper, out);
            }
            Frequency low = Frequency.ofHundredths(53), wideOff = Frequency.ofHundredths(85), top = Frequency.ofHundredths(170);
            Antenna tower = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, 40, Set.of(), true)
                    .withDiplexer(new Antenna.Branch(AntennaMatch.NONE, low, 2, Set.of(low, wideOff)),
                            new Antenna.Branch(AntennaMatch.HIGH_Q, top));
            check(helper, tower.passes(wideOff), "850 kHz is nearer to 1700 than to 530, but it is not on that branch");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void theLossOfABranchReachesOnlyItsOwnRadios(GameTestHelper helper) {
        Antenna plain = Checks.fmMast(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, 32, Set.of(), true)
                .cabledTo(UUID.randomUUID(), dev.openchannel.signal.Feeder.HARDLINE, 1)
                .withDiplexer(new Antenna.Branch(AntennaMatch.NONE, APART[0]), new Antenna.Branch(AntennaMatch.NONE, AM));
        Relay before = new Relay(List.of(plain), Level.OVERWORLD, RADIO, PathLosses.NONE, Relay.Settings.DEFAULTS);
        Vec3 at = new Vec3(400, 1, 0);
        for (int a = 1; a <= Combiner.INPUTS; a++) {
            for (int b = 1; b <= Combiner.INPUTS; b++) {
                Antenna tower = plain.withDiplexer(new Antenna.Branch(AntennaMatch.NONE, APART[0], a, Set.of(APART[0], APART[1])),
                        new Antenna.Branch(AntennaMatch.NONE, AM, b, Set.of(AM)));
                Relay now = new Relay(List.of(tower), Level.OVERWORLD, RADIO, PathLosses.NONE, Relay.Settings.DEFAULTS);
                for (Frequency frequency : List.of(APART[0], APART[1], AM)) {
                    double lost = arrival(before, plain, at, frequency).spareDb() - arrival(now, tower, at, frequency).spareDb();
                    double expected = CombinerLoss.lossDb(frequency.equals(AM) ? b : a);
                    check(helper, Math.abs(lost - expected) < 0.01, a + " on A and " + b + " on B, " + frequency + ": " + lost);
                }
                check(helper, before.updated(List.of(tower), Set.of()) == null, "a new branch is not taken for the old one");
                check(helper, tower.peakGainDb(RADIO) >= tower.gainDb(new Vec3(400, 32, 0), RADIO, AM), "the search range still covers it");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aCombinerOnABranchSurvivesASaveAndAChunkLoad(GameTestHelper helper) {
        sharedStation(helper);
        helper.runAfterDelay(10, () -> {
            for (int i = 0; i < 3; i++) {
                state(helper, i).setFrequency(APART[i]);
                cable(helper, rf(helper, i), input(helper, i), "transmitter " + i);
            }
            state(helper, 3).setFrequency(AM);
            cable(helper, rf(helper, 3), diplexer(helper, "B"), "AM on B");
            cable(helper, combiner(helper, "Antenna"), diplexer(helper, "A"), "the combiner on A");
            cable(helper, diplexer(helper, "Common"), line(helper), "diplexer to the landline rack");
            BlockPos foot = helper.absolutePos(NEAR_FOOT);
            var registries = helper.getLevel().registryAccess();
            List<Antenna.Branch> expected = List.of(new Antenna.Branch(AntennaMatch.NONE, APART[0], 3,
                    Set.of(APART[0], APART[1], APART[2])), new Antenna.Branch(AntennaMatch.NONE, AM));
            RackModuleStore racks = RackModuleStore.of(helper.getLevel());
            RackModuleStore back = RackModuleStore.load(racks.save(new CompoundTag(), registries), registries);
            check(helper, back.feedOf(foot).equals(racks.feedOf(foot)) && back.feedOf(foot).branches().equals(expected),
                    "the cables come back: " + back.feedOf(foot));
            AntennaStore loaded = AntennaStore.load(AntennaStore.of(helper.getLevel())
                    .save(new CompoundTag(), registries), registries);
            check(helper, loaded.branchesAt(foot).equals(expected), "and so do the branches: " + loaded.branchesAt(foot));
            loaded.checkAgain(foot.getX() >> 4, foot.getZ() >> 4,
                    at -> new AntennaStore.Standing(3, dev.openchannel.signal.Feeder.THIN));
            check(helper, antenna(helper, loaded).branches().equals(expected) && antenna(helper, loaded).mastBlocks() == 3,
                    "a chunk that loads doesn't wipe them");
            loaded.forget(foot);
            check(helper, loaded.branchesAt(foot).isEmpty(), "a broken tower takes them along");

            TowerReading told = shown(helper);
            check(helper, told.branchCombined().equals(List.of(3, 0)), "and players are told");
            helper.succeed();
        });
    }
}
