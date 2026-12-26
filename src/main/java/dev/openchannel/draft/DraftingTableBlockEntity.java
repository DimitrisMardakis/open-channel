package dev.openchannel.draft;

import dev.openchannel.config.OpenChannelConfig;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class DraftingTableBlockEntity extends BlockEntity {
    public static final int MOST_PINS = 64;
    private static final String PINS = "pins";

    private final Map<UUID, DraftPin> pins = new LinkedHashMap<>();

    public DraftingTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.DRAFTING_TABLE_BLOCK_ENTITY.get(), pos, state);
    }

    public List<DraftPin> pins() {
        return new ArrayList<>(pins.values());
    }

    public boolean put(DraftPin pin) {
        if (!pins.containsKey(pin.id()) && pins.size() >= MOST_PINS) return false;
        if (pin.equals(pins.put(pin.id(), pin))) return false;
        setChanged();
        return true;
    }

    public boolean remove(UUID id) {
        if (pins.remove(id) == null) return false;
        setChanged();
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        for (DraftPin pin : pins.values()) {
            DraftPin.CODEC.encodeStart(NbtOps.INSTANCE, pin).result().ifPresent(list::add);
        }
        tag.put(PINS, list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        pins.clear();
        for (Tag one : tag.getList(PINS, Tag.TAG_COMPOUND)) {
            if (pins.size() >= MOST_PINS) break;
            DraftPin.CODEC.parse(NbtOps.INSTANCE, one).result()
                    .ifPresent(pin -> pins.put(pin.id(), pin.checked(OpenChannelConfig.bandOrDefault())));
        }
    }
}
