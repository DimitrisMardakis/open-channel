package dev.openchannel.station;

public record Playback(boolean running, long since, long heldMillis) {
    public static final Playback AT_START = new Playback(false, 0, 0);

    public Playback {
        heldMillis = Math.max(0, heldMillis);
    }

    public static Playback runningFrom(long positionMillis, long nowMillis) {
        long position = Math.max(0, positionMillis);
        return new Playback(true, nowMillis - position, position);
    }

    public static Playback stoppedAt(long positionMillis) {
        return new Playback(false, 0, positionMillis);
    }

    public long positionAt(long nowMillis) {
        return running ? Math.max(0, nowMillis - since) : heldMillis;
    }

    public Playback stopped(long nowMillis) {
        return stoppedAt(positionAt(nowMillis));
    }
}
