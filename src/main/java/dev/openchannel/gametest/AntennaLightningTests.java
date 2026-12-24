package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.StrapSide;
import dev.openchannel.block.SurgeProtectionBlock;
import dev.openchannel.block.SurgeStyle;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.radio.AntennaLightning;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AntennaLightningTests {
    private AntennaLightningTests() {}

    private static final BlockPos FOOT = new BlockPos(2, 1, 2);

    private static void build(GameTestHelper helper) {
        helper.setBlock(FOOT, ModBlocks.ANTENNA_BASE.get());
        BlockState lattice = ModBlocks.TEST_LATTICE.get().defaultBlockState()
                .setValue(TestLatticeBlock.CABLE, LatticeCable.SHIELDED);
        for (int y = 1; y <= 5; y++) helper.setBlock(FOOT.above(y), lattice);
    }

    @GameTest(template = "empty")
    public static void lightningDestroysAnUnprotectedAntenna(GameTestHelper helper) {
        build(helper);
        BlockPos base = helper.absolutePos(FOOT);
        AntennaLightning.strike(helper.getLevel(), base, true);
        check(helper, helper.getLevel().getBlockState(base).isAir(), "lightning takes the antenna base away");
        check(helper, helper.getLevel().getBlockState(base.above(3)).isAir(), "and the tower with it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void surgeProtectionSavesAnAntennaFromLightning(GameTestHelper helper) {
        build(helper);
        BlockPos base = helper.absolutePos(FOOT);
        for (SurgeStyle style : SurgeStyle.values()) {
            helper.setBlock(FOOT.west(), ModBlocks.SURGE_PROTECTOR.get().defaultBlockState()
                    .setValue(SurgeProtectionBlock.STYLE, style));
            AntennaLightning.strike(helper.getLevel(), base, true);
            check(helper, !helper.getLevel().getBlockState(base).isAir(), "the antenna base stays with " + style);
            check(helper, !helper.getLevel().getBlockState(base.above(3)).isAir(), "the tower stays with " + style);
        }
        helper.succeed();
    }

    private static BlockState place(GameTestHelper helper, BlockPos where, Item item) {
        return place(helper, where, item, Direction.SOUTH);
    }

    private static BlockState place(GameTestHelper helper, BlockPos where, Item item, Direction looking) {
        BlockPos at = helper.absolutePos(where);
        helper.setBlock(where.below(), Blocks.STONE);
        helper.setBlock(where, Blocks.AIR);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setYRot(looking.toYRot());
        ItemStack stack = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(at.getBottomCenter(), Direction.UP, at.below(), false)));
        return helper.getBlockState(where);
    }

    @GameTest(template = "empty")
    public static void everySurgeProtectorHasItsOwnItem(GameTestHelper helper) {
        Set<String> names = new HashSet<>();
        BlockPos at = helper.absolutePos(FOOT);
        for (SurgeStyle style : SurgeStyle.values()) {
            Item item = ModBlocks.surgeItem(style);
            BlockState state = place(helper, FOOT, item);
            check(helper, state.is(ModBlocks.SURGE_PROTECTOR.get())
                    && state.getValue(SurgeProtectionBlock.STYLE) == style, style + " places its own look");
            check(helper, state.getValue(SurgeProtectionBlock.STRAP) == StrapSide.NONE, style + " has no strap without a base");
            List<ItemStack> drops = Block.getDrops(state, helper.getLevel(), at, null);
            check(helper, drops.size() == 1 && drops.getFirst().is(item), style + " drops itself");
            check(helper, !state.requiresCorrectToolForDrops(), style + " drops without a special tool");
            check(helper, state.getBlock().getCloneItemStack(helper.getLevel(), at, state).is(item), style + " is picked as itself");
            names.add(item.getDescriptionId());
        }
        check(helper, names.size() == 3, "each look has its own name");
        check(helper, ModBlocks.SURGE_PROTECTOR.get().asItem() == ModBlocks.SURGE_PROTECTOR_ITEM.get(),
                "the block still stands for the post");
        helper.succeed();
    }

    private static void strapGoes(GameTestHelper helper, Direction side, String when) {
        BlockState state = helper.getBlockState(FOOT);
        check(helper, state.getValue(SurgeProtectionBlock.STRAP).side() == side, when + ": the strap goes to " + side);
    }

    @GameTest(template = "empty")
    public static void theStrapTurnsToTheBase(GameTestHelper helper) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos base = FOOT.relative(side);
            BlockPos other = FOOT.relative(side.getOpposite());
            helper.setBlock(base, ModBlocks.ANTENNA_BASE.get());
            place(helper, FOOT, ModBlocks.SURGE_PROTECTOR_ITEM.get());
            strapGoes(helper, side, "placed next to a base at " + side);
            helper.setBlock(base, Blocks.AIR);
            strapGoes(helper, null, "base gone from " + side);
            helper.setBlock(base, ModBlocks.ANTENNA_BASE.get());
            strapGoes(helper, side, "base placed later at " + side);
            helper.setBlock(other, ModBlocks.ANTENNA_BASE.get());
            strapGoes(helper, side, "a second base does not take it from " + side);
            helper.setBlock(base, Blocks.AIR);
            strapGoes(helper, side.getOpposite(), "the second base gets it after " + side);
            helper.setBlock(other, Blocks.AIR);
        }
        helper.setBlock(FOOT.above(), ModBlocks.ANTENNA_BASE.get());
        strapGoes(helper, null, "a base on top");
        check(helper, SurgeProtectionBlock.beside(helper.getLevel(), helper.absolutePos(FOOT.above())), "it still protects a base on top");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theDoorFacesWhoeverPlacedIt(GameTestHelper helper) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos base = FOOT.relative(side);
            for (Direction looking : Direction.Plane.HORIZONTAL) {
                helper.setBlock(base, ModBlocks.ANTENNA_BASE.get());
                BlockState state = place(helper, FOOT, ModBlocks.SURGE_PROTECTOR_CABINET_ITEM.get(), looking);
                String when = "base at " + side + ", looking " + looking;
                check(helper, state.getValue(SurgeProtectionBlock.FACING) == looking.getOpposite(), when + ": the door faces the player");
                strapGoes(helper, side, when);
                helper.setBlock(base, Blocks.AIR);
                check(helper, helper.getBlockState(FOOT).getValue(SurgeProtectionBlock.FACING) == looking.getOpposite(),
                        when + ": the door stays when the base goes");
            }
        }
        helper.succeed();
    }
}
