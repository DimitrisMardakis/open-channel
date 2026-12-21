package dev.openchannel.rack;

import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public record ModuleBehaviour(int inputs, int outputs, List<Port> ports, @Nullable PortFunction signal,
                              @Nullable AudioFunction audio, CompoundTag defaults, boolean chained) {
    public static final ModuleBehaviour NONE = builder().build();

    public ModuleBehaviour {
        ports = List.copyOf(ports);
        int in = 0, out = 0;
        for (Port port : ports) {
            if (port.takesIn()) in = Math.max(in, port.in() + 1);
            if (port.sendsOut()) out = Math.max(out, port.out() + 1);
        }
        inputs = Math.max(Math.max(1, inputs), in);
        outputs = Math.max(Math.max(1, outputs), out);
        defaults = defaults.copy();
    }

    public boolean programmed() {
        return signal != null || audio != null;
    }

    public void process(int port, RackSignal in, ModuleConfig config, PortFunction.Outputs out) {
        if (signal == null) out.emit(passOn(port), in);
        else signal.process(port, in, config, out);
    }

    public int passOn(int arrived) {
        return arrived >= 0 && arrived < outputs ? arrived : 0;
    }

    @Nullable
    public Port portAt(float u, float v) {
        Port best = null;
        float nearest = Port.REACH;
        for (Port port : ports) {
            float distance = port.distanceTo(u, v);
            if (distance <= nearest) {
                nearest = distance;
                best = port;
            }
        }
        return best;
    }

    @Nullable
    public Port input(int index) {
        for (Port port : ports) {
            if (port.takesIn() && port.in() == index) return port;
        }
        return null;
    }

    @Nullable
    public Port output(int index) {
        for (Port port : ports) {
            if (port.sendsOut() && port.out() == index) return port;
        }
        return null;
    }

    public int indexOf(Port port) {
        return ports.indexOf(port);
    }

    @Override
    public CompoundTag defaults() {
        return defaults.copy();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private static final float DEFAULT_V = 1.5f;
        private static final float SPACING = 2f;

        private int inputs = 1;
        private int outputs = 1;
        private final List<Port> placed = new ArrayList<>();
        private int nextIn;
        private int nextOut;
        @Nullable
        private PortFunction signal;
        @Nullable
        private SignalFunction simple;
        @Nullable
        private AudioFunction audio;
        private final CompoundTag defaults = new CompoundTag();
        private boolean chained = true;

        private Builder() {}

        public Builder unchained() {
            this.chained = false;
            return this;
        }

        public Builder ports(int inputs, int outputs) {
            this.inputs = inputs;
            this.outputs = outputs;
            return this;
        }

        public Builder input(String name, float u, float v) {
            placed.add(new Port(Port.Type.IN, nextIn++, -1, u, v, name));
            return this;
        }

        public Builder output(String name, float u, float v) {
            placed.add(new Port(Port.Type.OUT, -1, nextOut++, u, v, name));
            return this;
        }

        public Builder jack(String name, float u, float v) {
            placed.add(new Port(Port.Type.JACK, nextIn++, nextOut++, u, v, name));
            return this;
        }

        public Builder jack(String name, float u, float v, int in, int out) {
            placed.add(new Port(Port.Type.JACK, in, out, u, v, name));
            nextIn = Math.max(nextIn, in + 1);
            nextOut = Math.max(nextOut, out + 1);
            return this;
        }

        public Builder signal(SignalFunction function) {
            this.simple = function;
            this.signal = null;
            return this;
        }

        public Builder routing(PortFunction function) {
            this.signal = function;
            this.simple = null;
            return this;
        }

        public Builder audio(AudioFunction audio) {
            this.audio = audio;
            return this;
        }

        public Builder defaults(Consumer<CompoundTag> fill) {
            fill.accept(defaults);
            return this;
        }

        public ModuleBehaviour build() {
            List<Port> ports = new ArrayList<>(placed);
            if (placed.isEmpty() && inputs == 1 && outputs == 1) {
                ports.add(new Port(Port.Type.JACK, 0, 1, 2.5f, DEFAULT_V, "A"));
                ports.add(new Port(Port.Type.JACK, 1, 0, 13.5f, DEFAULT_V, "B"));
            } else if (placed.isEmpty()) {
                for (int i = 0; i < Math.max(1, inputs); i++) {
                    ports.add(new Port(Port.Type.IN, i, -1, 2.5f + i * SPACING, DEFAULT_V, "in " + (i + 1)));
                }
                for (int i = 0; i < Math.max(1, outputs); i++) {
                    ports.add(new Port(Port.Type.OUT, -1, i, 13.5f - i * SPACING, DEFAULT_V, "out " + (i + 1)));
                }
            }
            PortFunction routed = signal;
            if (simple != null) {
                SignalFunction function = simple;
                int outs = Math.max(1, outputs);
                for (Port port : ports) if (port.sendsOut()) outs = Math.max(outs, port.out() + 1);
                int count = outs;
                routed = (port, in, config, out) -> {
                    RackSignal passed = function.apply(in, config);
                    if (passed != null) out.emit(port >= 0 && port < count ? port : 0, passed);
                };
            }
            return new ModuleBehaviour(inputs, outputs, ports, routed, audio, defaults, chained);
        }
    }
}
