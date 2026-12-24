package dev.openchannel.voice;

import dev.openchannel.radio.Decoding;
import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.VolumeCategory;
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent;
import de.maxhenkel.voicechat.api.events.ClientSoundEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.PlayerDisconnectedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;
import de.maxhenkel.voicechat.api.packets.LocationalSoundPacket;
import de.maxhenkel.voicechat.api.packets.MicrophonePacket;
import de.maxhenkel.voicechat.api.packets.StaticSoundPacket;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.BlockRadioRegistry;
import dev.openchannel.radio.Modulation;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.signal.SignalFilter;
import dev.openchannel.signal.SignalStrength;
import dev.openchannel.signal.SignalPitch;
import dev.openchannel.signal.SignalSync;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@ForgeVoicechatPlugin
public final class OpenChannelVoicePlugin implements VoicechatPlugin {
    public static final String RADIO_CATEGORY = "oc_radio";

    @Nullable
    private static volatile VoicechatServerApi serverApi;

    private static final long RADIO_CHANNEL_MARKER = 0x0C4A_4E4E_454C_0000L;
    private static final long SPEAKER_CHANNEL_MARKER = 0x0C4A_4E4E_454C_0001L;
    private static final Map<UUID, UUID> RADIO_CHANNELS = new ConcurrentHashMap<>();

    @Override
    public String getPluginId() {
        return OpenChannel.MOD_ID;
    }

    @Override
    public void initialize(VoicechatApi api) {
        OpenChannel.LOGGER.info("Open Channel voice chat plugin initialized");
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartedEvent.class, this::onServerStarted);
        registration.registerEvent(VoicechatServerStoppedEvent.class, event -> {
            serverApi = null;
            Garble.clear();
            RADIO_CHANNELS.clear();
        });
        registration.registerEvent(MicrophonePacketEvent.class, this::onMicrophonePacket);
        registration.registerEvent(PlayerDisconnectedEvent.class, event -> RADIO_CHANNELS.remove(event.getPlayerUuid()));

