package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.block.YagiBlock;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SneakClickTests {
    private static final BlockPos AT = new BlockPos(1, 2, 1);

    private static ServerPlayer player(GameTestHelper helper, ItemStack main, ItemStack off) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new com.mojang.authlib.GameProfile(UUID.randomUUID(), "sneaks"));
        player.setPos(Vec3.atCenterOf(helper.absolutePos(AT)).add(0, 0, -2));
        player.setItemInHand(InteractionHand.MAIN_HAND, main);
        player.setItemInHand(InteractionHand.OFF_HAND, off);
        player.setShiftKeyDown(true);
        return player;
    }

    private static void click(GameTestHelper helper, ServerPlayer player, double across, double up) {
        BlockPos real = helper.absolutePos(AT);
        player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(new Vec3(real.getX() + across, real.getY() + up, real.getZ()), Direction.NORTH, real, false));
    }

    private static boolean takesItOut(GameTestHelper helper, ItemStack main, ItemStack off) {
        helper.setBlock(AT, ModBlocks.EQUIPMENT_RACK.get().defaultBlockState().setValue(RackBlock.FACING, Direction.NORTH));
        RackBlockEntity rack = helper.getBlockEntity(AT);
        rack.removeAt(0);
        check(helper, rack.insert(0, new ItemStack(ModItems.LANDLINE_RACK.get())), "a landline rack goes in");
        ServerPlayer player = player(helper, main, off);
        for (double up = 0.05; up < 1; up += 0.1) {
            for (double across = 0.05; across < 1; across += 0.1) {
                click(helper, player, across, up);
                if (!rack.moduleAt(0).isEmpty()) continue;
                check(helper, player.getInventory().contains(new ItemStack(ModItems.LANDLINE_RACK.get())), "the player has it");
                return true;
            }
        }
        return false;
    }

    @GameTest(template = "empty")
    public static void aModuleComesOutWhateverIsInTheOffhand(GameTestHelper helper) {
        for (ItemStack off : List.of(ItemStack.EMPTY, new ItemStack(Items.TORCH), new ItemStack(Items.SHIELD),
                new ItemStack(ModItems.PATCH_CABLE.get()), new ItemStack(ModItems.LANDLINE_RACK.get()))) {
            check(helper, takesItOut(helper, ItemStack.EMPTY, off.copy()), "it comes out with " + off + " in the offhand");
        }
        check(helper, !takesItOut(helper, new ItemStack(Items.STICK), ItemStack.EMPTY), "but not with something in the main hand");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theOtherSneakClicksWorkToo(GameTestHelper helper) {
        ServerPlayer player = player(helper, ItemStack.EMPTY, new ItemStack(Items.TORCH));
        helper.setBlock(AT, ModBlocks.TEST_LATTICE.get().defaultBlockState().setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE));
        click(helper, player, 0.5, 0.5);
        check(helper, helper.getBlockState(AT).getValue(TestLatticeBlock.CABLE) == LatticeCable.NONE, "the cable comes off a lattice");

        player = player(helper, ItemStack.EMPTY, new ItemStack(Items.TORCH));
        helper.setBlock(AT, ModBlocks.YAGI.get().defaultBlockState());
        int cut = helper.getBlockState(AT).getValue(YagiBlock.CUT);
        click(helper, player, 0.5, 0.5);
        check(helper, helper.getBlockState(AT).getValue(YagiBlock.CUT) != cut, "a Yagi changes its frequency");
        check(helper, player.getOffhandItem().is(Items.TORCH), "and the torch is still in the hand");
        helper.succeed();
    }
}
