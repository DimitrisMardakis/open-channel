package dev.openchannel.power;

import dev.openchannel.compat.PowerGridSupport;
import dev.openchannel.config.OpenChannelConfig;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.energy.IEnergyStorage;

//takes FE from whatever feeds it (a power grid device connector, any FE cable) and keeps a device running on it.
//without power grid installed there is nothing to feed it, so the device always counts as powered
public final class ACPowerInput {
    private static final String TAG_POWER = "power";
    private static final String TAG_STORED = "stored";
    private static final String TAG_POWERED = "powered";
    private static final int RESERVE_TICKS = 20;
    private static final int RESTART_TICKS = 2;
    private static final int CATCH_UP = 2;

    private final ACDevice device;
    private final double powerFactor;
    private int demandFe;
    private int stored;
    private int takenThisTick;
    private int takenLastTick;
    private boolean powered = !PowerGridSupport.isEnabled();

    private final IEnergyStorage energy = new IEnergyStorage() {
        @Override
        public int receiveEnergy(int most, boolean simulate) {
            int room = Math.min(capacity() - stored, demandFe * CATCH_UP - takenThisTick);
            int taken = Math.max(0, Math.min(most, room));
            if (!simulate) {
                stored += taken;
                takenThisTick += taken;
            }
            return taken;
        }

        @Override
        public int extractEnergy(int most, boolean simulate) {
            return 0;
        }

        @Override
        public int getEnergyStored() {
            return stored;
        }

        @Override
        public int getMaxEnergyStored() {
            return capacity();
        }

        @Override
        public boolean canExtract() {
            return false;
        }

        @Override
        public boolean canReceive() {
            return true;
        }
    };

    public ACPowerInput(ACDevice device, double powerFactor) {
        this.device = device;
        this.powerFactor = powerFactor;
    }

    public IEnergyStorage energy() {
        return energy;
    }

    public boolean powered() {
        return powered;
    }

    public int demandFe() {
        return demandFe;
    }

    //FE fed in over the last tick
    public int intakeFe() {
        return takenLastTick;
    }

    public ACPower demand() {
        return ACPower.drawing(device.requestedWatts(), OpenChannelConfig.mainsVoltage(),
                OpenChannelConfig.mainsFrequency(), powerFactor);
    }

    public ACPower supply() {
        return powered ? demand() : ACPower.NONE;
    }

    //call once a tick on the server; true when something worth saving changed
    public boolean tick() {
        demandFe = feOf(device.requestedWatts());
        int before = stored;
        boolean was = powered;
        stored = Math.min(stored, capacity());
        if (!PowerGridSupport.isEnabled() || demandFe == 0) {
            powered = true;
        } else if (stored >= demandFe && (powered || stored >= demandFe * RESTART_TICKS)) {
            stored -= demandFe;
            powered = true;
        } else {
            powered = false;
        }
        takenLastTick = takenThisTick;
        takenThisTick = 0;
        if (powered != was) device.onPowerChanged(powered);
        return powered != was || stored != before;
    }

    private int capacity() {
        return demandFe * RESERVE_TICKS;
    }

    public static int feOf(double watts) {
        if (watts <= 0) return 0;
        return (int) Math.ceil(watts / (OpenChannelConfig.joulesPerFe() * SharedConstants.TICKS_PER_SECOND));
    }

    public void save(CompoundTag tag) {
        CompoundTag power = new CompoundTag();
        power.putInt(TAG_STORED, stored);
        power.putBoolean(TAG_POWERED, powered);
        tag.put(TAG_POWER, power);
    }

    public void load(CompoundTag tag) {
        if (!tag.contains(TAG_POWER)) return;
        CompoundTag power = tag.getCompound(TAG_POWER);
        stored = Math.max(0, power.getInt(TAG_STORED));
        powered = power.getBoolean(TAG_POWERED) || !PowerGridSupport.isEnabled();
    }
}
