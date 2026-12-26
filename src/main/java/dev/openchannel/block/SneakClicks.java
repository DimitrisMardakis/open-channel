package dev.openchannel.block;

import dev.openchannel.item.PatchCableItem;
import dev.openchannel.station.StationBlock;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

public final class SneakClicks {
    private SneakClicks() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.RightClickBlock.class, event -> {
            if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()
                    || !event.getEntity().isSecondaryUseActive() || event.getUseBlock() != TriState.DEFAULT) return;
            Block block = event.getLevel().getBlockState(event.getPos()).getBlock();
            if (takes(block, event.getEntity().getOffhandItem())) event.setUseBlock(TriState.TRUE);
        });
    }

    private static boolean takes(Block block, ItemStack offhand) {
        return switch (block) {
            case CableAnchorBlock anchor -> !(offhand.getItem() instanceof PatchCableItem);
            case RackBlock rack -> true;
            case StationBlock station -> true;
            case RadioBlock radio -> true;
            case TestLatticeBlock lattice -> true;
            case CollinearBlock collinear -> true;
            case YagiBlock yagi -> true;
            default -> false;
        };
    }
}
