package dev.openchannel.station;

import de.maxhenkel.lame4j.Mp3Decoder;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoderMode;
import dev.openchannel.OpenChannel;

import java.io.BufferedInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class LiveStreams {
    private static final int START_FRAMES = 50;
    private static final int MOST_FRAMES = 500;
    private static final long FORGET_MILLIS = 30_000;
    private static final long RETRY_MILLIS = 5_000;

    public static final class Stream {
        private final String url;
        private final ArrayDeque<byte[]> frames = new ArrayDeque<>();
        private volatile long wantedAt = System.currentTimeMillis();
        private volatile boolean stopped;
        private volatile HttpURLConnection connection;
        private boolean buffering = true;
        private long beat = Long.MIN_VALUE;
        private byte[] beatFrame;

        private Stream(String url) {
            this.url = url;
        }

        public synchronized byte[] frameFor(long beat) {
            if (beat == this.beat) return beatFrame;
            this.beat = beat;
            if (buffering) {
                if (frames.size() < START_FRAMES) return beatFrame = null;
                buffering = false;
            }
            byte[] frame = frames.pollFirst();
            if (frame == null) buffering = true;
            return beatFrame = frame;
        }

        public synchronized boolean ready() {
            return !buffering || frames.size() >= START_FRAMES;
        }

        private synchronized void add(byte[] frame) {
            frames.addLast(frame);
            while (frames.size() > MOST_FRAMES) frames.pollFirst();
        }

        private synchronized void reset() {
            frames.clear();
            buffering = true;
        }

        private void stop() {
            stopped = true;
            HttpURLConnection open = connection;
            if (open != null) open.disconnect();
        }

        private void run(VoicechatServerApi api) {
            while (!stopped) {
                try {
                    read(api);
                } catch (Exception | LinkageError e) {
                    if (!stopped) OpenChannel.LOGGER.warn("Station stream {} dropped: {}", url, e.toString());
                }
                reset();
                if (stopped) return;
                try {
                    Thread.sleep(RETRY_MILLIS);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }

        private void read(VoicechatServerApi api) throws Exception {
            HttpURLConnection open = Links.open(Links.parse(url));
            connection = open;
            OpusEncoder encoder = api.createEncoder(OpusEncoderMode.AUDIO);
            try (InputStream in = new BufferedInputStream(open.getInputStream());
                 Mp3Decoder decoder = new Mp3Decoder(in)) {
                Resampler resampler = null;
                int rate = 0;
                short[] pending = new short[StationClips.FRAME * 4];
                int held = 0;
                int empty = 0;
                while (!stopped) {
                    short[] decoded = decoder.decodeNextFrame();
                    if (decoded == null) return;
                    if (decoded.length == 0) {
                        if (++empty > 2_000) return;
                        continue;
                    }
                    empty = 0;
                    if (resampler == null || decoder.getSampleRate() != rate) {
                        rate = decoder.getSampleRate();
                        resampler = new Resampler(rate);
                    }
                    short[] mono = resampler.feed(decoded, decoder.getChannelCount());
                    if (held + mono.length > pending.length) {
                        pending = java.util.Arrays.copyOf(pending, Math.max(pending.length * 2, held + mono.length));
                    }
                    System.arraycopy(mono, 0, pending, held, mono.length);
                    held += mono.length;
                    int used = 0;
                    while (held - used >= StationClips.FRAME) {
                        short[] frame = java.util.Arrays.copyOfRange(pending, used, used + StationClips.FRAME);
                        add(encoder.encode(frame));
                        used += StationClips.FRAME;
                    }
                    System.arraycopy(pending, used, pending, 0, held - used);
                    held -= used;
                }
            } finally {
                encoder.close();
                open.disconnect();
                connection = null;
            }
        }
    }

    private static final Map<String, Stream> STREAMS = new ConcurrentHashMap<>();

    private LiveStreams() {}

    public static Stream want(String url, VoicechatServerApi api) {
        Stream stream = STREAMS.computeIfAbsent(url, key -> {
            Stream fresh = new Stream(key);
            Thread thread = new Thread(() -> fresh.run(api), "openchannel-stream");
            thread.setDaemon(true);
            thread.start();
            return fresh;
        });
        stream.wantedAt = System.currentTimeMillis();
        return stream;
    }

    public static void forgetIdle() {
        long now = System.currentTimeMillis();
        STREAMS.values().removeIf(stream -> {
            if (now - stream.wantedAt <= FORGET_MILLIS) return false;
            stream.stop();
            return true;
        });
    }

    public static void clear() {
        STREAMS.values().forEach(Stream::stop);
        STREAMS.clear();
    }
}
