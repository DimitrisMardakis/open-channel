package dev.openchannel.rack.modules;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.*;
import dev.openchannel.rack.circuit.AudioStep;
import dev.openchannel.rack.Port;
import dev.openchannel.rack.circuit.Cables;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.circuit.Wire;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.registry.ModItems;
import dev.openchannel.station.Station;
import dev.openchannel.station.StationRouting;
import dev.openchannel.station.StationStore;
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
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class Transmitter {
    public static final int MOST_STEPS = 64;
    public static final int AUDIO_IN = 0;
    public static final int RF_OUT = 0;
    public static final int RF_IN = 1;

    public enum Status { NO_TRANSMITTER, NOT_WIRED, NO_BASE, ON_AIR }

    public enum Result { DONE, NOT_TRANSMITTER, NOT_CONTROLLER, NO_SITE, WRONG_SITE, TAKEN, NOT_BOUND }

    public record Route(Status status, @Nullable ModuleNode.Id controller, @Nullable BlockPos base,
                        ModuleChain chain, List<AudioStep> audio) {
        public static final Route NONE = new Route(Status.NO_TRANSMITTER, null, null, ModuleChain.EMPTY, List.of());
        public static final Route UNWIRED = new Route(Status.NOT_WIRED, null, null, ModuleChain.EMPTY, List.of());

        public Route {
            audio = List.copyOf(audio);
        }
    }

    private Transmitter() {}

    public static ModuleBehaviour behaviour() {
        return ModuleBehaviour.builder()
                .jack("Audio", 3f, 3.5f, AUDIO_IN, 1)
                .jack("RF", 13f, 3.5f, RF_IN, RF_OUT)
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

    public static dev.openchannel.station.Station onAir(ServerLevel level, dev.openchannel.station.Station station) {
        dev.openchannel.radio.Frequency sending = sendingOn(level, station.transmitter());
        return sending == null ? station : station.tunedTo(sending);
    }

    public static boolean isTransmitter(@Nullable ItemStack stack) {
        return stack != null && stack.is(ModItems.TRANSMITTER.get());
    }

    public static Route trace(RackModuleStore store, ModuleNode.Id id) {
        if (!isTransmitter(store.moduleAt(id))) return Route.NONE;
        UUID site = store.siteOf(id.rack());
        if (site == null) return Route.UNWIRED;
        List<Wire> wires = store.wiresOf(site);
        record Leaving(ModuleNode.Id node, Port port) {}
        Deque<Leaving> queue = new ArrayDeque<>();
        Set<ModuleNode.Id> seen = new HashSet<>();
        List<ItemStack> between = new ArrayList<>();
        seen.add(id);
        queue.add(new Leaving(id, behaviour().output(RF_OUT)));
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
                if (Receiver.isReceiver(stack)) continue;
                if (Diplexer.isDiplexer(stack)) {
                    queue.add(new Leaving(to, module.behaviour().output(Diplexer.COMMON)));
                    continue;
                }
                if (AntennaController.isController(stack)) {
                    BlockPos base = AntennaController.bound(stack);
                    Route found = new Route(base == null ? Status.NO_BASE : Status.ON_AIR, to, base,
                            ModuleChain.of(between), audioOf(between));
                    if (best.status().ordinal() < found.status().ordinal()) best = found;
                    continue;
                }
                between.add(stack);
                for (Port port : module.behaviour().ports()) {
                    if (port.sendsOut()) queue.add(new Leaving(to, port));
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

    public static StationRouting.Feed feedOf(ServerLevel level, Station station) {
        ModuleNode.Id id = station.transmitter();
        if (id == null || station.site() == null) return StationRouting.Feed.NONE;
        RackModuleStore store = RackModuleStore.of(level);
        if (!station.site().siteId().equals(store.siteOf(id.rack()))) return StationRouting.Feed.NONE;
        Route route = store.routeOf(id);
        if (route.status() != Status.ON_AIR || route.base() == null) return StationRouting.Feed.NONE;
        UUID antenna = AntennaStore.of(level).idAt(route.base());
        if (antenna == null) return StationRouting.Feed.NONE;
        RackModuleStore.StationPath path = store.stationPath(station.site().siteId(), station.at());
        if (path == null || !id.equals(path.transmitter()) || path.before().isEmpty()) {
            return new StationRouting.Feed(Set.of(antenna), route.chain(), route.audio());
        }
        List<ModuleChain.Step> steps = new ArrayList<>(ModuleChain.of(path.before()).steps());
        steps.addAll(route.chain().steps());
        List<AudioStep> audio = new ArrayList<>(audioOf(path.before()));
        audio.addAll(route.audio());
        return new StationRouting.Feed(Set.of(antenna), new ModuleChain(steps), audio);
    }

    @Nullable
    private static UUID siteOf(ServerLevel level, BlockPos rackAt) {
        if (level.getBlockEntity(rackAt) instanceof RackBlockEntity rack && rack.siteId() != null) return rack.siteId();
        return RackModuleStore.of(level).siteOf(rackAt);
    }

    @Nullable
    public static UUID feeding(ServerLevel level, ModuleNode.Id transmitter) {
        for (Station station : StationStore.of(level.getServer()).all()) {
            if (transmitter.equals(station.transmitter()) && station.dimension().equals(level.dimension())) {
                return station.id();
            }
        }
        return null;
    }

    public static Result bindSource(ServerLevel level, AudioSource source, ModuleNode.Id transmitter) {
        RackModuleStore store = RackModuleStore.of(level);
        if (!isTransmitter(store.moduleAt(transmitter))) return Result.NOT_TRANSMITTER;
        UUID site = source.siteId();
        if (site == null) return Result.NO_SITE;
        if (!site.equals(siteOf(level, transmitter.rack()))) return Result.WRONG_SITE;
        UUID taken = feeding(level, transmitter);
        if (taken != null && !taken.equals(source.sourceId())) return Result.TAKEN;
        source.feedTransmitter(transmitter);
        return Result.DONE;
    }

    public static Result clearSource(AudioSource source) {
        if (source.transmitter() == null) return Result.NOT_BOUND;
        source.feedTransmitter(null);
        return Result.DONE;
    }

    @Nullable
    public static ModuleNode.Id controllerOf(ServerLevel level, ModuleNode.Id transmitter) {
        UUID site = RackModuleStore.of(level).siteOf(transmitter.rack());
        if (site == null) return null;
        RackModuleStore store = RackModuleStore.of(level);
        for (Cables.Plug plug : Cables.across(store.wiresOf(site), transmitter, behaviour().output(RF_OUT),
                store::behaviourOf)) {
            if (plug.module()) return plug.node();
        }
        return null;
    }

    public static Result bindController(ServerLevel level, ModuleNode.Id transmitter, ModuleNode.Id controller) {
        RackModuleStore store = RackModuleStore.of(level);
        if (!isTransmitter(store.moduleAt(transmitter))) return Result.NOT_TRANSMITTER;
        if (!AntennaController.isController(Objects.requireNonNullElse(store.moduleAt(controller), ItemStack.EMPTY))) {
            return Result.NOT_CONTROLLER;
        }
        UUID site = siteOf(level, transmitter.rack());
        if (site == null) return Result.NO_SITE;
        if (!site.equals(siteOf(level, controller.rack()))) return Result.WRONG_SITE;
        Port out = behaviour().output(RF_OUT);
        store.removeWires(site, wire -> Cables.touches(wire, transmitter, out));
        store.addWire(site, Wire.of(Wire.End.of(transmitter, out.out()), Wire.End.of(controller, AntennaController.RF_IN)));
        return Result.DONE;
    }

    public static Result clearController(ServerLevel level, ModuleNode.Id transmitter) {
        RackModuleStore store = RackModuleStore.of(level);
        if (!isTransmitter(store.moduleAt(transmitter))) return Result.NOT_TRANSMITTER;
        UUID site = store.siteOf(transmitter.rack());
        if (site == null) return Result.NOT_BOUND;
        Port out = behaviour().output(RF_OUT);
        return store.removeWires(site, wire -> Cables.touches(wire, transmitter, out)) ? Result.DONE : Result.NOT_BOUND;
    }

    public static String label(ModuleNode.Id id) {
        BlockPos at = id.rack();
        return at.getX() + " " + at.getY() + " " + at.getZ() + " #" + (id.bay() + 1);
    }

    public static String controllerLabel(ServerLevel level, ModuleNode.Id controller) {
        ItemStack stack = RackModuleStore.of(level).moduleAt(controller);
        BlockPos base = stack == null ? null : AntennaController.bound(stack);
        AntennaStore.Snapshot snapshot = base == null ? null : AntennaStore.of(level).snapshotOf(base);
        String name = snapshot == null || snapshot.name().isBlank() ? "" : snapshot.name() + " ";
        return name + "(" + label(controller) + ")";
    }

    public static String baseLabel(ServerLevel level, BlockPos base) {
        AntennaStore.Snapshot snapshot = AntennaStore.of(level).snapshotOf(base);
        String name = snapshot == null ? "" : snapshot.name();
        return name.isBlank() ? base.getX() + " " + base.getY() + " " + base.getZ() : name;
    }
}
