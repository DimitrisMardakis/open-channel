package dev.openchannel.signal;

import dev.openchannel.radio.RadioNetwork.RadioDevice;

@FunctionalInterface
public interface LinkLosses {
    LinkLosses NONE = (a, b) -> 0f;

    float lossDb(RadioDevice a, RadioDevice b);

    default float coverLossDb(RadioDevice device) {
        return 0f;
    }

    default float entryLossDb(RadioDevice radio, Antenna mast) {
        return coverLossDb(radio);
    }
}
