package dev.openchannel.signal;

public final class CombinerLoss {
    public static final double DB_PER_DOUBLING = 3.0;

    private CombinerLoss() {}

    public static int doublings(int inputs) {
        return inputs <= 1 ? 0 : 32 - Integer.numberOfLeadingZeros(inputs - 1);
    }

    public static double lossDb(int inputs) {
        return DB_PER_DOUBLING * doublings(inputs);
    }
}
