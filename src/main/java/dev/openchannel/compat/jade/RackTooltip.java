package dev.openchannel.compat.jade;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.RackBays;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;

import java.util.ArrayList;
import java.util.List;

public final class RackTooltip {
    private RackTooltip() {}

    public static List<Component> lines(RackBlockEntity rack, BlockHitResult hit) {
        int looked = hit.getDirection().getAxis() == Direction.Axis.Y ? -1
                : rack.moduleCovering(RackBays.atHeight(hit.getLocation().y - rack.getBlockPos().getY()));
        List<Component> lines = new ArrayList<>();
        for (int bay = 0; bay < RackBays.COUNT; bay++) {
            ItemStack module = rack.moduleAt(bay);
            if (module.isEmpty()) continue;
            lines.add(module.getHoverName().copy().withStyle(bay == looked ? ChatFormatting.WHITE : ChatFormatting.GRAY));
        }
        return lines;
    }
}
