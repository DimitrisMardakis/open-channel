package dev.openchannel.rack;

import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.Modulation;
import net.minecraft.nbt.CompoundTag;

public record RackSignal(Frequency frequency, Modulation modulation, double marginDb, float pitch,
                         CompoundTag tags) {
    public RackSignal {
        tags = tags.copy();
    }

    public static RackSignal of(Frequency frequency, Modulation modulation, double marginDb) {
        return new RackSignal(frequency, modulation, marginDb, 1f, new CompoundTag());
    }

    public RackSignal withFrequency(Frequency frequency) {
        return new RackSignal(frequency, modulation, marginDb, pitch, tags);
    }

    public RackSignal withModulation(Modulation modulation) {
        return new RackSignal(frequency, modulation, marginDb, pitch, tags);
    }

    public RackSignal withMarginDb(double marginDb) {
        return new RackSignal(frequency, modulation, marginDb, pitch, tags);
    }

    public RackSignal plusDb(double db) {
        return withMarginDb(marginDb + db);
    }

    public RackSignal withPitch(float pitch) {
        return new RackSignal(frequency, modulation, marginDb, pitch, tags);
    }

    public RackSignal withTags(CompoundTag tags) {
        return new RackSignal(frequency, modulation, marginDb, pitch, tags);
    }

    @Override
    public CompoundTag tags() {
        return tags.copy();
    }
}
