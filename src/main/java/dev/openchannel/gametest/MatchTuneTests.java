package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.Gauge;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.modules.AntennaTunerModule;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AntennaMatching;
import dev.openchannel.signal.Feeder;
import dev.openchannel.station.StationView;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import static dev.openchannel.gametest.Checks.port;
import static dev.openchannel.gametest.RebroadcastTests.CABINET;
import static dev.openchannel.gametest.RebroadcastTests.LOWER;
import static dev.openchannel.gametest.RebroadcastTests.NEAR_FOOT;
import static dev.openchannel.gametest.RebroadcastTests.NEAR_LINE;
import static dev.openchannel.gametest.RebroadcastTests.TOP;
import static dev.openchannel.gametest.RebroadcastTests.UPPER;
import static dev.openchannel.gametest.RebroadcastTests.cable;
import static dev.openchannel.gametest.RebroadcastTests.rack;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MatchTuneTests {
    private static final int WIDE = 0, HIGH_Q = 2;
    private static final Frequency AM = Frequency.ofHundredths(100), NEAR = Frequency.ofHundredths(105);

    private MatchTuneTests() {}

    private static void station(GameTestHelper helper) {
        RebroadcastTests.tower(helper, NEAR_FOOT);
        Checks.mainframe(helper, CABINET);
        RackBlockEntity radios = rack(helper, LOWER), matches = rack(helper, TOP);
        radios.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        radios.insert(2, new ItemStack(ModItems.RECEIVER.get()));
        matches.insert(WIDE, new ItemStack(ModItems.WIDE_MATCH.get()));
        matches.insert(HIGH_Q, new ItemStack(ModItems.HIGH_Q_MATCH.get()));
        RebroadcastTests.nearLine(helper);
    }

    private static void join(GameTestHelper helper, int match) {
        cable(helper, port(helper, LOWER, 0, "RF"), port(helper, TOP, match, "Line"), "the transmitter into the match");
        cable(helper, port(helper, TOP, match, "Antenna"), port(helper, NEAR_LINE, 0, "RF"), "the match to the tower");
    }

    private static void part(GameTestHelper helper, int match) {
        for (String jack : List.of("Line", "Antenna")) {
            check(helper, Cabling.unplug(helper.getLevel(), port(helper, TOP, match, jack)) == 1, jack + " comes off");
        }
    }

    private static void send(GameTestHelper helper, Frequency frequency) {
        ModuleRadio.stateOf((RackBlockEntity) helper.getBlockEntity(LOWER), 0).setFrequency(frequency);
    }

    private static ItemStack match(GameTestHelper helper, int bay) {
        return ((RackBlockEntity) helper.getBlockEntity(TOP)).moduleAt(bay);
    }

    private static double needle(GameTestHelper helper, int bay) {
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(TOP);
        rack.refreshPanels();
        var gauge = ((RackModuleItem) rack.moduleAt(bay).getItem()).behaviour().gauges().getFirst();
        return gauge.fraction(rack.moduleAt(bay), rack.statusOf(bay));
    }

    private static void says(GameTestHelper helper, int bay, String text) {
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(TOP);
        rack.refreshPanels();
        var gauge = ((RackModuleItem) rack.moduleAt(bay).getItem()).behaviour().gauges().getFirst();
        BlockPos at = helper.absolutePos(TOP);
        Direction facing = rack.getBlockState().getValue(RackBlock.FACING);
        for (double side : new double[]{-2.4, 0, 2.4}) {
            var shown = Controls.gaugeAt(helper.getLevel(), at, facing,
                    RackFace.point(at, facing, gauge.u() + side, RackBays.PIXELS * bay + gauge.v(), 0));
            check(helper, shown != null && shown.getString().equals("Mismatch: " + text),
                    "the meter says '" + text + "': " + (shown == null ? "nothing" : shown.getString()));
        }
        check(helper, Controls.gaugeAt(helper.getLevel(), at, facing, RackFace.point(at, facing, gauge.u(),
                RackBays.PIXELS * bay + 5.2, 0)) == null, "the button is not the meter");
    }

    private static Antenna antenna(GameTestHelper helper, AntennaStore store) {
        UUID id = store.idAt(helper.absolutePos(NEAR_FOOT));
        return store.antennas(helper.getLevel()).stream().filter(one -> one.id().equals(id)).findFirst().orElseThrow();
    }

    private static Antenna antenna(GameTestHelper helper) {
        return antenna(helper, AntennaStore.of(helper.getLevel()));
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aMatchStaysWhereItWasTunedUntilTuneIsPressed(GameTestHelper helper) {
        station(helper);
        helper.runAfterDelay(10, () -> {
            BlockPos foot = helper.absolutePos(NEAR_FOOT);
            for (int bay : new int[]{WIDE, HIGH_Q}) {
                boolean wide = bay == WIDE;
                String kind = wide ? "Wide" : "High-Q";
                send(helper, AM);
                says(helper, bay, "no AM radio on Line");
                join(helper, bay);
                check(helper, antenna(helper).match() == (wide ? AntennaMatch.WIDE : AntennaMatch.HIGH_Q)
                        && antenna(helper).tuned() == null && !antenna(helper).passes(AM), kind + " starts untuned");
                check(helper, StationView.offTune(helper.getLevel(), foot, AM), "and the station says so");
                check(helper, needle(helper, bay) == 1.0, "the needle is at the end: " + needle(helper, bay));
                says(helper, bay, "not tuned yet. Press Tune");
                Checks.tune(helper, TOP, bay);
                check(helper, AM.equals(antenna(helper).tuned()) && antenna(helper).passes(AM)
                        && !StationView.offTune(helper.getLevel(), foot, AM), kind + " is on the radio now");
                check(helper, needle(helper, bay) == 0.0, "and the needle at rest: " + needle(helper, bay));
                says(helper, bay, wide ? "0.0%, fine up to 10%" : "0.0%, fine up to 2%");
                send(helper, NEAR);
                check(helper, AM.equals(antenna(helper).tuned()) && antenna(helper).passes(NEAR) == wide,
                        kind + " doesn't follow a retuned radio");
                check(helper, StationView.offTune(helper.getLevel(), foot, NEAR) != wide, "off air only on High-Q");
                check(helper, needle(helper, bay) == 0.5, "the needle shows 5% of 10: " + needle(helper, bay));
                says(helper, bay, wide ? "5.0%, fine up to 10%" : "5.0%, only works up to 2%. Press Tune");
                ModuleRadio.choosePreset((RackBlockEntity) helper.getBlockEntity(LOWER), 0, wide ? 1 : 2);
                send(helper, Frequency.ofHundredths(150));
                check(helper, AM.equals(antenna(helper).tuned()) && !antenna(helper).passes(Frequency.ofHundredths(150))
                        && needle(helper, bay) == 1.0, "a preset doesn't press TUNE");
                says(helper, bay, "10% or more, only works up to " + (wide ? "10%" : "2%") + ". Press Tune");
                Checks.tune(helper, TOP, bay);
                check(helper, antenna(helper).passes(Frequency.ofHundredths(150)) && !antenna(helper).passes(AM)
                        && needle(helper, bay) == 0.0, "TUNE does");
                part(helper, bay);
                check(helper, antenna(helper).match() == AntennaMatch.NONE && antenna(helper).passes(AM), "nothing stays behind");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aTunedMatchIsStillTunedAfterASaveAndLoad(GameTestHelper helper) {
        station(helper);
        helper.runAfterDelay(10, () -> {
            send(helper, AM);
            join(helper, HIGH_Q);
            Checks.tune(helper, TOP, HIGH_Q);
            var registries = helper.getLevel().registryAccess();
            BlockPos foot = helper.absolutePos(NEAR_FOOT);
            RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(TOP);
            RackBlockEntity back = new RackBlockEntity(rack.getBlockPos(), rack.getBlockState());
            back.loadWithComponents(rack.saveWithoutMetadata(registries), registries);
            check(helper, AntennaTunerModule.tuningOf(back.moduleAt(HIGH_Q)).equals(List.of(AM)), "the module keeps it");
            check(helper, AntennaTunerModule.tuningOf(back.moduleAt(WIDE)).isEmpty(), "and the other one stays untuned");
            RackModuleStore racks = RackModuleStore.of(helper.getLevel());
            RackModuleStore loaded = RackModuleStore.load(racks.save(new CompoundTag(), registries), registries);
            check(helper, loaded.feedOf(foot).tuning().equals(List.of(AM)), "so does the site: " + loaded.feedOf(foot));
            AntennaStore towers = AntennaStore.load(AntennaStore.of(helper.getLevel()).save(new CompoundTag(), registries), registries);
            towers.checkAgain(foot.getX() >> 4, foot.getZ() >> 4, at -> new AntennaStore.Standing(3, Feeder.THIN));
            check(helper, AM.equals(antenna(helper, towers).tuned()) && antenna(helper, towers).passes(AM), "and the tower");
            towers.forget(foot);
            check(helper, towers.tuningAt(foot).isEmpty(), "a broken tower takes it along");
            ItemStack taken = rack.removeAt(HIGH_Q);
            check(helper, AntennaTunerModule.tuningOf(taken).equals(List.of(AM)), "a match that moves stays tuned");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void tuneNeedsAnAmRadioBehindLine(GameTestHelper helper) {
        station(helper);
        helper.runAfterDelay(10, () -> {
            send(helper, AM);
            check(helper, !Checks.pressTune(helper, TOP, WIDE) && needle(helper, WIDE) == 0.0, "nothing is plugged in");
            join(helper, WIDE);
            Checks.tune(helper, TOP, WIDE);
            ItemStack before = match(helper, WIDE).copy();
            Checks.tune(helper, TOP, WIDE);
            check(helper, ItemStack.isSameItemSameComponents(before, match(helper, WIDE)), "pressing it again changes nothing");
            send(helper, Frequency.ofHundredths(8_910));
            check(helper, !Checks.pressTune(helper, TOP, WIDE), "FM uses no match");
            check(helper, AntennaTunerModule.tuningOf(match(helper, WIDE)).equals(List.of(AM)) && needle(helper, WIDE) == 0.0,
                    "so it stays where it was");
            part(helper, WIDE);
            cable(helper, port(helper, LOWER, 2, "RF"), port(helper, TOP, WIDE, "Line"), "a receiver instead");
            ModuleRadio.stateOf((RackBlockEntity) helper.getBlockEntity(LOWER), 2).setFrequency(NEAR);
            Checks.tune(helper, TOP, WIDE);
            var tune = ModItems.WIDE_MATCH.get().behaviour().controls().getFirst();
            check(helper, AntennaTunerModule.tuningOf(match(helper, WIDE)).equals(List.of(NEAR)), "it tunes to a receiver too");
            check(helper, Controls.describe(match(helper, WIDE), tune).getString().contains("1050"),
                    "and the button says where: " + Controls.describe(match(helper, WIDE), tune).getString());
            check(helper, ModItems.WIDE_MATCH.get().behaviour().gauges().getFirst().scale() == Gauge.Scale.WIDE
                    && ModItems.HIGH_Q_MATCH.get().behaviour().gauges().getFirst().scale() == Gauge.Scale.NARROW
                    && Math.abs(AntennaMatching.HIGH_Q_BANDWIDTH / AntennaTunerModule.NEEDLE_END - 0.2) < 1.0e-9,
                    "the red part on the High-Q meter starts where the match gives up");
            check(helper, ModItems.AUTO_TUNE_MOTOR.get().behaviour().controls().isEmpty()
                    && ModItems.AUTO_TUNE_MOTOR.get().behaviour().gauges().isEmpty(), "the motor has no panel");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aMatchAfterADiplexerTunesToBothBranches(GameTestHelper helper) {
        station(helper);
        rack(helper, UPPER).insert(0, new ItemStack(ModItems.DIPLEXER.get()));
        helper.runAfterDelay(10, () -> {
            Frequency low = Frequency.ofHundredths(60), high = Frequency.ofHundredths(150);
            send(helper, high);
            ModuleRadio.stateOf((RackBlockEntity) helper.getBlockEntity(LOWER), 2).setFrequency(low);
            cable(helper, port(helper, LOWER, 0, "RF"), port(helper, UPPER, 0, "A"), "the transmitter on A");
            cable(helper, port(helper, LOWER, 2, "RF"), port(helper, UPPER, 0, "B"), "the receiver on B");
            cable(helper, port(helper, UPPER, 0, "Common"), port(helper, TOP, HIGH_Q, "Line"), "both into the match");
            cable(helper, port(helper, TOP, HIGH_Q, "Antenna"), port(helper, NEAR_LINE, 0, "RF"), "and to the tower");
            check(helper, !antenna(helper).passes(low) && !antenna(helper).passes(high), "untuned it lets neither through");
            Checks.tune(helper, TOP, HIGH_Q);
            check(helper, antenna(helper).passes(low) && antenna(helper).passes(high) && !antenna(helper).passes(AM),
                    "one press takes both: " + antenna(helper).tuning());
            send(helper, Frequency.ofHundredths(156));
            check(helper, Math.abs(needle(helper, HIGH_Q) - 0.4) < 1e-9 && antenna(helper).passes(low)
                    && !antenna(helper).passes(Frequency.ofHundredths(156)), "the needle shows the worse one: " + needle(helper, HIGH_Q));
            ModuleNode.Id id = new ModuleNode.Id(helper.absolutePos(TOP), HIGH_Q);
            RackModuleStore store = RackModuleStore.of(helper.getLevel());
            check(helper, store.toTuneTo(id) == store.toTuneTo(id), "with no change it isn't worked out again");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void anUntunedMatchLetsNoAmThroughOnAnyHeight(GameTestHelper helper) {
        Frequency fm = Frequency.ofHundredths(9_830);
        for (AntennaMatch match : new AntennaMatch[]{AntennaMatch.WIDE, AntennaMatch.HIGH_Q}) {
            for (int height : new int[]{4, 29, 50, 94, 200}) {
                Antenna plain = Checks.fmMast(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, height, Set.of(), true);
                Antenna one = plain.withMatch(match);
                Antenna branches = plain.withDiplexer(new Antenna.Branch(match, null, 0, Set.of(AM)),
                        new Antenna.Branch(AntennaMatch.NONE, fm));
                for (int hundredths = 53; hundredths <= 170; hundredths++) {
                    Frequency frequency = Frequency.ofHundredths(hundredths);
                    check(helper, !one.passes(frequency) && one.refusedByTuner(frequency) && one.matchRecoveryDb(frequency) == 0.0,
                            match + " on " + height + " blocks stops " + frequency);
                    check(helper, !branches.passes(frequency) && branches.refusedByTuner(frequency),
                            match + " on a branch stops " + frequency);
                }
                check(helper, one.passes(fm) && branches.passes(fm), "FM doesn't care");
            }
        }
        helper.succeed();
    }
}
