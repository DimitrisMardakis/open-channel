package dev.openchannel.block;

import com.mojang.serialization.MapCodec;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.AntennaWindow;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.signal.Antenna;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.StringJoiner;

public class AntennaBlock extends BaseEntityBlock {
    public static final MapCodec<AntennaBlock> CODEC = simpleCodec(AntennaBlock::new);

    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 12, 14);
    private static final VoxelShape PLUGGABLE = Shapes.or(SHAPE,
            Block.box(0, 6, 6, 2, 10, 10), Block.box(14, 6, 6, 16, 10, 10),
            Block.box(6, 6, 0, 10, 10, 2), Block.box(6, 6, 14, 10, 10, 16));

    public AntennaBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                           CollisionContext context) {
        return PLUGGABLE;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new AntennaBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, ModBlocks.ANTENNA_BLOCK_ENTITY.get(), AntennaBlockEntity::serverTick);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        Frequency frequency = held.get(ModDataComponents.FREQUENCY.get());
        if (frequency == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(level.getBlockEntity(pos) instanceof AntennaBlockEntity antenna)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            boolean listed = antenna.frequencies().contains(frequency) || antenna.blocked().contains(frequency);
            String message;
            if (listed) {
                antenna.removeEntry(frequency);
                message = "message.openchannel.antenna_drops";
            } else {
                message = antenna.put(null, frequency) == AntennaBlockEntity.Put.FULL
                        ? "message.openchannel.antenna_list_full" : "message.openchannel.antenna_passes";
            }
            player.displayClientMessage(Component.translatable(message, BandPlan.DEFAULT.display(frequency)), true);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof AntennaBlockEntity antenna)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server) {
            if (player.isShiftKeyDown()) {
                player.displayClientMessage(describe(antenna), true);
            } else {
                antenna.claimIfUnowned(player.getUUID());
                AntennaWindow.open(server, antenna);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static Component describe(AntennaBlockEntity antenna) {
        int mast = antenna.mastBlocks();
        String gain = String.format("%.1f", Antenna.gainOf(mast) - antenna.feeder().lossDb(mast));
        if (mast == 0) return Component.translatable("message.openchannel.antenna_no_mast");
        StringJoiner blocking = new StringJoiner(", ");
        new java.util.TreeSet<>(antenna.blocked()).forEach(frequency -> blocking.add(BandPlan.DEFAULT.display(frequency)));
        Component passing;
        if (antenna.passesEverything()) {
            passing = Component.translatable("message.openchannel.antenna_everything", mast, gain);
        } else if (antenna.frequencies().isEmpty()) {
            passing = Component.translatable("message.openchannel.antenna_nothing", mast, gain);
        } else {
            StringJoiner list = new StringJoiner(", ");
            new java.util.TreeSet<>(antenna.frequencies()).forEach(frequency -> list.add(BandPlan.DEFAULT.display(frequency)));
            passing = Component.translatable("message.openchannel.antenna_some", mast, gain, list.toString());
        }
        if (antenna.blocked().isEmpty()) return passing;
        return Component.translatable("message.openchannel.antenna_blocking", passing, blocking.toString());
    }
}
