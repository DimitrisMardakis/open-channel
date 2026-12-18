package dev.openchannel.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import org.patryk3211.powergrid.electricity.wire.BlockWireEndpoint;
import org.patryk3211.powergrid.electricity.wire.BaseWireEntity;
import org.patryk3211.powergrid.electricity.wire.HangingWireEntity;
import org.patryk3211.powergrid.electricity.wire.WireItem;
import org.patryk3211.powergrid.electricity.deviceconnector.DeviceConnectorBlock;
import org.patryk3211.powergrid.electricity.wire.powercord.AutoCordEndpoint;
import org.patryk3211.powergrid.electricity.wire.powercord.CordEntity;
import org.patryk3211.powergrid.electricity.wire.powercord.ICordEndpoint;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

//builds power grid wiring in tests: only call it once PowerGridSupport.isEnabled()
final class PowerGridTestKit {
    private PowerGridTestKit() {}

    static void deviceConnector(GameTestHelper helper, BlockPos at, Direction towards) {
        BlockState state = BuiltInRegistries.BLOCK
                .get(ResourceLocation.fromNamespaceAndPath("powergrid", "device_connector")).defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) state = state.setValue(BlockStateProperties.FACING, towards);
        helper.setBlock(at, state);
    }

    //what power grid checks when a connector is placed, and on every neighbour update after
    static boolean connectorHolds(GameTestHelper helper, BlockPos at) {
        return helper.getBlockState(at).canSurvive(helper.getLevel(), helper.absolutePos(at));
    }

    static boolean wire(GameTestHelper helper, BlockPos a, BlockPos b) {
        ItemStack wire = new ItemStack(BuiltInRegistries.ITEM
                .get(ResourceLocation.fromNamespaceAndPath("powergrid", "wire")), 64);
        BlockWireEndpoint from = new BlockWireEndpoint(helper.absolutePos(a), 0);
        BlockWireEndpoint to = new BlockWireEndpoint(helper.absolutePos(b), 0);
        FakePlayer player = FakePlayerFactory.getMinecraft(helper.getLevel());
        player.setGameMode(GameType.CREATIVE);
        BaseWireEntity made = WireItem.connect(helper.getLevel(), wire, player, from, to).getObject();
        if (made == null) made = HangingWireEntity.create(helper.getLevel(), from, to, wire, null);
        if (made == null) return false;
        if (!made.isAddedToLevel()) helper.getLevel().addFreshEntity(made);
        return true;
    }

    static boolean cord(GameTestHelper helper, BlockPos a, BlockPos b) {
        ItemStack cord = new ItemStack(BuiltInRegistries.ITEM
                .get(ResourceLocation.fromNamespaceAndPath("powergrid", "copper_cord")), 64);
        ICordEndpoint from = plugOf(helper, a, cord), to = plugOf(helper, b, cord);
        if (from == null || to == null) return false;
        CordEntity made = CordEntity.create(helper.getLevel(), from, to, cord, null);
        if (made == null) return false;
        if (!made.isAddedToLevel()) helper.getLevel().addFreshEntity(made);
        return true;
    }

    private static ICordEndpoint plugOf(GameTestHelper helper, BlockPos connector, ItemStack cord) {
        BlockPos at = helper.absolutePos(connector);
        BlockState state = helper.getLevel().getBlockState(at);
        if (!(state.getBlock() instanceof DeviceConnectorBlock block)) return null;
        Direction facing = state.getValue(BlockStateProperties.FACING);
        FakePlayer player = FakePlayerFactory.getMinecraft(helper.getLevel());
        player.setItemInHand(InteractionHand.MAIN_HAND, cord);
        Vec3 hit = Vec3.atCenterOf(at);
        ICordEndpoint plug = block.getEndpoint(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(hit, facing.getOpposite(), at, false)));
        return plug != null ? plug : new AutoCordEndpoint(at, 0, 1, hit, facing.getOpposite());
    }
}
