package dev.openchannel.rack;

import dev.openchannel.rack.modules.Scrambler;
import dev.openchannel.rack.modules.Cipher;
import dev.openchannel.rack.modules.Rsa;
import dev.openchannel.rack.modules.Interceptor;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public record ModuleChain(List<Step> steps) {
    public static final ModuleChain EMPTY = new ModuleChain(List.of());

    public record Step(ModuleBehaviour behaviour, ModuleConfig config) {}

    public ModuleChain {
        steps = List.copyOf(steps);
    }

    public static ModuleChain of(List<ItemStack> modules) {
        List<Step> steps = new ArrayList<>();
        for (ItemStack stack : modules) {
            if (!(stack.getItem() instanceof RackModuleItem module)
                    || Scrambler.isScrambler(stack) || Cipher.isCipher(stack) || Rsa.isRsa(stack)
                    || Interceptor.isInterceptor(stack)) continue;
            ModuleBehaviour behaviour = module.behaviour();
            steps.add(new Step(behaviour, ModuleConfig.of(stack, behaviour.defaults())));
        }
        return new ModuleChain(steps);
    }

    public boolean programmed() {
        for (Step step : steps) {
            if (step.behaviour().programmed()) return true;
        }
        return false;
    }

    public boolean hasAudio() {
        for (Step step : steps) {
            if (step.behaviour().audio() != null) return true;
        }
        return false;
    }

    @Nullable
    public RackSignal run(RackSignal in) {
        RackSignal signal = in;
        for (Step step : steps) {
            RackSignal[] out = new RackSignal[1];
            step.behaviour().process(0, signal, step.config(), (port, emitted) -> {
                if (port == 0 && out[0] == null) out[0] = emitted;
            });
            signal = out[0];
            if (signal == null) return null;
        }
        return signal;
    }

    public short[] runAudio(short[] pcm, List<CompoundTag> states) {
        while (states.size() < steps.size()) states.add(new CompoundTag());
        short[] out = pcm;
        for (int i = 0; i < steps.size(); i++) {
            AudioFunction function = steps.get(i).behaviour().audio();
            if (function == null) continue;
            if (out == pcm) out = pcm.clone();
            function.apply(out, steps.get(i).config(), states.get(i));
        }
        return out;
    }
}
