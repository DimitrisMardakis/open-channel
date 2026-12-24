package dev.openchannel.block;

import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.FmDipole;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

public class AntennaBaseBlockEntity extends BlockEntity {
    private static final String TAG_HEIGHT = "height";
    private static final String TAG_FEEDER = "feeder";
    private static final String TAG_SITE = "site";
    private static final String TAG_LANDLINE = "landline";
    private static final String TAG_RUN = "run";
    private static final String TAG_MATCH = "match";
    private static final String TAG_DIPLEXER = "diplexer";
    private static final String TAG_DUPLEXER = "duplexer";
    private static final String TAG_FM_DIPOLE = "fm_dipole";

    private int height;
    private List<Frequency> bands = List.of();
    private List<Antenna.Branch> branches = List.of();
    private List<Frequency> tuning = List.of();
    private int combined;
    private Feeder feeder = Feeder.NONE;
    private AntennaMatch match = AntennaMatch.NONE;
    private boolean diplexed;
    private boolean duplexed;
    private boolean fmDipole;
    private FmDipole dipole = FmDipole.MISSING;
    @Nullable
    private Antenna.Cabled cabled;
    private boolean measuring;
    private boolean rewired;

    public AntennaBaseBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.ANTENNA_BASE_BLOCK_ENTITY.get(), pos, state);
    }

    public int height() {
        return height;
    }

    public Feeder feeder() {
        return feeder;
    }

    public AntennaMatch match() {
        return match;
    }

    public List<Antenna.Branch> branches() {
        return branches;
    }

    public boolean diplexed() {
        return diplexed;
    }

    public boolean duplexed() {
        return duplexed;
    }

    public boolean fmDipole() {
        return fmDipole;
    }

    public FmDipole dipole() {
        return dipole;
    }

    @Nullable
    public Antenna.Cabled cabled() {
        return cabled;
    }

    @Nullable
    private Antenna.Cabled siteNow() {
        return level instanceof ServerLevel server ? LandlineRack.plugIn(server, worldPosition) : null;
    }

    public void remeasure() {
        remeasure(true);
    }

    public void remeasureIfMoved() {
        remeasure(false);
    }

    private void remeasure(boolean always) {
        if (level == null || level.isClientSide) return;
        if (measuring) {
            rewired = true;
            return;
        }
        measuring = true;
        rewired = false;
        try {
            Antenna.Cabled wired = siteNow();
            if (always || rewired || !Objects.equals(wired, cabled)) measure(wired);
        } finally {
            measuring = false;
        }
    }

    private void measure(@Nullable Antenna.Cabled wired) {
        LatticeTower.Measure now = LatticeTower.measure(level, worldPosition);
        RackModuleStore.Feed feed = level instanceof ServerLevel server
                ? RackModuleStore.of(server).feedOf(worldPosition) : null;
        AntennaMatch nowMatch = feed == null ? AntennaMatch.NONE : feed.match();
        boolean nowDiplexed = feed != null && feed.diplexed();
        boolean nowDuplexed = feed != null && feed.duplexed();
        bands = feed == null ? List.of() : feed.bands();
        branches = feed == null ? List.of() : feed.branches();
        tuning = feed == null ? List.of() : feed.tuning();
        combined = feed == null ? 0 : feed.combined();
        dipole = LatticeTower.dipoleOn(level, worldPosition, now.counted(), sidesLoaded());
        boolean nowFmDipole = FmDipoleBlock.sitsOn(level, worldPosition, now.counted());
        if (now.counted() != height || now.feeder() != feeder || !Objects.equals(wired, cabled)
                || nowMatch != match || nowDiplexed != diplexed || nowDuplexed != duplexed
                || nowFmDipole != fmDipole) {
            height = now.counted();
            feeder = now.feeder();
            cabled = wired;
            match = nowMatch;
            diplexed = nowDiplexed;
            duplexed = nowDuplexed;
            fmDipole = nowFmDipole;
            setChanged();
        }
        write();
    }

    private boolean sidesLoaded() {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (!level.isLoaded(worldPosition.relative(side))) return false;
        }
        return true;
    }

    private void write() {
        if (!(level instanceof ServerLevel server)) return;
        AntennaStore store = AntennaStore.of(server);
        if (height == 0) {
            store.forget(worldPosition);
            return;
        }
        store.measure(worldPosition, height, feeder, cabled, match, diplexed, duplexed, fmDipole);
        store.setBands(worldPosition, bands, branches);
        store.setTuning(worldPosition, tuning);
        store.setCombined(worldPosition, combined);
        if (!sidesLoaded()) return;
        store.setCollinear(worldPosition, CollinearBlock.onTower(level, worldPosition, height));
        store.setPanels(worldPosition, AntennaMast.panelsOn(level, worldPosition, height));
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) remeasure();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(TAG_HEIGHT, height);
        tag.putString(TAG_FEEDER, feeder.id());
        tag.putString(TAG_MATCH, match.id());
        tag.putBoolean(TAG_DIPLEXER, diplexed);
        tag.putBoolean(TAG_DUPLEXER, duplexed);
        tag.putBoolean(TAG_FM_DIPOLE, fmDipole);
        if (cabled != null) {
            tag.putUUID(TAG_SITE, cabled.siteId());
            tag.putString(TAG_LANDLINE, cabled.cable().id());
            tag.putInt(TAG_RUN, cabled.runBlocks());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        height = Math.clamp(tag.getInt(TAG_HEIGHT), 0, AntennaMast.MOST_BLOCKS);
        feeder = Feeder.byId(tag.getString(TAG_FEEDER));
        match = AntennaMatch.byId(tag.getString(TAG_MATCH));
        diplexed = tag.getBoolean(TAG_DIPLEXER);
        duplexed = tag.getBoolean(TAG_DUPLEXER);
        fmDipole = tag.getBoolean(TAG_FM_DIPOLE);
        if (height == 0) feeder = Feeder.NONE;
        cabled = tag.hasUUID(TAG_SITE)
                ? new Antenna.Cabled(tag.getUUID(TAG_SITE), Feeder.byId(tag.getString(TAG_LANDLINE)),
                        tag.getInt(TAG_RUN))
                : null;
    }
}
