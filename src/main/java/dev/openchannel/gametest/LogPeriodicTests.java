package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaAim;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.LogPeriodicBlock;
import dev.openchannel.block.PanelAim;
import dev.openchannel.block.TestLatticeBlock;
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
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.LogPeriodic;
import dev.openchannel.signal.PanelPattern;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.Yagi;
import dev.openchannel.signal.YagiSize;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LogPeriodicTests {
    private static final Frequency LOW = Frequency.ofHundredths(9_800);
    private static final Frequency HIGH = Frequency.ofHundredths(10_400);
    private static final Frequency AVIATION = Frequency.ofHundredths(12_150);
    private static final Frequency MARINE = Frequency.ofHundredths(15_680);
    private static final SignalModel MODEL = SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0, BandPlan.DEFAULT,
            new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM, SignalModel.DEFAULT_NOISE_FIGURE_DB,
                    SignalModel.DEFAULT_SENSITIVITY_DBM));
    private static final BlockPos FOOT = new BlockPos(1, 1, 1);
    private static final int TOP = 6;

    private static Antenna bare(int height, Feeder feeder) {
        return Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, height, Set.of(), true, feeder);
    }

    private static Antenna.Panel log(int boom, boolean wide, double bearing) {
        return Antenna.Panel.upright(bearing, 0).withBeam(new LogPeriodic(boom, wide));
    }

    private static Vec3 toward(Antenna antenna, double bearing) {
        double b = Math.toRadians(bearing);
        return antenna.tip().add(1000 * Math.sin(b), 0, -1000 * Math.cos(b));
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 0.05;
    }

    @GameTest(template = "empty")
    public static void aLongerBoomReachesFurtherWithANarrowerBeam(GameTestHelper helper) {
        double[] narrow = {4.77, 6.28, 7.16}, wide = {4.77, 4.77, 6.28};
        for (int boom = 1; boom <= LogPeriodic.MOST_BOOM; boom++) {
            for (boolean from88 : new boolean[]{false, true}) {
                LogPeriodic kind = new LogPeriodic(boom, from88);
                Antenna one = bare(16, Feeder.HARDLINE).withPanels(List.of(log(boom, from88, 90)));
                double ahead = one.topElementDb(toward(one, 90), HIGH) - Antenna.FM_DIPOLE_GAIN_DB;
                check(helper, near(ahead, (from88 ? wide : narrow)[boom - 1]), kind + " ahead: " + ahead);
                check(helper, near(ahead - 3, one.topElementDb(toward(one, 90 + kind.beamDegrees() / 2), HIGH)
                        - Antenna.FM_DIPOLE_GAIN_DB), "3 dB less at the edge of its beam");
                check(helper, near(ahead - PanelPattern.FRONT_TO_BACK_DB, one.topElementDb(toward(one, 270), HIGH)
                        - Antenna.FM_DIPOLE_GAIN_DB), "and weak behind");
                Antenna yagi = one.withPanels(List.of(Antenna.Panel.upright(90, 0).withBeam(Yagi.cutFor(YagiSize.SHORT, HIGH))));
                check(helper, yagi.topElementDb(toward(yagi, 90), HIGH) > one.topElementDb(toward(one, 90), HIGH),
                        "a Yagi on its own frequency is stronger");
            }
        }
        check(helper, !new LogPeriodic(1, true).wide(), "one block is too short to start at 88");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void itCarriesEverythingAboveWhereItStarts(GameTestHelper helper) {
        Antenna none = bare(16, Feeder.HARDLINE);
        Antenna narrow = none.withPanels(List.of(log(3, false, 90))), wide = none.withPanels(List.of(log(3, true, 90)));
        check(helper, !narrow.passes(LOW) && !narrow.passes(Frequency.ofHundredths(9_999))
                && narrow.passes(Frequency.ofHundredths(10_000)), "the narrow one starts at 100");
        check(helper, wide.passes(Frequency.ofHundredths(8_800)) && wide.passes(LOW), "the wide one at 88");
        for (Frequency high : List.of(AVIATION, MARINE, Frequency.ofHundredths(16_200))) {
            check(helper, near(narrow.gainDb(toward(narrow, 90), MODEL, high) - none.gainDb(toward(none, 90), MODEL, high), 10.16),
                    "it helps on " + high);
            check(helper, near(wide.gainDb(toward(wide, 90), MODEL, high) - none.gainDb(toward(none, 90), MODEL, high), 9.28),
                    "the wide one too on " + high);
            for (Antenna other : List.of(none.withFmDipole(), none.withPanels(List.of(Antenna.Panel.upright(90, 0))),
                    none.withPanels(List.of(Antenna.Panel.upright(90, 0).withBeam(Yagi.cutFor(YagiSize.LONG, HIGH)))))) {
                check(helper, other.passes(high) && other.topElementDb(toward(other, 90), high) == 0.0, "nothing else does on " + high);
            }
        }
        for (int below : new int[]{53, 100, 170, 5_000, 8_799}) {
            Frequency away = Frequency.ofHundredths(below);
            for (Antenna one : List.of(narrow, wide)) {
                check(helper, one.passes(away) && one.gainDb(toward(one, 90), MODEL, away) == none.gainDb(toward(none, 90), MODEL, away),
                        "it changes nothing on " + away);
            }
        }
        Antenna shared = none.withPanels(List.of(log(3, false, 90), log(3, false, 270)));
        check(helper, near(narrow.topElementDb(toward(narrow, 90), MARINE) - shared.topElementDb(toward(shared, 90), MARINE), 3),
                "two share the power");
        Antenna mixed = none.withPanels(List.of(log(3, false, 90), Antenna.Panel.upright(270, 0)));
        check(helper, mixed.topElementDb(toward(mixed, 90), MARINE) == narrow.topElementDb(toward(narrow, 90), MARINE)
                && mixed.topElementDb(toward(mixed, 90), HIGH) < narrow.topElementDb(toward(narrow, 90), HIGH) - 2.5,
                "with a panel only on FM");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void noPairIsClearAcrossTheWorld(GameTestHelper helper) {
        double highest = 320 - HorizonTests.GROUND, reach = SignalModel.MOST_A_HOP_MAY_REACH;
        for (int hundredths : new int[]{8_800, 9_800, 10_000, 10_800, 11_800, 13_700, 15_680, 16_200}) {
            Frequency frequency = Frequency.ofHundredths(hundredths);
            double most = Double.NEGATIVE_INFINITY;
            for (Feeder feeder : Feeder.values()) {
                for (int height = 1; height <= AntennaMast.MOST_BLOCKS; height++) {
                    Antenna one = bare(height, feeder).withPanels(List.of(log(3, hundredths < 10_000, 0)));
                    double gain = one.gainDb(toward(one, 0), MODEL, frequency);
                    check(helper, one.peakGainDb(MODEL) + Antenna.FM_DIPOLE_GAIN_DB + 1e-9 >= gain, "the search range covers it");
                    most = Math.max(most, gain);
                }
            }
            check(helper, most <= MODEL.mostGainPerEndDb() + 1e-9, "an end stays under the ceiling: " + most);
            double ground = HorizonTests.loss(reach, highest, highest, 299_792_458.0 / frequency.hertz());
            double margin = MODEL.marginDb(Vec3.ZERO, new Vec3(reach, 0, 0), ground, 2 * most, frequency);
            check(helper, margin < 0, "the best two do not hear each other across the world on " + frequency + ": " + margin);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aTowerRemembersEveryBoom(GameTestHelper helper) {
        Set<Long> seen = new java.util.HashSet<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            for (int height : new int[]{1, 24, 255, AntennaMast.MOST_BLOCKS}) {
                for (int boom = 1; boom <= LogPeriodic.MOST_BOOM; boom++) {
                    for (boolean wide : boom < LogPeriodic.FEWEST_WIDE ? new boolean[]{false} : new boolean[]{false, true}) {
                        var one = new AntennaMast.MountedPanel(side, AntennaAim.STRAIGHT, height, new LogPeriodic(boom, wide));
                        check(helper, AntennaMast.MountedPanel.unpacked(one.packed()).equals(one) && seen.add(one.packed()),
                                "packs exactly: " + one);
                    }
                }
            }
        }
        var north = new AntennaMast.MountedPanel(Direction.NORTH, AntennaAim.STRAIGHT, 8, new LogPeriodic(3, false));
        PanelAim.Advice ahead = PanelAim.advise(north, 20, 60), beside = PanelAim.advise(north, 80, 0);
        check(helper, ahead.linedUp() && ahead.reachable() && !beside.reachable() && beside.betterFace() == Direction.EAST,
                "the tester never asks to turn it, only for another side: " + ahead + ", " + beside);
        Antenna before = bare(16, Feeder.THIN).withPanels(List.of(log(2, false, 0)));
        for (Antenna.Panel changed : List.of(log(3, false, 0), log(2, true, 0))) {
            check(helper, !Relay.stillDescribes(List.of(before), List.of(before.withPanels(List.of(changed))), Relay.Settings.DEFAULTS),
                    "a change is noticed: " + changed);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theDraftingTableKnowsThem(GameTestHelper helper) {
        List<DraftAntenna> kinds = List.of(DraftAntenna.LOG_PERIODIC_1, DraftAntenna.LOG_PERIODIC_2, DraftAntenna.LOG_PERIODIC_3);
        for (DraftAntenna kind : kinds) {
            check(helper, kind.fits(kind.usualFrequency()) && kind.fits(MARINE) && !kind.fits(Frequency.ofHundredths(100)),
                    kind + " works from its lowest frequency up");
            check(helper, kind.fits(LOW) == (kind.boom() > 1), "one block does not reach below 100");
            Antenna planned = DraftPin.at("", 0, 0).with(kind).on(MARINE).aimed(90).standingOn(Level.OVERWORLD, 63);
            check(helper, planned.topElementDb(toward(planned, 90), MARINE) > Antenna.FM_DIPOLE_GAIN_DB + 4.7, "a pin points it");
        }
        for (int boom = 1; boom <= LogPeriodic.MOST_BOOM; boom++) {
            for (boolean wide : new boolean[]{false, true}) {
                Antenna built = bare(16, Feeder.HARDLINE).withPanels(List.of(log(boom, wide, 90)));
                ByteBuf buffer = Unpooled.buffer();
                DraftPayloads.Towers.STREAM_CODEC.encode(buffer, new DraftPayloads.Towers(BlockPos.ZERO,
                        List.of(new DraftTower(built, List.of(MARINE), List.of()))));
                DraftTower shown = DraftPayloads.Towers.STREAM_CODEC.decode(buffer).towers().getFirst();
                check(helper, !buffer.isReadable() && shown.antenna().panels().equals(built.panels()), "it reaches the player");
                check(helper, shown.kind() == kinds.get(boom - 1), "and is named: " + shown.kind());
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

    private static ItemStack piece() {
        return new ItemStack(ModBlocks.LOG_PERIODIC_ITEM.get());
    }

    @GameTest(template = "wide", timeoutTicks = 100)
    public static void itGrowsSwitchesBreaksAndSaves(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        BlockState lattice = ModBlocks.TEST_LATTICE.get().defaultBlockState();
        for (int i = 1; i <= TOP; i++) helper.setBlock(FOOT.above(i), lattice.setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE));
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("log".getBytes()), "log"));
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(helper.absolutePos(FOOT.offset(3, 0, 1))));
        BlockPos base = helper.absolutePos(FOOT), mast = FOOT.above(5), first = mast.east();
        AntennaStore store = AntennaStore.of(helper.getLevel());
        AABB around = new AABB(base).inflate(8);
        helper.runAfterDelay(2, () -> {
            click(helper, player, FOOT.above(1), piece());
            check(helper, helper.getBlockState(FOOT.above(1).east()).is(ModBlocks.LOG_PERIODIC.get()) && store.panelsAt(base).isEmpty(),
                    "too low it does nothing");
            helper.setBlock(FOOT.above(1).east(), Blocks.AIR);

            click(helper, player, mast, piece());
            knows(helper, store, base, 1, false);
            click(helper, player, first, ItemStack.EMPTY);
            knows(helper, store, base, 1, false);
            for (int boom = 2; boom <= LogPeriodic.MOST_BOOM; boom++) {
                ItemStack held = piece();
                click(helper, player, first, held);
                check(helper, held.isEmpty(), "a click with another one uses it");
                knows(helper, store, base, boom, false);
            }
            ItemStack spare = piece();
            click(helper, player, first, spare);
            check(helper, spare.getCount() == 1 && helper.getBlockState(first.east(3)).isAir(), "three is the longest");
            for (int spot = 0; spot < 3; spot++) {
                BlockState state = helper.getBlockState(first.east(spot));
                check(helper, state.getValue(LogPeriodicBlock.SPOT) == spot && state.getValue(LogPeriodicBlock.BOOM) == 3,
                        "every piece knows its place: " + state);
            }
            check(helper, store.snapshotOf(base).outsideAntenna(LOW) && !store.snapshotOf(base).outsideAntenna(HIGH)
                    && new LogPeriodic(3, false).equals(store.snapshotOf(base).onlyCut()), "the tower knows what it carries");

            click(helper, player, first.east(2), ItemStack.EMPTY);
            knows(helper, store, base, 3, true);
            for (int spot = 0; spot < 3; spot++) {
                check(helper, helper.getBlockState(first.east(spot)).getValue(LogPeriodicBlock.WIDE), "the whole boom switches");
            }
            check(helper, !store.snapshotOf(base).outsideAntenna(LOW), "now 98 works too");
            Antenna tower = store.antennaAt(helper.getLevel(), base);
            check(helper, near(tower.topElementDb(toward(tower, 90), MARINE), 9.28), "it sends where it points");
            AntennaStore back = AntennaStore.load(store.save(new CompoundTag(), null), null);
            check(helper, back.panelsAt(base).equals(store.panelsAt(base)), "a save keeps it");

            helper.setBlock(first.east(2), Blocks.AIR);
            knows(helper, store, base, 2, true);
            click(helper, player, first, piece());
            knows(helper, store, base, 3, true);
            check(helper, helper.getLevel().getEntitiesOfClass(ItemEntity.class, around).isEmpty(), "nothing dropped so far");
            helper.setBlock(first.east(), Blocks.AIR);
            knows(helper, store, base, 1, false);
            helper.runAfterDelay(3, () -> {
                check(helper, helper.getBlockState(first.east(2)).isAir(), "the end falls off without the middle");
                List<ItemEntity> dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around);
                check(helper, dropped.size() == 1 && dropped.getFirst().getItem().is(ModBlocks.LOG_PERIODIC_ITEM.get()),
                        "and drops itself: " + dropped);
                dropped.forEach(ItemEntity::discard);
                helper.setBlock(first, Blocks.AIR);
                check(helper, store.panelsAt(base).isEmpty(), "broken, it is gone");
                for (int i = 0; i < 3; i++) click(helper, player, i == 0 ? mast : first, piece());
                knows(helper, store, base, 3, false);
                AntennaLightning.destroy(helper.getLevel(), base);
                for (int spot = 0; spot < 3; spot++) check(helper, helper.getBlockState(first.east(spot)).isAir(), "lightning takes it");
                check(helper, helper.getLevel().getEntitiesOfClass(ItemEntity.class, around).isEmpty(), "and drops nothing");
                helper.succeed();
            });
        });
    }

    private static void knows(GameTestHelper helper, AntennaStore store, BlockPos base, int boom, boolean wide) {
        check(helper, store.panelsAt(base).equals(List.of(new AntennaMast.MountedPanel(Direction.EAST, AntennaAim.STRAIGHT, 5, new LogPeriodic(boom, wide)))),
                "the tower knows a boom of " + boom + (wide ? ", wide: " : ": ") + store.panelsAt(base));
    }
}
