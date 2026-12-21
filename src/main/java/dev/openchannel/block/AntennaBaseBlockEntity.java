package dev.openchannel.block;

import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.registry.ModBlocks;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.Feeder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public class AntennaBaseBlockEntity extends BlockEntity {
    private static final String TAG_HEIGHT = "height";
    private static final String TAG_FEEDER = "feeder";
    private static final String TAG_SITE = "site";
    private static final String TAG_LANDLINE = "landline";
    private static final String TAG_RUN = "run";
    private static final String TAG_MATCH = "match";
    private static final String TAG_DIPLEXER = "diplexer";
    private static final String TAG_FM_DIPOLE = "fm_dipole";

    private int height;
    private List<Frequency> bands = List.of();
    private Feeder feeder = Feeder.NONE;
    private AntennaMatch match = AntennaMatch.NONE;
    private boolean diplexed;
    private boolean fmDipole;
    @Nullable
    private Antenna.Cabled cabled;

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

    public boolean diplexed() {
        return diplexed;
    }

    public boolean fmDipole() {
        return fmDipole;
    }

    @Nullable
    public Antenna.Cabled cabled() {
        return cabled;
    }

    @Nullable
    private Antenna.Cabled siteNow() {
        Antenna.Cabled wired = Landline.traceFrom(level, level.dimension(), worldPosition);
        if (wired != null || !(level instanceof ServerLevel server)) return wired;
        UUID patched = RackModuleStore.of(server).patchedSiteOf(worldPosition);
        return patched == null ? null : new Antenna.Cabled(patched, Feeder.NONE, 0);
    }

    public void remeasure() {
        if (level == null || level.isClientSide) return;
        LatticeTower.Measure now = LatticeTower.measure(level, worldPosition);

        Antenna.Cabled wired = siteNow();
        RackModuleStore.Feed feed = level instanceof ServerLevel server
                ? RackModuleStore.of(server).feedOf(worldPosition) : null;
        AntennaMatch nowMatch = feed == null ? AntennaMatch.NONE : feed.match();
        boolean nowDiplexed = feed != null && feed.diplexed();
        bands = feed == null ? List.of() : feed.bands();
        boolean nowFmDipole = FmDipoleBlock.sitsOn(level, worldPosition, now.counted());
        if (now.counted() != height || now.feeder() != feeder || !Objects.equals(wired, cabled)
                || nowMatch != match || nowDiplexed != diplexed || nowFmDipole != fmDipole) {
            height = now.counted();
            feeder = now.feeder();
            cabled = wired;
            match = nowMatch;
            diplexed = nowDiplexed;
            fmDipole = nowFmDipole;
            setChanged();
        }
        write();
    }

    public void remeasureIfMoved() {
        if (level == null || level.isClientSide) return;
        Antenna.Cabled wired = siteNow();
        if (Objects.equals(wired, cabled)) return;
        cabled = wired;
        setChanged();
        write();
    }

    private void write() {
        if (!(level instanceof ServerLevel server)) return;
        AntennaStore store = AntennaStore.of(server);
        if (height == 0) {
            store.forget(worldPosition);
            return;
        }
        store.measure(worldPosition, height, feeder, cabled, match, diplexed, fmDipole);
        store.setBands(worldPosition, diplexed ? bands : List.of());
    }

    private void erase() {
        if (level instanceof ServerLevel server) AntennaStore.of(server).forget(worldPosition);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) remeasure();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        erase();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(TAG_HEIGHT, height);
        tag.putString(TAG_FEEDER, feeder.id());
        tag.putString(TAG_MATCH, match.id());
        tag.putBoolean(TAG_DIPLEXER, diplexed);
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
        fmDipole = tag.getBoolean(TAG_FM_DIPOLE);
        if (height == 0) feeder = Feeder.NONE;
        cabled = tag.hasUUID(TAG_SITE)
                ? new Antenna.Cabled(tag.getUUID(TAG_SITE), Feeder.byId(tag.getString(TAG_LANDLINE)),
                        tag.getInt(TAG_RUN))
                : null;
    }
}
