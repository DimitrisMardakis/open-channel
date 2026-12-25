package dev.openchannel.station;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.rack.AudioSource;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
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
    private static final int PRESSED = 1;
    private static final int REFRESH_TICKS = 20;
    private static final int MARK_TICKS = 160, MARK_REST_TICKS = 60, MARK_LETTER_TICKS = 4, MARK_LETTERS = 100;
    private static final double SEEN_FROM = 32;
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
    private int page;
    private String marked = "";
    private long markedUntil;
    private boolean stale;
    private final java.util.Map<Integer, Sent> sent = new java.util.HashMap<>();
    @Nullable
    private StationPanel panel;
    private long panelAt, titleAt;

    private record Sent(StationPanel panel, long at) {}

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
        connect(site, transmitters);
    }

    private void connect(@Nullable Antenna.Cabled site, List<ModuleNode.Id> transmitters) {
        if (java.util.Objects.equals(this.site, site) && this.transmitters.equals(transmitters)) {
            write();
            return;
        }
        this.site = site;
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

    @Nullable
    private static Antenna.Cabled onSite(@Nullable UUID site) {
        return site == null ? null : new Antenna.Cabled(site, Feeder.NONE, 0);
    }

    public static boolean connect(net.minecraft.server.MinecraftServer server, Station station, @Nullable UUID siteId,
                                  List<ModuleNode.Id> transmitters) {
        Antenna.Cabled site = onSite(siteId);
        if (java.util.Objects.equals(site, station.site()) && transmitters.equals(station.transmitters())) return false;
        ServerLevel level = server.getLevel(station.dimension());
        if (level != null && level.isLoaded(station.at())
                && level.getBlockEntity(station.at()) instanceof StationBlockEntity here
                && station.id().equals(here.stationId())) {
            here.connect(site, transmitters);
            return true;
        }
        StationStore.of(server).remember(station.connectedTo(site, transmitters));
        return true;
    }

    public net.minecraft.core.Direction facing() {
        return getBlockState().getValue(StationBlock.FACING);
    }

    @Nullable
    public StationPanel panel() {
        return panel;
    }

    void show(StationPanel fresh) {
        boolean sameTitle = panel != null && panel.page() == fresh.page() && panel.marked().equals(fresh.marked())
                && panel.view().source().equals(fresh.view().source());
        panel = fresh;
        panelAt = net.minecraft.Util.getMillis();
        if (!sameTitle) titleAt = panelAt;
        page = Math.clamp(fresh.page(), 0, StationPanel.PAGES - 1);
        marked = fresh.marked();
    }

    public int page() {
        return page;
    }

    public String marked() {
        return marked;
    }

    public long titleShownMillis() {
        return net.minecraft.Util.getMillis() - titleAt;
    }

    public String playingSource() {
        return panel == null ? source : panel.view().source();
    }

    public boolean runningNow() {
        return panel == null ? on && playback.running() : panel.playing();
    }

    public long lengthNow() {
        if (panel != null) return panel.view().lengthMillis();
        if (source.isBlank() || !(level instanceof ServerLevel server)) return -1;
        return StationStore.of(server.getServer()).isLive(source) ? StationView.LIVE : StationClips.lengthMillis(source);
    }

    public long positionNow() {
        if (panel != null) return panel.positionAfter(net.minecraft.Util.getMillis() - panelAt);
        long at = playback.positionAt(System.currentTimeMillis()), length = lengthNow();
        return length > 0 ? at % length : at;
    }

    private List<String> entries() {
        if (panel != null) return panel.entries();
        return level instanceof ServerLevel server
                ? StationStore.of(server.getServer()).entries(StationClips.availableRecently()) : List.of();
    }

    public String title(String entry) {
        return panel == null ? entry : panel.title(entry);
    }

    public double markedIndex() {
        return Math.max(0, entries().indexOf(marked.isEmpty() ? playingSource() : marked));
    }

    private boolean offNow(@Nullable net.minecraft.world.entity.player.Player player) {
        if (on) return false;
        dev.openchannel.rack.Controls.refuse(player,
                net.minecraft.network.chat.Component.translatable("message.openchannel.station_is_off"));
        return true;
    }

    private boolean nothingToPlay(@Nullable net.minecraft.world.entity.player.Player player) {
        if (!entries().isEmpty()) return false;
        dev.openchannel.rack.Controls.refuse(player,
                net.minecraft.network.chat.Component.translatable("message.openchannel.station_nothing_to_play"));
        return true;
    }

    boolean pressPower() {
        marked = "";
        apply(name, frequency(), source, !on);
        return true;
    }

    boolean pressSkip(boolean forward, @Nullable net.minecraft.world.entity.player.Player player) {
        if (offNow(player) || nothingToPlay(player)) return false;
        marked = "";
        skip(forward);
        return true;
    }

    boolean pressPlay(@Nullable net.minecraft.world.entity.player.Player player) {
        if (offNow(player)) return false;
        String next = marked;
        marked = "";
        if (next.isEmpty() && !source.isBlank()) {
            control(!playback.running(), positionNow());
            return true;
        }
        if (nothingToPlay(player)) return false;
        play(entries().contains(next) ? next : entries().getFirst(), Playback.runningFrom(0, System.currentTimeMillis()));
        warm();
        return true;
    }

    boolean pressMode(PlayMode wanted) {
        if (mode == wanted) return false;
        setMode(wanted);
        return true;
    }

    boolean turnPage() {
        if (!on) return false;
        page = (page + 1) % StationPanel.PAGES;
        marked = "";
        refresh();
        return true;
    }

    boolean mark(int steps, @Nullable net.minecraft.world.entity.player.Player player) {
        if (offNow(player) || nothingToPlay(player) || level == null) return false;
        List<String> entries = entries();
        int at = entries.indexOf(marked.isEmpty() ? source : marked);
        String next = entries.get(at < 0 ? steps > 0 ? 0 : entries.size() - 1 : Math.floorMod(at + steps, entries.size()));
        marked = next.equals(source) ? "" : next;
        markedUntil = level.getGameTime() + Math.max(MARK_TICKS, MARK_REST_TICKS + MARK_LETTER_TICKS * Math.min(title(next).length(), MARK_LETTERS));
        refresh();
        return true;
    }

    boolean seek(long millis, @Nullable net.minecraft.world.entity.player.Player player) {
        long length = lengthNow();
        if (offNow(player) || length <= 0) return false;
        control(playback.running(), Math.clamp(positionNow() + millis, 0, length - 1));
        return true;
    }

    public void rename(String name) {
        apply(name, frequency(), source, on);
    }

    public void controlPressed(int control) {
        if (level != null) level.blockEvent(worldPosition, getBlockState().getBlock(), PRESSED, control);
    }

    @Override
    public boolean triggerEvent(int id, int what) {
        if (id != PRESSED) return super.triggerEvent(id, what);
        if (level != null && level.isClientSide) {
            StationBlock.controlPressed.accept(new dev.openchannel.rack.Controls.Place(worldPosition, 0, what));
        }
        return true;
    }

    public void refresh() {
        stale = true;
    }

    static void serverTick(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, StationBlockEntity station) {
        if (level instanceof ServerLevel server) station.tick(server);
    }

    private void tick(ServerLevel server) {
        long now = server.getGameTime();
        if (!marked.isEmpty() && now >= markedUntil) {
            marked = "";
            stale = true;
        }
        if (!stale && Math.floorMod(now + worldPosition.hashCode(), REFRESH_TICKS) != 0) return;
        stale = false;
        List<net.minecraft.server.level.ServerPlayer> near = server.players().stream()
                .filter(player -> dev.openchannel.world.BlockAnchors.within(player, worldPosition, SEEN_FROM)).toList();
        sent.keySet().retainAll(near.stream().map(net.minecraft.world.entity.Entity::getId).toList());
        if (near.isEmpty()) return;
        java.util.Map<Boolean, StationPanel> panels = new java.util.HashMap<>();
        long millis = System.currentTimeMillis();
        for (net.minecraft.server.level.ServerPlayer player : near) {
            StationPanel fresh = panels.computeIfAbsent(player.hasPermissions(2), operator -> new StationPanel(
                    StationView.of(this, server.getServer(), StationClips.availableRecently(), operator), page, marked));
            Sent had = sent.get(player.getId());
            if (had != null && had.panel().stillShows(fresh, millis - had.at())) continue;
            sent.put(player.getId(), new Sent(fresh, millis));
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, fresh);
        }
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
        stale = true;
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
            site = onSite(dev.openchannel.rack.RackModuleStore.of(server).siteOfStation(worldPosition));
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
