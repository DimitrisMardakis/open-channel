package dev.openchannel.livetest;

import com.google.gson.GsonBuilder;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.LinkCheck;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.RadioState;
import dev.openchannel.radio.TowerEnd;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.signal.Relay;
import dev.openchannel.station.StationBroadcaster;
import dev.openchannel.station.StationRouting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

@EventBusSubscriber(modid = "openchannel", value = Dist.CLIENT)
public final class LiveTest {
    static final String PART = System.getProperty("live.part", "");
    static final Minecraft MC = Minecraft.getInstance();
    static final List<Map<String, Object>> RESULTS = new ArrayList<>();
    static final double EAR_Y = Rig.GROUND + 1.62;

    static volatile Vec3 eye = new Vec3(0.5, EAR_Y, -4), look = new Vec3(0.5, EAR_Y, 0);
    static volatile boolean keepScreens;
    private static boolean asked, started;
    private static short[] words;

    @SubscribeEvent
    static void feed(ServerTickEvent.Post event) {
        if (!PART.isEmpty()) Rig.feedAll();
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Pre event) {
        if (PART.isEmpty()) return;
        if (!asked && MC.screen instanceof TitleScreen && MC.getOverlay() == null) {
            asked = true;
            MC.createWorldOpenFlows().createFreshLevel("live_" + PART, new LevelSettings("live", GameType.CREATIVE, false,
                            Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(1, false, false), LiveTest::landAtSeaLevel, MC.screen);
            return;
        }
        if (MC.player == null || MC.level == null || MC.getSingleplayerServer() == null) return;
        if (MC.screen != null && !keepScreens) {
            if (!(MC.screen instanceof ReceivingLevelScreen)) MC.setScreen(null);
            return;
        }
        MC.player.getAbilities().flying = true;
        MC.player.setDeltaMovement(Vec3.ZERO);
        Vec3 at = eye, d = look.subtract(at);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        MC.player.moveTo(at.x, at.y - MC.player.getEyeHeight(), at.z, yaw, pitch);
        if (started) return;
        started = true;
        Thread thread = new Thread(LiveTest::play, "live-test");
        thread.setDaemon(true);
        thread.start();
    }

    private static WorldDimensions landAtSeaLevel(RegistryAccess registries) {
        FlatLevelGeneratorSettings land = FlatLevelGeneratorSettings.getDefault(registries.lookupOrThrow(Registries.BIOME),
                registries.lookupOrThrow(Registries.STRUCTURE_SET), registries.lookupOrThrow(Registries.PLACED_FEATURE));
        land.getLayersInfo().clear();
        land.getLayersInfo().add(new FlatLayerInfo(1, Blocks.BEDROCK));
        land.getLayersInfo().add(new FlatLayerInfo(125, Blocks.STONE));
        land.getLayersInfo().add(new FlatLayerInfo(1, Blocks.GRASS_BLOCK));
        land.updateLayers();
        return registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value()
                .createWorldDimensions().replaceOverworldGenerator(registries, new FlatLevelSource(land));
    }

    @SubscribeEvent
    static void started(PlaySoundSourceEvent event) {
        if (PART.isEmpty() || !event.getSound().getLocation().getPath().contains("note_block")) return;
        System.out.println("LIVE sound " + event.getSound().getLocation() + " pitch " + event.getSound().getPitch() + " volume "
                + event.getSound().getVolume() + " at " + Parts.written());
    }

    private static void play() {
        try {
            words = Ear.load(Path.of("voice.wav"));
            run(() -> {
                level().setDayTime(3000);
                level().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server());
                me().getInventory().clearContent();
                me().getInventory().setItem(0, DummyRadio.radio(9830));
            });
            DummyRadio.startVoices();
            sleep(3000);
            Parts.play(PART);
        } catch (Throwable e) {
            e.printStackTrace();
            check("the script got to the end", false, String.valueOf(e) + at(e));
        } finally {
            if (DummyRadio.broken != null) check("the dummy voices kept talking", false, DummyRadio.broken.toString());
            save();
            MC.execute(MC::stop);
        }
    }

    private static String at(Throwable e) {
        for (StackTraceElement line : e.getStackTrace()) {
            if (line.getClassName().contains("livetest.Parts")) return " at " + line;
        }
        return "";
    }

    static MinecraftServer server() {
        return MC.getSingleplayerServer();
    }

    static ServerLevel level() {
        return server().overworld();
    }

    static ServerPlayer me() {
        return server().getPlayerList().getPlayer(MC.player.getUUID());
    }

    static void run(Runnable what) {
        server().submit(what).join();
    }

    static <T> T ask(Supplier<T> what) {
        return server().submit(what).join();
    }

    static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    static void ticks(int many) {
        int until = server().getTickCount() + many;
        while (server().getTickCount() < until) sleep(5);
    }

    static void stand(double x, double z) {
        eye = new Vec3(x, EAR_Y, z);
        look = eye.add(0, 0, 5);
        follow();
        ticks(5);
    }

    static void follow() {
        Vec3 at = eye;
        run(() -> me().teleportTo(level(), at.x, at.y - me().getEyeHeight(), at.z, me().getYRot(), me().getXRot()));
    }

