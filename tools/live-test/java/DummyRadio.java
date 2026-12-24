package dev.openchannel.livetest;

import com.mojang.authlib.GameProfile;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiosender.AudioSender;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoderMode;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioState;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.radio.ScrambleSeal;
import dev.openchannel.registry.ModItems;
import dev.openchannel.voice.OpenChannelVoicePlugin;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

public final class DummyRadio {
    public static final int FRAME = 960;
    private static final int RATE = 48_000;
    private static final double LOUDNESS = 7_000;
    private static final List<DummyRadio> TALKING = new CopyOnWriteArrayList<>();
    public static final AtomicLong PACKETS = new AtomicLong(), REFUSED = new AtomicLong(), NANOS = new AtomicLong();
    public static volatile Throwable broken;

    public final ServerPlayer player;
    public final String name;
    private volatile double hertz;
    private volatile short[] speech;
    private int at;
    private double phase;
    private AudioSender sender;
    private OpusEncoder encoder;

    private static final class Nowhere extends Connection {
        Nowhere() {
            super(PacketFlow.SERVERBOUND);
        }

        @Override
        public void send(Packet<?> packet) {}

        @Override
        public void send(Packet<?> packet, PacketSendListener listener) {}

        @Override
        public void send(Packet<?> packet, PacketSendListener listener, boolean flush) {}
    }

    public DummyRadio(ServerLevel level, String name, double x, double y, double z, int hundredths) {
        this.name = name;
        GameProfile profile = new GameProfile(UUIDUtil.createOfflinePlayerUUID(name), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        Connection connection = new Nowhere();
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().flying = true;
        player.setNoGravity(true);
        player.getInventory().clearContent();
        player.getInventory().setItem(0, radio(hundredths));
        move(x, y, z);
    }

    public static ItemStack radio(int hundredths) {
        ItemStack stack = new ItemStack(ModItems.HANDHELD_RADIO.get());
        RadioState.of(stack).setFrequency(Frequency.ofHundredths(hundredths));
        RadioState.of(stack).setOn(true);
        return stack;
    }

    public UUID id() {
        return player.getUUID();
    }

    public void move(double x, double y, double z) {
        player.moveTo(x, y, z, 0, 0);
        player.serverLevel().getChunkSource().move(player);
    }

    public void tune(int hundredths) {
        RadioState.of(player.getInventory().getItem(0)).setFrequency(Frequency.ofHundredths(hundredths));
    }

    public void power(boolean on) {
        RadioState.of(player.getInventory().getItem(0)).setOn(on);
    }

    public void code(int code) {
        lock(player, code);
    }

    public static void lock(ServerPlayer player, int code) {
        RadioState.of(player.getInventory().getItem(0)).setSealedCode(code == 0 ? null
                : ScrambleSeal.of(player.server).close(new ScrambleCode(code)));
    }

    public DummyRadio tone(double hertz) {
        this.hertz = hertz;
        speech = null;
        start();
        return this;
    }

    public void say(short[] words) {
        at = 0;
        speech = words;
        start();
    }

    private void start() {
        if (!TALKING.contains(this)) TALKING.add(this);
    }

    public void hush() {
        TALKING.remove(this);
    }

    public static void hushAll() {
        TALKING.clear();
    }

    public void leave() {
        hush();
        player.server.getPlayerList().remove(player);
    }

    private short[] frame() {
        short[] out = new short[FRAME], words = speech;
        for (int i = 0; i < FRAME; i++) {
            if (words != null) {
                out[i] = words[at++ % words.length];
            } else {
                out[i] = (short) Math.round(Math.sin(phase) * LOUDNESS);
                phase = (phase + 2 * Math.PI * hertz / RATE) % (2 * Math.PI);
            }
        }
        return out;
    }

    private void send(VoicechatServerApi api) {
        if (sender == null) {
            VoicechatConnection connection = api.getConnectionOf(id());
            if (connection == null) return;
            sender = api.createAudioSender(connection);
            if (!api.registerAudioSender(sender)) throw new IllegalStateException("no sender for " + name);
            encoder = api.createEncoder(OpusEncoderMode.AUDIO);
        }
        byte[] sound = encoder.encode(frame());
        long from = System.nanoTime();
        boolean sent = sender.send(sound);
        NANOS.addAndGet(System.nanoTime() - from);
        (sent ? PACKETS : REFUSED).incrementAndGet();
    }

    public static void startVoices() {
        Thread thread = new Thread(() -> {
            long next = System.nanoTime();
            while (true) {
                next += 20_000_000L;
                long wait = next - System.nanoTime();
                try {
                    if (wait > 0) Thread.sleep(wait / 1_000_000L, (int) (wait % 1_000_000L));
                    else if (wait < -200_000_000L) next = System.nanoTime();
                    VoicechatServerApi api = OpenChannelVoicePlugin.serverApi();
                    if (api == null) continue;
                    for (DummyRadio one : TALKING) one.send(api);
                } catch (InterruptedException e) {
                    return;
                } catch (Throwable e) {
                    broken = e;
                    e.printStackTrace();
                }
            }
        }, "dummy-voices");
        thread.setDaemon(true);
        thread.start();
    }
}
