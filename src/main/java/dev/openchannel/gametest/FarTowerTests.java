package dev.openchannel.gametest;

import dev.openchannel.OpenChannel;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.MainframeBlock;
import dev.openchannel.block.PanelBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.modules.Duplexer;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.rack.modules.Receiver;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.radio.AntennaLightning;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.RadioNetwork;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.PathLosses;
import dev.openchannel.signal.Relay;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.openchannel.gametest.Checks.check;

@GameTestHolder(OpenChannel.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FarTowerTests {
    private static final int AWAY = 3_000;
    private static final int MAST = 4;

    private FarTowerTests() {}

    private static Antenna antennaAt(ServerLevel level, BlockPos base) {
        AntennaStore store = AntennaStore.of(level);
        UUID id = store.idAt(base);
        return store.antennas(level).stream().filter(one -> one.id().equals(id)).findFirst().orElse(null);
    }

    private static void feed(ServerLevel level, BlockPos mainframe) {
        if (!level.shouldTickBlocksAt(ChunkPos.asLong(mainframe))) return;
        IEnergyStorage input = level.getCapability(Capabilities.EnergyStorage.BLOCK, mainframe, null);
        if (input != null) input.receiveEnergy(Integer.MAX_VALUE, false);
    }

    @GameTest(template = "tall", timeoutTicks = 1200)
    public static void aTowerStaysWhenNobodyIsNear(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO).offset(AWAY, 0, AWAY));
        BlockPos base = new BlockPos(chunk.getMinBlockX(), 100, chunk.getMinBlockZ() + 6);
        BlockPos mainframe = base.east(), plain = mainframe.south(), line = base.south();
        UUID site = MainframeBlock.siteIdAt(level.dimension(), mainframe);
        AntennaStore store = AntennaStore.of(level);
        UUID[] id = new UUID[1];

        level.setChunkForced(chunk.x, chunk.z, true);
        level.setBlockAndUpdate(mainframe, ModBlocks.MAINFRAME.get().defaultBlockState());
        level.setBlockAndUpdate(plain, ModBlocks.EQUIPMENT_RACK.get().defaultBlockState());
        level.setBlockAndUpdate(line, ModBlocks.EQUIPMENT_RACK.get().defaultBlockState());
        check(helper, level.getBlockEntity(line) instanceof RackBlockEntity rack
                && rack.insert(0, new ItemStack(ModItems.LANDLINE_RACK.get())), "a landline rack goes in");
        level.setBlockAndUpdate(base, ModBlocks.ANTENNA_BASE.get().defaultBlockState());
        for (int i = 1; i <= MAST; i++) {
            level.setBlockAndUpdate(base.above(i), ModBlocks.TEST_LATTICE.get().defaultBlockState()
                    .setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE));
        }
        level.setBlockAndUpdate(base.above(MAST).west(), ModBlocks.SECTOR_PANEL.get().defaultBlockState()
                .setValue(PanelBlock.FACING, Direction.WEST));
        helper.onEachTick(() -> feed(level, mainframe));

        helper.startSequence()
                .thenWaitUntil(() -> {
                    Antenna near = antennaAt(level, base);
                    check(helper, near != null && near.cabled() != null && near.cabled().siteId().equals(site),
                            "the far tower is on its site");
                    check(helper, store.capacityOf(level, site) == 2, "with room for two antennas");
                })
                .thenExecuteAfter(25, () -> {
                    id[0] = store.idAt(base);
                    store.setAntennaName(base, "North Ridge");
                    level.setChunkForced(chunk.x, chunk.z, false);
                })
                .thenWaitUntil(() -> check(helper, !level.isLoaded(base), "its chunk unloads"))
                .thenExecuteAfter(60, () -> {
                    check(helper, !level.isLoaded(base), "and nothing in the mod loads it again");
                    check(helper, id[0].equals(store.idAt(base)), "the tower is still the same one");
                    check(helper, store.nameOf(id[0]).equals("North Ridge"), "with its name");
                    Antenna far = antennaAt(level, base);
                    check(helper, far != null && far.mastBlocks() == MAST, "and its height");
                    check(helper, far.panels().size() == 1, "and its panel");
                    check(helper, far.cabled() != null && far.cabled().siteId().equals(site),
                            "and it keeps its place on the site");
                    AntennaStore back = AntennaStore.load(store.save(new CompoundTag(), null), null);
                    check(helper, back.capacityOf(level, site) == 2, "the site's room is in the save file");
                    AntennaLightning.strike(level, base, true);
                    check(helper, !level.isLoaded(base), "lightning leaves it alone");
                    level.setChunkForced(chunk.x, chunk.z, true);
                })
                .thenWaitUntil(() -> check(helper, level.isLoaded(base), "its chunk comes back"))
                .thenExecuteAfter(25, () -> {
                    check(helper, id[0].equals(store.idAt(base)), "still the same tower once somebody is near");
                    check(helper, store.nameOf(id[0]).equals("North Ridge"), "still with its name");
                    check(helper, antennaAt(level, base).cabled() != null, "still on its site");
                    check(helper, antennaAt(level, base).panels().size() == 1, "still with its panel");
                    level.setBlockAndUpdate(base, Blocks.AIR.defaultBlockState());
                    check(helper, store.idAt(base) == null, "a tower that is broken is forgotten");
                    for (int i = 1; i <= MAST; i++) {
                        level.setBlockAndUpdate(base.above(i), Blocks.AIR.defaultBlockState());
                    }
                    for (BlockPos at : new BlockPos[]{line, plain, mainframe}) {
                        level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
                    }
                    level.setChunkForced(chunk.x, chunk.z, false);
                })
                .thenSucceed();
    }

    @GameTest(template = "tall", timeoutTicks = 1200)
    public static void aRepeaterCarriesWhenNobodyIsNear(GameTestHelper helper) {
        BlockPos foot = new BlockPos(-AWAY, 160, AWAY);
        while ((helper.absolutePos(foot).getX() & 15) != 6) foot = foot.east();
        while ((helper.absolutePos(foot).getZ() & 15) != 6) foot = foot.south();
        buildFarRepeater(helper, foot);
    }

    private static void buildFarRepeater(GameTestHelper helper, BlockPos foot) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(foot);
        ChunkPos chunk = new ChunkPos(base);
        level.setChunkForced(chunk.x, chunk.z, true);
        BlockPos cabinet = foot.offset(1, 0, 0), lower = foot.offset(1, 1, 0), upper = foot.offset(1, 2, 0);
        BlockPos plain = foot.offset(1, 0, 1), line = foot.offset(0, 0, 1);
        BlockPos mainframe = helper.absolutePos(cabinet);
        UUID site = MainframeBlock.siteIdAt(level.dimension(), mainframe);
        RebroadcastTests.tower(helper, foot);
        helper.setBlock(cabinet, ModBlocks.MAINFRAME.get());
        RackBlockEntity radios = RebroadcastTests.rack(helper, lower);
        radios.insert(0, new ItemStack(ModItems.TRANSMITTER.get()));
        radios.insert(2, new ItemStack(ModItems.RECEIVER.get()));
        RebroadcastTests.rack(helper, upper).insert(0, new ItemStack(ModItems.DUPLEXER.get()));
        RebroadcastTests.rack(helper, plain);
        Checks.landlineRack(helper, line);
        helper.onEachTick(() -> feed(level, mainframe));

        helper.startSequence()
                .thenExecuteAfter(20, () -> {
                    ModuleRadio.stateOf(radios, 0).setFrequency(RebroadcastTests.SEND);
                    ModuleRadio.stateOf(radios, 2).setFrequency(RebroadcastTests.HEAR);
                    Cabling.Plug tx = RebroadcastTests.port(helper, upper, 0, Duplexer.behaviour(), "TX");
                    Cabling.Plug rx = RebroadcastTests.port(helper, upper, 0, Duplexer.behaviour(), "RX");
                    Cabling.Plug out = RebroadcastTests.port(helper, upper, 0, Duplexer.behaviour(), "Antenna");
                    RebroadcastTests.cable(helper, RebroadcastTests.port(helper, lower, 0, Transmitter.behaviour(), "RF"),
                            tx, "transmitter into TX");
                    RebroadcastTests.cable(helper, rx, RebroadcastTests.port(helper, lower, 2, Receiver.behaviour(), "RF"),
                            "RX to the receiver");
                    RebroadcastTests.cable(helper,
                            RebroadcastTests.port(helper, lower, 2, Receiver.behaviour(), "Audio"),
                            RebroadcastTests.port(helper, lower, 0, Transmitter.behaviour(), "Audio"),
                            "receiver into the transmitter");
                    RebroadcastTests.cable(helper, out,
                            RebroadcastTests.port(helper, line, 0, LandlineRack.behaviour(), "RF"),
                            "duplexer to the landline rack");
                })
                .thenWaitUntil(() -> check(helper, carries(level, site, base), "the repeater works while somebody is near"))
                .thenExecuteAfter(25, () -> level.setChunkForced(chunk.x, chunk.z, false))
                .thenWaitUntil(() -> check(helper, !level.isLoaded(base), "its chunk unloads"))
                .thenExecuteAfter(40, () -> {
                    check(helper, !level.isLoaded(base), "and stays that way");
                    check(helper, carries(level, site, base), "and it still repeats");
                    check(helper, !level.isLoaded(base), "without loading anything");
                    level.setChunkForced(chunk.x, chunk.z, true);
                })
                .thenWaitUntil(() -> check(helper, level.isLoaded(base), "its chunk comes back"))
                .thenExecuteAfter(25, () -> {
                    check(helper, carries(level, site, base), "still repeating once somebody is near");
                    for (int i = 0; i <= MAST; i++) helper.setBlock(foot.above(i), Blocks.AIR);
                    for (BlockPos at : new BlockPos[]{line, plain, upper, lower, cabinet}) {
                        helper.setBlock(at, Blocks.AIR);
                    }
                    level.setChunkForced(chunk.x, chunk.z, false);
                })
                .thenSucceed();
    }

    private static boolean carries(ServerLevel level, UUID site, BlockPos base) {
        List<Antenna> ours = AntennaStore.of(level).antennas(level).stream()
                .filter(antenna -> antenna.cabled() != null && antenna.cabled().siteId().equals(site)).toList();
        Relay relay = new Relay(ours, level.dimension(), RebroadcastTests.MODEL, PathLosses.NONE,
                Relay.Settings.DEFAULTS).withCircuits(RackModuleStore.of(level).circuits());
        UUID talker = UUID.randomUUID(), listener = UUID.randomUUID();
        Vec3 near = Vec3.atCenterOf(base).add(-10, 0, 0);
        List<RadioNetwork.RadioDevice> radios = List.of(
                new RadioNetwork.RadioDevice(UUID.randomUUID(), talker, level.dimension(), near, RebroadcastTests.HEAR,
                        true, true),
                new RadioNetwork.RadioDevice(UUID.randomUUID(), listener, level.dimension(), near.add(0, 0, 10),
                        RebroadcastTests.SEND, true, true));
        return RadioNetwork.Snapshot.of(radios, List.of(), RebroadcastTests.MODEL)
                .withRelays(Map.of(level.dimension(), relay)).linksOf(talker).stream()
                .anyMatch(link -> listener.equals(link.receiver().holder()));
    }
}
