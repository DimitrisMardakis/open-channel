package dev.openchannel.rack;

import dev.openchannel.rack.circuit.ModuleNode;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

public interface AudioSource {
    @Nullable
    UUID sourceId();

    String sourceName();

    boolean playing();

    @Nullable
    UUID siteId();

    @Nullable
    default ModuleNode.Id transmitter() {
        return transmitters().isEmpty() ? null : transmitters().getFirst();
    }

    List<ModuleNode.Id> transmitters();

    void feedTransmitters(List<ModuleNode.Id> transmitters);

    @Nullable
    Frames audio();

    @FunctionalInterface
    interface Frames {
        byte @Nullable [] frame(long frame);
    }
}
