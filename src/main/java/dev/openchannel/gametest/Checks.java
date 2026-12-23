package dev.openchannel.gametest;

import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.Port;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.modules.Transmitter;
import dev.openchannel.registry.ModItems;
import dev.openchannel.station.Station;
import dev.openchannel.station.StationRouting;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.Feeder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;
import dev.openchannel.rack.modules.TowerReading;
import dev.openchannel.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.List;
import java.util.Set;
import java.util.UUID;

final class Checks {
    private Checks() {}

    static void check(GameTestHelper helper, boolean condition, String what) {
        if (!condition) helper.fail("Expected: " + what);
    }

    static Antenna fmMast(UUID id, ResourceKey<Level> dimension, Vec3 foot, int height, Set<Frequency> frequencies,
                          boolean everything) {
        return fmMast(id, dimension, foot, height, frequencies, everything, Feeder.NONE);
    }

    static Antenna fmMast(UUID id, ResourceKey<Level> dimension, Vec3 foot, int height, Set<Frequency> frequencies,
                          boolean everything, Feeder feeder) {
        return Antenna.upright(id, dimension, foot, height, frequencies, everything, feeder).withFmDipole();
    }

    static void mainframe(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModBlocks.MAINFRAME.get());
        helper.onEachTick(() -> feed(helper, at));
    }

    static RackBlockEntity landlineRack(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModBlocks.EQUIPMENT_RACK.get());
        RackBlockEntity rack = (RackBlockEntity) helper.getBlockEntity(at);
        check(helper, rack.insert(0, new ItemStack(ModItems.LANDLINE_RACK.get())), "a landline rack fills an empty rack");
        return rack;
    }

    static TowerReading reading(GameTestHelper helper, BlockPos landlineRack) {
        ItemStack stack = ((RackBlockEntity) helper.getBlockEntity(landlineRack)).moduleAt(0);
        return TowerReading.of(helper.getLevel(), new ModuleNode.Id(helper.absolutePos(landlineRack), 0), stack);
    }

    static Cabling.ModulePort port(GameTestHelper helper, BlockPos rack, int bay, String name) {
        ItemStack stack = ((RackBlockEntity) helper.getBlockEntity(rack)).moduleAt(bay);
        List<Port> ports = ((RackModuleItem) stack.getItem()).behaviour().ports();
        for (int i = 0; i < ports.size(); i++) {
            if (ports.get(i).name().equals(name)) {
                return new Cabling.ModulePort(new ModuleNode.Id(helper.absolutePos(rack), bay), i);
            }
        }
        throw new IllegalArgumentException(name);
    }

    static boolean pressTune(GameTestHelper helper, BlockPos rack, int bay) {
        ItemStack stack = ((RackBlockEntity) helper.getBlockEntity(rack)).moduleAt(bay);
        List<Control> controls = ((RackModuleItem) stack.getItem()).behaviour().controls();
        for (int i = 0; i < controls.size(); i++) {
            if (!controls.get(i).name().equals("Tune")) continue;
            return Controls.use(helper.getLevel(), new Controls.Place(helper.absolutePos(rack), bay, i), 1, null);
        }
        throw new IllegalArgumentException("No TUNE on " + stack);
    }

    static void tune(GameTestHelper helper, BlockPos rack, int bay) {
        check(helper, pressTune(helper, rack, bay), "TUNE finds a frequency");
    }

    static Cabling.Result feedTransmitter(GameTestHelper helper, BlockPos station, BlockPos rack) {
        return Cabling.connect(helper.getLevel(), new Cabling.Station(helper.absolutePos(station)),
                port(helper, rack, 0, "Audio"));
    }

    static StationRouting.Feed feedOf(GameTestHelper helper, Station station) {
        List<StationRouting.Airing> airings = Transmitter.airings(helper.getLevel(), station);
        return airings.isEmpty() ? StationRouting.Feed.NONE : airings.getFirst().feed();
    }

    static Cabling.Result feedLandlineRack(GameTestHelper helper, BlockPos rack, BlockPos line) {
        return Cabling.connect(helper.getLevel(), port(helper, rack, 0, "RF"), port(helper, line, 0, "RF"));
    }

    static boolean onCoax(GameTestHelper helper, BlockPos base, BlockPos rack) {
        RackModuleStore.Feed feed = RackModuleStore.of(helper.getLevel()).feedOf(helper.absolutePos(base));
        return feed != null && feed.landlineRack().equals(new ModuleNode.Id(helper.absolutePos(rack), 0));
    }

    static int feed(GameTestHelper helper, BlockPos at) {
        IEnergyStorage input = helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK,
                helper.absolutePos(at), null);
        return input == null ? 0 : input.receiveEnergy(Integer.MAX_VALUE, false);
    }
}
