package dev.openchannel.draft;

import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.BlockSource;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

public sealed interface DraftSpot permits DraftPin, DraftTower {
    UUID id();

    String name();

    int x();

    int z();

    List<Frequency> sends();

    Antenna standing(ResourceKey<Level> dimension, BlockSource ground);
}
