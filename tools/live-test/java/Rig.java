package dev.openchannel.livetest;

import dev.openchannel.block.CollinearBlock;
import dev.openchannel.block.LatticeCable;
import dev.openchannel.block.PanelBlock;
import dev.openchannel.block.RackBlock;
import dev.openchannel.block.RackBlockEntity;
import dev.openchannel.block.TestLatticeBlock;
import dev.openchannel.rack.Cabling;
import dev.openchannel.rack.Control;
import dev.openchannel.rack.Controls;
import dev.openchannel.rack.RackModuleItem;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.modules.ModuleRadio;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.registry.ModItems;
import dev.openchannel.station.PlayMode;
import dev.openchannel.station.StationBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

public final class Rig {
    enum Top { DIPOLE, BARE, PANEL_NORTH, TWO_SECTIONS, THREE_SECTIONS }

    static final int GROUND = 63;
    static final List<Rig> ALL = new CopyOnWriteArrayList<>();

    final ServerLevel level;
    final BlockPos foot;
    final int height;
    final String name;

    Rig(ServerLevel level, String name, int x, int z, int height, Top top) {
        this.level = level;
        this.name = name;
        this.height = height;
        foot = new BlockPos(x, GROUND, z);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            level.setChunkForced((x >> 4) + dx, (z >> 4) + dz, true);
        }
        mast(foot, height);
        top(top);
        set(foot.east(), ModBlocks.SHIELDED_LANDLINE.get().defaultBlockState());
        set(mainframe(), ModBlocks.MAINFRAME.get().defaultBlockState());
        place(line()).insert(0, new ItemStack(ModItems.LANDLINE_RACK.get()));
        place(rack(0));
        ALL.add(this);
    }

    private void mast(BlockPos base, int tall) {
        set(base, ModBlocks.ANTENNA_BASE.get().defaultBlockState());
        for (int i = 1; i <= tall; i++) {
            if (i % 14 == 0) set(base.above(i).west(), Blocks.STONE.defaultBlockState());
            set(base.above(i), ModBlocks.TEST_LATTICE.get().defaultBlockState()
                    .setValue(TestLatticeBlock.CABLE, LatticeCable.HARDLINE));
        }
    }

    BlockPos secondTower() {
        for (int i = 1; i <= 4; i++) place(rack(i));
        mast(foot.east(8), height);
        set(foot.east(8).above(height + 1), ModBlocks.FM_DIPOLE.get().defaultBlockState());
        set(foot.east(7), ModBlocks.SHIELDED_LANDLINE.get().defaultBlockState());
        put(rack(5), 0, ModItems.LANDLINE_RACK.get(), 0);
        return rack(5);
    }

    void top(Top top) {
        BlockPos peak = foot.above(height + 1);
        for (int i = 0; i < 3; i++) set(peak.above(i), Blocks.AIR.defaultBlockState());
        switch (top) {
            case DIPOLE -> set(peak, ModBlocks.FM_DIPOLE.get().defaultBlockState());
            case PANEL_NORTH -> set(panel(), ModBlocks.SECTOR_PANEL.get().defaultBlockState()
                    .setValue(PanelBlock.FACING, Direction.NORTH));
            case TWO_SECTIONS, THREE_SECTIONS -> {
                int sections = top == Top.TWO_SECTIONS ? 2 : 3;
                for (int i = 0; i < sections; i++) set(peak.above(i), ModBlocks.COLLINEAR.get().defaultBlockState()
                        .setValue(CollinearBlock.CUT, 2));
            }
            case BARE -> {}
        }
    }

    BlockPos panel() {
        return foot.above(height).north();
    }

    void set(BlockPos at, net.minecraft.world.level.block.state.BlockState state) {
        level.setBlockAndUpdate(at, state);
    }

    BlockPos mainframe() {
        return foot.east(2);
    }

    BlockPos line() {
        return foot.offset(1, 1, 0);
    }

    BlockPos rack(int number) {
        return foot.offset(2 + number, 1, 0);
    }

    RackBlockEntity place(BlockPos at) {
        if (level.getBlockEntity(at) instanceof RackBlockEntity there) return there;
        set(at, ModBlocks.EQUIPMENT_RACK.get().defaultBlockState().setValue(RackBlock.FACING, Direction.NORTH));
        return (RackBlockEntity) level.getBlockEntity(at);
    }

    void put(BlockPos rack, int bay, ItemLike module, int hundredths) {
        RackBlockEntity there = place(rack);
        if (!there.insert(bay, new ItemStack(module))) throw new IllegalStateException("no room for " + module + " in " + name);
        if (hundredths > 0) tune(rack, bay, hundredths);
    }

    void tune(BlockPos rack, int bay, int hundredths) {
        ModuleRadio.stateOf(place(rack), bay).setFrequency(Frequency.ofHundredths(hundredths));
    }

    void power(BlockPos rack, int bay, boolean on) {
        ModuleRadio.stateOf(place(rack), bay).setOn(on);
    }

    Cabling.ModulePort port(BlockPos rack, int bay, String socket) {
        var ports = ((RackModuleItem) place(rack).moduleAt(bay).getItem()).behaviour().ports();
        for (int i = 0; i < ports.size(); i++) {
            if (ports.get(i).name().equals(socket)) return new Cabling.ModulePort(new ModuleNode.Id(rack, bay), i);
        }
        throw new IllegalArgumentException(socket);
    }

    Cabling.ModulePort line(String socket) {
        return port(line(), 0, socket);
    }

    void cable(Cabling.Plug from, Cabling.Plug to) {
        Cabling.Result result = Cabling.connect(level, from, to);
        if (!result.name().equals("DONE")) throw new IllegalStateException(name + ": cable refused, " + result);
    }

    boolean turn(BlockPos rack, int bay, String control, int steps, Player player) {
        List<Control> controls = ((RackModuleItem) place(rack).moduleAt(bay).getItem()).behaviour().controls();
        for (int i = 0; i < controls.size(); i++) {
            if (controls.get(i).name().equals(control)) return Controls.use(level, new Controls.Place(rack, bay, i), steps, player);
        }
        throw new IllegalArgumentException(control);
    }

    String display(BlockPos rack, int bay) {
        place(rack).refreshPanels();
        return place(rack).readoutOf(bay).stream().map(Component::getString).collect(Collectors.joining(" | "));
    }

    void answers(String called) {
        AntennaStore.of(level).setAntennaName(foot, called);
        LandlineRack.setAnswers(level, line(), 0, UUID.randomUUID(), true);
    }

    UUID antenna() {
        return AntennaStore.of(level).idAt(foot);
    }

    private BlockPos studio(int number) {
        return number == 0 ? mainframe().south() : number == 1 ? mainframe().north() : mainframe().east();
    }

    Cabling.Station plug(int number) {
        return new Cabling.Station(studio(number));
    }

    void station(String title, String file, int hundredths, int number) {
        BlockPos at = studio(number);
        set(at, ModBlocks.STATION.get().defaultBlockState());
        StationBlockEntity station = (StationBlockEntity) level.getBlockEntity(at);
        station.apply(title, Frequency.ofHundredths(hundredths), file, true);
        station.setMode(PlayMode.LOOP_SAME);
    }

    static void feedAll() {
        for (Rig rig : ALL) {
            if (!rig.level.isLoaded(rig.mainframe())) continue;
            var in = rig.level.getCapability(Capabilities.EnergyStorage.BLOCK, rig.mainframe(), null);
            if (in != null) in.receiveEnergy(Integer.MAX_VALUE, false);
        }
    }

    void letGo() {
        ALL.remove(this);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            level.setChunkForced((foot.getX() >> 4) + dx, (foot.getZ() >> 4) + dz, false);
        }
    }
}
