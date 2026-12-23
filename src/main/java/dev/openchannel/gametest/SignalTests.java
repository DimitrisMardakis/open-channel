package dev.openchannel.gametest;

import io.netty.buffer.Unpooled;
import io.netty.buffer.ByteBuf;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.network.SignalPayload;
import dev.openchannel.OpenChannel;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioNetwork.Listener;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.SignalReports;
import dev.openchannel.signal.SignalStrength;
import dev.openchannel.voice.AudioRouting;
import dev.openchannel.voice.RadioStatic;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SignalTests {
    private static final Frequency F = Frequency.ofHundredths(9835);
    private static final SignalModel MODEL = SignalModel.forRange(256, 12);
    private static final double HEARING = 48;

    private static Vec3 at(double x) {
        return new Vec3(x, 64, 0);
    }

    private static boolean near(double actual, double expected, double tolerance) {
        return Math.abs(actual - expected) <= tolerance;
    }

    @GameTest(template = "empty")
    public static void signalFadesWithDistance(GameTestHelper helper) {
        check(helper, near(MODEL.rangeBlocks(), 256, 0.01), "the range is where the signal ends: " + MODEL.rangeBlocks());
        check(helper, near(MODEL.clearRangeBlocks(), 64.4, 0.5), "12 dB to spare keeps it clear to about a quarter: "
                + MODEL.clearRangeBlocks());
        check(helper, MODEL.quality(at(0), at(0.2)) == 1f, "right next to it: clear");
        check(helper, MODEL.quality(at(0), at(60)) == 1f, "inside the clear range: clear");
        check(helper, near(MODEL.quality(at(0), at(128)), 0.5, 0.01), "half the range is 6 dB less: half quality");
        check(helper, MODEL.quality(at(0), at(256)) == 0f, "at the range: gone");
        check(helper, MODEL.quality(at(0), at(1000)) == 0f, "beyond it: gone");

        float previous = 1f;
        for (int x = 1; x < 300; x++) {
            float quality = MODEL.quality(at(0), at(x));
            check(helper, quality <= previous, "never gets better further away (at " + x + ")");
            previous = quality;
        }
        check(helper, SignalModel.forRange(256, 0).quality(at(0), at(255)) == 1f, "a clear margin of 0: clear to the edge");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void hillsMakeYouHardToHearRatherThanSilent(GameTestHelper helper) {
        float open = MODEL.quality(at(0), at(100));
        check(helper, near(open, 0.68, 0.02), "100 blocks on open ground, a little static: " + open);

        float overTheMountain = MODEL.quality(at(0), at(100), 27.4);
        check(helper, overTheMountain > 0.1f && overTheMountain < open,
                "and behind a mountain still something, barely: " + overTheMountain);

        check(helper, MODEL.quality(at(0), at(100), 3) > MODEL.quality(at(0), at(100), 8),
                "a closed door costs less than a stone wall");
        check(helper, MODEL.quality(at(0), at(100), 40) == 0f, "but enough of it in the way is silence");
        check(helper, MODEL.quality(at(0), at(100), 500) == 0f, "and more than enough stays silence");
        check(helper, MODEL.quality(at(0), at(300), 1) == 0f, "out of range is out of range, whatever is in the way");

        float previous = open;
        for (int db = 0; db <= 60; db++) {
            float quality = MODEL.quality(at(0), at(100), db);
            check(helper, quality <= previous, "never gets better with more in the way (at " + db + " dB)");
            previous = quality;
        }

        check(helper, MODEL.quality(at(0), at(240), 27.4) < 0.05f, "far away, the same hill is the end of it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void listenersGetTheSignalTheirRadioReceives(GameTestHelper helper) {
        UUID speaker = UUID.randomUUID(), close = UUID.randomUUID(), mid = UUID.randomUUID(), far = UUID.randomUUID();
        UUID besideBlock = UUID.randomUUID(), block = UUID.randomUUID();
        Snapshot snapshot = Snapshot.of(List.of(
                new RadioDevice(UUID.randomUUID(), speaker, Level.OVERWORLD, at(0), F, true, true),
                new RadioDevice(UUID.randomUUID(), close, Level.OVERWORLD, at(10), F, true, true),
                new RadioDevice(UUID.randomUUID(), mid, Level.OVERWORLD, at(128), F, true, true),
                new RadioDevice(UUID.randomUUID(), far, Level.OVERWORLD, at(300), F, true, true),
                new RadioDevice(block, null, Level.OVERWORLD, at(-128), F, false, true)
        ), List.of(new Listener(besideBlock, Level.OVERWORLD, at(-130))), MODEL);

        AudioRouting.Plan plan = AudioRouting.plan(snapshot, speaker, HEARING);
        Map<UUID, Float> inEar = plan.inEar();
        check(helper, inEar.get(close) == 1f, "close by: clear");
        check(helper, near(inEar.get(mid), 0.5, 0.01), "halfway: half quality, " + inEar.get(mid));
        check(helper, !inEar.containsKey(far), "out of range: hears nothing");
        check(helper, plan.speakers().size() == 1 && near(plan.speakers().get(0).quality(), 0.5, 0.01),
                "a placed radio plays with the signal it receives");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void routeIsWorkedOutOncePerTick(GameTestHelper helper) {
        UUID speaker = UUID.randomUUID();
        List<RadioDevice> devices = List.of(
                new RadioDevice(UUID.randomUUID(), speaker, Level.OVERWORLD, at(0), F, true, true),
                new RadioDevice(UUID.randomUUID(), UUID.randomUUID(), Level.OVERWORLD, at(10), F, true, true));
        Snapshot tick1 = Snapshot.of(devices, List.of(), MODEL);
        AudioRouting.Plan first = AudioRouting.planFor(tick1, speaker, HEARING);
        check(helper, AudioRouting.planFor(tick1, speaker, HEARING) == first, "later packets in the same tick reuse it");

        Snapshot tick2 = Snapshot.of(devices, List.of(), MODEL);
        AudioRouting.Plan second = AudioRouting.planFor(tick2, speaker, HEARING);
        check(helper, second != first && second.equals(first), "a new tick works it out again (same answer here)");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void weakSignalsGetQuieterAndHiss(GameTestHelper helper) {
        short[] silence = new short[960];
        check(helper, RadioStatic.apply(silence, 1f) == silence, "a clear signal is left untouched");

        short[] hiss = RadioStatic.apply(silence, 0.2f);
        double rms = Math.sqrt(Arrays.stream(toInts(hiss)).mapToDouble(v -> (double) v * v).average().orElse(0));
        check(helper, rms > 100, "a weak signal hisses even in silence: rms " + rms);
        short[] slightly = RadioStatic.apply(silence, 0.9f);
        double rmsSlight = Math.sqrt(Arrays.stream(toInts(slightly)).mapToDouble(v -> (double) v * v).average().orElse(0));
        check(helper, rmsSlight < rms, "less static on a better signal");

        short[] voice = new short[960];
        Arrays.fill(voice, (short) 10_000);
        double mean = Arrays.stream(toInts(RadioStatic.apply(voice, 0.5f))).average().orElse(0);
        check(helper, mean > 5_500 && mean < 8_000, "the voice gets quieter: mean " + mean);

        short[] loud = new short[960];
        Arrays.fill(loud, Short.MAX_VALUE);
        check(helper, Arrays.stream(toInts(RadioStatic.apply(loud, 0f))).allMatch(v -> v > 0),
                "loud audio never wraps around into clicks");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void staticFadesInsteadOfJumping(GameTestHelper helper) {
        UUID channel = UUID.randomUUID();
        check(helper, SignalStrength.nextFrame(channel).equals(SignalStrength.Frame.CLEAR), "unknown streams play clear");

        SignalStrength.set(channel, 0.2f);
        SignalStrength.Frame first = SignalStrength.nextFrame(channel);
        check(helper, first.start() == 0.2f && first.end() == 0.2f, "a stream starts at its signal, no fade-in");

        SignalStrength.set(channel, 1f);
        SignalStrength.Frame frame = SignalStrength.nextFrame(channel);
        check(helper, frame.start() == 0.2f && frame.end() > 0.2f && frame.end() < 0.3f, "one frame later: barely moved");
        float previousEnd = frame.end();
        for (int i = 0; i < 14; i++) {
            frame = SignalStrength.nextFrame(channel);
            check(helper, frame.start() == previousEnd, "every frame carries on where the last one ended");
            previousEnd = frame.end();
        }
        check(helper, previousEnd > 0.65f && previousEnd < 0.8f, "after 0.3 s: about two thirds of the way, " + previousEnd);
        for (int i = 0; i < 100; i++) frame = SignalStrength.nextFrame(channel);
        check(helper, frame.end() == 1f, "and it settles exactly on the new signal");

        short[] silence = new short[960];
        short[] glide = RadioStatic.apply(silence, 1f, 0f);
        double startRms = rms(glide, 0, 100), endRms = rms(glide, 860, 960);
        check(helper, startRms < endRms, "within a frame the static glides too: " + startRms + " to " + endRms);
        SignalStrength.clear();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theDbNumberKeepsCountingWhereTheBarsAreFull(GameTestHelper helper) {
        SignalModel signal = SignalModel.physical(SignalModel.pathLossDb(256), 12.0, 40.0, BandPlan.DEFAULT,
                new SignalModel.Receiver(SignalModel.DEFAULT_TRANSMIT_POWER_DBM,
                        SignalModel.DEFAULT_NOISE_FIGURE_DB, SignalModel.DEFAULT_SENSITIVITY_DBM));
        Frequency fm = Frequency.ofHundredths(9_800);
        UUID talker = UUID.randomUUID(), near = UUID.randomUUID(), far = UUID.randomUUID(), edge = UUID.randomUUID();
        List<RadioNetwork.RadioDevice> radios = List.of(held(talker, 0, fm), held(near, 10, fm), held(far, 20, fm),
                held(edge, 200, fm));
        AudioRouting.Plan plan = AudioRouting.plan(RadioNetwork.Snapshot.of(radios, List.of(), signal), talker, 48);
        check(helper, plan.inEar().get(near) == 1f && plan.inEar().get(far) == 1f, "both are full bars");
        double step = plan.inEarSpareDb().get(near) - plan.inEarSpareDb().get(far);
        check(helper, Math.abs(step - 6.02) < 0.01, "twice as far is 6 dB less, bars or not: " + step);
        float last = plan.inEarSpareDb().get(edge);
        check(helper, last > 0f && last < 12f && Math.abs(signal.quality(last, fm) - plan.inEar().get(edge)) < 0.001f,
                "the number and the bars agree near the edge: " + last);

        SignalReports reports = new SignalReports();
        UUID channel = UUID.randomUUID();
        reports.report(near, channel, 1f, 30.04f, 0);
        SignalReports.Update first = reports.collectUpdates(1).get(near).getFirst();
        check(helper, first.spareDb() == 30f, "sent in tenths of a dB: " + first.spareDb());
        reports.report(near, channel, 1f, 30.01f, 2);
        check(helper, reports.collectUpdates(3).isEmpty(), "less than that is not sent");
        reports.report(near, channel, 1f, 29.8f, 4);
        check(helper, reports.collectUpdates(5).get(near).getFirst().spareTenths() == 298,
                "a change in dB is sent though the bars stay full");
        ByteBuf wire = Unpooled.buffer();
        SignalPayload sent = new SignalPayload(List.of(first));
        SignalPayload.STREAM_CODEC.encode(wire, sent);
        check(helper, SignalPayload.STREAM_CODEC.decode(wire).equals(sent), "and it survives the trip");

        check(helper, Float.isNaN(SignalStrength.spareDb(channel)), "a stream nobody told us about has no number");
        SignalStrength.set(channel, 1f, 29.8f);
        check(helper, SignalStrength.spareDb(channel) == 29.8f, "one we heard about has");
        SignalStrength.clear();
        helper.succeed();
    }

    private static RadioNetwork.RadioDevice held(UUID holder, double x, Frequency frequency) {
        return new RadioNetwork.RadioDevice(UUID.randomUUID(), holder, Level.OVERWORLD, new Vec3(x, 64, 0), frequency,
                true, true);
    }

    private static double rms(short[] samples, int from, int to) {
        double sum = 0;
        for (int i = from; i < to; i++) sum += (double) samples[i] * samples[i];
        return Math.sqrt(sum / (to - from));
    }

    @GameTest(template = "empty")
    public static void clientsAreOnlyToldAboutChanges(GameTestHelper helper) {
        SignalReports reports = new SignalReports();
        UUID listener = UUID.randomUUID(), channel = UUID.randomUUID();

        reports.report(listener, channel, 0.5f, 0);
        var first = reports.collectUpdates(100);
        check(helper, first.get(listener).equals(List.of(new SignalReports.Update(channel, 50, 0))), "a new stream is sent");

        reports.report(listener, channel, 0.51f, 200);
        check(helper, reports.collectUpdates(300).isEmpty(), "a 1% wobble is not worth sending");
        reports.report(listener, channel, 0.6f, 400);
        check(helper, reports.collectUpdates(500).get(listener).get(0).percent() == 60, "a real change is sent");
        check(helper, reports.collectUpdates(600).isEmpty(), "nothing new: nothing sent");

        check(helper, reports.collectUpdates(400 + SignalReports.FORGET_AFTER_MILLIS + 1).isEmpty(), "a quiet stream is forgotten");
        reports.report(listener, channel, 0.6f, 10_000);
        check(helper, !reports.collectUpdates(10_100).isEmpty(), "and sent again when it comes back");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void routingStaysCheapForACrowd(GameTestHelper helper) {
        Random random = new Random(42);
        Bench.Ids ids = new Bench.Ids(42);
        List<RadioDevice> devices = new ArrayList<>();
        List<Listener> listeners = new ArrayList<>();
        UUID[] speakers = new UUID[20];
        for (int i = 0; i < 100; i++) {
            UUID player = ids.next();
            Vec3 position = new Vec3(random.nextDouble() * 600 - 300, 64, random.nextDouble() * 600 - 300);
            devices.add(new RadioDevice(ids.next(), player, Level.OVERWORLD, position, F, true, true));
            listeners.add(new Listener(player, Level.OVERWORLD, position));
            if (i < speakers.length) speakers[i] = player;
        }
        for (int i = 0; i < 10; i++) {
            Vec3 position = new Vec3(random.nextDouble() * 600 - 300, 64, random.nextDouble() * 600 - 300);
            devices.add(new RadioDevice(ids.next(), null, Level.OVERWORLD, position, F, false, true));
        }

        int warmUp = 50, ticks = 200;
        long total = 0, worst = 0;
        int routed = 0;
        Bench.Load load = new Bench.Load();
        for (int tick = 0; tick < warmUp + ticks; tick++) {
            long start = System.nanoTime();
            Snapshot snapshot = Snapshot.of(devices, listeners, MODEL);
            for (UUID speaker : speakers) {
                for (int packet = 0; packet < 3; packet++) {
                    routed += AudioRouting.planFor(snapshot, speaker, HEARING).inEar().size();
                }
            }
            long elapsed = System.nanoTime() - start;
            load.sample(tick >= warmUp);
            if (tick >= warmUp) {
                total += elapsed;
                worst = Math.max(worst, elapsed);
            }
        }
        double averageMs = total / 1e6 / ticks;
        OpenChannel.LOGGER.info("Signal benchmark: 110 radios on one frequency, 20 speaking: {} ms per tick on average, "
                + "{} ms at worst ({} deliveries); machine {}", String.format("%.3f", averageMs),
                String.format("%.3f", worst / 1e6), routed, load);
        check(helper, routed > 0, "the benchmark actually routed audio");
        check(helper, averageMs < load.allowance(2.0),
                "routing a crowd costs under 2 ms per tick: " + averageMs + ", machine " + load);
        helper.succeed();
    }

    private static int[] toInts(short[] samples) {
        int[] ints = new int[samples.length];
        for (int i = 0; i < samples.length; i++) ints[i] = samples[i];
        return ints;
    }
}
