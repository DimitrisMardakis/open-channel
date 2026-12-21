package dev.openchannel.registry;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.*;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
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

    public static final DeferredBlock<AntennaBaseBlock> ANTENNA_BASE = BLOCKS.registerBlock("antenna_base",
            AntennaBaseBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.0f)
                    .sound(SoundType.METAL));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AntennaBaseBlockEntity>>
            ANTENNA_BASE_BLOCK_ENTITY = BLOCK_ENTITIES.register("antenna_base", () ->
                    BlockEntityType.Builder.of(AntennaBaseBlockEntity::new, ANTENNA_BASE.get()).build(null));

    public static final DeferredItem<BlockItem> ANTENNA_BASE_ITEM =
            ITEMS.registerSimpleBlockItem("antenna_base", ANTENNA_BASE, new Item.Properties());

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
                    .requiresCorrectToolForDrops()
                    .noOcclusion());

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

    public static final DeferredBlock<DiplexerBlock> DIPLEXER = BLOCKS.registerBlock("diplexer",
            DiplexerBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_GRAY)
                    .strength(1.5f)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops());

    public static final DeferredBlock<SurgeProtectionBlock> SURGE_PROTECTOR =
            BLOCKS.registerBlock("surge_protector", SurgeProtectionBlock::new,
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_LIGHT_GRAY)
                            .strength(1.5f)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops());

    public static final DeferredBlock<FmDipoleBlock> FM_DIPOLE = BLOCKS.registerBlock("fm_dipole",
            FmDipoleBlock::new,
            BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_GRAY)
                    .strength(1.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion());

    public static final DeferredBlock<AntennaTunerBlock> WIDE_MATCH = tuner("wide_match", AntennaMatch.WIDE);
    public static final DeferredBlock<AntennaTunerBlock> HIGH_Q_MATCH = tuner("high_q_match", AntennaMatch.HIGH_Q);
    public static final DeferredBlock<AntennaTunerBlock> AUTO_TUNE_MOTOR =
            tuner("auto_tune_motor", AntennaMatch.AUTO);

    private static DeferredBlock<AntennaTunerBlock> tuner(String name, AntennaMatch match) {
        return BLOCKS.registerBlock(name, properties -> new AntennaTunerBlock(properties, match),
                BlockBehaviour.Properties.of()
                        .mapColor(MapColor.COLOR_LIGHT_GRAY)
                        .strength(1.5f)
                        .sound(SoundType.METAL)
                        .requiresCorrectToolForDrops());
    }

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

    public static final DeferredItem<BlockItem> DIPLEXER_ITEM =
            ITEMS.registerSimpleBlockItem("diplexer", DIPLEXER, new Item.Properties());

    public static final DeferredItem<BlockItem> SURGE_PROTECTOR_ITEM =
            ITEMS.registerSimpleBlockItem("surge_protector", SURGE_PROTECTOR, new Item.Properties());

    public static final DeferredItem<BlockItem> FM_DIPOLE_ITEM =
            ITEMS.registerSimpleBlockItem("fm_dipole", FM_DIPOLE, new Item.Properties());

    public static final DeferredItem<BlockItem> WIDE_MATCH_ITEM =
            ITEMS.registerSimpleBlockItem("wide_match", WIDE_MATCH, new Item.Properties());

    public static final DeferredItem<BlockItem> HIGH_Q_MATCH_ITEM =
            ITEMS.registerSimpleBlockItem("high_q_match", HIGH_Q_MATCH, new Item.Properties());

    public static final DeferredItem<BlockItem> AUTO_TUNE_MOTOR_ITEM =
            ITEMS.registerSimpleBlockItem("auto_tune_motor", AUTO_TUNE_MOTOR, new Item.Properties());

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

    private ModBlocks() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        ITEMS.register(modBus);
    }
}
