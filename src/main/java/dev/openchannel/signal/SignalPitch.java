package dev.openchannel.signal;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

//pitchlarping
public final class SignalPitch {
    public static final double SMOOTHING_SECONDS = 0.3;
    public static final double FRAME_SECONDS = 0.02;
    static final float FRAME_STEP = (float) (1.0 - Math.exp(-FRAME_SECONDS / SMOOTHING_SECONDS));
    private static final int MAX_STREAMS = 4096;

    public record Frame(float start, float end) {
        public static final Frame UNITY = new Frame(1f, 1f);
    }

    private static final class Stream {
        volatile float target = 1f;
        float current = Float.NaN;
    }

    private static final Map<UUID, Stream> BY_CHANNEL = new ConcurrentHashMap<>();

    private SignalPitch() {}

    public static void set(UUID channel, float pitch) {
        if (!(pitch > 0f) || !Float.isFinite(pitch)) return;
        if (BY_CHANNEL.size() >= MAX_STREAMS && !BY_CHANNEL.containsKey(channel)) BY_CHANNEL.clear();
        BY_CHANNEL.computeIfAbsent(channel, c -> new Stream()).target = pitch;
    }

    public static Frame nextFrame(UUID channel) {
        Stream stream = BY_CHANNEL.get(channel);
        if (stream == null) return Frame.UNITY;
        float target = stream.target;
        float start = Float.isNaN(stream.current) ? target : stream.current;
        float end = start + (target - start) * FRAME_STEP;
        if (Math.abs(target - end) < 0.0002f) end = target;
        stream.current = end;
        return new Frame(start, end);
    }

    public static void clear() {
        BY_CHANNEL.clear();
    }
}