    static void tune(int hundredths) {
        run(() -> RadioState.of(me().getInventory().getItem(0)).setFrequency(Frequency.ofHundredths(hundredths)));
    }

    static Ear.Heard listen(long millis) {
        Ear.rewind();
        sleep(millis);
        return Ear.heard();
    }

    static Ear.Heard until(Predicate<Ear.Heard> right, int seconds) {
        long stop = System.currentTimeMillis() + seconds * 1000L;
        Ear.Heard heard;
        int good = 0;
        do {
            heard = listen(900);
            good = right.test(heard) ? good + 1 : 0;
        } while (good < 2 && System.currentTimeMillis() < stop);
        return heard;
    }

    static void hears(String name, double hertz) {
        Ear.Heard heard = until(one -> one.seconds() > 0.4 && one.tone(hertz) > 0.5, 10);
        check(name, heard.seconds() > 0.4 && heard.tone(hertz) > 0.5, heard + ", " + Math.round(100 * heard.tone(hertz))
                + "% is the " + Math.round(hertz) + " Hz of the sender");
    }

    static void silent(String name) {
        Ear.Heard heard = until(Ear.Heard::silent, 10);
        check(name, heard.silent(), heard.toString());
    }

    static void garble(String name, double hertz) {
        Predicate<Ear.Heard> garbled = one -> one.seconds() > 0.4 && one.loudness() > 300 && one.tone(hertz) < 0.1;
        Ear.Heard heard = until(garbled, 10);
        check(name, garbled.test(heard), heard + ", " + Math.round(100 * heard.tone(hertz)) + "% is the voice");
    }

    static void sample(String file, DummyRadio talker, double after) {
        talker.say(words);
        sleep(700);
        Ear.Heard heard = listen(words.length / 48L + 300);
        Ear.save(heard.longest(), Path.of("results", file + ".wav"));
        talker.tone(after);
        sleep(300);
    }

    static void shot(String name) {
        MC.submit(() -> Screenshot.grab(MC.gameDirectory, PART + "_" + name + ".png", MC.getMainRenderTarget(), said -> {})).join();
        sleep(400);
    }

    static synchronized void check(String name, boolean right, String detail) {
        add(name, right ? "pass" : "FAIL", detail);
    }

    static synchronized void measured(String name, String detail) {
        add(name, "measured", detail);
    }

    private static void add(String name, String result, String detail) {
        Map<String, Object> one = new LinkedHashMap<>();
        one.put("part", PART);
        one.put("name", name);
        one.put("result", result);
        one.put("detail", detail);
        RESULTS.add(one);
        System.out.println("LIVE " + result + ": " + name + " (" + detail + ")");
    }

    static void save() {
        try {
            Files.createDirectories(Path.of("results"));
            Files.writeString(Path.of("results", "results.json"), new GsonBuilder().setPrettyPrinting().create().toJson(RESULTS));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    record Strength(float quality, float spareDb) {}

    static Map<UUID, Map<Integer, Strength>> stationsHeard() {
        Map<UUID, Map<Integer, Strength>> out = new HashMap<>();
        var airings = StationBroadcaster.airings();
        var stations = airings.stream().map(StationRouting.Airing::station).distinct().toList();
        for (var programme : StationRouting.programmes(RadioNetwork.snapshot(), stations, airings)) {
            for (var link : programme.links()) note(out, link);
        }
        return out;
    }

    static Map<UUID, Map<Integer, Strength>> voiceHeard(UUID speaker) {
        Map<UUID, Map<Integer, Strength>> out = new HashMap<>();
        for (var link : RadioNetwork.snapshot().linksOf(speaker)) note(out, link);
        return out;
    }

    private static void note(Map<UUID, Map<Integer, Strength>> out, RadioNetwork.Link link) {
        if (link.receiver().holder() == null || link.quality() <= 0) return;
        out.computeIfAbsent(link.receiver().holder(), key -> new HashMap<>())
                .put((int) Math.round(link.receiver().frequency().megahertz() * 100), new Strength(link.quality(), link.spareDb()));
    }

    static LinkCheck.Ping ping(Rig from, Rig to, int hundredths) {
        for (int i = 0; i < 100; i++) {
            LinkCheck.Ping ping = ask(() -> {
                Map<UUID, TowerEnd> ends = new HashMap<>();
                AntennaStore antennas = AntennaStore.of(level());
                RackModuleStore.of(level()).towerEnds().forEach((at, end) -> {
                    if (antennas.idAt(at) != null) ends.put(antennas.idAt(at), end);
                });
                RadioNetwork.measureFirst(level().dimension(), from.antenna());
                Relay relay = RadioNetwork.snapshot().relays().getOrDefault(level().dimension(), Relay.NONE);
                return LinkCheck.ping(relay, ends, from.antenna(), to.antenna(), Frequency.ofHundredths(hundredths));
            });
            if (ping.answer() != LinkCheck.Answer.WAIT) return ping;
            sleep(100);
        }
        return LinkCheck.unknown(Relay.NONE, Map.of(), UUID.randomUUID(), Frequency.ofHundredths(hundredths));
    }
}
