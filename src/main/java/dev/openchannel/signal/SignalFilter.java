package dev.openchannel.signal;

import dev.openchannel.radio.SoundMode;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SignalFilter {
    private static final int MAX_CHANNELS = 4096;
    private static final Map<UUID, SoundMode> BY_CHANNEL = new ConcurrentHashMap<>();

    private SignalFilter() {}

    public static void set(UUID channel, SoundMode sound) {
        if (channel == null || sound == null) return;
        if (BY_CHANNEL.size() >= MAX_CHANNELS && !BY_CHANNEL.containsKey(channel)) BY_CHANNEL.clear();
        BY_CHANNEL.put(channel, sound);
    }

    public static SoundMode mode(UUID channel) {
        return channel == null ? SoundMode.FM : BY_CHANNEL.getOrDefault(channel, SoundMode.FM);
    }

    public static void clear() {
        BY_CHANNEL.clear();
    }
}
