package dev.openchannel.radio;

public record FrequencyBand(Frequency minimum, Frequency maximum) {
    public FrequencyBand {
        if (minimum.compareTo(maximum) > 0) {
            throw new IllegalArgumentException("Band minimum " + minimum + " is above maximum " + maximum);
        }
    }

    public int channelCount() {
        return maximum.hundredths() - minimum.hundredths() + 1;
    }

    public int wholeDigits() {
        return Math.max(2, Integer.toString(maximum.hundredths() / 100).length());
    }

    public boolean contains(Frequency frequency) {
        return frequency.compareTo(minimum) >= 0 && frequency.compareTo(maximum) <= 0;
    }

    public Frequency clamp(Frequency frequency) {
        if (frequency.compareTo(minimum) < 0) return minimum;
        if (frequency.compareTo(maximum) > 0) return maximum;
        return frequency;
    }

    public Frequency step(Frequency from, int steps) {
        int index = clamp(from).hundredths() - minimum.hundredths();
        int wrapped = Math.floorMod(index + steps, channelCount());
        return Frequency.ofHundredths(minimum.hundredths() + wrapped);
    }
}
