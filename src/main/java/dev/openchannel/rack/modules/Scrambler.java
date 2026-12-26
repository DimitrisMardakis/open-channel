package dev.openchannel.rack.modules;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.ControlLink;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.WheelLink;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Hearing;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.radio.ScrambleSeal;
import dev.openchannel.radio.ScrambleStep;
import dev.openchannel.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class Scrambler {
    public static final int GOOD = 2;
    public static final int WRONG = 4;
    private static final String SEALED = "sealed_code";
    private static final String LOCKS = "locks";
    static final ControlLink RELAY_SWITCH = new RelaySwitch();
    private static final float FIRST_WHEEL = 6.13f;
    private static final float WHEEL_SPACING = 1.57f;

    private record Wheel(int wheel) implements WheelLink {
        @Override
        public boolean turn(RackBlockEntity rack, int bay, int steps, @Nullable Player player) {
            return turnWheel(rack, bay, wheel, steps);
        }
    }

    private record RelaySwitch() implements ControlLink {
        @Override
        public double read(ItemStack stack) {
            return locks(stack) ? 1 : 0;
        }

        @Override
        public String show(ItemStack stack) {
            return locks(stack) ? "ENCRYPT" : "DECRYPT";
        }

        @Override
        public boolean turn(RackBlockEntity rack, int bay, int steps, @Nullable Player player) {
            setLocks(rack, bay, !locks(rack.moduleAt(bay)));
            return true;
        }
    }

    private Scrambler() {}

    public static boolean locks(ItemStack stack) {
        CustomData values = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        return values.contains(LOCKS) && values.copyTag().getBoolean(LOCKS);
    }

    public static void setLocks(RackBlockEntity rack, int bay, boolean locks) {
        CustomData.update(DataComponents.CUSTOM_DATA, rack.moduleAt(bay), tag -> {
            if (locks) tag.putBoolean(LOCKS, true);
            else tag.remove(LOCKS);
        });
        rack.moduleChanged();
    }

    public static ModuleBehaviour behaviour() {
        ModuleBehaviour.Builder panel = ModuleBehaviour.builder();
        panel.jack("Audio", 2.5f, 2f, 0, 1);
        panel.jack("Audio", 13.5f, 2f, 1, 0);
        for (int wheel = 0; wheel < ScrambleCode.WHEELS; wheel++) {
            panel.wheel("Code " + (wheel + 1), FIRST_WHEEL + wheel * WHEEL_SPACING, 1.5f, new Wheel(wheel));
        }
        return panel.toggle("Relay", 12.85f, 1.5f, RELAY_SWITCH)
                .lamp("Code", 13.95f, 1.5f, (stack, status) -> (status & GOOD) != 0 ? Lamp.Color.GREEN
                        : (status & WRONG) != 0 ? Lamp.Color.RED : null)
                .surplus()
                .status(Scrambler::statusOf)
                .routing((port, in, config, out) -> {})
                .unchained()
                .watts(10.0)
                .build();
    }

    public static boolean isScrambler(@Nullable ItemStack stack) {
        return stack != null && stack.is(ModItems.SCRAMBLER.get());
    }

    public static ScrambleCode codeOf(MinecraftServer server, ItemStack stack) {
        if (Rsa.isRsa(stack)) return Rsa.codeOf(server, stack);
        CustomData values = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        if (!values.contains(SEALED)) return ScrambleCode.NONE;
        var tag = values.copyTag();
        return tag.hasUUID(SEALED) ? ScrambleSeal.of(server).open(tag.getUUID(SEALED)) : ScrambleCode.NONE;
    }

    public static void setCode(RackBlockEntity rack, int bay, ScrambleCode code) {
        if (!(rack.getLevel() instanceof ServerLevel level)) return;
        UUID sealed = ScrambleSeal.of(level.getServer()).close(code);
        CustomData.update(DataComponents.CUSTOM_DATA, rack.moduleAt(bay), tag -> {
            if (sealed == null) tag.remove(SEALED);
            else tag.putUUID(SEALED, sealed);
        });
        rack.moduleChanged();
    }

    private static boolean turnWheel(RackBlockEntity rack, int bay, int wheel, int steps) {
        if (!(rack.getLevel() instanceof ServerLevel level)) return false;
        ScrambleCode was = codeOf(level.getServer(), rack.moduleAt(bay)), now = was.turned(wheel, steps);
        if (now.equals(was)) return false;
        setCode(rack, bay, now);
        return true;
    }

    public static List<ScrambleCode> codesOf(@Nullable ServerLevel level, List<ItemStack> modules) {
        return stepsOf(level, modules).stream().map(ScrambleStep::code).toList();
    }

    public static List<ScrambleStep> stepsOf(@Nullable ServerLevel level, List<ItemStack> modules) {
        if (level == null) return List.of();
        List<ScrambleStep> steps = new ArrayList<>();
        for (ItemStack stack : modules) {
            if (Interceptor.isInterceptor(stack)) {
                ScrambleCode code = Interceptor.crackedCode(level.getServer(), stack);
                if (code != null) steps.add(ScrambleStep.open(code));
                continue;
            }
            if (!isScrambler(stack) && !Cipher.isCipher(stack) && !Rsa.isRsa(stack)) continue;
            ScrambleCode code = codeOf(level.getServer(), stack);
            if (!code.isNone()) steps.add(new ScrambleStep(code, locks(stack)));
        }
        return steps;
    }

    public static int statusOf(ServerLevel level, ModuleNode.Id id, ItemStack stack) {
        ScrambleCode code = codeOf(level.getServer(), stack);
        if (code.isNone()) return Lamp.WORKING;
        RackModuleStore.SoundLine line = RackModuleStore.of(level).soundInto(id);
        if (line == null) return Lamp.WORKING;
        if (line.receiver() == null) {
            return sending(code, ScrambleCode.passAll(codesOf(level, line.before()), ScrambleCode.NONE));
        }
        ScrambleCode heard = heardBy(level, line.receiver());
        ScrambleCode sound = heard == null ? ScrambleCode.NONE
                : ScrambleStep.through(stepsOf(level, line.before()), heard);
        return locks(stack) ? locking(sound) : receiving(code, sound);
    }

    public static int sending(ScrambleCode code, ScrambleCode sound) {
        return Lamp.WORKING | (code.opens(sound) ? GOOD : WRONG);
    }

    public static int locking(ScrambleCode sound) {
        return Lamp.WORKING | (sound.isNone() ? GOOD : WRONG);
    }

    public static int receiving(ScrambleCode code, ScrambleCode sound) {
        return sound.isNone() ? Lamp.WORKING : sending(code, sound);
    }

    @Nullable
    public static ScrambleCode heardBy(ServerLevel level, ModuleNode.Id receiver) {
        RackModuleStore store = RackModuleStore.of(level);
        ItemStack stack = store.moduleAt(receiver);
        UUID site = store.siteOf(receiver.rack());
        if (stack == null || site == null || !ModuleRadio.isOn(stack)) return null;
        BlockPos base = store.hearingBase(site, receiver);
        UUID tower = base == null ? null : AntennaStore.of(level).idAt(base);
        return tower == null ? null : Hearing.now(level).soundAt(tower, ModuleRadio.frequencyOf(stack));
    }
}
