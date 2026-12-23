package dev.openchannel.rack.modules;

import dev.openchannel.rack.*;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.circuit.AudioStep;
import dev.openchannel.rack.Port;
import dev.openchannel.rack.circuit.Cables;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.registry.ModItems;
import dev.openchannel.station.Station;
import dev.openchannel.station.StationRouting;
import dev.openchannel.station.StationView;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class Transmitter {
    public static final int MOST_STEPS = 64;
    public static final int AUDIO_IN = 0;
    public static final int RF_OUT = 0;
    public static final int RF_IN = 1;

    public enum Status { NO_TRANSMITTER, SWITCHED_OFF, NOT_WIRED, NO_BASE, TOO_CLOSE, ON_AIR }

    public record Route(Status status, @Nullable ModuleNode.Id landlineRack, @Nullable BlockPos base,
                        ModuleChain chain, List<AudioStep> audio) {
        public static final Route NONE = new Route(Status.NO_TRANSMITTER, null, null, ModuleChain.EMPTY, List.of());
        public static final Route OFF = new Route(Status.SWITCHED_OFF, null, null, ModuleChain.EMPTY, List.of());
        public static final Route UNWIRED = new Route(Status.NOT_WIRED, null, null, ModuleChain.EMPTY, List.of());

        public Route {
            audio = List.copyOf(audio);
        }
    }

    private Transmitter() {}

    public static ModuleBehaviour behaviour() {
        return RadioPanel.on(ModuleBehaviour.builder(), "On air", RadioPanel.TRANSMITTER)
                .lamp("Fault", Lamp.Color.RED, 3.75f, 3.6f, (stack, status) -> (status & RadioPanel.FAULT) != 0)
                .surplus()
                .status(Transmitter::statusOf)
                .jack("Audio", RadioPanel.SOCKET_LEFT, RadioPanel.SOCKET_V, AUDIO_IN, 1)
                .jack("RF", RadioPanel.SOCKET_RIGHT, RadioPanel.SOCKET_V, RF_IN, RF_OUT)
                .routing((port, in, config, out) -> {
                    if (port == AUDIO_IN) out.emit(RF_OUT, in);
                })
                .build();
    }

    @Nullable
    public static dev.openchannel.radio.Frequency sendingOn(ServerLevel level, @Nullable ModuleNode.Id transmitter) {
        if (transmitter == null) return null;
        ItemStack stack = RackModuleStore.of(level).moduleAt(transmitter);
        return stack != null && isTransmitter(stack) ? ModuleRadio.frequencyOf(stack) : null;
    }

    public static List<StationRouting.Airing> airings(ServerLevel level, Station station) {
        if (station.site() == null) return List.of();
        List<RackModuleStore.StationPath> paths = RackModuleStore.of(level)
                .stationPaths(station.site().siteId(), station.at());
        List<StationRouting.Airing> out = new ArrayList<>();
        for (int i = 0; i < Math.min(paths.size(), OpenChannelConfig.stationTransmitters()); i++) {
            dev.openchannel.radio.Frequency sending = sendingOn(level, paths.get(i).transmitter());
            StationRouting.Feed feed = feedOf(level, station.site().siteId(), paths.get(i));
            if (sending == null || feed.antennas().isEmpty()) continue;
            out.add(new StationRouting.Airing(station.tunedTo(sending), feed));
        }
        return out;
    }

    private static int statusOf(ServerLevel level, ModuleNode.Id id, ItemStack stack) {
        if (!ModuleRadio.isOn(stack)) return 0;
        return Lamp.WORKING | (reachesTower(level, id, stack) ? RadioPanel.GOOD : RadioPanel.FAULT);
    }

    private static boolean reachesTower(ServerLevel level, ModuleNode.Id id, ItemStack stack) {
        RackModuleStore store = RackModuleStore.of(level);
        Route route = store.routeOf(id);
        UUID site = store.siteOf(id.rack());
        if (route.status() != Status.ON_AIR || route.base() == null || site == null) return false;
        dev.openchannel.radio.Frequency sending = ModuleRadio.frequencyOf(stack);
        return StationView.siteProblem(level, site, route.base()) == null
                && !StationView.lacksDipole(level, route.base(), sending)
                && !StationView.outsideCollinear(level, route.base(), sending)
                && !StationView.offTune(level, route.base(), sending);
    }

    public static boolean isTransmitter(@Nullable ItemStack stack) {
        return stack != null && stack.is(ModItems.TRANSMITTER.get());
    }

    public static Route trace(RackModuleStore store, ModuleNode.Id id) {
        ItemStack transmitter = store.moduleAt(id);
        if (!isTransmitter(transmitter)) return Route.NONE;
        if (!ModuleRadio.isOn(transmitter)) return Route.OFF;
        UUID site = store.siteOf(id.rack());
        if (site == null) return Route.UNWIRED;
        List<Wire> wires = store.wiresOf(site);
        record Leaving(ModuleNode.Id node, Port port, boolean silenced) {}
        Deque<Leaving> queue = new ArrayDeque<>();
        Set<ModuleNode.Id> seen = new HashSet<>();
        List<ItemStack> between = new ArrayList<>();
        seen.add(id);
        queue.add(new Leaving(id, behaviour().output(RF_OUT), false));
        Route best = Route.UNWIRED;
        int steps = 0;
        while (!queue.isEmpty() && steps++ < MOST_STEPS) {
            Leaving from = queue.poll();
            for (Cables.Plug plug : Cables.across(wires, from.node(), from.port(), store::behaviourOf)) {
                if (!plug.module()) continue;
                ModuleNode.Id to = plug.node();
                if (!seen.add(to)) continue;
                ItemStack stack = store.moduleAt(to);
                if (stack == null || !(stack.getItem() instanceof RackModuleItem module)) continue;
                if (Receiver.isReceiver(stack) || Scrambler.isScrambler(stack) || Cipher.isCipher(stack)
                        || Rsa.isRsa(stack) || Interceptor.isInterceptor(stack)) continue;
                if (Diplexer.isDiplexer(stack)) {
                    queue.add(new Leaving(to, module.behaviour().output(Diplexer.COMMON),
                            from.silenced() || store.silenced(site, to, id)));
                    continue;
                }
                if (Duplexer.isDuplexer(stack)) {
                    if (plug.is(to, module.behaviour().output(Duplexer.TX))) {
                        queue.add(new Leaving(to, module.behaviour().output(Duplexer.ANTENNA), from.silenced()));
                    }
                    continue;
                }
                if (Combiner.isCombiner(stack)) {
                    if (plug.port() != null && Combiner.isInput(plug.port().out())) {
                        queue.add(new Leaving(to, module.behaviour().output(Combiner.ANTENNA),
                                from.silenced() || store.silenced(site, to, id)));
                    }
                    continue;
                }
                if (FullBlockRack.isSplitter(stack)
                        && !plug.is(to, module.behaviour().output(FullBlockRack.IN))) {
                    continue;
                }
                if (AntennaTunerModule.isTuner(stack)) {
                    queue.add(new Leaving(to, module.behaviour().output(AntennaTunerModule.ANTENNA),
                            from.silenced()));
                    continue;
                }
                if (LandlineRack.isLandlineRack(stack)) {
                    BlockPos base = LandlineRack.bound(stack);
                    Status status = base == null ? Status.NO_BASE
                            : from.silenced() ? Status.TOO_CLOSE : Status.ON_AIR;
                    Route found = new Route(status, to, base,
                            ModuleChain.of(between), audioOf(between));
                    if (best.status().ordinal() < found.status().ordinal()) best = found;
                    continue;
                }
                between.add(stack);
                for (Port port : module.behaviour().ports()) {
                    if (port.sendsOut()) queue.add(new Leaving(to, port, from.silenced()));
                }
            }
        }
        return best;
    }

    public static List<AudioStep> audioOf(List<ItemStack> stacks) {
        List<AudioStep> out = new ArrayList<>();
        for (ItemStack stack : stacks) {
            if (!(stack.getItem() instanceof RackModuleItem module) || module.behaviour().audio() == null) continue;
            out.add(new AudioStep(BuiltInRegistries.ITEM.getKey(module),
                    ModuleConfig.of(stack, module.behaviour().defaults()).values()));
        }
        return out;
    }

    private static StationRouting.Feed feedOf(ServerLevel level, UUID site, RackModuleStore.StationPath path) {
        ModuleNode.Id id = path.transmitter();
        RackModuleStore store = RackModuleStore.of(level);
        if (!site.equals(store.siteOf(id.rack()))) return StationRouting.Feed.NONE;
        Route route = store.routeOf(id);
        if (route.status() != Status.ON_AIR || route.base() == null) return StationRouting.Feed.NONE;
        UUID antenna = AntennaStore.of(level).idAt(route.base());
        if (antenna == null) return StationRouting.Feed.NONE;
        if (path.before().isEmpty()) {
            return new StationRouting.Feed(Set.of(antenna), route.chain(), route.audio());
        }
        List<ModuleChain.Step> steps = new ArrayList<>(ModuleChain.of(path.before()).steps());
        steps.addAll(route.chain().steps());
        List<AudioStep> audio = new ArrayList<>(audioOf(path.before()));
        audio.addAll(route.audio());
        return new StationRouting.Feed(Set.of(antenna), new ModuleChain(steps), audio,
                ScrambleCode.chained(Scrambler.codesOf(level, path.before())));
    }

    @Nullable
    public static ModuleNode.Id landlineRackOf(ServerLevel level, ModuleNode.Id transmitter) {
        UUID site = RackModuleStore.of(level).siteOf(transmitter.rack());
        if (site == null) return null;
        RackModuleStore store = RackModuleStore.of(level);
        for (Cables.Plug plug : Cables.across(store.wiresOf(site), transmitter, behaviour().output(RF_OUT),
                store::behaviourOf)) {
            if (plug.module()) return plug.node();
        }
        return null;
    }

    public static String label(ModuleNode.Id id) {
        BlockPos at = id.rack();
        return at.getX() + " " + at.getY() + " " + at.getZ() + " #" + (id.bay() + 1);
    }

    public static String landlineRackLabel(ServerLevel level, ModuleNode.Id landlineRack) {
        ItemStack stack = RackModuleStore.of(level).moduleAt(landlineRack);
        BlockPos base = stack == null ? null : LandlineRack.bound(stack);
        AntennaStore.Snapshot snapshot = base == null ? null : AntennaStore.of(level).snapshotOf(base);
        String name = snapshot == null || snapshot.name().isBlank() ? "" : snapshot.name() + " ";
        return name + "(" + label(landlineRack) + ")";
    }

    public static String baseLabel(ServerLevel level, BlockPos base) {
        AntennaStore.Snapshot snapshot = AntennaStore.of(level).snapshotOf(base);
        String name = snapshot == null ? "" : snapshot.name();
        return name.isBlank() ? base.getX() + " " + base.getY() + " " + base.getZ() : name;
    }
}
