package dev.openchannel.station;

import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoderMode;
import dev.openchannel.OpenChannel;
import net.neoforged.fml.loading.FMLPaths;
import org.jetbrains.annotations.Nullable;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Stream;

public final class StationClips {
    public static final int RATE = 48_000;
    public static final int FRAME = 960;
    public static final int MOST_SECONDS = 30 * 60;
    public static final int MOST_FILES = 64;
    private static final long IDLE_MILLIS = 60_000;

    public record Clip(List<byte[]> frames) {
        public int length() {
            return frames.size();
        }

        public byte[] frame(long index) {
            return frames.get((int) Math.floorMod(index, (long) frames.size()));
        }
    }

    private record Loaded(long modified, CompletableFuture<@Nullable Clip> clip, long[] lastUsed) {}

    private static final Map<String, Loaded> LOADED = new ConcurrentHashMap<>();
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "openchannel-station-loader");
        thread.setDaemon(true);
        return thread;
    });

    private StationClips() {}

    public static Path folder() {
        return FMLPaths.CONFIGDIR.get().resolve(OpenChannel.MOD_ID).resolve("stations");
    }

    public static boolean playable(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".mp3") || lower.endsWith(".wav");
    }

    private static volatile List<String> listed = List.of();
    private static volatile long listedAt = Long.MIN_VALUE;

    public static List<String> availableRecently() {
        long now = System.currentTimeMillis();
        if (now - listedAt > 2_000) {
            listed = available();
            listedAt = now;
        }
        return listed;
    }

    public static List<String> available() {
        Path folder = folder();
        try {
            Files.createDirectories(folder);
            try (Stream<Path> files = Files.list(folder)) {
                return files.filter(Files::isRegularFile).map(path -> path.getFileName().toString())
                        .filter(StationClips::playable).sorted().limit(MOST_FILES).toList();
            }
        } catch (IOException e) {
            return List.of();
        }
    }

    @Nullable
    public static Path resolve(String name) {
        if (name.isBlank() || !playable(name) || name.contains("/") || name.contains("\\") || name.contains("..")) {
            return null;
        }
        Path folder = folder().toAbsolutePath().normalize();
        Path file = folder.resolve(name).normalize();
        return file.startsWith(folder) && Files.isRegularFile(file) ? file : null;
    }

    @Nullable
    public static Clip get(String name, VoicechatServerApi api) {
        if (Links.isLink(name)) {
            Loaded loaded = LOADED.computeIfAbsent(name, key -> new Loaded(0,
                    CompletableFuture.supplyAsync(() -> download(key, api), LOADER),
                    new long[]{System.currentTimeMillis()}));
            loaded.lastUsed()[0] = System.currentTimeMillis();
            return loaded.clip().getNow(null);
        }
        Path file = resolve(name);
        if (file == null) return null;
        long modified;
        try {
            modified = Files.getLastModifiedTime(file).toMillis();
        } catch (IOException e) {
            return null;
        }
        Loaded loaded = LOADED.compute(name, (key, was) -> was != null && was.modified() == modified ? was
                : new Loaded(modified, CompletableFuture.supplyAsync(() -> load(file, api), LOADER),
                        new long[]{System.currentTimeMillis()}));
        loaded.lastUsed()[0] = System.currentTimeMillis();
        return loaded.clip().getNow(null);
    }

    public static long lengthMillis(String name) {
        Loaded loaded = LOADED.get(name);
        Clip clip = loaded == null ? null : loaded.clip().getNow(null);
        return clip == null ? -1 : (long) clip.length() * 20;
    }

    public static void forgetIdle() {
        long now = System.currentTimeMillis();
        LOADED.entrySet().removeIf(entry -> now - entry.getValue().lastUsed()[0] > IDLE_MILLIS);
    }

    public static void clear() {
        LOADED.clear();
    }

    @Nullable
    private static Clip download(String url, VoicechatServerApi api) {
        try {
            byte[] bytes = Links.download(url);
            String lower = url.toLowerCase(Locale.ROOT);
            short[] pcm;
            if (lower.contains(".wav")) {
                pcm = decodeWav(new java.io.ByteArrayInputStream(bytes));
            } else {
                var decoder = api.createMp3Decoder(new java.io.ByteArrayInputStream(bytes));
                if (decoder == null) throw new IOException("no mp3 decoder");
                AudioFormat format = decoder.getAudioFormat();
                pcm = toMono48k(decoder.decode(), format.getChannels(), format.getSampleRate());
            }
            OpusEncoder encoder = api.createEncoder(OpusEncoderMode.AUDIO);
            try {
                return encode(pcm, encoder::encode);
            } finally {
                encoder.close();
            }
        } catch (Exception e) {
            OpenChannel.LOGGER.warn("Station link {} could not be played: {}", url, e.toString());
            return null;
        }
    }

    @Nullable
    private static Clip load(Path file, VoicechatServerApi api) {
        try {
            short[] pcm = decode(file, api);
            OpusEncoder encoder = api.createEncoder(OpusEncoderMode.AUDIO);
            try {
                return encode(pcm, encoder::encode);
            } finally {
                encoder.close();
            }
        } catch (Exception e) {
            OpenChannel.LOGGER.warn("Station audio {} could not be read: {}", file.getFileName(), e.toString());
            return null;
        }
    }

    private static short[] decode(Path file, VoicechatServerApi api) throws Exception {
        if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".mp3")) {
            try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
                var decoder = api.createMp3Decoder(in);
                if (decoder == null) throw new IOException("no mp3 decoder");
                short[] samples = decoder.decode();
                AudioFormat format = decoder.getAudioFormat();
                return toMono48k(samples, format.getChannels(), format.getSampleRate());
            }
        }
        return decodeWav(Files.newInputStream(file));
    }

    private static short[] decodeWav(InputStream input) throws Exception {
        try (AudioInputStream raw = AudioSystem.getAudioInputStream(new BufferedInputStream(input))) {
            AudioFormat source = raw.getFormat();
            AudioFormat pcm = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, source.getSampleRate(), 16,
                    source.getChannels(), source.getChannels() * 2, source.getSampleRate(), false);
            try (AudioInputStream converted = AudioSystem.getAudioInputStream(pcm, raw)) {
                long most = (long) MOST_SECONDS * (long) source.getSampleRate() * source.getChannels() * 2;
                byte[] bytes = converted.readNBytes((int) Math.min(most, Integer.MAX_VALUE - 8));
                short[] samples = new short[bytes.length / 2];
                for (int i = 0; i < samples.length; i++) {
                    samples[i] = (short) ((bytes[2 * i] & 0xFF) | (bytes[2 * i + 1] << 8));
                }
                return toMono48k(samples, source.getChannels(), source.getSampleRate());
            }
        }
    }

    public static short[] toMono48k(short[] interleaved, int channels, float sampleRate) {
        int ways = Math.max(1, channels);
        int frames = interleaved.length / ways;
        float[] mono = new float[frames];
        for (int i = 0; i < frames; i++) {
            float sum = 0;
            for (int c = 0; c < ways; c++) sum += interleaved[i * ways + c];
            mono[i] = sum / ways;
        }
        double step = sampleRate / (double) RATE;
        int out = (int) Math.min((long) Math.floor(frames / step), (long) MOST_SECONDS * RATE);
        short[] result = new short[Math.max(0, out)];
        for (int i = 0; i < result.length; i++) {
            double at = i * step;
            int before = (int) at;
            int after = Math.min(before + 1, frames - 1);
            double t = at - before;
            result[i] = (short) Math.round(mono[before] * (1 - t) + mono[after] * t);
        }
        return result;
    }

    public static Clip encode(short[] pcm, Function<short[], byte[]> encoder) {
        List<byte[]> frames = new ArrayList<>(pcm.length / FRAME + 1);
        for (int start = 0; start < pcm.length; start += FRAME) {
            short[] frame = new short[FRAME];
            System.arraycopy(pcm, start, frame, 0, Math.min(FRAME, pcm.length - start));
            frames.add(encoder.apply(frame));
        }
        if (frames.isEmpty()) frames.add(encoder.apply(new short[FRAME]));
        return new Clip(List.copyOf(frames));
    }
}
