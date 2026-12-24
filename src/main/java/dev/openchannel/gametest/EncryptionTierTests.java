package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.RadioBlockEntity;
import dev.openchannel.block.MainframeBlockEntity;
import dev.openchannel.draft.DraftLive;
import dev.openchannel.draft.DraftPayloads;
import dev.openchannel.rack.ModuleSize;
import dev.openchannel.rack.circuit.AudioStep;
import dev.openchannel.rack.modules.Rsa;
import dev.openchannel.rack.modules.Interceptor;
import dev.openchannel.rack.modules.Scrambler;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.radio.ScrambleSeal;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.voice.Garble;
import dev.openchannel.voice.ScrambleAudio;
import dev.openchannel.voice.AudioRouting;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.registry.ModItems;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;
import java.util.List;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EncryptionTierTests {
    private EncryptionTierTests() {}

    @GameTest(template = "empty")
    public static void eachTierHasItsOwnCodeSpace(GameTestHelper helper) {
        ScrambleCode scrambler = ScrambleCode.scrambler(1234);
        ScrambleCode cipher = ScrambleCode.cipher(12345);
        check(helper, scrambler.wheels() == 4 && cipher.wheels() == 5, "scrambler has four wheels, cipher five");
        check(helper, ScrambleCode.CIPHER_MOST == 11_881_375, "cipher has 26^5 codes");
        check(helper, ScrambleCode.cipher(0).digits().equals("AAAAA")
                && ScrambleCode.cipher(1).digits().equals("AAAAB"), "cipher wheels show letters");
        check(helper, scrambler.equals(ScrambleCode.scrambler(1234)) && !scrambler.equals(cipher),
                "the same digits in another tier are a different key");
        check(helper, cipher.opens(ScrambleCode.cipher(12345)) && !cipher.opens(scrambler),
                "a cipher only opens cipher traffic");
        check(helper, cipher.turned(0, 1).tier() == ScrambleCode.CIPHER, "turning a cipher wheel keeps the tier");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theAudioScramblersRoundTrip(GameTestHelper helper) {
        short[] pcm = new short[960];
        for (int i = 0; i < pcm.length; i++) pcm[i] = (short) (Math.sin(i * 0.07) * 20_000);
        ScrambleCode scrambler = ScrambleCode.scrambler(1234);
        short[] scrambled = ScrambleAudio.scramble(pcm, scrambler);
        check(helper, !java.util.Arrays.equals(pcm, scrambled), "the scrambler changes the audio");
        check(helper, java.util.Arrays.equals(ScrambleAudio.unscramble(scrambled, scrambler), pcm),
                "the scrambler audio reverses");
        ScrambleCode cipher = ScrambleCode.cipher(1);
        short[] ciphered = ScrambleAudio.scramble(pcm, cipher);
        check(helper, !java.util.Arrays.equals(scrambled, ciphered), "the cipher is different from the scrambler");
        check(helper, java.util.Arrays.equals(ScrambleAudio.unscramble(ciphered, cipher), pcm),
                "the cipher audio reverses");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void encryptionChainsKeepTheirOrder(GameTestHelper helper) {
        ScrambleCode scrambler = ScrambleCode.scrambler(1234);
        ScrambleCode cipher = ScrambleCode.cipher(1);
        ScrambleCode chain = ScrambleCode.chained(List.of(scrambler, cipher));
        ScrambleCode reversed = ScrambleCode.chained(List.of(cipher, scrambler));
        check(helper, chain.isChain() && chain.chain().size() == 2 && !chain.equals(reversed),
                "the order is part of the chain");
        check(helper, chain.opens(chain) && !chain.opens(reversed)
                && chain.opens(ScrambleCode.chained(List.of(scrambler, cipher))),
                "a receiver chain has to match in order");
        short[] pcm = new short[960];
        for (int i = 0; i < pcm.length; i++) pcm[i] = (short) (Math.sin(i * 0.07) * 20_000);
        short[] once = ScrambleAudio.scramble(pcm, chain);
        check(helper, java.util.Arrays.equals(ScrambleAudio.unscramble(once, chain), pcm),
                "the chained audio reverses in reverse order");
        check(helper, !java.util.Arrays.equals(ScrambleAudio.scramble(pcm, chain),
                ScrambleAudio.scramble(pcm, reversed)), "the two orders sound different");
        var buffer = io.netty.buffer.Unpooled.buffer();
        ScrambleCode.STREAM_CODEC.encode(buffer, chain);
        check(helper, ScrambleCode.STREAM_CODEC.decode(buffer).equals(chain), "a chain survives the wire");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void rsaAudioIsKeyedAndReversible(GameTestHelper helper) {
        ScrambleCode code = ScrambleCode.rsa(java.util.UUID.randomUUID());
        ScrambleCode other = ScrambleCode.rsa(java.util.UUID.randomUUID());
        short[] pcm = new short[960];
        for (int i = 0; i < pcm.length; i++) pcm[i] = (short) (Math.sin(i * 0.07) * 20_000);
        short[] once = ScrambleAudio.scramble(pcm, code);
        check(helper, !java.util.Arrays.equals(once, pcm), "RSA changes the audio");
        check(helper, !java.util.Arrays.equals(once, ScrambleAudio.scramble(pcm, other)),
                "another RSA key produces a different sound");
        check(helper, java.util.Arrays.equals(ScrambleAudio.unscramble(once, code), pcm),
                "the RSA key reverses the audio");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theSealKeepsNumericAndRsaKeysApart(GameTestHelper helper) {
        ScrambleSeal seal = new ScrambleSeal();
        UUID numeric = seal.close(ScrambleCode.cipher(7_654));
        ScrambleCode rsaCode = ScrambleCode.rsa(UUID.randomUUID());
        UUID rsa = seal.close(rsaCode);
        check(helper, seal.open(numeric).equals(ScrambleCode.cipher(7_654)), "the cipher code comes back");
        check(helper, seal.open(rsa).equals(rsaCode), "the RSA key comes back");
        CompoundTag saved = seal.save(new CompoundTag(), helper.getLevel().registryAccess());
        ScrambleSeal loaded = ScrambleSeal.load(saved, helper.getLevel().registryAccess());
        check(helper, loaded.open(rsa).equals(rsaCode), "the RSA key survives a reload");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theNewModulesHaveTheirSizesAndPower(GameTestHelper helper) {
        check(helper, ModItems.CIPHER.get().size() == ModuleSize.HALF, "cipher is half a rack");
        check(helper, ModItems.RSA.get().size() == ModuleSize.HALF, "RSA is half a rack");
        check(helper, ModItems.INTERCEPTOR.get().size() == ModuleSize.HALF, "interceptor is half a rack");
        check(helper, ModItems.CIPHER.get().behaviour().controls().size() == 5, "cipher has five wheels");
        check(helper, ModItems.CIPHER.get().behaviour().watts() == 60.0, "cipher draws 60 W");
        check(helper, ModItems.RSA.get().behaviour().watts() == 250.0, "RSA draws 250 W");
        check(helper, ModItems.INTERCEPTOR.get().behaviour().watts() == 50.0, "interceptor draws 50 W");
        check(helper, ModItems.COMPANDER.get().behaviour().losslessRange() == 0.10
                && ModItems.NOISE_BLANKER.get().behaviour().losslessRange() == 0.20
                && ModItems.DSP.get().behaviour().losslessRange() == 0.50, "range processors cover 10, 20 and 50%");
        check(helper, ModItems.SCRAMBLER.get().behaviour().watts() == 10.0, "scrambler draws 10 W");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aKeyCardPairsTwoRsaModules(GameTestHelper helper) {
        helper.setBlock(new BlockPos(1, 2, 1), ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity first = (RackBlockEntity) helper.getBlockEntity(new BlockPos(1, 2, 1));
        first.insert(0, new ItemStack(ModItems.RSA.get()));
        ItemStack card = new ItemStack(ModItems.RSA_KEY_CARD.get());
        check(helper, Rsa.pair(first, 0, card), "the first module makes a key for the card");
        check(helper, Rsa.hasKey(first.moduleAt(0)) && card.has(ModDataComponents.RSA_KEY.get()),
                "both the module and card hold it");
        helper.setBlock(new BlockPos(3, 2, 1), ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity second = (RackBlockEntity) helper.getBlockEntity(new BlockPos(3, 2, 1));
        second.insert(0, new ItemStack(ModItems.RSA.get()));
        check(helper, Rsa.pair(second, 0, card), "the card loads the second module");
        check(helper, Rsa.codeOf(helper.getLevel().getServer(), first.moduleAt(0))
                        .equals(Rsa.codeOf(helper.getLevel().getServer(), second.moduleAt(0))),
                "the modules now share a key");
        first.refreshPanels();
        second.refreshPanels();
        check(helper, Rsa.isPaired(helper.getLevel(), new dev.openchannel.rack.circuit.ModuleNode.Id(first.getBlockPos(), 0),
                        first.moduleAt(0))
                        && Rsa.isPaired(helper.getLevel(), new dev.openchannel.rack.circuit.ModuleNode.Id(second.getBlockPos(), 0),
                        second.moduleAt(0)),
                "both modules see their pair");
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void encryptionModulesBillTheirDrawToTheMainframe(GameTestHelper helper) {
        BlockPos cabinet = new BlockPos(1, 1, 1);
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        helper.setBlock(cabinet.above(), ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(cabinet.above());
        rack.insert(0, new ItemStack(ModItems.CIPHER.get()));
        rack.insert(2, new ItemStack(ModItems.INTERCEPTOR.get()));
        helper.runAfterDelay(5, () -> {
            MainframeBlockEntity mainframe = (MainframeBlockEntity) helper.getBlockEntity(cabinet);
            check(helper, Math.abs(mainframe.requestedWatts() - 410.0) < 1e-6,
                    "mainframe pays 200 W, 100 W rack, 60 W cipher and 50 W interceptor: "
                            + mainframe.requestedWatts());
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void anInterceptorCanGiveBackACrackedCode(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 1);
        helper.setBlock(at, ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(at);
        rack.insert(0, new ItemStack(ModItems.INTERCEPTOR.get()));
        ScrambleCode source = ScrambleCode.scrambler(4321);
        ScrambleSeal seal = ScrambleSeal.of(helper.getLevel().getServer());
        UUID token = seal.close(source);
        CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, rack.moduleAt(0), tag -> {
            tag.putUUID("target", token);
            tag.putUUID("cracked", token);
            tag.putInt("tier", ScrambleCode.SCRAMBLER);
            tag.putInt("most", 10_000);
            tag.putInt("attempts", 10_000);
        });
        check(helper, source.equals(Interceptor.crackedCode(helper.getLevel().getServer(), rack.moduleAt(0))),
                "the cracked token opens back to the source code");
        check(helper, Scrambler.codesOf(helper.getLevel(), List.of(rack.moduleAt(0))).contains(source),
                "and the module's decoder list contains it");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theInterceptorSearchesACodeSpace(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 1);
        helper.setBlock(at, ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(at);
        rack.insert(0, new ItemStack(ModItems.INTERCEPTOR.get()));
        ScrambleCode source = ScrambleCode.scrambler(7);
        for (int attempt = 0; attempt < 4; attempt++) Interceptor.step(rack, 0, source);
        check(helper, Interceptor.crackedCode(helper.getLevel().getServer(), rack.moduleAt(0)) == null,
                "it is still searching early on");
        for (int attempt = 0; attempt < 200; attempt++) Interceptor.step(rack, 0, source);
        check(helper, source.equals(Interceptor.crackedCode(helper.getLevel().getServer(), rack.moduleAt(0))),
                "it reaches the source code after enough attempts");
        helper.succeed();
    }

    @GameTest(template = "tall", timeoutTicks = 100)
    public static void theInterceptorShowsHowFarItIs(GameTestHelper helper) {
        BlockPos cabinet = new BlockPos(1, 1, 1);
        Checks.mainframe(helper, cabinet);
        helper.setBlock(cabinet.above(), ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(cabinet.above());
        rack.insert(2, new ItemStack(ModItems.INTERCEPTOR.get()));
        helper.runAfterDelay(10, () -> {
            interceptorShows(helper, rack, 0, 0, "NO SIGNAL");
            ScrambleCode source = ScrambleCode.scrambler(7);
            Interceptor.step(rack, 2, source);
            interceptorShows(helper, rack, 0, Interceptor.SEARCHING, "SEARCHING 0%");
            for (int i = 0; i < 66; i++) Interceptor.step(rack, 2, source);
            interceptorShows(helper, rack, 4, Interceptor.SEARCHING, "SEARCHING 42%");
            for (int i = 0; i < 89; i++) Interceptor.step(rack, 2, source);
            interceptorShows(helper, rack, 9, Interceptor.SEARCHING, "SEARCHING 99%");
            for (int i = 0; i < 2; i++) Interceptor.step(rack, 2, source);
            interceptorShows(helper, rack, Interceptor.PROGRESS_LAMPS, Interceptor.OPEN, "OPEN 0007");
            for (ScrambleCode quiet : new ScrambleCode[]{null, ScrambleCode.NONE}) {
                Interceptor.step(rack, 2, quiet);
                interceptorShows(helper, rack, 0, 0, "LAST 0007");
            }
            Interceptor.step(rack, 2, source);
            interceptorShows(helper, rack, 0, Interceptor.SEARCHING, "LAST 0007");
            Interceptor.step(rack, 2, ScrambleCode.scrambler(8));
            interceptorShows(helper, rack, 0, Interceptor.SEARCHING, "SEARCHING 0%");
            Interceptor.step(rack, 2, null);
            interceptorShows(helper, rack, 0, 0, "NO SIGNAL");
            ScrambleCode letters = ScrambleCode.cipher(27);
            UUID token = ScrambleSeal.of(helper.getLevel().getServer()).close(letters);
            CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, rack.moduleAt(2), tag -> {
                tag.putUUID("target", token);
                tag.putUUID("cracked", token);
                tag.putInt("tier", ScrambleCode.CIPHER);
                tag.putInt("most", ScrambleCode.CIPHER_MOST + 1);
                tag.putInt("attempts", ScrambleCode.CIPHER_MOST + 1);
            });
            Interceptor.step(rack, 2, letters);
            interceptorShows(helper, rack, Interceptor.PROGRESS_LAMPS, Interceptor.OPEN, "OPEN AAABB");
            for (int i = 0; i < 9; i++) Interceptor.step(rack, 2, ScrambleCode.rsa(UUID.randomUUID()));
            interceptorShows(helper, rack, 0, Interceptor.SEARCHING, "RSA");
            helper.succeed();
        });
    }

    private static void interceptorShows(GameTestHelper helper, RackBlockEntity rack, int lit, int state, String text) {
        rack.refreshPanels();
        int status = rack.statusOf(2);
        ItemStack stack = rack.moduleAt(2);
        var lamps = ModItems.INTERCEPTOR.get().behaviour().lamps();
        long amber = lamps.stream().filter(lamp -> lamp.name().startsWith("Progress") && lamp.lit(stack, status)).count();
        check(helper, amber == lit && Interceptor.progressOf(status) == lit, text + " lights " + lit + ": " + amber);
        for (int i = 0; i < Interceptor.PROGRESS_LAMPS; i++) {
            check(helper, lamps.get(i).lit(stack, status) == i < lit, text + " fills from the left: " + (i + 1));
        }
        check(helper, dev.openchannel.rack.Lamp.working(status)
                && (status & (Interceptor.OPEN | Interceptor.SEARCHING)) == state, text + " state lamp: " + status);
        check(helper, rack.readoutOf(2).getFirst().getString().equals(text), "the paper says " + rack.readoutOf(2));
        for (int bay : new int[]{0, 3}) check(helper, rack.statusOf(bay) == 0, "bay " + bay + " stays dark");
    }

    @GameTest(template = "empty")
    public static void aDspMakesANearLinkLossless(GameTestHelper helper) {
        UUID listener = UUID.randomUUID();
        RadioNetwork.RadioDevice radio = new RadioNetwork.RadioDevice(UUID.randomUUID(), listener, Level.OVERWORLD,
                Vec3.ZERO, Frequency.ofHundredths(9_800), true, true);
        RadioNetwork.Snapshot snapshot = RadioNetwork.Snapshot.of(List.of(radio), List.of(),
                SignalModel.forRange(256, 12));
        AudioStep step = new AudioStep(BuiltInRegistries.ITEM.getKey(ModItems.DSP.get()), new CompoundTag());
        RadioNetwork.Link plain = new RadioNetwork.Link(radio, 0.55f, 1f, List.of(), 0f, ScrambleCode.NONE);
        RadioNetwork.Link processed = new RadioNetwork.Link(radio, 0.55f, 1f, List.of(step), 0f, ScrambleCode.NONE);
        check(helper, AudioRouting.fromLinks(snapshot, List.of(plain), UUID.randomUUID(), 48).inEar().get(listener)
                < 1f, "without a processor it still has static");
        check(helper, AudioRouting.fromLinks(snapshot, List.of(processed), UUID.randomUUID(), 48).inEar().get(listener)
                == 1f, "the 50% processor reaches this 48%-range link");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void liveDraftRadiosSurviveTheWire(GameTestHelper helper) {
        DraftLive live = new DraftLive(12, -30, "Studio", DraftLive.Kind.STATION, "ON AIR", true);
        DraftPayloads.Plan plan = new DraftPayloads.Plan(new BlockPos(1, 2, 3), List.of(), true, List.of(live));
        var buffer = io.netty.buffer.Unpooled.buffer();
        DraftPayloads.Plan.STREAM_CODEC.encode(buffer, plan);
        check(helper, plan.equals(DraftPayloads.Plan.STREAM_CODEC.decode(buffer)) && !buffer.isReadable(),
                "live radios and stations survive the plan packet");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void everyTierHasItsOwnReadyMadeGarble(GameTestHelper helper) {
        short[] scrambler = Garble.samples(ScrambleCode.SCRAMBLER), cipher = Garble.samples(ScrambleCode.CIPHER),
                rsa = Garble.samples(ScrambleCode.RSA);
        check(helper, java.util.Arrays.equals(scrambler, Garble.samples()), "the scrambler keeps its garble");
        check(helper, !java.util.Arrays.equals(scrambler, cipher) && !java.util.Arrays.equals(cipher, rsa),
                "the others sound different");
        double loud = Garble.loudness(scrambler);
        check(helper, Garble.loudness(cipher) < loud * 1.05 && Garble.loudness(rsa) < loud * 1.05
                && Garble.loudness(rsa) > loud * 0.8, "and none is louder: " + Garble.loudness(rsa) + " of " + loud);
        check(helper, Garble.tierOf(ScrambleCode.chained(List.of(ScrambleCode.scrambler(1), ScrambleCode.cipher(1))))
                == ScrambleCode.CIPHER && Garble.tierOf(null) == ScrambleCode.SCRAMBLER, "a chain sounds like its last one");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void codesFromBeforeTheTiersStillOpen(GameTestHelper helper) throws Exception {
        byte[] key = new byte[16];
        new java.util.Random(7).nextBytes(key);
        CompoundTag saved = new CompoundTag();
        saved.putByteArray("key", key);
        ScrambleSeal seal = ScrambleSeal.load(saved, helper.getLevel().registryAccess());
        javax.crypto.Cipher aes = javax.crypto.Cipher.getInstance("AES/ECB/NoPadding");
        aes.init(javax.crypto.Cipher.ENCRYPT_MODE, new javax.crypto.spec.SecretKeySpec(key, "AES"));
        for (int code : new int[]{1, 1_234, 9_999}) {
            var plain = java.nio.ByteBuffer.allocate(16).putLong(99).putInt(0x0C5C4A3B).putInt(code);
            var old = java.nio.ByteBuffer.wrap(aes.doFinal(plain.array()));
            ScrambleCode opened = seal.open(new UUID(old.getLong(), old.getLong()));
            check(helper, opened.equals(ScrambleCode.scrambler(code)), "an old " + code + " is still set: " + opened.digits());
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aChainFromAPacketHasALimit(GameTestHelper helper) {
        for (int count : new int[]{0, -1, ScrambleCode.MOST_CHAINED + 1, Integer.MAX_VALUE}) {
            var buffer = io.netty.buffer.Unpooled.buffer();
            buffer.writeByte(ScrambleCode.CHAIN);
            net.minecraft.network.codec.ByteBufCodecs.VAR_INT.encode(buffer, count);
            check(helper, refused(buffer), "a chain of " + count + " is refused");
        }
        var nested = io.netty.buffer.Unpooled.buffer();
        for (int i = 0; i < 1_000; i++) nested.writeByte(ScrambleCode.CHAIN).writeByte(1);
        check(helper, refused(nested), "and so is a chain in a chain");
        helper.succeed();
    }

    private static boolean refused(io.netty.buffer.ByteBuf buffer) {
        try {
            ScrambleCode.STREAM_CODEC.decode(buffer);
            return false;
        } catch (io.netty.handler.codec.DecoderException expected) {
            return true;
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theMapOnlyShowsYourOwnRadiosAndStations(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 2, 1), studio = new BlockPos(3, 2, 3);
        UUID owner = UUID.randomUUID(), stranger = UUID.randomUUID();
        helper.setBlock(at, ModBlocks.RADIO.get());
        RadioBlockEntity radio = (RadioBlockEntity) helper.getBlockEntity(at);
        radio.setOn(true);
        radio.placedBy(owner);
        helper.setBlock(studio, ModBlocks.STATION.get());
        BlockPos real = helper.absolutePos(at), station = helper.absolutePos(studio);
        helper.succeedWhen(() -> {
            check(helper, shown(helper, owner, real), "whoever placed the radio sees it");
            check(helper, !shown(helper, stranger, real), "nobody else does");
            check(helper, !shown(helper, owner, station) && !shown(helper, stranger, station),
                    "a station on nobody's site is on nobody's map");
            check(helper, !radio.getUpdateTag(helper.getLevel().registryAccess()).contains("owner"),
                    "and players are not told who owns it");
        });
    }

    private static boolean shown(GameTestHelper helper, UUID player, BlockPos at) {
        return DraftPayloads.live(helper.getLevel(), player).stream()
                .anyMatch(one -> one.x() == at.getX() && one.z() == at.getZ());
    }
}
