package dev.openchannel.signal;

import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;

public final class FrequencySplit {
    public static final int LEAST_CHANNELS = 3;
    public static final int DIPLEXER_RATIO = 2;

    private FrequencySplit() {}

    public static double leastGapHz(Frequency a, Frequency b) {
        return LEAST_CHANNELS * Math.max(BandPlan.DEFAULT.band(a).channelSpacingHz(),
                BandPlan.DEFAULT.band(b).channelSpacingHz());
    }

    public static boolean channelsApart(Frequency a, Frequency b) {
        return Math.abs(a.hertz() - b.hertz()) >= leastGapHz(a, b);
    }

    public static boolean sameChannel(Frequency a, Frequency b) {
        return Math.abs(a.hertz() - b.hertz()) < leastGapHz(a, b) / LEAST_CHANNELS;
    }

    private static boolean farApart(Frequency a, Frequency b) {
        int low = Math.min(a.hundredths(), b.hundredths()), high = Math.max(a.hundredths(), b.hundredths());
        return high >= (long) DIPLEXER_RATIO * low;
    }

    public static boolean fitsDiplexer(Frequency a, Frequency b) {
        return channelsApart(a, b) && farApart(a, b);
    }

    public static boolean fitsDuplexer(Frequency a, Frequency b) {
        return channelsApart(a, b) && !farApart(a, b);
    }
}
