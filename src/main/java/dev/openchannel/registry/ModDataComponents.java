package dev.openchannel.registry;

import com.mojang.serialization.Codec;
import dev.openchannel.OpenChannel;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioPresets;
import dev.openchannel.radio.Split;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.UUID;

public final class ModDataComponents {
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, OpenChannel.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Frequency>> FREQUENCY =
            COMPONENTS.registerComponentType("frequency", builder -> builder
                    .persistent(Frequency.CODEC)
                    .networkSynchronized(Frequency.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> RADIO_ON =
            COMPONENTS.registerComponentType("radio_on", builder -> builder
                    .persistent(Codec.BOOL)
                    .networkSynchronized(ByteBufCodecs.BOOL));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> RADIO_ID =
            COMPONENTS.registerComponentType("radio_id", builder -> builder
                    .persistent(UUIDUtil.CODEC)
                    .networkSynchronized(UUIDUtil.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RadioPresets>> PRESETS =
            COMPONENTS.registerComponentType("presets", builder -> builder
                    .persistent(RadioPresets.CODEC)
                    .networkSynchronized(RadioPresets.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Split>> SPLIT =
            COMPONENTS.registerComponentType("split", builder -> builder
                    .persistent(Split.CODEC)
                    .networkSynchronized(Split.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Split.Presets>> SPLIT_PRESETS =
            COMPONENTS.registerComponentType("split_presets", builder -> builder
                    .persistent(Split.Presets.CODEC)
                    .networkSynchronized(Split.Presets.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> SCRAMBLER_CODE =
            COMPONENTS.registerComponentType("scrambler_code", builder -> builder
                    .persistent(UUIDUtil.CODEC)
                    .networkSynchronized(UUIDUtil.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> ACTIVE_PRESET =
            COMPONENTS.registerComponentType("active_preset", builder -> builder
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> VOLUME =
            COMPONENTS.registerComponentType("volume", builder -> builder
                    .persistent(Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> RSA_KEY =
            COMPONENTS.registerComponentType("rsa_key", builder -> builder
                    .persistent(UUIDUtil.CODEC)
                    .networkSynchronized(UUIDUtil.STREAM_CODEC));

    private ModDataComponents() {}

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
    }
}
