package dev.openchannel.rack;

import dev.openchannel.rack.circuit.ModuleNode;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public interface AudioSource {
    @Nullable
    UUID sourceId();

    String sourceName();

    boolean playing();

    @Nullable
    UUID siteId();

    @Nullable
    ModuleNode.Id transmitter();

    void feedTransmitter(@Nullable ModuleNode.Id transmitter);

    @Nullable
    Frames audio();

    @FunctionalInterface
    interface Frames {
        byte @Nullable [] frame(long frame);
    }
}
