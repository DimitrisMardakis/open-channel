package dev.openchannel.block;

import com.mojang.serialization.MapCodec;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class MainframeBlock extends BaseEntityBlock {
    public static final MapCodec<MainframeBlock> CODEC = simpleCodec(MainframeBlock::new);

    public MainframeBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MainframeBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, ModBlocks.MAINFRAME_BLOCK_ENTITY.get(), MainframeBlockEntity::serverTick);
    }

    public static UUID siteIdAt(ResourceKey<Level> dimension, BlockPos at) {
        return new UUID(at.asLong(), dimension.location().hashCode());
    }

    public static BlockPos positionOf(UUID siteId) {
        return BlockPos.of(siteId.getMostSignificantBits());
    }

    public static final int MOST_RACKS = 16;

    public static int capacityAt(LevelReader level, BlockPos mainframe) {
        if (!(level.getBlockState(mainframe).getBlock() instanceof MainframeBlock)) return 0;
        int local = racksAt(level, mainframe);
        if (!(level.getBlockEntity(mainframe) instanceof MainframeBlockEntity cabinet)) return local;
        if (!cabinet.powered()) return 0;
        return Math.min(OpenChannelConfig.rackCapacity(), local + cabinet.wiredRacks() + cabinet.joinedRacks());
    }

    public static int racksFor(LevelReader level, BlockPos mainframe) {
        int local = racksAt(level, mainframe);
        if (!(level.getBlockEntity(mainframe) instanceof MainframeBlockEntity cabinet)) return local;
        return Math.min(OpenChannelConfig.rackCapacity(), local + cabinet.wiredRacks() + cabinet.joinedRacks());
    }

    public static int racksAt(LevelReader level, BlockPos mainframe) {
        return localRacks(level, mainframe).size();
    }

    public static Set<BlockPos> localRacks(LevelReader level, BlockPos mainframe) {
        Set<BlockPos> racks = new HashSet<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        queue.add(mainframe);
        while (!queue.isEmpty() && racks.size() < OpenChannelConfig.rackCapacity()) {
            BlockPos at = queue.poll();
            for (Direction side : Direction.values()) {
                BlockPos next = at.relative(side);
                if (!(level.getBlockState(next).getBlock() instanceof RackBlock)) continue;
                if (!racks.add(next)) continue;
                queue.add(next);
            }
        }
        return racks;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState was, boolean moving) {
        super.onPlace(state, level, pos, was, moving);
        if (!was.is(state.getBlock())) Landline.networkChangedAt(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        super.onRemove(state, level, pos, now, moving);
        if (now.is(state.getBlock())) return;
        if (level instanceof ServerLevel server) {
            AntennaStore.of(server).forgetCapacity(siteIdAt(server.dimension(), pos));
        }
        Landline.networkChangedAt(level, pos);
    }
}
