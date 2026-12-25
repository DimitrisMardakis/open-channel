package dev.openchannel.signal;

import dev.openchannel.rack.circuit.AudioStep;
import dev.openchannel.radio.SoundMode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SignalReports {
    public static final int MIN_CHANGE_PERCENT = 2;
    public static final int MIN_CHANGE_PERMILLE = 2;
    public static final long FORGET_AFTER_MILLIS = 5_000;
    public static final int FEEDBACK_STEPS = 20;

    private record Key(UUID listener, UUID channel) {}

    private record Report(float quality, float spareDb, float volume, long millis) {}

    private record PitchReport(float pitch, long millis) {}

    private record FilterReport(SoundMode sound, float feedback, long millis) {}

    private record AudioReport(List<AudioStep> steps, long millis) {}

    public record Update(UUID channel, int percent, int spareTenths, int volume) {
        public Update(UUID channel, int percent, int spareTenths) {
            this(channel, percent, spareTenths, 100);
        }

        public float spareDb() {
            return spareTenths / 10f;
        }
    }

    public record PitchUpdate(UUID channel, int permille) {}

    public record FilterUpdate(UUID channel, int sound, int feedback) {
        public FilterUpdate(UUID channel, int sound) {
            this(channel, sound, 0);
        }
    }

    public record AudioUpdate(UUID channel, List<AudioStep> steps) {
        public AudioUpdate {
            steps = List.copyOf(steps);
        }
    }

    private final Map<Key, Report> latest = new ConcurrentHashMap<>();
    private final Map<Key, Update> sent = new HashMap<>();
    private final Map<Key, PitchReport> latestPitch = new ConcurrentHashMap<>();
    private final Map<Key, Integer> sentPitch = new HashMap<>();
    private final Map<Key, FilterReport> latestFilter = new ConcurrentHashMap<>();
    private final Map<Key, FilterUpdate> sentFilter = new HashMap<>();
    private final Map<Key, AudioReport> latestAudio = new ConcurrentHashMap<>();
    private final Map<Key, List<AudioStep>> sentAudio = new HashMap<>();

    public void report(UUID listener, UUID channel, float quality, long nowMillis) {
        report(listener, channel, quality, 0f, nowMillis);
    }

    public void report(UUID listener, UUID channel, float quality, float spareDb, long nowMillis) {
        report(listener, channel, quality, spareDb, 1f, nowMillis);
    }

    public void report(UUID listener, UUID channel, float quality, float spareDb, float volume, long nowMillis) {
        latest.put(new Key(listener, channel), new Report(quality, spareDb, volume, nowMillis));
    }

    public void reportSpeaker(UUID listener, UUID channel, float quality, float volume, long nowMillis) {
        latest.put(new Key(listener, channel), new Report(quality, 0f, volume, nowMillis));
    }

    public void reportPitch(UUID listener, UUID channel, float pitch, long nowMillis) {
        latestPitch.put(new Key(listener, channel), new PitchReport(pitch, nowMillis));
    }

    public void reportFilter(UUID listener, UUID channel, SoundMode sound, long nowMillis) {
        reportFilter(listener, channel, sound, 0f, nowMillis);
    }

    public void reportFilter(UUID listener, UUID channel, SoundMode sound, float feedback, long nowMillis) {
        latestFilter.put(new Key(listener, channel), new FilterReport(sound, feedback, nowMillis));
    }

    public void reportAudio(UUID listener, UUID channel, List<AudioStep> steps, long nowMillis) {
        latestAudio.put(new Key(listener, channel), new AudioReport(List.copyOf(steps), nowMillis));
    }

    public static int percent(float quality) {
        return Math.clamp(Math.round(quality * 100f), 1, 100);
    }

    public static int permille(float pitch) {
        return Math.clamp(Math.round(pitch * 1000f), 500, 1500);
    }

    public Map<UUID, List<Update>> collectUpdates(long nowMillis) {
        Map<UUID, List<Update>> updates = new HashMap<>();
        Iterator<Map.Entry<Key, Report>> it = latest.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Key, Report> entry = it.next();
            Key key = entry.getKey();
            Report report = entry.getValue();
            if (nowMillis - report.millis() > FORGET_AFTER_MILLIS) {
                it.remove();
                sent.remove(key);
                continue;
            }
            Update now = new Update(key.channel(), percent(report.quality()), Math.round(report.spareDb() * 10f),
                    Math.clamp(Math.round(report.volume() * 100f), 0, 100));
            Update last = sent.get(key);
            if (last != null && last.spareTenths() == now.spareTenths() && last.volume() == now.volume()
                    && Math.abs(last.percent() - now.percent()) < MIN_CHANGE_PERCENT) continue;
            sent.put(key, now);
            updates.computeIfAbsent(key.listener(), l -> new ArrayList<>()).add(now);
        }
        sent.keySet().retainAll(latest.keySet());
        return updates;
    }

    public Map<UUID, List<PitchUpdate>> collectPitchUpdates(long nowMillis) {
        Map<UUID, List<PitchUpdate>> updates = new HashMap<>();
        Iterator<Map.Entry<Key, PitchReport>> it = latestPitch.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Key, PitchReport> entry = it.next();
            Key key = entry.getKey();
            PitchReport report = entry.getValue();
            if (nowMillis - report.millis() > FORGET_AFTER_MILLIS) {
                it.remove();
                sentPitch.remove(key);
                continue;
            }
            int permille = permille(report.pitch());
            Integer last = sentPitch.get(key);
            if (last != null && Math.abs(last - permille) < MIN_CHANGE_PERMILLE) continue;
            sentPitch.put(key, permille);
            updates.computeIfAbsent(key.listener(), l -> new ArrayList<>()).add(new PitchUpdate(key.channel(), permille));
        }
        sentPitch.keySet().retainAll(latestPitch.keySet());
        return updates;
    }

    public Map<UUID, List<FilterUpdate>> collectFilterUpdates(long nowMillis) {
        Map<UUID, List<FilterUpdate>> updates = new HashMap<>();
        Iterator<Map.Entry<Key, FilterReport>> it = latestFilter.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Key, FilterReport> entry = it.next();
            Key key = entry.getKey();
            FilterReport report = entry.getValue();
            if (nowMillis - report.millis() > FORGET_AFTER_MILLIS) {
                it.remove();
                sentFilter.remove(key);
                continue;
            }
            FilterUpdate update = new FilterUpdate(key.channel(), report.sound().ordinal(),
                    Math.clamp(Math.round(report.feedback() * FEEDBACK_STEPS), 0, FEEDBACK_STEPS));
            if (update.equals(sentFilter.get(key))) continue;
            sentFilter.put(key, update);
            updates.computeIfAbsent(key.listener(), l -> new ArrayList<>()).add(update);
        }
        sentFilter.keySet().retainAll(latestFilter.keySet());
        return updates;
    }

    public Map<UUID, List<AudioUpdate>> collectAudioUpdates(long nowMillis) {
        Map<UUID, List<AudioUpdate>> updates = new HashMap<>();
        Iterator<Map.Entry<Key, AudioReport>> it = latestAudio.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Key, AudioReport> entry = it.next();
            Key key = entry.getKey();
            AudioReport report = entry.getValue();
            List<AudioStep> last = sentAudio.get(key);
            if (nowMillis - report.millis() > FORGET_AFTER_MILLIS) {
                it.remove();
                if (sentAudio.remove(key) != null) {
                    updates.computeIfAbsent(key.listener(), l -> new ArrayList<>())
                            .add(new AudioUpdate(key.channel(), List.of()));
                }
                continue;
            }
            if (report.steps().equals(last == null ? List.of() : last)) continue;
            if (report.steps().isEmpty()) sentAudio.remove(key);
            else sentAudio.put(key, report.steps());
            updates.computeIfAbsent(key.listener(), l -> new ArrayList<>())
                    .add(new AudioUpdate(key.channel(), report.steps()));
        }
        return updates;
    }

    public void forget(UUID listener) {
        latest.keySet().removeIf(key -> key.listener().equals(listener));
        sent.keySet().removeIf(key -> key.listener().equals(listener));
        latestPitch.keySet().removeIf(key -> key.listener().equals(listener));
        sentPitch.keySet().removeIf(key -> key.listener().equals(listener));
        latestFilter.keySet().removeIf(key -> key.listener().equals(listener));
        sentFilter.keySet().removeIf(key -> key.listener().equals(listener));
        latestAudio.keySet().removeIf(key -> key.listener().equals(listener));
        sentAudio.keySet().removeIf(key -> key.listener().equals(listener));
    }

    public void clear() {
        latest.clear();
        sent.clear();
        latestPitch.clear();
        sentPitch.clear();
        latestFilter.clear();
        sentFilter.clear();
        latestAudio.clear();
        sentAudio.clear();
    }
}
