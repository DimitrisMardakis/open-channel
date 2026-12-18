package dev.openchannel.power;

import net.neoforged.neoforge.energy.IEnergyStorage;

//a block entity that runs on mains power: own an ACPowerInput, tick it, and list the type in ACDevices
public interface ACDevice {
    ACPowerInput power();

    //where FE fed into this block goes: its own input unless it passes power on to something else
    default IEnergyStorage energyInput() {
        return power().energy();
    }

    double requestedWatts();

    default void onPowerChanged(boolean powered) {}
}
