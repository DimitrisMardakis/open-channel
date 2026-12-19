package dev.openchannel.rack;

import net.minecraft.nbt.CompoundTag;

@FunctionalInterface
public interface AudioFunction {
    void apply(short[] pcm, ModuleConfig config, CompoundTag state);
}
