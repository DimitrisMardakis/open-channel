package dev.openchannel.draft;

import com.mojang.serialization.MapCodec;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class DraftingTableBlock extends BaseEntityBlock {
    public static final MapCodec<DraftingTableBlock> CODEC = simpleCodec(DraftingTableBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<Half> HALF = EnumProperty.create("half", Half.class);
    private static final double TOO_HIGH_TO_STEP_ON = 10;
    private static final double TILT = Math.toRadians(22.5);
    private static final double HINGE_HEIGHT = 9, HINGE_DEPTH = 1.2;
    private static final double[][] BOARD_SIDE = {{8.2, 0.8}, {9.3, 0.8}, {9.3, 16}, {8.2, 16}};
    private static final Map<Direction, Map<Half, VoxelShape>> OUTLINES = shapes(0);
    private static final Map<Direction, Map<Half, VoxelShape>> COLLISIONS = shapes(TOO_HIGH_TO_STEP_ON);

    public enum Half implements StringRepresentable {
        LEFT, RIGHT;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        public Half other() {
            return this == LEFT ? RIGHT : LEFT;
        }
    }

    public DraftingTableBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, Half.LEFT));
    }

    private static Map<Direction, Map<Half, VoxelShape>> shapes(double lowestTop) {
        Map<Direction, Map<Half, VoxelShape>> all = new EnumMap<>(Direction.class);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            Map<Half, VoxelShape> halves = new EnumMap<>(Half.class);
            for (Half half : Half.values()) halves.put(half, shape(facing, half, lowestTop));
            all.put(facing, halves);
        }
        return all;
    }

    private static VoxelShape shape(Direction facing, Half half, double lowestTop) {
        double leg = half == Half.LEFT ? 13 : 2;
        VoxelShape shape = Shapes.or(turned(facing, leg - 0.3, 0, 1.2, leg + 1.3, 0.8, 15),
                turned(facing, leg, 0.8, 3.2, leg + 1, 9, 4.2), turned(facing, leg, 0.8, 12.2, leg + 1, 12.7, 13.2));
        double slope = Math.tan(TILT);
        for (int deep = 0; deep < 15; deep++) {
            double under = 7.6 + slope * deep, top = 9.3 + slope * deep;
            shape = Shapes.or(shape, turned(facing, 0, under, deep + 0.5, 16, Math.max(top, lowestTop), deep + 1.5));
        }
        return shape.optimize();
    }

    private static VoxelShape turned(Direction facing, double x, double y, double z, double toX, double toY, double toZ) {
        return switch (facing) {
            case SOUTH -> box(16 - toX, y, 16 - toZ, 16 - x, toY, 16 - z);
            case WEST -> box(z, y, 16 - toX, toZ, toY, 16 - x);
            case EAST -> box(16 - toZ, y, x, 16 - z, toY, toX);
            default -> box(x, y, z, toX, toY, toZ);
        };
    }

    public static Direction towardsOther(BlockState state) {
        Direction right = state.getValue(FACING).getCounterClockWise();
        return state.getValue(HALF) == Half.LEFT ? right : right.getOpposite();
    }

    private static BlockPos planPos(BlockState state, BlockPos pos) {
        return state.getValue(HALF) == Half.LEFT ? pos : pos.relative(towardsOther(state));
    }

    public static List<Vec3> boardSide(BlockState state, BlockPos pos, boolean rightEnd) {
        Direction facing = state.getValue(FACING);
        Vec3 end = Vec3.atBottomCenterOf(planPos(state, pos)).relative(facing, 0.5)
                .relative(facing.getCounterClockWise(), rightEnd ? 1.5 : -0.5);
        return Arrays.stream(BOARD_SIDE).map(corner -> {
            double up = corner[0] - HINGE_HEIGHT, deep = corner[1] - HINGE_DEPTH;
            double height = HINGE_HEIGHT + up * Math.cos(TILT) + deep * Math.sin(TILT);
            double depth = HINGE_DEPTH + deep * Math.cos(TILT) - up * Math.sin(TILT);
            return end.add(0, height / 16, 0).relative(facing, -depth / 16);
        }).toList();
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HALF);
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
        BlockPos other = context.getClickedPos().relative(towardsOther(state));
        Level level = context.getLevel();
        return level.getBlockState(other).canBeReplaced(context) && level.getWorldBorder().isWithinBounds(other)
                && !level.isOutsideBuildHeight(other) ? state : null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide) return;
        level.setBlock(pos.relative(towardsOther(state)), state.setValue(HALF, Half.RIGHT), Block.UPDATE_ALL);
        level.blockUpdated(pos, Blocks.AIR);
        state.updateNeighbourShapes(level, pos, Block.UPDATE_ALL);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbour, LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        if (side != towardsOther(state)) return super.updateShape(state, side, neighbour, level, pos, neighbourPos);
        boolean whole = neighbour.is(this) && neighbour.getValue(FACING) == state.getValue(FACING)
                && neighbour.getValue(HALF) == state.getValue(HALF).other();
        return whole ? state : Blocks.AIR.defaultBlockState();
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) return state;
        return state.rotate(mirror.getRotation(state.getValue(FACING))).setValue(HALF, state.getValue(HALF).other());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINES.get(state.getValue(FACING)).get(state.getValue(HALF));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return COLLISIONS.get(state.getValue(FACING)).get(state.getValue(HALF));
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (player instanceof ServerPlayer server
                && level.getBlockEntity(planPos(state, pos)) instanceof DraftingTableBlockEntity table) {
            DraftPayloads.open(server, table);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        if (state.getValue(HALF) == Half.RIGHT) return List.of();
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof DraftingTableBlockEntity table) {
            for (ItemStack drop : drops) keepPlan(drop, table);
        }
        return drops;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()) {
            BlockPos plan = planPos(state, pos);
            if (level.getBlockEntity(plan) instanceof DraftingTableBlockEntity table && !table.pins().isEmpty()) {
                ItemStack drop = new ItemStack(this);
                keepPlan(drop, table);
                popResource(level, plan, drop);
            }
            BlockState left = level.getBlockState(plan);
            if (!plan.equals(pos) && left.is(this) && left.getValue(HALF) == Half.LEFT
                    && left.getValue(FACING) == state.getValue(FACING)) {
                level.setBlock(plan, Blocks.AIR.defaultBlockState(), Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_ALL);
                level.levelEvent(player, LevelEvent.PARTICLES_DESTROY_BLOCK, plan, Block.getId(left));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    private static void keepPlan(ItemStack drop, DraftingTableBlockEntity table) {
        if (!drop.is(ModBlocks.DRAFTING_TABLE_ITEM.get()) || table.pins().isEmpty() || table.getLevel() == null) return;
        table.saveToItem(drop, table.getLevel().registryAccess());
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == Half.LEFT ? new DraftingTableBlockEntity(pos, state) : null;
    }
}
