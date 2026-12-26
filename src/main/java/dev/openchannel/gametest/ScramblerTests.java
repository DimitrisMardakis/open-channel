package dev.openchannel.gametest;

import dev.openchannel.voice.ScrambleAudio;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import dev.openchannel.rack.modules.Interceptor;
import dev.openchannel.radio.Decoding;
import de.maxhenkel.voicechat.api.Position;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.packets.LocationalSoundPacket;
import de.maxhenkel.voicechat.api.packets.MicrophonePacket;
import de.maxhenkel.voicechat.api.packets.StaticSoundPacket;
import dev.openchannel.OpenChannel;
import dev.openchannel.block.BlockRadioRegistry;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.RadioBlockEntity;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.Scrambler;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.Hearing;
import dev.openchannel.radio.RadioCommands;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.RadioNetwork.Listener;
import dev.openchannel.radio.RadioNetwork.RadioDevice;
import dev.openchannel.radio.RadioNetwork.Snapshot;
import dev.openchannel.radio.RadioTarget;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.radio.ScrambleSeal;
import dev.openchannel.radio.ScrambleStep;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.station.StationBlockEntity;
import dev.openchannel.station.StationRouting;
import dev.openchannel.voice.AudioRouting;
import dev.openchannel.voice.Garble;
import dev.openchannel.voice.OpenChannelVoicePlugin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;
import static dev.openchannel.gametest.RebroadcastTests.CABINET;
import static dev.openchannel.gametest.RebroadcastTests.FAR_FOOT;
import static dev.openchannel.gametest.RebroadcastTests.FAR_LINE;
import static dev.openchannel.gametest.RebroadcastTests.LOWER;
import static dev.openchannel.gametest.RebroadcastTests.NEAR_FOOT;
import static dev.openchannel.gametest.RebroadcastTests.NEAR_LINE;
import static dev.openchannel.gametest.RebroadcastTests.TOP;
import static dev.openchannel.gametest.RebroadcastTests.UPPER;
import static dev.openchannel.gametest.RebroadcastTests.cable;
import static dev.openchannel.gametest.RebroadcastTests.rack;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ScramblerTests {
    private static final SignalModel MODEL = SignalModel.forRange(256, 12);
    private static final Frequency A = Frequency.ofHundredths(9835), B = Frequency.ofHundredths(10110);
    private static final ScrambleCode OURS = new ScrambleCode(1234), THEIRS = new ScrambleCode(987);
    private static final byte[] VOICE = {1, 2, 3}, GARBLE = {9, 9};
    private static final BlockPos STUDIO = new BlockPos(2, 1, 0);

    private ScramblerTests() {}

    private static Cabling.ModulePort port(GameTestHelper helper, BlockPos rack, int bay, String name) {
        return Checks.port(helper, rack, bay, name);
    }

    private static Cabling.ModulePort side(GameTestHelper helper, BlockPos rack, int bay, int side) {
        Cabling.ModulePort first = port(helper, rack, bay, "Audio");
        return new Cabling.ModulePort(first.node(), first.port() + side);
    }

    private static RadioDevice radio(UUID holder, double x, Frequency frequency, ScrambleCode code) {
        return new RadioDevice(UUID.randomUUID(), holder, Level.OVERWORLD, new Vec3(x, 64, 0), frequency, holder != null,
                true).withCode(code);
    }

    private static Map<UUID, List<byte[]>> sent(UUID speaker, AudioRouting.Plan plan, byte[] voice, byte[] garble) {
        Map<UUID, List<byte[]>> out = new HashMap<>();
        Map<Object, byte[]> inside = new HashMap<>();
        MicrophonePacket microphone = fake(MicrophonePacket.class, (name, args) -> switch (name) {
            case "getOpusEncodedData" -> voice;
            case "staticSoundPacketBuilder" ->
                    builder(StaticSoundPacket.Builder.class, StaticSoundPacket.class, voice, inside);
            case "locationalSoundPacketBuilder" ->
                    builder(LocationalSoundPacket.Builder.class, LocationalSoundPacket.class, voice, inside);
            default -> throw new IllegalStateException(name);
        });
        Map<Object, UUID> players = new HashMap<>();
        VoicechatServerApi api = fake(VoicechatServerApi.class, (name, args) -> switch (name) {
            case "getConnectionOf" -> {
                VoicechatConnection connection = fake(VoicechatConnection.class,
                        (asked, none) -> asked.equals("isConnected"));
                players.put(connection, (UUID) args[0]);
                yield connection;
            }
            case "createPosition" -> fake(Position.class, (asked, none) -> 0.0);
            case "getVoiceChatDistance" -> 48.0;
            case "sendStaticSoundPacketTo", "sendLocationalSoundPacketTo" -> {
                out.computeIfAbsent(players.get(args[0]), id -> new ArrayList<>()).add(inside.get(args[1]));
                yield null;
            }
            default -> throw new IllegalStateException(name);
        });
        OpenChannelVoicePlugin.passOn(api, microphone, speaker, plan, code -> garble);
        return out;
    }

    private static boolean onTheMap(GameTestHelper helper, UUID player) {
        BlockPos at = helper.absolutePos(STUDIO);
        return dev.openchannel.draft.DraftPayloads.live(helper.getLevel(), player).stream()
                .anyMatch(one -> one.x() == at.getX() && one.z() == at.getZ());
    }

    private interface Answer {
        Object to(String name, Object[] args);
    }

    private static <T> T fake(Class<T> type, Answer answer) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) ->
                switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    case "toString" -> type.getSimpleName();
                    default -> answer.to(method.getName(), args);
                }));
    }

    private static Object builder(Class<?> type, Class<?> packet, byte[] voice, Map<Object, byte[]> inside) {
        Object[] self = new Object[1];
        byte[][] sound = {voice};
        self[0] = fake(type, (name, args) -> {
            if (name.equals("build")) {
                Object built = fake(packet, (asked, none) -> null);
                inside.put(built, sound[0]);
                return built;
            }
            if (name.equals("opusEncodedData")) sound[0] = (byte[]) args[0];
            return self[0];
        });
        return self[0];
    }

    private static void hears(GameTestHelper helper, Map<UUID, List<byte[]>> sent, UUID player, byte[] wanted, String what) {
        List<byte[]> got = sent.getOrDefault(player, List.of());
        check(helper, wanted == null ? got.isEmpty() : got.size() == 1 && got.getFirst() == wanted,
                what + ": " + got.size() + " packets, " + (got.isEmpty() ? "" : got.getFirst().length + " bytes"));
    }

    @GameTest(template = "empty")
    public static void fourWheelsMakeTenThousandCodes(GameTestHelper helper) {
        ScrambleCode code = ScrambleCode.NONE;
        for (int wheel = 0; wheel < ScrambleCode.WHEELS; wheel++) code = code.turned(wheel, wheel + 1);
        check(helper, code.equals(OURS) && code.digits().equals("1234") && code.digit(0) == 1 && code.digit(3) == 4,
                "each wheel is one digit, left to right: " + code.digits());
        check(helper, code.turned(0, -2).digits().equals("9234") && code.turned(3, 16).digits().equals("1230"),
                "a wheel goes round without moving the next one");
        check(helper, code.turned(2, 10).equals(code) && code.turned(1, Integer.MAX_VALUE).digits().equals("1934")
                && code.turned(1, Integer.MIN_VALUE).digits().equals("1434"), "any number of steps is fine");
        check(helper, ScrambleCode.NONE.isNone() && ScrambleCode.NONE.digits().equals("0000"), "0000 is off");
        check(helper, !code.toString().contains("1234") && !code.toString().contains("4"), "a log never shows it");
        check(helper, OURS.pass(ScrambleCode.NONE).equals(OURS) && OURS.pass(OURS).isNone()
                && OURS.pass(THEIRS).equals(THEIRS) && ScrambleCode.NONE.pass(THEIRS).equals(THEIRS),
                "on the sending side it locks, opens its own and leaves others alone");
        check(helper, OURS.unlock(ScrambleCode.NONE).isNone() && OURS.unlock(OURS).isNone()
                && OURS.unlock(THEIRS).equals(THEIRS), "behind a receiver it never locks");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aSealedCodeOnlyOpensOnItsOwnServer(GameTestHelper helper) {
        ScrambleSeal seal = new ScrambleSeal();
        UUID one = seal.close(OURS), two = seal.close(OURS);
        check(helper, !one.equals(two), "the same code never looks the same twice");
        check(helper, seal.open(one).equals(OURS) && seal.open(two).equals(OURS), "and both open");
        check(helper, seal.close(ScrambleCode.NONE) == null && seal.open(null).isNone(), "0000 leaves nothing behind");
        check(helper, new ScrambleSeal().open(one).isNone() && seal.open(new UUID(1, 2)).isNone(),
                "another server or a made-up one opens nothing");
        var registries = helper.getLevel().registryAccess();
        check(helper, ScrambleSeal.load(seal.save(new CompoundTag(), registries), registries).open(one).equals(OURS),
                "it still opens after a restart");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void withTheWrongCodeNoVoiceLeavesTheServer(GameTestHelper helper) {
        UUID talker = UUID.randomUUID(), same = UUID.randomUUID(), other = UUID.randomUUID(), none = UUID.randomUUID();
        UUID nearOpen = UUID.randomUUID(), nearShut = UUID.randomUUID();
        List<RadioDevice> radios = List.of(radio(talker, 0, A, OURS), radio(same, 20, A, OURS),
                radio(other, 21, A, THEIRS), radio(none, 22, A, ScrambleCode.NONE),
                radio(null, 80, A, OURS), radio(null, -80, A, THEIRS));
        Snapshot snapshot = Snapshot.of(radios, List.of(new Listener(nearOpen, Level.OVERWORLD, new Vec3(90, 64, 0)),
                new Listener(nearShut, Level.OVERWORLD, new Vec3(-90, 64, 0))), MODEL);
        AudioRouting.Plan plan = AudioRouting.plan(snapshot, talker, 48);
        check(helper, plan.inEar().size() == 3 && plan.speakers().size() == 2, "the signal itself reaches everybody");
        Map<UUID, List<byte[]>> sent = sent(talker, plan, VOICE, GARBLE);
        hears(helper, sent, same, VOICE, "the same code");
        hears(helper, sent, other, GARBLE, "another code");
        hears(helper, sent, none, GARBLE, "no code");
        hears(helper, sent, nearOpen, VOICE, "beside a placed radio with the code");
        hears(helper, sent, nearShut, GARBLE, "beside one with another");

        sent = sent(talker, plan, VOICE, null);
        hears(helper, sent, same, VOICE, "without any garble ready, the same code");
        hears(helper, sent, other, null, "and another code stays silent");
        hears(helper, sent, nearShut, null, "on a placed radio too");

        AudioRouting.Plan open = AudioRouting.plan(snapshot, none, 48);
        check(helper, open.inEarGarbled().isEmpty() && open.speakers().stream().noneMatch(AudioRouting.SpeakerOutput::garbled),
                "a voice that isn't scrambled is heard by all");
        hears(helper, sent(none, open, VOICE, GARBLE), same, VOICE, "also with a code set");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theRadioWithTheCodeWinsWhenAPlayerCarriesTwo(GameTestHelper helper) {
        UUID talker = UUID.randomUUID(), listener = UUID.randomUUID();
        for (boolean first : new boolean[]{true, false}) {
            List<RadioDevice> radios = List.of(radio(talker, 0, A, OURS),
                    radio(listener, 20, A, first ? OURS : THEIRS), radio(listener, 20, A, first ? THEIRS : OURS));
            AudioRouting.Plan plan = AudioRouting.plan(Snapshot.of(radios, List.of(), MODEL), talker, 48);
            hears(helper, sent(talker, plan, VOICE, GARBLE), listener, VOICE, "whichever comes first");
        }
        helper.succeed();
    }

    private static Antenna mast(double x, AntennaRole role) {
        return Checks.fmMast(UUID.randomUUID(), Level.OVERWORLD, new Vec3(x, 64, 0), 32, Set.of(), true, Feeder.HARDLINE)
                .cabledTo(UUID.randomUUID(), Feeder.HARDLINE, 4).withRole(role);
    }

    @GameTest(template = "empty")
    public static void aRepeaterPassesTheGarbleOnWithoutTheCode(GameTestHelper helper) {
        Antenna ear = mast(0, AntennaRole.RECEIVES), mouth = mast(1_500, AntennaRole.TRANSMITS);
        UUID talker = UUID.randomUUID(), same = UUID.randomUUID(), none = UUID.randomUUID();
        RadioDevice talking = radio(talker, -40, A, OURS);
        List<RadioDevice> radios = List.of(talking, radio(same, 1_540, B, OURS),
                radio(none, 1_541, B, ScrambleCode.NONE));
        for (List<ScrambleCode> behind : List.of(List.<ScrambleCode>of(), List.of(THEIRS), List.of(OURS),
                List.of(THEIRS, OURS))) {
            SiteCircuits.Translator repeater = new SiteCircuits.Translator(mouth.cabled().siteId(),
                    new ModuleNode.Id(BlockPos.ZERO, 2), A, ear.id(), new ModuleNode.Id(BlockPos.ZERO, 0), B, mouth.id(),
                    1f, List.of(), behind);
            Relay relay = new Relay(List.of(ear, mouth), Level.OVERWORLD, MODEL, PathLosses.NONE, Relay.Settings.DEFAULTS)
                    .withCircuits(new SiteCircuits(Map.of(), Map.of(), List.of(repeater)));
            Snapshot snapshot = Snapshot.of(radios, List.of(), MODEL).withRelays(Map.of(Level.OVERWORLD, relay));
            Map<UUID, List<byte[]>> sent = sent(talker, AudioRouting.plan(snapshot, talker, 48), VOICE, GARBLE);
            boolean opened = behind.contains(OURS);
            hears(helper, sent, same, VOICE, "the right code behind the repeater");
            hears(helper, sent, none, opened ? VOICE : GARBLE, "no code behind the repeater, opened " + opened);

            Hearing hearing = new Hearing(snapshot, Level.OVERWORLD, List.of(), talker::equals);
            check(helper, OURS.equals(hearing.soundAt(ear.id(), A)) && hearing.at(ear.id(), A),
                    "the listening tower hears it scrambled");
            check(helper, hearing.soundAt(ear.id(), Frequency.ofHundredths(9000)) == null, "and nothing elsewhere");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aRelayLocksWhatComesIn(GameTestHelper helper) {
        ScrambleStep open = ScrambleStep.open(OURS), lock = ScrambleStep.lock(OURS), other = ScrambleStep.lock(THEIRS);
        ScrambleCode none = ScrambleCode.NONE, both = ScrambleCode.chained(List.of(OURS, THEIRS));
        check(helper, ScrambleStep.through(List.of(open), none).isNone(), "OPEN never adds a code");
        check(helper, ScrambleStep.through(List.of(lock), none).equals(OURS), "LOCK does");
        for (ScrambleCode in : List.of(none, OURS)) {
            check(helper, ScrambleStep.through(List.of(open, lock), in).equals(OURS), "OPEN and LOCK leave one code: " + in);
            check(helper, ScrambleStep.through(List.of(open, other), in).equals(THEIRS), "or change it: " + in);
        }
        check(helper, ScrambleStep.through(List.of(lock), OURS).chain().size() == 2, "only LOCK locks a second time");
        check(helper, ScrambleStep.through(List.of(other), OURS).equals(both)
                && ScrambleStep.through(List.of(open, ScrambleStep.open(THEIRS)), both).isNone()
                && ScrambleStep.through(List.of(ScrambleStep.open(THEIRS), open), both).equals(both)
                && ScrambleStep.through(List.of(open), both).equals(both), "and only both, in that order, open it");
        ScrambleCode longest = none;
        for (int i = 0; i < ScrambleCode.MOST_CHAINED + 5; i++) longest = OURS.lock(longest);
        check(helper, longest.chain().size() == ScrambleCode.MOST_CHAINED, "a chain stops growing: " + longest.chain().size());
        check(helper, Scrambler.locking(none) == (Lamp.WORKING | Scrambler.GOOD)
                && Scrambler.locking(OURS) == (Lamp.WORKING | Scrambler.WRONG), "red if it was locked already");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void lockedRelaysHandOnOneCode(GameTestHelper helper) {
        Frequency last = Frequency.ofHundredths(10_400);
        Antenna ear = mast(0, AntennaRole.RECEIVES), mouth = mast(1_500, AntennaRole.TRANSMITS);
        Antenna nextEar = mast(1_540, AntennaRole.RECEIVES), nextMouth = mast(3_000, AntennaRole.TRANSMITS);
        UUID talker = UUID.randomUUID(), near = UUID.randomUUID(), far = UUID.randomUUID(), none = UUID.randomUUID();
        for (ScrambleCode spoken : List.of(ScrambleCode.NONE, OURS)) {
            List<RadioDevice> radios = List.of(radio(talker, -40, A, spoken), radio(near, 1_545, B, OURS),
                    radio(far, 3_040, last, THEIRS), radio(none, 3_041, last, ScrambleCode.NONE));
            SiteCircuits.Translator first = relay(ear, mouth, A, B, 0,
                    List.of(ScrambleStep.open(OURS), ScrambleStep.lock(OURS)));
            SiteCircuits.Translator second = relay(nextEar, nextMouth, B, last, 10,
                    List.of(ScrambleStep.open(OURS), ScrambleStep.lock(THEIRS)));
            Relay relay = new Relay(List.of(ear, mouth, nextEar, nextMouth), Level.OVERWORLD, MODEL, PathLosses.NONE,
                    Relay.Settings.DEFAULTS).withCircuits(new SiteCircuits(Map.of(), Map.of(), List.of(first, second)));
            Snapshot snapshot = Snapshot.of(radios, List.of(), MODEL).withRelays(Map.of(Level.OVERWORLD, relay));
            Map<UUID, List<byte[]>> sent = sent(talker, AudioRouting.plan(snapshot, talker, 48), VOICE, GARBLE);
            hears(helper, sent, near, VOICE, "the code of the first relay, spoken " + spoken);
            hears(helper, sent, far, VOICE, "the code of the second relay, spoken " + spoken);
            hears(helper, sent, none, GARBLE, "no code, spoken " + spoken);
        }
        helper.succeed();
    }

    private static SiteCircuits.Translator relay(Antenna ear, Antenna mouth, Frequency hears, Frequency sends, int at,
                                                 List<ScrambleStep> steps) {
        BlockPos rack = new BlockPos(at, 0, 0);
        return new SiteCircuits.Translator(mouth.cabled().siteId(), new ModuleNode.Id(rack, 2), hears, ear.id(),
                new ModuleNode.Id(rack, 0), sends, mouth.id(), 1f, List.of(), steps, List.of());
    }

    @GameTest(template = "empty")
    public static void allThreeLockWithTheirSwitch(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 2);
        helper.setBlock(at, ModBlocks.EQUIPMENT_RACK.get().defaultBlockState().setValue(RackBlock.FACING, Direction.NORTH));
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(at);
        rack.insert(0, new ItemStack(ModItems.CIPHER.get()));
        rack.insert(2, new ItemStack(ModItems.SCRAMBLER.get()));
        ScrambleCode cipher = ScrambleCode.cipher(77), rsa = ScrambleCode.rsa(UUID.randomUUID());
        dev.openchannel.rack.modules.Cipher.setCode(rack, 0, cipher);
        Scrambler.setCode(rack, 2, OURS);
        flips(helper, rack, 0, cipher);
        flips(helper, rack, 2, OURS);
        rack.removeAt(0);
        rack.insert(0, new ItemStack(ModItems.RSA.get()));
        dev.openchannel.rack.modules.Rsa.setKey(rack, 0, rsa);
        flips(helper, rack, 0, rsa);
        helper.succeed();
    }

    private static void flips(GameTestHelper helper, RackBlockEntity rack, int bay, ScrambleCode code) {
        var controls = ((dev.openchannel.rack.RackModuleItem) rack.moduleAt(bay).getItem()).behaviour().controls();
        int relay = 0;
        while (!controls.get(relay).name().equals("Relay")) relay++;
        Controls.Place place = new Controls.Place(rack.getBlockPos(), bay, relay);
        for (boolean locks : new boolean[]{false, true, false}) {
            check(helper, Scrambler.stepsOf(helper.getLevel(), List.of(rack.moduleAt(bay)))
                    .equals(List.of(new ScrambleStep(code, locks))), rack.moduleAt(bay) + " in the line, locks " + locks);
            check(helper, Controls.describe(rack.moduleAt(bay), controls.get(relay)).getString()
                    .equals("Relay: " + (locks ? "ENCRYPT" : "DECRYPT")), "the switch says it");
            check(helper, Controls.use(helper.getLevel(), place, 1, null), "it can be flipped");
        }
        Controls.use(helper.getLevel(), place, 1, null);
    }

    @GameTest(template = "empty")
    public static void onlyTheScramblerUsesTheRealVoice(GameTestHelper helper) {
        int[] opened = {0, 0};
        short[] sound = new short[Garble.FRAME];
        for (int i = 0; i < sound.length; i++) sound[i] = (short) (i + 1);
        List<short[]> encoded = new ArrayList<>();
        VoicechatServerApi api = fake(VoicechatServerApi.class, (name, args) -> switch (name) {
            case "createDecoder" -> {
                opened[0]++;
                yield fake(OpusDecoder.class, (asked, given) -> {
                    if (asked.equals("close")) opened[1]++;
                    return asked.equals("decode") ? sound.clone() : null;
                });
            }
            case "createEncoder" -> {
                opened[0]++;
                yield fake(OpusEncoder.class, (asked, given) -> {
                    if (asked.equals("close")) opened[1]++;
                    if (!asked.equals("encode")) return null;
                    encoded.add((short[]) given[0]);
                    return new byte[]{7};
                });
            }
            default -> throw new IllegalStateException(name);
        });
        var garble = Garble.of(api, VOICE);
        byte[] first = garble.apply(OURS);
        check(helper, first != null && first.length == 1 && garble.apply(OURS) == first && opened[0] == 2 && opened[1] == 2,
                "made once for everybody who hears the packet, and closed again: " + opened[0] + ", " + opened[1]);
        check(helper, !java.util.Arrays.equals(encoded.getFirst(), sound)
                && java.util.Arrays.equals(ScrambleAudio.unscramble(encoded.getFirst(), OURS), sound), "it is the voice, shuffled");
        garble.apply(ScrambleCode.chained(List.of(OURS, THEIRS)));
        check(helper, encoded.size() == 2, "two Scramblers do the same");
        ScrambleCode cipher = ScrambleCode.cipher(5), rsa = ScrambleCode.rsa(UUID.randomUUID());
        for (ScrambleCode closed : List.of(cipher, rsa, ScrambleCode.NONE, ScrambleCode.chained(List.of(cipher, OURS)),
                ScrambleCode.chained(List.of(OURS, rsa)))) {
            check(helper, garble.apply(closed) != VOICE, "never the voice itself");
        }
        check(helper, encoded.size() == 2 && opened[0] == 4, "a Cipher or RSA anywhere never touches the voice");
        byte[] end = {};
        check(helper, Garble.of(api, end).apply(OURS) == end && opened[0] == 4, "the end of a sentence stays as it is");
        VoicechatServerApi broken = fake(VoicechatServerApi.class, (name, args) -> null);
        check(helper, Garble.of(broken, VOICE).apply(OURS) != VOICE && Garble.of(null, VOICE).apply(OURS) != VOICE,
                "without an encoder it is garble, not the voice");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void anInterceptorLetsMoreAndMoreThrough(GameTestHelper helper) {
        float last = 0f;
        for (float share : new float[]{0f, 0.2f, 0.5f, 0.8f, 1f}) {
            int clear = 0;
            for (int piece = 0; piece < 10_000; piece++) {
                long at = piece * Decoding.PIECE_MILLIS;
                boolean now = Decoding.clear(share, at);
                check(helper, now || !Decoding.clear(last, at), "what came through earlier still does");
                check(helper, now == Decoding.clear(share, at + Decoding.PIECE_MILLIS - 1), "a piece stays whole");
                if (now) clear++;
            }
            check(helper, Math.abs(clear / 10_000f - share) < 0.02f, share + " of the sound: " + clear);
            last = share;
        }

        Antenna ear = mast(0, AntennaRole.RECEIVES), mouth = mast(1_500, AntennaRole.TRANSMITS);
        UUID talker = UUID.randomUUID(), none = UUID.randomUUID(), direct = UUID.randomUUID(), near = UUID.randomUUID();
        Decoding.Place place = new Decoding.Place(Level.OVERWORLD, new ModuleNode.Id(new BlockPos(7, -900, 7), 0));
        SiteCircuits.Translator repeater = new SiteCircuits.Translator(mouth.cabled().siteId(),
                new ModuleNode.Id(BlockPos.ZERO, 2), A, ear.id(), new ModuleNode.Id(BlockPos.ZERO, 0), B, mouth.id(),
                1f, List.of(), List.of(), List.of(place));
        Relay relay = new Relay(List.of(ear, mouth), Level.OVERWORLD, MODEL, PathLosses.NONE, Relay.Settings.DEFAULTS)
                .withCircuits(new SiteCircuits(Map.of(), Map.of(), List.of(repeater)));
        Snapshot snapshot = Snapshot.of(List.of(radio(talker, -40, A, OURS), radio(none, 1_540, B, ScrambleCode.NONE),
                radio(direct, -30, A, ScrambleCode.NONE), radio(null, 1_600, B, ScrambleCode.NONE)),
                List.of(new Listener(near, Level.OVERWORLD, new Vec3(1_605, 64, 0))), MODEL)
                .withRelays(Map.of(Level.OVERWORLD, relay));
        AudioRouting.Plan plan = AudioRouting.plan(snapshot, talker, 48);
        long now = System.currentTimeMillis();
        for (int turn = 0; turn < 4; turn++) {
            if (turn == 1) Decoding.found(place, THEIRS, 1f, now);
            if (turn == 2) Decoding.found(place, OURS, 1f, now + 60_000);
            if (turn == 3) Decoding.found(place, OURS, 1f, now - Decoding.KEEP_MILLIS);
            byte[] wanted = turn == 2 ? VOICE : GARBLE;
            String when = List.of("no search", "another code", "found", "switched off").get(turn);
            Map<UUID, List<byte[]>> sent = sent(talker, plan, VOICE, GARBLE);
            hears(helper, sent, none, wanted, when);
            hears(helper, sent, near, wanted, when + ", on a placed radio");
            hears(helper, sent, direct, GARBLE, when + ", without the interceptor");
        }
        Decoding.stop(place);
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void anInterceptorSearchesBehindAReceiver(GameTestHelper helper) {
        RebroadcastTests.tower(helper, NEAR_FOOT);
        RebroadcastTests.tower(helper, FAR_FOOT);
        Checks.mainframe(helper, CABINET);
        RebroadcastTests.nearLine(helper);
        RebroadcastTests.farLine(helper);
        RackBlockEntity lower = rack(helper, LOWER), upper = rack(helper, UPPER), top = rack(helper, TOP);
        lower.insert(0, new ItemStack(ModItems.RECEIVER.get()));
        upper.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        top.insert(0, new ItemStack(ModItems.INTERCEPTOR.get()));
        helper.runAfterDelay(10, () -> {
            ModuleRadio.stateOf(lower, 0).setFrequency(A);
            ModuleRadio.stateOf(upper, 0).setFrequency(B);
            cable(helper, port(helper, NEAR_LINE, 0, "RF"), port(helper, LOWER, 0, "RF"), "tower to receiver");
            cable(helper, port(helper, LOWER, 0, "Audio"), side(helper, TOP, 0, 0), "receiver to interceptor");
            cable(helper, side(helper, TOP, 0, 1), port(helper, UPPER, 0, "Audio"), "interceptor to transmitter");
            cable(helper, port(helper, UPPER, 0, "RF"), port(helper, FAR_LINE, 0, "RF"), "transmitter to tower");
            ModuleNode.Id id = new ModuleNode.Id(helper.absolutePos(TOP), 0);
            RackModuleStore store = RackModuleStore.of(helper.getLevel());
            RackModuleStore.SoundLine line = store.soundInto(id);
            check(helper, line != null && new ModuleNode.Id(helper.absolutePos(LOWER), 0).equals(line.receiver()),
                    "it listens to the receiver: " + line);
            List<Decoding.Place> places = List.of(new Decoding.Place(helper.getLevel().dimension(), id));
            List<SiteCircuits.Translator> found = RebroadcastTests.translatorsHere(helper);
            check(helper, found.size() == 1 && found.getFirst().interceptors().equals(places)
                    && found.getFirst().unlocks().isEmpty(), "the repeater knows its interceptor: " + found);

            Interceptor.step(top, 0, OURS);
            check(helper, share(places, OURS) == 0f, "it starts with nothing");
            top.moduleChanged();
            var circuits = store.circuits();
            float before = 0f;
            for (int i = 0; i < 100; i++) {
                Interceptor.step(top, 0, OURS);
                float now = share(places, OURS);
                check(helper, now > before && now < 1f, "more with every step: " + now);
                before = now;
            }
            check(helper, Math.abs(before - 0.64f) < 0.001f && share(places, THEIRS) == 0f, "64% of this code: " + before);
            top.moduleChanged();
            check(helper, store.circuits() == circuits, "searching doesn't build the site again");
            for (int i = 0; i < 100; i++) Interceptor.step(top, 0, OURS);
            check(helper, share(places, OURS) == 1f && RebroadcastTests.translatorsHere(helper).getFirst().unlocks()
                    .equals(List.of(OURS)), "all of it once the code is found");
            for (ScrambleCode closed : List.of(ScrambleCode.rsa(UUID.randomUUID()), ScrambleCode.chained(List.of(OURS, THEIRS)))) {
                for (int i = 0; i < 300; i++) Interceptor.step(top, 0, closed);
                check(helper, share(places, closed) == 0f && share(places, OURS) == 0f, "nothing of RSA or a chain");
            }
            Interceptor.step(top, 0, OURS);
            Interceptor.step(top, 0, OURS);
            check(helper, share(places, OURS) > 0f, "a new search");
            Interceptor.step(top, 0, null);
            check(helper, share(places, OURS) == 0f, "stops with the signal");
            helper.succeed();
        });
    }

    private static float share(List<Decoding.Place> places, ScrambleCode code) {
        return Decoding.shareOf(places, code, System.currentTimeMillis());
    }

    static void turn(GameTestHelper helper, BlockPos at, int bay, String digits) {
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(at);
        for (int wheel = 0; wheel < ScrambleCode.WHEELS; wheel++) {
            int now = Scrambler.codeOf(helper.getLevel().getServer(), rack.moduleAt(bay)).digit(wheel);
            int steps = digits.charAt(wheel) - '0' - now;
            if (steps == 0) continue;
            check(helper, Controls.use(helper.getLevel(), new Controls.Place(rack.getBlockPos(), bay, wheel), steps, null),
                    "wheel " + (wheel + 1) + " turns");
        }
        check(helper, Scrambler.codeOf(helper.getLevel().getServer(), rack.moduleAt(bay)).digits().equals(digits),
                "the wheels say " + digits);
    }

    private static void lamp(GameTestHelper helper, BlockPos at, int bay, Lamp.Color wanted, String when) {
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(at);
        rack.refreshPanels();
        Lamp lamp = ((RackModuleItem) rack.moduleAt(bay).getItem()).behaviour().lamps().getFirst();
        Lamp.Color shown = lamp.glow().of(rack.moduleAt(bay), rack.statusOf(bay));
        check(helper, shown == wanted, when + ": " + wanted + ", not " + shown);
    }

    private static boolean garbledOnAir(GameTestHelper helper, StationBlockEntity studio, ScrambleCode code) {
        List<StationRouting.Airing> airings = Transmitter.airings(helper.getLevel(), studio.station());
        check(helper, airings.size() == 1, "the station is on air: " + airings.size());
        Relay relay = new Relay(dev.openchannel.radio.AntennaStore.of(helper.getLevel()).antennas(helper.getLevel()),
                helper.getLevel().dimension(), MODEL, PathLosses.NONE, Relay.Settings.DEFAULTS)
                .withCircuits(RackModuleStore.of(helper.getLevel()).circuits());
        RadioDevice radio = new RadioDevice(UUID.randomUUID(), UUID.randomUUID(), helper.getLevel().dimension(),
                Vec3.atCenterOf(helper.absolutePos(NEAR_FOOT)).add(-10, 0, 0), airings.getFirst().station().frequency(),
                true, true).withCode(code);
        Snapshot snapshot = Snapshot.of(List.of(radio), List.of(), MODEL)
                .withRelays(Map.of(helper.getLevel().dimension(), relay));
        List<RadioNetwork.Link> links = StationRouting.everywhere(snapshot, airings).get(studio.station().id());
        check(helper, links.size() == 1, "the radio by the tower hears it: " + links.size());
        AudioRouting.Plan plan = AudioRouting.fromLinks(snapshot, links, 48);
        check(helper, plan.inEarAudio().isEmpty(), "no trace of the scrambler goes to the listener");
        return plan.inEarGarbled().contains(radio.holder());
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void aStationGoesOutScrambled(GameTestHelper helper) {
        RebroadcastTests.tower(helper, NEAR_FOOT);
        Checks.mainframe(helper, CABINET);
        helper.setBlock(STUDIO, ModBlocks.STATION.get());
        RackBlockEntity lower = rack(helper, LOWER), upper = rack(helper, UPPER);
        lower.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        upper.insert(0, new ItemStack(ModItems.SCRAMBLER.get()));
        upper.insert(1, new ItemStack(ModItems.SCRAMBLER.get()));
        RebroadcastTests.nearLine(helper);
        helper.runAfterDelay(10, () -> {
            ModuleRadio.stateOf(lower, 0).setFrequency(A);
            StationBlockEntity studio = (StationBlockEntity) helper.getBlockEntity(STUDIO);
            studio.apply("Jazz", A, "jazz.mp3", true);
            turn(helper, UPPER, 0, "1234");
            lamp(helper, UPPER, 0, null, "nothing plugged in");
            cable(helper, new Cabling.Station(helper.absolutePos(STUDIO)), side(helper, UPPER, 0, 1),
                    "the station into either jack");
            cable(helper, side(helper, UPPER, 0, 0), port(helper, LOWER, 0, "Audio"), "on to the transmitter");
            cable(helper, port(helper, LOWER, 0, "RF"), port(helper, NEAR_LINE, 0, "RF"), "and the tower");
            lamp(helper, UPPER, 0, Lamp.Color.GREEN, "scrambling");
            check(helper, garbledOnAir(helper, studio, ScrambleCode.NONE), "no code: garble");
            UUID owner = UUID.randomUUID();
            check(helper, !onTheMap(helper, owner), "nobody owns the site yet");
            RackBlockEntity line = (RackBlockEntity) helper.getBlockEntity(NEAR_LINE);
            dev.openchannel.rack.modules.LandlineRack.placedBy(line.moduleAt(0), owner);
            line.moduleChanged();
            check(helper, onTheMap(helper, owner) && !onTheMap(helper, UUID.randomUUID()),
                    "the owner of its landline rack sees the station on the map, others don't");
            check(helper, garbledOnAir(helper, studio, THEIRS), "another code: garble");
            check(helper, !garbledOnAir(helper, studio, OURS), "the same code: the station");

            turn(helper, UPPER, 0, "0000");
            lamp(helper, UPPER, 0, null, "0000 is off");
            check(helper, !garbledOnAir(helper, studio, ScrambleCode.NONE), "and everybody hears the station");

            Cabling.unplug(helper.getLevel(), side(helper, UPPER, 0, 0));
            cable(helper, side(helper, UPPER, 0, 0), side(helper, UPPER, 1, 0), "a second one in the line");
            cable(helper, side(helper, UPPER, 1, 1), port(helper, LOWER, 0, "Audio"), "before the transmitter");
            turn(helper, UPPER, 0, "1234");
            turn(helper, UPPER, 1, "0987");
            lamp(helper, UPPER, 0, Lamp.Color.GREEN, "the first");
            lamp(helper, UPPER, 1, Lamp.Color.RED, "the second has another code");
            check(helper, garbledOnAir(helper, studio, OURS), "two layers don't open with one code");
            turn(helper, UPPER, 1, "1234");
            lamp(helper, UPPER, 1, Lamp.Color.GREEN, "the second has the same code");
            check(helper, garbledOnAir(helper, studio, ScrambleCode.NONE),
                    "the whole sequence is needed even when both codes match");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void behindAReceiverItOnlyOpens(GameTestHelper helper) {
        RebroadcastTests.tower(helper, NEAR_FOOT);
        RebroadcastTests.tower(helper, FAR_FOOT);
        Checks.mainframe(helper, CABINET);
        RebroadcastTests.nearLine(helper);
        RebroadcastTests.farLine(helper);
        RackBlockEntity lower = rack(helper, LOWER), upper = rack(helper, UPPER), top = rack(helper, TOP);
        lower.insert(0, new ItemStack(ModItems.RECEIVER.get()));
        upper.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        top.insert(0, new ItemStack(ModItems.SCRAMBLER.get()));
        helper.runAfterDelay(10, () -> {
            ModuleRadio.stateOf(lower, 0).setFrequency(A);
            ModuleRadio.stateOf(upper, 0).setFrequency(B);
            turn(helper, TOP, 0, "1234");
            cable(helper, port(helper, NEAR_LINE, 0, "RF"), port(helper, LOWER, 0, "RF"), "tower to receiver");
            cable(helper, port(helper, LOWER, 0, "Audio"), side(helper, TOP, 0, 0), "receiver to scrambler");
            ModuleNode.Id scrambler = new ModuleNode.Id(helper.absolutePos(TOP), 0);
            RackModuleStore.SoundLine line = RackModuleStore.of(helper.getLevel()).soundInto(scrambler);
            check(helper, line != null && new ModuleNode.Id(helper.absolutePos(LOWER), 0).equals(line.receiver())
                    && line.before().isEmpty(), "its sound comes from the receiver: " + line);
            cable(helper, side(helper, TOP, 0, 1), port(helper, UPPER, 0, "Audio"), "scrambler to transmitter");
            cable(helper, port(helper, UPPER, 0, "RF"), port(helper, FAR_LINE, 0, "RF"), "transmitter to tower");
            List<SiteCircuits.Translator> found = RebroadcastTests.translatorsHere(helper);
            check(helper, found.size() == 1 && found.getFirst().unlocks().equals(List.of(OURS))
                    && found.getFirst().audio().isEmpty(), "the repeater carries the code to try: " + found);
            check(helper, RebroadcastTests.repeats(helper), "a voice that isn't scrambled still gets through");
            lamp(helper, TOP, 0, null, "nobody is talking");
            Cabling.unplug(helper.getLevel(), side(helper, TOP, 0, 0));
            Cabling.unplug(helper.getLevel(), side(helper, TOP, 0, 1));
            check(helper, RebroadcastTests.translatorsHere(helper).isEmpty(), "both cables are out");
            cable(helper, port(helper, LOWER, 0, "Audio"), side(helper, TOP, 0, 1), "receiver into the other socket");
            cable(helper, side(helper, TOP, 0, 0), port(helper, UPPER, 0, "Audio"), "and out of the first");
            check(helper, RebroadcastTests.translatorsHere(helper).equals(found), "it works the same the other way round");
            check(helper, Scrambler.receiving(OURS, OURS) == (Lamp.WORKING | Scrambler.GOOD)
                    && Scrambler.receiving(OURS, THEIRS) == (Lamp.WORKING | Scrambler.WRONG)
                    && Scrambler.receiving(OURS, ScrambleCode.NONE) == Lamp.WORKING,
                    "green for its own code, red for another, dark for a plain voice");
            helper.succeed();
        });
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void itOnlyFitsInTheAudioLine(GameTestHelper helper) {
        RebroadcastTests.tower(helper, NEAR_FOOT);
        Checks.mainframe(helper, CABINET);
        RackBlockEntity lower = rack(helper, LOWER), upper = rack(helper, UPPER), top = rack(helper, TOP);
        lower.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        lower.insert(2, new ItemStack(ModItems.RECEIVER.get()));
        upper.insert(0, new ItemStack(ModItems.SCRAMBLER.get()));
        upper.insert(1, new ItemStack(ModItems.ROBOT_VOICE.get()));
        upper.insert(2, new ItemStack(ModItems.WIDE_MATCH.get()));
        top.insert(0, new ItemStack(ModItems.DIPLEXER.get()));
        top.insert(2, new ItemStack(ModItems.FULL_BLOCK_RACK.get()));
        RebroadcastTests.nearLine(helper);
        helper.runAfterDelay(10, () -> {
            Cabling.ModulePort ours = side(helper, UPPER, 0, 0);
            List<Cabling.ModulePort> wrong = List.of(port(helper, LOWER, 0, "RF"), port(helper, LOWER, 2, "RF"),
                    port(helper, NEAR_LINE, 0, "RF"), port(helper, UPPER, 2, "Line"), port(helper, UPPER, 2, "Antenna"),
                    port(helper, TOP, 0, "A"), port(helper, TOP, 0, "Common"));
            for (Cabling.ModulePort other : wrong) {
                check(helper, Cabling.connect(helper.getLevel(), ours, other) == Cabling.Result.SCRAMBLER_SIDES
                        && Cabling.connect(helper.getLevel(), other, ours) == Cabling.Result.SCRAMBLER_SIDES,
                        "not on the radio side: " + Cabling.describe(helper.getLevel(), other));
            }
            check(helper, Cabling.connect(helper.getLevel(), ours, port(helper, NEAR_LINE, 0, "Coax"))
                    == Cabling.Result.COAX_ONLY, "nor on the coax");
            cable(helper, port(helper, TOP, 2, "Out 1"), ours, "behind a splitter");
            Cabling.unplug(helper.getLevel(), ours);

            cable(helper, port(helper, LOWER, 0, "RF"), port(helper, UPPER, 1, "A"), "the long way round");
            cable(helper, port(helper, UPPER, 1, "B"), ours, "through another module");
            check(helper, RackModuleStore.of(helper.getLevel()).routeOf(new ModuleNode.Id(helper.absolutePos(LOWER), 0))
                    .status() == Transmitter.Status.NOT_WIRED, "a radio signal doesn't go through it");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void whatPlayersAreSentHasNoCodeInIt(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 2);
        helper.setBlock(at, ModBlocks.EQUIPMENT_RACK.get().defaultBlockState().setValue(RackBlock.FACING, Direction.NORTH));
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(at);
        rack.insert(1, new ItemStack(ModItems.SCRAMBLER.get()));
        turn(helper, at, 1, "1234");
        var registries = helper.getLevel().registryAccess();
        RackBlockEntity seen = new RackBlockEntity(rack.getBlockPos(), rack.getBlockState());
        seen.loadCustomOnly(rack.getUpdateTag(registries), registries);
        CompoundTag inside = seen.moduleAt(1).get(DataComponents.CUSTOM_DATA).copyTag();
        check(helper, inside.getAllKeys().size() == 1 && seen.readoutOf(1).isEmpty() && seen.wheelsOf(1).isNone(),
                "only the sealed code is on the module: " + inside.getAllKeys());
        UUID sealed = inside.getUUID(inside.getAllKeys().iterator().next());
        check(helper, new ScrambleSeal().open(sealed).isNone(), "and it doesn't open without the server");
        seen.showWheels(1, OURS);
        seen.showWheels(-1, OURS);
        seen.showWheels(99, OURS);
        seen.loadCustomOnly(rack.getUpdateTag(registries), registries);
        check(helper, seen.wheelsOf(1).equals(OURS), "wheels already seen stay when the rack changes");
        check(helper, Controls.describe(new Controls.Found(seen, seen.moduleAt(1),
                ModItems.SCRAMBLER.get().behaviour().controls().get(2)), 1).getString().equals("Code 3: 3"),
                "and their name says the digit");

        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        Vec3 front = RackFace.point(rack.getBlockPos(), Direction.NORTH, 8, 8, 1.5);
        Vec3 behind = RackFace.point(rack.getBlockPos(), Direction.SOUTH, 8, 8, 0.4);
        check(helper, rack.facesUs(helper.getLevel(), front, player), "in front of the rack they can be read");
        check(helper, !rack.facesUs(helper.getLevel(), behind, player), "from behind they can't");
        helper.setBlock(at.north(), Blocks.STONE);
        check(helper, !rack.facesUs(helper.getLevel(), front, player), "nor through a wall");
        ItemStack taken = rack.removeAt(1);
        check(helper, Scrambler.codeOf(helper.getLevel().getServer(), taken).equals(OURS), "a module taken out keeps its code");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aHandheldAndAPlacedRadioTakeACode(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack stack = new ItemStack(ModItems.HANDHELD_RADIO.get());
        UUID id = UUID.randomUUID();
        stack.set(ModDataComponents.RADIO_ID.get(), id);
        stack.set(ModDataComponents.RADIO_ON.get(), true);
        player.getInventory().setItem(0, stack);
        RadioTarget carried = new RadioTarget.Carried(id);
        check(helper, RadioCommands.codeOf(player, carried).equals(Optional.of(ScrambleCode.NONE)), "a new radio has none");
        check(helper, RadioCommands.setCode(player, carried, OURS) == RadioCommands.Result.OK, "the code is set");
        ItemStack held = player.getInventory().getItem(0);
        check(helper, held.has(ModDataComponents.SCRAMBLER_CODE.get())
                && RadioCommands.codeOf(player, carried).equals(Optional.of(OURS)), "sealed on the radio, and its owner reads it");
        check(helper, RadioNetwork.devicesOf(player, OpenChannelConfig.DEFAULT_BAND).getFirst().code().equals(OURS),
                "the network knows it");
        RadioCommands.setCode(player, carried, ScrambleCode.NONE);
        check(helper, !held.has(ModDataComponents.SCRAMBLER_CODE.get())
                && RadioNetwork.devicesOf(player, OpenChannelConfig.DEFAULT_BAND).getFirst().code().isNone(), "0000 takes it off");
        RadioTarget somebodyElses = new RadioTarget.Carried(UUID.randomUUID());
        check(helper, RadioCommands.codeOf(player, somebodyElses).isEmpty()
                && RadioCommands.setCode(player, somebodyElses, OURS) == RadioCommands.Result.RADIO_NOT_FOUND,
                "nobody asks for the code of a radio they don't carry");

        BlockPos at = new BlockPos(1, 1, 1);
        helper.setBlock(at, ModBlocks.RADIO.get());
        RadioBlockEntity radio = (RadioBlockEntity) helper.getBlockEntity(at);
        helper.runAfterDelay(1, () -> {
            radio.setOn(true);
            radio.setSealedCode(ScrambleSeal.of(helper.getLevel().getServer()).close(OURS));
            RadioDevice device = BlockRadioRegistry.devices(OpenChannelConfig.DEFAULT_BAND).stream()
                    .filter(one -> one.id().equals(radio.radioId())).findFirst().orElseThrow();
            check(helper, device.code().equals(OURS), "a placed radio listens with its code");
            BlockPos pos = helper.absolutePos(at);
            ItemStack drop = Block.getDrops(helper.getBlockState(at), helper.getLevel(), pos, radio).getFirst();
            RadioBlockEntity again = new RadioBlockEntity(pos, helper.getBlockState(at));
            again.applyComponentsFromItemStack(drop);
            RadioBlockEntity loaded = new RadioBlockEntity(pos, helper.getBlockState(at));
            var registries = helper.getLevel().registryAccess();
            loaded.loadCustomOnly(radio.saveCustomOnly(registries), registries);
            check(helper, radio.sealedCode().equals(again.sealedCode()) && radio.sealedCode().equals(loaded.sealedCode()),
                    "and keeps it when it is broken, placed or saved");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void garbleIsReadyMadeAndKeepsTheEndOfASentence(GameTestHelper helper) {
        short[] all = Garble.samples();
        check(helper, all.length == Garble.FRAME * Garble.FRAMES, "whole frames only");
        int loudest = 0;
        for (short sample : all) loudest = Math.max(loudest, Math.abs(sample));
        check(helper, loudest > 3_000 && loudest < 16_000, "about as loud as a voice: " + loudest);
        List<byte[]> made = List.of(new byte[]{1}, new byte[]{2}, new byte[]{3});
        check(helper, Garble.inPlaceOf(VOICE, made, 4) == made.get(1) && Garble.inPlaceOf(VOICE, made, -1) == made.get(2),
                "it goes round");
        byte[] end = new byte[0];
        check(helper, Garble.inPlaceOf(end, made, 0) == end, "the empty packet that ends a sentence stays");
        check(helper, Garble.inPlaceOf(VOICE, List.of(), 0) == null, "and with none made there is nothing, not the voice");
        helper.succeed();
    }
}
