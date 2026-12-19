package dev.openchannel.rack;

import org.jetbrains.annotations.Nullable;

@FunctionalInterface
public interface SignalFunction {
    @Nullable
    RackSignal apply(RackSignal in, ModuleConfig config);
}
