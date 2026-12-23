package dev.openchannel.livetest;

import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import dev.openchannel.voice.OpenChannelVoicePlugin;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@ForgeVoicechatPlugin
public final class Ear implements VoicechatPlugin {
    private static final int WINDOW = 2_400;
    private static final Map<UUID, List<short[]>> TAPE = new LinkedHashMap<>();

    @Override
    public String getPluginId() {
        return "openchannel_livetest";
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(ClientReceiveSoundEvent.StaticSound.class, Ear::hear, -10_000);
        registration.registerEvent(ClientReceiveSoundEvent.LocationalSound.class, Ear::hear, -10_000);
    }

    private static void hear(ClientReceiveSoundEvent event) {
        UUID id = event.getId();
        short[] sound = event.getRawAudio();
        if (sound == null || !OpenChannelVoicePlugin.isRadioChannel(id) && !OpenChannelVoicePlugin.isSpeakerChannel(id)) return;
        synchronized (TAPE) {
            TAPE.computeIfAbsent(id, key -> new ArrayList<>()).add(sound.clone());
        }
    }

    public static void rewind() {
        synchronized (TAPE) {
            TAPE.clear();
        }
    }

    public static Heard heard() {
        synchronized (TAPE) {
            Map<UUID, short[]> out = new LinkedHashMap<>();
            TAPE.forEach((id, frames) -> {
                int length = frames.stream().mapToInt(one -> one.length).sum(), at = 0;
                short[] all = new short[length];
                for (short[] frame : frames) {
                    System.arraycopy(frame, 0, all, at, frame.length);
                    at += frame.length;
                }
                out.put(id, all);
            });
            return new Heard(out);
        }
    }

    public record Heard(Map<UUID, short[]> channels) {
        short[] longest() {
            return channels.values().stream().max(java.util.Comparator.comparingInt(one -> one.length)).orElse(new short[0]);
        }

        double seconds() {
            return longest().length / 48_000.0;
        }

        double loudness() {
            return loudnessOf(longest());
        }

        double tone(double hertz) {
            return toneIn(longest(), hertz);
        }

        boolean silent() {
            return seconds() < 0.1 || loudness() < 20;
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%d channel(s), %.1f s, loudness %.0f", channels.size(), seconds(), loudness());
        }
    }

    static double loudnessOf(short[] sound) {
        double sum = 0;
        for (short one : sound) sum += (double) one * one;
        return sound.length == 0 ? 0 : Math.sqrt(sum / sound.length);
    }

    static double toneIn(short[] sound, double hertz) {
        double tone = 0, all = 0;
        for (int from = 0; from + WINDOW <= sound.length; from += WINDOW) {
            double re = 0, im = 0, power = 0, weights = 0;
            for (int i = 0; i < WINDOW; i++) {
                double weight = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / WINDOW), x = sound[from + i];
                double angle = 2 * Math.PI * hertz * i / 48_000;
                re += x * weight * Math.cos(angle);
                im += x * weight * Math.sin(angle);
                power += x * x * weight;
                weights += weight;
            }
            tone += 2 * (re * re + im * im) / (weights * weights);
            all += power / weights;
        }
        return all < 1 ? 0 : Math.min(1, tone / all);
    }

    static void save(short[] sound, Path file) {
        ByteBuffer out = ByteBuffer.allocate(44 + sound.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        out.put("RIFF".getBytes()).putInt(36 + sound.length * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1)
                .putShort((short) 1).putInt(48_000).putInt(96_000).putShort((short) 2).putShort((short) 16)
                .put("data".getBytes()).putInt(sound.length * 2);
        for (short one : sound) out.putShort(one);
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, out.array());
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static short[] load(Path file) {
        try {
            byte[] all = Files.readAllBytes(file);
            int at = 12;
            ByteBuffer in = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
            while (!new String(all, at, 4).equals("data")) at += 8 + in.getInt(at + 4);
            short[] out = new short[Math.min(in.getInt(at + 4), all.length - at - 8) / 2];
            in.position(at + 8);
            in.asShortBuffer().get(out);
            return out;
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static short[] tone(double hertz, double seconds) {
        short[] out = new short[(int) (48_000 * seconds)];
        for (int i = 0; i < out.length; i++) out[i] = (short) Math.round(7_000 * Math.sin(2 * Math.PI * hertz * i / 48_000));
        return Arrays.copyOf(out, out.length);
    }
}
