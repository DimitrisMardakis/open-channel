package dev.openchannel.signal;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SignalStrength {
    public static final double SMOOTHING_SECONDS = 0.3;
    public static final double FRAME_SECONDS = 0.02;
    static final float FRAME_STEP = (float) (1.0 - Math.exp(-FRAME_SECONDS / SMOOTHING_SECONDS));

    private static final int MAX_STREAMS = 4096;
    private static final Map<UUID, Stream> BY_CHANNEL = new ConcurrentHashMap<>();

    public record Frame(float start, float end) {
        public static final Frame CLEAR = new Frame(1f, 1f);
        public static final Frame SILENT = new Frame(0f, 0f);
    }

    private static final class Stream {
        volatile float target;
        volatile float spareDb = Float.NaN;
        float current = Float.NaN;
        volatile float volume = 1f;
        float loudness = Float.NaN;
    }

    private SignalStrength() {}

    public static void set(UUID channel, float quality) {
        if (BY_CHANNEL.size() >= MAX_STREAMS && !BY_CHANNEL.containsKey(channel)) BY_CHANNEL.clear();
        BY_CHANNEL.computeIfAbsent(channel, c -> new Stream()).target = quality;
    }

    public static void set(UUID channel, float quality, float spareDb) {
        set(channel, quality);
        Stream stream = BY_CHANNEL.get(channel);
        if (stream != null) stream.spareDb = spareDb;
    }

    public static void setVolume(UUID channel, float volume) {
        Stream stream = BY_CHANNEL.get(channel);
        if (stream != null) stream.volume = volume;
    }

    public static boolean known(UUID channel) {
        return BY_CHANNEL.containsKey(channel);
    }

    public static Frame nextVolume(UUID channel) {
        Stream stream = BY_CHANNEL.get(channel);
        if (stream == null) return Frame.SILENT;
        float start = Float.isNaN(stream.loudness) ? stream.volume : stream.loudness;
        float end = step(start, stream.volume);
        stream.loudness = end;
        return new Frame(start, end);
    }

    public static float spareDb(UUID channel) {
        Stream stream = BY_CHANNEL.get(channel);
        return stream == null ? Float.NaN : stream.spareDb;
    }

    public static Frame nextFrame(UUID channel) {
        Stream stream = BY_CHANNEL.get(channel);
        if (stream == null) return Frame.CLEAR;
        float target = stream.target;
        float start = Float.isNaN(stream.current) ? target : stream.current;
        float end = step(start, target);
        stream.current = end;
        return new Frame(start, end);
    }

    public static float step(float current, float target) {
        float next = current + (target - current) * FRAME_STEP;
        return Math.abs(target - next) < 0.002f ? target : next;
    }

    public static void clear() {
        BY_CHANNEL.clear();
    }
}
