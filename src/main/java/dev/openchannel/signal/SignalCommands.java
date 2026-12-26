package dev.openchannel.signal;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import dev.openchannel.block.AntennaUpkeep;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.network.SignalFilterPayload;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.Repeaters;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.SoundMode;
import dev.openchannel.signal.SignalReports.FilterUpdate;
import dev.openchannel.voice.AudioRouting;
import dev.openchannel.voice.OpenChannelVoicePlugin;
import dev.openchannel.voice.TestTone;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.ColumnPosArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

public final class SignalCommands {
    private static final Set<UUID> TONE_PLAYING = ConcurrentHashMap.newKeySet();

    private SignalCommands() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SignalCommands::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> TONE_PLAYING.clear());
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> ground = Commands.literal("ground")
                .executes(context -> report(context.getSource(),
                        (int) Math.floor(context.getSource().getPosition().x),
                        (int) Math.floor(context.getSource().getPosition().z)))
                .then(Commands.argument("column", ColumnPosArgument.columnPos()).executes(context -> {
                    var column = ColumnPosArgument.getColumnPos(context, "column");
                    return report(context.getSource(), column.x(), column.z());
                }));
        LiteralArgumentBuilder<CommandSourceStack> link = Commands.literal("link")
                .then(Commands.argument("player", EntityArgument.player()).executes(context ->
                        reportLink(context.getSource(), EntityArgument.getPlayer(context, "player"))));
        LiteralArgumentBuilder<CommandSourceStack> voice = Commands.literal("voice")
                .executes(context -> reportVoice(context.getSource(), context.getSource().getPlayerOrException()))
                .then(Commands.argument("player", EntityArgument.player()).executes(context ->
                        reportVoice(context.getSource(), EntityArgument.getPlayer(context, "player"))));
        LiteralArgumentBuilder<CommandSourceStack> tone = Commands.literal("tone")
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(context -> playTone(context.getSource(), EntityArgument.getPlayer(context, "player"), SoundMode.FM))
                        .then(Commands.literal("am").executes(context ->
                                playTone(context.getSource(), EntityArgument.getPlayer(context, "player"), SoundMode.AM)))
                        .then(Commands.literal("fm").executes(context ->
                                playTone(context.getSource(), EntityArgument.getPlayer(context, "player"), SoundMode.FM))));
        LiteralArgumentBuilder<CommandSourceStack> support = Commands.literal("support")
                .executes(context -> {
                    say(context.getSource(), supportText(OpenChannelConfig.LATTICE_NEEDS_SUPPORT.get()));
                    return 1;
                })
                .then(Commands.literal("on").executes(context -> setSupport(context.getSource(), true)))
                .then(Commands.literal("off").executes(context -> setSupport(context.getSource(), false)));
        event.getDispatcher().register(Commands.literal("openchannel")
                .requires(source -> source.hasPermission(2))
                .then(ground)
                .then(link)
                .then(voice)
                .then(tone)
                .then(support));
    }

    private static int setSupport(CommandSourceStack source, boolean needed) {
        OpenChannelConfig.LATTICE_NEEDS_SUPPORT.set(needed);
        OpenChannelConfig.LATTICE_NEEDS_SUPPORT.save();
        AntennaUpkeep.measureTowers(source.getServer());
        source.sendSuccess(() -> Component.literal(supportText(needed)), true);
        return 1;
    }

    private static String supportText(boolean needed) {
        return needed ? "Towers need support above " + OpenChannelConfig.latticeFreeRise() + " blocks"
                : "Towers don't need support";
    }

    private static int report(CommandSourceStack source, int x, int z) {
        ServerLevel level = source.getLevel();
        TerrainMemory memory = WorldTerrain.of(level);
        boolean loaded = level.getChunkSource().getChunkNow(x >> 4, z >> 4) != null;
        int live = BlockSource.of(level).surface(x, z);
        int stored = memory == null ? BlockSource.UNKNOWN : memory.height(x, z);
        source.sendSuccess(() -> Component.literal(describe(x, z, loaded, live, stored, memory)), false);
        return 1;
    }

    private static String describe(int x, int z, boolean loaded, int live, int stored, TerrainMemory memory) {
        StringBuilder text = new StringBuilder();
        text.append("Ground at ").append(x).append(", ").append(z)
                .append(" (chunk ").append(new ChunkPos(x >> 4, z >> 4)).append(loaded ? ", loaded" : ", not loaded")
                .append("): ");
        text.append(loaded ? "really at y=" + live : "not loaded, so read from the store");
        if (memory == null) {
            text.append("; remembering the ground is turned off");
        } else {
            text.append("; stored ").append(height(stored))
                    .append(" in cells of ").append(memory.cellBlocks()).append(" blocks");
            if (stored == BlockSource.UNKNOWN) text.append(" (being fetched; ask again in a moment)");
            else if (loaded && stored != live) {
                text.append(" (the highest ground in the cell, ").append(stored - live).append(" above this column)");
            }
        }
        return text.toString();
    }

    private static String height(int value) {
        return value == BlockSource.UNKNOWN ? "nothing yet"
                : value == BlockSource.NO_SURFACE ? "no sky in this dimension" : "y=" + value;
    }

    private static int reportVoice(CommandSourceStack source, ServerPlayer target) {
        VoicechatServerApi api = OpenChannelVoicePlugin.serverApi();
        if (api == null) {
            say(source, "Voice chat server is not running");
            return 0;
        }
        ServerPlayer me = source.getPlayer();
        say(source, "Voice chat for " + target.getName().getString() + ": " + voiceState(api, target));
        if (me == null) {
            say(source, "Radio route: the server console has no held radio");
            return 1;
        }
        if (!me.getUUID().equals(target.getUUID())) {
            say(source, "Voice chat for " + me.getName().getString() + ": " + voiceState(api, me));
        }
        AudioRouting.Plan plan = AudioRouting.planFor(RadioNetwork.snapshot(), me.getUUID(), api.getVoiceChatDistance());
        if (plan.isEmpty()) {
            say(source, "Radio route: no transmitting radio links from you");
            return 1;
        }
        UUID targetId = target.getUUID();
        Float inEar = plan.inEar().get(targetId);
        if (inEar != null) {
            say(source, "Radio route: " + target.getName().getString() + " hears you in-ear, "
                    + percent(inEar) + ", " + modeName(plan.inEarSound().get(targetId))
                    + ", pitch " + pitch(plan.inEarPitch().get(targetId)) + garbled(plan.inEarGarbled().contains(targetId)));
            return 1;
        }
        boolean routed = false;
        for (AudioRouting.SpeakerOutput speaker : plan.speakers()) {
            if (!speaker.listeners().contains(targetId)) continue;
            routed = true;
            Vec3 at = speaker.position();
            say(source, "Radio route: " + target.getName().getString() + " hears a placed radio at "
                    + Mth.floor(at.x) + " " + Mth.floor(at.y) + " " + Mth.floor(at.z) + ", "
                    + percent(speaker.quality()) + ", " + modeName(speaker.sound())
                    + ", pitch " + pitch(speaker.pitch()) + garbled(speaker.garbled()));
        }
        if (!routed) {
            say(source, "Radio route: " + target.getName().getString() + " is not in your current radio route");
        }
        return 1;
    }

    private static String garbled(boolean garbled) {
        return garbled ? ", only as garble (another scrambler code)" : "";
    }

    private static int playTone(CommandSourceStack source, ServerPlayer target, SoundMode mode) {
        VoicechatServerApi api = OpenChannelVoicePlugin.serverApi();
        if (api == null) {
            source.sendFailure(Component.literal("Voice chat server is not running"));
            return 0;
        }
        if (usable(api, target) == null) {
            source.sendFailure(Component.literal(target.getName().getString() + " is not connected to voice chat"));
            return 0;
        }
        if (!TONE_PLAYING.add(target.getUUID())) {
            source.sendFailure(Component.literal("A test tone is already playing to " + target.getName().getString()));
            return 0;
        }
        PacketDistributor.sendToPlayer(target,
                new SignalFilterPayload(List.of(new FilterUpdate(TestTone.CHANNEL, mode.ordinal()))));
        say(source, "Playing a " + mode.name() + " test tone to " + target.getName().getString());
        MinecraftServer server = source.getServer();
        CompletableFuture.delayedExecutor(400, TimeUnit.MILLISECONDS).execute(() -> server.execute(() -> {
            if (!server.isRunning()) {
                TONE_PLAYING.remove(target.getUUID());
                return;
            }
            VoicechatServerApi current = OpenChannelVoicePlugin.serverApi();
            ServerPlayer player = server.getPlayerList().getPlayer(target.getUUID());
            VoicechatConnection connection = current == null || player == null ? null : usable(current, player);
            if (connection == null || !TestTone.play(current, connection, player.serverLevel(),
                    () -> TONE_PLAYING.remove(target.getUUID()))) {
                TONE_PLAYING.remove(target.getUUID());
            }
        }));
        return 1;
    }

    @Nullable
    private static VoicechatConnection usable(VoicechatServerApi api, ServerPlayer player) {
        VoicechatConnection connection = api.getConnectionOf(player.getUUID());
        return connection == null || !connection.isConnected() || connection.isDisabled() ? null : connection;
    }

    private static String voiceState(VoicechatServerApi api, ServerPlayer player) {
        VoicechatConnection connection = api.getConnectionOf(player.getUUID());
        if (connection == null || !connection.isConnected()) return "not connected";
        if (connection.isDisabled()) return "connected but disabled";
        return "connected";
    }

    private static String modeName(@Nullable SoundMode sound) {
        return (sound == null ? SoundMode.FM : sound).name();
    }

    private static String pitch(Float pitch) {
        return String.format("%.3f", pitch == null ? 1f : pitch);
    }

    private static int reportLink(CommandSourceStack source, ServerPlayer other) throws CommandSyntaxException {
        ServerPlayer me = source.getPlayerOrException();
        if (!me.level().dimension().equals(other.level().dimension())) {
            source.sendFailure(Component.literal("You are not in the same world as " + other.getName().getString()));
            return 0;
        }
        ServerLevel level = source.getLevel();
        BlockSource blocks = BlockSource.of(level, WorldTerrain.of(level));
        BlockLoss materials = new BlockLoss(OpenChannelConfig.blockMaterials());
        PathLossCache.Settings settings = OpenChannelConfig.pathLossSettings();
        SignalModel signal = OpenChannelConfig.signalModel();
        BuildingTrace.Budget budget = new BuildingTrace.Budget(Integer.MAX_VALUE);

        Vec3 a = me.getEyePosition(), b = other.getEyePosition();
        float cap = (float) signal.obstructionRangeDb() + 1f;
        WaysOut waysOut = new WaysOut();
        Escape mine = waysOut.at(blocks, materials, a, b, settings.escape(), cap, budget, 0L);
        Escape theirs = waysOut.at(blocks, materials, b, a, settings.escape(), cap, budget, 0L);
        PathLossCache.Settings everyDb = settings.withoutScatterFloor();
        float straight = PathTrace.lossDb(blocks, materials, a, b, everyDb, cap, budget, Escape.open(a),
                Escape.open(b));
        float best = PathTrace.lossDb(blocks, materials, a, b, settings, cap, budget, mine, theirs);
        float everything = PathTrace.lossDb(blocks, materials, a, b, everyDb, cap, budget, mine, theirs);
        double margin = signal.marginDb(a, b, 0);

        say(source, "Link to " + other.getName().getString() + ": " + round(a.distanceTo(b)) + " blocks apart");
        say(source, "  open ground: " + round(margin) + " dB to spare, " + percent(signal.quality(margin)));
        say(source, "  you: " + describe(blocks, a, mine, waysOut.mouthsAt(a)));
        say(source, "  " + other.getName().getString() + ": " + describe(blocks, b, theirs, waysOut.mouthsAt(b)));
        say(source, "  straight at each other: " + round(straight) + " dB");
        if (everything < straight - 0.05f) {
            say(source, "  out through the openings: " + round(everything) + " dB");
        }
        String floored = everything > best + 0.05f
                ? round(best) + " dB after the scattering floor (" + round(everything) + " before it)"
                : round(best) + " dB";
        say(source, "  in the way: " + floored + ", " + percent(signal.throughFactor(best)) + " of it gets past");
        float direct = signal.quality(a, b, best);
        say(source, "  heard at " + percent(direct) + " (" + budget.reads() + " blocks read)");
        reportMasts(source, level, me, a, b, direct);
        reportRepeaters(source, level, me, other);
        return 1;
    }

    private static void reportMasts(CommandSourceStack source, ServerLevel level, ServerPlayer me, Vec3 a, Vec3 b,
                                    float direct) {
        Relay relay = RadioNetwork.snapshot().relays().get(level.dimension());
        if (relay == null || relay.isEmpty()) {
            say(source, "  masts: none standing in this world");
            return;
        }
        RadioNetwork.RadioDevice mine = tunedTo(me);
        if (mine == null) {
            say(source, "  masts: " + relay.size() + " standing; hold a radio to see what they do for its frequency");
            return;
        }
        Frequency frequency = mine.frequency();
        LinkLosses losses = RadioNetwork.snapshot().losses();
        Relay.Route route = relay.routeTo(List.of(a), frequency, b,
                mast -> losses.entryLossDb(mine, mast), mast -> 0.0);
        if (route.carries()) {
            Antenna first = route.through().get(0);
            float onTo = losses.entryLossDb(mine, first);
            if (onTo > 0.05f) {
                say(source, "  getting on to " + (first.name().isBlank() ? "the first mast" : first.name())
                        + " costs " + round(onTo) + " dB of ground and walls");
            }
        }
        if (!route.carries()) {
        say(source, "  masts on " + BandPlan.DEFAULT.display(frequency) + ": none of them carry it this far");
            return;
        }
        int hops = Math.max(0, route.through().size() - 1);
        say(source, "  masts on " + BandPlan.DEFAULT.display(frequency) + ": " + percent(route.quality()) + " through "
                + route.through().size() + " antenna" + (route.through().size() == 1 ? "" : "s")
                + " (" + hops + " hop" + (hops == 1 ? "" : "s") + ")");
        for (Antenna one : route.through()) {
            String name = one.name().isBlank() ? "unnamed" : one.name();
            say(source, "    " + name + " at " + Mth.floor(one.controller().x) + " "
                    + Mth.floor(one.controller().y) + " " + Mth.floor(one.controller().z) + ", mast "
                    + one.mastBlocks() + ", " + one.role().name().toLowerCase(java.util.Locale.ROOT));
        }
        String verdict = route.quality() > direct + 0.005f ? "better than talking directly"
                : route.quality() < direct - 0.005f ? "worse than talking directly, so the radios use the straight line"
                : "no better than talking directly";
        say(source, "    " + verdict);
    }

    private static void reportRepeaters(CommandSourceStack source, ServerLevel level, ServerPlayer me,
                                        ServerPlayer other) {
        RadioNetwork.Snapshot snapshot = RadioNetwork.snapshot();
        Relay relay = snapshot.relays().get(level.dimension());
        RadioNetwork.RadioDevice mine = tunedTo(me);
        if (relay == null || relay.circuits().translators().isEmpty() || mine == null) return;
        VoicechatServerApi api = OpenChannelVoicePlugin.serverApi();
        double hearing = api == null ? 48.0 : api.getVoiceChatDistance();
        Relay.Reach reach = relay.reachWithPath(List.of(mine.position()), mine.frequency(),
                mast -> snapshot.losses().entryLossDb(mine, mast) - mine.gainDb());
        List<Repeaters.Carry<UUID>> carried = Repeaters.carry(relay, List.of(
                new Repeaters.Start<>(me.getUUID(), mine.frequency(), reach, 1f, List.of())));
        List<String> lines = describeRepeaters(snapshot, relay, level.dimension(), carried, radio ->
                other.getUUID().equals(radio.holder()) && !me.getUUID().equals(radio.holder())
                        || radio.holder() == null
                        && radio.position().distanceToSqr(other.position()) <= hearing * hearing);
        say(source, "  repeaters from " + BandPlan.DEFAULT.display(mine.frequency()) + ":");
        for (String line : lines) say(source, "    " + line);
    }

    public static List<String> describeRepeaters(RadioNetwork.Snapshot snapshot, Relay relay,
                                                 ResourceKey<Level> dimension, List<Repeaters.Carry<UUID>> carried,
                                                 java.util.function.Predicate<RadioNetwork.RadioDevice> wanted) {
        if (carried.isEmpty()) return List.of("none of them hear you");
        Repeaters.Carry<UUID> last = null;
        RadioNetwork.Link best = null;
        for (Repeaters.Carry<UUID> carry : carried) {
            for (RadioNetwork.Link link : Repeaters.links(snapshot, relay, dimension, carry)) {
                if (!wanted.test(link.receiver())) continue;
                if (best != null && link.quality() <= best.quality()) continue;
                best = link;
                last = carry;
            }
        }
        List<String> lines = new ArrayList<>();
        if (last == null) lines.add("no radio there hears them, but these carry you:");
        for (Repeaters.Carry<UUID> step : last == null ? carried : last.way()) {
            var at = step.repeater().receiver().rack();
            lines.add(BandPlan.DEFAULT.display(step.repeater().hears()) + " to "
                    + BandPlan.DEFAULT.display(step.repeater().sends()) + " at " + at.getX() + " " + at.getY() + " "
                    + at.getZ() + ", hears you at " + percent(step.heard()));
        }
        if (best != null) {
            lines.add("then the radio on " + BandPlan.DEFAULT.display(best.receiver().frequency()) + " at "
                    + percent(best.quality()));
        }
        return lines;
    }

    @Nullable
    private static RadioNetwork.RadioDevice tunedTo(ServerPlayer player) {
        for (RadioNetwork.RadioDevice device : RadioNetwork.snapshot().byHolder()
                .getOrDefault(player.getUUID(), List.of())) {
            if (device.transmits()) return device;
        }
        return null;
    }

    private static String describe(BlockSource blocks, Vec3 radio, Escape escape, int mouths) {
        int surface = blocks.surface(Mth.floor(radio.x), Mth.floor(radio.z));
        int over = surface == BlockSource.UNKNOWN || surface == BlockSource.NO_SURFACE
                ? 0 : surface - Mth.floor(radio.y) - 1;
        if (over <= 0) return "in the open";
        String cover = over + " block" + (over == 1 ? "" : "s") + " of ground overhead";
        if (!escape.moved()) return cover + ", and no way out found: through the blocks";
        String holes = mouths <= 1 ? "" : " (of " + mouths + " ways out of this cave)";
        return cover + ", signal gets out at " + Mth.floor(escape.at().x) + " " + Mth.floor(escape.at().y) + " "
                + Mth.floor(escape.at().z) + " for " + round(escape.lossDb()) + " dB" + holes;
    }

    private static void say(CommandSourceStack source, String line) {
        source.sendSuccess(() -> Component.literal(line), false);
    }

    private static String round(double value) {
        return String.format("%.1f", value);
    }

    private static String percent(float quality) {
        return Math.round(quality * 100) + "%";
    }
}
