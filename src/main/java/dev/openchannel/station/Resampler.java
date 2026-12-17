package dev.openchannel.station;

public final class Resampler {
    private final double step;
    private double at;
    private float last;
    private boolean started;

    public Resampler(float sampleRate) {
        this.step = sampleRate / (double) StationClips.RATE;
    }

    public short[] feed(short[] interleaved, int channels) {
        int ways = Math.max(1, channels);
        int frames = interleaved.length / ways;
        if (frames == 0) return new short[0];
        float[] mono = new float[frames + 1];
        mono[0] = started ? last : 0;
        for (int i = 0; i < frames; i++) {
            float sum = 0;
            for (int c = 0; c < ways; c++) sum += interleaved[i * ways + c];
            mono[i + 1] = sum / ways;
        }
        if (!started) {
            mono[0] = mono[1];
            started = true;
        }
        int count = (int) Math.max(0, Math.ceil((frames - at) / step));
        short[] out = new short[count];
        int made = 0;
        while (at < frames && made < count) {
            int before = (int) at;
            double t = at - before;
            out[made++] = (short) Math.round(mono[before] * (1 - t) + mono[before + 1] * t);
            at += step;
        }
        at -= frames;
        last = mono[frames];
        return made == count ? out : java.util.Arrays.copyOf(out, made);
    }
}
