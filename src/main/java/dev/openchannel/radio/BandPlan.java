package dev.openchannel.radio;

import java.util.List;
import java.util.Locale;

public final class BandPlan {
    public enum Unit {
        KHZ("kHz"), MHZ("MHz");

        private final String label;

        Unit(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record Band(String id, String name, Frequency minimum, Frequency maximum, Modulation modulation,
                       Unit unit, int decimals, double channelSpacingHz, double occupiedBandwidthHz,
                       double receiverBandwidthHz) {
        public Band {
            if (minimum.compareTo(maximum) > 0) throw new IllegalArgumentException("Band minimum above maximum");
            if (decimals < 0 || decimals > 6) throw new IllegalArgumentException("Invalid decimals");
            if (!(channelSpacingHz > 0.0) || !(occupiedBandwidthHz > 0.0) || !(receiverBandwidthHz > 0.0)) {
                throw new IllegalArgumentException("Invalid bandwidth");
            }
        }

        public boolean contains(Frequency frequency) {
            return frequency.compareTo(minimum) >= 0 && frequency.compareTo(maximum) <= 0;
        }

        public String format(Frequency frequency) {
            return formatNumber(frequency) + " " + unit.label();
        }

        public String formatNumber(Frequency frequency) {
            if (unit == Unit.KHZ) {
                long khz = Math.round(frequency.hertz() / 1000.0);
                return decimals == 0 ? Long.toString(khz)
                        : String.format(Locale.ROOT, "%." + decimals + "f", frequency.hertz() / 1000.0);
            }
            return String.format(Locale.ROOT, "%." + decimals + "f", frequency.megahertz());
        }

        public String display(Frequency frequency) {
            return modulation.name() + " " + format(frequency);
        }
    }

    public static final Band AM_BROADCAST = new Band("am_broadcast", "AM broadcast",
            Frequency.ofHundredths(53), Frequency.ofHundredths(170), Modulation.AM, Unit.KHZ, 0,
            10_000.0, 10_000.0, 9_000.0);
    public static final Band FM_BROADCAST = new Band("fm_broadcast", "FM broadcast",
            Frequency.ofHundredths(8_800), Frequency.ofHundredths(10_800), Modulation.FM, Unit.MHZ, 2,
            200_000.0, 200_000.0, 200_000.0);
    public static final Band AVIATION_AM = new Band("aviation_am", "Aviation AM",
            Frequency.ofHundredths(11_800), Frequency.ofHundredths(13_697), Modulation.AM, Unit.MHZ, 3,
            25_000.0, 25_000.0, 25_000.0);
    public static final Band MARINE_FM = new Band("marine_fm", "Marine FM",
            Frequency.ofHundredths(15_600), Frequency.ofHundredths(16_202), Modulation.FM, Unit.MHZ, 3,
            25_000.0, 25_000.0, 25_000.0);
    public static final Band GENERAL = new Band("general", "General",
            Frequency.ofHundredths(0), Frequency.ofHundredths(999_999), Modulation.FM, Unit.MHZ, 2,
            10_000.0, 25_000.0, 25_000.0);

    public static final BandPlan DEFAULT = new BandPlan(List.of(AM_BROADCAST, FM_BROADCAST, AVIATION_AM, MARINE_FM));

    private final List<Band> bands;

    public BandPlan(List<Band> bands) {
        this.bands = List.copyOf(bands);
    }

    public List<Band> bands() {
        return bands;
    }

    public boolean defined(Frequency frequency) {
        for (Band band : bands) if (band.contains(frequency)) return true;
        return false;
    }

    public Band band(Frequency frequency) {
        for (Band band : bands) if (band.contains(frequency)) return band;
        return GENERAL;
    }

    public String format(Frequency frequency) {
        return band(frequency).format(frequency);
    }

    public String formatNumber(Frequency frequency) {
        return band(frequency).formatNumber(frequency);
    }

    public String display(Frequency frequency) {
        return band(frequency).display(frequency);
    }
}
