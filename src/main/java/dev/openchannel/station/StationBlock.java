package dev.openchannel.station;

import com.mojang.serialization.MapCodec;
import dev.openchannel.rack.Controls;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.jetbrains.annotations.Nullable;

public class StationBlock extends BaseEntityBlock {
    public static final MapCodec<StationBlock> CODEC = simpleCodec(StationBlock::new);

    public static final net.minecraft.world.level.block.state.properties.DirectionProperty FACING =
            net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
    private static final java.util.Map<Direction, VoxelShape> SHAPES = shapes();

    public static java.util.function.BiConsumer<Controls.Place, Boolean> controlPresser = (place, sneaking) -> {};
    public static java.util.function.Consumer<Controls.Place> controlPressed = place -> {};

    public StationBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    private static java.util.Map<Direction, VoxelShape> shapes() {
        java.util.Map<Direction, VoxelShape> all = new java.util.EnumMap<>(Direction.class);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            VoxelShape shape = Shapes.empty();
            for (int deep = 0; deep < 16; deep++) {
                double tall = Math.min(StationFront.TALL, StationFront.LOW + StationFront.RISE * (deep + 0.5) / StationFront.RUN);
                shape = Shapes.or(shape, switch (facing) {
                    case SOUTH -> Block.box(0, 0, 15 - deep, 16, tall, 16 - deep);
                    case WEST -> Block.box(deep, 0, 0, deep + 1, tall, 16);
                    case EAST -> Block.box(15 - deep, 0, 0, 16 - deep, tall, 16);
                    default -> Block.box(0, 0, deep, 16, tall, deep + 1);
                });
            }
            all.put(facing, shape);
        }
        return all;
    }

    @Override
    protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos,
                                  net.minecraft.world.phys.shapes.CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Nullable
    @Override
    public <T extends BlockEntity> net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(
            Level level, BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type,
                dev.openchannel.registry.ModBlocks.STATION_BLOCK_ENTITY.get(), StationBlockEntity::serverTick);
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Load.class, event -> {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            if (!(event.getChunk() instanceof LevelChunk chunk)) return;
            StationStore.of(level.getServer()).checkAgain(level.dimension(), chunk.getPos().x, chunk.getPos().z,
                    station -> chunk.getBlockEntity(station.at()) instanceof StationBlockEntity here
                            && station.id().equals(here.stationId()));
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
        Controls.Place control = Controls.at(level, pos, hit.getDirection(), hit.getLocation(), player.getEyePosition());
        if (control == null) return InteractionResult.PASS;
        if (level.isClientSide) controlPresser.accept(control, player.isShiftKeyDown());
        else if (level.getBlockEntity(pos) instanceof StationBlockEntity station) station.remeasure();
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!state.is(now.getBlock()) && level.getBlockEntity(pos) instanceof StationBlockEntity station) {
            station.erase();
        }
        super.onRemove(state, level, pos, now, moved);
        if (!state.is(now.getBlock()) && level instanceof net.minecraft.server.level.ServerLevel server) {
            dev.openchannel.rack.RackModuleStore.of(server).dropWires(pos, wire -> wire.fromStation(pos));
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StationBlockEntity(pos, state);
    }
}
