package dev.openchannel.rack.modules;

import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.ModuleConfig;
import net.minecraft.nbt.CompoundTag;

public final class RobotVoice {
    public static final double SAMPLE_RATE = 48_000.0;
    public static final String HZ = "hz";
    public static final String MIX = "mix";
    private static final String PHASE = "phase";

    private RobotVoice() {}

    public static ModuleBehaviour behaviour() {
        return ModuleBehaviour.builder()
                .knob(HZ, "Pitch", 3.2f, 1.5f, 20, 200, 5, 60, hz -> Math.round(hz) + " Hz")
                .knob(MIX, "Mix", 12.8f, 1.5f, 0, 1, 0.05, 1, mix -> Math.round(mix * 100) + "%")
                .surplus()
                .audio(RobotVoice::apply)
                .build();
    }

    public static void apply(short[] pcm, ModuleConfig config, CompoundTag state) {
        double step = 2 * Math.PI * Math.max(0.0, config.getDouble(HZ, 60.0)) / SAMPLE_RATE;
        double mix = Math.clamp(config.getDouble(MIX, 1.0), 0.0, 1.0);
        double phase = state.getDouble(PHASE);
        for (int i = 0; i < pcm.length; i++) {
            double wet = pcm[i] * Math.sin(phase);
            pcm[i] = (short) Math.clamp(Math.round(pcm[i] * (1 - mix) + wet * mix), Short.MIN_VALUE, Short.MAX_VALUE);
            phase += step;
        }
        state.putDouble(PHASE, phase % (2 * Math.PI));
    }
}
