package dev.openchannel.rack.modules;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.radio.ScrambleSeal;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.registry.ModItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class Rsa {
    private static final String SEALED = "sealed_key";
    public static final int PAIRED = 2;

    private Rsa() {}

    public static ModuleBehaviour behaviour() {
        return ModuleBehaviour.builder()
                .jack("Audio", 2.5f, 2f, 0, 1)
                .jack("Audio", 13.5f, 2f, 1, 0)
                .slip(11.1f, 2.2f, Rsa::scrollingKey)
                .toggle("Relay", 13.1f, 4.7f, Scrambler.RELAY_SWITCH)
                .lamp("Key", Lamp.Color.GREEN, 9.2f, 4.7f, (stack, status) -> hasKey(stack))
                .lamp("Pair", 10.9f, 4.7f, (stack, status) -> (status & PAIRED) != 0
                        ? Lamp.Color.GREEN : Lamp.Color.RED)
                .surplus()
                .status(Rsa::statusOf)
                .routing((port, in, config, out) -> {})
                .unchained()
                .watts(250.0)
                .build();
    }

    public static boolean isRsa(@Nullable ItemStack stack) {
        return stack != null && stack.is(ModItems.RSA.get());
    }

    public static ScrambleCode codeOf(MinecraftServer server, ItemStack stack) {
        UUID sealed = sealedOf(stack);
        if (sealed == null) return ScrambleCode.NONE;
        ScrambleCode code = ScrambleSeal.of(server).open(sealed);
        return code.isRsa() ? code : ScrambleCode.NONE;
    }

    public static boolean setKey(RackBlockEntity rack, int bay, ScrambleCode code) {
        if (!(rack.getLevel() instanceof ServerLevel level)) return false;
        UUID sealed = ScrambleSeal.of(level.getServer()).close(code);
        setSealed(rack, bay, sealed);
        return sealed != null;
    }

    public static boolean pair(RackBlockEntity rack, int bay, ItemStack card) {
        if (!(rack.getLevel() instanceof ServerLevel level)) return false;
        ItemStack module = rack.moduleAt(bay);
        if (!isRsa(module)) return false;
        UUID moduleKey = sealedOf(module);
        UUID cardKey = card.get(dev.openchannel.registry.ModDataComponents.RSA_KEY.get());
        if (cardKey != null) {
            setSealed(rack, bay, cardKey);
            return true;
        }
        if (moduleKey == null) {
            moduleKey = ScrambleSeal.of(level.getServer()).close(ScrambleCode.rsa(UUID.randomUUID()));
            if (moduleKey == null) return false;
            setSealed(rack, bay, moduleKey);
        }
        card.set(dev.openchannel.registry.ModDataComponents.RSA_KEY.get(), moduleKey);
        return true;
    }

    public static List<ScrambleCode> codesOf(@Nullable ServerLevel level, List<ItemStack> modules) {
        if (level == null) return List.of();
        List<ScrambleCode> codes = new ArrayList<>();
        for (ItemStack stack : modules) {
            if (!isRsa(stack)) continue;
            ScrambleCode code = codeOf(level.getServer(), stack);
            if (!code.isNone()) codes.add(code);
        }
        return codes;
    }

    public static boolean hasKey(ItemStack stack) {
        return sealedOf(stack) != null;
    }

    public static boolean isPaired(ServerLevel level, ModuleNode.Id id, ItemStack stack) {
        UUID sealed = sealedOf(stack);
        if (sealed == null) return false;
        return RackModuleStore.of(level).installedEverywhere().stream()
                .anyMatch(found -> !(found.rackAt().equals(id.rack()) && found.bay() == id.bay())
                        && isRsa(found.stack()) && sealed.equals(sealedOf(found.stack())));
    }

    public static String keyText(@Nullable ItemStack stack) {
        UUID sealed = stack == null ? null : sealedOf(stack);
        return sealed == null ? "" : sealed.toString().replace("-", "").toUpperCase(Locale.ROOT);
    }

    private static String scrollingKey(ItemStack stack) {
        String key = keyText(stack);
        if (key.isEmpty()) return "NO KEY";
        int visible = 6;
        String loop = key + " ";
        int at = (int) ((System.currentTimeMillis() / 120) % loop.length());
        StringBuilder out = new StringBuilder(visible);
        for (int i = 0; i < visible; i++) out.append(loop.charAt((at + i) % loop.length()));
        return out.toString();
    }

    @Nullable
    public static UUID sealedOf(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return tag.hasUUID(SEALED) ? tag.getUUID(SEALED) : null;
    }

    private static void setSealed(RackBlockEntity rack, int bay, @Nullable UUID sealed) {
        CustomData.update(DataComponents.CUSTOM_DATA, rack.moduleAt(bay), tag -> {
            if (sealed == null) tag.remove(SEALED);
            else tag.putUUID(SEALED, sealed);
        });
        rack.moduleChanged();
    }

    private static int statusOf(ServerLevel level, ModuleNode.Id id, ItemStack stack) {
        return Lamp.WORKING | (isPaired(level, id, stack) ? PAIRED : 0);
    }
}
