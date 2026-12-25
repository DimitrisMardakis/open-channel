package dev.openchannel.block;

import dev.openchannel.network.AimPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.Consumer;

public abstract class AimedAntennaBlock extends SideAntennaBlock implements EntityBlock {
    public static final IntegerProperty SWING = IntegerProperty.create("swing", 0, 4);
    public static final IntegerProperty TILT = IntegerProperty.create("tilt", 0, 4);
    public static final int MIDDLE = 2;

    public static Consumer<BlockPos> grabbed = pos -> {};

    protected AimedAntennaBlock(Properties properties) {
        super(properties.dynamicShape());
    }

    public abstract boolean tilts();

    public abstract Component settings(BlockState state, AntennaAim aim);

    protected abstract VoxelShape shapeOf(BlockState state, AntennaAim aim);

    protected void sneakUse(Level level, BlockPos pos, BlockState state) {}

    protected boolean usesSneak() {
        return false;
    }

    public static AntennaAim startingAim(BlockState state) {
        return new AntennaAim(degrees(state, SWING), degrees(state, TILT));
    }

    private static double degrees(BlockState state, IntegerProperty clicks) {
        return state.hasProperty(clicks) ? (state.getValue(clicks) - MIDDLE) * AntennaAim.OLD_STEP_DEGREES : 0;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AimedAntennaBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return level.getBlockEntity(pos) instanceof AimedAntennaBlockEntity antenna ? antenna.shape(this, state)
                : shapeOf(state, startingAim(state));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        boolean sneaking = player.isShiftKeyDown() && usesSneak();
        if (level.isClientSide) {
            if (!sneaking) grabbed.accept(pos);
            return InteractionResult.SUCCESS;
        }
        if (sneaking) sneakUse(level, pos, state);
        else AimPayload.grabbed(player, pos);
        tell(level, pos, player);
        return InteractionResult.CONSUME;
    }

    public void tell(Level level, BlockPos pos, Player player) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(this)) return;
        player.displayClientMessage(LatticeTower.panelPlace(level, mastOf(state, pos))
                .report(settings(state, AimedAntennaBlockEntity.aimAt(level, pos, state))), true);
    }
}
