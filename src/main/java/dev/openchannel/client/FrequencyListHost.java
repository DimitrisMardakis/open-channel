package dev.openchannel.client;

import dev.openchannel.radio.Frequency;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Optional;

public interface FrequencyListHost {
    BlockPos at();
    List<Frequency> frequencies();
    List<Frequency> blocked();
    boolean passesEverything();
    boolean siteList();
    int siteWired();
    void putFrequency(Optional<Frequency> replacing, Frequency now);
    void removeFrequency(Frequency frequency);
    void blockFrequency(Frequency frequency, boolean blocked);
    void setEverything(boolean everything);
    void refreshParent();
}
