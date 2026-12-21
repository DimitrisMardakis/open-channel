package dev.openchannel.station;

import de.maxhenkel.voicechat.api.Position;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiochannel.AudioChannel;
import de.maxhenkel.voicechat.api.audiochannel.LocationalAudioChannel;
import dev.openchannel.OpenChannel;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Modulation;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.signal.SignalSync;
import dev.openchannel.voice.AudioRouting;
import dev.openchannel.voice.OpenChannelVoicePlugin;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public final class StationBroadcaster {
    private static final long FRAME_MILLIS = 20;
    private static final int TICKS_BETWEEN_CLEANUPS = 20 * 30;

    private record Ear(UUID player, UUID channel, VoicechatConnection connection,
                       de.maxhenkel.voicechat.api.ServerLevel level) {}

    private record Speaker(UUID channel, de.maxhenkel.voicechat.api.ServerLevel level, Position position) {}

    private record Key(UUID channel, @Nullable UUID listener) {}

    private record OnAir(UUID station, long since, boolean wraps, @Nullable StationClips.Clip clip,
                         @Nullable LiveStreams.Stream stream, List<Ear> ears, List<Speaker> speakers) {}
    private static final java.util.random.RandomGenerator RANDOM = new java.util.Random();
    private static final long WARM_AHEAD_MILLIS = 30_000;

    private static final class Held {
        final AudioChannel channel;
        volatile long lastFrame;

        Held(AudioChannel channel, long lastFrame) {
            this.channel = channel;
            this.lastFrame = lastFrame;
        }
    }

    private static final long KEEP_CHANNEL_FRAMES = 60_000 / FRAME_MILLIS;
    private static volatile List<OnAir> onAir = List.of();
    private static volatile Map<UUID, Integer> receiving = Map.of();
    private static final Map<Key, Held> CHANNELS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long EPOCH = System.currentTimeMillis();
    @Nullable private static ScheduledExecutorService clock;
    @Nullable private static ScheduledFuture<?> beat;
    private static long nextFrame;
    private static int ticks;

    private StationBroadcaster() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> stop());
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent.class,
                event -> CHANNELS.keySet().removeIf(key -> event.getEntity().getUUID().equals(key.listener())));
    }

    public static int receiversOf(UUID station) {
        return receiving.getOrDefault(station, 0);
    }

    public static long frameNow() {
        return (System.currentTimeMillis() - EPOCH) / FRAME_MILLIS;
    }

    private static void tick(MinecraftServer server) {
        VoicechatServerApi api = OpenChannelVoicePlugin.serverApi();
        if (api == null) {
            onAir = List.of();
            return;
        }
        if (++ticks % TICKS_BETWEEN_CLEANUPS == 0) {
            StationClips.forgetIdle();
            LiveStreams.forgetIdle();
        }
        StationStore stations = StationStore.of(server);
        RadioNetwork.Snapshot snapshot = RadioNetwork.snapshot();
        double hearing = api.getVoiceChatDistance();
        long now = System.currentTimeMillis();
        List<OnAir> next = new ArrayList<>();
        Map<UUID, Integer> counted = new HashMap<>();
        for (Station station : stations.all()) {
            if (station.transmitter() != null && transmitterGone(server, station)) continue;
            if (!station.playing()) continue;
            if (!stations.knows(station.source())) continue;
            if (moveOn(server, api, stations, station, now)) continue;
            ServerLevel home = server.getLevel(station.dimension());
            if (home == null || dev.openchannel.radio.AntennaStore.of(home).stationLeftOff(station.id())) continue;
            Station airing = Transmitter.onAir(home, station);
            List<RadioNetwork.Link> links = StationRouting.receivers(snapshot, airing,
                    Transmitter.feedOf(home, airing));
            counted.put(station.id(), links.size());
            air(server, api, stations, snapshot, hearing, now, airing, links, next);
        }
        rebroadcast(server, api, stations, snapshot, hearing, now, next);
        onAir = List.copyOf(next);
        receiving = Map.copyOf(counted);
        if (!next.isEmpty()) start();
    }

    private static void air(MinecraftServer server, VoicechatServerApi api, StationStore stations,
                            RadioNetwork.Snapshot snapshot, double hearing, long now, Station station,
                            List<RadioNetwork.Link> links, List<OnAir> next) {
        boolean live = stations.isLive(station.source());
        StationClips.Clip clip = live ? null : StationClips.get(station.source(), api);
        if (links.isEmpty() || !station.sounding()) return;
        LiveStreams.Stream stream = live ? LiveStreams.want(station.source(), api) : null;
        if (clip == null && stream == null) return;
        AudioRouting.Plan plan = AudioRouting.fromLinks(snapshot, links, station.id(), hearing);
        if (plan.isEmpty()) return;
        Modulation modulation = BandPlan.DEFAULT.band(station.frequency()).modulation();
        UUID inEar = OpenChannelVoicePlugin.radioChannelOf(station.id());
        List<Ear> ears = new ArrayList<>();
        for (Map.Entry<UUID, Float> heard : plan.inEar().entrySet()) {
            UUID player = heard.getKey();
            ServerPlayer online = server.getPlayerList().getPlayer(player);
            VoicechatConnection connection = api.getConnectionOf(player);
            if (online == null || connection == null || !connection.isConnected() || connection.isDisabled()) {
                continue;
            }
            ears.add(new Ear(player, inEar, connection, api.fromServerLevel(online.serverLevel())));
            SignalSync.REPORTS.report(player, inEar, heard.getValue(), now);
            SignalSync.REPORTS.reportPitch(player, inEar, plan.inEarPitch().getOrDefault(player, 1f), now);
            SignalSync.REPORTS.reportAudio(player, inEar, plan.inEarAudio().getOrDefault(player, List.of()), now);
            SignalSync.REPORTS.reportFilter(player, inEar, modulation, now);
        }
        List<Speaker> speakers = new ArrayList<>();
        for (AudioRouting.SpeakerOutput speaker : plan.speakers()) {
            ServerLevel level = server.getLevel(speaker.dimension());
            if (level == null) continue;
            Vec3 at = speaker.position();
            UUID channel = OpenChannelVoicePlugin.speakerChannelOf(station.id(), speaker.radioId());
            speakers.add(new Speaker(channel, api.fromServerLevel(level), api.createPosition(at.x, at.y, at.z)));
            for (UUID listener : speaker.listeners()) {
                SignalSync.REPORTS.report(listener, channel, speaker.quality(), now);
                SignalSync.REPORTS.reportPitch(listener, channel, speaker.pitch(), now);
                SignalSync.REPORTS.reportAudio(listener, channel, speaker.audio(), now);
                SignalSync.REPORTS.reportFilter(listener, channel, modulation, now);
            }
        }
        if (!ears.isEmpty() || !speakers.isEmpty()) {
            next.add(new OnAir(station.id(), station.playback().since(), station.mode() == PlayMode.LOOP_SAME,
                    clip, stream, List.copyOf(ears), List.copyOf(speakers)));
        }
    }

    private static void rebroadcast(MinecraftServer server, VoicechatServerApi api, StationStore stations,
                                    RadioNetwork.Snapshot snapshot, double hearing, long now, List<OnAir> next) {
        for (Map.Entry<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>,
                dev.openchannel.signal.Relay> each : snapshot.relays().entrySet()) {
            dev.openchannel.signal.Relay relay = each.getValue();
            ServerLevel home = server.getLevel(each.getKey());
            if (home == null) continue;
            for (dev.openchannel.rack.circuit.SiteCircuits.Translator translator : relay.circuits().translators()) {
                int listening = relay.indexOf(translator.listensOn());
                if (listening < 0) continue;
                Station heardStation = null;
                float heard = 0f;
                for (Station listed : stations.all()) {
                    if (!listed.dimension().equals(each.getKey()) || listed.site() == null) continue;
                    Station station = Transmitter.onAir(home, listed);
                    if (!station.frequency().equals(translator.hears())) continue;
                    if (!station.playing() || !station.sounding() || !stations.knows(station.source())) continue;
                    StationRouting.Feed feed = Transmitter.feedOf(home, station);
                    if (feed.antennas().isEmpty()) continue;
                    float quality = relay.reachFromAntennasWithPath(feed.antennas(), station.frequency(),
                            station.site().lossDb()).at(listening);
                    if (quality > heard) {
                        heard = quality;
                        heardStation = station;
                    }
                }
                if (heardStation == null) continue;
                Station relayed = relayedAs(heardStation, translator);
                float strength = heard;
                List<RadioNetwork.Link> links = new ArrayList<>();
                for (RadioNetwork.Link link : StationRouting.receivers(snapshot, relayed,
                        Transmitter.feedOf(home, relayed))) {
                    float quality = link.quality() * strength;
                    if (quality <= 0f) continue;
                    List<dev.openchannel.rack.circuit.AudioStep> audio = new ArrayList<>(translator.audio());
                    audio.addAll(link.audio());
                    links.add(new RadioNetwork.Link(link.receiver(), quality, link.pitch() * translator.pitch(), audio));
                }
                air(server, api, stations, snapshot, hearing, now, relayed, links, next);
            }
        }
    }

    public static Station relayedAs(Station heard, dev.openchannel.rack.circuit.SiteCircuits.Translator translator) {
        UUID id = UUID.nameUUIDFromBytes(("relayed:" + translator.receiver().rack().asLong() + ":"
                + translator.receiver().bay()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return new Station(id, heard.dimension(), translator.receiver().rack(), heard.name(), translator.sends(),
                heard.source(), true, heard.playback(), heard.mode(),
                new dev.openchannel.signal.Antenna.Cabled(translator.site(), dev.openchannel.signal.Feeder.NONE, 0),
                translator.transmitter());
    }

    private static boolean transmitterGone(MinecraftServer server, Station station) {
        ServerLevel home = server.getLevel(station.dimension());
        if (home == null) return false;
        Transmitter.Route route =
                dev.openchannel.rack.RackModuleStore.of(home).routeOf(station.transmitter());
        if (route.status() != Transmitter.Status.NO_TRANSMITTER) return false;
        StationBlockEntity.feedTransmitter(server, station, null);
        return true;
    }

    @Nullable
    public static dev.openchannel.rack.AudioSource.Frames framesOf(Station station) {
        VoicechatServerApi api = OpenChannelVoicePlugin.serverApi();
        MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (api == null || server == null || !station.playing()) return null;
        StationStore stations = StationStore.of(server);
        if (!stations.knows(station.source())) return null;
        if (stations.isLive(station.source())) {
            LiveStreams.Stream stream = LiveStreams.want(station.source(), api);
            return stream == null ? null : stream::frameFor;
        }
        StationClips.Clip clip = StationClips.get(station.source(), api);
        if (clip == null) return null;
        boolean wraps = station.mode() == PlayMode.LOOP_SAME;
        long since = station.playback().since();
        return frame -> {
            long index = Math.floorDiv(EPOCH + frame * FRAME_MILLIS - since, FRAME_MILLIS);
            if (!wraps && (index < 0 || index >= clip.length())) return null;
            return clip.frame(index);
        };
    }

    private static void warm(StationStore stations, String source, VoicechatServerApi api) {
        if (source.isBlank() || stations.isLive(source) || !stations.knows(source)) return;
        StationClips.get(source, api);
    }

    private static boolean moveOn(MinecraftServer server, VoicechatServerApi api, StationStore stations,
                                  Station station, long now) {
        if (!station.sounding() || station.mode() == PlayMode.LOOP_SAME) return false;
        long length = StationClips.lengthMillis(station.source());
        if (length <= 0) return false;
        long position = station.playback().positionAt(now);
        if (position < length) {
            if (station.mode() == PlayMode.LOOP_ALL && length - position < WARM_AHEAD_MILLIS) {
                warm(stations, Playlist.step(stations.entries(StationClips.availableRecently()), station.source(),
                        true), api);
            }
            return false;
        }
        String next = Playlist.afterEnd(stations.entries(StationClips.availableRecently()), station.source(),
                station.mode(), RANDOM);
        StationBlockEntity.change(server, station, next, Playback.runningFrom(0, now));
        warm(stations, next, api);
        return true;
    }

    private static synchronized void start() {
        if (beat != null && !beat.isDone()) return;
        if (clock == null) {
            clock = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "openchannel-stations");
                thread.setDaemon(true);
                return thread;
            });
        }
        nextFrame = frameNow();
        beat = clock.scheduleAtFixedRate(StationBroadcaster::sendDue, 0, FRAME_MILLIS, TimeUnit.MILLISECONDS);
    }

    private static synchronized void stop() {
        if (beat != null) beat.cancel(false);
        beat = null;
        if (clock != null) clock.shutdownNow();
        clock = null;
        onAir = List.of();
        receiving = Map.of();
        CHANNELS.clear();
        StationClips.clear();
        LiveStreams.clear();
    }

    private static void sendDue() {
        try {
            VoicechatServerApi api = OpenChannelVoicePlugin.serverApi();
            List<OnAir> now = onAir;
            long due = frameNow();
            if (due - nextFrame > 5) nextFrame = due;
            if (api == null || now.isEmpty()) {
                nextFrame = due + 1;
            } else {
                while (nextFrame <= due) {
                    send(api, now, nextFrame);
                    nextFrame++;
                }
            }
            CHANNELS.values().removeIf(held -> held.channel.isClosed() || due - held.lastFrame > KEEP_CHANNEL_FRAMES);
        } catch (Exception e) {
            OpenChannel.LOGGER.warn("Station broadcast frame failed: {}", e.toString());
        }
    }

    private static void send(VoicechatServerApi api, List<OnAir> now, long frame) {
        double hearing = api.getVoiceChatDistance();
        for (OnAir station : now) {
            byte[] opus;
            if (station.stream() != null) {
                opus = station.stream().frameFor(frame);
                if (opus == null) continue;
            } else {
                long index = Math.floorDiv(EPOCH + frame * FRAME_MILLIS - station.since(), FRAME_MILLIS);
                if (!station.wraps() && (index < 0 || index >= station.clip().length())) continue;
                opus = station.clip().frame(index);
            }
            for (Ear ear : station.ears()) {
                Key id = new Key(ear.channel(), ear.player());
                Held held = CHANNELS.get(id);
                if (held == null || held.channel.isClosed()) {
                    AudioChannel channel = api.createStaticAudioChannel(ear.channel(), ear.level(), ear.connection());
                    if (channel == null) continue;
                    channel.setCategory(OpenChannelVoicePlugin.RADIO_CATEGORY);
                    held = new Held(channel, frame);
                    CHANNELS.put(id, held);
                }
                held.lastFrame = frame;
                held.channel.send(opus);
            }
            for (Speaker speaker : station.speakers()) {
                Key id = new Key(speaker.channel(), null);
                Held held = CHANNELS.get(id);
                LocationalAudioChannel located = held != null && held.channel instanceof LocationalAudioChannel known
                        && !known.isClosed() ? known : null;
                if (located == null) {
                    located = api.createLocationalAudioChannel(speaker.channel(), speaker.level(),
                            speaker.position());
                    if (located == null) continue;
                    located.setCategory(OpenChannelVoicePlugin.RADIO_CATEGORY);
                    located.setDistance((float) hearing);
                    held = new Held(located, frame);
                    CHANNELS.put(id, held);
                } else {
                    located.updateLocation(speaker.position());
                }
                held.lastFrame = frame;
                located.send(opus);
            }
        }
    }
}
