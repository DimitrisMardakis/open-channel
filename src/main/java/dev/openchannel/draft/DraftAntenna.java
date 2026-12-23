package dev.openchannel.draft;

import com.mojang.serialization.Codec;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.AntennaMatching;
import dev.openchannel.signal.AntennaSize;
import net.minecraft.util.StringRepresentable;

public enum DraftAntenna implements StringRepresentable {
    TOWER("tower", Frequency.ofHundredths(100)),
    DIPOLE("dipole", Frequency.ofHundredths(9_800)),
    PANEL("panel", Frequency.ofHundredths(9_800)),
    COLLINEAR_2("collinear_2", Frequency.ofHundredths(9_800)),
    COLLINEAR_3("collinear_3", Frequency.ofHundredths(9_800));

    public static final Codec<DraftAntenna> CODEC = StringRepresentable.fromEnum(DraftAntenna::values);
    public static final int USUAL_BLOCKS = 32;

    private final String id;
    private final Frequency usual;

    DraftAntenna(String id, Frequency usual) {
        this.id = id;
        this.usual = usual;
    }

    public Frequency usualFrequency() {
        return usual;
    }

    public int usualHeight() {
        return this == TOWER ? (int) Math.round(AntennaSize.quarterWaveBlocks(usual)) : USUAL_BLOCKS;
    }

    public boolean fits(Frequency frequency) {
        return AntennaMatching.fmBroadcast(frequency) != (this == TOWER);
    }

    public int sections() {
        return this == COLLINEAR_2 ? 2 : this == COLLINEAR_3 ? 3 : 0;
    }

    public DraftAntenna next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public String translationKey() {
        return "screen.openchannel.draft_antenna_" + id;
    }

    @Override
    public String getSerializedName() {
        return id;
    }
}
