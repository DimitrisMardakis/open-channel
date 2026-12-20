package dev.openchannel.station;

import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

public final class StationStore extends SavedData {
    private static final String NAME = "openchannel_stations";
    private static final String TAG_STATIONS = "stations";
    private static final String TAG_ID = "id";
    private static final String TAG_DIMENSION = "dimension";
    private static final String TAG_POS = "pos";
    private static final String TAG_NAME = "name";
    private static final String TAG_FREQUENCY = "frequency";
    private static final String TAG_SOURCE = "source";
    private static final String TAG_ON = "on";
    private static final String TAG_RUNNING = "running";
    private static final String TAG_SINCE = "since";
    private static final String TAG_HELD = "held";
    private static final String TAG_MODE = "mode";
    private static final String TAG_LINKS = "links";
    private static final String TAG_URL = "url";
    private static final String TAG_TITLE = "title";
    private static final String TAG_LIVE = "live";
    private static final String TAG_SITE = "site";
    private static final String TAG_LANDLINE = "landline";
    private static final String TAG_RUN = "run";
    private static final String TAG_TRANSMITTER = "transmitter";
    private static final String TAG_TRANSMITTER_BAY = "transmitter_bay";

    public static final SavedData.Factory<StationStore> FACTORY =
            new SavedData.Factory<>(StationStore::new, StationStore::load, null);

    private final Map<UUID, Station> byId = new HashMap<>();
    private final Map<String, Links.Link> links = new java.util.LinkedHashMap<>();
    private long revision;

    public StationStore() {}

    public static StationStore of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public static StationStore load(CompoundTag tag, @Nullable HolderLookup.Provider registries) {
        StationStore store = new StationStore();
        ListTag list = tag.getList(TAG_STATIONS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = list.getCompound(i);
            if (!one.hasUUID(TAG_ID)) continue;
            int[] xyz = one.getIntArray(TAG_POS);
            ResourceLocation dimension = ResourceLocation.tryParse(one.getString(TAG_DIMENSION));
            if (xyz.length != 3 || dimension == null) continue;
            Station station = new Station(one.getUUID(TAG_ID), ResourceKey.create(Registries.DIMENSION, dimension),
                    new BlockPos(xyz[0], xyz[1], xyz[2]), one.getString(TAG_NAME),
                    Frequency.ofHundredths(Math.max(0, one.getInt(TAG_FREQUENCY))), one.getString(TAG_SOURCE),
                    one.getBoolean(TAG_ON), new Playback(one.getBoolean(TAG_RUNNING), one.getLong(TAG_SINCE),
                            one.getLong(TAG_HELD)), PlayMode.byName(one.getString(TAG_MODE)), one.hasUUID(TAG_SITE) ? new Antenna.Cabled(one.getUUID(TAG_SITE),
                            Feeder.byId(one.getString(TAG_LANDLINE)), one.getInt(TAG_RUN)) : null,
                    one.contains(TAG_TRANSMITTER) ? new dev.openchannel.rack.circuit.ModuleNode.Id(
                            BlockPos.of(one.getLong(TAG_TRANSMITTER)), one.getInt(TAG_TRANSMITTER_BAY)) : null);
            store.byId.put(station.id(), station);
        }
        ListTag saved = tag.getList(TAG_LINKS, Tag.TAG_COMPOUND);
        for (int i = 0; i < saved.size() && store.links.size() < Links.MOST_LINKS; i++) {
            CompoundTag one = saved.getCompound(i);
            String url = one.getString(TAG_URL);
            if (!Links.isLink(url) || url.length() > Links.URL_LIMIT) continue;
            store.links.put(url, new Links.Link(url, one.getString(TAG_TITLE), one.getBoolean(TAG_LIVE)));
        }
        return store;
    }

