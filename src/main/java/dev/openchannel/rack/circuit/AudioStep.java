package dev.openchannel.rack.circuit;

import dev.openchannel.rack.ModuleChain;
import dev.openchannel.rack.ModuleConfig;
import dev.openchannel.rack.RackModuleItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

public record AudioStep(ResourceLocation item, CompoundTag config) {
    public static final StreamCodec<ByteBuf, AudioStep> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, AudioStep::item,
            ByteBufCodecs.COMPOUND_TAG, AudioStep::config,
            AudioStep::new);

    public AudioStep {
        config = config.copy();
    }

    @Override
    public CompoundTag config() {
        return config.copy();
    }

    public static ModuleChain chainOf(List<AudioStep> steps) {
        List<ModuleChain.Step> out = new ArrayList<>();
        for (AudioStep step : steps) {
            if (!(BuiltInRegistries.ITEM.get(step.item()) instanceof RackModuleItem module)) continue;
            out.add(new ModuleChain.Step(module.behaviour(), new ModuleConfig(step.config())));
        }
        return new ModuleChain(out);
    }

    public static double losslessRange(List<AudioStep> steps) {
        double most = 0.0;
        for (AudioStep step : steps) {
            if (BuiltInRegistries.ITEM.get(step.item()) instanceof RackModuleItem module) {
                most = Math.max(most, module.behaviour().losslessRange());
            }
        }
        return most;
    }
}
