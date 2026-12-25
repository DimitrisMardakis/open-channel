package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.network.SignalFilterPayload;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.Pickup;
import dev.openchannel.radio.RadioNetwork.Listener;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.radio.SoundMode;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.SignalReports;
import dev.openchannel.signal.SpeakerActivity;
import dev.openchannel.voice.AudioRouting;
import dev.openchannel.voice.Howl;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PickupTests {
    private static final Frequency A = Frequency.ofHundredths(9835), B = Frequency.ofHundredths(10110);
    private static final SignalModel MODEL = SignalModel.forRange(256, 12);
    private static final Pickup.Settings ON = Pickup.Settings.DEFAULTS;
    private static final double HEARING = 48;

    private PickupTests() {}

    private static final class Scene {
        final List<RadioDevice> radios = new ArrayList<>();
        final List<Listener> players = new ArrayList<>();

        UUID player(double x) {
            UUID id = UUID.randomUUID();
            players.add(new Listener(id, Level.OVERWORLD, new Vec3(x, 64, 0)));
            return id;
        }

        UUID player(double x, Frequency frequency, ScrambleCode code) {
            UUID id = player(x);
            radios.add(new RadioDevice(UUID.randomUUID(), id, Level.OVERWORLD, new Vec3(x, 64, 0), frequency, true,
                    true).withCode(code));
            return id;
        }

        UUID player(double x, Frequency frequency) {
            return player(x, frequency, ScrambleCode.NONE);
        }

        UUID placed(double x, Frequency frequency, float volume, ScrambleCode code) {
            UUID id = UUID.randomUUID();
            radios.add(new RadioDevice(id, null, Level.OVERWORLD, new Vec3(x, 64, 0), frequency, false, true, 0.0,
                    Vec3.ZERO, code, volume));
            return id;
        }

        Snapshot snapshot() {
            return Snapshot.of(radios, players, MODEL);
        }

        AudioRouting.Plan plan(UUID speaker, Pickup.Settings settings, UUID... talking) {
            return AudioRouting.planFor(snapshot(), speaker, HEARING, settings.voiceReach(true, false), settings,
                    Set.of(talking)::contains);
        }
    }

    private static Pickup.Settings with(boolean yourself, double blocks, boolean voices, boolean placed, double feedback) {
        return new Pickup.Settings(yourself, blocks, voices, placed, 0.5, 250, feedback, 0.35);
    }

    @GameTest(template = "empty")
    public static void aHandheldPicksUpPeopleNearbyOnlyWhileItsHolderTalks(GameTestHelper helper) {
        Scene scene = new Scene();
        UUID holder = scene.player(0, A), beside = scene.player(2), away = scene.player(6), gone = scene.player(9);
        UUID listener = scene.player(150, A);

        check(helper, scene.plan(beside, ON).isEmpty(), "nobody is on air just by standing next to a radio");
        AudioRouting.Plan close = scene.plan(beside, ON, holder), further = scene.plan(away, ON, holder);
        check(helper, close.inEar().keySet().equals(Set.of(listener)), "while the holder talks they are heard: " + close.inEar());
        check(helper, close.inEarVolume().get(listener) == 0.75f && further.inEarVolume().get(listener) == 0.25f,
                "quieter with distance: " + close.inEarVolume() + further.inEarVolume());
        check(helper, scene.plan(gone, ON, holder).isEmpty(), "and not from too far away");
        check(helper, scene.plan(holder, ON, holder).inEarVolume().get(listener) == 1f, "the holder stays at full volume");
        check(helper, !scene.plan(beside, ON, holder).inEar().containsKey(beside), "nobody hears themselves in the ear");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void yourOwnRadioBeatsBeingPickedUp(GameTestHelper helper) {
        Scene scene = new Scene();
        UUID holder = scene.player(0, A), other = scene.player(3, A), listener = scene.player(100, A);
        UUID elsewhere = scene.player(100, B), both = scene.player(1, B);
        AudioRouting.Plan plan = scene.plan(other, ON, holder, both);
        check(helper, plan.inEarVolume().get(listener) == 1f, "on the same frequency it is heard once, at full volume");
        check(helper, plan.inEarVolume().get(elsewhere) == 0.75f, "and on the other radio's frequency as background");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aHandheldPicksUpPlacedRadiosOnce(GameTestHelper helper) {
        Scene scene = new Scene();
        UUID talker = scene.player(-100, A), holder = scene.player(0, B), listener = scene.player(100, B);
        scene.placed(4, A, 0.5f, ScrambleCode.NONE);
        UUID second = scene.placed(100, B, 1f, ScrambleCode.NONE);
        UUID third = scene.player(103, Frequency.ofHundredths(9000)), last = scene.player(200, Frequency.ofHundredths(9000));

        check(helper, !scene.plan(talker, ON).inEar().containsKey(listener), "a placed radio alone sends nothing on");
        AudioRouting.Plan plan = scene.plan(talker, ON, holder, third);
        check(helper, plan.inEarVolume().get(listener) == 0.25f, "half volume and half the distance: " + plan.inEarVolume());
        check(helper, plan.speakers().stream().anyMatch(one -> one.radioId().equals(second) && one.loudness() == 0.25f),
                "the next placed radio plays it quietly too");
        check(helper, !plan.inEar().containsKey(last), "what was picked up is never picked up again");

        Snapshot snapshot = scene.snapshot();
        var station = AudioRouting.withPickup(snapshot, snapshot.linksOf(talker), UUID.randomUUID(), HEARING, ON, holder::equals);
        check(helper, station.stream().anyMatch(link -> listener.equals(link.receiver().holder())), "a station is picked up as well");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void pickedUpSoundKeepsItsCodes(GameTestHelper helper) {
        ScrambleCode ours = new ScrambleCode(1234), theirs = new ScrambleCode(987);
        for (boolean opened : new boolean[]{true, false}) {
            Scene scene = new Scene();
            UUID talker = scene.player(-100, A, ours), holder = scene.player(0, B, theirs);
            UUID keyed = scene.player(100, B, theirs), open = scene.player(101, B);
            scene.placed(2, A, 1f, opened ? ours : ScrambleCode.NONE);
            AudioRouting.Plan plan = scene.plan(talker, ON, holder);
            check(helper, plan.inEarGarbled().contains(keyed) != opened, "garble stays garble, opened " + opened);
            check(helper, plan.inEarGarbled().contains(open), "and the radio that picks it up adds its own code");
        }
        Scene scene = new Scene();
        UUID holder = scene.player(0, A, ours), beside = scene.player(2), without = scene.player(100, A);
        check(helper, scene.plan(beside, ON, holder).inEarGarbled().contains(without), "a voice nearby gets the code too");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void talkingNearAPlacedRadioHowls(GameTestHelper helper) {
        float[] heard = new float[4];
        double[] at = {1, 3, 6, 20};
        for (int i = 0; i < at.length; i++) {
            Scene scene = new Scene();
            UUID holder = scene.player(0, A);
            scene.placed(at[i], A, 1f, ScrambleCode.NONE);
            heard[i] = scene.plan(holder, ON, holder).feedback();
        }
        check(helper, heard[0] > heard[1] && heard[1] > 0f && heard[2] == 0f && heard[3] == 0f,
                "the closer the worse, and nothing further away: " + java.util.Arrays.toString(heard));

        Scene quiet = new Scene();
        UUID holder = quiet.player(0, A);
        quiet.placed(1, A, 0.3f, ScrambleCode.NONE);
        check(helper, quiet.plan(holder, ON, holder).feedback() == 0f, "turned down it stays quiet");
        Scene other = new Scene();
        UUID apart = other.player(0, A);
        other.placed(1, B, 1f, ScrambleCode.NONE);
        check(helper, other.plan(apart, ON, apart).feedback() == 0f, "another frequency is no loop");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyPartCanBeSwitchedOff(GameTestHelper helper) {
        check(helper, OpenChannelConfig.pickup().equals(ON), "the config starts with the defaults");
        Scene scene = new Scene();
        UUID holder = scene.player(0, A), beside = scene.player(2), talker = scene.player(-100, B);
        UUID listener = scene.player(150, A);
        UUID near = scene.placed(1, A, 1f, ScrambleCode.NONE);
        scene.placed(1, B, 1f, ScrambleCode.NONE);

        check(helper, scene.plan(beside, with(true, 8, false, true, 1), holder).isEmpty(), "voices off");
        check(helper, !scene.plan(talker, with(true, 8, true, false, 1), holder).inEar().containsKey(listener), "placed radios off");
        check(helper, scene.plan(talker, ON, holder).inEar().containsKey(listener), "both on");
        check(helper, scene.plan(holder, with(true, 8, true, true, 0), holder).feedback() == 0f, "feedback off");
        AudioRouting.Plan none = scene.plan(holder, with(true, 0, true, true, 1), holder);
        check(helper, none.feedback() == 0f && scene.plan(beside, with(true, 0, true, true, 1), holder).isEmpty(), "0 blocks is all off");
        for (boolean yourself : new boolean[]{true, false}) {
            AudioRouting.Plan plan = scene.plan(holder, with(yourself, 8, true, true, 1), holder);
            var output = plan.speakers().stream().filter(one -> one.radioId().equals(near)).findFirst().orElseThrow();
            check(helper, output.listeners().contains(holder) == yourself && output.listeners().contains(beside),
                    "hearing yourself is a switch, others always hear you: " + yourself);
        }
        check(helper, ON.voiceReach(true, true) == 4.0 && ON.voiceReach(false, false) == 0.0,
                "a whisper reaches half as far, a closed group is never picked up");
        SpeakerActivity activity = new SpeakerActivity();
        activity.mark(holder, 1_000);
        check(helper, activity.isActive(holder, 1_200, ON.talkingMillis()) && !activity.isActive(holder, 1_300, ON.talkingMillis())
                && activity.isActive(holder, 1_300), "the radio stops listening soon after the last word");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theHowlIsMadeOfTheVoice(GameTestHelper helper) {
        Howl.Settings howl = Howl.Settings.DEFAULTS;
        UUID channel = UUID.randomUUID();
        short[] voice = tone(1_000), hum = tone(200), silence = new short[960];
        check(helper, OpenChannelConfig.howl().equals(howl), "the config starts with the defaults");
        check(helper, Howl.apply(channel, voice, 0f, howl, 0) == voice, "without feedback nothing is touched");
        check(helper, Howl.apply(channel, voice, 1f, howl.at(0), 0) == voice, "with the volume at 0 neither");
        check(helper, java.util.Arrays.stream(ringing(silence, 100, 1f, 0)).allMatch(peak -> peak == 0), "holding the key in silence is silent");
        check(helper, java.util.Arrays.stream(ringing(hum, 100, 1f, 0)).allMatch(peak -> peak == 0), "a quiet hum too");

        int[] close = ringing(voice, 100, 1f, 100), far = ringing(voice, 100, 0.2f, 100);
        int limit = (int) Math.ceil(howl.loudness() * Short.MAX_VALUE) + 1;
        check(helper, close[0] < close[99] / 5 && close[99] > 4_000, "it builds up: " + close[0] + " to " + close[99]);
        check(helper, java.util.Arrays.stream(close).max().orElse(0) <= limit, "never above the limit");
        check(helper, far[99] > 0 && far[99] < close[99] / 2, "further away it only echoes: " + far[99]);
        check(helper, close[115] > 100 && close[199] < 20, "it rings out after the last word: " + close[115] + ", " + close[199]);

        long now = 0;
        for (int i = 0; i < 100; i++) Howl.apply(channel, voice, 1f, howl, now += 20_000_000L);
        short[] later = Howl.apply(channel, silence, 1f, howl, now + 1_000_000_000L);
        check(helper, peak(later) == 0, "after a pause it starts over");
        for (int i = 0; i < 200; i++) Howl.apply(channel, silence, 0f, howl, now += 20_000_000L);
        check(helper, Howl.apply(channel, silence, 0f, howl, now) == silence, "and then the sound is left alone again");

        SignalReports reports = new SignalReports();
        reports.reportFilter(channel, channel, SoundMode.FM, 0.5f, 0);
        var update = reports.collectFilterUpdates(1).get(channel).getFirst();
        check(helper, update.feedback() == SignalReports.FEEDBACK_STEPS / 2, "the client is told how much");
        reports.reportFilter(channel, channel, SoundMode.FM, 0.51f, 2);
        check(helper, reports.collectFilterUpdates(2).isEmpty(), "a tiny change is not sent");
        var buffer = Unpooled.buffer();
        SignalFilterPayload payload = new SignalFilterPayload(List.of(update));
        SignalFilterPayload.STREAM_CODEC.encode(buffer, payload);
        check(helper, SignalFilterPayload.STREAM_CODEC.decode(buffer).equals(payload), "and it survives the packet");
        helper.succeed();
    }

    private static short[] tone(int loudness) {
        short[] tone = new short[960];
        for (int i = 0; i < tone.length; i++) tone[i] = (short) (loudness * Math.sin(2 * Math.PI * 650 * i / 48_000));
        return tone;
    }

    private static int[] ringing(short[] sound, int frames, float feedback, int silentFrames) {
        UUID channel = new UUID(0, 500);
        int[] peaks = new int[frames + silentFrames];
        Howl.apply(channel, new short[960], 0f, Howl.Settings.DEFAULTS.at(0), 0);
        for (int i = 0; i < peaks.length; i++) {
            short[] in = i < frames ? sound : new short[960];
            short[] out = Howl.apply(channel, in, feedback, Howl.Settings.DEFAULTS, i * 20_000_000L);
            for (int k = 0; k < in.length; k++) peaks[i] = Math.max(peaks[i], Math.abs(out[k] - in[k]));
        }
        return peaks;
    }

    private static int peak(short[] audio) {
        int most = 0;
        for (short sample : audio) most = Math.max(most, Math.abs(sample));
        return most;
    }
}
