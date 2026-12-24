package dev.openchannel.block;

import dev.openchannel.signal.PanelPattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class PanelBlock extends SideAntennaBlock {
    public static final IntegerProperty SWING = IntegerProperty.create("swing", 0, 4);
    public static final IntegerProperty TILT = IntegerProperty.create("tilt", 0, 4);
    public static final int MIDDLE = 2;

    private static final double PIPE = 14.6, BACK = 12.5, LOW_HINGE = 1.4, HIGH_HINGE = 14.2;
    private static final int SLICES = 4;
    private static final Map<Direction, VoxelShape> MOUNTS = Map.of(
            Direction.NORTH, Block.box(7, 0, 13, 9, 16, 16),
            Direction.SOUTH, Block.box(7, 0, 0, 9, 16, 3),
            Direction.EAST, Block.box(0, 0, 7, 3, 16, 9),
            Direction.WEST, Block.box(13, 0, 7, 16, 16, 9));
    private static final Map<BlockState, VoxelShape> SHAPES = new ConcurrentHashMap<>();

    public PanelBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)
                .setValue(SWING, MIDDLE).setValue(TILT, MIDDLE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SWING, TILT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.computeIfAbsent(state, PanelBlock::makeShape);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        BlockState next = player.isShiftKeyDown()
                ? state.setValue(TILT, (state.getValue(TILT) + 1) % 5)
                : state.setValue(SWING, (state.getValue(SWING) + 1) % 5);
        level.setBlock(pos, next, Block.UPDATE_ALL);
        Component aim = report(next);
        LatticeTower.PanelPlace place = LatticeTower.panelPlace(level, mastOf(next, pos));
        player.displayClientMessage(place == LatticeTower.PanelPlace.COUNTS
                ? Component.translatable("message.openchannel.panel_how", aim)
                : Component.translatable(place.translationKey(), aim, AntennaMast.PANEL_HEAD_BLOCKS), true);
        return InteractionResult.CONSUME;
    }

    private static Component report(BlockState state) {
        AntennaMast.MountedPanel self = AntennaMast.MountedPanel.of(state);
        return Component.translatable("message.openchannel.panel_aims",
                degrees(PanelAim.bearingOf(self)), lean(PanelAim.tiltOf(self)));
    }

    public static String degrees(double bearing) {
        return String.format(Locale.ROOT, "%03.0f", bearing);
    }

    public static Component lean(double tilt) {
        if (tilt == 0) return Component.translatable("message.openchannel.panel_level");
        return Component.translatable("message.openchannel.panel_" + (tilt > 0 ? "up" : "down"),
                String.format(Locale.ROOT, "%.1f", Math.abs(tilt)));
    }

    private static VoxelShape makeShape(BlockState state) {
        double facing = Math.toRadians(PanelAim.bearingOf(state.getValue(FACING)));
        double swing = Math.toRadians((state.getValue(SWING) - MIDDLE) * PanelPattern.STEP_DEGREES);
        double tilt = Math.toRadians((state.getValue(TILT) - MIDDLE) * PanelPattern.STEP_DEGREES);
        double hinge = tilt > 0 ? HIGH_HINGE : LOW_HINGE;
        VoxelShape shape = MOUNTS.get(state.getValue(FACING));
        for (int slice = 0; slice < SLICES; slice++) {
            double[] low = {16, 16, 16}, high = {0, 0, 0};
            for (int corner = 0; corner < 8; corner++) {
                double x = (corner & 1) == 0 ? -4.2 : 4.2, z = (corner & 2) == 0 ? 9 - BACK : 0;
                double y = 0.4 + 15.2 * (slice + (corner >> 2)) / SLICES - hinge;
                double up = hinge + y * Math.cos(tilt) - z * Math.sin(tilt);
                double out = BACK - PIPE + y * Math.sin(tilt) + z * Math.cos(tilt);
                double aside = x * Math.cos(swing) - out * Math.sin(swing);
                double ahead = PIPE - 8 + x * Math.sin(swing) + out * Math.cos(swing);
                double[] at = {8 + aside * Math.cos(facing) - ahead * Math.sin(facing), up,
                        8 + aside * Math.sin(facing) + ahead * Math.cos(facing)};
                for (int i = 0; i < 3; i++) {
                    low[i] = Math.min(low[i], Math.clamp(at[i], 0, 16));
                    high[i] = Math.max(high[i], Math.clamp(at[i], 0, 16));
                }
            }
            if (high[0] - low[0] > 0.1 && high[1] - low[1] > 0.1 && high[2] - low[2] > 0.1) {
                shape = Shapes.or(shape, Block.box(low[0], low[1], low[2], high[0], high[1], high[2]));
            }
        }
        return shape;
    }
}
