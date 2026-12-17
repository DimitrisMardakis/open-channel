package dev.openchannel.voice;

public final class RadioActivity {
    public static final long HOLD_MILLIS = 250;

    private static volatile long lastTransmitMillis;
    private static volatile long lastReceiveMillis;
    private static volatile float lastReceiveQuality = 1f;

    private RadioActivity() {}

    static void transmitted() {
        lastTransmitMillis = System.currentTimeMillis();
    }

    static void received(float quality) {
        lastReceiveQuality = quality;
        lastReceiveMillis = System.currentTimeMillis();
    }

    public static boolean isTransmitting(long nowMillis) {
        return nowMillis - lastTransmitMillis < HOLD_MILLIS;
    }

    public static boolean isReceiving(long nowMillis) {
        return nowMillis - lastReceiveMillis < HOLD_MILLIS;
    }

    public static float receiveQuality() {
        return lastReceiveQuality;
    }
}
