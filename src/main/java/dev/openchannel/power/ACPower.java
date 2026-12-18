package dev.openchannel.power;

//one reading of single phase ac power: not a waveform, just the values most calculations need
public record ACPower(double rmsVoltage, double rmsCurrent, double frequency, double powerFactor) {
    public static final ACPower NONE = new ACPower(0, 0, 0, 1);

    private static final double ROOT_TWO = Math.sqrt(2);

    public ACPower {
        if (rmsVoltage < 0 || rmsCurrent < 0 || frequency < 0) {
            throw new IllegalArgumentException("negative ac reading: " + rmsVoltage + " V, " + rmsCurrent + " A, "
                    + frequency + " Hz");
        }
        if (!(powerFactor > 0 && powerFactor <= 1)) {
            throw new IllegalArgumentException("power factor must be above 0 and at most 1: " + powerFactor);
        }
    }

    public static ACPower drawing(double watts, double rmsVoltage, double frequency, double powerFactor) {
        double current = watts > 0 && rmsVoltage > 0 ? watts / (rmsVoltage * powerFactor) : 0;
        return new ACPower(rmsVoltage, current, frequency, powerFactor);
    }

    public boolean live() {
        return rmsVoltage > 0 && frequency > 0;
    }

    public double peakVoltage() {
        return rmsVoltage * ROOT_TWO;
    }

    public double peakToPeakVoltage() {
        return 2 * peakVoltage();
    }

    public double peakCurrent() {
        return rmsCurrent * ROOT_TWO;
    }

    public double apparentPower() {
        return rmsVoltage * rmsCurrent;
    }

    public double realPower() {
        return apparentPower() * powerFactor;
    }

    public double reactivePower() {
        return apparentPower() * Math.sqrt(1 - powerFactor * powerFactor);
    }

    public double phaseAngle() {
        return Math.acos(powerFactor);
    }

    public double period() {
        return frequency == 0 ? 0 : 1 / frequency;
    }

    public double angularFrequency() {
        return 2 * Math.PI * frequency;
    }

    public double impedance() {
        return rmsCurrent == 0 ? Double.POSITIVE_INFINITY : rmsVoltage / rmsCurrent;
    }

    public double instantVoltage(double seconds) {
        return peakVoltage() * Math.sin(angularFrequency() * seconds);
    }

    public double instantCurrent(double seconds) {
        return peakCurrent() * Math.sin(angularFrequency() * seconds - phaseAngle());
    }
}
