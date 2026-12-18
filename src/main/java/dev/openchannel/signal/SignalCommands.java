package dev.openchannel.signal;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.ColumnPosArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class SignalCommands {
    private SignalCommands() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SignalCommands::onRegisterCommands);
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
        event.getDispatcher().register(Commands.literal("openchannel")
                .requires(source -> source.hasPermission(2))
                .then(ground)
                .then(link));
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
                    + one.mastBlocks() + ", " + one.mode().name().toLowerCase(java.util.Locale.ROOT));
        }
        String verdict = route.quality() > direct + 0.005f ? "better than talking directly"
                : route.quality() < direct - 0.005f ? "worse than talking directly, so the radios use the straight line"
                : "no better than talking directly";
        say(source, "    " + verdict);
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
