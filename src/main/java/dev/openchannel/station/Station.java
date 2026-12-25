package dev.openchannel.station;

import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record Station(UUID id, ResourceKey<Level> dimension, BlockPos at, String name, Frequency frequency,
                      String source, boolean on, Playback playback, PlayMode mode, @Nullable Antenna.Cabled site,
                      List<ModuleNode.Id> transmitters) {
    public static final int NAME_LIMIT = 32;
    private static final String TAG_TRANSMITTERS = "transmitters";
    private static final String TAG_RACK = "rack";
    private static final String TAG_BAY = "bay";
    private static final String TAG_TRANSMITTER = "transmitter";
    private static final String TAG_TRANSMITTER_BAY = "transmitter_bay";
    public static final int SOURCE_LIMIT = Links.URL_LIMIT;

    public Station {
        name = name == null ? "" : name.length() > NAME_LIMIT ? name.substring(0, NAME_LIMIT) : name;
        source = source == null ? "" : source.length() > SOURCE_LIMIT ? source.substring(0, SOURCE_LIMIT) : source;
        at = at.immutable();
        playback = playback == null ? Playback.AT_START : playback;
        mode = mode == null ? PlayMode.LOOP_ALL : mode;
        transmitters = List.copyOf(transmitters);
    }

    public Station(UUID id, ResourceKey<Level> dimension, BlockPos at, String name, Frequency frequency,
                   String source, boolean on, Playback playback, PlayMode mode, @Nullable Antenna.Cabled site) {
        this(id, dimension, at, name, frequency, source, on, playback, mode, site, List.of());
    }

    public Station(UUID id, ResourceKey<Level> dimension, BlockPos at, String name, Frequency frequency,
                   String source, boolean on, @Nullable Antenna.Cabled site) {
        this(id, dimension, at, name, frequency, source, on, on ? Playback.runningFrom(0, 0) : Playback.AT_START,
                PlayMode.LOOP_ALL, site);
    }

    public Station tunedTo(Frequency frequency) {
        return frequency.equals(this.frequency) ? this : new Station(id, dimension, at, name, frequency, source, on,
                playback, mode, site, transmitters);
    }

    public Station connectedTo(@Nullable Antenna.Cabled site, List<ModuleNode.Id> transmitters) {
        return new Station(id, dimension, at, name, frequency, source, on, playback, mode, site, transmitters);
    }

    static void saveTransmitters(CompoundTag tag, List<ModuleNode.Id> transmitters) {
        ListTag list = new ListTag();
        for (ModuleNode.Id transmitter : transmitters) {
            CompoundTag one = new CompoundTag();
            one.putLong(TAG_RACK, transmitter.rack().asLong());
            one.putInt(TAG_BAY, transmitter.bay());
            list.add(one);
        }
        if (!list.isEmpty()) tag.put(TAG_TRANSMITTERS, list);
    }

    static List<ModuleNode.Id> loadTransmitters(CompoundTag tag) {
        if (!tag.contains(TAG_TRANSMITTERS) && tag.contains(TAG_TRANSMITTER)) {
            return List.of(new ModuleNode.Id(BlockPos.of(tag.getLong(TAG_TRANSMITTER)), tag.getInt(TAG_TRANSMITTER_BAY)));
        }
        List<ModuleNode.Id> out = new ArrayList<>();
        ListTag list = tag.getList(TAG_TRANSMITTERS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = list.getCompound(i);
            out.add(new ModuleNode.Id(BlockPos.of(one.getLong(TAG_RACK)), one.getInt(TAG_BAY)));
        }
        return List.copyOf(out);
    }

    public boolean sounding() {
        return playing() && playback.running();
    }

    public boolean playing() {
        return on && !source.isBlank();
    }
}
