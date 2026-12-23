package dev.openchannel.network;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.ModulePanel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

public record ReadoutPayload(BlockPos rack, int bay, List<Component> lines) implements CustomPacketPayload {
    public static final Type<ReadoutPayload> TYPE = new Type<>(OpenChannel.id("rack_readout"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ReadoutPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ReadoutPayload::rack,
            ByteBufCodecs.VAR_INT, ReadoutPayload::bay,
            ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(ModulePanel.MOST_LINES)), ReadoutPayload::lines,
            ReadoutPayload::new);

    @Override
    public Type<ReadoutPayload> type() { return TYPE; }

    static void handle(ReadoutPayload payload, IPayloadContext context) {
        if (context.player().level().getBlockEntity(payload.rack()) instanceof RackBlockEntity rack) {
            rack.showReadout(payload.bay(), payload.lines());
        }
    }
}
