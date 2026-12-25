package dev.openchannel.radio;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.BlockRadioRegistry;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.AudioStep;
import dev.openchannel.rack.circuit.SiteCircuits;
import dev.openchannel.registry.ModDataComponents;
import dev.openchannel.signal.BlockLoss;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.LinkLosses;
import dev.openchannel.signal.MastLosses;
import dev.openchannel.signal.Relay;
import dev.openchannel.signal.PathLossCache;
import dev.openchannel.signal.SignalModel;
import dev.openchannel.signal.MotionTracker;
import dev.openchannel.signal.RadioDoppler;
import dev.openchannel.signal.SpeakerActivity;
import dev.openchannel.signal.WorldTerrain;
import dev.openchannel.world.SableSupport;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.concurrent.ConcurrentHashMap;

public final class RadioNetwork {
    public record RadioDevice(UUID id, @Nullable UUID holder, ResourceKey<Level> dimension, Vec3 position,
                              Frequency frequency, boolean transmits, boolean receives, double gainDb, Vec3 velocity,
                              ScrambleCode code, float volume) {
        public RadioDevice(UUID id, @Nullable UUID holder, ResourceKey<Level> dimension, Vec3 position,
                           Frequency frequency, boolean transmits, boolean receives, double gainDb, Vec3 velocity,
                           ScrambleCode code) {
            this(id, holder, dimension, position, frequency, transmits, receives, gainDb, velocity, code, 1f);
        }

        public RadioDevice(UUID id, @Nullable UUID holder, ResourceKey<Level> dimension, Vec3 position,
                           Frequency frequency, boolean transmits, boolean receives, double gainDb, Vec3 velocity) {
            this(id, holder, dimension, position, frequency, transmits, receives, gainDb, velocity, ScrambleCode.NONE);
        }

        public RadioDevice(UUID id, @Nullable UUID holder, ResourceKey<Level> dimension, Vec3 position,
                           Frequency frequency, boolean transmits, boolean receives, double gainDb) {
            this(id, holder, dimension, position, frequency, transmits, receives, gainDb, Vec3.ZERO);
        }

        public RadioDevice(UUID id, @Nullable UUID holder, ResourceKey<Level> dimension, Vec3 position,
                           Frequency frequency, boolean transmits, boolean receives) {
            this(id, holder, dimension, position, frequency, transmits, receives, 0.0, Vec3.ZERO);
        }

        public RadioDevice at(Vec3 position) {
            return new RadioDevice(id, holder, dimension, position, frequency, transmits, receives, gainDb, velocity,
                    code, volume);
        }

        public RadioDevice withCode(ScrambleCode code) {
            return new RadioDevice(id, holder, dimension, position, frequency, transmits, receives, gainDb, velocity,
                    code, volume);
        }

        public double gainDb() {
            return gainDb;
        }
    }

    public record Listener(UUID player, ResourceKey<Level> dimension, Vec3 position) {}

    public record Link(RadioDevice receiver, float quality, float pitch, List<AudioStep> audio, float spareDb,
                       ScrambleCode code, List<Decoding.Place> interceptors, boolean throughAm, float loudness) {
        public Link {
            audio = List.copyOf(audio);
            interceptors = List.copyOf(interceptors);
        }

        public Link(RadioDevice receiver, float quality, float pitch, List<AudioStep> audio, float spareDb,
                    ScrambleCode code, List<Decoding.Place> interceptors, boolean throughAm) {
            this(receiver, quality, pitch, audio, spareDb, code, interceptors, throughAm, 1f);
        }

        public Link quieter(float share) {
            return new Link(receiver, quality, pitch, audio, spareDb, code, interceptors, throughAm, loudness * share);
        }

        public Link(RadioDevice receiver, float quality, float pitch, List<AudioStep> audio, float spareDb,
                    ScrambleCode code) {
            this(receiver, quality, pitch, audio, spareDb, code, List.of(), false);
        }

        public Link(RadioDevice receiver, float quality, float pitch, List<AudioStep> audio, float spareDb) {
            this(receiver, quality, pitch, audio, spareDb, ScrambleCode.NONE);
        }

        public boolean garbled() {
            return !receiver.code().opens(code);
        }

        public SoundMode sound() {
            return SoundMode.of(BandPlan.DEFAULT.band(receiver.frequency()).modulation(), throughAm);
        }

        public static Link better(Link a, Link b) {
            if (a.garbled() != b.garbled()) return a.garbled() ? b : a;
            float loud = a.receiver().volume(), other = b.receiver().volume();
            if (loud <= 0 != other <= 0) return loud <= 0 ? b : a;
            float good = a.quality() * a.loudness(), rest = b.quality() * b.loudness();
            if (good == rest) return loud >= other ? a : b;
            return good >= rest ? a : b;
        }

        public Link(RadioDevice receiver, float quality, float pitch) {
            this(receiver, quality, pitch, List.of(), 0f);
        }

        public Link(RadioDevice receiver, float quality) {
            this(receiver, quality, 1.0f);
        }
    }

