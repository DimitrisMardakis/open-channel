package dev.openchannel.rack.modules;

import dev.openchannel.signal.Covers;
import dev.openchannel.signal.LogPeriodic;
import dev.openchannel.signal.Yagi;
import dev.openchannel.block.AntennaBaseBlockEntity;
import dev.openchannel.block.PanelAim;
import dev.openchannel.block.PanelBlock;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.circuit.ModuleNode;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.signal.AntennaSize;
import dev.openchannel.signal.Collinear;
import dev.openchannel.signal.CombinerLoss;
import dev.openchannel.signal.FmDipole;
import dev.openchannel.signal.TowerClash;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

public record TowerReading(@Nullable BlockPos bound, @Nullable AntennaStore.Snapshot tower, AntennaRole role,
                           int combined, List<Antenna.Branch> branches, TowerClash clash, FmDipole dipole,
                           boolean onSite, boolean leftOff, boolean powered) {
    public static final int PAGES = 2;
    private static final int MOST_AIMS = 4;
    private static final String KEY = "screen.openchannel.landline_rack_";

    public static TowerReading of(ServerLevel level, ModuleNode.Id id, ItemStack stack) {
        AntennaStore store = AntennaStore.of(level);
        RackModuleStore racks = RackModuleStore.of(level);
        BlockPos bound = LandlineRack.bound(stack);
        AntennaStore.Snapshot tower = bound == null ? null : store.snapshotOf(bound);
        if (tower == null) {
            return new TowerReading(bound, null, AntennaRole.NOTHING, 0, List.of(), TowerClash.NONE, FmDipole.WORKS,
                    false, false, true);
        }
        UUID site = racks.siteOf(id.rack());
        boolean onSite = tower.cabled() != null && tower.cabled().siteId().equals(site);
        return new TowerReading(bound, tower, racks.roles().getOrDefault(bound, AntennaRole.NOTHING),
                store.combinedAt(bound), store.branchesAt(bound),
                racks.clashes().getOrDefault(bound, TowerClash.NONE), dipoleOf(level, id, tower), onSite,
                onSite && store.leftOffSite(level, bound), store.powered(bound));
    }

    private static FmDipole dipoleOf(ServerLevel level, ModuleNode.Id landlineRack, AntennaStore.Snapshot tower) {
        List<Frequency> used = RackModuleStore.of(level).fmOn(landlineRack);
        if (used.stream().anyMatch(tower::outsideAntenna)) return FmDipole.OUTSIDE;
        if (tower.hasTopElement() || used.isEmpty()) return FmDipole.WORKS;
        return level.isLoaded(tower.at()) && level.getBlockEntity(tower.at()) instanceof AntennaBaseBlockEntity antenna
                ? antenna.dipole() : FmDipole.MISSING;
    }

    public String name() {
        return tower == null ? "" : tower.name();
    }

    @Nullable
    public Component warning() {
        if (bound == null) return Component.translatable(KEY + "unbound");
        if (tower == null) return Component.translatable(KEY + "bound_gone");
        if (!onSite) return Component.translatable(KEY + "bound_offsite");
        if (!powered) return Component.translatable(KEY + "no_power");
        if (leftOff) return Component.translatable(KEY + "left_off");
        if (dipole == FmDipole.OUTSIDE) {
            Covers only = tower.onlyCut();
            return only == null ? Component.translatable(dipole.translationKey() + "_all")
                    : Component.translatable(dipole.translationKey(), only.lowest(), only.highest());
        }
        if (dipole != FmDipole.WORKS) return Component.translatable(dipole.translationKey());
        return clash != TowerClash.NONE ? Component.translatable(clash.translationKey()) : null;
    }

    public List<Component> lines(int page) {
        List<Component> out = new ArrayList<>();
        out.add(Component.literal(name()));
        Component warning = warning();
        if (warning != null) out.add(warning.copy().withStyle(ChatFormatting.RED));
        if (tower == null) return out;
        if (Math.floorMod(page, PAGES) == 0) {
            out.add(Component.translatable(KEY + "tower", Integer.toString(tower.mastBlocks()),
                    Component.translatable(tower.feeder().translationKey())));
            out.add(Component.translatable(KEY + "best_am", Long.toString(AntennaSize.bestKilohertz(tower.mastBlocks()))));
            out.add(topElement(tower));
        } else {
            out.add(roleLine());
            if (tower.cabled() != null) {
                out.add(Component.translatable(KEY + "coax",
                        Component.translatable(tower.cabled().cable().translationKey()), Integer.toString(tower.cabled().runBlocks())));
            }
        }
        return out;
    }

    private static Component topElement(AntennaStore.Snapshot tower) {
        Collinear collinear = tower.collinear();
        if (tower.panels().isEmpty() && !tower.fmDipole() && collinear != null) {
            return Component.translatable(KEY + "fm_collinear", Integer.toString(collinear.sections()), collinear.lowest(),
                    collinear.highest());
        }
        if (tower.panels().isEmpty()) return Component.translatable(KEY + (tower.fmDipole() ? "fm_dipole" : "fm_none"));
        int many = tower.panels().size();
        List<String> aims = tower.panels().stream().map(PanelAim::bearingOf).sorted().map(PanelBlock::degrees)
                .distinct().map(bearing -> bearing + "\u00b0").toList();
        long yagis = tower.panels().stream().filter(panel -> panel.beam() instanceof Yagi).count();
        long logs = tower.panels().stream().filter(panel -> panel.beam() instanceof LogPeriodic).count();
        if (many == 1 && tower.panels().getFirst().beam() instanceof LogPeriodic log) {
            return Component.translatable(KEY + "fm_log", aims.getFirst(), Integer.toString(log.fromMegahertz()));
        }
        if (many == 1 && tower.panels().getFirst().beam() instanceof Yagi yagi) {
            return Component.translatable(KEY + "fm_yagi", aims.getFirst(), yagi.lowest(), yagi.highest());
        }
        String kind = yagis + logs == 0 ? "panels" : yagis == many ? "yagis" : logs == many ? "logs" : "mixed";
        if (aims.size() > MOST_AIMS) return Component.translatable(KEY + "fm_many_" + kind, Integer.toString(many));
        return Component.translatable(KEY + (many == 1 ? "fm_panel" : "fm_" + kind),
                aims.stream().collect(Collectors.joining(", ")), Integer.toString(many));
    }

    private Component roleLine() {
        Component doing = Component.translatable(role.translationKey());
        if (branches.stream().anyMatch(branch -> branch.combined() > 0 || branch.duplexed())) {
            return branchLine(doing, branches.getFirst(), branches.getLast());
        }
        if (combined == 0) return doing;
        return Component.translatable(KEY + (combined == 1 ? "combiner_one" : "combiner"), doing, Integer.toString(combined),
                lost(combined));
    }

    public List<Integer> branchCombined() {
        return branches.stream().map(Antenna.Branch::combined).toList();
    }

    private static Component branchLine(Component doing, Antenna.Branch first, Antenna.Branch last) {
        if (first.duplexed() || last.duplexed()) {
            String a = decibels(first.sharingLossDb()), b = decibels(last.sharingLossDb());
            if (first.duplexed() && last.duplexed()) return Component.translatable(KEY + "duplexer_branches", doing, a);
            if (first.combined() + last.combined() > 0) return Component.translatable(KEY + "shared_branches", doing, a, b);
            return Component.translatable(KEY + "duplexer_branch", doing, first.duplexed() ? "A" : "B",
                    first.duplexed() ? a : b);
        }
        int a = first.combined(), b = last.combined();
        if (a > 0 && b > 0) {
            return Component.translatable(KEY + "combiner_branches", doing, lost(a), lost(b));
        }
        int inputs = Math.max(a, b);
        return Component.translatable(KEY + (inputs == 1 ? "combiner_branch_one" : "combiner_branch"), doing,
                a > 0 ? "A" : "B", Integer.toString(inputs), lost(inputs));
    }

    private static String decibels(double db) {
        return db == Math.rint(db) ? Long.toString(Math.round(db)) : Double.toString(db);
    }

    private static String lost(int inputs) {
        return Long.toString(Math.round(CombinerLoss.lossDb(inputs)));
    }
}
