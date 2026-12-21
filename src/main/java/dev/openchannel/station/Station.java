package dev.openchannel.station;

import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public record Station(UUID id, ResourceKey<Level> dimension, BlockPos at, String name, Frequency frequency,
                      String source, boolean on, Playback playback, PlayMode mode, @Nullable Antenna.Cabled site,
                      @Nullable ModuleNode.Id transmitter) {
    public static final int NAME_LIMIT = 32;
    public static final int SOURCE_LIMIT = Links.URL_LIMIT;

    public Station {
        name = name == null ? "" : name.length() > NAME_LIMIT ? name.substring(0, NAME_LIMIT) : name;
        source = source == null ? "" : source.length() > SOURCE_LIMIT ? source.substring(0, SOURCE_LIMIT) : source;
        at = at.immutable();
        playback = playback == null ? Playback.AT_START : playback;
        mode = mode == null ? PlayMode.LOOP_ALL : mode;
    }

    public Station(UUID id, ResourceKey<Level> dimension, BlockPos at, String name, Frequency frequency,
                   String source, boolean on, Playback playback, PlayMode mode, @Nullable Antenna.Cabled site) {
        this(id, dimension, at, name, frequency, source, on, playback, mode, site, null);
    }

    public Station(UUID id, ResourceKey<Level> dimension, BlockPos at, String name, Frequency frequency,
                   String source, boolean on, @Nullable Antenna.Cabled site) {
        this(id, dimension, at, name, frequency, source, on, on ? Playback.runningFrom(0, 0) : Playback.AT_START,
                PlayMode.LOOP_ALL, site);
    }

    public Station tunedTo(Frequency frequency) {
        return frequency.equals(this.frequency) ? this : new Station(id, dimension, at, name, frequency, source, on,
                playback, mode, site, transmitter);
    }

    public boolean sounding() {
        return playing() && playback.running();
    }

    public boolean playing() {
        return on && !source.isBlank();
    }
}
