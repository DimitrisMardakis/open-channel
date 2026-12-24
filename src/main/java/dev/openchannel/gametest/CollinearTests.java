package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.block.CollinearBlock;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.LatticeTower;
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
import dev.openchannel.signal.Collinear;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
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

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CollinearTests {
    private static final BlockPos FOOT = new BlockPos(1, 1, 1);
    private static final Frequency F = Frequency.ofHundredths(9_800);
    private static final Frequency FAR_OFF = Frequency.ofHundredths(8_900);
    private static final Frequency AM = Frequency.ofHundredths(100);
    private static final Frequency AVIATION = Frequency.ofHundredths(12_000);
    private static final SignalModel MODEL = SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0,
            BandPlan.DEFAULT, new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM,
                    SignalModel.DEFAULT_NOISE_FIGURE_DB, SignalModel.DEFAULT_SENSITIVITY_DBM));

    private CollinearTests() {}

    private static Antenna bare(int height, Feeder feeder) {
        return Antenna.upright(UUID.randomUUID(), Level.OVERWORLD, Vec3.ZERO, height, Set.of(), true, feeder);
    }

    private static Antenna tower(int sections) {
        return bare(16, Feeder.HARDLINE).withCollinear(new Collinear(sections, Collinear.USUAL_CUT));
    }

    private static Vec3 at(Antenna tower, double elevation) {
        double up = Math.toRadians(elevation);
        return tower.tip().add(500 * Math.cos(up), 500 * Math.sin(up), 0);
    }

    @GameTest(template = "empty")
    public static void aFlatterBeamIsAllTheGainThereIs(GameTestHelper helper) {
        double dipole = bare(16, Feeder.HARDLINE).withFmDipole().topElementDb(at(tower(1), 0), F);
        double before = -1;
        for (int sections = 1; sections <= Collinear.MOST_SECTIONS; sections++) {
            Collinear collinear = new Collinear(sections, Collinear.USUAL_CUT);
            Antenna tower = tower(sections);
            double gain = tower.topElementDb(at(tower, 0), F) - dipole;
            double squeezed = Math.pow(10, gain / 10) * collinear.elevationBeamDegrees();
            check(helper, Math.abs(squeezed - new Collinear(1, 0).elevationBeamDegrees()) < 1e-6,
                    sections + " sections win only what the beam loses: " + gain);
            check(helper, gain > before, "and more sections win more");
            before = gain;
            double level = tower.topElementDb(at(tower, 0), F);
            for (int elevation : new int[]{-60, 60}) {
                check(helper, tower.topElementDb(at(tower, elevation), F) < level - 8,
                        sections + " sections are weak at " + elevation + " degrees");
            }
            check(helper, Math.abs(level - tower.topElementDb(at(tower, collinear.elevationBeamDegrees() / 2), F) - 3) < 0.01,
                    "half the beam away is 3 dB less");
        }
        check(helper, before < dev.openchannel.signal.PanelPattern.boresightDb(),
                "all around it never reaches what a panel does ahead: " + before);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theStepsCoverTheBandButOneOfThemDoesNot(GameTestHelper helper) {
        for (int sections = 1; sections <= Collinear.MOST_SECTIONS; sections++) {
            int covered = 0, all = 0;
            for (int hundredths = 8_800; hundredths <= 10_800; hundredths += 5) {
                Frequency frequency = Frequency.ofHundredths(hundredths);
                check(helper, Collinear.cutFor(sections, frequency).carries(frequency),
                        sections + " sections can be set to " + frequency);
                all++;
                if (new Collinear(sections, Collinear.USUAL_CUT).carries(frequency)) covered++;
            }
            if (sections > 1) check(helper, covered < all / Math.sqrt(sections), sections + " sections only take a part: "
                    + covered + " of " + all);
        }
        Collinear three = new Collinear(3, Collinear.USUAL_CUT);
        check(helper, three.carries(Frequency.parse(three.lowest()).orElseThrow())
                && three.carries(Frequency.parse(three.highest()).orElseThrow()), "what the text promises works: "
                + three.lowest() + " to " + three.highest());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void outsideItsPartTheTowerRefusesAndOtherBandsDoNotNotice(GameTestHelper helper) {
        Antenna none = bare(16, Feeder.HARDLINE), tower = tower(3);
        check(helper, tower.passes(F) && !tower.passes(FAR_OFF), "it carries 98 and not 89");
        check(helper, tower.topElementDb(at(tower, 0), FAR_OFF) == 0.0, "and wins nothing there");
        for (Frequency other : List.of(AM, AVIATION)) {
            check(helper, tower.passes(other) && tower.gainDb(at(tower, 0), MODEL, other)
                    == none.gainDb(at(none, 0), MODEL, other), other + " is the same with and without");
        }
        Antenna mixed = tower.withPanels(List.of(Antenna.Panel.upright(90, 0)));
        check(helper, mixed.passes(FAR_OFF) && mixed.topElementDb(at(mixed, 0), F)
                == none.withPanels(mixed.panels()).topElementDb(at(none, 0), F), "with panels only the panels count");
        check(helper, !Relay.stillDescribes(List.of(none), List.of(none.withCollinear(new Collinear(2, 0))),
                Relay.Settings.DEFAULTS), "a relay from before it was built is built again");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void onAShipTheBeamTiltsWithTheTower(GameTestHelper helper) {
        Antenna lying = new Antenna(UUID.randomUUID(), Level.OVERWORLD, "", tower(3).role(), Vec3.ZERO, new Vec3(16, 0, 0),
                16, Set.of(), Set.of(), true, Feeder.HARDLINE, null, false, List.of(), tower(3).match(), false, false)
                .withCollinear(new Collinear(3, Collinear.USUAL_CUT));
        double beside = lying.topElementDb(lying.tip().add(0, 500, 0), F), along = lying.topElementDb(lying.tip().add(500, 0, 0), F);
        check(helper, beside > along + 15, "a tower on its side is strong up and down: " + beside + " against " + along);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void noPairWithCollinearsIsClearAcrossTheWorld(GameTestHelper helper) {
        double most = Double.NEGATIVE_INFINITY;
        for (Feeder feeder : Feeder.values()) {
            for (int height = 1; height <= AntennaMast.MOST_BLOCKS; height++) {
                Antenna one = bare(height, feeder).withCollinear(new Collinear(Collinear.MOST_SECTIONS, Collinear.USUAL_CUT));
                most = Math.max(most, one.gainDb(at(one, 0), MODEL, F));
            }
        }
        check(helper, most <= MODEL.mostGainPerEndDb() + 1e-9, "an end stays under the ceiling: " + most);
        double highest = 320 - HorizonTests.GROUND;
        double ground = HorizonTests.loss(SignalModel.MOST_A_HOP_MAY_REACH, highest, highest, HorizonTests.FM_WAVELENGTH);
        double margin = MODEL.marginDb(Vec3.ZERO, new Vec3(SignalModel.MOST_A_HOP_MAY_REACH, 0, 0), ground, 2 * most, F);
        check(helper, margin < 0, "the best two do not hear each other across the world: " + margin);
        helper.succeed();
    }

    private static void lattice(GameTestHelper helper, int height) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= height; i++) helper.setBlock(FOOT.above(i), cabled(LatticeCable.HARDLINE));
    }

    private static BlockState cabled(LatticeCable cable) {
        return ModBlocks.TEST_LATTICE.get().defaultBlockState().setValue(TestLatticeBlock.CABLE, cable);
    }

    private static Collinear built(GameTestHelper helper) {
        return AntennaStore.of(helper.getLevel()).snapshotOf(helper.absolutePos(FOOT)).collinear();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void sectionsStackAndTheTowerKnows(GameTestHelper helper) {
        lattice(helper, 4);
        BlockState section = ModBlocks.COLLINEAR.get().defaultBlockState().setValue(CollinearBlock.FACING, Direction.EAST);
        BlockPos base = helper.absolutePos(FOOT), first = base.above(2).east();
        AntennaStore store = AntennaStore.of(helper.getLevel());
        helper.runAfterDelay(2, () -> {
            check(helper, built(helper) == null, "a bare tower has none");
            for (int i = 0; i < Collinear.MOST_SECTIONS; i++) {
                check(helper, section.canSurvive(helper.getLevel(), first.above(i)), "section " + (i + 1) + " fits");
                helper.setBlock(FOOT.above(2 + i).east(), section);
                check(helper, new Collinear(i + 1, Collinear.USUAL_CUT).equals(built(helper)), "and counts: " + built(helper));
            }
            check(helper, !section.canSurvive(helper.getLevel(), first.above(Collinear.MOST_SECTIONS)), "it needs a lattice beside it");
            for (int i = 0; i < Collinear.MOST_SECTIONS; i++) {
                BlockState part = helper.getLevel().getBlockState(first.above(i));
                check(helper, part.getValue(CollinearBlock.DOWN) == i > 0 && part.getValue(CollinearBlock.UP) == i < 2, "the sections join: " + part);
            }
            check(helper, LatticeTower.panelPlace(helper.getLevel(), base.above(4)) == LatticeTower.PanelPlace.COUNTS,
                    "it says it works");

            Collinear turned = CollinearBlock.recut(helper.getLevel(), first.above(1), 1);
            check(helper, turned.equals(built(helper)) && turned.cut() == Collinear.USUAL_CUT + 1, "a click moves it up");
            for (int i = 0; i < Collinear.MOST_SECTIONS; i++) {
                check(helper, helper.getLevel().getBlockState(first.above(i)).getValue(CollinearBlock.CUT) == turned.cut(),
                        "all of it, section " + i);
            }
            CollinearBlock.recut(helper.getLevel(), first, -turned.cut() - 1);
            check(helper, built(helper).cut() == CollinearBlock.CUTS - 1, "and it goes round");

            store.checkAgain(base.getX() >> 4, base.getZ() >> 4, at -> {
                AntennaStore.Snapshot now = store.snapshotOf(at);
                return at.equals(base) ? new AntennaStore.Standing(3, Feeder.THIN)
                        : new AntennaStore.Standing(now.mastBlocks(), now.feeder(), now.panels());
            });
            check(helper, built(helper) != null, "a chunk load keeps it");
            AntennaStore back = AntennaStore.load(store.save(new CompoundTag(), null), null);
            check(helper, built(helper).equals(back.snapshotOf(base).collinear()), "and so does a save");

            helper.setBlock(FOOT.above(3), cabled(LatticeCable.NONE));
            check(helper, built(helper) == null && LatticeTower.panelPlace(helper.getLevel(), base.above(4))
                    == LatticeTower.PanelPlace.NOT_CABLED, "above a gap in the cable it does nothing and says so");
            helper.setBlock(FOOT.above(3), cabled(LatticeCable.HARDLINE));
            check(helper, built(helper).sections() == 3, "until the gap is closed");

            helper.setBlock(FOOT.above(5), ModBlocks.FM_DIPOLE.get());
            check(helper, store.snapshotOf(base).fmDipole() && !store.snapshotOf(base).outsideCollinear(FAR_OFF),
                    "with a dipole on top the dipole counts");
            helper.setBlock(FOOT.above(5), Blocks.AIR);
            helper.setBlock(FOOT.above(3).east(), Blocks.AIR);
            helper.runAfterDelay(2, () -> {
                check(helper, !helper.getBlockState(FOOT.above(4).east()).isAir(), "each section hangs by itself");
                check(helper, built(helper).sections() == 1, "but a gap leaves one: " + built(helper));
                helper.setBlock(FOOT.above(3).east(), section);
                check(helper, built(helper).sections() == 3, "and closing it makes three again: " + built(helper));
                helper.setBlock(FOOT.above(5), ModBlocks.FM_DIPOLE.get());
                AntennaLightning.destroy(helper.getLevel(), base);
                for (int i = 0; i <= 5; i++) check(helper, helper.getBlockState(FOOT.above(i)).isAir()
                        && helper.getBlockState(FOOT.above(i).east()).isAir(), "lightning takes all of it, block " + i);
                check(helper, helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                        new net.minecraft.world.phys.AABB(base).inflate(8)).isEmpty(), "and drops nothing");
                helper.succeed();
            });
        });
    }

    private static void click(GameTestHelper helper, ServerPlayer player, BlockPos at, ItemStack held) {
        BlockPos real = helper.absolutePos(at);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        Direction face = helper.getBlockState(at).getBlock() instanceof TestLatticeBlock ? Direction.EAST : Direction.UP;
        player.gameMode.useItemOn(player, helper.getLevel(), held, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(real).relative(face, 0.5), face, real, false));
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void clickingStacksWithASectionInHandAndTurnsWithout(GameTestHelper helper) {
        lattice(helper, 4);
        ServerPlayer player = FakePlayerFactory.getMinecraft(helper.getLevel());
        player.setPos(Vec3.atCenterOf(helper.absolutePos(FOOT.east(3))));
        helper.runAfterDelay(2, () -> {
            for (int i = 1; i <= Collinear.MOST_SECTIONS + 1; i++) {
                click(helper, player, i == 1 ? FOOT.above(1) : FOOT.above(i - 1).east(), new ItemStack(ModBlocks.COLLINEAR_ITEM.get()));
                if (i == 1) CollinearBlock.recut(helper.getLevel(), helper.absolutePos(FOOT.above(1).east()), -1);
                Collinear wanted = new Collinear(Math.min(i, Collinear.MOST_SECTIONS), Collinear.USUAL_CUT - 1);
                check(helper, wanted.equals(built(helper)), "section " + i + " goes on the side and takes the setting: " + built(helper));
            }
            check(helper, helper.getBlockState(FOOT.above(4).east()).isAir(), "a fourth section is refused");
            click(helper, player, FOOT.above(3).east(), ItemStack.EMPTY);
            check(helper, built(helper).cut() == Collinear.USUAL_CUT, "an empty hand steps up");
            player.setShiftKeyDown(true);
            click(helper, player, FOOT.above(2).east(), ItemStack.EMPTY);
            player.setShiftKeyDown(false);
            check(helper, built(helper).cut() == Collinear.USUAL_CUT - 1, "and sneaking steps down");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void theDraftingTableKnowsIt(GameTestHelper helper) {
        for (DraftAntenna kind : List.of(DraftAntenna.COLLINEAR_2, DraftAntenna.COLLINEAR_3)) {
            for (int hundredths = 8_800; hundredths <= 10_800; hundredths += 100) {
                Frequency frequency = Frequency.ofHundredths(hundredths);
                Antenna planned = DraftPin.at("", 0, 0).with(kind).on(frequency).standingOn(Level.OVERWORLD, 63);
                check(helper, kind.fits(frequency) && planned.passes(frequency) && planned.collinear().sections() == kind.sections(),
                        "a pin is set to its own frequency: " + frequency);
            }
        }
        for (int sections = 0; sections <= Collinear.MOST_SECTIONS; sections++) {
            Antenna antenna = bare(16, Feeder.HARDLINE).withCollinear(sections == 0 ? null : new Collinear(sections, 4));
            DraftTower tower = new DraftTower(antenna, List.of(Frequency.ofHundredths(10_600)), List.of());
            ByteBuf buffer = Unpooled.buffer();
            DraftPayloads.Towers.STREAM_CODEC.encode(buffer, new DraftPayloads.Towers(BlockPos.ZERO, List.of(tower)));
            DraftTower shown = DraftPayloads.Towers.STREAM_CODEC.decode(buffer).towers().getFirst();
            check(helper, !buffer.isReadable() && java.util.Objects.equals(shown.antenna().collinear(), antenna.collinear())
                    && shown.sends().equals(tower.sends()), sections + " sections reach the player");
            if (sections < 2) continue;
            Antenna copy = shown.copiedTo(DraftPin.at("", 0, 0)).standingOn(Level.OVERWORLD, 63);
            check(helper, copy.collinear().equals(antenna.collinear()), "and a copied tower gets the same one: " + copy);
        }
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aCollinearThatHangsTooLowSaysSo(GameTestHelper helper) {
        lattice(helper, 6);
        BlockState section = ModBlocks.COLLINEAR.get().defaultBlockState().setValue(CollinearBlock.FACING, Direction.EAST);
        helper.setBlock(FOOT.above(1).east(), section);
        var base = (dev.openchannel.block.AntennaBaseBlockEntity) helper.getBlockEntity(FOOT);
        check(helper, built(helper) == null && base.dipole() == dev.openchannel.signal.FmDipole.TOO_LOW, "too low: " + base.dipole());
        for (int i = 2; i <= 3; i++) helper.setBlock(FOOT.above(i).east(), section);
        check(helper, built(helper).sections() == 3 && base.dipole() == dev.openchannel.signal.FmDipole.WORKS,
                "its top end decides: " + built(helper));
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void bothDipolesWorkAndDropThemselves(GameTestHelper helper) {
        lattice(helper, 4);
        BlockPos top = FOOT.above(5), at = helper.absolutePos(top);
        for (var style : dev.openchannel.block.DipoleStyle.values()) {
            helper.setBlock(top, ModBlocks.FM_DIPOLE.get().defaultBlockState().setValue(dev.openchannel.block.FmDipoleBlock.STYLE, style));
            BlockState state = helper.getBlockState(top);
            check(helper, AntennaStore.of(helper.getLevel()).snapshotOf(helper.absolutePos(FOOT)).fmDipole(), style + " carries FM");
            var drops = net.minecraft.world.level.block.Block.getDrops(state, helper.getLevel(), at, null);
            check(helper, drops.size() == 1 && drops.getFirst().is(ModBlocks.dipoleItem(style)), style + " drops itself: " + drops);
            check(helper, state.getBlock().getCloneItemStack(helper.getLevel(), at, state).is(ModBlocks.dipoleItem(style)), "and is picked");
            helper.setBlock(top, Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void eachLookIsItsOwnItemAndOnlyJoinsItsOwnKind(GameTestHelper helper) {
        lattice(helper, 4);
        ServerPlayer player = FakePlayerFactory.getMinecraft(helper.getLevel());
        player.setPos(Vec3.atCenterOf(helper.absolutePos(FOOT.east(3))));
        var looks = dev.openchannel.block.CollinearStyle.values();
        for (var look : looks) {
            ItemStack other = new ItemStack(ModBlocks.collinearItem(looks[(look.ordinal() + 1) % looks.length]));
            for (int i = 1; i <= 3; i++) {
                BlockPos clicked = i == 1 ? FOOT.above(1) : FOOT.above(i - 1).east(), at = FOOT.above(i).east();
                if (i == 2) {
                    click(helper, player, clicked, other);
                    check(helper, helper.getBlockState(at).isAir(), look + " takes no other kind on top");
                }
                click(helper, player, clicked, new ItemStack(ModBlocks.collinearItem(look)));
                BlockState state = helper.getBlockState(at);
                check(helper, state.is(ModBlocks.COLLINEAR.get()) && state.getValue(CollinearBlock.STYLE) == look, look + " is placed: " + state);
                var drops = net.minecraft.world.level.block.Block.getDrops(state, helper.getLevel(), helper.absolutePos(at), null);
                check(helper, drops.size() == 1 && drops.getFirst().is(ModBlocks.collinearItem(look)), look + " drops itself: " + drops);
                check(helper, state.getBlock().getCloneItemStack(helper.getLevel(), helper.absolutePos(at), state)
                        .is(ModBlocks.collinearItem(look)), "and is picked");
            }
            check(helper, new Collinear(3, Collinear.USUAL_CUT).equals(built(helper)), look + " works like the others: " + built(helper));
            for (int i = 3; i >= 1; i--) helper.setBlock(FOOT.above(i).east(), Blocks.AIR);
        }
        helper.succeed();
    }
}
