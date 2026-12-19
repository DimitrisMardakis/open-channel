package dev.openchannel.signal;

import dev.openchannel.radio.Modulation;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SignalFilter {
    private static final int MAX_CHANNELS = 4096;
    private static final Map<UUID, Modulation> BY_CHANNEL = new ConcurrentHashMap<>();

    private SignalFilter() {}

    public static void set(UUID channel, Modulation modulation) {
        if (channel == null || modulation == null) return;
        if (BY_CHANNEL.size() >= MAX_CHANNELS && !BY_CHANNEL.containsKey(channel)) BY_CHANNEL.clear();
        BY_CHANNEL.put(channel, modulation);
    }

    public static Modulation mode(UUID channel) {
        return channel == null ? Modulation.FM : BY_CHANNEL.getOrDefault(channel, Modulation.FM);
    }

    public static void clear() {
        BY_CHANNEL.clear();
    }
}
