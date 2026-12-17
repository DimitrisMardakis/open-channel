package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBlockEntity;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.block.PanelAim;
import dev.openchannel.block.PanelBlock;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMode;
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
        return Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, new Vec3(x, 64, 0), height, Set.of(F), true,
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
                Antenna panel = Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, height, Set.of(F),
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
    public static void theAdviceCountsUsesTheWayAUseGoes(GameTestHelper helper) {
        AntennaMast.MountedPanel straightOut = new AntennaMast.MountedPanel(Direction.NORTH, 0, 0, 8);
        PanelAim.Advice right = PanelAim.advise(straightOut, 22.5, 0);
        check(helper, right.reachable() && right.swingUses() == 1 && right.tiltUses() == 0,
                "a click clockwise is one use: " + right);

        AntennaMast.MountedPanel swungRight = new AntennaMast.MountedPanel(Direction.NORTH, 2, 0, 8);
        PanelAim.Advice back = PanelAim.advise(swungRight, 337.5, 0);
        check(helper, back.swingUses() == 2, "from two clicks right to one left is round through the wrap: " + back);

        PanelAim.Advice up = PanelAim.advise(straightOut, 0, 30);
        check(helper, up.tiltUses() == 1 && up.swingUses() == 0, "and 30 degrees up is a click up: " + up);

        PanelAim.Advice south = PanelAim.advise(straightOut, 180, 0);
        check(helper, !south.reachable() && south.betterFace() == Direction.SOUTH,
                "a panel on the north face cannot look south, and says which face could: " + south);

        PanelAim.Advice ahead = PanelAim.advise(straightOut, 3, 0);
        check(helper, ahead.linedUp(), "and one already pointing there is lined up: " + ahead);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void eachAimGetsItsOwnPanel(GameTestHelper helper) {
        List<AntennaMast.MountedPanel> hung = List.of(new AntennaMast.MountedPanel(Direction.NORTH, 0, 0, 24),
                new AntennaMast.MountedPanel(Direction.EAST, 0, 0, 24),
                new AntennaMast.MountedPanel(Direction.SOUTH, 0, 0, 23));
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
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void panelsAreSavedWithTheMast(GameTestHelper helper) {
        AntennaStore store = new AntennaStore();
        List<AntennaMast.MountedPanel> hung = List.of(new AntennaMast.MountedPanel(Direction.EAST, -2, 1, 24),
                new AntennaMast.MountedPanel(Direction.WEST, 2, -2, 23));
        BlockPos at = new BlockPos(100, 64, 100);
        store.remember(at, "Ridge", AntennaMode.RELAYING, null, 24, Feeder.HARDLINE, null, false, hung, Set.of(F),
                false);
        AntennaStore back = AntennaStore.load(store.save(new CompoundTag(), null), null);
        CompoundTag again = back.save(new CompoundTag(), null);
        check(helper, again.equals(store.save(new CompoundTag(), null)), "the panels survive a save");
        for (AntennaMast.MountedPanel one : hung) {
            check(helper, AntennaMast.MountedPanel.unpacked(one.packed()).equals(one), "and pack exactly: " + one);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aPanelHungNearTheTopIsPartOfTheAntenna(GameTestHelper helper) {
        int height = 8;
        helper.setBlock(FOOT, ModBlocks.ANTENNA.get());
        for (int i = 1; i <= height; i++) helper.setBlock(FOOT.above(i), ModBlocks.ANTENNA_MAST.get());
        BlockPos top = FOOT.above(height).north(), low = FOOT.above(2).east();
        helper.runAfterDelay(2, () -> {
            helper.setBlock(top, ModBlocks.SECTOR_PANEL.get().defaultBlockState().setValue(PanelBlock.FACING,
                    Direction.NORTH));
            helper.setBlock(low, ModBlocks.SECTOR_PANEL.get().defaultBlockState().setValue(PanelBlock.FACING,
                    Direction.EAST));
            helper.runAfterDelay(2, () -> {
                Antenna hung = standingAt(helper);
                check(helper, hung != null && hung.panels().size() == 1,
                        "one panel counts: " + (hung == null ? "no antenna" : hung.panels().size()));
                check(helper, hung != null && hung.panels().getFirst().boresight().distanceTo(new Vec3(0, 0, -1)) < 1e-6,
                        "and it looks north, the way it faces");

                helper.setBlock(top, helper.getBlockState(top).setValue(PanelBlock.SWING, PanelBlock.MIDDLE + 1));
                helper.runAfterDelay(2, () -> {
                    Antenna swung = standingAt(helper);
                    double bearing = swung == null ? -1 : PanelAim.bearing(Vec3.ZERO, swung.panels().getFirst().boresight());
                    check(helper, Math.abs(bearing - PanelPattern.STEP_DEGREES) < 1e-6,
                            "swung a click, it looks 22.5 degrees east of north: " + bearing);

                    AntennaBlockEntity controller = (AntennaBlockEntity) helper.getBlockEntity(FOOT);
                    UUID first = UUID.randomUUID(), second = UUID.randomUUID();
                    controller.toggleAim(first);
                    controller.toggleAim(second);
                    check(helper, controller.aims().equals(List.of(first)),
                            "one panel takes one aim, and a second is refused: " + controller.aims());

                    helper.setBlock(top, Blocks.AIR);
                    helper.runAfterDelay(2, () -> {
                        Antenna bare = standingAt(helper);
                        check(helper, bare != null && bare.panels().isEmpty(), "taken down, it is an omni again");
                        check(helper, controller.aims().isEmpty(),
                                "and with no panel left, nothing stays aimed: " + controller.aims());
                        helper.succeed();
                    });
                });
            });
        });
    }

    @Nullable
    private static Antenna standingAt(GameTestHelper helper) {
        Vec3 where = Vec3.atCenterOf(helper.absolutePos(FOOT));
        for (Antenna antenna : AntennaStore.of(helper.getLevel()).antennas(helper.getLevel())) {
            if (antenna.controller().distanceToSqr(where) < 0.5) return antenna;
        }
        return null;
    }
}
