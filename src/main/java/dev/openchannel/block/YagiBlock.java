package dev.openchannel.block;

import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.PanelPattern;
import dev.openchannel.signal.Yagi;
import dev.openchannel.signal.YagiSize;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class YagiBlock extends SideAntennaBlock {
    public static final EnumProperty<YagiSize> SIZE = EnumProperty.create("size", YagiSize.class);
    public static final IntegerProperty SWING = PanelBlock.SWING;
    public static final IntegerProperty CUT = IntegerProperty.create("cut", 0, Yagi.CUTS - 1);

    private static final double PIVOT = 6.6, HALF = 1.4;
    private static final Map<Integer, VoxelShape> SHAPES = new ConcurrentHashMap<>();

    public YagiBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SIZE, YagiSize.SHORT)
                .setValue(SWING, PanelBlock.MIDDLE).setValue(CUT, Yagi.USUAL_CUT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SIZE, SWING, CUT);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(ModBlocks.yagiItem(state.getValue(SIZE)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.computeIfAbsent(state.getValue(FACING).get2DDataValue() * 5 + state.getValue(SWING),
                key -> makeShape(state));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        BlockState next = player.isShiftKeyDown() ? state.cycle(CUT) : state.cycle(SWING);
        level.setBlock(pos, next, Block.UPDATE_ALL);
        Yagi yagi = yagiOf(next);
        Component aim = Component.translatable("message.openchannel.yagi_aims",
                PanelBlock.degrees(PanelAim.bearingOf(AntennaMast.MountedPanel.of(next))), yagi.lowest(), yagi.highest());
        LatticeTower.PanelPlace place = LatticeTower.panelPlace(level, mastOf(next, pos));
        player.displayClientMessage(place == LatticeTower.PanelPlace.COUNTS
                ? Component.translatable("message.openchannel.yagi_how", aim)
                : Component.translatable(place.translationKey(), aim, AntennaMast.PANEL_HEAD_BLOCKS), true);
        return InteractionResult.CONSUME;
    }

    public static Yagi yagiOf(BlockState state) {
        return new Yagi(state.getValue(SIZE), state.getValue(CUT));
    }

    public static boolean hangsOn(BlockState state, Direction side) {
        return state.getBlock() instanceof YagiBlock && state.getValue(FACING) == side;
    }

    private static VoxelShape makeShape(BlockState state) {
        double facing = Math.toRadians(PanelAim.bearingOf(state.getValue(FACING)));
        double bearing = facing + Math.toRadians((state.getValue(SWING) - PanelBlock.MIDDLE) * PanelPattern.STEP_DEGREES);
        double x = 8 - PIVOT * Math.sin(facing), z = 8 + PIVOT * Math.cos(facing);
        VoxelShape shape = Shapes.empty();
        for (double along = 0; along <= 16; along += 2) {
            double atX = x + along * Math.sin(bearing), atZ = z - along * Math.cos(bearing);
            double west = Math.clamp(atX - HALF, 0, 16), east = Math.clamp(atX + HALF, 0, 16);
            double north = Math.clamp(atZ - HALF, 0, 16), south = Math.clamp(atZ + HALF, 0, 16);
            if (east - west < 0.1 || south - north < 0.1) continue;
            boolean tall = along == 0;
            shape = Shapes.or(shape, Block.box(west, tall ? 4 : 6.6, north, east, tall ? 12 : 9.4, south));
        }
        return shape;
    }
}
