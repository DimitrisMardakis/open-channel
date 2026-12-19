package dev.openchannel.rack;

@FunctionalInterface
public interface PortFunction {
    void process(int port, RackSignal in, ModuleConfig config, Outputs out);

    @FunctionalInterface
    interface Outputs {
        void emit(int port, RackSignal signal);
    }
}
