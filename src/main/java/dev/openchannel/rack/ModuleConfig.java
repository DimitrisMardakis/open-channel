package dev.openchannel.rack;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

public record ModuleConfig(CompoundTag values) {
    public static final ModuleConfig EMPTY = new ModuleConfig(new CompoundTag());

    public ModuleConfig {
        values = values.copy();
    }

    public static ModuleConfig of(ItemStack stack, CompoundTag defaults) {
        CompoundTag merged = defaults.copy();
        merged.merge(stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag());
        return new ModuleConfig(merged);
    }

    public double getDouble(String key, double fallback) {
        return values.contains(key) ? values.getDouble(key) : fallback;
    }

    public int getInt(String key, int fallback) {
        return values.contains(key) ? values.getInt(key) : fallback;
    }

    public boolean getBoolean(String key, boolean fallback) {
        return values.contains(key) ? values.getBoolean(key) : fallback;
    }

    public String getString(String key, String fallback) {
        return values.contains(key) ? values.getString(key) : fallback;
    }

    @Override
    public CompoundTag values() {
        return values.copy();
    }
}
