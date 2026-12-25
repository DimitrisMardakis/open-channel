package dev.openchannel.gametest;

import dev.openchannel.signal.PathTrace;
import dev.openchannel.signal.BuildingTrace;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.block.AimedAntennaBlock;
import dev.openchannel.block.AntennaAim;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.LatticeTower;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.signal.BlockLoss;
import net.minecraft.world.level.block.state.BlockState;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.block.PanelAim;
import dev.openchannel.block.PanelBlock;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.PanelPattern;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PanelTests {
    private static final Frequency F = Frequency.ofHundredths(9835);
    private static final SignalModel MODEL = SignalModel.forRange(256, 12);
    private static final BlockPos FOOT = new BlockPos(1, 5, 1);

    private static Antenna mast(double x, int height, Antenna.Panel... panels) {
        return Checks.fmMast(UUID.randomUUID(), Level.OVERWORLD, new Vec3(x, 64, 0), height, Set.of(F), true,
                Feeder.HARDLINE).withPanels(List.of(panels));
    }

    private static Vec3 toward(Antenna antenna, double bearing) {
        double b = Math.toRadians(bearing);
        return antenna.tip().add(1000 * Math.sin(b), 0, -1000 * Math.cos(b));
    }

    private static String round(double db) {
        return String.format(Locale.ROOT, "%.2f", db);
    }

    @GameTest(template = "empty")
    public static void onePanelIsOneDoublingDownItsBeamAndDeafBehind(GameTestHelper helper) {
        Antenna one = mast(0, 24, Antenna.Panel.upright(90, 0));
        double ahead = one.directivityDb(toward(one, 90));
        double aside = one.directivityDb(toward(one, 135));
        double behind = one.directivityDb(toward(one, 270));
        check(helper, Math.abs(ahead - 6.02) < 0.01, "a 90 degree beam is worth 6.02 dB, not " + round(ahead));
        check(helper, Math.abs(aside - 3.02) < 0.01, "45 degrees off it, 3 dB less: " + round(aside));
        check(helper, Math.abs(behind - (6.02 - PanelPattern.FRONT_TO_BACK_DB)) < 0.01,
                "and behind, the front-to-back ratio below that: " + round(behind));
        check(helper, one.directivityDb(one.tip().add(0, 1000, 0)) < -10,
                "a ship straight overhead is far off the beam too");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void fourPanelsRoundAMastAreAnOmniAgain(GameTestHelper helper) {
        Antenna four = mast(0, 24, Antenna.Panel.upright(0, 0), Antenna.Panel.upright(90, 0),
                Antenna.Panel.upright(180, 0), Antenna.Panel.upright(270, 0));
        double worst = 0;
        for (int bearing = 0; bearing < 360; bearing += 5) {
            worst = Math.max(worst, Math.abs(four.directivityDb(toward(four, bearing))));
        }
        check(helper, worst < 0.6, "four panels round a mast are within 0.6 dB of an omni everywhere, not "
                + round(worst));

        Antenna two = mast(0, 24, Antenna.Panel.upright(90, 0), Antenna.Panel.upright(90, 0));
        Antenna one = mast(0, 24, Antenna.Panel.upright(90, 0));
        check(helper, Math.abs(two.directivityDb(toward(two, 90)) - one.directivityDb(toward(one, 90))) < 1e-9,
                "and two panels pointing one way are worth exactly one");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aimingPanelsAtEachOtherReachesPastTheOmni(GameTestHelper helper) {
        double apart = 9000;
        Antenna west = mast(0, 24), east = mast(apart, 24);
        Antenna westAimed = mast(0, 24, Antenna.Panel.upright(90, 0));
        Antenna eastAimed = mast(apart, 24, Antenna.Panel.upright(270, 0));
        Antenna eastAway = mast(apart, 24, Antenna.Panel.upright(90, 0));

        float omni = between(west, east);
        float aimed = between(westAimed, eastAimed);
        float away = between(westAimed, eastAway);
        check(helper, omni == 0f, "two omnis 9 km apart do not hear each other: " + omni);
        check(helper, aimed > 0.5f, "aimed at each other they do, well: " + aimed);
        check(helper, away == 0f, "with one turned away they do not: " + away);

        Relay relay = new Relay(List.of(westAimed, eastAimed), Level.OVERWORLD, MODEL, PathLosses.NONE,
                Relay.Settings.DEFAULTS);
        check(helper, Math.abs(neighbour(relay, westAimed, eastAimed) - neighbour(relay, eastAimed, westAimed)) < 1e-6,
                "and the link is the same both ways");
        helper.succeed();
    }

    private static float between(Antenna a, Antenna b) {
        Relay relay = new Relay(List.of(a, b), Level.OVERWORLD, MODEL, PathLosses.NONE, Relay.Settings.DEFAULTS);
        return neighbour(relay, a, b);
    }

    private static float neighbour(Relay relay, Antenna from, Antenna to) {
        for (Relay.Neighbour one : relay.neighbours(from.id())) {
            if (one.id().equals(to.id())) return one.quality();
        }
        return 0f;
    }

    @GameTest(template = "empty")
    public static void noPanelOnAnyMastOutreachesTheWorld(GameTestHelper helper) {
        double ceiling = MODEL.mostGainPerEndDb();
        double furthest = 0;
        String build = "nothing";
        for (Feeder feeder : Feeder.values()) {
            if (feeder == Feeder.NONE) continue;
            for (int height = 1; height <= AntennaMast.MOST_BLOCKS; height++) {
                Antenna panel = Checks.fmMast(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, height, Set.of(F),
                        true, feeder).withPanels(List.of(Antenna.Panel.upright(0, 0)));
                double reach = panel.fullQualityBlocks(MODEL);
                if (reach > furthest) {
                    furthest = reach;
                    build = height + " blocks on " + feeder;
                }
                check(helper, panel.peakGainDb(MODEL) <= ceiling + 1e-9, "no end is worth more than the ceiling");
            }
        }
        OpenChannel.LOGGER.info("Gain budget with panels: the furthest an aimed hop reaches is {} blocks ({}), "
                + "against a ceiling of {} dB an end", Math.round(furthest), build, round(ceiling));
        check(helper, furthest <= SignalModel.MOST_A_HOP_MAY_REACH * (1 + 1e-9),
                "an aimed pair reaches " + Math.round(furthest) + " blocks (" + build + "), past the world");

        Antenna middling = mast(0, 32, Antenna.Panel.upright(0, 0));
        check(helper, Math.abs(middling.peakGainDb(MODEL) - middling.gainDb() - PanelPattern.boresightDb()) < 1e-9,
                "on a 32-block mast a panel is worth its whole doubling");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theAdviceSaysTheDegreesToSet(GameTestHelper helper) {
        AntennaMast.MountedPanel straightOut = new AntennaMast.MountedPanel(Direction.NORTH, AntennaAim.STRAIGHT, 8);
        PanelAim.Advice right = PanelAim.advise(straightOut, 23, 0);
        check(helper, right.reachable() && !right.linedUp() && right.bearing() == 25 && right.tilt() == 0,
                "the nearest step is what to set: " + right);

        PanelAim.Advice back = PanelAim.advise(new AntennaMast.MountedPanel(Direction.NORTH, new AntennaAim(45, 0), 8), 336, 0);
        check(helper, back.bearing() == 335 && back.turnDegrees() == 70, "left of north too: " + back);

        PanelAim.Advice up = PanelAim.advise(straightOut, 0, 29);
        check(helper, up.tilt() == 30 && up.bearing() == 0, "and it says how far up: " + up);
        check(helper, PanelAim.advise(straightOut, 0, 80).tilt() == 45, "but never further than it tilts");

        PanelAim.Advice south = PanelAim.advise(straightOut, 180, 0);
        check(helper, !south.reachable() && south.betterFace() == Direction.SOUTH,
                "a panel on the north face cannot look south, and says which face could: " + south);

        for (Direction side : Direction.Plane.HORIZONTAL) {
            for (int bearing = 0; bearing < 360; bearing++) {
                PanelAim.Advice one = PanelAim.advise(new AntennaMast.MountedPanel(side, AntennaAim.STRAIGHT, 8), bearing, 12);
                if (!one.reachable()) continue;
                var set = new AntennaMast.MountedPanel(side, new AntennaAim(
                        PanelAim.turn(PanelAim.bearingOf(side), one.bearing()), one.tilt()), 8);
                check(helper, PanelAim.advise(set, bearing, 12).linedUp() && one.errorDegrees() <= 2.5,
                        "once set, it is right: " + bearing + " on " + side + ", " + one);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void eachAimGetsItsOwnPanel(GameTestHelper helper) {
        List<AntennaMast.MountedPanel> hung = List.of(new AntennaMast.MountedPanel(Direction.NORTH, AntennaAim.STRAIGHT, 24),
                new AntennaMast.MountedPanel(Direction.EAST, AntennaAim.STRAIGHT, 24),
                new AntennaMast.MountedPanel(Direction.SOUTH, AntennaAim.STRAIGHT, 23));
        int[] panelOf = PanelAim.assign(hung, List.of(new double[]{90, 0}, new double[]{10, 0},
                new double[]{80, 0}));
        check(helper, panelOf[0] == 1, "east goes to the east panel: " + panelOf[0]);
        check(helper, panelOf[1] == 0, "north to the north panel: " + panelOf[1]);
        check(helper, panelOf[2] == 2, "and a second eastward aim takes the one panel left, not the east one again: "
                + panelOf[2]);
        int[] twice = PanelAim.assign(hung.subList(0, 1), List.of(new double[]{0, 0}, new double[]{0, 0}));
        check(helper, twice[0] == 0 && twice[1] == -1, "one panel cannot serve two aims");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aShipThatTurnsTurnsItsPanels(GameTestHelper helper) {
        Vec3 up = new Vec3(0, 1, 0);
        Antenna.Panel moored = Antenna.Panel.of(new Vec3(0, 0, -1), up, 0, 0);
        Antenna.Panel turned = Antenna.Panel.of(new Vec3(1, 0, 0), up, 0, 0);
        check(helper, moored.boresight().distanceTo(new Vec3(0, 0, -1)) < 1e-9, "moored, a north panel looks north");
        check(helper, turned.boresight().distanceTo(new Vec3(1, 0, 0)) < 1e-9,
                "turned a quarter, the same panel looks east: " + turned.boresight());

        Antenna before = mast(0, 24, moored), after = before.withPanels(List.of(turned));
        check(helper, !Relay.stillDescribes(List.of(before), List.of(after), Relay.Settings.DEFAULTS),
                "and a relay built before the turn is built again, though nothing moved");
        check(helper, Relay.stillDescribes(List.of(before), List.of(before), Relay.Settings.DEFAULTS),
                "while one that did not turn is kept");
        Antenna nudged = before.withPanels(List.of(Antenna.Panel.of(new Vec3(0, 0, -1), up, 1, 0)));
        check(helper, !Relay.stillDescribes(List.of(before), List.of(nudged), Relay.Settings.DEFAULTS),
                "and one degree on the slider is enough");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void panelsAreSavedWithTheMast(GameTestHelper helper) {
        AntennaStore store = new AntennaStore();
        List<AntennaMast.MountedPanel> hung = List.of(new AntennaMast.MountedPanel(Direction.EAST, new AntennaAim(-45, 22.5), 24),
                new AntennaMast.MountedPanel(Direction.WEST, new AntennaAim(37, -13), 23));
        BlockPos at = new BlockPos(100, 64, 100);
        store.remember(at, "Ridge", null, 24, Feeder.HARDLINE, null, false, hung);
        AntennaStore back = AntennaStore.load(store.save(new CompoundTag(), null), null);
        CompoundTag again = back.save(new CompoundTag(), null);
        check(helper, again.equals(store.save(new CompoundTag(), null)), "the panels survive a save");
        for (AntennaMast.MountedPanel one : hung) {
            check(helper, AntennaMast.MountedPanel.unpacked(one.packed()).equals(one), "and pack exactly: " + one);
        }
        CompoundTag older = store.save(new CompoundTag(), null);
        int east = Direction.EAST.get2DDataValue() | 3 << 5 | 24 << 8, west = Direction.WEST.get2DDataValue() | 4 << 2 | 2 << 5 | 23 << 8;
        check(helper, makeOld(older, new int[]{east, west}), "there is a tower to make old");
        check(helper, AntennaStore.load(older, null).panelsAt(at).equals(List.of(
                new AntennaMast.MountedPanel(Direction.EAST, new AntennaAim(-45, 22.5), 24),
                new AntennaMast.MountedPanel(Direction.WEST, new AntennaAim(45, 0), 23))), "an old save keeps its directions");
        helper.succeed();
    }

    private static boolean makeOld(CompoundTag saved, int[] panels) {
        if (saved.contains("aimed_panels")) {
            saved.remove("aimed_panels");
            saved.putIntArray("panels", panels);
            return true;
        }
        boolean found = false;
        for (String key : saved.getAllKeys()) {
            if (saved.get(key) instanceof CompoundTag inside) found |= makeOld(inside, panels);
            if (saved.get(key) instanceof net.minecraft.nbt.ListTag list) {
                for (var one : list) if (one instanceof CompoundTag inside) found |= makeOld(inside, panels);
            }
        }
        return found;
    }

    private static SignalModel physical() {
        return SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0, BandPlan.DEFAULT,
                new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM,
                        SignalModel.DEFAULT_NOISE_FIGURE_DB, SignalModel.DEFAULT_SENSITIVITY_DBM));
    }

    private static Antenna bare(int height, Feeder feeder) {
        return Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, height, Set.of(), true, feeder);
    }

    @GameTest(template = "empty")
    public static void aPanelStandsInForTheDipoleAndOnlyOnFm(GameTestHelper helper) {
        SignalModel signal = physical();
        Antenna none = bare(16, Feeder.HARDLINE), dipole = none.withFmDipole();
        Antenna panel = none.withPanels(List.of(Antenna.Panel.upright(90, 0)));
        Antenna both = dipole.withPanels(panel.panels());
        Antenna four = none.withPanels(List.of(Antenna.Panel.upright(0, 0), Antenna.Panel.upright(90, 0),
                Antenna.Panel.upright(180, 0), Antenna.Panel.upright(270, 0)));
        check(helper, !none.passes(F) && dipole.passes(F) && panel.passes(F), "a panel carries FM without a dipole");
        double ahead = panel.gainDb(toward(panel, 90), signal, F) - dipole.gainDb(toward(dipole, 90), signal, F);
        double behind = panel.gainDb(toward(panel, 270), signal, F) - dipole.gainDb(toward(dipole, 270), signal, F);
        check(helper, Math.abs(ahead - 6.02) < 0.01, "ahead it is 6 dB better than a dipole: " + round(ahead));
        check(helper, behind < -18, "and behind far worse: " + round(behind));
        for (int bearing = 0; bearing < 360; bearing += 5) {
            Vec3 way = toward(four, bearing);
            check(helper, both.gainDb(way, signal, F) == panel.gainDb(way, signal, F),
                    "with both, the panels do the work at " + bearing);
            double off = four.gainDb(way, signal, F) - dipole.gainDb(way, signal, F);
            check(helper, Math.abs(off) < 0.6, "four panels are like one dipole at " + bearing + ": " + round(off));
            for (int other : new int[]{53, 100, 170, 8_799, 10_801, 12_150, 15_680}) {
                Frequency away = Frequency.ofHundredths(other);
                check(helper, panel.passes(away) && panel.gainDb(way, signal, away) == none.gainDb(way, signal, away),
                        "a panel changes nothing on " + away);
            }
        }
        helper.succeed();
    }

    private static float onAir(Antenna tower, Frequency frequency, double bearing, double blocks) {
        SignalModel signal = physical();
        Antenna sender = tower.cabledTo(UUID.randomUUID(), Feeder.NONE, 0).withRole(AntennaRole.TRANSMITS);
        Relay relay = new Relay(List.of(sender), Level.OVERWORLD, signal, PathLosses.NONE, Relay.Settings.DEFAULTS);
        double b = Math.toRadians(bearing);
        Vec3 listener = tower.tip().add(blocks * Math.sin(b), 0, -blocks * Math.cos(b));
        return relay.bestTo(relay.reachFromAntennasWithPath(Set.of(sender.id()), frequency, 0).quality(), listener,
                frequency);
    }

    @GameTest(template = "empty")
    public static void aPanelIsHeardAheadAndNotBehindButOnlyOnFm(GameTestHelper helper) {
        Antenna dipole = bare(16, Feeder.HARDLINE).withFmDipole();
        Antenna panel = bare(16, Feeder.HARDLINE).withPanels(List.of(Antenna.Panel.upright(90, 0)));
        double edge = 100;
        while (onAir(dipole, F, 90, edge) > 0f && edge < 100_000) edge += 50;
        check(helper, onAir(panel, F, 90, edge * 1.5) > 0f, "ahead, a panel is heard past where a dipole stops: " + edge);
        check(helper, onAir(panel, F, 270, edge / 2) == 0f && onAir(dipole, F, 270, edge / 2) > 0f,
                "behind, it is not heard where a dipole still is");
        Frequency am = Frequency.ofHundredths(170);
        for (double bearing : new double[]{90, 270}) {
            check(helper, onAir(panel, am, bearing, 300) == onAir(dipole, am, bearing, 300) && onAir(panel, am, bearing, 300) > 0f,
                    "AM is the same at " + bearing);
        }
        helper.succeed();
    }

    private static float spareDb(Antenna tower, double bearing, double blocks) {
        Antenna sender = tower.cabledTo(UUID.randomUUID(), Feeder.NONE, 0).withRole(AntennaRole.TRANSMITS);
        Relay relay = new Relay(List.of(sender), Level.OVERWORLD, physical(), PathLosses.NONE, Relay.Settings.DEFAULTS);
        double b = Math.toRadians(bearing);
        Vec3 listener = tower.tip().add(blocks * Math.sin(b), 0, -blocks * Math.cos(b));
        return relay.bestArrival(relay.reachFromAntennasWithPath(Set.of(sender.id()), F, 0), listener, mast -> 0.0,
                F).spareDb();
    }

    @GameTest(template = "empty")
    public static void theDbNumberShowsWhatAPanelDoes(GameTestHelper helper) {
        Antenna dipole = bare(16, Feeder.HARDLINE).withFmDipole();
        Antenna panel = bare(16, Feeder.HARDLINE).withPanels(List.of(Antenna.Panel.upright(90, 0)));
        float ahead = spareDb(panel, 90, 50) - spareDb(dipole, 90, 50);
        float around = spareDb(panel, 90, 50) - spareDb(panel, 270, 50);
        check(helper, spareDb(dipole, 90, 50) > 12f, "close by, where the bars are full");
        check(helper, Math.abs(ahead - 6.02) < 0.01, "6 dB over a dipole ahead: " + ahead);
        check(helper, Math.abs(around - PanelPattern.FRONT_TO_BACK_DB) < 0.5, "and front to back: " + around);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void noPairWithPanelsIsClearAcrossTheWorld(GameTestHelper helper) {
        SignalModel signal = physical();
        Vec3 across = new Vec3(SignalModel.MOST_A_HOP_MAY_REACH, 0, 0);
        double most = Double.NEGATIVE_INFINITY;
        for (Feeder feeder : Feeder.values()) {
            for (int height = 1; height <= AntennaMast.MOST_BLOCKS; height++) {
                Antenna one = bare(height, feeder).withFmDipole().withPanels(List.of(Antenna.Panel.upright(0, 0)));
                double gain = one.gainDb(toward(one, 0), signal, F);
                check(helper, gain <= signal.mostGainPerEndDb() + 1e-9, "the 3 dB stays under the ceiling: " + round(gain));
                most = Math.max(most, gain);
            }
        }
        double highest = 320 - HorizonTests.GROUND;
        double ground = HorizonTests.loss(SignalModel.MOST_A_HOP_MAY_REACH, highest, highest, HorizonTests.FM_WAVELENGTH);
        double margin = signal.marginDb(Vec3.ZERO, across, ground, 2 * most, F);
        check(helper, margin < 0, "the best two aimed at each other do not hear each other across the world: " + round(margin));
        helper.succeed();
    }

    private static void hang(GameTestHelper helper, int height, Direction side, int swing) {
        helper.setBlock(FOOT.above(height).relative(side), ModBlocks.SECTOR_PANEL.get().defaultBlockState()
                .setValue(PanelBlock.FACING, side).setValue(PanelBlock.SWING, swing));
    }

    private static double inWorld(GameTestHelper helper, double bearing) {
        Antenna tower = standingAt(helper);
        return tower.topElementDb(toward(tower, bearing), F);
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aPanelOnALatticeAimsItsTower(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 8; i++) {
            helper.setBlock(FOOT.above(i), ModBlocks.TEST_LATTICE.get().defaultBlockState()
                    .setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE));
        }
        BlockPos base = helper.absolutePos(FOOT);
        AntennaStore store = AntennaStore.of(helper.getLevel());
        helper.runAfterDelay(2, () -> {
            check(helper, !standingAt(helper).passes(F), "a bare tower carries no FM");
            hang(helper, 4, Direction.EAST, PanelBlock.MIDDLE);
            check(helper, standingAt(helper).panels().isEmpty(), "a panel below the top 4 blocks does not count");
            check(helper, LatticeTower.panelPlace(helper.getLevel(), base.above(4)) == LatticeTower.PanelPlace.TOO_LOW,
                    "and says it is too low");

            hang(helper, 8, Direction.EAST, PanelBlock.MIDDLE);
            check(helper, LatticeTower.panelPlace(helper.getLevel(), base.above(8)) == LatticeTower.PanelPlace.COUNTS,
                    "at the top it counts");
            check(helper, standingAt(helper).passes(F) && Math.abs(inWorld(helper, 90) - 9.02) < 0.01
                    && inWorld(helper, 270) < -15, "it aims east: " + round(inWorld(helper, 90)));
            hang(helper, 8, Direction.EAST, PanelBlock.MIDDLE + 2);
            check(helper, Math.abs(inWorld(helper, 135) - 9.02) < 0.01, "turned two steps it aims south east: "
                    + round(inWorld(helper, 135)));

            UUID id = store.idAt(base);
            store.checkAgain(base.getX() >> 4, base.getZ() >> 4, at -> helper.getLevel().getBlockEntity(at)
                    instanceof AntennaBaseBlockEntity one ? new AntennaStore.Standing(one.height(), one.feeder(),
                    store.panelsAt(at)) : null);
            check(helper, id.equals(store.idAt(base)) && store.panelsAt(base).size() == 1, "a chunk load keeps it");
            AntennaStore back = AntennaStore.load(store.save(new CompoundTag(), null), null);
            check(helper, back.panelsAt(base).equals(store.panelsAt(base)), "and so does a save");

            BlockState lattice = helper.getBlockState(FOOT.above(6));
            helper.setBlock(FOOT.above(6), lattice.setValue(TestLatticeBlock.CABLE, LatticeCable.NONE));
            check(helper, LatticeTower.panelPlace(helper.getLevel(), base.above(8)) == LatticeTower.PanelPlace.NOT_CABLED,
                    "above a gap in the cable it says so");
            check(helper, standingAt(helper).panels().size() == 1 && store.panelsAt(base).getFirst().height() == 4,
                    "and the lower panel is now on the top of what counts");
            helper.setBlock(FOOT.above(6), lattice);

            helper.setBlock(FOOT.above(8).east(), Blocks.AIR);
            check(helper, standingAt(helper).panels().isEmpty() && !standingAt(helper).passes(F),
                    "broken, the tower is back to what it was");
            check(helper, LatticeTower.panelPlace(helper.getLevel(), base.east()) == LatticeTower.PanelPlace.NO_BASE,
                    "with no base below it says so");
            helper.succeed();
        });
    }

    private static float pastItsOwnPanel(Direction side, double bearing) {
        int top = HorizonTests.GROUND + 32;
        BlockPos panel = new BlockPos(0, top, 0).relative(side);
        BlockState hung = ModBlocks.SECTOR_PANEL.get().defaultBlockState().setValue(PanelBlock.FACING, side);
        BlockSource blocks = new BlockSource() {
            @Override
            public BlockState get(int x, int y, int z) {
                if (y < HorizonTests.GROUND) return Blocks.STONE.defaultBlockState();
                return x == panel.getX() && y == top && z == panel.getZ() ? hung : BlockSource.AIR;
            }

            @Override
            public int surface(int x, int z) {
                return x == panel.getX() && z == panel.getZ() ? top + 1 : HorizonTests.GROUND;
            }
        };
        Vec3 tip = new Vec3(0.5, top + 0.5, 0.5);
        double b = Math.toRadians(bearing);
        return PathTrace.lossDb(blocks, new BlockLoss(BlockLoss.Materials.DEFAULTS), tip,
                tip.add(400 * Math.sin(b), 0, -400 * Math.cos(b)), HorizonTests.settings(), Float.POSITIVE_INFINITY,
                new BuildingTrace.Budget(Integer.MAX_VALUE), null, null, 98.0, HorizonTests.FM_WAVELENGTH);
    }

    @GameTest(template = "empty")
    public static void aPanelDoesNotBlockItsOwnBeam(GameTestHelper helper) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            float ahead = pastItsOwnPanel(side, side.toYRot() + 180);
            check(helper, ahead == 0f, "a panel on the " + side + " costs its own tower " + ahead + " dB straight ahead");
        }
        helper.succeed();
    }

    @Nullable
    private static Antenna standingAt(GameTestHelper helper) {
        Vec3 where = Vec3.atCenterOf(helper.absolutePos(FOOT));
        for (Antenna antenna : AntennaStore.of(helper.getLevel()).antennas(helper.getLevel())) {
            if (antenna.controller().distanceToSqr(where) < 0.5) return antenna;
        }
        return null;
    }

    @GameTest(template = "empty")
    public static void thePanelLeansTheWayItPoints(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(FOOT);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            for (int tilt = 0; tilt <= 4; tilt++) {
                BlockState state = ModBlocks.SECTOR_PANEL.get().defaultBlockState().setValue(PanelBlock.FACING, side)
                        .setValue(PanelBlock.TILT, tilt);
                var shape = state.getShape(helper.getLevel(), at);
                double top = ahead(shape, side, 0.65), bottom = ahead(shape, side, 0.32);
                check(helper, tilt < 2 ? top > bottom + 0.1 : tilt > 2 ? bottom > top + 0.1 : Math.abs(top - bottom) < 1e-6,
                        side + " tilt " + tilt + ": top " + top + ", bottom " + bottom);
                String key = ((net.minecraft.network.chat.contents.TranslatableContents) PanelBlock.lean(
                        AimedAntennaBlock.startingAim(state).tilt()).getContents()).getKey();
                check(helper, key.endsWith(tilt < 2 ? "_down" : tilt > 2 ? "_up" : "_level"), "and it says so: " + key);
            }
        }
        helper.succeed();
    }

    private static double ahead(net.minecraft.world.phys.shapes.VoxelShape shape, Direction side, double y) {
        return shape.toAabbs().stream().filter(box -> box.minY <= y && box.maxY >= y).mapToDouble(box -> {
            double x = side.getStepX() > 0 ? box.maxX : 1 - box.minX, z = side.getStepZ() > 0 ? box.maxZ : 1 - box.minZ;
            return side.getAxis() == Direction.Axis.X ? x : z;
        }).max().orElse(0);
    }
}