    @Override
    public CompoundTag save(CompoundTag tag, @Nullable HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        byId.values().stream().sorted(java.util.Comparator.comparing(Station::id)).forEach(station -> {
            CompoundTag one = new CompoundTag();
            one.putUUID(TAG_ID, station.id());
            one.putString(TAG_DIMENSION, station.dimension().location().toString());
            one.putIntArray(TAG_POS, new int[]{station.at().getX(), station.at().getY(), station.at().getZ()});
            one.putString(TAG_NAME, station.name());
            one.putInt(TAG_FREQUENCY, station.frequency().hundredths());
            one.putString(TAG_SOURCE, station.source());
            one.putBoolean(TAG_ON, station.on());
            one.putBoolean(TAG_RUNNING, station.playback().running());
            one.putLong(TAG_SINCE, station.playback().since());
            one.putLong(TAG_HELD, station.playback().heldMillis());
            one.putString(TAG_MODE, station.mode().name());
            if (station.site() != null) {
                one.putUUID(TAG_SITE, station.site().siteId());
                one.putString(TAG_LANDLINE, station.site().cable().id());
                one.putInt(TAG_RUN, station.site().runBlocks());
            }
            if (station.transmitter() != null) {
                one.putLong(TAG_TRANSMITTER, station.transmitter().rack().asLong());
                one.putInt(TAG_TRANSMITTER_BAY, station.transmitter().bay());
            }
            list.add(one);
        });
        tag.put(TAG_STATIONS, list);
        ListTag saved = new ListTag();
        for (Links.Link link : links.values()) {
            CompoundTag one = new CompoundTag();
            one.putString(TAG_URL, link.url());
            one.putString(TAG_TITLE, link.title());
            one.putBoolean(TAG_LIVE, link.live());
            saved.add(one);
        }
        tag.put(TAG_LINKS, saved);
        return tag;
    }

    public void remember(Station station) {
        Station was = byId.get(station.id());
        if (station.equals(was)) return;
        byId.put(station.id(), station);
        revision++;
        setDirty();
    }

    public void forget(UUID id) {
        if (byId.remove(id) != null) {
            revision++;
            setDirty();
        }
    }

    @Nullable
    public Station get(UUID id) {
        return byId.get(id);
    }

    public Collection<Station> all() {
        return List.copyOf(byId.values());
    }

    public List<Links.Link> links() {
        return List.copyOf(links.values());
    }

    @Nullable
    public Links.Link link(String url) {
        return links.get(url);
    }

    public boolean addLink(Links.Link link) {
        if (links.containsKey(link.url())) {
            links.put(link.url(), link);
            setDirty();
            return true;
        }
        if (links.size() >= Links.MOST_LINKS) return false;
        links.put(link.url(), link);
        setDirty();
        return true;
    }

    public void removeLink(String url) {
        if (links.remove(url) != null) setDirty();
    }

    public List<String> entries(List<String> files) {
        List<String> all = new ArrayList<>(files);
        all.addAll(links.keySet());
        return all;
    }

    public boolean knows(String source) {
        return Links.isLink(source) ? links.containsKey(source) : StationClips.resolve(source) != null;
    }

    public boolean isLive(String source) {
        Links.Link link = links.get(source);
        return link != null && link.live();
    }

    public List<Station> on(Frequency frequency) {
        List<Station> out = new ArrayList<>();
        for (Station station : byId.values()) {
            if (station.playing() && station.frequency().equals(frequency)) out.add(station);
        }
        return out;
    }

    public void checkAgain(ResourceKey<Level> dimension, int chunkX, int chunkZ, Predicate<Station> stillThere) {
        List<UUID> gone = new ArrayList<>();
        for (Station station : byId.values()) {
            if (!station.dimension().equals(dimension)) continue;
            if (station.at().getX() >> 4 != chunkX || station.at().getZ() >> 4 != chunkZ) continue;
            if (!stillThere.test(station)) gone.add(station.id());
        }
        gone.forEach(this::forget);
    }

    public long revision() {
        return revision;
    }
}
