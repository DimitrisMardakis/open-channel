package dev.openchannel.rack;

import net.minecraft.world.item.ItemStack;

public interface WheelLink extends ControlLink {
    int wheel();

    @Override
    default double read(ItemStack stack) {
        return 0;
    }

    @Override
    default String show(ItemStack stack) {
        return "";
    }
}
