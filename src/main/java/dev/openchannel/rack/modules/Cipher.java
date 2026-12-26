package dev.openchannel.rack.modules;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.WheelLink;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.registry.ModItems;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class Cipher {
    private static final float FIRST_WHEEL = 3.2f;
    private static final float WHEEL_SPACING = 2.05f;

    private record Wheel(int wheel) implements WheelLink {
        @Override
        public int notches() {
            return ScrambleCode.LETTERS;
        }

        @Override
        public boolean turn(RackBlockEntity rack, int bay, int steps, @Nullable Player player) {
            return turnWheel(rack, bay, wheel, steps);
        }
    }

    private Cipher() {}

    public static ModuleBehaviour behaviour() {
        ModuleBehaviour.Builder panel = ModuleBehaviour.builder();
        panel.jack("Audio", 2.5f, 2f, 0, 1);
        panel.jack("Audio", 13.5f, 2f, 1, 0);
        for (int wheel = 0; wheel < ScrambleCode.CIPHER_WHEELS; wheel++) {
            panel.wheel("Letter " + (wheel + 1), FIRST_WHEEL + wheel * WHEEL_SPACING, 3.5f, new Wheel(wheel));
        }
        return panel.toggle("Relay", 13.55f, 4.05f, Scrambler.RELAY_SWITCH)
                .lamp("Code", 13.55f, 2.17f, (stack, status) -> (status & Scrambler.GOOD) != 0
                        ? Lamp.Color.GREEN : (status & Scrambler.WRONG) != 0 ? Lamp.Color.RED : null)
                .surplus()
                .status(Scrambler::statusOf)
                .routing((port, in, config, out) -> {})
                .unchained()
                .watts(60.0)
                .build();
    }

    public static boolean isCipher(@Nullable ItemStack stack) {
        return stack != null && stack.is(ModItems.CIPHER.get());
    }

    public static ScrambleCode codeOf(MinecraftServer server, ItemStack stack) {
        return Scrambler.codeOf(server, stack);
    }

    public static void setCode(RackBlockEntity rack, int bay, ScrambleCode code) {
        Scrambler.setCode(rack, bay, new ScrambleCode(code.value(), ScrambleCode.CIPHER, null));
    }

    private static boolean turnWheel(RackBlockEntity rack, int bay, int wheel, int steps) {
        if (!(rack.getLevel() instanceof ServerLevel level)) return false;
        ScrambleCode was = codeOf(level.getServer(), rack.moduleAt(bay)), now = was.turned(wheel, steps);
        if (now.equals(was)) return false;
        setCode(rack, bay, now);
        return true;
    }

    public static List<ScrambleCode> codesOf(@Nullable ServerLevel level, List<ItemStack> modules) {
        if (level == null) return List.of();
        List<ScrambleCode> codes = new ArrayList<>();
        for (ItemStack stack : modules) {
            if (!isCipher(stack)) continue;
            ScrambleCode code = codeOf(level.getServer(), stack);
            if (!code.isNone()) codes.add(code);
        }
        return codes;
    }
}
