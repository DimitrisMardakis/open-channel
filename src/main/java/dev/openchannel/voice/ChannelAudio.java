package dev.openchannel.voice;

import dev.openchannel.rack.ModuleChain;
import dev.openchannel.rack.circuit.AudioStep;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ChannelAudio {
    private static final int MAX_STREAMS = 4096;
    private static final Map<UUID, Stream> BY_CHANNEL = new ConcurrentHashMap<>();

    private record Stream(ModuleChain chain, List<CompoundTag> states) {}

    private ChannelAudio() {}

    public static void set(UUID channel, List<AudioStep> steps) {
        ModuleChain chain = AudioStep.chainOf(steps);
        if (!chain.hasAudio()) {
            BY_CHANNEL.remove(channel);
            return;
        }
        if (BY_CHANNEL.size() >= MAX_STREAMS && !BY_CHANNEL.containsKey(channel)) BY_CHANNEL.clear();
        BY_CHANNEL.put(channel, new Stream(chain, new ArrayList<>()));
    }

    public static boolean has(UUID channel) {
        return BY_CHANNEL.containsKey(channel);
    }

    public static short[] apply(UUID channel, short[] pcm) {
        Stream stream = BY_CHANNEL.get(channel);
        if (stream == null) return pcm;
        synchronized (stream) {
            return stream.chain().runAudio(pcm, stream.states());
        }
    }

    public static void clear() {
        BY_CHANNEL.clear();
    }
}
