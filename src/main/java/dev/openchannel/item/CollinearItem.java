package dev.openchannel.item;

import dev.openchannel.block.CollinearBlock;
import dev.openchannel.block.CollinearStyle;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class CollinearItem extends StyledBlockItem {
    private final CollinearBlock block;
    private final CollinearStyle style;

    public CollinearItem(CollinearBlock block, CollinearStyle style, Properties properties) {
        super(block, state -> state, style == CollinearStyle.TUBE, properties);
        this.block = block;
        this.style = style;
    }

    @Override
    @Nullable
    protected BlockState getPlacementState(BlockPlaceContext context) {
        BlockState state = block.placed(context, style);
        return state != null && canPlace(context, state) ? state : null;
    }
}
