package dev.openchannel.item;

import dev.openchannel.block.LatticeCable;
import dev.openchannel.rack.Cabling;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public class TestCableItem extends PatchCableItem {
    private final LatticeCable cable;

    public TestCableItem(Properties properties, LatticeCable cable) {
        super(properties);
        this.cable = cable;
    }

    public LatticeCable cable() {
        return cable;
    }

    public static ItemStack of(Feeder tier) {
        return switch (tier) {
            case NONE -> ItemStack.EMPTY;
            case THIN -> new ItemStack(ModItems.TEST_CABLE_THIN.get());
            case SHIELDED -> new ItemStack(ModItems.TEST_CABLE_SHIELDED.get());
            case HARDLINE -> new ItemStack(ModItems.TEST_CABLE_HARDLINE.get());
        };
    }

    @Override
    protected Cabling.Result connect(ServerLevel level, Cabling.Plug first, List<BlockPos> over, Cabling.Plug second,
                                     int cables) {
        return Cabling.layCoax(level, first, over, second, cable.feeder(), cables);
    }

    @Override
    protected int cost(Cabling.Plug first, List<BlockPos> over, Cabling.Plug second) {
        return Cabling.coaxCables(first, over, second);
    }

    @Override
    protected ItemStack unplug(ServerLevel level, Cabling.Plug plug) {
        Cabling.Coax pulled = Cabling.unplugCoax(level, plug);
        return of(pulled.tier()).copyWithCount(pulled.cables());
    }

    @Override
    protected int mostBlocks() {
        return Antenna.Cabled.MOST_RUN_BLOCKS;
    }

    @Override
    protected List<String> hints() {
        return List.of("coax_tower", "coax_ends", "cable_anchors", "cable_unplug");
    }
}
