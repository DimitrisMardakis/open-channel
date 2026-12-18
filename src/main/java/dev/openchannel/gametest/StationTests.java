package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.station.Station;
import dev.openchannel.station.StationBlockEntity;
import dev.openchannel.station.StationClips;
import dev.openchannel.station.StationRouting;
import dev.openchannel.station.StationStore;
import dev.openchannel.voice.AudioRouting;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StationTests {
    private static final Frequency F = Frequency.ofHundredths(9835);
    private static final Frequency OTHER = Frequency.ofHundredths(10110);

    @GameTest(template = "empty")
    public static void aStationIsHeardOnlyThroughItsMainframesAntennas(GameTestHelper helper) {
        dev.openchannel.signal.SignalModel model = dev.openchannel.signal.SignalModel.forRange(256, 12);
        UUID site = UUID.randomUUID();
        dev.openchannel.signal.Antenna tower = dev.openchannel.signal.Antenna.upright(UUID.randomUUID(),
                Level.OVERWORLD, new Vec3(0, 64, 0), 32, java.util.Set.of(F), false,
                dev.openchannel.signal.Feeder.HARDLINE).cabledTo(site, dev.openchannel.signal.Feeder.HARDLINE, 4);
        dev.openchannel.signal.Relay relay = new dev.openchannel.signal.Relay(List.of(tower), Level.OVERWORLD, model,
                dev.openchannel.signal.PathLosses.NONE, dev.openchannel.signal.Relay.Settings.DEFAULTS);

        UUID beside = UUID.randomUUID(), nearTower = UUID.randomUUID(), far = UUID.randomUUID();
        UUID other = UUID.randomUUID(), standing = UUID.randomUUID();
        List<RadioNetwork.RadioDevice> radios = List.of(
                new RadioNetwork.RadioDevice(UUID.randomUUID(), beside, Level.OVERWORLD, new Vec3(3000, 64, 2), F, true,
                        true),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), nearTower, Level.OVERWORLD, new Vec3(200, 64, 0), F,
                        true, true),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), far, Level.OVERWORLD, new Vec3(14_000, 64, 0), F, true,
                        true),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), other, Level.OVERWORLD, new Vec3(100, 64, 0),
                        OTHER, true, true),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), null, Level.OVERWORLD, new Vec3(0, 64, 30), F, false,
                        true));
        RadioNetwork.Snapshot snapshot = RadioNetwork.Snapshot.of(radios, List.of(new RadioNetwork.Listener(standing,
                Level.OVERWORLD, new Vec3(2, 64, 30))), model).withRelays(java.util.Map.of(Level.OVERWORLD, relay));

        Station alone = new Station(UUID.randomUUID(), Level.OVERWORLD, new BlockPos(3000, 64, 0), "Pirate", F,
                "jazz.mp3", true, null);
        check(helper, StationRouting.whoHears(snapshot, alone, 24).isEmpty(),
                "a station with no landline sends nothing, not even to a radio beside it");

        Station wired = new Station(UUID.randomUUID(), Level.OVERWORLD, new BlockPos(3000, 64, 0), "Jazz", F,
                "jazz.mp3", true, new dev.openchannel.signal.Antenna.Cabled(site,
                        dev.openchannel.signal.Feeder.HARDLINE, 6));
        AudioRouting.Plan plan = StationRouting.whoHears(snapshot, wired, 24);
        check(helper, plan.inEar().keySet().equals(java.util.Set.of(nearTower)),
                "wired to a mainframe, it goes out from the site's antenna, so only radios that antenna reaches "
                        + "hear it: " + plan.inEar().keySet());
        check(helper, plan.speakers().size() == 1 && plan.speakers().getFirst().listeners().equals(
                java.util.Set.of(standing)), "including a placed radio near the antenna");

        Station elsewhere = new Station(UUID.randomUUID(), Level.OVERWORLD, new BlockPos(3000, 64, 0), "Other", F,
                "jazz.mp3", true, new dev.openchannel.signal.Antenna.Cabled(UUID.randomUUID(),
                        dev.openchannel.signal.Feeder.HARDLINE, 6));
        check(helper, StationRouting.whoHears(snapshot, elsewhere, 24).isEmpty(),
                "and a mainframe with no antennas of its own sends nothing");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aLocalAntennaPlaysItsOwnStationButPassesNothingOn(GameTestHelper helper) {
        dev.openchannel.signal.SignalModel model = dev.openchannel.signal.SignalModel.forRange(256, 12);
        UUID site = UUID.randomUUID();
        dev.openchannel.signal.Antenna.Cabled wire = new dev.openchannel.signal.Antenna.Cabled(site,
                dev.openchannel.signal.Feeder.HARDLINE, 6);
        UUID nearTower = UUID.randomUUID(), nearRelay = UUID.randomUUID();
        List<RadioNetwork.RadioDevice> radios = List.of(
                new RadioNetwork.RadioDevice(UUID.randomUUID(), nearTower, Level.OVERWORLD, new Vec3(200, 64, 0), F,
                        true, true),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), nearRelay, Level.OVERWORLD, new Vec3(1800, 64, 0), F,
                        true, true));
        Station jazz = new Station(UUID.randomUUID(), Level.OVERWORLD, new BlockPos(0, 64, 0), "Jazz", F, "jazz.mp3",
                true, wire);
        for (dev.openchannel.signal.AntennaMode mode : dev.openchannel.signal.AntennaMode.values()) {
            dev.openchannel.signal.Antenna tower = moded(dev.openchannel.signal.Antenna.upright(UUID.randomUUID(),
                    Level.OVERWORLD, new Vec3(0, 64, 0), 32, java.util.Set.of(F), true,
                    dev.openchannel.signal.Feeder.HARDLINE).cabledTo(site, dev.openchannel.signal.Feeder.HARDLINE, 4),
                    mode);
            dev.openchannel.signal.Antenna onward = moded(dev.openchannel.signal.Antenna.upright(UUID.randomUUID(),
                    Level.OVERWORLD, new Vec3(1600, 64, 0), 32, java.util.Set.of(F), true,
                    dev.openchannel.signal.Feeder.HARDLINE), dev.openchannel.signal.AntennaMode.RELAYING);
            dev.openchannel.signal.Relay relay = new dev.openchannel.signal.Relay(List.of(tower, onward),
                    Level.OVERWORLD, model, dev.openchannel.signal.PathLosses.NONE,
                    dev.openchannel.signal.Relay.Settings.DEFAULTS);
            RadioNetwork.Snapshot snapshot = RadioNetwork.Snapshot.of(radios, List.of(), model)
                    .withRelays(java.util.Map.of(Level.OVERWORLD, relay));
            java.util.Set<UUID> hearing = StationRouting.whoHears(snapshot, jazz, 24).inEar().keySet();
            java.util.Set<UUID> expected = switch (mode) {
                case OFF -> java.util.Set.of();
                case LISTENING, ENDPOINT -> java.util.Set.of(nearTower);
                case TRANSMITTING -> java.util.Set.of(nearRelay);
                case RELAYING -> java.util.Set.of(nearTower, nearRelay);
            };
            check(helper, hearing.equals(expected), mode + " on the station's mainframe reaches " + hearing
                    + ", expected " + expected);
        }
        helper.succeed();
    }

    private static dev.openchannel.signal.Antenna moded(dev.openchannel.signal.Antenna antenna,
                                                        dev.openchannel.signal.AntennaMode mode) {
        return new dev.openchannel.signal.Antenna(antenna.id(), antenna.dimension(), antenna.name(), mode,
                antenna.controller(), antenna.tip(), antenna.mastBlocks(), antenna.frequencies(), antenna.blocked(),
                antenna.passesEverything(), antenna.feeder(), antenna.cabled(), antenna.duplexed(), antenna.panels());
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void theStationBlockFindsItsMainframe(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 1), cable = new BlockPos(2, 2, 1), cabinet = new BlockPos(3, 2, 1);
        helper.setBlock(at, ModBlocks.STATION.get());
        helper.setBlock(cable, ModBlocks.HARDLINE_LANDLINE.get());
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        helper.runAfterDelay(2, () -> {
            StationBlockEntity block = (StationBlockEntity) helper.getBlockEntity(at);
            StationStore store = StationStore.of(helper.getLevel().getServer());
            Station saved = store.get(block.stationId());
            check(helper, saved != null && saved.site() != null && saved.site().runBlocks() == 1,
                    "down one block of landline it finds the mainframe: " + saved);
            helper.setBlock(cable, Blocks.AIR);
            Station cut = store.get(block.stationId());
            check(helper, cut != null && cut.site() == null, "and cutting the cable cuts it off: " + cut);
            helper.setBlock(at, Blocks.AIR);
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void stationsAndAntennasShareTheRacks(GameTestHelper helper) {
        UUID site = UUID.randomUUID(), station = UUID.randomUUID(), near = UUID.randomUUID(), far = UUID.randomUUID();
        List<dev.openchannel.radio.AntennaStore.Seat> seats = List.of(
                new dev.openchannel.radio.AntennaStore.Seat(far, site, 9, 0, 0, 0),
                new dev.openchannel.radio.AntennaStore.Seat(station, site, 0, 5, 0, 0),
                new dev.openchannel.radio.AntennaStore.Seat(near, site, 2, 0, 0, 0));
        check(helper, dev.openchannel.radio.AntennaStore.leftOff(seats, id -> 2).equals(java.util.Set.of(far)),
                "two racks seat the two closest, whether antenna or station");
        check(helper, dev.openchannel.radio.AntennaStore.leftOff(seats, id -> 1).equals(java.util.Set.of(far, near)),
                "one rack seats only the station beside the mainframe");
        check(helper, dev.openchannel.radio.AntennaStore.leftOff(seats, id -> 3).isEmpty(), "three seat all");
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aStationTakesARackFromAnAntenna(GameTestHelper helper) {
        BlockPos cabinet = new BlockPos(2, 1, 2), station = new BlockPos(3, 1, 2);
        BlockPos cable = new BlockPos(1, 1, 2), antenna = new BlockPos(0, 1, 2);
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        helper.setBlock(cabinet.above(), ModBlocks.EQUIPMENT_RACK.get());
        helper.setBlock(cable, ModBlocks.HARDLINE_LANDLINE.get());
        helper.setBlock(antenna, ModBlocks.ANTENNA.get());
        helper.setBlock(station, ModBlocks.STATION.get());
        helper.runAfterDelay(3, () -> {
            net.minecraft.server.level.ServerLevel level = helper.getLevel();
            StationBlockEntity block = (StationBlockEntity) helper.getBlockEntity(station);
            dev.openchannel.radio.AntennaStore antennas = dev.openchannel.radio.AntennaStore.of(level);
            UUID antennaId = antennas.idAt(helper.absolutePos(antenna));
            List<dev.openchannel.signal.Antenna> built = antennas.antennas(level);
            dev.openchannel.signal.Antenna seen = built.stream().filter(a -> a.id().equals(antennaId)).findFirst()
                    .orElse(null);
            check(helper, block.site() != null && !antennas.stationLeftOff(block.stationId()),
                    "the station against the mainframe has the one rack");
            check(helper, seen != null && seen.cabled() == null,
                    "so the antenna down the cable is left off: " + seen);
            helper.setBlock(station, Blocks.AIR);
            built = antennas.antennas(level);
            seen = built.stream().filter(a -> a.id().equals(antennaId)).findFirst().orElse(null);
            check(helper, seen != null && seen.cabled() != null, "and gets it back when the station goes");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void playbackKeepsOneSharedPosition(GameTestHelper helper) {
        dev.openchannel.station.Playback going = dev.openchannel.station.Playback.runningFrom(30_000, 100_000);
        check(helper, going.positionAt(100_000) == 30_000 && going.positionAt(105_000) == 35_000,
                "running, it moves on with the clock");
        dev.openchannel.station.Playback held = going.stopped(110_000);
        check(helper, !held.running() && held.positionAt(999_999) == 40_000, "stopped, it stays where it stopped");
        check(helper, dev.openchannel.station.Playback.runningFrom(-5, 0).positionAt(0) == 0, "never before the start");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void goingOnAirStartsFromTheTop(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 1);
        helper.setBlock(at, ModBlocks.STATION.get());
        helper.runAfterDelay(2, () -> {
            StationBlockEntity block = (StationBlockEntity) helper.getBlockEntity(at);
            StationStore store = StationStore.of(helper.getLevel().getServer());
            long before = System.currentTimeMillis();
            block.apply("Live", F, "song.mp3", true);
            check(helper, block.playback().running() && block.playback().since() >= before,
                    "on air, it starts playing from the beginning");
            block.control(false, 12_000);
            check(helper, !block.playback().running() && block.playback().heldMillis() == 12_000,
                    "stop holds the position it was set to");
            check(helper, !store.get(block.stationId()).playback().running(), "and the network knows it is stopped");
            block.control(true, 12_000);
            check(helper, block.playback().running() && block.playback().positionAt(System.currentTimeMillis())
                    >= 12_000, "start goes on from there");
            block.apply("Live", F, "other.mp3", true);
            check(helper, block.playback().positionAt(System.currentTimeMillis()) < 1_000,
                    "another file starts from its beginning");
            block.apply("Live", F, "other.mp3", false);
            check(helper, !block.playback().running() && block.playback().heldMillis() == 0,
                    "off air goes back to the beginning");
            block.control(true, 5_000);
            check(helper, !block.playback().running(), "and cannot be started until it is on air");
            CompoundTag saved = store.save(new CompoundTag(), null);
            check(helper, StationStore.load(saved, null).get(block.stationId()).equals(store.get(block.stationId())),
                    "the position is saved with the world");
            helper.setBlock(at, Blocks.AIR);
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void thePlaylistStepsAndWraps(GameTestHelper helper) {
        List<String> files = List.of("a.mp3", "b.mp3", "c.wav");
        check(helper, dev.openchannel.station.Playlist.step(files, "a.mp3", true).equals("b.mp3")
                && dev.openchannel.station.Playlist.step(files, "c.wav", true).equals("a.mp3"),
                "next goes down the folder and round to the top");
        check(helper, dev.openchannel.station.Playlist.step(files, "a.mp3", false).equals("c.wav"),
                "previous goes round to the bottom");
        check(helper, dev.openchannel.station.Playlist.step(files, "gone.mp3", true).equals("a.mp3"),
                "a file no longer there starts from the top");
        java.util.Random random = new java.util.Random(7);
        for (int i = 0; i < 50; i++) {
            String picked = dev.openchannel.station.Playlist.random(files, "b.mp3", random);
            check(helper, files.contains(picked) && !picked.equals("b.mp3"), "random never repeats the same file");
        }
        check(helper, dev.openchannel.station.Playlist.afterEnd(files, "b.mp3",
                dev.openchannel.station.PlayMode.LOOP_SAME, random).equals("b.mp3"), "loop same stays");
        check(helper, dev.openchannel.station.Playlist.afterEnd(files, "b.mp3",
                dev.openchannel.station.PlayMode.LOOP_ALL, random).equals("c.wav"), "loop all moves on");
        check(helper, dev.openchannel.station.Playlist.random(List.of("only.mp3"), "only.mp3", random)
                .equals("only.mp3"), "with one file, random plays it again");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void aStationMovesOnEvenWhileItsChunkIsAway(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 1);
        helper.setBlock(at, ModBlocks.STATION.get());
        helper.runAfterDelay(2, () -> {
            StationBlockEntity block = (StationBlockEntity) helper.getBlockEntity(at);
            StationStore store = StationStore.of(helper.getLevel().getServer());
            block.apply("Mix", F, "one.mp3", true);
            block.setMode(dev.openchannel.station.PlayMode.RANDOM);
            check(helper, store.get(block.stationId()).mode() == dev.openchannel.station.PlayMode.RANDOM,
                    "the play mode is what the network sees");
            Station known = store.get(block.stationId());
            StationBlockEntity.change(helper.getLevel().getServer(), known, "two.mp3",
                    dev.openchannel.station.Playback.runningFrom(0, System.currentTimeMillis()));
            check(helper, block.source().equals("two.mp3") && store.get(block.stationId()).source().equals("two.mp3"),
                    "moving on reaches the block when it is loaded");
            Station elsewhere = new Station(UUID.randomUUID(), Level.OVERWORLD, new BlockPos(90_000, 64, 90_000),
                    "Far", F, "one.mp3", true, null);
            store.remember(elsewhere);
            StationBlockEntity.change(helper.getLevel().getServer(), elsewhere, "two.mp3",
                    dev.openchannel.station.Playback.runningFrom(0, System.currentTimeMillis()));
            check(helper, store.get(elsewhere.id()).source().equals("two.mp3"),
                    "and the saved station when it is not");
            store.forget(elsewhere.id());
            helper.setBlock(at, Blocks.AIR);
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void audioIsMadeMonoAt48kAndCutIntoFrames(GameTestHelper helper) {
        int rate = 44_100;
        short[] stereo = new short[rate * 2];
        for (int i = 0; i < rate; i++) {
            stereo[2 * i] = 1000;
            stereo[2 * i + 1] = 3000;
        }
        short[] mono = StationClips.toMono48k(stereo, 2, rate);
        check(helper, Math.abs(mono.length - 48_000) <= 2, "one second at 44.1 kHz is one second at 48 kHz: "
                + mono.length);
        check(helper, mono[100] == 2000, "and the two sides are mixed into one: " + mono[100]);

        int[] made = {0};
        StationClips.Clip clip = StationClips.encode(mono, frame -> new byte[]{(byte) made[0]++});
        check(helper, clip.length() == 50, "a second is 50 frames of 20 ms: " + clip.length());
        check(helper, clip.frame(50)[0] == clip.frame(0)[0] && clip.frame(-1)[0] == clip.frame(49)[0],
                "and it loops round");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aWavFileInTheFolderBecomesOpusFrames(GameTestHelper helper) {
        String name = "test-tone-" + UUID.randomUUID() + ".wav";
        java.nio.file.Path file = StationClips.folder().resolve(name);
        int rate = 22_050;
        byte[] pcm = new byte[rate * 2];
        for (int i = 0; i < rate; i++) {
            short sample = (short) (8000 * Math.sin(2 * Math.PI * 440 * i / rate));
            pcm[2 * i] = (byte) sample;
            pcm[2 * i + 1] = (byte) (sample >> 8);
        }
        try {
            java.nio.file.Files.createDirectories(file.getParent());
            javax.sound.sampled.AudioFormat format = new javax.sound.sampled.AudioFormat(rate, 16, 1, true, false);
            try (javax.sound.sampled.AudioInputStream in = new javax.sound.sampled.AudioInputStream(
                    new java.io.ByteArrayInputStream(pcm), format, rate)) {
                javax.sound.sampled.AudioSystem.write(in, javax.sound.sampled.AudioFileFormat.Type.WAVE, file.toFile());
            }
        } catch (java.io.IOException e) {
            helper.fail("could not write the test tone: " + e);
            return;
        }
        check(helper, StationClips.available().contains(name), "the window lists the file");
        helper.succeedWhen(() -> {
            var api = dev.openchannel.voice.OpenChannelVoicePlugin.serverApi();
            helper.assertTrue(api != null, "voice chat is not up yet");
            StationClips.Clip clip = StationClips.get(name, api);
            helper.assertTrue(clip != null, "still encoding");
            helper.assertTrue(Math.abs(clip.length() - 50) <= 1, "a second of audio is 50 frames: " + clip.length());
            helper.assertTrue(clip.frame(10).length > 0, "and each frame is Opus bytes");
            try {
                java.nio.file.Files.deleteIfExists(file);
            } catch (java.io.IOException ignored) {
            }
        });
    }

    @GameTest(template = "empty")
    public static void onlyFilesInTheStationsFolderCanBePlayed(GameTestHelper helper) {
        for (String bad : List.of("../secret.mp3", "a/b.mp3", "a\\b.wav", "notes.txt", "")) {
            check(helper, StationClips.resolve(bad) == null, "refused: '" + bad + "'");
        }
        check(helper, StationClips.playable("Song.MP3") && StationClips.playable("tone.wav"), "mp3 and wav are music");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void stationsAreSavedWithTheWorld(GameTestHelper helper) {
        StationStore store = new StationStore();
        Station jazz = new Station(UUID.randomUUID(), Level.OVERWORLD, new BlockPos(10, 64, -3), "Jazz FM", F,
                "jazz.mp3", true, null);
        Station news = new Station(UUID.randomUUID(), Level.NETHER, new BlockPos(-40, 70, 12), "News", OTHER, "", false,
                new dev.openchannel.signal.Antenna.Cabled(UUID.randomUUID(), dev.openchannel.signal.Feeder.THIN, 3));
        store.remember(jazz);
        store.remember(news);
        StationStore back = StationStore.load(store.save(new CompoundTag(), null), null);
        check(helper, jazz.equals(back.get(jazz.id())) && news.equals(back.get(news.id())), "both come back as saved");
        check(helper, back.on(F).equals(List.of(jazz)) && back.on(OTHER).isEmpty(),
                "and only one that is on and has something to play is on the air");

        back.checkAgain(Level.OVERWORLD, 0, -1, station -> false);
        check(helper, back.get(jazz.id()) == null && back.get(news.id()) != null,
                "a station whose block is gone when its chunk loads is forgotten, and no other");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void placingAndBreakingTheBlockAddsAndRemovesTheStation(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 1);
        helper.setBlock(at, ModBlocks.STATION.get());
        helper.runAfterDelay(2, () -> {
            StationBlockEntity block = (StationBlockEntity) helper.getBlockEntity(at);
            StationStore store = StationStore.of(helper.getLevel().getServer());
            UUID id = block.stationId();
            check(helper, id != null && store.get(id) != null, "placed, it is a station");
            block.apply("Pirate", F, "", true);
            Station saved = store.get(id);
            check(helper, saved != null && saved.name().equals("Pirate") && saved.frequency().equals(F) && saved.on(),
                    "its settings are what the network sees: " + saved);
            helper.setBlock(at, Blocks.AIR);
            check(helper, store.get(id) == null, "broken, it is gone");
            helper.succeed();
        });
    }
}
