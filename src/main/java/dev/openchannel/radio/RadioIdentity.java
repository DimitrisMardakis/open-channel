package dev.openchannel.radio;

import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.registry.ModDataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

public final class RadioIdentity {
    private static final long SENDING_HALF = 0x53504C4954000000L;

    private Map<UUID, ItemStack> previousHolders = Map.of();

    public int assign(Collection<? extends Player> players) {
        List<ItemStack> withoutId = new ArrayList<>();
        Map<UUID, List<ItemStack>> byId = new LinkedHashMap<>();

        for (Player player : players) {
            forEachRadio(player, stack -> {
                UUID id = stack.get(ModDataComponents.RADIO_ID.get());
                if (id == null) withoutId.add(stack);
                else byId.computeIfAbsent(id, key -> new ArrayList<>()).add(stack);
            });
        }

        Map<UUID, ItemStack> holders = new HashMap<>();
        for (var entry : byId.entrySet()) {
            List<ItemStack> stacks = entry.getValue();
            ItemStack previous = previousHolders.get(entry.getKey());
            ItemStack keeper = stacks.stream().filter(stack -> stack == previous).findFirst().orElse(stacks.get(0));
            holders.put(entry.getKey(), keeper);
            for (ItemStack stack : stacks) {
                if (stack != keeper) withoutId.add(stack);
            }
        }

        for (ItemStack stack : withoutId) {
            UUID fresh = UUID.randomUUID();
            stack.set(ModDataComponents.RADIO_ID.get(), fresh);
            holders.put(fresh, stack);
        }

        previousHolders = holders;
        return withoutId.size();
    }

    public void reset() {
        previousHolders = Map.of();
    }

    public static UUID sendingHalf(UUID id) {
        return new UUID(id.getMostSignificantBits() ^ SENDING_HALF, id.getLeastSignificantBits());
    }

    public static void forEachRadio(Player player, Consumer<ItemStack> action) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (HandheldRadioItem.isRadio(stack)) action.accept(stack);
        }
        ItemStack carried = player.containerMenu.getCarried();
        if (HandheldRadioItem.isRadio(carried)) action.accept(carried);
    }
}
