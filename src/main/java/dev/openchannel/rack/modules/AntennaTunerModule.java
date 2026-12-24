package dev.openchannel.rack.modules;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.ControlLink;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.Gauge;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.radio.BandPlan;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AntennaMatching;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public class AntennaTunerModule {
    public static final int LINE = 0;
    public static final int ANTENNA = 1;
    public static final double NEEDLE_END = AntennaMatching.WIDE_BANDWIDTH;
    private static final String TAG_TUNED = "tuned";
    private static final int NEEDLE_STEPS = 100;

    private AntennaTunerModule() {}

    public static ModuleBehaviour behaviour() {
        return jacks().build();
    }

    public static ModuleBehaviour matchBehaviour(AntennaMatch match, float u) {
        return jacks()
                .gauge("Mismatch", u, 2.2f, 1f, match == AntennaMatch.WIDE ? Gauge.Scale.WIDE : Gauge.Scale.NARROW,
                        (stack, status) -> (double) (status >> 1) / NEEDLE_STEPS,
                        (stack, status) -> words(match, stack, status))
                .button("Tune", u, 5.2f, new TuneButton())
                .surplus()
                .status((level, id, stack) -> {
                    List<Frequency> wanted = RackModuleStore.of(level).toTuneTo(id);
                    return wanted.isEmpty() ? 0 : Lamp.WORKING | needle(mismatch(tuningOf(stack), wanted)) << 1;
                })
                .build();
    }

    private static Component words(AntennaMatch match, ItemStack stack, int status) {
        if (!Lamp.working(status)) return Component.translatable("message.openchannel.mismatch_no_radio");
        if (tuningOf(stack).isEmpty()) return Component.translatable("message.openchannel.mismatch_untuned");
        int needle = status >> 1;
        double limit = AntennaMatching.bandwidth(match) * 100;
        double percent = needle * NEEDLE_END * 100 / NEEDLE_STEPS;
        String allowed = Math.round(limit) + "%";
        if (needle >= NEEDLE_STEPS) {
            return Component.translatable("message.openchannel.mismatch_far", Math.round(percent) + "%", allowed);
        }
        return Component.translatable(percent > limit + 1.0e-6 ? "message.openchannel.mismatch_over" : "message.openchannel.mismatch_fine",
                String.format(Locale.ROOT, "%.1f%%", percent), allowed);
    }

    private static ModuleBehaviour.Builder jacks() {
        return ModuleBehaviour.builder()
                .jack("Line", 3f, 4f)
                .jack("Antenna", 13f, 4f)
                .routing((port, in, config, out) -> out.emit(port == LINE ? ANTENNA : LINE, in))
                .unchained();
    }

    private static final class TuneButton implements ControlLink {
        @Override
        public double read(ItemStack stack) {
            return 0;
        }

        @Override
        public String show(ItemStack stack) {
            List<Frequency> tuning = tuningOf(stack);
            return tuning.isEmpty() ? "not tuned"
                    : tuning.stream().map(BandPlan.DEFAULT::display).collect(Collectors.joining(", "));
        }

        @Override
        public boolean turn(RackBlockEntity rack, int bay, int steps, @Nullable Player player) {
            if (!(rack.getLevel() instanceof ServerLevel level)) return false;
            List<Frequency> wanted = RackModuleStore.of(level).toTuneTo(new ModuleNode.Id(rack.getBlockPos(), bay));
            if (wanted.isEmpty()) {
                Controls.refuse(player, Component.translatable("message.openchannel.tune_nothing"));
                return false;
            }
            ItemStack stack = rack.moduleAt(bay);
            if (wanted.equals(tuningOf(stack))) return true;
            setTuning(stack, wanted);
            rack.moduleChanged();
            return true;
        }
    }

    public static List<Frequency> tuningOf(ItemStack stack) {
        CustomData values = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        if (!values.contains(TAG_TUNED)) return List.of();
        return Arrays.stream(values.copyTag().getIntArray(TAG_TUNED)).filter(hundredths -> hundredths >= 0)
                .mapToObj(Frequency::ofHundredths).toList();
    }

    private static void setTuning(ItemStack stack, List<Frequency> tuning) {
        int[] hundredths = tuning.stream().mapToInt(Frequency::hundredths).toArray();
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putIntArray(TAG_TUNED, hundredths));
    }

    public static double mismatch(List<Frequency> tuning, List<Frequency> wanted) {
        return wanted.stream().mapToDouble(frequency -> tuning.stream()
                .mapToDouble(center -> AntennaMatching.offset(frequency, center.hertz())).min()
                .orElse(Double.POSITIVE_INFINITY)).max().orElse(0.0);
    }

    private static int needle(double mismatch) {
        return (int) Math.ceil(Math.min(1.0, mismatch / NEEDLE_END) * NEEDLE_STEPS);
    }

    public static boolean isTuner(ItemStack stack) {
        return matchOf(stack) != AntennaMatch.NONE;
    }

    public static AntennaMatch matchOf(ItemStack stack) {
        if (stack.is(ModItems.WIDE_MATCH.get())) return AntennaMatch.WIDE;
        if (stack.is(ModItems.HIGH_Q_MATCH.get())) return AntennaMatch.HIGH_Q;
        if (stack.is(ModItems.AUTO_TUNE_MOTOR.get())) return AntennaMatch.AUTO;
        return AntennaMatch.NONE;
    }
}
