package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.network.SignalFilterPayload;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.Modulation;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.SoundMode;
import dev.openchannel.signal.SignalFilter;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.SignalReports;
import dev.openchannel.voice.AudioRouting;
import dev.openchannel.voice.RadioAudio;
import dev.openchannel.voice.RadioStatic;
import dev.openchannel.voice.TestTone;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VoiceFilterTests {
    private static final int RATE = 48_000;

    private VoiceFilterTests() {}

    private static short[] tone(double hz, int samples) {
        short[] out = new short[samples];
        for (int i = 0; i < samples; i++) {
            out[i] = (short) Math.round(Math.sin(2.0 * Math.PI * hz * i / RATE) * 12_000.0);
        }
        return out;
    }

    private static double rms(short[] audio, int from) {
        double sum = 0.0;
        for (int i = from; i < audio.length; i++) sum += (double) audio[i] * audio[i];
        return Math.sqrt(sum / Math.max(1, audio.length - from));
    }

    private static double mean(short[] audio) {
        double sum = 0.0;
        for (short sample : audio) sum += sample;
        return sum / Math.max(1, audio.length);
    }

    @GameTest(template = "empty")
    public static void testToneIsFramedAndAudible(GameTestHelper helper) {
        short[] tone = TestTone.samples();
        check(helper, tone.length == TestTone.FRAME * TestTone.FRAMES, "the test tone is a whole number of frames");
        check(helper, tone[0] == 0 && tone[tone.length - 1] == 0, "the test tone fades in and out");
        check(helper, rms(tone, 0) > 3_000.0, "the test tone is audible");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void amIsNarrowAndFmIsWide(GameTestHelper helper) {
        RadioAudio.clear();
        int samples = 4_800;
        short[] low = tone(1_000.0, samples);
        short[] high = tone(6_000.0, samples);
        short[] amLow = RadioAudio.apply(UUID.randomUUID(), low, 1f, 1f, 1f, SoundMode.AM);
        short[] amHigh = RadioAudio.apply(UUID.randomUUID(), high, 1f, 1f, 1f, SoundMode.AM);
        short[] fmLow = RadioAudio.apply(UUID.randomUUID(), low, 1f, 1f, 1f, SoundMode.FM);
        short[] fmHigh = RadioAudio.apply(UUID.randomUUID(), high, 1f, 1f, 1f, SoundMode.FM);
        short[] deep = tone(100.0, samples);
        short[] amDeep = RadioAudio.apply(UUID.randomUUID(), deep, 1f, 1f, 1f, SoundMode.AM);
        short[] fmDeep = RadioAudio.apply(UUID.randomUUID(), deep, 1f, 1f, 1f, SoundMode.FM);
        double amRatio = rms(amHigh, 1_000) / rms(amLow, 1_000);
        double fmRatio = rms(fmHigh, 1_000) / rms(fmLow, 1_000);
        check(helper, amRatio < 0.65, "AM cuts the 6 kHz tone: " + amRatio);
        check(helper, fmRatio > 0.85, "FM keeps the 6 kHz tone: " + fmRatio);
        check(helper, amRatio < fmRatio - 0.2, "the two voice profiles differ: " + amRatio + " vs " + fmRatio);
        check(helper, rms(amDeep, 1_000) < rms(amLow, 1_000) * 0.4, "AM also cuts the low end");
        check(helper, rms(fmDeep, 1_000) > rms(fmLow, 1_000) * 0.7, "FM keeps the low end");
        RadioAudio.clear();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void amFadesIntoCracklingStatic(GameTestHelper helper) {
        short[] silence = new short[2_400];
        short[] amNoise = RadioStatic.apply(silence, 0.2f, 0.2f, 1f, Modulation.AM);
        short[] fmNoise = RadioStatic.apply(silence, 0.2f, 0.2f, 1f, Modulation.FM);
        check(helper, rms(amNoise, 0) > rms(fmNoise, 0),
                "AM static and crackle are heavier than FM hiss");

        short[] voice = new short[2_400];
        java.util.Arrays.fill(voice, (short) 10_000);
        short[] faded = RadioStatic.apply(voice, 0.2f, 0.2f, 1f, Modulation.AM);
        short[] legacy = RadioStatic.apply(voice, 0.2f);
        check(helper, Math.abs(mean(faded)) < Math.abs(mean(legacy)) * 0.5,
                "a weak AM voice is much quieter than the old fade");
        check(helper, Math.abs(mean(faded)) < rms(faded, 0),
                "at low quality the static outweighs the voice");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void fmStaysCleanThenCutsOut(GameTestHelper helper) {
        short[] voice = tone(1_000.0, 48_000);
        short[] clean = RadioStatic.apply(voice, 0.5f, 0.5f, 1f, Modulation.FM);
        check(helper, java.util.Arrays.equals(voice, clean), "FM above the threshold is untouched");
        short[] choppy = RadioStatic.apply(voice, 0.3f, 0.3f, 1f, Modulation.FM);
        check(helper, !java.util.Arrays.equals(voice, choppy), "FM cuts audio near the edge");
        boolean any = false, silent = false;
        for (short sample : choppy) {
            if (sample != 0) any = true;
            else silent = true;
        }
        check(helper, any && silent, "FM is intermittent near the edge");
        short[] gone = RadioStatic.apply(voice, 0.1f, 0.1f, 1f, Modulation.FM);
        boolean muted = true;
        for (short sample : gone) {
            if (sample != 0) {
                muted = false;
                break;
            }
        }
        check(helper, muted, "below the threshold FM is muted");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void filterStateFollowsTheChannelAndMode(GameTestHelper helper) {
        RadioAudio.clear();
        SignalFilter.clear();
        UUID channel = UUID.randomUUID();
        check(helper, SignalFilter.mode(channel) == SoundMode.FM, "a channel with no report defaults to FM");
        SignalFilter.set(channel, SoundMode.AM);
        check(helper, SignalFilter.mode(channel) == SoundMode.AM, "the reported mode is remembered");
        short[] high = tone(6_000.0, 2_400);
        short[] am = RadioAudio.apply(channel, high, 1f, 1f, 1f, SignalFilter.mode(channel));
        SignalFilter.set(channel, SoundMode.FM);
        short[] fm = RadioAudio.apply(channel, high, 1f, 1f, 1f, SignalFilter.mode(channel));
        check(helper, rms(am, 1_000) < rms(fm, 1_000) * 0.75,
                "switching a channel to FM opens the filter again: " + rms(am, 1_000) + " vs " + rms(fm, 1_000));
        RadioAudio.clear();
        SignalFilter.clear();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void modeIsReportedAndSynced(GameTestHelper helper) {
        SignalReports reports = new SignalReports();
        UUID listener = UUID.randomUUID(), channel = UUID.randomUUID();
        reports.reportFilter(listener, channel, SoundMode.AM, 0);
        check(helper, reports.collectFilterUpdates(1).get(listener)
                        .equals(List.of(new SignalReports.FilterUpdate(channel, SoundMode.AM.ordinal()))),
                "a new channel's AM mode is reported");
        check(helper, reports.collectFilterUpdates(2).isEmpty(), "an unchanged mode is not resent");
        reports.reportFilter(listener, channel, SoundMode.FM, 3);
        check(helper, reports.collectFilterUpdates(3).get(listener)
                        .equals(List.of(new SignalReports.FilterUpdate(channel, SoundMode.FM.ordinal()))),
                "changing mode is sent");
        check(helper, reports.collectFilterUpdates(3 + SignalReports.FORGET_AFTER_MILLIS + 1).isEmpty(),
                "a quiet channel's mode is forgotten");

        SignalFilterPayload payload = new SignalFilterPayload(List.of(
                new SignalReports.FilterUpdate(channel, SoundMode.AM.ordinal())));
        var buffer = Unpooled.buffer();
        SignalFilterPayload.STREAM_CODEC.encode(buffer, payload);
        check(helper, SignalFilterPayload.STREAM_CODEC.decode(buffer).equals(payload), "the filter payload round trips");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void plansCarryTheTransmitterMode(GameTestHelper helper) {
        UUID speaker = UUID.randomUUID(), listener = UUID.randomUUID();
        Frequency am = Frequency.ofHundredths(59);
        List<RadioNetwork.RadioDevice> devices = List.of(
                new RadioNetwork.RadioDevice(UUID.randomUUID(), speaker, Level.OVERWORLD, Vec3.ZERO, am, true, true),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), listener, Level.OVERWORLD, new Vec3(10, 0, 0),
                        am, true, true));
        RadioNetwork.Snapshot snapshot = RadioNetwork.Snapshot.of(devices, List.of(),
                SignalModel.forRange(256, 12));
        AudioRouting.Plan plan = AudioRouting.plan(snapshot, speaker, 48);
        check(helper, plan.inEarSound().get(listener) == SoundMode.AM,
                "an AM receiver carries the AM profile into the audio plan");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void amRepeatedOnFmStaysNarrowButFadesLikeFm(GameTestHelper helper) {
        RadioAudio.clear();
        SignalFilter.clear();
        short[] high = tone(6_000.0, 4_800);
        double[] left = new double[SoundMode.values().length];
        for (SoundMode mode : SoundMode.values()) {
            left[mode.ordinal()] = rms(RadioAudio.apply(UUID.randomUUID(), high, 1f, 1f, 1f, mode), 1_000);
        }
        check(helper, left[SoundMode.AM_OVER_FM.ordinal()] == left[SoundMode.AM.ordinal()],
                "a clear repeated AM sound is as narrow as AM");
        check(helper, left[SoundMode.AM_OVER_FM.ordinal()] < left[SoundMode.FM.ordinal()] * 0.75, "and not as wide as FM");
        short[] silence = new short[4_800];
        check(helper, rms(RadioAudio.apply(UUID.randomUUID(), silence, 0.4f, 0.4f, 1f, SoundMode.AM), 0) > 0.0,
                "weak AM hisses");
        check(helper, rms(RadioAudio.apply(UUID.randomUUID(), silence, 0.4f, 0.4f, 1f, SoundMode.AM_OVER_FM), 0) == 0.0,
                "but the hiss is not added on FM");

        UUID channel = UUID.randomUUID();
        SignalReports reports = new SignalReports();
        reports.reportFilter(channel, channel, SoundMode.AM_OVER_FM, 0);
        check(helper, reports.collectFilterUpdates(1).get(channel).getFirst().sound() == SoundMode.AM_OVER_FM.ordinal(),
                "the client is told");
        check(helper, SoundMode.AM.ordinal() == 0 && SoundMode.FM.ordinal() == 1, "AM and FM keep their numbers");
        RadioAudio.clear();
        SignalFilter.clear();
        helper.succeed();
    }
}
