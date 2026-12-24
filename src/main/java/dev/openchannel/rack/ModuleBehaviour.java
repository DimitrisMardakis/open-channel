package dev.openchannel.rack;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import java.util.function.UnaryOperator;

public record ModuleBehaviour(int inputs, int outputs, List<Port> ports, List<Control> controls,
                              List<Lamp> lamps, List<Display> displays, List<Gauge> gauges,
                              @Nullable ModulePanel panel,
                              @Nullable PortFunction signal, @Nullable AudioFunction audio, CompoundTag defaults,
                              boolean chained, double watts, double losslessRange) {
    public static final ModuleBehaviour NONE = builder().build();

    public ModuleBehaviour {
        ports = List.copyOf(ports);
        controls = List.copyOf(controls);
        lamps = List.copyOf(lamps);
        displays = List.copyOf(displays);
        gauges = List.copyOf(gauges);
        if (controls.size() > Controls.MOST) throw new IllegalArgumentException("Too many controls: " + controls.size());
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
    public Control controlAt(float u, float v) {
        Control best = null;
        float nearest = Float.MAX_VALUE;
        for (Control control : controls) {
            float distance = control.distanceTo(u, v);
            if (distance <= control.reach() && distance < nearest) {
                nearest = distance;
                best = control;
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
        private static final float DEFAULT_V = 2f;
        private static final float SPACING = 2f;

        private int inputs = 1;
        private int outputs = 1;
        private final List<Port> placed = new ArrayList<>();
        private final List<Control> controls = new ArrayList<>();
        private final List<Lamp> lamps = new ArrayList<>();
        private final List<Display> displays = new ArrayList<>();
        private final List<Gauge> gauges = new ArrayList<>();
        @Nullable
        private ModulePanel panel;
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
        private double watts;
        private double losslessRange;

        private Builder() {}

        public Builder unchained() {
            this.chained = false;
            return this;
        }

        public Builder watts(double watts) {
            this.watts = Math.max(0.0, watts);
            return this;
        }

        public Builder losslessRange(double range) {
            this.losslessRange = Math.clamp(range, 0.0, 1.0);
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

        public Builder button(String name, float u, float v, ControlAction action) {
            controls.add(Control.button(name, u, v, action));
            return this;
        }

        public Builder button(String name, float u, float v, ControlLink link) {
            controls.add(Control.linked(Control.Kind.BUTTON, name, u, v, link));
            return this;
        }

        public Builder toggle(String name, float u, float v, ControlLink link) {
            controls.add(Control.linked(Control.Kind.SWITCH, name, u, v, link));
            return this;
        }

        public Builder knob(String name, float u, float v, ControlLink link) {
            controls.add(Control.linked(Control.Kind.KNOB, name, u, v, link));
            return this;
        }

        public Builder wheel(String name, float u, float v, WheelLink link) {
            controls.add(Control.linked(Control.Kind.WHEEL, name, u, v, link));
            return this;
        }

        public Builder lamp(String name, Lamp.Color color, float u, float v, Lamp.Lit lit) {
            return lamp(name, u, v, (stack, status) -> lit.lit(stack, status) ? color : null);
        }

        public Builder lamp(String name, float u, float v, Lamp.Glow glow) {
            lamps.add(new Lamp(name, u, v, glow));
            return this;
        }

        public Builder gauge(String name, float u, float v, float size, Gauge.Scale scale, Gauge.Reading reading,
                             Gauge.Words words) {
            gauges.add(new Gauge(name, u, v, size, scale, reading, words));
            return this;
        }

        public Builder display(float u, float v, java.util.function.Function<net.minecraft.world.item.ItemStack, String> text) {
            displays.add(new Display(Display.Size.SMALL, u, v,
                    (stack, readout) -> List.of(Component.literal(text.apply(stack)))));
            return this;
        }

        public Builder dial(float u, float v, java.util.function.Function<net.minecraft.world.item.ItemStack, String> text,
                            java.util.function.ToDoubleFunction<net.minecraft.world.item.ItemStack> needle) {
            displays.add(new Display(Display.Size.DIAL, u, v,
                    (stack, readout) -> List.of(Component.literal(text.apply(stack))), needle));
            return this;
        }

        public Builder surplus() {
            controls.replaceAll(Surplus::fitted);
            lamps.replaceAll(lamp -> lamp.sized(Surplus.SIZE));
            return this;
        }

        public Builder paper(float u, float v, UnaryOperator<List<Component>> lines) {
            displays.add(new Display(Display.Size.PAPER, u, v, (stack, readout) -> lines.apply(readout)));
            return this;
        }

        public Builder note(float u, float v, UnaryOperator<List<Component>> lines) {
            displays.add(new Display(Display.Size.NOTE, u, v, (stack, readout) -> lines.apply(readout)));
            return this;
        }

        public Builder slip(float u, float v, java.util.function.Function<net.minecraft.world.item.ItemStack, String> text) {
            displays.add(new Display(Display.Size.SLIP, u, v,
                    (stack, readout) -> List.of(Component.literal(text.apply(stack)))));
            return this;
        }

        public Builder strip(float u, float v, UnaryOperator<List<Component>> lines) {
            displays.add(new Display(Display.Size.STRIP, u, v, (stack, readout) -> lines.apply(readout)));
            return this;
        }

        public Builder label(String name, float u, float v, LabelLink link) {
            controls.add(Control.linked(Control.Kind.LABEL, name, u, v, link));
            return this;
        }

        public Builder status(ModuleStatus status) {
            return panel((level, id, stack, page) -> new ModulePanel.Shown(status.of(level, id, stack), List.of()));
        }

        public Builder panel(ModulePanel panel) {
            this.panel = panel;
            return this;
        }

        public Builder toggle(String key, String name, float u, float v, boolean start) {
            controls.add(Control.toggle(key, name, u, v, start));
            defaults.putBoolean(key, start);
            return this;
        }

        public Builder knob(String key, String name, float u, float v, double min, double max, double step,
                            double start, DoubleFunction<String> label) {
            controls.add(Control.knob(key, name, u, v, min, max, step, start, label));
            defaults.putDouble(key, start);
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
            return new ModuleBehaviour(inputs, outputs, ports, controls, lamps, displays, gauges, panel, routed, audio,
                    defaults, chained, watts, losslessRange);
        }
    }
}