    public record Snapshot(Map<UUID, RadioDevice> byId, Map<Frequency, List<RadioDevice>> byFrequency,
                           Map<UUID, List<RadioDevice>> byHolder, List<Listener> listeners, SignalModel signal,
                           LinkLosses losses, Map<ResourceKey<Level>, Relay> relays,
                           Map<UUID, Relay.Reach> reachCache, Map<Repeaters.Output, List<Link>> repeaterCache) {
        public static final Snapshot EMPTY = new Snapshot(Map.of(), Map.of(), Map.of(), List.of(),
                SignalModel.forRange(0, SignalModel.DEFAULT_CLEAR_MARGIN_DB), LinkLosses.NONE, Map.of(),
                new ConcurrentHashMap<>(), new ConcurrentHashMap<>());

        public Snapshot withRelays(Map<ResourceKey<Level>, Relay> relays) {
            return new Snapshot(byId, byFrequency, byHolder, listeners, signal, losses, Map.copyOf(relays),
                    new ConcurrentHashMap<>(), new ConcurrentHashMap<>());
        }

        Relay.Reach reachOf(RadioDevice from, Relay relay) {
            return reachCache.computeIfAbsent(from.id(), id -> relay.reachWithPath(List.of(from.position()),
                    from.frequency(), mast -> losses.entryLossDb(from, mast) - from.gainDb()));
        }

        public static Snapshot of(Collection<RadioDevice> devices, int rangeBlocks) {
            return of(devices, List.of(), rangeBlocks);
        }

        public static Snapshot of(Collection<RadioDevice> devices, Collection<Listener> listeners, int rangeBlocks) {
            return of(devices, listeners, SignalModel.forRange(rangeBlocks, SignalModel.DEFAULT_CLEAR_MARGIN_DB));
        }

        public static Snapshot of(Collection<RadioDevice> devices, Collection<Listener> listeners, SignalModel signal) {
            return of(devices, listeners, signal, LinkLosses.NONE);
        }

        public static Snapshot of(Collection<RadioDevice> devices, Collection<Listener> listeners, SignalModel signal,
                                  LinkLosses losses) {
            Map<UUID, RadioDevice> byId = new HashMap<>();
            Map<Frequency, List<RadioDevice>> byFrequency = new HashMap<>();
            Map<UUID, List<RadioDevice>> byHolder = new HashMap<>();
            for (RadioDevice device : devices) {
                if (byId.putIfAbsent(device.id(), device) != null) {
                    OpenChannel.LOGGER.warn("Two radios share id {}; ignoring the second", device.id());
                    continue;
                }
                byFrequency.computeIfAbsent(device.frequency(), f -> new ArrayList<>()).add(device);
                if (device.holder() != null) {
                    byHolder.computeIfAbsent(device.holder(), h -> new ArrayList<>()).add(device);
                }
            }
            byFrequency.replaceAll((frequency, list) -> List.copyOf(list));
            byHolder.replaceAll((holder, list) -> List.copyOf(list));
            return new Snapshot(Map.copyOf(byId), Map.copyOf(byFrequency), Map.copyOf(byHolder),
                    List.copyOf(listeners), signal, losses, Map.of(), new ConcurrentHashMap<>(),
                    new ConcurrentHashMap<>());
        }

        public List<Link> linksOf(UUID speaker) {
            List<RadioDevice> transmitters = byHolder.getOrDefault(speaker, List.of());
            if (transmitters.isEmpty()) return List.of();
            long now = System.currentTimeMillis();
            Map<Frequency, List<RadioDevice>> active = new HashMap<>();

            Map<RadioDevice, Link> best = new IdentityHashMap<>();
            for (RadioDevice from : transmitters) {
                if (!from.transmits()) continue;
                List<RadioDevice> activeOnFrequency = signal.physical()
                        ? active.computeIfAbsent(from.frequency(), frequency -> {
                            List<RadioDevice> heard = new ArrayList<>();
                            for (RadioDevice device : byFrequency.getOrDefault(frequency, List.of())) {
                                if (device.transmits() && device.holder() != null
                                        && SPEAKERS.isActive(device.holder(), now)) heard.add(device);
                            }
                            return heard;
                        })
                        : List.of();
                for (RadioDevice to : byFrequency.getOrDefault(from.frequency(), List.of())) {
                    if (!to.receives()) continue;
                    if (speaker.equals(to.holder())) continue;
                    if (!to.dimension().equals(from.dimension())) continue;
                    Direct direct = direct(from, to, activeOnFrequency);
                    if (direct.quality() > 0f) {
                        float pitch = RadioDoppler.audioPitch(from.position(), from.velocity(), to.position(),
                                to.velocity(), dev.openchannel.config.OpenChannelConfig.audioPitchExaggeration());
                        best.merge(to, new Link(to, direct.quality(), pitch, List.of(), direct.spareDb(), from.code()),
                                Link::better);
                    }
                }

                Relay relay = relays.get(from.dimension());
                if (relay != null && !relay.isEmpty()) {
                    Relay.Reach reach = reachOf(from, relay);
                    for (RadioDevice to : byFrequency.getOrDefault(from.frequency(), List.of())) {
                        if (!to.receives()) continue;
                        if (speaker.equals(to.holder())) continue;
                        if (!to.dimension().equals(from.dimension())) continue;
                        Relay.Arrival arrival = relay.bestArrival(reach, to.position(),
                                mast -> losses.entryLossDb(to, mast) - to.gainDb(), from.frequency());
                        if (arrival.quality() > 0f) {
                            SiteCircuits.Effect sites = relay.circuits().across(arrival.hops(), from.frequency(),
                                    signal);
                            float pitch = RadioDoppler.audioPitch(from.position(), from.velocity(), to.position(),
                                    to.velocity(), dev.openchannel.config.OpenChannelConfig.audioPitchExaggeration())
                                    * sites.pitch();
                            best.merge(to, new Link(to, arrival.quality(), pitch, sites.audio(), arrival.spareDb(),
                                    from.code()), Link::better);
                        }
                    }
                    for (Repeaters.Carry<UUID> carry : Repeaters.carry(relay, List.of(new Repeaters.Start<>(speaker,
                            from.frequency(), reach, 1f, List.of(), from.code())))) {
                        for (Link link : Repeaters.links(this, relay, from.dimension(), carry)) {
                            if (speaker.equals(link.receiver().holder())) continue;
                            best.merge(link.receiver(), link, Link::better);
                        }
                    }
                }
            }
            return new ArrayList<>(best.values());
        }

        private record Direct(float quality, float spareDb) {
            static final Direct NONE = new Direct(0f, 0f);
        }

        private Direct direct(float quality, double spareDb) {
            return new Direct(quality, (float) spareDb);
        }

        private Direct direct(RadioDevice from, RadioDevice to, List<RadioDevice> activeTransmitters) {
            double loss = losses.lossDb(from, to);
            double gain = from.gainDb() + to.gainDb();
            if (!signal.physical()) {
                return direct(signal.quality(from.position(), to.position(), loss - gain),
                        signal.marginDb(from.position(), to.position(), loss - gain));
            }
            Frequency frequency = from.frequency();
            double sizeLoss = signal.radioSizeLossDb(frequency);
            gain -= sizeLoss;
            double desired = signal.receivedPowerDbm(from.position(), to.position(), loss, gain, frequency);
            double strongestOther = Double.NEGATIVE_INFINITY;
            double interferencePower = 0.0;
            boolean interfered = false;
            for (RadioDevice other : activeTransmitters) {
                if (!other.transmits() || other.holder() == null || other.id().equals(from.id())) continue;
                if (other.holder().equals(from.holder())) continue;
                if (!other.dimension().equals(from.dimension())) continue;
                if (other.id().equals(to.id()) || other.holder().equals(to.holder())) continue;
                double otherPower = signal.receivedPowerDbm(other.position(), to.position(),
                        losses.lossDb(other, to), other.gainDb() + to.gainDb() - sizeLoss, frequency);
                if (!(otherPower > -300.0)) continue;
                interfered = true;
                strongestOther = Math.max(strongestOther, otherPower);
                interferencePower += Math.pow(10.0, otherPower / 10.0);
            }
            double alone = signal.marginDb(from.position(), to.position(), loss, gain, frequency);
            if (!interfered) return direct(signal.quality(alone, frequency), alone);
            Modulation modulation = signal.modulation(frequency);
            double capture = modulation.captureThresholdDb();
            if (modulation.captures() && strongestOther > desired + capture) return Direct.NONE;
            if (modulation.captures() && desired >= strongestOther + capture) {
                return direct(signal.quality(alone, frequency), alone);
            }
            double interferenceDbm = interferencePower <= 0.0 ? Double.NEGATIVE_INFINITY
                    : 10.0 * Math.log10(interferencePower);
            double crowded = signal.marginWithInterferenceDb(desired, interferenceDbm, frequency);
            return direct(signal.quality(crowded, frequency), crowded);
        }

        public Set<UUID> listeningPlayersOf(UUID speaker) {
            Set<UUID> players = new HashSet<>();
            for (Link link : linksOf(speaker)) {
                if (link.receiver().holder() != null) players.add(link.receiver().holder());
            }
            return players;
        }
    }

