package dev.openchannel.block;

import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Yagi;
import dev.openchannel.signal.YagiSize;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

public class YagiBlock extends AimedAntennaBlock {
    public static final EnumProperty<YagiSize> SIZE = EnumProperty.create("size", YagiSize.class);
    public static final IntegerProperty CUT = IntegerProperty.create("cut", 0, Yagi.CUTS - 1);

    private static final double PIVOT = 6.6, HALF = 1.4;

    public YagiBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SIZE, YagiSize.SHORT)
                .setValue(SWING, MIDDLE).setValue(CUT, Yagi.USUAL_CUT));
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
    protected List<Component> hints() {
        return List.of(hint("yagi_drag"), hint("yagi_sneak"));
    }

    @Override
    public boolean tilts() {
        return false;
    }

    @Override
    protected boolean usesSneak() {
        return true;
    }

    @Override
    protected void sneakUse(Level level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state.cycle(CUT), Block.UPDATE_ALL);
    }

    @Override
    public Component settings(BlockState state, AntennaAim aim) {
        Yagi yagi = yagiOf(state);
        return Component.translatable("message.openchannel.yagi_aims",
                PanelBlock.degrees(PanelAim.bearingOf(state.getValue(FACING), aim.swing())), yagi.lowest(), yagi.highest());
    }

    public static Yagi yagiOf(BlockState state) {
        return new Yagi(state.getValue(SIZE), state.getValue(CUT));
    }

    public static boolean hangsOn(BlockState state, Direction side) {
        return state.getBlock() instanceof YagiBlock && state.getValue(FACING) == side;
    }

    @Override
    protected VoxelShape shapeOf(BlockState state, AntennaAim aim) {
        double facing = Math.toRadians(PanelAim.bearingOf(state.getValue(FACING)));
        double bearing = facing + Math.toRadians(aim.swing());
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
