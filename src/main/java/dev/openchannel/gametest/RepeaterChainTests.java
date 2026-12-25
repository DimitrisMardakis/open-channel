package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.rack.ModuleChain;
import dev.openchannel.rack.circuit.AudioStep;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioNetwork.Link;
import dev.openchannel.radio.RadioNetwork.Listener;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import dev.openchannel.radio.Repeaters;
import dev.openchannel.radio.SoundMode;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalCommands;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.station.Playback;
import dev.openchannel.station.Station;
import dev.openchannel.station.StationRouting;
import dev.openchannel.voice.AudioRouting;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RepeaterChainTests {
    private static final SignalModel MODEL = SignalModel.forRange(256, 12);
    private static final Frequency A = Frequency.ofHundredths(10000), B = Frequency.ofHundredths(9830);
    private static final Frequency C = Frequency.ofHundredths(10150), D = Frequency.ofHundredths(9910);
    private static final int APART = 1_500;

    private RepeaterChainTests() {}

    private record Tower(Antenna ear, Antenna mouth) {}

    private static Tower tower(double x) {
        return tower(new Vec3(x, 64, 0), UUID.randomUUID(), UUID.randomUUID());
    }

    private static Tower tower(Vec3 at, UUID ear, UUID mouth) {
        return new Tower(mast(at, ear).withRole(AntennaRole.RECEIVES), mast(at, mouth).withRole(AntennaRole.TRANSMITS));
    }

    private static Antenna mast(Vec3 at, UUID id) {
        return Checks.fmMast(id, Level.OVERWORLD, at, 32, Set.of(), true, Feeder.HARDLINE)
                .cabledTo(new UUID(id.getLeastSignificantBits(), id.getMostSignificantBits()), Feeder.HARDLINE, 4);
    }

    private static SiteCircuits.Translator repeater(int number, Tower tower, Frequency hears, Frequency sends) {
        return repeater(number, tower, hears, sends, 1f, List.of());
    }

    private static SiteCircuits.Translator repeater(int number, Tower tower, Frequency hears, Frequency sends,
                                                    float pitch, List<AudioStep> audio) {
        BlockPos rack = new BlockPos(number, 64, 0);
        return new SiteCircuits.Translator(tower.mouth().cabled().siteId(), new ModuleNode.Id(rack, 2), hears,
                tower.ear().id(), new ModuleNode.Id(rack, 0), sends, tower.mouth().id(), pitch, audio);
    }

    private static Relay relay(List<Tower> towers, List<SiteCircuits.Translator> repeaters) {
        List<Antenna> masts = new ArrayList<>();
        for (Tower tower : towers) masts.addAll(List.of(tower.ear(), tower.mouth()));
        return new Relay(masts, Level.OVERWORLD, MODEL, PathLosses.NONE, Relay.Settings.DEFAULTS)
                .withCircuits(new SiteCircuits(Map.of(), Map.of(), repeaters));
    }

    private static RadioDevice radio(UUID holder, double x, Frequency frequency) {
        return new RadioDevice(UUID.randomUUID(), holder, Level.OVERWORLD, new Vec3(x, 64, 0), frequency, true, true);
    }

    private static Snapshot snapshot(List<RadioDevice> radios, Relay relay) {
        return Snapshot.of(radios, List.of(), MODEL).withRelays(Map.of(Level.OVERWORLD, relay));
    }

    private static List<Link> to(RadioDevice radio, List<Link> links) {
        return links.stream().filter(link -> link.receiver().id().equals(radio.id())).toList();
    }

    private static Station station(Tower studio, Frequency frequency) {
        return new Station(UUID.randomUUID(), Level.OVERWORLD, BlockPos.ZERO, "Jazz", frequency, "jazz.mp3", true,
                studio.mouth().cabled());
    }

    private static StationRouting.Airing airing(Station station, Tower studio, List<AudioStep> audio) {
        return new StationRouting.Airing(station, new StationRouting.Feed(Set.of(studio.mouth().id()), ModuleChain.EMPTY, audio));
    }

    private static AudioStep step(String name) {
        return new AudioStep(ResourceLocation.fromNamespaceAndPath(OpenChannel.MOD_ID, name), new CompoundTag());
    }

    @GameTest(template = "empty")
    public static void aVoiceGoesThroughThreeRepeatersInARow(GameTestHelper helper) {
        List<Tower> towers = List.of(tower(0), tower(APART), tower(2 * APART));
        SiteCircuits.Translator one = repeater(1, towers.get(0), A, B, 1.1f, List.of(step("one")));
        SiteCircuits.Translator two = repeater(2, towers.get(1), B, C, 1.2f, List.of(step("two")));
        SiteCircuits.Translator three = repeater(3, towers.get(2), C, D, 1f, List.of(step("three")));
        UUID talker = UUID.randomUUID();
        RadioDevice mine = radio(talker, -40, A), far = radio(UUID.randomUUID(), 2 * APART + 40, D);
        List<RadioDevice> radios = List.of(mine, far);

        Relay whole = relay(towers, List.of(three, one, two));
        List<Link> heard = to(far, snapshot(radios, whole).linksOf(talker));
        check(helper, heard.size() == 1, "the far radio hears the voice once: " + heard.size());
        Link link = heard.getFirst();
        check(helper, link.audio().equals(List.of(step("one"), step("two"), step("three"))),
                "shaped by every repeater, in order: " + link.audio());
        check(helper, Math.abs(link.pitch() - 1.1f * 1.2f) < 1e-4, "and by their pitch: " + link.pitch());

        Relay.Reach reach = whole.reachWithPath(List.of(mine.position()), A, mast -> 0.0);
        List<Repeaters.Carry<UUID>> carried = Repeaters.carry(whole,
                List.of(new Repeaters.Start<>(talker, A, reach, 1f, List.of())));
        check(helper, carried.size() == 3 && carried.getLast().way().equals(carried), "three on the way, nearest first");
        check(helper, carried.get(1).heard() < carried.get(0).heard() && carried.get(2).heard() < carried.get(1).heard()
                        && link.quality() <= carried.get(2).heard() && link.quality() > 0.9f,
                "each hop costs a little: " + carried.stream().map(Repeaters.Carry::heard).toList() + " then "
                        + link.quality());
        List<String> lines = SignalCommands.describeRepeaters(snapshot(radios, whole), whole, Level.OVERWORLD, carried,
                radio -> radio.id().equals(far.id()));
        check(helper, lines.size() == 4 && lines.get(0).contains("1 64 0") && lines.get(2).contains("3 64 0"),
                "the link command lists them in order: " + lines);
        check(helper, SignalCommands.describeRepeaters(snapshot(radios, whole), whole, Level.OVERWORLD,
                carried.subList(0, 2), radio -> true).size() == 3, "and where a broken chain stops");

        Relay broken = relay(towers, List.of(one, three));
        check(helper, to(far, snapshot(radios, broken).linksOf(talker)).isEmpty(),
                "with the middle one gone the end is silent");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void repeatersInACircleCarryAVoiceOnce(GameTestHelper helper) {
        List<Tower> towers = List.of(tower(0), tower(APART));
        Relay circle = relay(towers, List.of(repeater(1, towers.get(0), A, B), repeater(2, towers.get(1), B, A)));
        UUID talker = UUID.randomUUID();
        RadioDevice mine = radio(talker, -40, A), nearOne = radio(UUID.randomUUID(), 40, B);
        RadioDevice nearTwo = radio(UUID.randomUUID(), APART + 40, A);
        List<Link> links = snapshot(List.of(mine, nearOne, nearTwo), circle).linksOf(talker);
        check(helper, to(nearOne, links).size() == 1 && to(nearTwo, links).size() == 1,
                "everybody hears it, and only once: " + links.size());
        check(helper, to(mine, links).isEmpty(), "but not the one who talks");
        Relay.Reach reach = circle.reachWithPath(List.of(mine.position()), A, mast -> 0.0);
        check(helper, Repeaters.carry(circle, List.of(new Repeaters.Start<>(talker, A, reach, 1f, List.of())))
                .size() == 2, "each repeater carries it once");

        Relay itself = relay(towers, List.of(repeater(1, towers.get(0), A, A)));
        Relay.Reach same = itself.reachWithPath(List.of(mine.position()), A, mast -> 0.0);
        check(helper, Repeaters.carry(itself, List.of(new Repeaters.Start<>(talker, A, same, 1f, List.of())))
                .size() == 1, "one that hears itself does too");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aStationGoesDownTheChainAndIsNeverDoubled(GameTestHelper helper) {
        Tower studio = tower(0);
        List<Tower> towers = List.of(studio, tower(APART), tower(APART + 200), tower(2 * APART));
        List<SiteCircuits.Translator> repeaters = List.of(
                repeater(1, towers.get(1), A, B, 1f, List.of(step("near"))),
                repeater(2, towers.get(2), A, B, 1f, List.of(step("next"))),
                repeater(3, towers.get(3), B, A, 1f, List.of(step("end"))));
        Relay relay = relay(towers, repeaters);
        RadioDevice between = radio(UUID.randomUUID(), APART + 20, B), end = radio(null, 2 * APART + 20, A);
        RadioDevice home = radio(UUID.randomUUID(), 20, A);
        Snapshot snapshot = snapshot(List.of(between, end, home), relay);
        Station station = station(studio, A);
        Map<UUID, List<Link>> heard = StationRouting.everywhere(snapshot,
                List.of(airing(station, studio, List.of(step("studio")))));
        check(helper, heard.keySet().equals(Set.of(station.id())), "one station, one broadcast");
        List<Link> links = heard.get(station.id());
        check(helper, links.size() == 3, "each radio plays it once: " + links.size());
        List<AudioStep> middle = to(between, links).getFirst().audio();
        check(helper, middle.size() == 2 && middle.getFirst().equals(step("studio")),
                "the radio between two repeaters takes one of them, with the studio's own sound: " + middle);
        check(helper, to(home, links).getFirst().audio().equals(List.of(step("studio"))), "home hears the studio itself");
        Link best = to(between, links).getFirst();
        for (SiteCircuits.Translator only : repeaters.subList(0, 2)) {
            Snapshot alone = snapshot(List.of(between), relay(towers, List.of(only)));
            float quality = StationRouting.everywhere(alone, List.of(airing(station, studio, List.of())))
                    .get(station.id()).getFirst().quality();
            check(helper, best.quality() >= quality, "and it is the stronger one: " + best.quality() + ", " + quality);
        }

        Station paused = new Station(station.id(), station.dimension(), station.at(), station.name(), A,
                station.source(), true, Playback.stoppedAt(0), station.mode(), station.site());
        check(helper, to(between, StationRouting.everywhere(snapshot, List.of(airing(paused, studio, List.of())))
                .get(station.id())).isEmpty(), "a paused station isn't repeated");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aRepeaterCarriesTheStrongerOfTwoStations(GameTestHelper helper) {
        Tower near = tower(0), away = tower(-2_500);
        List<Tower> towers = List.of(near, away, tower(APART), tower(2 * APART));
        Relay relay = relay(towers, List.of(repeater(1, towers.get(2), A, B), repeater(2, towers.get(3), B, C)));
        RadioDevice end = radio(UUID.randomUUID(), 2 * APART + 20, C);
        Station strong = station(near, A), weak = station(away, A);
        Map<UUID, List<Link>> heard = StationRouting.everywhere(snapshot(List.of(end), relay),
                List.of(airing(weak, away, List.of()), airing(strong, near, List.of())));
        check(helper, heard.get(strong.id()).size() == 1, "the stronger one arrives at the end");
        check(helper, heard.get(weak.id()).isEmpty(), "the weaker one doesn't");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aStationOnSeveralTransmittersIsRepeatedOnce(GameTestHelper helper) {
        Tower one = tower(0), two = tower(200);
        List<Tower> towers = List.of(one, two, tower(APART), tower(APART + 200));
        Relay relay = relay(towers, List.of(repeater(1, towers.get(2), A, B), repeater(2, towers.get(3), C, B)));
        RadioDevice end = radio(UUID.randomUUID(), APART + 100, B), home = radio(UUID.randomUUID(), 100, A);
        Station station = station(one, A);
        List<StationRouting.Airing> airings = List.of(airing(station, one, List.of()), airing(station, two, List.of()),
                airing(station.tunedTo(C), two, List.of()));
        List<StationRouting.Programme> sent = StationRouting.programmes(snapshot(List.of(end, home), relay),
                List.of(station), airings);
        check(helper, sent.size() == 1, "three transmitters are still one programme: " + sent.size());
        check(helper, to(end, sent.getFirst().links()).size() == 1, "behind two repeaters it is heard once");
        check(helper, to(home, sent.getFirst().links()).size() == 1, "and once between two towers on one frequency");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyOutputOfARepeaterCarriesTheSameStation(GameTestHelper helper) {
        int away = 400;
        Tower west = tower(-away), east = tower(away);
        Tower north = tower(new Vec3(0, 64, -away), UUID.randomUUID(), UUID.randomUUID());
        Tower middle = tower(0), beside = tower(20);
        Relay relay = relay(List.of(west, east, north, middle, beside),
                List.of(repeater(1, middle, A, B), output(1, middle, beside, A, C)));
        List<RadioDevice> ends = List.of(radio(UUID.randomUUID(), 20, B), radio(UUID.randomUUID(), 20, C));
        List<StationRouting.Airing> all = List.of(airing(station(west, A), west, List.of()),
                airing(station(east, A), east, List.of()), airing(station(north, A), north, List.of()));
        for (List<StationRouting.Airing> sending : List.of(all.subList(0, 2), all.subList(0, 2).reversed(), all, all.reversed())) {
            Map<UUID, List<Link>> heard = StationRouting.everywhere(snapshot(ends, relay), sending);
            check(helper, heard.get(sending.getFirst().station().id()).size() == 2,
                    "equally strong, so the first one goes out on both: " + heard.values().stream().map(List::size).toList());
        }
        helper.succeed();
    }

    private static SiteCircuits.Translator output(int number, Tower ear, Tower mouth, Frequency hears, Frequency sends) {
        BlockPos rack = new BlockPos(number, 64, 0);
        return new SiteCircuits.Translator(mouth.mouth().cabled().siteId(), new ModuleNode.Id(rack, 2), hears,
                ear.ear().id(), new ModuleNode.Id(rack.above(), 0), sends, mouth.mouth().id());
    }

    @GameTest(template = "empty")
    public static void repeatersWithTwoOutputsInACircleStillEnd(GameTestHelper helper) {
        Tower one = tower(0), two = tower(APART);
        List<Tower> towers = List.of(one, two);
        UUID talker = UUID.randomUUID();
        RadioDevice mine = radio(talker, -40, A);

        Relay itself = relay(towers, List.of(repeater(1, one, A, B), output(1, one, one, A, A)));
        RadioDevice onA = radio(UUID.randomUUID(), 40, A), onB = radio(UUID.randomUUID(), 40, B);
        List<Link> links = snapshot(List.of(mine, onA, onB), itself).linksOf(talker);
        check(helper, to(onA, links).size() == 1 && to(onB, links).size() == 1 && carriedOn(itself, mine) == 2,
                "one that hears its own second output carries it once on each");

        Relay circle = relay(towers, List.of(repeater(1, one, A, B), output(1, one, one, A, C),
                repeater(2, two, B, A), output(2, two, two, B, C)));
        UUID both = UUID.randomUUID();
        RadioDevice first = radio(both, APART / 2.0, B), second = radio(both, APART / 2.0, C);
        RadioDevice far = radio(UUID.randomUUID(), APART + 40, A);
        Snapshot snapshot = snapshot(List.of(mine, first, second, far), circle);
        links = snapshot.linksOf(talker);
        check(helper, carriedOn(circle, mine) == 4, "two that feed each other end after four: " + carriedOn(circle, mine));
        check(helper, to(first, links).size() == 1 && to(second, links).size() == 1 && to(far, links).size() == 1
                && to(mine, links).isEmpty(), "every radio gets it once, and the talker doesn't: " + links.size());
        check(helper, dev.openchannel.voice.AudioRouting.fromLinks(snapshot, links, talker, 24).inEar().keySet()
                .equals(Set.of(both, far.holder())), "somebody with two radios hears it in one ear");
        helper.succeed();
    }

    private static int carriedOn(Relay relay, RadioDevice from) {
        Relay.Reach reach = relay.reachWithPath(List.of(from.position()), from.frequency(), mast -> 0.0);
        return Repeaters.carry(relay, List.of(new Repeaters.Start<>(from.holder(), from.frequency(), reach, 1f, List.of())))
                .size();
    }

    @GameTest(template = "empty")
    public static void aBigNetworkOfRepeatersStaysCheap(GameTestHelper helper) {
        Random random = new Random(41);
        Bench.Ids ids = new Bench.Ids(41);
        List<Tower> towers = new ArrayList<>();
        List<SiteCircuits.Translator> repeaters = new ArrayList<>();
        Frequency[] used = {A, B, C, D};
        for (int i = 0; i < 64; i++) {
            Tower tower = tower(new Vec3((i % 8) * APART, 64, (i / 8) * APART), ids.next(), ids.next());
            towers.add(tower);
            int on = (i % 8 + i / 8) % used.length;
            repeaters.add(repeater(i, tower, used[on], used[(on + 1) % used.length]));
        }
        List<RadioDevice> radios = new ArrayList<>();
        List<UUID> players = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            Tower by = towers.get(random.nextInt(towers.size()));
            UUID player = ids.next();
            players.add(player);
            radios.add(new RadioDevice(ids.next(), player, Level.OVERWORLD, by.ear().controller().add(random.nextInt(80), 0, 20),
                    used[random.nextInt(used.length)], true, true));
        }
        Relay relay = relay(towers, repeaters);
        Bench.Load load = new Bench.Load();
        long total = 0, worst = 0;
        int links = 0, warmUp = 40, ticks = 60;
        for (int tick = 0; tick < warmUp + ticks; tick++) {
            Snapshot snapshot = snapshot(radios, relay);
            long start = System.nanoTime();
            for (int i = 0; i < 20; i++) links = Math.max(links, snapshot.linksOf(players.get(i)).size());
            long took = System.nanoTime() - start;
            load.sample(tick >= warmUp);
            if (tick < warmUp) continue;
            total += took;
            worst = Math.max(worst, took);
        }
        double average = total / 1e6 / ticks;
        OpenChannel.LOGGER.info("Repeater benchmark: 64 repeaters, 100 radios, 20 speaking: {} ms per tick on average, "
                + "{} ms at worst, up to {} radios reached; machine {}", String.format("%.3f", average),
                String.format("%.3f", worst / 1e6), links, load);
        check(helper, links > 50, "the network really carries: " + links);
        check(helper, average < load.allowance(5.0), "and stays cheap: " + average + " ms, machine " + load);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void amKeepsItsSoundThroughFmRepeaters(GameTestHelper helper) {
        Frequency am = Frequency.ofHundredths(100);
        Tower studio = tower(0);
        List<Tower> towers = List.of(studio, tower(300), tower(300 + APART));
        SiteCircuits.Translator first = repeater(1, towers.get(1), am, B);
        SiteCircuits.Translator second = repeater(2, towers.get(2), B, C, 1f, List.of(step("dsp")));
        RadioDevice direct = radio(UUID.randomUUID(), 20, am), once = radio(UUID.randomUUID(), 320, B);
        RadioDevice twice = radio(UUID.randomUUID(), 320 + APART, C), placed = radio(null, 330 + APART, C);
        Snapshot snapshot = Snapshot.of(List.of(direct, once, twice, placed),
                        List.of(new Listener(UUID.randomUUID(), Level.OVERWORLD, placed.position())), MODEL)
                .withRelays(Map.of(Level.OVERWORLD, relay(towers, List.of(first, second))));
        Station station = station(studio, am);
        List<Link> links = StationRouting.everywhere(snapshot, List.of(airing(station, studio, List.of())))
                .get(station.id());
        AudioRouting.Plan plan = AudioRouting.fromLinks(snapshot, links, station.id(), 48);
        check(helper, plan.inEarSound().get(direct.holder()) == SoundMode.AM, "AM itself is AM");
        check(helper, plan.inEarSound().get(once.holder()) == SoundMode.AM_OVER_FM, "one FM repeater keeps it narrow");
        check(helper, to(twice, links).getFirst().quality() < 1f && plan.inEar().get(twice.holder()) == 1f,
                "a DSP cleans up the end of the chain");
        check(helper, plan.inEarSound().get(twice.holder()) == SoundMode.AM_OVER_FM, "but does not open the sound");
        check(helper, plan.speakers().size() == 1 && plan.speakers().getFirst().sound() == SoundMode.AM_OVER_FM,
                "a placed radio plays it narrow too");

        Station fm = station(studio, B);
        Snapshot back = snapshot(List.of(once, direct, twice), relay(towers, List.of(
                repeater(1, towers.get(1), B, am), repeater(2, towers.get(2), B, C))));
        AudioRouting.Plan other = AudioRouting.fromLinks(back, StationRouting.everywhere(back,
                List.of(airing(fm, studio, List.of()))).get(fm.id()), fm.id(), 48);
        check(helper, other.inEarSound().get(direct.holder()) == SoundMode.AM, "FM repeated on AM is AM");
        check(helper, other.inEarSound().get(twice.holder()) == SoundMode.FM, "FM repeated on FM stays full");
        helper.succeed();
    }
}
