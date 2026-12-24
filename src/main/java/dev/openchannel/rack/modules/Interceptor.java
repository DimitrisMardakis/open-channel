package dev.openchannel.rack.modules;

import dev.openchannel.radio.Decoding;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Lamp;
import dev.openchannel.rack.ModuleBehaviour;
import dev.openchannel.rack.ModulePanel;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.radio.ScrambleCode;
import dev.openchannel.radio.ScrambleSeal;
import dev.openchannel.registry.ModItems;
import dev.openchannel.rack.circuit.ModuleNode;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class Interceptor {
    private static final String TARGET = "target";
    private static final String CRACKED = "cracked";
    private static final String LAST = "last";
    private static final String ATTEMPTS = "attempts";
    private static final String TIER = "tier";
    private static final String MOST = "most";
    private static final int ATTEMPTS_PER_TICK = 64;
    public static final int OPEN = 2;
    public static final int SEARCHING = 4;
    public static final int PROGRESS_LAMPS = 10;
    private static final int PROGRESS_SHIFT = 3;

    private Interceptor() {}

    public static ModuleBehaviour behaviour() {
        ModuleBehaviour.Builder panel = ModuleBehaviour.builder()
                .jack("Audio In", 2.5f, 2f, 0, 1)
                .jack("Audio Out", 13.5f, 2f, 1, 0)
                .strip(8f, 2.1f, lines -> lines);
        for (int i = 0; i < PROGRESS_LAMPS; i++) {
            int lamp = i;
            panel.lamp("Progress " + (lamp + 1), Lamp.Color.AMBER, 2.625f + lamp * 0.95f, 4.9f,
                    (stack, status) -> progressOf(status) > lamp);
        }
        return panel.lamp("State", 13.2f, 4.9f, (stack, status) -> (status & OPEN) != 0
                        ? dev.openchannel.rack.Lamp.Color.GREEN
                        : (status & SEARCHING) != 0 ? dev.openchannel.rack.Lamp.Color.AMBER : null)
                .surplus()
                .panel(Interceptor::panel)
                .routing((port, in, config, out) -> {})
                .unchained()
                .watts(50.0)
                .build();
    }

    public static boolean isInterceptor(@Nullable ItemStack stack) {
        return stack != null && stack.is(ModItems.INTERCEPTOR.get());
    }

    public static void tick(ServerLevel level, RackBlockEntity rack, int bay) {
        ItemStack stack = rack.moduleAt(bay);
        if (!isInterceptor(stack)) return;
        ModuleNode.Id id = new ModuleNode.Id(rack.getBlockPos(), bay);
        RackModuleStore.SoundLine line = RackModuleStore.of(level).soundInto(id);
        ScrambleCode heard = line == null || line.receiver() == null ? null
                : Scrambler.heardBy(level, line.receiver());
        step(rack, bay, heard);
    }

    public static void step(RackBlockEntity rack, int bay, @Nullable ScrambleCode heard) {
        if (!isInterceptor(rack.moduleAt(bay)) || !(rack.getLevel() instanceof ServerLevel level)) return;
        search(level, rack, bay, heard);
        Decoding.Place place = new Decoding.Place(level.dimension(), new ModuleNode.Id(rack.getBlockPos(), bay));
        float share = heard == null || heard.isNone() ? 0f : shareOf(rack.moduleAt(bay));
        if (share > 0f) Decoding.found(place, heard, share, System.currentTimeMillis());
        else Decoding.stop(place);
    }

    private static float shareOf(ItemStack stack) {
        UUIDHolder holder = read(stack);
        if (holder.cracked() != null) return 1f;
        return holder.most() <= 0 ? 0f : Math.min(1f, holder.attempts() / (float) holder.most());
    }

    public static boolean onlySearchedOn(ItemStack was, ItemStack now) {
        return isInterceptor(was) && isInterceptor(now) && java.util.Objects.equals(cracked(was), cracked(now));
    }

    private static void search(ServerLevel level, RackBlockEntity rack, int bay, @Nullable ScrambleCode heard) {
        ItemStack stack = rack.moduleAt(bay);
        if (heard == null || heard.isNone()) {
            if (targetTier(stack) != 0 || cracked(stack) != null) update(stack, null, 0, 0, 0, null);
            return;
        }
        ScrambleCode last = lastCode(level.getServer(), stack);
        if (last != null && !last.equals(heard)) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(LAST));
        }
        if (heard.isChain()) {
            if (targetTier(stack) != ScrambleCode.CHAIN) update(stack, null, ScrambleCode.CHAIN, 0, 0, null);
            return;
        }
        ScrambleSeal seal = ScrambleSeal.of(level.getServer());
        ScrambleCode stored = storedTarget(level.getServer(), stack);
        if (stored == null || !stored.equals(heard)) {
            int most = heard.isRsa() ? 0 : ScrambleCode.most(heard.tier()) + 1;
            update(stack, seal.close(heard), heard.tier(), most, 0, null);
            return;
        }
        UUIDHolder holder = read(stack);
        if (holder.cracked() != null) return;
        if (heard.isRsa()) {
            if (holder.attempts() != 0) update(stack, holder.target(), heard.tier(), 0, 0, null);
            return;
        }
        int attempts = Math.min(holder.most(), holder.attempts() + ATTEMPTS_PER_TICK);
        if (attempts >= holder.most()) {
            update(stack, holder.target(), heard.tier(), holder.most(), attempts, holder.target());
            rack.moduleChanged();
        } else {
            update(stack, holder.target(), heard.tier(), holder.most(), attempts, null);
        }
    }

    @Nullable
    public static ScrambleCode crackedCode(MinecraftServer server, ItemStack stack) {
        UUIDHolder holder = read(stack);
        if (holder.cracked() == null) return null;
        ScrambleCode code = ScrambleSeal.of(server).open(holder.cracked());
        return code.isNone() ? null : code;
    }

    @Nullable
    private static ScrambleCode lastCode(MinecraftServer server, ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!tag.hasUUID(LAST)) return null;
        ScrambleCode code = ScrambleSeal.of(server).open(tag.getUUID(LAST));
        return code.isNone() ? null : code;
    }

    @Nullable
    public static ScrambleCode storedTarget(MinecraftServer server, ItemStack stack) {
        UUIDHolder holder = read(stack);
        return holder.target() == null ? null : ScrambleSeal.of(server).open(holder.target());
    }

    public static List<ScrambleCode> codesOf(@Nullable ServerLevel level, List<ItemStack> modules) {
        if (level == null) return List.of();
        List<ScrambleCode> codes = new ArrayList<>();
        for (ItemStack stack : modules) {
            if (!isInterceptor(stack)) continue;
            ScrambleCode code = crackedCode(level.getServer(), stack);
            if (code != null) codes.add(code);
        }
        return codes;
    }

    private static String label(MinecraftServer server, ItemStack stack) {
        UUIDHolder holder = read(stack);
        if (holder.cracked() != null) {
            ScrambleCode code = crackedCode(server, stack);
            return code == null ? "OPEN" : "OPEN " + code.digits();
        }
        ScrambleCode last = lastCode(server, stack);
        if (last != null) return "LAST " + last.digits();
        if (holder.tier() == ScrambleCode.CHAIN) return "CHAIN";
        if (holder.tier() == ScrambleCode.RSA) return "RSA";
        if (holder.target() == null) return "NO SIGNAL";
        if (holder.most() <= 0) return "SEARCHING";
        int percent = (int) Math.min(100, Math.round(100.0 * holder.attempts() / holder.most()));
        return "SEARCHING " + percent + "%";
    }

    private static ModulePanel.Shown panel(ServerLevel level, ModuleNode.Id id, ItemStack stack, int page) {
        UUIDHolder holder = read(stack);
        int status = Lamp.WORKING | (int) (shareOf(stack) * PROGRESS_LAMPS) << PROGRESS_SHIFT
                | (holder.cracked() != null ? OPEN : holder.target() != null ? SEARCHING : 0);
        List<Component> lines = List.of(Component.literal(label(level.getServer(), stack)));
        return new ModulePanel.Shown(status, lines);
    }

    public static int progressOf(int status) {
        return status >> PROGRESS_SHIFT;
    }

    private static void update(ItemStack stack, @Nullable UUID target, int tier, int most, int attempts,
                               @Nullable UUID cracked) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            if (target == null) tag.remove(TARGET);
            else tag.putUUID(TARGET, target);
            if (cracked == null) tag.remove(CRACKED);
            else {
                tag.putUUID(CRACKED, cracked);
                tag.putUUID(LAST, cracked);
            }
            tag.putInt(TIER, tier);
            tag.putInt(MOST, most);
            tag.putInt(ATTEMPTS, attempts);
        });
    }

    private static int targetTier(ItemStack stack) {
        return read(stack).tier();
    }

    @Nullable
    private static UUID cracked(ItemStack stack) {
        return read(stack).cracked();
    }

    private static UUIDHolder read(ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return new UUIDHolder(tag.hasUUID(TARGET) ? tag.getUUID(TARGET) : null,
                tag.hasUUID(CRACKED) ? tag.getUUID(CRACKED) : null,
                tag.getInt(TIER), tag.getInt(MOST), tag.getInt(ATTEMPTS));
    }

    private record UUIDHolder(@Nullable UUID target, @Nullable UUID cracked, int tier, int most, int attempts) {}
}
