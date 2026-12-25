package dev.openchannel.draft;

import dev.openchannel.signal.Beam;
import dev.openchannel.signal.LogPeriodic;
import dev.openchannel.signal.PanelPattern;
import dev.openchannel.signal.Yagi;
import dev.openchannel.signal.YagiSize;
import org.jetbrains.annotations.Nullable;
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
    COLLINEAR_3("collinear_3", Frequency.ofHundredths(9_800)),
    YAGI_SHORT("yagi_short", Frequency.ofHundredths(9_800)),
    YAGI_LONG("yagi_long", Frequency.ofHundredths(9_800)),
    LOG_PERIODIC_1("log_periodic_1", Frequency.ofHundredths(10_400)),
    LOG_PERIODIC_2("log_periodic_2", Frequency.ofHundredths(9_800)),
    LOG_PERIODIC_3("log_periodic_3", Frequency.ofHundredths(9_800));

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
        if (boom() > 0) return LogPeriodic.cutFor(boom(), frequency).carries(frequency);
        return AntennaMatching.fmBroadcast(frequency) != (this == TOWER);
    }

    public int sections() {
        return this == COLLINEAR_2 ? 2 : this == COLLINEAR_3 ? 3 : 0;
    }

    public int boom() {
        return switch (this) {
            case LOG_PERIODIC_1 -> 1;
            case LOG_PERIODIC_2 -> 2;
            case LOG_PERIODIC_3 -> 3;
            default -> 0;
        };
    }

    @Nullable
    public Beam beamFor(Frequency frequency) {
        if (boom() > 0) return LogPeriodic.cutFor(boom(), frequency);
        return yagi() == null ? null : Yagi.cutFor(yagi(), frequency);
    }

    @Nullable
    public YagiSize yagi() {
        return this == YAGI_SHORT ? YagiSize.SHORT : this == YAGI_LONG ? YagiSize.LONG : null;
    }

    public boolean aims() {
        return this == PANEL || yagi() != null || boom() > 0;
    }

    public boolean turns() {
        Beam beam = beamFor(usual);
        return beam == null || beam.turns();
    }

    public double beamDegrees(Frequency frequency) {
        Beam beam = beamFor(frequency);
        return beam == null ? PanelPattern.BEAMWIDTH_DEGREES : beam.beamDegrees();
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
