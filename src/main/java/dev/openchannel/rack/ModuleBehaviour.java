package dev.openchannel.rack;

import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

public record ModuleBehaviour(int inputs, int outputs, @Nullable PortFunction signal, @Nullable AudioFunction audio,
                              CompoundTag defaults) {
    public static final ModuleBehaviour NONE = new ModuleBehaviour(1, 1, null, null, new CompoundTag());

    public ModuleBehaviour {
        inputs = Math.max(1, inputs);
        outputs = Math.max(1, outputs);
        defaults = defaults.copy();
    }

    public boolean programmed() {
        return signal != null || audio != null;
    }

    public void process(int port, RackSignal in, ModuleConfig config, PortFunction.Outputs out) {
        if (signal == null) out.emit(0, in);
        else signal.process(port, in, config, out);
    }

    @Override
    public CompoundTag defaults() {
        return defaults.copy();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private int inputs = 1;
        private int outputs = 1;
        @Nullable
        private PortFunction signal;
        @Nullable
        private AudioFunction audio;
        private final CompoundTag defaults = new CompoundTag();

        private Builder() {}

        public Builder ports(int inputs, int outputs) {
            this.inputs = inputs;
            this.outputs = outputs;
            return this;
        }

        public Builder signal(SignalFunction function) {
            this.signal = (port, in, config, out) -> {
                RackSignal passed = function.apply(in, config);
                if (passed != null) out.emit(0, passed);
            };
            return this;
        }

        public Builder routing(PortFunction function) {
            this.signal = function;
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
            return new ModuleBehaviour(inputs, outputs, signal, audio, defaults);
        }
    }
}
