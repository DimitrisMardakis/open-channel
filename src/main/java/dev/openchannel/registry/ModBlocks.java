package dev.openchannel.registry;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.AntennaBlock;
import dev.openchannel.block.AntennaBlockEntity;
import dev.openchannel.block.DuplexerBlock;
import dev.openchannel.block.PanelBlock;
import dev.openchannel.block.MastBlock;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.LandlineBlock;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.MainframeBlockEntity;
import dev.openchannel.block.RadioBlock;
import dev.openchannel.block.RadioBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(OpenChannel.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, OpenChannel.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(OpenChannel.MOD_ID);

    public static final DeferredBlock<RadioBlock> RADIO = BLOCKS.registerBlock("radio", RadioBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(1.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RadioBlockEntity>> RADIO_BLOCK_ENTITY =
            BLOCK_ENTITIES.register("radio", () ->
                    BlockEntityType.Builder.of(RadioBlockEntity::new, RADIO.get()).build(null));

    public static final DeferredItem<BlockItem> RADIO_ITEM =
            ITEMS.registerSimpleBlockItem("radio", RADIO, new Item.Properties().stacksTo(1));

    public static final DeferredBlock<AntennaBlock> ANTENNA = BLOCKS.registerBlock("antenna", AntennaBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(2.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    public static final DeferredBlock<MastBlock> ANTENNA_MAST = BLOCKS.registerBlock("antenna_mast",
            properties -> new MastBlock(properties, Feeder.THIN),
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(1.5f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    public static final DeferredBlock<MastBlock> SHIELDED_MAST = BLOCKS.registerBlock("shielded_mast",
            properties -> new MastBlock(properties, Feeder.SHIELDED),
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(1.5f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    public static final DeferredBlock<MastBlock> HARDLINE_MAST = BLOCKS.registerBlock("hardline_mast",
            properties -> new MastBlock(properties, Feeder.HARDLINE),
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(1.5f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredBlock<MainframeBlock> MAINFRAME = BLOCKS.registerBlock("mainframe",
            MainframeBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(2.0f)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops());

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MainframeBlockEntity>>
            MAINFRAME_BLOCK_ENTITY = BLOCK_ENTITIES.register("mainframe", () ->
                    BlockEntityType.Builder.of(MainframeBlockEntity::new, MAINFRAME.get()).build(null));

    public static final DeferredBlock<RackBlock> EQUIPMENT_RACK = BLOCKS.registerBlock("equipment_rack",
            RackBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(1.5f)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops());

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RackBlockEntity>> RACK_BLOCK_ENTITY =
            BLOCK_ENTITIES.register("equipment_rack", () ->
                    BlockEntityType.Builder.of(RackBlockEntity::new, EQUIPMENT_RACK.get()).build(null));

    public static final DeferredBlock<DuplexerBlock> DUPLEXER = BLOCKS.registerBlock("duplexer",
            DuplexerBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_GRAY)
                    .strength(1.5f)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops());

    public static final DeferredBlock<PanelBlock> SECTOR_PANEL = BLOCKS.registerBlock("sector_panel",
            PanelBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_GRAY)
                    .strength(1.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    public static final DeferredBlock<dev.openchannel.station.StationBlock> STATION = BLOCKS.registerBlock("station",
            dev.openchannel.station.StationBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(2.0f)
                    .sound(SoundType.METAL));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.openchannel.station.StationBlockEntity>>
            STATION_BLOCK_ENTITY = BLOCK_ENTITIES.register("station", () ->
                    BlockEntityType.Builder.of(dev.openchannel.station.StationBlockEntity::new, STATION.get())
                            .build(null));

    public static final DeferredBlock<LandlineBlock> LANDLINE = BLOCKS.registerBlock("landline",
            properties -> new LandlineBlock(properties, Feeder.THIN),
            landlineProperties());

    public static final DeferredBlock<LandlineBlock> SHIELDED_LANDLINE = BLOCKS.registerBlock("shielded_landline",
            properties -> new LandlineBlock(properties, Feeder.SHIELDED),
            landlineProperties());

    public static final DeferredBlock<LandlineBlock> HARDLINE_LANDLINE = BLOCKS.registerBlock("hardline_landline",
            properties -> new LandlineBlock(properties, Feeder.HARDLINE),
            landlineProperties());

    private static BlockBehaviour.Properties landlineProperties() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_BLACK)
                .strength(0.8f)
                .sound(SoundType.METAL)
                .noOcclusion();
    }

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AntennaBlockEntity>> ANTENNA_BLOCK_ENTITY =
            BLOCK_ENTITIES.register("antenna", () ->
                    BlockEntityType.Builder.of(AntennaBlockEntity::new, ANTENNA.get()).build(null));

    public static final DeferredItem<BlockItem> ANTENNA_ITEM =
            ITEMS.registerSimpleBlockItem("antenna", ANTENNA, new Item.Properties());

    public static final DeferredItem<BlockItem> MAINFRAME_ITEM =
            ITEMS.registerSimpleBlockItem("mainframe", MAINFRAME, new Item.Properties());

    public static final DeferredItem<BlockItem> EQUIPMENT_RACK_ITEM =
            ITEMS.registerSimpleBlockItem("equipment_rack", EQUIPMENT_RACK, new Item.Properties());

    public static final DeferredBlock<TestLatticeBlock> TEST_LATTICE = BLOCKS.registerBlock("test_lattice",
            TestLatticeBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(1.5f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    public static final DeferredItem<BlockItem> TEST_LATTICE_ITEM =
            ITEMS.registerSimpleBlockItem("test_lattice", TEST_LATTICE, new Item.Properties());

    public static final DeferredItem<BlockItem> DUPLEXER_ITEM =
            ITEMS.registerSimpleBlockItem("duplexer", DUPLEXER, new Item.Properties());

    public static final DeferredItem<BlockItem> SECTOR_PANEL_ITEM =
            ITEMS.registerSimpleBlockItem("sector_panel", SECTOR_PANEL, new Item.Properties());

    public static final DeferredItem<BlockItem> STATION_ITEM =
            ITEMS.registerSimpleBlockItem("station", STATION, new Item.Properties());

    public static final DeferredItem<BlockItem> LANDLINE_ITEM =
            ITEMS.registerSimpleBlockItem("landline", LANDLINE, new Item.Properties());

    public static final DeferredItem<BlockItem> SHIELDED_LANDLINE_ITEM =
            ITEMS.registerSimpleBlockItem("shielded_landline", SHIELDED_LANDLINE, new Item.Properties());

    public static final DeferredItem<BlockItem> HARDLINE_LANDLINE_ITEM =
            ITEMS.registerSimpleBlockItem("hardline_landline", HARDLINE_LANDLINE, new Item.Properties());

    public static final DeferredItem<BlockItem> ANTENNA_MAST_ITEM =
            ITEMS.registerSimpleBlockItem("antenna_mast", ANTENNA_MAST, new Item.Properties());

    public static final DeferredItem<BlockItem> SHIELDED_MAST_ITEM =
            ITEMS.registerSimpleBlockItem("shielded_mast", SHIELDED_MAST, new Item.Properties());

    public static final DeferredItem<BlockItem> HARDLINE_MAST_ITEM =
            ITEMS.registerSimpleBlockItem("hardline_mast", HARDLINE_MAST, new Item.Properties());

    private ModBlocks() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        ITEMS.register(modBus);
    }
}
