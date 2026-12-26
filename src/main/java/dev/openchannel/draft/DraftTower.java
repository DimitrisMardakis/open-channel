package dev.openchannel.draft;

import dev.openchannel.signal.Beam;
import dev.openchannel.signal.LogPeriodic;
import dev.openchannel.signal.Yagi;
import dev.openchannel.signal.YagiSize;
import org.jetbrains.annotations.Nullable;
import dev.openchannel.radio.AntennaStore;
import dev.openchannel.radio.Frequency;
import dev.openchannel.rack.RackModuleStore;
import dev.openchannel.rack.modules.LandlineRack;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.AntennaMatch;
import dev.openchannel.signal.AntennaRole;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.Collinear;
import dev.openchannel.signal.Feeder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public record DraftTower(Antenna antenna, List<Frequency> sends, List<Frequency> hears) implements DraftSpot {
    public static final int MOST_TOWERS = 64;
    public static final int MOST_FREQUENCIES = 5;
    private static final StreamCodec<ByteBuf, List<Frequency>> FREQUENCIES =
            Frequency.STREAM_CODEC.apply(ByteBufCodecs.list());
    public static final StreamCodec<ByteBuf, DraftTower> STREAM_CODEC = StreamCodec.of(DraftTower::write, DraftTower::read);

    public DraftTower {
        antenna = settled(antenna, sends, hears);
        sends = sends.stream().limit(MOST_FREQUENCIES).toList();
        hears = hears.stream().limit(MOST_FREQUENCIES).toList();
    }

    public static List<DraftTower> of(ServerLevel level, UUID player, Vec3 near) {
        AntennaStore antennas = AntennaStore.of(level);
        List<DraftTower> out = new ArrayList<>();
        for (RackModuleStore.Hookup one : RackModuleStore.of(level)
                .hookups(rack -> LandlineRack.belongsTo(rack, player))) {
            Antenna antenna = antennas.antennaAt(level, one.base());
            if (antenna != null) out.add(new DraftTower(antenna, one.sends(), one.hears()));
        }
        out.sort(Comparator.comparingDouble(tower -> tower.antenna().controller().distanceToSqr(near)));
        return List.copyOf(out.subList(0, Math.min(MOST_TOWERS, out.size())));
    }

    private static Antenna settled(Antenna antenna, List<Frequency> sends, List<Frequency> hears) {
        if (!antenna.autoTuned()) return antenna;
        Set<Frequency> used = new HashSet<>(sends);
        used.addAll(hears);
        Antenna shared = antenna.match() == AntennaMatch.AUTO
                ? antenna.withMatch(AntennaMatch.HIGH_Q).tunedTo(List.copyOf(used)) : antenna;
        if (shared.branches().size() != 2) return shared;
        return shared.withDiplexer(settled(shared.branches().getFirst()), settled(shared.branches().getLast()));
    }

    private static Antenna.Branch settled(Antenna.Branch branch) {
        return branch.match() != AntennaMatch.AUTO ? branch
                : new Antenna.Branch(AntennaMatch.HIGH_Q, branch.tuned(), branch.combined(), branch.carries(),
                        branch.duplexed());
    }

    @Override
    public UUID id() {
        return antenna.id();
    }

    @Override
    public String name() {
        return antenna.name();
    }

    @Override
    public int x() {
        return (int) Math.floor(antenna.controller().x);
    }

    @Override
    public int z() {
        return (int) Math.floor(antenna.controller().z);
    }

    @Override
    public Antenna standing(ResourceKey<Level> dimension, BlockSource ground) {
        return antenna;
    }

    public DraftAntenna kind() {
        if (!antenna.panels().isEmpty()) {
            return switch (onlyBeam()) {
                case Yagi yagi -> yagi.size() == YagiSize.LONG ? DraftAntenna.YAGI_LONG : DraftAntenna.YAGI_SHORT;
                case LogPeriodic log -> switch (log.boom()) {
                    case 1 -> DraftAntenna.LOG_PERIODIC_1;
                    case 2 -> DraftAntenna.LOG_PERIODIC_2;
                    default -> DraftAntenna.LOG_PERIODIC_3;
                };
                case null, default -> DraftAntenna.PANEL;
            };
        }
        if (antenna.fmDipole()) return DraftAntenna.DIPOLE;
        if (antenna.collinear() == null) return DraftAntenna.TOWER;
        return switch (antenna.collinear().sections()) {
            case 1 -> DraftAntenna.DIPOLE;
            case 2 -> DraftAntenna.COLLINEAR_2;
            default -> DraftAntenna.COLLINEAR_3;
        };
    }

    @Nullable
    private Beam onlyBeam() {
        return antenna.panels().size() == 1 ? antenna.panels().getFirst().beam() : null;
    }

    public Component antennaName() {
        if (onlyBeam() instanceof LogPeriodic log) {
            return Component.translatable("screen.openchannel.draft_tower_log_periodic", log.boom(), log.fromMegahertz());
        }
        if (onlyBeam() instanceof Yagi yagi) {
            return Component.translatable("screen.openchannel.draft_tower_yagi", yagi.size().rods(), yagi.lowest(), yagi.highest());
        }
        if (antenna.panels().stream().anyMatch(panel -> panel.beam() != null)) {
            return Component.translatable("screen.openchannel.draft_tower_aimed", antenna.panels().size());
        }
        Collinear collinear = antenna.panels().isEmpty() && !antenna.fmDipole() ? antenna.collinear() : null;
        return collinear == null ? Component.translatable(kind().translationKey())
                : Component.translatable("screen.openchannel.draft_tower_collinear", collinear.sections(),
                collinear.lowest(), collinear.highest());
    }

    public DraftPin copiedTo(DraftPin pin) {
        DraftPin like = pin.with(kind()).tall(antenna.mastBlocks()).with(antenna.feeder());
        return sends.stream().filter(kind()::fits).findFirst().map(like::on).orElse(like);
    }

    private static void write(ByteBuf buffer, DraftTower tower) {
        Antenna antenna = tower.antenna;
        UUIDUtil.STREAM_CODEC.encode(buffer, antenna.id());
        ResourceKey.streamCodec(net.minecraft.core.registries.Registries.DIMENSION).encode(buffer, antenna.dimension());
        ByteBufCodecs.stringUtf8(AntennaStore.NAME_LIMIT).encode(buffer, antenna.name());
        write(buffer, antenna.controller());
        write(buffer, antenna.tip());
        ByteBufCodecs.VAR_INT.encode(buffer, antenna.mastBlocks());
        write(buffer, antenna.feeder());
        buffer.writeBoolean(antenna.cabled() != null);
        if (antenna.cabled() != null) {
            write(buffer, antenna.cabled().cable());
            ByteBufCodecs.VAR_INT.encode(buffer, antenna.cabled().runBlocks());
        }
        buffer.writeBoolean(antenna.duplexed());
        buffer.writeBoolean(antenna.diplexed());
        buffer.writeBoolean(antenna.fmDipole());
        buffer.writeByte(antenna.collinear() == null ? 0 : antenna.collinear().sections());
        buffer.writeByte(antenna.collinear() == null ? 0 : antenna.collinear().cut());
        ByteBufCodecs.VAR_INT.encode(buffer, antenna.panels().size());
        for (Antenna.Panel panel : antenna.panels()) {
            write(buffer, panel.boresight());
            write(buffer, panel.beam());
        }
        write(buffer, antenna.match());
        FREQUENCIES.encode(buffer, antenna.tuning());
        ByteBufCodecs.VAR_INT.encode(buffer, antenna.branches().size());
        for (Antenna.Branch branch : antenna.branches()) {
            write(buffer, branch.match());
            FREQUENCIES.encode(buffer, branch.tuned() == null ? List.of() : List.of(branch.tuned()));
            ByteBufCodecs.VAR_INT.encode(buffer, branch.combined());
            FREQUENCIES.encode(buffer, List.copyOf(branch.carries()));
            buffer.writeBoolean(branch.duplexed());
        }
        ByteBufCodecs.VAR_INT.encode(buffer, antenna.combined());
        FREQUENCIES.encode(buffer, tower.sends);
        FREQUENCIES.encode(buffer, tower.hears);
    }

    private static DraftTower read(ByteBuf buffer) {
        UUID id = UUIDUtil.STREAM_CODEC.decode(buffer);
        ResourceKey<Level> dimension = ResourceKey.streamCodec(net.minecraft.core.registries.Registries.DIMENSION).decode(buffer);
        String name = ByteBufCodecs.stringUtf8(AntennaStore.NAME_LIMIT).decode(buffer);
        Vec3 foot = readPoint(buffer), tip = readPoint(buffer);
        int mastBlocks = ByteBufCodecs.VAR_INT.decode(buffer);
        Feeder feeder = readOne(buffer, Feeder.values());
        Antenna.Cabled cabled = null;
        if (buffer.readBoolean()) {
            Feeder coax = readOne(buffer, Feeder.values());
            cabled = new Antenna.Cabled(id, coax, ByteBufCodecs.VAR_INT.decode(buffer));
        }
        boolean duplexed = buffer.readBoolean(), diplexed = buffer.readBoolean(), fmDipole = buffer.readBoolean();
        int sections = buffer.readByte(), cut = buffer.readByte();
        List<Antenna.Panel> panels = new ArrayList<>();
        for (int left = ByteBufCodecs.VAR_INT.decode(buffer); left > 0; left--) {
            Vec3 boresight = readPoint(buffer);
            panels.add(new Antenna.Panel(boresight, readBeam(buffer)));
        }
        AntennaMatch match = readOne(buffer, AntennaMatch.values());
        List<Frequency> tuning = FREQUENCIES.decode(buffer);
        List<Antenna.Branch> branches = new ArrayList<>();
        for (int left = ByteBufCodecs.VAR_INT.decode(buffer); left > 0; left--) {
            AntennaMatch own = readOne(buffer, AntennaMatch.values());
            List<Frequency> tuned = FREQUENCIES.decode(buffer);
            int combined = ByteBufCodecs.VAR_INT.decode(buffer);
            branches.add(new Antenna.Branch(own, tuned.isEmpty() ? null : tuned.getFirst(), combined,
                    Set.copyOf(FREQUENCIES.decode(buffer)), buffer.readBoolean()));
        }
        int combined = ByteBufCodecs.VAR_INT.decode(buffer);
        Antenna antenna = new Antenna(id, dimension, name, AntennaRole.NOTHING, foot, tip, mastBlocks, Set.of(), Set.of(),
                true, feeder, cabled, duplexed, panels, match, diplexed, fmDipole, tuning, branches, combined,
                sections > 0 ? new Collinear(sections, cut) : null);
        return new DraftTower(antenna, FREQUENCIES.decode(buffer), FREQUENCIES.decode(buffer));
    }

    private static void write(ByteBuf buffer, @Nullable Beam beam) {
        switch (beam) {
            case Yagi yagi -> buffer.writeByte(yagi.size().ordinal() + 1).writeByte(yagi.cut());
            case LogPeriodic log -> buffer.writeByte(YagiSize.values().length + log.boom()).writeByte(log.wide() ? 1 : 0);
            case null, default -> buffer.writeByte(0);
        }
    }

    @Nullable
    private static Beam readBeam(ByteBuf buffer) {
        int yagis = YagiSize.values().length, kind = Math.clamp(buffer.readByte(), 0, yagis + LogPeriodic.MOST_BOOM);
        if (kind == 0) return null;
        int cut = buffer.readByte();
        return kind <= yagis ? new Yagi(YagiSize.values()[kind - 1], cut) : new LogPeriodic(kind - yagis, cut == 1);
    }

    private static void write(ByteBuf buffer, Vec3 point) {
        buffer.writeDouble(point.x);
        buffer.writeDouble(point.y);
        buffer.writeDouble(point.z);
    }

    private static Vec3 readPoint(ByteBuf buffer) {
        return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
    }

    private static void write(ByteBuf buffer, Enum<?> one) {
        buffer.writeByte(one.ordinal());
    }

    private static <T> T readOne(ByteBuf buffer, T[] values) {
        return values[Math.clamp(buffer.readByte(), 0, values.length - 1)];
    }
}
