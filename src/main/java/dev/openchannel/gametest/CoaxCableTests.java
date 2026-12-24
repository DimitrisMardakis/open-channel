package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.item.PatchCableItem;
import dev.openchannel.item.TestCableItem;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CoaxCableTests {
    private static final BlockPos CABINET = new BlockPos(0, 1, 0);
    private static final BlockPos RACK = new BlockPos(0, 2, 0);
    private static final BlockPos FOOT = new BlockPos(3, 1, 3);
    private static final BlockPos FOOT_TWO = new BlockPos(3, 1, 1);
    private static final int BLOCKS = 6;

    private CoaxCableTests() {}

    private static void tower(GameTestHelper helper, BlockPos foot) {
        helper.setBlock(foot, ModBlocks.ANTENNA_BASE.get());
        for (int i = 1; i <= 4; i++) {
            helper.setBlock(foot.above(i), ModBlocks.TEST_LATTICE.get().defaultBlockState()
                    .setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE));
        }
    }

    private static Cabling.ModulePort jack(GameTestHelper helper, BlockPos rack, String name) {
        var ports = LandlineRack.behaviour().ports();
        for (int i = 0; i < ports.size(); i++) {
            if (ports.get(i).name().equals(name)) {
                return new Cabling.ModulePort(new ModuleNode.Id(helper.absolutePos(rack), 0), i);
            }
        }
        throw new IllegalArgumentException(name);
    }

    private static Cabling.Base base(GameTestHelper helper, BlockPos foot) {
        return new Cabling.Base(helper.absolutePos(foot));
    }

    private static Antenna.Cabled cabled(GameTestHelper helper, BlockPos foot) {
        return ((AntennaBaseBlockEntity) helper.getBlockEntity(foot)).cabled();
    }

    private static void lay(GameTestHelper helper, Cabling.Plug from, Cabling.Plug to, Feeder tier,
                            Cabling.Result wanted, String what) {
        Cabling.Result got = Cabling.layCoax(helper.getLevel(), from, to, tier, BLOCKS);
        check(helper, got == wanted, what + ": " + got);
    }

    private static RackModuleStore store(GameTestHelper helper) {
        return RackModuleStore.of(helper.getLevel());
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void everyTierJoinsTheBaseAndChargesItsOwnLoss(GameTestHelper helper) {
        tower(helper, FOOT);
        Checks.mainframe(helper, CABINET);
        Checks.landlineRack(helper, RACK);
        helper.runAfterDelay(10, () -> {
            UUID site = MainframeBlock.siteIdAt(helper.getLevel().dimension(), helper.absolutePos(CABINET));
            check(helper, cabled(helper, FOOT) == null, "with no cable the base is on no site");
            for (Feeder tier : new Feeder[]{Feeder.THIN, Feeder.SHIELDED, Feeder.HARDLINE}) {
                lay(helper, jack(helper, RACK, "Coax"), base(helper, FOOT), tier, Cabling.Result.DONE, "coax goes in");
                Antenna.Cabled wired = cabled(helper, FOOT);
                check(helper, new Antenna.Cabled(site, tier, BLOCKS).equals(wired), "on the site, on its tier: " + wired);
                check(helper, wired != null && wired.lossDb() == tier.lossDb(BLOCKS), "at a landline's loss per block");
                check(helper, helper.absolutePos(FOOT).equals(LandlineRack.bound(
                        ((RackBlockEntity) helper.getBlockEntity(RACK)).moduleAt(0))), "and the rack knows its base");
                check(helper, new Cabling.Coax(tier, BLOCKS).equals(
                        Cabling.unplugCoax(helper.getLevel(), base(helper, FOOT))), "it all comes back out");
                check(helper, cabled(helper, FOOT) == null, "which takes the base off the site");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void coaxOnlyGoesFromAFreeCoaxJackToAFreeBase(GameTestHelper helper) {
        tower(helper, FOOT);
        tower(helper, FOOT_TWO);
        Checks.mainframe(helper, CABINET);
        Checks.landlineRack(helper, RACK);
        helper.runAfterDelay(10, () -> {
            Cabling.ModulePort coax = jack(helper, RACK, "Coax"), rf = jack(helper, RACK, "RF");
            Cabling.Base one = base(helper, FOOT), two = base(helper, FOOT_TWO);
            lay(helper, rf, one, Feeder.THIN, Cabling.Result.COAX_SIDES, "not from the RF jack");
            lay(helper, one, two, Feeder.THIN, Cabling.Result.COAX_SIDES, "nor base to base");
            lay(helper, one, one, Feeder.THIN, Cabling.Result.SAME_PLUG, "nor to itself");
            lay(helper, coax, new Cabling.Base(one.at().offset(Antenna.Cabled.MOST_RUN_BLOCKS + 10, 0, 0)), Feeder.THIN, Cabling.Result.COAX_TOO_LONG,
                    "nor too far");
            lay(helper, one, coax, Feeder.SHIELDED, Cabling.Result.DONE, "either end can come first");
            lay(helper, coax, two, Feeder.THIN, Cabling.Result.PORT_IN_USE, "one base per rack");
            check(helper, Cabling.unplug(helper.getLevel(), one) == 0 && cabled(helper, FOOT) != null,
                    "a patch cable in hand does not pull coax");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 200)
    public static void coaxLaidBeforeTheMainframeWaitsForIt(GameTestHelper helper) {
        tower(helper, FOOT);
        Checks.landlineRack(helper, RACK);
        helper.onEachTick(() -> Checks.feed(helper, CABINET));
        helper.runAfterDelay(10, () -> {
            lay(helper, jack(helper, RACK, "Coax"), base(helper, FOOT), Feeder.HARDLINE, Cabling.Result.DONE,
                    "a rack on no site takes coax");
            check(helper, cabled(helper, FOOT) == null, "which does nothing yet");
            helper.setBlock(CABINET, ModBlocks.MAINFRAME.get());
            helper.runAfterDelay(30, () -> {
                check(helper, cabled(helper, FOOT) != null && Checks.onCoax(helper, FOOT, RACK), "a mainframe picks it up");
                helper.setBlock(CABINET, Blocks.AIR);
                helper.runAfterDelay(30, () -> {
                    check(helper, cabled(helper, FOOT) == null, "it is off again without one");
                    check(helper, store(helper).coaxAt(helper.absolutePos(FOOT)) != null, "but the cable stays plugged in");
                    helper.setBlock(FOOT, Blocks.AIR);
                    check(helper, store(helper).coaxAt(helper.absolutePos(FOOT)) == null, "until its base is gone");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void coaxAndItsTierSurviveASave(GameTestHelper helper) {
        tower(helper, FOOT);
        Checks.mainframe(helper, CABINET);
        Checks.landlineRack(helper, RACK);
        helper.runAfterDelay(10, () -> {
            lay(helper, jack(helper, RACK, "Coax"), base(helper, FOOT), Feeder.SHIELDED, Cabling.Result.DONE, "coax");
            var registries = helper.getLevel().registryAccess();
            RackModuleStore loaded = RackModuleStore.load(store(helper).save(new CompoundTag(), registries), registries);
            check(helper, store(helper).coaxAt(helper.absolutePos(FOOT)).equals(loaded.coaxAt(helper.absolutePos(FOOT))),
                    "the same cable comes back");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void coaxTakesACablePerBlockAndGivesThemAllBack(GameTestHelper helper) {
        tower(helper, FOOT);
        Checks.mainframe(helper, CABINET);
        RackBlockEntity rack = Checks.landlineRack(helper, RACK);
        helper.runAfterDelay(10, () -> {
            Player player = helper.makeMockPlayer(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.TEST_CABLE_SHIELDED.get(), 2));
            player.getInventory().setItem(20, new ItemStack(ModItems.TEST_CABLE_SHIELDED.get(), BLOCKS - 3));
            Direction back = RackFace.socketSide(rack.getBlockState().getValue(RackBlock.FACING));
            BlockPos at = helper.absolutePos(RACK), foot = helper.absolutePos(FOOT);
            Vec3 onJack = RackFace.portPoint(at, back, 0,
                    LandlineRack.behaviour().ports().get(jack(helper, RACK, "Coax").port()), 0);
            use(player, new BlockHitResult(onJack, back, at, false));
            check(helper, PatchCableItem.pending(player.getMainHandItem()) != null, "the first click plugs one end in");
            use(player, new BlockHitResult(Vec3.atCenterOf(foot), Direction.UP, foot, false));
            check(helper, cabled(helper, FOOT) == null && carried(player) == BLOCKS - 1, "one cable short lays nothing");
            check(helper, PatchCableItem.pending(player.getMainHandItem()) != null, "and leaves the first end in");
            player.getInventory().setItem(21, new ItemStack(ModItems.TEST_CABLE_SHIELDED.get(), 3));
            use(player, new BlockHitResult(Vec3.atCenterOf(foot), Direction.UP, foot, false));
            check(helper, carried(player) == 2, "it uses a cable per block, from every stack: " + carried(player));
            check(helper, cabled(helper, FOOT) != null && cabled(helper, FOOT).cable() == Feeder.SHIELDED, "and joins them");
            player.setItemInHand(InteractionHand.MAIN_HAND, TestCableItem.of(Feeder.THIN));
            player.setShiftKeyDown(true);
            use(player, new BlockHitResult(Vec3.atCenterOf(foot), Direction.UP, foot, false));
            check(helper, carried(player) == 2 + BLOCKS,
                    "pulling it with another tier in hand still gives back every shielded one");
            check(helper, cabled(helper, FOOT) == null, "and parts them");
            helper.succeed();
        });
    }

    private static int carried(Player player) {
        return player.getInventory().countItem(ModItems.TEST_CABLE_SHIELDED.get());
    }

    private static void use(Player player, BlockHitResult hit) {
        player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
    }
}
