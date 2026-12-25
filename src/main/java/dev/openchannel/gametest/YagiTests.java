package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.network.AimPayload;
import dev.openchannel.block.AntennaAim;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.PanelAim;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.block.YagiBlock;
import dev.openchannel.draft.DraftAntenna;
import dev.openchannel.draft.DraftPayloads;
import dev.openchannel.draft.DraftPin;
import dev.openchannel.draft.DraftTower;
import dev.openchannel.radio.AntennaLightning;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Collinear;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.PanelPattern;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.Yagi;
import dev.openchannel.signal.YagiSize;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class YagiTests {
    private static final Frequency F = Frequency.ofHundredths(9_800);
    private static final Frequency FAR_OFF = Frequency.ofHundredths(10_400);
    private static final SignalModel MODEL = SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0, BandPlan.DEFAULT,
            new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM, SignalModel.DEFAULT_NOISE_FIGURE_DB,
                    SignalModel.DEFAULT_SENSITIVITY_DBM));
    private static final BlockPos FOOT = new BlockPos(1, 1, 1);

    private static Antenna bare(int height, Feeder feeder) {
        return Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, height, Set.of(), true, feeder);
    }

    private static Antenna.Panel yagi(YagiSize size, Frequency frequency, double bearing) {
        return Antenna.Panel.upright(bearing, 0).withBeam(Yagi.cutFor(size, frequency));
    }

    private static Vec3 toward(Antenna antenna, double bearing) {
        double b = Math.toRadians(bearing);
        return antenna.tip().add(1000 * Math.sin(b), 0, -1000 * Math.cos(b));
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 0.05;
    }

    @GameTest(template = "empty")
    public static void theLongOneReachesFurtherWithANarrowerBeam(GameTestHelper helper) {
        Antenna dipole = bare(16, Feeder.HARDLINE).withFmDipole();
        double flat = dipole.topElementDb(toward(dipole, 90), F);
        for (YagiSize size : YagiSize.values()) {
            Antenna one = bare(16, Feeder.HARDLINE).withPanels(List.of(yagi(size, F, 90)));
            double ahead = one.topElementDb(toward(one, 90), F) - flat;
            check(helper, near(ahead, size == YagiSize.SHORT ? 7.5 : 9.03), size + " ahead: " + ahead);
            check(helper, near(ahead - 3, one.topElementDb(toward(one, 90 + size.beamDegrees() / 2), F) - flat),
                    "3 dB less at the edge of its beam");
            check(helper, near(ahead - PanelPattern.FRONT_TO_BACK_DB, one.topElementDb(toward(one, 270), F) - flat), "and weak behind");
            check(helper, ahead - (one.topElementDb(toward(one, 90 + AntennaAim.STEP_DEGREES / 2), F) - flat) < 1,
                    "between two steps it loses less than 1 dB");
            Antenna panel = one.withPanels(List.of(Antenna.Panel.upright(90, 0)));
            check(helper, ahead > panel.topElementDb(toward(panel, 90), F) - flat + 1, "more than a panel");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theStepsCoverTheWholeBand(GameTestHelper helper) {
        for (YagiSize size : YagiSize.values()) {
            for (int hundredths = 8_800; hundredths <= 10_800; hundredths += 5) {
                Frequency frequency = Frequency.ofHundredths(hundredths);
                check(helper, Yagi.cutFor(size, frequency).carries(frequency), size + " covers " + frequency);
            }
            check(helper, !Yagi.cutFor(size, F).carries(FAR_OFF) && !Yagi.cutFor(size, F).carries(Frequency.ofHundredths(170)),
                    "but not all at once");
        }
        Yagi small = Yagi.cutFor(YagiSize.SHORT, F), big = Yagi.cutFor(YagiSize.LONG, F);
        check(helper, small.lowest().equals("96.1") && small.highest().equals("99.9"), "short: " + small.lowest() + " to " + small.highest());
        check(helper, big.lowest().equals("96.6") && big.highest().equals("99.4"), "long: " + big.lowest() + " to " + big.highest());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void itOnlyCarriesItsOwnFrequencies(GameTestHelper helper) {
        Antenna none = bare(16, Feeder.HARDLINE), one = none.withPanels(List.of(yagi(YagiSize.LONG, F, 90)));
        check(helper, one.passes(F) && !one.passes(FAR_OFF) && one.topElementDb(toward(one, 90), FAR_OFF) == 0.0, "outside it is refused");
        for (int other : new int[]{53, 100, 170, 8_799, 10_801, 12_150, 15_680}) {
            Frequency away = Frequency.ofHundredths(other);
            check(helper, one.passes(away) && one.gainDb(toward(one, 90), MODEL, away) == none.gainDb(toward(none, 90), MODEL, away),
                    "it changes nothing on " + away);
        }
        Antenna dipole = one.withFmDipole();
        check(helper, dipole.passes(FAR_OFF) && dipole.topElementDb(toward(one, 270), FAR_OFF) == Antenna.FM_DIPOLE_GAIN_DB
                && dipole.topElementDb(toward(one, 90), F) == one.topElementDb(toward(one, 90), F),
                "with a dipole on top each does its part");
        Antenna collinear = one.withCollinear(Collinear.cutFor(3, FAR_OFF));
        check(helper, collinear.passes(FAR_OFF) && near(collinear.topElementDb(toward(one, 270), FAR_OFF)
                - Antenna.FM_DIPOLE_GAIN_DB, 4.77), "and with a collinear");

        Antenna two = none.withPanels(List.of(yagi(YagiSize.LONG, F, 90), yagi(YagiSize.LONG, FAR_OFF, 270)));
        check(helper, two.topElementDb(toward(two, 90), F) == one.topElementDb(toward(one, 90), F)
                && near(two.topElementDb(toward(two, 270), FAR_OFF), 12.03), "two on other frequencies don't share the power");
        Antenna same = none.withPanels(List.of(yagi(YagiSize.LONG, F, 90), yagi(YagiSize.LONG, F, 270)));
        check(helper, near(one.topElementDb(toward(one, 90), F) - same.topElementDb(toward(same, 90), F), 3), "two on the same do");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void noPairOfYagisIsClearAcrossTheWorld(GameTestHelper helper) {
        double most = Double.NEGATIVE_INFINITY;
        for (Feeder feeder : Feeder.values()) {
            for (int height = 1; height <= AntennaMast.MOST_BLOCKS; height++) {
                Antenna one = bare(height, feeder).withPanels(List.of(yagi(YagiSize.LONG, F, 0)));
                double gain = one.gainDb(toward(one, 0), MODEL, F);
                check(helper, one.peakGainDb(MODEL) + Antenna.FM_DIPOLE_GAIN_DB + 1e-9 >= gain, "the search range covers it");
                most = Math.max(most, gain);
            }
        }
        check(helper, most <= MODEL.mostGainPerEndDb() + 1e-9, "an end stays under the ceiling: " + most);
        double highest = 320 - HorizonTests.GROUND;
        double ground = HorizonTests.loss(SignalModel.MOST_A_HOP_MAY_REACH, highest, highest, HorizonTests.FM_WAVELENGTH);
        double margin = MODEL.marginDb(Vec3.ZERO, new Vec3(SignalModel.MOST_A_HOP_MAY_REACH, 0, 0), ground, 2 * most, F);
        check(helper, margin < 0, "the best two do not hear each other across the world: " + margin);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aTowerRemembersEveryKindAndOldPanelsStayPanels(GameTestHelper helper) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            for (int swing = -2; swing <= 2; swing++) {
                for (int height : new int[]{1, 24, 255, AntennaMast.MOST_BLOCKS}) {
                    AntennaMast.MountedPanel plain = new AntennaMast.MountedPanel(side, new AntennaAim(swing * 22.5, 22.5), height);
                    int old = side.get2DDataValue() | (swing + 2) << 2 | 3 << 5 | height << 8;
                    check(helper, AntennaMast.MountedPanel.unpackedOld(old).equals(plain), "an old save reads the same");
                    for (YagiSize size : YagiSize.values()) {
                        for (int cut = 0; cut < Yagi.CUTS; cut++) {
                            var one = new AntennaMast.MountedPanel(side, new AntennaAim(swing * 19, 0), height, new Yagi(size, cut));
                            check(helper, AntennaMast.MountedPanel.unpacked(one.packed()).equals(one), "packs exactly: " + one);
                            var was = new AntennaMast.MountedPanel(side, new AntennaAim(swing * 22.5, 0), height, new Yagi(size, cut));
                            check(helper, AntennaMast.MountedPanel.unpackedOld(side.get2DDataValue() | swing + 2 << 2 | 2 << 5 | height << 8
                                    | size.ordinal() + 1 << 17 | cut << 20).equals(was), "an old one reads the same: " + was);
                        }
                    }
                }
            }
        }
        var north = new AntennaMast.MountedPanel(Direction.NORTH, AntennaAim.STRAIGHT, 8, new Yagi(YagiSize.LONG, 5));
        check(helper, PanelAim.advise(north, 45, 60).bearing() == 45 && PanelAim.advise(north, 45, 60).tilt() == 0
                && !PanelAim.advise(north, 45, 60).tilts(),
                "the tester never asks to tilt it");
        Antenna before = bare(16, Feeder.THIN).withPanels(List.of(yagi(YagiSize.LONG, F, 0)));
        Antenna after = before.withPanels(List.of(yagi(YagiSize.LONG, FAR_OFF, 0)));
        check(helper, !Relay.stillDescribes(List.of(before), List.of(after), Relay.Settings.DEFAULTS), "a new frequency is noticed");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theDraftingTableKnowsBoth(GameTestHelper helper) {
        for (YagiSize size : YagiSize.values()) {
            DraftAntenna kind = size == YagiSize.LONG ? DraftAntenna.YAGI_LONG : DraftAntenna.YAGI_SHORT;
            for (int hundredths = 8_800; hundredths <= 10_800; hundredths += 50) {
                Frequency frequency = Frequency.ofHundredths(hundredths);
                Antenna planned = DraftPin.at("", 0, 0).with(kind).on(frequency).aimed(90).standingOn(Level.OVERWORLD, 63);
                check(helper, kind.fits(frequency) && planned.passes(frequency) && near(planned.topElementDb(toward(planned, 90), frequency),
                        size == YagiSize.LONG ? 12.03 : 10.5), "a pin is set to its own frequency and aim: " + frequency);
            }
            Antenna antenna = bare(16, Feeder.HARDLINE).withPanels(List.of(yagi(size, FAR_OFF, 45), Antenna.Panel.upright(90, 0)));
            for (Antenna built : List.of(antenna, antenna.withPanels(antenna.panels().subList(0, 1)))) {
                ByteBuf buffer = Unpooled.buffer();
                DraftPayloads.Towers.STREAM_CODEC.encode(buffer, new DraftPayloads.Towers(BlockPos.ZERO,
                        List.of(new DraftTower(built, List.of(FAR_OFF), List.of()))));
                DraftTower shown = DraftPayloads.Towers.STREAM_CODEC.decode(buffer).towers().getFirst();
                check(helper, !buffer.isReadable() && shown.antenna().panels().equals(built.panels()), "it reaches the player");
                check(helper, shown.kind() == (built.panels().size() == 1 ? kind : DraftAntenna.PANEL), "and is named: " + shown.kind());
            }
        }
        helper.succeed();
    }

    private static void click(GameTestHelper helper, ServerPlayer player, BlockPos at, ItemStack held) {
        BlockPos real = helper.absolutePos(at);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.gameMode.useItemOn(player, helper.getLevel(), held, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(real).relative(Direction.EAST, 0.5), Direction.EAST, real, false));
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void itHangsTurnsTunesAndDropsItself(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        BlockState lattice = ModBlocks.TEST_LATTICE.get().defaultBlockState();
        for (int i = 1; i <= 6; i++) helper.setBlock(FOOT.above(i), lattice.setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE));
        ServerPlayer player = FakePlayerFactory.getMinecraft(helper.getLevel());
        player.setPos(Vec3.atCenterOf(helper.absolutePos(FOOT.east(3))));
        BlockPos base = helper.absolutePos(FOOT);
        AntennaStore store = AntennaStore.of(helper.getLevel());
        var foot = (dev.openchannel.block.AntennaBaseBlockEntity) helper.getBlockEntity(FOOT);
        helper.runAfterDelay(2, () -> {
            click(helper, player, FOOT.above(1), new ItemStack(ModBlocks.YAGI_ITEM.get()));
            check(helper, helper.getBlockState(FOOT.above(1).east()).is(ModBlocks.YAGI.get()) && store.panelsAt(base).isEmpty()
                    && foot.dipole() == dev.openchannel.signal.FmDipole.TOO_LOW, "too low it says so: " + foot.dipole());
            helper.setBlock(FOOT.above(1).east(), Blocks.AIR);

            BlockPos at = FOOT.above(5).east();
            for (YagiSize size : YagiSize.values()) {
                click(helper, player, FOOT.above(5), new ItemStack(ModBlocks.yagiItem(size)));
                BlockState state = helper.getBlockState(at);
                check(helper, state.is(ModBlocks.YAGI.get()) && state.getValue(YagiBlock.SIZE) == size, size + " is placed: " + state);
                Yagi usual = new Yagi(size, Yagi.USUAL_CUT);
                check(helper, store.panelsAt(base).equals(List.of(new AntennaMast.MountedPanel(Direction.EAST, AntennaAim.STRAIGHT, 5, usual))),
                        "the tower knows: " + store.panelsAt(base));
                check(helper, !store.snapshotOf(base).outsideAntenna(F) && store.snapshotOf(base).outsideAntenna(FAR_OFF)
                        && usual.equals(store.snapshotOf(base).onlyCut()), "and what it carries");
                var drops = net.minecraft.world.level.block.Block.getDrops(state, helper.getLevel(), helper.absolutePos(at), null);
                check(helper, drops.size() == 1 && drops.getFirst().is(ModBlocks.yagiItem(size)), size + " drops itself: " + drops);
                check(helper, state.getBlock().getCloneItemStack(helper.getLevel(), helper.absolutePos(at), state).is(ModBlocks.yagiItem(size)),
                        "and is picked");

                click(helper, player, at, ItemStack.EMPTY);
                check(helper, near(PanelAim.bearingOf(store.panelsAt(base).getFirst()), 90), "a click only shows how it is set");
                check(helper, new AimPayload(helper.absolutePos(at), new AntennaAim(23, 40)).applyFor(player), "the slider sets it");
                check(helper, store.panelsAt(base).getFirst().aim().equals(new AntennaAim(23, 0)), "and it only turns: "
                        + store.panelsAt(base));
                player.setShiftKeyDown(true);
                for (int i = 0; i < 3; i++) click(helper, player, at, ItemStack.EMPTY);
                player.setShiftKeyDown(false);
                check(helper, ((Yagi) store.panelsAt(base).getFirst().beam()).cutMegahertz() == 104
                        && !store.snapshotOf(base).outsideAntenna(FAR_OFF) && store.snapshotOf(base).outsideAntenna(F),
                        "sneaking changes the frequency: " + store.panelsAt(base));
                Antenna tower = store.antennaAt(helper.getLevel(), base);
                check(helper, near(tower.topElementDb(toward(tower, 113), FAR_OFF), size == YagiSize.LONG ? 12.03 : 10.5),
                        "it sends where it points");
                AntennaStore back = AntennaStore.load(store.save(new CompoundTag(), null), null);
                check(helper, back.panelsAt(base).equals(store.panelsAt(base)), "a save keeps it");
                helper.setBlock(at, Blocks.AIR);
                check(helper, store.panelsAt(base).isEmpty(), "broken, it is gone");
            }
            click(helper, player, FOOT.above(5), new ItemStack(ModBlocks.YAGI_LONG_ITEM.get()));
            AntennaLightning.destroy(helper.getLevel(), base);
            check(helper, helper.getBlockState(at).isAir() && helper.getLevel().getEntitiesOfClass(
                    net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(base).inflate(8)).isEmpty(),
                    "lightning takes it and drops nothing");
            helper.succeed();
        });
    }
}
