package dev.openchannel.signal;

import dev.openchannel.radio.SoundMode;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SignalFilter {
    private static final int MAX_CHANNELS = 4096;
    private record Heard(SoundMode sound, float feedback) {}

    private static final Map<UUID, Heard> BY_CHANNEL = new ConcurrentHashMap<>();

    private SignalFilter() {}

    public static void set(UUID channel, SoundMode sound) {
        set(channel, sound, 0f);
    }

    public static void set(UUID channel, SoundMode sound, float feedback) {
        if (channel == null || sound == null) return;
        if (BY_CHANNEL.size() >= MAX_CHANNELS && !BY_CHANNEL.containsKey(channel)) BY_CHANNEL.clear();
        BY_CHANNEL.put(channel, new Heard(sound, feedback));
    }

    public static SoundMode mode(UUID channel) {
        Heard heard = channel == null ? null : BY_CHANNEL.get(channel);
        return heard == null ? SoundMode.FM : heard.sound();
    }

    public static float feedback(UUID channel) {
        Heard heard = channel == null ? null : BY_CHANNEL.get(channel);
        return heard == null ? 0f : heard.feedback();
    }

    public static void clear() {
        BY_CHANNEL.clear();
    }
}