    private static final RadioIdentity IDENTITY = new RadioIdentity();
    private static final PathLossCache PATH_LOSSES = new PathLossCache();
    public static final SpeakerActivity SPEAKERS = new SpeakerActivity();
    private static volatile BlockLoss blockLoss = new BlockLoss(BlockLoss.Materials.DEFAULTS);
    private static volatile Snapshot current = Snapshot.EMPTY;
    private static final Map<ResourceKey<Level>, CachedRelay> RELAYS = new HashMap<>();
    private static final MastLosses MAST_LOSSES = new MastLosses();

    private RadioNetwork() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(RadioNetwork::onServerTick);
        NeoForge.EVENT_BUS.addListener(RadioNetwork::onServerStopped);
        NeoForge.EVENT_BUS.addListener(TagsUpdatedEvent.class, event -> blockLoss.clear());
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event ->
                SPEAKERS.forget(event.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, event -> blockChanged(event.getPos()));
        NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, event -> blockChanged(event.getPos()));
    }

    private static void blockChanged(net.minecraft.core.BlockPos pos) {
        PathLossCache.Settings settings = OpenChannelConfig.pathLossSettings();
        PATH_LOSSES.blockChanged(pos.getX(), pos.getY(), pos.getZ(), settings);
        MAST_LOSSES.blockChanged(pos.getX(), pos.getY(), pos.getZ(), settings.fanBlocks() + 1);
    }

    public static void measureFirst(ResourceKey<Level> dimension, UUID antenna) {
        MAST_LOSSES.measureFirst(dimension, antenna);
    }

    public static Snapshot snapshot() {
        return current;
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        var players = server.getPlayerList().getPlayers();
        IDENTITY.assign(players);
        BlockRadioRegistry.tick();
        FrequencyBand band = OpenChannelConfig.band();
        SignalModel model = OpenChannelConfig.signalModel();
        Function<ResourceKey<Level>, @Nullable BlockSource> worlds = dimension -> {
            ServerLevel level = server.getLevel(dimension);
            return level == null ? null : BlockSource.of(level, WorldTerrain.of(level));
        };
        BlockLoss materials = blockLoss();
        Snapshot snapshot = build(players, BlockRadioRegistry.devices(band), band, model, PATH_LOSSES)
                .withRelays(relays(server, model, worlds, materials));
        current = snapshot;
        AntennaLightning.tick(server);

        long now = System.currentTimeMillis();
        PATH_LOSSES.update(snapshot, worlds, materials, OpenChannelConfig.pathLossSettings(),
                holder -> SPEAKERS.isActive(holder, now), server.getTickCount());
        if (server.getTickCount() % 100 == 0) SPEAKERS.prune(now);
        if (server.getTickCount() % 200 == 0) WorldTerrain.flush();
    }

    private static Map<ResourceKey<Level>, Relay> relays(MinecraftServer server, SignalModel signal,
                                                        Function<ResourceKey<Level>, @Nullable BlockSource> worlds,
                                                        BlockLoss materials) {
        Map<ResourceKey<Level>, Relay> out = new HashMap<>();
        Set<UUID> everyAntenna = server.getTickCount() % 200 == 0 ? new HashSet<>() : null;
        for (ServerLevel level : server.getAllLevels()) {
            AntennaStore store = AntennaStore.of(level);
            ResourceKey<Level> dimension = level.dimension();
            if (store.size() == 0) {
                RELAYS.remove(dimension);
                continue;
            }
            List<Antenna> standing = store.antennas(level);
            if (everyAntenna != null) store.ids().forEach(everyAntenna::add);
            Relay.Settings how = Relay.Settings.DEFAULTS;

            PathLossCache.Settings tracing = OpenChannelConfig.pathLossSettings();
            BlockSource blocks = worlds.apply(dimension);
            MAST_LOSSES.update(dimension, standing, signal, blocks, materials, tracing,
                    MastLosses.budgetFrom(tracing));

            java.util.Set<UUID> lossesChanged = MAST_LOSSES.drainChanged(dimension);

            CachedRelay cached = RELAYS.get(dimension);
            Relay relay = null;
            if (cached != null && cached.revision() == store.revision() && cached.signal().equals(signal)
                    && cached.ground() == MAST_LOSSES.generation()) {
                relay = cached.relay().updated(standing, lossesChanged);
            }
            if (relay == null) relay = new Relay(standing, dimension, signal, MAST_LOSSES, how);
            relay = relay.withCircuits(RackModuleStore.of(level).circuits());
            if (cached == null || relay != cached.relay()) {
                RELAYS.put(dimension, new CachedRelay(store.revision(), signal, MAST_LOSSES.generation(), relay));
            }
            out.put(dimension, relay);
        }
        if (everyAntenna != null) MAST_LOSSES.forgetAllBut(everyAntenna);
        return out;
    }

    private record CachedRelay(long revision, SignalModel signal, long ground, Relay relay) {}

    private static BlockLoss blockLoss() {
        BlockLoss.Materials materials = OpenChannelConfig.blockMaterials();
        BlockLoss table = blockLoss;
        if (!table.materials().equals(materials)) {
            table = new BlockLoss(materials);
            blockLoss = table;
        }
        return table;
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        current = Snapshot.EMPTY;
        IDENTITY.reset();
        PATH_LOSSES.clear();
        SPEAKERS.clear();
        RELAYS.clear();
        MAST_LOSSES.clear();
        MotionTracker.clear();
        Hearing.clear();
        PlacedHearing.clear();
    }

    public static Snapshot build(Collection<? extends Player> players, FrequencyBand band, int rangeBlocks) {
        return build(players, List.of(), band,
                SignalModel.forRange(rangeBlocks, SignalModel.DEFAULT_CLEAR_MARGIN_DB));
    }

    public static Snapshot build(Collection<? extends Player> players, Collection<RadioDevice> placedRadios,
                                 FrequencyBand band, SignalModel signal) {
        return build(players, placedRadios, band, signal, LinkLosses.NONE);
    }

    public static Snapshot build(Collection<? extends Player> players, Collection<RadioDevice> placedRadios,
                                 FrequencyBand band, SignalModel signal, LinkLosses losses) {
        List<RadioDevice> devices = new ArrayList<>(placedRadios);
        List<Listener> listeners = new ArrayList<>();
        for (Player player : players) {
            devices.addAll(devicesOf(player, band));
            listeners.add(new Listener(player.getUUID(), player.level().dimension(), player.position()));
        }
        return Snapshot.of(devices, listeners, signal, losses);
    }

    public static List<RadioDevice> devicesOf(Player player, FrequencyBand band) {
        if (!player.isAlive() || player.isSpectator()) return List.of();

        List<RadioDevice> devices = new ArrayList<>();
        MinecraftServer server = player.level().getServer();
        RadioIdentity.forEachRadio(player, stack -> {
            UUID id = stack.get(ModDataComponents.RADIO_ID.get());
            if (id == null || !HandheldRadioItem.isOn(stack)) return;
            Level level = player.level();
            Vec3 eye = SableSupport.project(level, player.getEyePosition());
            Vec3 velocity = MotionTracker.velocity(id, level.dimension(), eye);
            ScrambleCode code = server == null ? ScrambleCode.NONE
                    : ScrambleSeal.of(server).open(stack.get(ModDataComponents.SCRAMBLER_CODE.get()));
            Frequency listen = band.clamp(HandheldRadioItem.storedFrequency(stack));
            Split split = HandheldRadioItem.split(stack);
            Frequency send = split.on() ? band.clamp(split.send().get()) : listen;
            boolean halves = !send.equals(listen);
            devices.add(new RadioDevice(id, player.getUUID(), level.dimension(), eye, listen, !halves, true, 0.0, velocity,
                    code, CarriedRadio.volume(stack)));
            if (halves) {
                devices.add(new RadioDevice(RadioIdentity.sendingHalf(id), player.getUUID(), level.dimension(), eye, send,
                        true, false, 0.0, velocity, code));
            }
        });
        return devices;
    }
}