        registration.registerEvent(ClientSoundEvent.class, event -> RadioActivity.transmitted());
        registration.registerEvent(ClientReceiveSoundEvent.StaticSound.class, event -> {
            if (!isRadioChannel(event.getId())) return;
            SignalStrength.Frame quality = SignalStrength.nextFrame(event.getId());
            SignalPitch.Frame pitch = SignalPitch.nextFrame(event.getId());
            float carried = RadioActivity.carriedVolume();
            SignalStrength.Frame volume = SignalStrength.known(event.getId()) ? SignalStrength.nextVolume(event.getId())
                    : new SignalStrength.Frame(carried, carried);
            RadioActivity.received(quality.end(), SignalStrength.spareDb(event.getId()));
            applyStatic(event, quality, pitch);
            atVolume(event, volume);
        });
        registration.registerEvent(ClientReceiveSoundEvent.LocationalSound.class, event -> {
            if (!isSpeakerChannel(event.getId())) return;
            SignalStrength.Frame volume = SignalStrength.nextVolume(event.getId());
            SignalStrength.Frame quality = SignalStrength.nextFrame(event.getId());
            SignalPitch.Frame pitch = SignalPitch.nextFrame(event.getId());
            applyStatic(event, quality, pitch);
            atVolume(event, volume);
        });
    }

    private static void atVolume(ClientReceiveSoundEvent event, SignalStrength.Frame volume) {
        if (event.getRawAudio() == null) return;
        event.setRawAudio(RadioAudio.atVolume(event.getRawAudio(), volume.start(), volume.end()));
    }

    private static void applyStatic(ClientReceiveSoundEvent event, SignalStrength.Frame quality,
                                    SignalPitch.Frame pitch) {
        short[] audio = event.getRawAudio();
        if (audio == null) return;
        boolean modules = ChannelAudio.has(event.getId());
        if (modules) audio = ChannelAudio.apply(event.getId(), audio);
        Modulation modulation = SignalFilter.mode(event.getId());
        event.setRawAudio(RadioAudio.apply(event.getId(), audio, quality.start(), quality.end(), pitch.end(),
                modulation));
    }

    private void onServerStarted(VoicechatServerStartedEvent event) {
        VoicechatServerApi api = event.getVoicechat();
        VolumeCategory category = api.volumeCategoryBuilder()
                .setId(RADIO_CATEGORY)
                .setName("Radio")
                .setDescription("Voices coming through Open Channel radios")
                .build();
        api.registerVolumeCategory(category);
        Garble.prepare(api);
        serverApi = api;
        OpenChannel.LOGGER.info("Voice chat server started; radios are available");
    }

    private void onMicrophonePacket(MicrophonePacketEvent event) {
        VoicechatConnection sender = event.getSenderConnection();
        if (sender == null) return;

        UUID senderId = sender.getPlayer().getUuid();
        RadioNetwork.SPEAKERS.mark(senderId, System.currentTimeMillis());
        VoicechatServerApi api = event.getVoicechat();
        AudioRouting.Plan plan = AudioRouting.planFor(RadioNetwork.snapshot(), senderId, api.getVoiceChatDistance());
        if (plan.isEmpty()) return;
        passOn(api, event.getPacket(), senderId, plan, Garble.of(api, event.getPacket().getOpusEncodedData()));
    }

    public static void passOn(VoicechatServerApi api, MicrophonePacket microphone, UUID senderId, AudioRouting.Plan plan,
                              Function<ScrambleCode, byte[]> garble) {
        long now = System.currentTimeMillis();
        byte[] voice = microphone.getOpusEncodedData();

        if (!plan.inEar().isEmpty()) {
            UUID channel = radioChannelOf(senderId);
            StaticSoundPacket clear = plan.inEarGarbled().size() == plan.inEar().size() ? null
                    : inEarPacket(microphone, channel, voice);
            Map<byte[], StaticSoundPacket> scrambled = new IdentityHashMap<>();
            for (Map.Entry<UUID, Float> receiver : plan.inEar().entrySet()) {
                StaticSoundPacket packet = clear;
                if (plan.inEarGarbled().contains(receiver.getKey())) {
                    ScrambleCode code = plan.inEarCode().getOrDefault(receiver.getKey(), ScrambleCode.NONE);
                    byte[] sound = Decoding.letsThrough(plan.inEarInterceptors()
                            .getOrDefault(receiver.getKey(), List.of()), code, now) ? voice : garble.apply(code);
                    if (sound == null) continue;
                    packet = scrambled.computeIfAbsent(sound, made -> inEarPacket(microphone, channel, made));
                }
                VoicechatConnection connection = usableConnection(api, receiver.getKey());
                if (connection == null || packet == null) continue;
                api.sendStaticSoundPacketTo(connection, packet);
                SignalSync.REPORTS.report(receiver.getKey(), channel, receiver.getValue(),
                        plan.inEarSpareDb().getOrDefault(receiver.getKey(), 0f),
                        plan.inEarVolume().getOrDefault(receiver.getKey(), 1f), now);
                SignalSync.REPORTS.reportPitch(receiver.getKey(), channel,
                        plan.inEarPitch().getOrDefault(receiver.getKey(), 1f), now);
                SignalSync.REPORTS.reportAudio(receiver.getKey(), channel,
                        plan.inEarAudio().getOrDefault(receiver.getKey(), List.of()), now);
                SignalSync.REPORTS.reportFilter(receiver.getKey(), channel,
                        plan.inEarModulation().getOrDefault(receiver.getKey(), Modulation.FM), now);
            }
        }

        for (AudioRouting.SpeakerOutput speaker : plan.speakers()) {
            float volume = BlockRadioRegistry.volumeOf(speaker.radioId());
            if (volume <= 0f) continue;
            byte[] sound = speaker.garbled() && !Decoding.letsThrough(speaker.interceptors(), speaker.code(), now)
                    ? garble.apply(speaker.code()) : voice;
            if (sound == null) continue;
            Vec3 at = speaker.position();
            UUID channel = speakerChannelOf(senderId, speaker.radioId());
            LocationalSoundPacket packet = microphone.locationalSoundPacketBuilder()
                    .channelId(channel)
                    .opusEncodedData(sound)
                    .position(api.createPosition(at.x, at.y, at.z))
                    .distance((float) api.getVoiceChatDistance())
                    .category(RADIO_CATEGORY)
                    .build();
            for (UUID listener : speaker.listeners()) {
                VoicechatConnection connection = usableConnection(api, listener);
                if (connection == null) continue;
                api.sendLocationalSoundPacketTo(connection, packet);
                SignalSync.REPORTS.reportSpeaker(listener, channel, speaker.quality(), volume, now);
                SignalSync.REPORTS.reportPitch(listener, channel, speaker.pitch(), now);
                SignalSync.REPORTS.reportAudio(listener, channel, speaker.audio(), now);
                SignalSync.REPORTS.reportFilter(listener, channel, speaker.modulation(), now);
            }
        }
    }

    private static StaticSoundPacket inEarPacket(MicrophonePacket microphone, UUID channel, byte[] sound) {
        return microphone.staticSoundPacketBuilder()
                .channelId(channel)
                .opusEncodedData(sound)
                .category(RADIO_CATEGORY)
                .build();
    }

    @Nullable
    private static VoicechatConnection usableConnection(VoicechatServerApi api, UUID player) {
        VoicechatConnection connection = api.getConnectionOf(player);
        return connection == null || !connection.isConnected() || connection.isDisabled() ? null : connection;
    }

    public static UUID speakerChannelOf(UUID player, UUID radio) {
        long mixed = player.getMostSignificantBits() ^ player.getLeastSignificantBits()
                ^ Long.rotateLeft(radio.getMostSignificantBits() ^ radio.getLeastSignificantBits(), 29) * 0x9E3779B97F4A7C15L;
        return new UUID(SPEAKER_CHANNEL_MARKER, mixed);
    }

    public static UUID radioChannelOf(UUID player) {
        return RADIO_CHANNELS.computeIfAbsent(player, id ->
                new UUID(RADIO_CHANNEL_MARKER, id.getMostSignificantBits() ^ id.getLeastSignificantBits()));
    }

    public static boolean isRadioChannel(UUID channel) {
        return channel != null && channel.getMostSignificantBits() == RADIO_CHANNEL_MARKER;
    }

    public static boolean isSpeakerChannel(UUID channel) {
        return channel != null && channel.getMostSignificantBits() == SPEAKER_CHANNEL_MARKER;
    }

    @Nullable
    public static VoicechatServerApi serverApi() {
        return serverApi;
    }
}
