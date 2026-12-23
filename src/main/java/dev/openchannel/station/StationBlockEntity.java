package dev.openchannel.station;

import dev.openchannel.block.Landline;
import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.AudioSource;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Antenna;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public class StationBlockEntity extends BlockEntity implements AudioSource {
    private static final String TAG_ID = "station_id";
    private static final String TAG_NAME = "name";
    private static final String TAG_FREQUENCY = "frequency";
    private static final String TAG_SOURCE = "source";
    private static final String TAG_ON = "on";
    private static final String TAG_RUNNING = "running";
    private static final String TAG_SINCE = "since";
    private static final String TAG_HELD = "held";
    private static final String TAG_MODE = "mode";
    private static final java.util.random.RandomGenerator RANDOM = new java.util.Random();

    @Nullable
    private UUID id;
    private String name = "";
    @Nullable
    private Frequency frequency;
    private String source = "";
    private boolean on;
    private Playback playback = Playback.AT_START;
    private PlayMode mode = PlayMode.LOOP_ALL;
    @Nullable
    private Antenna.Cabled site;
    private List<ModuleNode.Id> transmitters = List.of();

    public StationBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.STATION_BLOCK_ENTITY.get(), pos, state);
    }

    @Nullable
    public UUID stationId() {
        return id;
    }

    public String stationName() {
        return name;
    }

    @Override
    @Nullable
    public UUID sourceId() {
        return id;
    }

    @Override
    public String sourceName() {
        return name;
    }

    @Override
    public boolean playing() {
        return on && !source.isBlank();
    }

    @Override
    @Nullable
    public UUID siteId() {
        return site == null ? null : site.siteId();
    }

    @Override
    public List<ModuleNode.Id> transmitters() {
        return transmitters;
    }

    @Override
    public void feedTransmitters(List<ModuleNode.Id> transmitters) {
        if (this.transmitters.equals(transmitters)) return;
        this.transmitters = List.copyOf(transmitters);
        setChanged();
        write();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(),
                    net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }

    @Override
    @Nullable
    public Frames audio() {
        Station station = station();
        return station == null ? null : StationBroadcaster.framesOf(station);
    }

    public static void feedTransmitters(net.minecraft.server.MinecraftServer server, Station station,
                                        List<ModuleNode.Id> transmitters) {
        ServerLevel level = server.getLevel(station.dimension());
        if (level != null && level.isLoaded(station.at())
                && level.getBlockEntity(station.at()) instanceof StationBlockEntity here
                && station.id().equals(here.stationId())) {
            here.feedTransmitters(transmitters);
            return;
        }
        StationStore.of(server).remember(station.feeding(transmitters));
    }

    public Frequency frequency() {
        return frequency != null ? frequency : OpenChannelConfig.bandOrDefault().minimum();
    }

    public String source() {
        return source;
    }

    public boolean isOn() {
        return on;
    }

    public Playback playback() {
        return playback;
    }

    public PlayMode mode() {
        return mode;
    }

    public void setMode(PlayMode mode) {
        this.mode = mode;
        setChanged();
        write();
    }

    public void skip(boolean forward) {
        if (!(level instanceof ServerLevel server)) return;
        java.util.List<String> files = StationStore.of(server.getServer()).entries(StationClips.available());
        if (files.isEmpty()) return;
        String next = forward ? Playlist.next(files, source, mode, RANDOM) : Playlist.step(files, source, false);
        play(next, playback.running() && on ? Playback.runningFrom(0, System.currentTimeMillis()) : Playback.AT_START);
        warm();
    }

    void play(String source, Playback playback) {
        this.source = source;
        this.playback = on ? playback : Playback.AT_START;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
        write();
    }

    private void warm() {
        if (!on || source.isBlank() || !(level instanceof ServerLevel server)) return;
        StationStore stations = StationStore.of(server.getServer());
        if (!stations.knows(source) || stations.isLive(source)) return;
        var api = dev.openchannel.voice.OpenChannelVoicePlugin.serverApi();
        if (api != null) StationClips.get(source, api);
    }

    public static void change(net.minecraft.server.MinecraftServer server, Station station, String source,
                              Playback playback) {
        ServerLevel level = server.getLevel(station.dimension());
        if (level != null && level.isLoaded(station.at())
                && level.getBlockEntity(station.at()) instanceof StationBlockEntity here
                && station.id().equals(here.stationId())) {
            here.play(source, playback);
            return;
        }
        StationStore.of(server).remember(new Station(station.id(), station.dimension(), station.at(), station.name(),
                station.frequency(), source, station.on(), station.on() ? playback : Playback.AT_START,
                station.mode(), station.site(), station.transmitters()));
    }

    public void control(boolean running, long positionMillis) {
        if (!on || source.isBlank()) return;
        long length = StationClips.lengthMillis(source);
        long position = Math.max(0, positionMillis);
        if (length > 0) position = Math.min(position, length - 1);
        playback = running ? Playback.runningFrom(position, System.currentTimeMillis())
                : Playback.stoppedAt(position);
        setChanged();
        write();
    }

    @Nullable
    public Antenna.Cabled site() {
        return site;
    }

    public void remeasure() {
        if (level == null || level.isClientSide) return;
        Antenna.Cabled now = Landline.traceFrom(level, level.dimension(), worldPosition);
        if (java.util.Objects.equals(now, site)) return;
        site = now;
        write();
    }

    public void apply(String name, Frequency frequency, String source, boolean on) {
        boolean wasOn = this.on;
        String was = this.source;
        if (on && source.isBlank() && !wasOn && level instanceof ServerLevel server) {
            java.util.List<String> choices = StationStore.of(server.getServer())
                    .entries(StationClips.availableRecently());
            if (!choices.isEmpty()) source = choices.getFirst();
        }
        this.name = name.length() > Station.NAME_LIMIT ? name.substring(0, Station.NAME_LIMIT) : name;
        this.frequency = frequency;
        this.source = source.length() > Station.SOURCE_LIMIT ? source.substring(0, Station.SOURCE_LIMIT) : source;
        this.on = on;
        long now = System.currentTimeMillis();
        if (!on) {
            playback = Playback.AT_START;
        } else if (!wasOn) {
            playback = Playback.runningFrom(0, now);
        } else if (!this.source.equals(was)) {
            playback = Playback.runningFrom(0, now);
        }
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
        write();
        warm();
    }

    @Nullable
    public Station station() {
        if (id == null || level == null) return null;
        return new Station(id, level.dimension(), worldPosition, name, frequency(), source, on, playback, mode, site,
                transmitters);
    }

    void write() {
        if (!(level instanceof ServerLevel server)) return;
        if (id == null) {
            id = UUID.randomUUID();
            setChanged();
        }
        Station station = station();
        if (station != null) StationStore.of(server.getServer()).remember(station);
    }

    void erase() {
        if (level instanceof ServerLevel server && id != null) StationStore.of(server.getServer()).forget(id);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        dev.openchannel.cable.CableEnds.changed(this);
        if (level instanceof ServerLevel server) {
            site = Landline.traceFrom(level, level.dimension(), worldPosition);
            Station known = id == null ? null : StationStore.of(server.getServer()).get(id);
            if (known != null && known.on() == on) {
                source = known.source();
                playback = known.playback();
            }
            if (known != null) transmitters = known.transmitters();
            if (!transmitters.isEmpty() && !dev.openchannel.rack.RackModuleStore.of(server)
                    .anyWire(wire -> wire.fromStation(worldPosition))) {
                transmitters = List.of();
            }
        }
        write();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (id != null) tag.putUUID(TAG_ID, id);
        tag.putString(TAG_NAME, name);
        if (frequency != null) tag.putInt(TAG_FREQUENCY, frequency.hundredths());
        tag.putString(TAG_SOURCE, source);
        tag.putBoolean(TAG_ON, on);
        tag.putBoolean(TAG_RUNNING, playback.running());
        tag.putLong(TAG_SINCE, playback.since());
        tag.putLong(TAG_HELD, playback.heldMillis());
        tag.putString(TAG_MODE, mode.name());
        Station.saveTransmitters(tag, transmitters);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener>
            getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        id = tag.hasUUID(TAG_ID) ? tag.getUUID(TAG_ID) : null;
        name = tag.getString(TAG_NAME);
        frequency = tag.contains(TAG_FREQUENCY) ? Frequency.ofHundredths(Math.max(0, tag.getInt(TAG_FREQUENCY))) : null;
        source = tag.getString(TAG_SOURCE);
        on = tag.getBoolean(TAG_ON);
        playback = new Playback(tag.getBoolean(TAG_RUNNING), tag.getLong(TAG_SINCE), tag.getLong(TAG_HELD));
        mode = PlayMode.byName(tag.getString(TAG_MODE));
        transmitters = Station.loadTransmitters(tag);
        dev.openchannel.cable.CableEnds.changed(this);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        dev.openchannel.cable.CableEnds.changed(this);
    }
}
