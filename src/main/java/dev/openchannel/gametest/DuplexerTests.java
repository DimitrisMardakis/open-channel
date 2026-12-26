package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.rack.modules.AntennaTunerModule;
import dev.openchannel.rack.modules.Diplexer;
import dev.openchannel.rack.modules.Duplexer;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.Receiver;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AntennaMatching;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.FrequencySplit;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.TowerClash;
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
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;
import static dev.openchannel.gametest.RebroadcastTests.CABINET;
import static dev.openchannel.gametest.RebroadcastTests.HEAR;
import static dev.openchannel.gametest.RebroadcastTests.LOWER;
import static dev.openchannel.gametest.RebroadcastTests.MODEL;
import static dev.openchannel.gametest.RebroadcastTests.NEAR_FOOT;
import static dev.openchannel.gametest.RebroadcastTests.NEAR_LINE;
import static dev.openchannel.gametest.RebroadcastTests.SEND;
import static dev.openchannel.gametest.RebroadcastTests.TOP;
import static dev.openchannel.gametest.RebroadcastTests.UPPER;
import static dev.openchannel.gametest.RebroadcastTests.cable;
import static dev.openchannel.gametest.RebroadcastTests.port;
import static dev.openchannel.gametest.RebroadcastTests.rack;
import static dev.openchannel.gametest.RebroadcastTests.repeats;
import static dev.openchannel.gametest.RebroadcastTests.roleOf;
import static dev.openchannel.gametest.RebroadcastTests.translatorsHere;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DuplexerTests {
    private static final BlockPos SPARE = TOP.above();

    private DuplexerTests() {}

    private static RackBlockEntity station(GameTestHelper helper) {
        RebroadcastTests.tower(helper, NEAR_FOOT);
        Checks.mainframe(helper, CABINET);
        RackBlockEntity radios = rack(helper, LOWER);
        radios.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        radios.insert(2, new ItemStack(ModItems.RECEIVER.get()));
        rack(helper, UPPER).insert(0, new ItemStack(ModItems.DUPLEXER.get()));
        RebroadcastTests.nearLine(helper);
        return radios;
    }

    private static Cabling.ModulePort duplexer(GameTestHelper helper, String jack) {
        return port(helper, UPPER, 0, Duplexer.behaviour(), jack);
    }

    private static Cabling.ModulePort landlineRack(GameTestHelper helper) {
        return port(helper, NEAR_LINE, 0, LandlineRack.behaviour(), "RF");
    }

    private static Cabling.ModulePort transmitter(GameTestHelper helper, String jack) {
        return port(helper, LOWER, 0, Transmitter.behaviour(), jack);
    }

    private static Cabling.ModulePort receiver(GameTestHelper helper, String jack) {
        return port(helper, LOWER, 2, Receiver.behaviour(), jack);
    }

    private static Cabling.ModulePort tuner(GameTestHelper helper, int bay, String jack) {
        return port(helper, TOP, bay, AntennaTunerModule.behaviour(), jack);
    }

    private static void radios(GameTestHelper helper, RackBlockEntity radios, Frequency send, Frequency hear) {
        ModuleRadio.stateOf(radios, 0).setFrequency(send);
        ModuleRadio.stateOf(radios, 2).setFrequency(hear);
        cable(helper, transmitter(helper, "RF"), duplexer(helper, "TX"), "transmitter into TX");
        cable(helper, duplexer(helper, "RX"), receiver(helper, "RF"), "RX to the receiver");
        cable(helper, receiver(helper, "Audio"), transmitter(helper, "Audio"), "receiver into the transmitter");
    }

    private static void refuses(GameTestHelper helper, Cabling.Plug a, Cabling.Plug b, Cabling.Result why, String what) {
        Cabling.Result one = Cabling.connect(helper.getLevel(), a, b), other = Cabling.connect(helper.getLevel(), b, a);
        check(helper, one == why && other == why, what + ": " + one + ", " + other);
    }

    private static Antenna antenna(GameTestHelper helper) {
        AntennaStore store = AntennaStore.of(helper.getLevel());
        UUID id = store.idAt(helper.absolutePos(NEAR_FOOT));
        return store.antennas(helper.getLevel()).stream().filter(one -> one.id().equals(id)).findFirst().orElseThrow();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void eachDuplexerJackTakesOnlyWhatItShould(GameTestHelper helper) {
        station(helper);
        rack(helper, TOP).insert(0, new ItemStack(ModItems.WIDE_MATCH.get()));
        rack(helper, SPARE).insert(0, new ItemStack(ModItems.DIPLEXER.get()));
        BlockPos secondAt = SPARE.above();
        rack(helper, secondAt).insert(0, new ItemStack(ModItems.DUPLEXER.get()));
        helper.runAfterDelay(10, () -> {
            Cabling.Result sides = Cabling.Result.DUPLEXER_SIDES, two = Cabling.Result.TWO_DIPLEXERS;
            ModuleBehaviour diplexer = Diplexer.behaviour();
            refuses(helper, duplexer(helper, "RX"), transmitter(helper, "RF"), sides, "RX takes no transmitter");
            refuses(helper, duplexer(helper, "TX"), receiver(helper, "RF"), sides, "TX takes no receiver");
            refuses(helper, duplexer(helper, "TX"), receiver(helper, "Audio"), sides, "TX takes no audio");
            refuses(helper, duplexer(helper, "Antenna"), transmitter(helper, "RF"), sides, "Antenna takes no transmitter");
            refuses(helper, duplexer(helper, "Antenna"), receiver(helper, "RF"), sides, "nor a receiver");
            refuses(helper, duplexer(helper, "TX"), landlineRack(helper), sides, "TX doesn't go to the landline rack");
            refuses(helper, duplexer(helper, "RX"), landlineRack(helper), sides, "nor does RX");
            for (String jack : List.of("TX", "RX")) {
                refuses(helper, duplexer(helper, jack), tuner(helper, 0, "Antenna"), sides, jack + " takes no tuner");
                refuses(helper, duplexer(helper, jack), tuner(helper, 0, "Line"), sides, jack + " takes no tuner's Line");
            }
            refuses(helper, duplexer(helper, "Antenna"), tuner(helper, 0, "Antenna"), sides, "a tuner goes Line first");
            refuses(helper, duplexer(helper, "Antenna"), port(helper, SPARE, 0, diplexer, "Common"), two,
                    "a duplexer doesn't go on a diplexer's Common");
            for (String jack : List.of("TX", "RX")) {
                for (String other : List.of("A", "B", "Common")) {
                    refuses(helper, duplexer(helper, jack), port(helper, SPARE, 0, diplexer, other), two,
                            "a diplexer's " + other + " doesn't go into " + jack);
                }
            }
            for (String branch : List.of("A", "B")) {
                cable(helper, duplexer(helper, "Antenna"), port(helper, SPARE, 0, diplexer, branch), "a duplexer on " + branch);
                check(helper, Cabling.unplug(helper.getLevel(), duplexer(helper, "Antenna")) == 1, "and off again");
            }
            refuses(helper, duplexer(helper, "Antenna"), port(helper, secondAt, 0, Duplexer.behaviour(), "TX"), two,
                    "nor on another duplexer");

            cable(helper, tuner(helper, 0, "Antenna"), port(helper, SPARE, 0, diplexer, "A"), "a tuner on a branch");
            refuses(helper, port(helper, SPARE, 0, diplexer, "Common"), tuner(helper, 0, "Line"), two,
                    "a diplexer doesn't go behind its own branch tuner");
            cable(helper, duplexer(helper, "Antenna"), tuner(helper, 0, "Line"), "a duplexer behind a branch tuner");
            check(helper, Cabling.unplug(helper.getLevel(), tuner(helper, 0, "Antenna")) == 1, "the tuner comes off");
            cable(helper, tuner(helper, 0, "Antenna"), port(helper, SPARE, 0, diplexer, "A"), "and on, duplexer first");
            check(helper, Cabling.unplug(helper.getLevel(), tuner(helper, 0, "Antenna")) == 1, "off once more");
            cable(helper, tuner(helper, 0, "Antenna"), landlineRack(helper), "or to the landline rack");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void oneTowerRepeatsThroughADuplexer(GameTestHelper helper) {
        RackBlockEntity radios = station(helper);
        helper.runAfterDelay(10, () -> {
            BlockPos foot = helper.absolutePos(NEAR_FOOT);
            RackModuleStore store = RackModuleStore.of(helper.getLevel());
            AntennaStore antennas = AntennaStore.of(helper.getLevel());
            double before = antenna(helper).gainDb();
            radios(helper, radios, SEND, HEAR);
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.NOTHING,
                    "with no cable to the tower it does nothing: " + roleOf(helper, NEAR_FOOT));
            check(helper, !repeats(helper), "and nothing is repeated");
            cable(helper, duplexer(helper, "Antenna"), landlineRack(helper), "duplexer to the landline rack");

            RackModuleStore.Feed feed = store.feedOf(foot);
            check(helper, feed != null && feed.duplexed() && !feed.diplexed() && feed.bands().equals(List.of(SEND, HEAR)),
                    "the tower is duplexed, the transmitter's frequency first: " + feed);
            check(helper, ((AntennaBaseBlockEntity) helper.getBlockEntity(NEAR_FOOT)).duplexed()
                    && antenna(helper).duplexed(), "and the base and the network know it");
            check(helper, Math.abs(before - antenna(helper).gainDb() - 1.5) < 1e-9, "it costs 1.5 dB");
            Transmitter.Route route = store.routeOf(new ModuleNode.Id(helper.absolutePos(LOWER), 0));
            check(helper, route.status() == Transmitter.Status.ON_AIR && foot.equals(route.base()),
                    "the transmitter reaches the tower");
            UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(CABINET));
            check(helper, foot.equals(store.listeningBase(site, new ModuleNode.Id(helper.absolutePos(LOWER), 2))),
                    "and the receiver listens to it");
            List<SiteCircuits.Translator> translators = translatorsHere(helper);
            check(helper, translators.size() == 1 && translators.getFirst().hears().equals(HEAR)
                    && translators.getFirst().sends().equals(SEND)
                    && translators.getFirst().listensOn().equals(translators.getFirst().sendsFrom()),
                    "one repeater on one tower: " + translators);
            check(helper, repeats(helper), "a voice on one frequency comes out on the other");

            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.BOTH, "the tower does both");
            ModuleRadio.stateOf(radios, 0).setOn(false);
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.RECEIVES && !repeats(helper),
                    "with the transmitter off it only listens");
            ModuleRadio.stateOf(radios, 2).setOn(false);
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.NOTHING, "with both off it does nothing");
            ModuleRadio.stateOf(radios, 0).setOn(true);
            check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.TRANSMITS, "with only the transmitter it sends");
            ModuleRadio.stateOf(radios, 2).setOn(true);
            Frequency moved = Frequency.ofHundredths(9500);
            ModuleRadio.stateOf(radios, 2).setFrequency(moved);
            check(helper, antennas.bandsAt(foot).equals(List.of(SEND, moved)), "retuning the receiver moves its band");

            check(helper, Cabling.unplug(helper.getLevel(), duplexer(helper, "Antenna")) == 1, "unplugged");
            check(helper, !antenna(helper).duplexed() && antennas.bandsAt(foot).isEmpty()
                    && roleOf(helper, NEAR_FOOT) == AntennaRole.NOTHING && Math.abs(before - antenna(helper).gainDb()) < 1e-9,
                    "the tower is as it was");
            helper.succeed();
        });
    }

    private static boolean carriesOn(Relay relay, Vec3 from, Vec3 to, Frequency frequency) {
        UUID talker = UUID.randomUUID(), listener = UUID.randomUUID();
        List<RadioNetwork.RadioDevice> radios = List.of(
                new RadioNetwork.RadioDevice(UUID.randomUUID(), talker, Level.OVERWORLD, from, frequency, true, true),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), listener, Level.OVERWORLD, to, frequency, true, true));
        return RadioNetwork.Snapshot.of(radios, List.of(), MODEL).withRelays(Map.of(Level.OVERWORLD, relay))
                .linksOf(talker).stream().anyMatch(link -> listener.equals(link.receiver().holder()));
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aDuplexedTowerDoesNotRepeatOnTheSameFrequency(GameTestHelper helper) {
        RackBlockEntity radios = station(helper);
        helper.runAfterDelay(10, () -> {
            radios(helper, radios, SEND, HEAR);
            cable(helper, duplexer(helper, "Antenna"), landlineRack(helper), "duplexer to the landline rack");
            Antenna tower = antenna(helper);
            Vec3 west = tower.controller().add(-180, 0, 0), east = tower.controller().add(180, 0, 0);
            Relay alone = new Relay(List.of(tower.standingAlone()), Level.OVERWORLD, MODEL, PathLosses.NONE,
                    Relay.Settings.DEFAULTS);
            Relay racked = new Relay(List.of(tower), Level.OVERWORLD, MODEL, PathLosses.NONE, Relay.Settings.DEFAULTS)
                    .withCircuits(RackModuleStore.of(helper.getLevel()).circuits());
            for (Frequency frequency : List.of(HEAR, SEND)) {
                check(helper, carriesOn(alone, west, east, frequency),
                        "off its landline rack this tower would pass " + frequency + " on");
                check(helper, !carriesOn(racked, west, east, frequency), "on it, it doesn't: " + frequency);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aTunerOnADuplexerFollowsTheTransmitter(GameTestHelper helper) {
        RackBlockEntity radios = station(helper);
        RackBlockEntity tuners = rack(helper, TOP);
        tuners.insert(0, new ItemStack(ModItems.WIDE_MATCH.get()));
        tuners.insert(2, new ItemStack(ModItems.HIGH_Q_MATCH.get()));
        rack(helper, SPARE).insert(0, new ItemStack(ModItems.AUTO_TUNE_MOTOR.get()));
        helper.runAfterDelay(10, () -> {
            Frequency send = Frequency.ofHundredths(100), hear = Frequency.ofHundredths(106);
            radios(helper, radios, send, hear);
            Cabling.ModulePort[][] each = {
                    {tuner(helper, 0, "Line"), tuner(helper, 0, "Antenna")},
                    {tuner(helper, 2, "Line"), tuner(helper, 2, "Antenna")},
                    {port(helper, SPARE, 0, AntennaTunerModule.behaviour(), "Line"),
                            port(helper, SPARE, 0, AntennaTunerModule.behaviour(), "Antenna")}};
            AntennaMatch[] matches = {AntennaMatch.WIDE, AntennaMatch.HIGH_Q, AntennaMatch.AUTO};
            for (int i = 0; i < each.length; i++) {
                cable(helper, duplexer(helper, "Antenna"), each[i][0], "duplexer to the tuner");
                cable(helper, each[i][1], landlineRack(helper), "tuner to the landline rack");
                if (matches[i].holdsItsTuning()) Checks.tune(helper, TOP, 2 * i);
                Antenna tower = antenna(helper);
                check(helper, tower.duplexed() && tower.match() == matches[i] && send.equals(tower.tuned()),
                        matches[i] + " is tuned to the transmitter: " + tower.tuned());
                check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.BOTH, "both radios get through it");
                check(helper, tower.passes(send), "the transmitter's frequency passes");
                check(helper, tower.passes(hear) == (matches[i] != AntennaMatch.HIGH_Q),
                        "only High-Q refuses a receiver 6% away: " + matches[i]);
                if (matches[i] == AntennaMatch.AUTO) {
                    check(helper, tower.matchLossDb(hear) == AntennaMatching.AUTO_CALIBRATION_LOSS_DB,
                            "the receiver pays for being off the motor's tune");
                }
                check(helper, Cabling.unplug(helper.getLevel(), each[i][0]) == 1
                        && Cabling.unplug(helper.getLevel(), each[i][1]) == 1, "the tuner comes off");
            }
            helper.succeed();
        });
    }

    private static final Frequency FM_BASE = Frequency.ofHundredths(9830);

    private static void splits(GameTestHelper helper, int a, int b, boolean diplexer, boolean duplexer) {
        Frequency one = Frequency.ofHundredths(a), other = Frequency.ofHundredths(b);
        for (Frequency[] pair : new Frequency[][]{{one, other}, {other, one}}) {
            check(helper, FrequencySplit.fitsDiplexer(pair[0], pair[1]) == diplexer
                    && FrequencySplit.fitsDuplexer(pair[0], pair[1]) == duplexer,
                    pair[0] + " and " + pair[1] + ": diplexer " + diplexer + ", duplexer " + duplexer);
        }
    }

    @GameTest(template = "empty")
    public static void everyPairOfFrequenciesHasAtMostOneModule(GameTestHelper helper) {
        splits(helper, 60, 150, true, false);
        splits(helper, 100, 9830, true, false);
        splits(helper, 60, 120, true, false);
        splits(helper, 60, 119, false, true);
        splits(helper, 9830, 10110, false, true);
        splits(helper, 9830, 9890, false, true);
        splits(helper, 9830, 9889, false, false);
        splits(helper, 100, 103, false, true);
        splits(helper, 100, 102, false, false);
        splits(helper, 12000, 12008, false, true);
        splits(helper, 12000, 12007, false, false);
        splits(helper, 15600, 15608, false, true);
        splits(helper, 15600, 15607, false, false);
        splits(helper, 0, 0, false, false);
        splits(helper, 1, 2, false, false);
        for (int low = 0; low <= 170; low++) {
            for (int high = low; high <= 170; high++) {
                Frequency a = Frequency.ofHundredths(low), b = Frequency.ofHundredths(high);
                boolean diplexer = FrequencySplit.fitsDiplexer(a, b), duplexer = FrequencySplit.fitsDuplexer(a, b);
                check(helper, !(diplexer && duplexer), a + " and " + b + " fit both modules");
                check(helper, (diplexer || duplexer) == FrequencySplit.channelsApart(a, b),
                        a + " and " + b + " fit one whenever they are far enough apart");
            }
        }
        helper.succeed();
    }

    private static TowerClash clash(GameTestHelper helper) {
        return RackModuleStore.of(helper.getLevel()).clashes()
                .getOrDefault(helper.absolutePos(NEAR_FOOT), TowerClash.NONE);
    }

    private static TowerClash shown(GameTestHelper helper) {
        return Checks.reading(helper, NEAR_LINE).clash();
    }

    private static void works(GameTestHelper helper, String what) {
        check(helper, clash(helper) == TowerClash.NONE && shown(helper) == TowerClash.NONE
                && roleOf(helper, NEAR_FOOT) == AntennaRole.BOTH && translatorsHere(helper).size() == 1,
                what + " works: " + clash(helper) + ", " + roleOf(helper, NEAR_FOOT));
    }

    private static void deaf(GameTestHelper helper, TowerClash why, String what) {
        check(helper, clash(helper) == why && shown(helper) == why, what + " says why: " + clash(helper));
        check(helper, roleOf(helper, NEAR_FOOT) == AntennaRole.TRANSMITS && translatorsHere(helper).isEmpty(),
                what + " leaves the receiver deaf and the transmitter on air: " + roleOf(helper, NEAR_FOOT));
        check(helper, RackModuleStore.of(helper.getLevel()).routeOf(new ModuleNode.Id(helper.absolutePos(LOWER), 0))
                .status() == Transmitter.Status.ON_AIR, what + " doesn't touch the transmitter");
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aDuplexerNeedsTwoCloseFrequenciesButNotTooClose(GameTestHelper helper) {
        RackBlockEntity radios = station(helper);
        helper.runAfterDelay(10, () -> {
            radios(helper, radios, SEND, HEAR);
            cable(helper, duplexer(helper, "Antenna"), landlineRack(helper), "duplexer to the landline rack");
            var send = ModuleRadio.stateOf(radios, 0);
            var hear = ModuleRadio.stateOf(radios, 2);
            works(helper, "98.35 and 101.10");
            check(helper, repeats(helper), "and a voice comes out on the other side");

            hear.setFrequency(Frequency.ofHundredths(SEND.hundredths() - 59));
            deaf(helper, TowerClash.TOO_CLOSE, "590 kHz apart on FM");
            send.setOn(false);
            check(helper, clash(helper) == TowerClash.NONE && roleOf(helper, NEAR_FOOT) == AntennaRole.RECEIVES,
                    "with the transmitter off the receiver hears again");
            send.setOn(true);
            deaf(helper, TowerClash.TOO_CLOSE, "the transmitter on again");
            hear.setOn(false);
            check(helper, clash(helper) == TowerClash.NONE, "nothing to warn about with the receiver off");
            hear.setOn(true);
            hear.setFrequency(Frequency.ofHundredths(SEND.hundredths() - 60));
            works(helper, "600 kHz apart");

            send.setFrequency(Frequency.ofHundredths(60));
            hear.setFrequency(Frequency.ofHundredths(119));
            works(helper, "just under twice");
            hear.setFrequency(Frequency.ofHundredths(120));
            deaf(helper, TowerClash.NEEDS_DIPLEXER, "twice as high");
            hear.setFrequency(HEAR);
            deaf(helper, TowerClash.NEEDS_DIPLEXER, "AM and FM on a duplexer");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aDiplexerNeedsTwoFrequenciesFarApart(GameTestHelper helper) {
        RebroadcastTests.tower(helper, NEAR_FOOT);
        Checks.mainframe(helper, CABINET);
        RackBlockEntity radios = rack(helper, LOWER), tuners = rack(helper, TOP);
        radios.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        radios.insert(2, new ItemStack(ModItems.RECEIVER.get()));
        rack(helper, UPPER).insert(0, new ItemStack(ModItems.DIPLEXER.get()));
        tuners.insert(0, new ItemStack(ModItems.WIDE_MATCH.get()));
        RebroadcastTests.nearLine(helper);
        helper.runAfterDelay(10, () -> {
            ModuleBehaviour diplexer = Diplexer.behaviour();
            Cabling.ModulePort a = port(helper, UPPER, 0, diplexer, "A"), b = port(helper, UPPER, 0, diplexer, "B");
            var send = ModuleRadio.stateOf(radios, 0);
            var hear = ModuleRadio.stateOf(radios, 2);
            send.setFrequency(Frequency.ofHundredths(60));
            hear.setFrequency(Frequency.ofHundredths(120));
            cable(helper, port(helper, UPPER, 0, diplexer, "Common"), landlineRack(helper), "to the landline rack");
            cable(helper, receiver(helper, "Audio"), transmitter(helper, "Audio"), "receiver into the transmitter");
            for (boolean transmitterFirst : new boolean[]{true, false}) {
                cable(helper, transmitter(helper, "RF"), transmitterFirst ? a : b, "transmitter on a branch");
                cable(helper, receiver(helper, "RF"), transmitterFirst ? b : a, "receiver on the other");
                hear.setFrequency(Frequency.ofHundredths(120));
                works(helper, "twice as high");
                hear.setFrequency(Frequency.ofHundredths(119));
                deaf(helper, TowerClash.NEEDS_DUPLEXER, "just under twice");
                hear.setFrequency(Frequency.ofHundredths(62));
                deaf(helper, TowerClash.TOO_CLOSE, "20 kHz apart on AM");
                hear.setFrequency(HEAR);
                works(helper, "AM and FM");
                check(helper, Cabling.unplug(helper.getLevel(), a) == 1 && Cabling.unplug(helper.getLevel(), b) == 1,
                        "both branches come off");
            }
            cable(helper, tuner(helper, 0, "Antenna"), a, "a tuner on branch A");
            cable(helper, transmitter(helper, "RF"), tuner(helper, 0, "Line"), "the transmitter behind it");
            cable(helper, receiver(helper, "RF"), b, "the receiver on branch B");
            Checks.tune(helper, TOP, 0);
            works(helper, "a transmitter behind its own tuner");
            hear.setFrequency(Frequency.ofHundredths(100));
            deaf(helper, TowerClash.NEEDS_DUPLEXER, "too close behind a tuner");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void twoCloseTransmittersOnADiplexerLeaveBranchBOffAir(GameTestHelper helper) {
        RebroadcastTests.tower(helper, NEAR_FOOT);
        Checks.mainframe(helper, CABINET);
        RackBlockEntity radios = rack(helper, LOWER);
        radios.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        radios.insert(2, new ItemStack(ModItems.TRANSMITTER.get()));
        rack(helper, UPPER).insert(0, new ItemStack(ModItems.DIPLEXER.get()));
        RebroadcastTests.nearLine(helper);
        helper.runAfterDelay(10, () -> {
            ModuleBehaviour diplexer = Diplexer.behaviour();
            RackModuleStore store = RackModuleStore.of(helper.getLevel());
            ModuleNode.Id first = new ModuleNode.Id(helper.absolutePos(LOWER), 0);
            ModuleNode.Id second = new ModuleNode.Id(helper.absolutePos(LOWER), 2);
            ModuleRadio.stateOf(radios, 0).setFrequency(SEND);
            ModuleRadio.stateOf(radios, 2).setFrequency(FM_BASE);
            cable(helper, port(helper, UPPER, 0, diplexer, "Common"), landlineRack(helper), "to the landline rack");
            cable(helper, transmitter(helper, "RF"), port(helper, UPPER, 0, diplexer, "A"), "one on branch A");
            cable(helper, port(helper, LOWER, 2, Transmitter.behaviour(), "RF"), port(helper, UPPER, 0, diplexer, "B"),
                    "one on branch B");
            check(helper, store.routeOf(first).status() == Transmitter.Status.ON_AIR
                    && store.routeOf(second).status() == Transmitter.Status.TOO_CLOSE,
                    "only branch A is on air: " + store.routeOf(second).status());
            check(helper, clash(helper) == TowerClash.TWO_TRANSMITTERS && shown(helper) == TowerClash.TWO_TRANSMITTERS
                    && roleOf(helper, NEAR_FOOT) == AntennaRole.TRANSMITS, "and the landline rack says why");
            ModuleRadio.stateOf(radios, 0).setOn(false);
            check(helper, store.routeOf(second).status() == Transmitter.Status.ON_AIR
                    && clash(helper) == TowerClash.NONE, "with branch A off, branch B is on air");
            ModuleRadio.stateOf(radios, 0).setOn(true);
            ModuleRadio.stateOf(radios, 0).setFrequency(Frequency.ofHundredths(100));
            check(helper, store.routeOf(first).status() == Transmitter.Status.ON_AIR
                    && store.routeOf(second).status() == Transmitter.Status.ON_AIR && clash(helper) == TowerClash.NONE,
                    "an AM and an FM transmitter share the tower");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aDuplexerSurvivesASave(GameTestHelper helper) {
        RackBlockEntity radios = station(helper);
        helper.runAfterDelay(10, () -> {
            radios(helper, radios, SEND, HEAR);
            cable(helper, duplexer(helper, "Antenna"), landlineRack(helper), "duplexer to the landline rack");
            BlockPos foot = helper.absolutePos(NEAR_FOOT);
            var registries = helper.getLevel().registryAccess();
            RackModuleStore racks = RackModuleStore.of(helper.getLevel());
            RackModuleStore loadedRacks = RackModuleStore.load(racks.save(new CompoundTag(), registries), registries);
            check(helper, racks.feedOf(foot).equals(loadedRacks.feedOf(foot)),
                    "the cables come back: " + loadedRacks.feedOf(foot));
            AntennaStore loaded = AntennaStore.load(AntennaStore.of(helper.getLevel())
                    .save(new CompoundTag(), registries), registries);
            UUID id = loaded.idAt(foot);
            check(helper, loaded.bandsAt(foot).equals(List.of(SEND, HEAR)) && loaded.antennas(helper.getLevel()).stream()
                    .anyMatch(one -> one.id().equals(id) && one.duplexed()), "and so does the tower");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void noDuplexedAmTowerIsClearAcrossTheWorld(GameTestHelper helper) {
        SignalModel signal = SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0, BandPlan.DEFAULT,
                new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM,
                        SignalModel.DEFAULT_NOISE_FIGURE_DB, SignalModel.DEFAULT_SENSITIVITY_DBM));
        Vec3 across = new Vec3(SignalModel.MOST_A_HOP_MAY_REACH, 0, 0);
        for (int hundredths = 53; hundredths <= BandPlan.AM_BROADCAST.maximum().hundredths(); hundredths++) {
            Frequency frequency = Frequency.ofHundredths(hundredths);
            double sends = Double.NEGATIVE_INFINITY, hears = Double.NEGATIVE_INFINITY;
            for (int mast = 1; mast <= AntennaMast.MOST_BLOCKS; mast++) {
                Antenna plain = Checks.fmMast(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, mast, Set.of(frequency),
                        true, Feeder.HARDLINE).withDuplexer();
                for (Antenna one : List.of(plain, plain.withMatch(AntennaMatch.HIGH_Q).tunedTo(frequency))) {
                    double gain = one.gainDb() - one.matchLossDb(frequency);
                    sends = Math.max(sends, gain - signal.mastSizeLossDb(one, frequency));
                    hears = Math.max(hears, gain);
                }
            }
            double spare = signal.marginDb(Vec3.ZERO, across, 0.0, sends + hears + signal.stationPowerDb(frequency),
                    frequency) - signal.clearMarginDb();
            check(helper, spare < 0, "two duplexed towers on " + frequency + " are not clear across the world: " + spare);
        }
        helper.succeed();
    }
}
