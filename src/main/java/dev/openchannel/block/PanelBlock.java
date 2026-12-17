package dev.openchannel.block;

import dev.openchannel.radio.AntennaStore;
import dev.openchannel.signal.PanelPattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class PanelBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty SWING = IntegerProperty.create("swing", 0, 4);
    public static final IntegerProperty TILT = IntegerProperty.create("tilt", 0, 4);
    public static final int MIDDLE = 2;

    private static final Map<Direction, VoxelShape> SHAPES = Map.of(
            Direction.NORTH, Block.box(3, 1, 12, 13, 15, 16),
            Direction.SOUTH, Block.box(3, 1, 0, 13, 15, 4),
            Direction.EAST, Block.box(0, 1, 3, 4, 15, 13),
            Direction.WEST, Block.box(12, 1, 3, 16, 15, 13));

    public PanelBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(SWING, MIDDLE).setValue(TILT, MIDDLE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SWING, TILT);
    }

    @Override
    @Nullable
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        if (!face.getAxis().isHorizontal()) return null;
        BlockState state = defaultBlockState().setValue(FACING, face);
        return canSurvive(state, context.getLevel(), context.getClickedPos()) ? state : null;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(mastOf(state, pos)).getBlock() instanceof MastBlock;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction from, BlockState neighbour, LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        if (from == state.getValue(FACING).getOpposite() && !canSurvive(state, level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, from, neighbour, level, pos, neighbourPos);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        BlockState next = player.isShiftKeyDown()
                ? state.setValue(TILT, (state.getValue(TILT) + 1) % 5)
                : state.setValue(SWING, (state.getValue(SWING) + 1) % 5);
        level.setBlock(pos, next, Block.UPDATE_ALL);
        player.displayClientMessage(report((ServerLevel) level, pos, next), true);
        return InteractionResult.CONSUME;
    }

    public static BlockPos mastOf(BlockState state, BlockPos pos) {
        return pos.relative(state.getValue(FACING).getOpposite());
    }

    private static Component report(ServerLevel level, BlockPos pos, BlockState state) {
        AntennaMast.MountedPanel self = AntennaMast.MountedPanel.of(state);
        Component aims = Component.translatable("message.openchannel.panel_aims",
                degrees(PanelAim.bearingOf(self)), signed(PanelAim.tiltOf(self)));

        BlockPos mast = mastOf(state, pos);
        BlockPos controller = AntennaMast.controllerBelow(level, mast);
        if (controller == null || !(level.getBlockEntity(controller) instanceof AntennaBlockEntity antenna)) {
            return Component.translatable("message.openchannel.panel_no_controller", aims);
        }
        int height = mast.getY() - controller.getY();
        AntennaMast.MountedPanel here = self.at(height);
        if (!AntennaMast.measure(level, controller).panels().contains(here)) {
            return Component.translatable("message.openchannel.panel_not_counted", aims,
                    AntennaMast.PANEL_HEAD_BLOCKS);
        }

        int index = antenna.panels().indexOf(here);
        PanelAim.Assigned mine = null;
        for (PanelAim.Assigned one : PanelAim.assigned(level, controller, antenna)) {
            if (one.panel() == index) mine = one;
        }
        if (mine == null) {
            return antenna.aims().isEmpty() ? aims
                    : Component.translatable("message.openchannel.panel_unassigned", aims);
        }

        String name = mine.name();
        PanelAim.Advice advice = PanelAim.advise(here, mine.bearing(), mine.elevation());
        if (!advice.reachable()) {
            return Component.translatable("message.openchannel.panel_wrong_side", aims, name,
                    Component.translatable("direction.openchannel." + advice.betterFace().getName()));
        }
        if (advice.linedUp()) {
            return Component.translatable("message.openchannel.panel_lined_up", aims, name);
        }
        return Component.translatable("message.openchannel.panel_turn", aims, name, PanelAim.describe(advice));
    }

    private static String degrees(double bearing) {
        return String.format(Locale.ROOT, "%03.0f", bearing);
    }

    private static String signed(double tilt) {
        return String.format(Locale.ROOT, "%+.1f", tilt);
    }
}
