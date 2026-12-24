package dev.openchannel.block;

import dev.openchannel.registry.ModBlocks;
import com.mojang.serialization.MapCodec;
import dev.openchannel.signal.AntennaMatch;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class AntennaBaseBlock extends BaseEntityBlock {
    public static final MapCodec<AntennaBaseBlock> CODEC = simpleCodec(AntennaBaseBlock::new);
    public static final EnumProperty<BaseStyle> STYLE = EnumProperty.create("style", BaseStyle.class);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape LEG_SHAPES = Shapes.or(
            Block.box(2, 4, 2, 4, 16, 4),
            Block.box(12, 4, 2, 14, 16, 4),
            Block.box(2, 4, 12, 4, 16, 14),
            Block.box(12, 4, 12, 14, 16, 14)
    );
    private static final VoxelShape CONCRETE = Shapes.or(Block.box(0, 0, 0, 16, 3.4, 16), Block.box(1, 3.4, 1, 15, 4, 15),
            LEG_SHAPES);
    private static final VoxelShape ROUND = Shapes.or(Block.box(1, 0, 1, 15, 4, 15), LEG_SHAPES);
    private static final VoxelShape CABINET = Shapes.or(Block.box(0, 0, 0, 16, 1.4, 16), Block.box(1, 1.4, 1, 15, 12, 15), LEG_SHAPES);
    private static final Map<BlockState, VoxelShape> SHAPES = new ConcurrentHashMap<>();

    public AntennaBaseBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(STYLE, BaseStyle.CONCRETE).setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(STYLE, FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public net.minecraft.world.item.ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader level, BlockPos pos, BlockState state) {
        return new net.minecraft.world.item.ItemStack(ModBlocks.baseItem(state.getValue(STYLE)));
    }

    public static Direction socketSide(BlockGetter level, BlockPos at, BlockPos toward) {
        BlockState state = level.getBlockState(at);
        if (state.getBlock() instanceof AntennaBaseBlock) return state.getValue(FACING);
        return toward.getZ() > at.getZ() ? Direction.SOUTH : Direction.NORTH;
    }

    private static VoxelShape shapeOf(BlockState state) {
        return SHAPES.computeIfAbsent(state, AntennaBaseBlock::makeShape);
    }

    private static VoxelShape makeShape(BlockState state) {
        VoxelShape body = switch (state.getValue(STYLE)) {
            case CONCRETE -> CONCRETE;
            case ROUND -> ROUND;
            case CABINET -> CABINET;
        };
        return Shapes.or(body, switch (state.getValue(FACING)) {
            case SOUTH -> Block.box(6, 4, 3, 10, 8, 16);
            case WEST -> Block.box(0, 4, 6, 13, 8, 10);
            case EAST -> Block.box(3, 4, 6, 16, 8, 10);
            default -> Block.box(6, 4, 0, 10, 8, 13);
        });
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapeOf(state);
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return shapeOf(state);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AntennaBaseBlockEntity(pos, state);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbour, BlockPos from,
                                   boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighbour, from, movedByPiston);
        if (level.isClientSide) return;
        if (level.getBlockEntity(pos) instanceof AntennaBaseBlockEntity base) base.remeasure();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        boolean gone = !now.is(state.getBlock());
        net.minecraft.core.BlockPos freed = null;
        if (gone && level instanceof net.minecraft.server.level.ServerLevel server) {
            dev.openchannel.rack.RackModuleStore store = dev.openchannel.rack.RackModuleStore.of(server);
            dev.openchannel.rack.RackModuleStore.Feed feed = store.feedOf(pos);
            if (feed != null) freed = feed.landlineRack().rack();
        }
        super.onRemove(state, level, pos, now, moving);
        if (gone && level instanceof net.minecraft.server.level.ServerLevel server) {
            dev.openchannel.radio.AntennaStore.of(server).forget(pos);
            dev.openchannel.rack.RackModuleStore.of(server).forgetAntenna(pos);
            if (freed != null) Landline.networkChangedAt(level, freed);
        }
    }

    @Override
    protected net.minecraft.world.ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack held,
                                                                   BlockState state, Level level, BlockPos pos,
                                                                   Player player,
                                                                   net.minecraft.world.InteractionHand hand,
                                                                   BlockHitResult hit) {
        if (!(held.getItem() instanceof dev.openchannel.item.PatchCableItem)) {
            return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        held.useOn(new net.minecraft.world.item.context.UseOnContext(player, hand, hit));
        return net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof AntennaBaseBlockEntity base)) return InteractionResult.PASS;
        if (!level.isClientSide) {
            Component message = base.height() == 0
                    ? Component.translatable("message.openchannel.antenna_base_no_tower")
                    : Component.translatable("message.openchannel.antenna_base_tower", base.height(),
                            Component.translatable(base.feeder().translationKey()));
            player.displayClientMessage(message, true);
            AntennaMatch match = base.match();
            if (base.branches().stream().anyMatch(branch -> branch.match() != AntennaMatch.NONE)) {
                player.displayClientMessage(Component.translatable("message.openchannel.antenna_base_branches",
                        Component.translatable(base.branches().get(0).match().translationKey()),
                        Component.translatable(base.branches().get(1).match().translationKey())), true);
            } else if (match != AntennaMatch.NONE) {
                player.displayClientMessage(Component.translatable("message.openchannel.antenna_base_match",
                        Component.translatable(match.translationKey())), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
