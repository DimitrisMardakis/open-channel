package dev.openchannel.rack;

public enum ModuleSize {
    QUARTER(1, BayState.QUARTER),
    HALF(2, BayState.HALF),
    FULL(4, BayState.FULL);

    private final int bays;
    private final BayState startState;

    ModuleSize(int bays, BayState startState) {
        this.bays = bays;
        this.startState = startState;
    }

    public int bays() {
        return bays;
    }

    public BayState startState() {
        return startState;
    }
}
