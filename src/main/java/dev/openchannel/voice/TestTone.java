package dev.openchannel.voice;

import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiochannel.AudioPlayer;
import de.maxhenkel.voicechat.api.audiochannel.StaticAudioChannel;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoderMode;
import net.minecraft.server.level.ServerLevel;

import java.util.UUID;

public final class TestTone {
    public static final int FRAME = 960;
    public static final int FRAMES = 75;
    private static final int FADE = 480;
    private static final double RATE = 48_000.0;
    private static final double HZ = 1_000.0;
    private static final double AMPLITUDE = 7_000.0;
    private static final UUID SENDER = new UUID(0x0C4A4E4E454C0002L, 0x54455354L);
    public static final UUID CHANNEL = OpenChannelVoicePlugin.radioChannelOf(SENDER);

    private TestTone() {}

    public static short[] samples() {
        short[] audio = new short[FRAME * FRAMES];
        for (int i = 0; i < audio.length; i++) {
            double envelope = Math.min(1.0, Math.min(i, audio.length - 1 - i) / (double) FADE);
            audio[i] = (short) Math.round(Math.sin(2.0 * Math.PI * HZ * i / RATE) * AMPLITUDE * envelope);
        }
        return audio;
    }

    public static boolean play(VoicechatServerApi api, VoicechatConnection target, ServerLevel level, Runnable onStopped) {
        StaticAudioChannel channel = api.createStaticAudioChannel(CHANNEL, api.fromServerLevel(level), target);
        if (channel == null) return false;
        channel.setCategory(OpenChannelVoicePlugin.RADIO_CATEGORY);
        OpusEncoder encoder = api.createEncoder(OpusEncoderMode.AUDIO);
        AudioPlayer player = api.createAudioPlayer(channel, encoder, samples());
        if (onStopped != null) player.setOnStopped(onStopped);
        player.startPlaying();
        return true;
    }
}
