package dev.openchannel.block;

import com.mojang.serialization.MapCodec;
import dev.openchannel.rack.BayState;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.RackBays;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.world.item.Items;
import net.minecraft.network.chat.Component;
import net.minecraft.core.component.DataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class RackBlock extends BaseEntityBlock {
    public static java.util.function.BiConsumer<Controls.Place, Boolean> controlPresser = (place, sneaking) -> {};
    public static java.util.function.Consumer<Controls.Place> controlPressed = place -> {};
    public static final MapCodec<RackBlock> CODEC = simpleCodec(RackBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<BayState> BAY_0 = EnumProperty.create("bay_0", BayState.class);
    public static final EnumProperty<BayState> BAY_1 = EnumProperty.create("bay_1", BayState.class);
    public static final EnumProperty<BayState> BAY_2 = EnumProperty.create("bay_2", BayState.class);
    public static final EnumProperty<BayState> BAY_3 = EnumProperty.create("bay_3", BayState.class);
    public static final List<EnumProperty<BayState>> BAYS = List.of(BAY_0, BAY_1, BAY_2, BAY_3);

    public RackBlock(Properties properties) {
        super(properties);
        BlockState empty = stateDefinition.any().setValue(FACING, Direction.NORTH);
        for (EnumProperty<BayState> bay : BAYS) empty = empty.setValue(bay, BayState.EMPTY);
        registerDefaultState(empty);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, BAY_0, BAY_1, BAY_2, BAY_3);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RackBlockEntity(pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (held.getItem() instanceof dev.openchannel.item.PatchCableItem) {
            held.useOn(new net.minecraft.world.item.context.UseOnContext(player, hand, hit));
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (held.is(Items.NAME_TAG)) return share(held, state, level, pos, player, hit);
        if (!(held.getItem() instanceof RackModuleItem)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (hit.getDirection() != state.getValue(FACING)
                || !(level.getBlockEntity(pos) instanceof RackBlockEntity rack)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        int bay = bayAt(pos, hit);
        if (!rack.fits(bay, held)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            ItemStack fitted = held.copyWithCount(1);
            LandlineRack.placedBy(fitted, player.getUUID());
            rack.insert(bay, fitted);
            if (!player.getAbilities().instabuild) held.shrink(1);
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.6f, 1.4f);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    private static ItemInteractionResult share(ItemStack tag, BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (hit.getDirection() != state.getValue(FACING) || !(level.getBlockEntity(pos) instanceof RackBlockEntity rack)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        int bay = rack.moduleCovering(bayAt(pos, hit));
        if (bay < 0 || !LandlineRack.isLandlineRack(rack.moduleAt(bay))) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level instanceof ServerLevel server) {
            Component name = tag.get(DataComponents.CUSTOM_NAME);
            player.displayClientMessage(name == null
                    ? Component.translatable("message.openchannel.share_blank").withStyle(ChatFormatting.RED)
                    : LandlineRack.share(server, pos, bay, player.getUUID(), name.getString().trim()), true);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (hit.getDirection() != state.getValue(FACING)
                || !(level.getBlockEntity(pos) instanceof RackBlockEntity rack)) {
            return InteractionResult.PASS;
        }
        Controls.Place control = Controls.at(level, pos, hit.getDirection(), hit.getLocation());
        if (control != null) {
            if (level.isClientSide) controlPresser.accept(control, player.isShiftKeyDown());
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        int bay = bayAt(pos, hit);
        if (!player.isShiftKeyDown() || rack.moduleCovering(bay) < 0) return InteractionResult.PASS;
        if (!level.isClientSide) {
            ItemStack taken = rack.removeAt(bay);
            if (!player.getAbilities().instabuild && !player.getInventory().add(taken)) player.drop(taken, false);
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.6f, 1.4f);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static int bayAt(BlockPos pos, BlockHitResult hit) {
        return RackBays.atHeight(hit.getLocation().y - pos.getY());
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                  BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, ModBlocks.RACK_BLOCK_ENTITY.get(), RackBlockEntity::serverTick);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState was, boolean moving) {
        super.onPlace(state, level, pos, was, moving);
        if (!was.is(state.getBlock())) Landline.networkChangedAt(level, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
        boolean gone = !now.is(state.getBlock());
        if (gone && level.getBlockEntity(pos) instanceof RackBlockEntity rack) {
            for (ItemStack module : rack.modules()) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), module);
            }
        }
        if (gone && level instanceof ServerLevel server) RackModuleStore.of(server).forget(pos);
        super.onRemove(state, level, pos, now, moving);
        if (gone) Landline.networkChangedAt(level, pos);
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Load.class, event -> {
            if (!(event.getLevel() instanceof ServerLevel level)) return;
            if (!(event.getChunk() instanceof LevelChunk chunk)) return;
            RackModuleStore store = RackModuleStore.of(level);
            int x = chunk.getPos().x, z = chunk.getPos().z;
            if (!store.hasAnythingIn(x, z)) return;
            store.checkAgain(x, z, at -> chunk.getBlockEntity(at) instanceof RackBlockEntity);
        });
    }
}
