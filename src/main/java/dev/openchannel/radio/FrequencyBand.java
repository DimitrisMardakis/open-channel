package dev.openchannel.radio;

import java.util.ArrayList;
import java.util.List;

public record FrequencyBand(Frequency minimum, Frequency maximum, List<Part> parts) {
    public record Part(int lowest, int highest) {
        int channels() {
            return highest - lowest + 1;
        }
    }

    public FrequencyBand(Frequency minimum, Frequency maximum) {
        this(minimum, maximum, List.of(new Part(minimum.hundredths(), maximum.hundredths())));
    }

    public FrequencyBand {
        if (minimum.compareTo(maximum) > 0) {
            throw new IllegalArgumentException("Band minimum " + minimum + " is above maximum " + maximum);
        }
    }

    public FrequencyBand only(BandPlan plan) {
        List<Part> inside = new ArrayList<>();
        for (BandPlan.Band band : plan.bands()) {
            int lowest = Math.max(minimum.hundredths(), band.minimum().hundredths());
            int highest = Math.min(maximum.hundredths(), band.maximum().hundredths());
            if (lowest <= highest) inside.add(new Part(lowest, highest));
        }
        return inside.isEmpty() ? this : new FrequencyBand(Frequency.ofHundredths(inside.getFirst().lowest()),
                Frequency.ofHundredths(inside.getLast().highest()), List.copyOf(inside));
    }

    public int channelCount() {
        int channels = 0;
        for (Part part : parts) channels += part.channels();
        return channels;
    }

    public int wholeDigits() {
        return Math.max(2, Integer.toString(maximum.hundredths() / 100).length());
    }

    public boolean contains(Frequency frequency) {
        return clamp(frequency).equals(frequency);
    }

    public Frequency clamp(Frequency frequency) {
        int wanted = frequency.hundredths(), nearest = minimum.hundredths();
        for (Part part : parts) {
            int here = Math.clamp(wanted, part.lowest(), part.highest());
            if (here == wanted) return frequency;
            if (Math.abs(here - wanted) < Math.abs(nearest - wanted)) nearest = here;
        }
        return Frequency.ofHundredths(nearest);
    }

    public Frequency step(Frequency from, int steps) {
        int start = clamp(from).hundredths(), before = 0;
        for (Part part : parts) {
            if (start <= part.highest()) {
                before += start - part.lowest();
                break;
            }
            before += part.channels();
        }
        int left = Math.floorMod(before + steps, channelCount());
        for (Part part : parts) {
            if (left < part.channels()) return Frequency.ofHundredths(part.lowest() + left);
            left -= part.channels();
        }
        return maximum;
    }
}
