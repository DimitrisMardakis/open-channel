package dev.openchannel.item;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.function.UnaryOperator;

public class StyledBlockItem extends BlockItem {
    private final UnaryOperator<BlockState> style;
    private final boolean usual;

    public StyledBlockItem(Block block, UnaryOperator<BlockState> style, boolean usual, Properties properties) {
        super(block, properties);
        this.style = style;
        this.usual = usual;
    }

    @Override
    @Nullable
    protected BlockState getPlacementState(BlockPlaceContext context) {
        BlockState state = super.getPlacementState(context);
        return state == null ? null : style.apply(state);
    }

    @Override
    public String getDescriptionId() {
        return getOrCreateDescriptionId();
    }

    @Override
    public void registerBlocks(Map<Block, Item> items, Item item) {
        if (usual) super.registerBlocks(items, item);
    }
}
