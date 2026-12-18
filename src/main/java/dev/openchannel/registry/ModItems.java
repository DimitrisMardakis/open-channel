package dev.openchannel.registry;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.item.HandheldRadioItem;
import dev.openchannel.item.TestCableItem;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(OpenChannel.MOD_ID);

    public static final DeferredItem<HandheldRadioItem> HANDHELD_RADIO = ITEMS.registerItem("handheld_radio",
            HandheldRadioItem::new,
            new Item.Properties().stacksTo(1));

    public static final DeferredItem<TestCableItem> TEST_CABLE_THIN = ITEMS.registerItem("test_cable_thin",
            properties -> new TestCableItem(properties, LatticeCable.THIN));
    public static final DeferredItem<TestCableItem> TEST_CABLE_SHIELDED = ITEMS.registerItem("test_cable_shielded",
            properties -> new TestCableItem(properties, LatticeCable.SHIELDED));
    public static final DeferredItem<TestCableItem> TEST_CABLE_HARDLINE = ITEMS.registerItem("test_cable_hardline",
            properties -> new TestCableItem(properties, LatticeCable.HARDLINE));

    private ModItems() {}

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }
}
