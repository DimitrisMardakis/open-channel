package dev.openchannel.draft;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.openchannel.block.AntennaAim;
import dev.openchannel.block.AntennaMast;
import dev.openchannel.radio.Frequency;
import dev.openchannel.radio.FrequencyBand;
import dev.openchannel.signal.Antenna;
import dev.openchannel.signal.BlockSource;
import dev.openchannel.signal.Collinear;
import dev.openchannel.signal.Feeder;
import dev.openchannel.signal.TerrainProfile;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.StringUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public record DraftPin(UUID id, String name, int x, int z, DraftAntenna antenna, Frequency frequency, int height,
                       double aim, Feeder cable) implements DraftSpot {
    public static final int NAME_LIMIT = 24;
    public static final List<Feeder> CABLES = List.of(Feeder.THIN, Feeder.SHIELDED, Feeder.HARDLINE);
    private static final int FARTHEST = 30_000_000;
    private static final int LOWEST_KILOHERTZ = 530;
    private static final int HIGHEST_KILOHERTZ = 1_700;

    public static final Codec<DraftPin> CODEC = RecordCodecBuilder.create(pin -> pin.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(DraftPin::id),
            Codec.STRING.optionalFieldOf("name", "").forGetter(DraftPin::name),
            Codec.INT.fieldOf("x").forGetter(DraftPin::x),
            Codec.INT.fieldOf("z").forGetter(DraftPin::z),
            DraftAntenna.CODEC.fieldOf("antenna").forGetter(DraftPin::antenna),
            Frequency.CODEC.fieldOf("frequency").forGetter(DraftPin::frequency),
            Codec.INT.fieldOf("height").forGetter(DraftPin::height),
            Codec.DOUBLE.optionalFieldOf("degrees").forGetter(one -> Optional.of(one.aim())),
            Codec.INT.optionalFieldOf("aim", 0).forGetter(one -> 0),
            Codec.STRING.xmap(Feeder::byId, Feeder::id).fieldOf("cable").forGetter(DraftPin::cable)
    ).apply(pin, DraftPin::saved));

    public static final StreamCodec<ByteBuf, DraftPin> STREAM_CODEC = StreamCodec.of(DraftPin::write, DraftPin::read);

    public DraftPin {
        name = name.length() > NAME_LIMIT ? name.substring(0, NAME_LIMIT) : name;
        x = Math.clamp(x, -FARTHEST, FARTHEST);
        z = Math.clamp(z, -FARTHEST, FARTHEST);
        height = Math.clamp(height, 1, AntennaMast.MOST_BLOCKS);
        aim = pointed(aim, antenna.turns() ? 0.5 : 90);
        cable = CABLES.contains(cable) ? cable : Feeder.SHIELDED;
    }

    private static DraftPin saved(UUID id, String name, int x, int z, DraftAntenna antenna, Frequency frequency, int height,
                                  Optional<Double> degrees, int clicks, Feeder cable) {
        return new DraftPin(id, name, x, z, antenna, frequency, height,
                degrees.orElse(clicks * AntennaAim.OLD_STEP_DEGREES), cable);
    }

    private static double pointed(double degrees, double step) {
        double around = Double.isFinite(degrees) ? degrees % 360 + 360 : 0;
        return Math.round(around / step) * step % 360;
    }

    public static DraftPin at(String name, int x, int z) {
        DraftAntenna antenna = DraftAntenna.DIPOLE;
        return new DraftPin(UUID.randomUUID(), name, x, z, antenna, antenna.usualFrequency(), antenna.usualHeight(), 0,
                Feeder.SHIELDED);
    }

    private static void write(ByteBuf buffer, DraftPin pin) {
        UUIDUtil.STREAM_CODEC.encode(buffer, pin.id);
        ByteBufCodecs.stringUtf8(NAME_LIMIT).encode(buffer, pin.name);
        buffer.writeInt(pin.x);
        buffer.writeInt(pin.z);
        ByteBufCodecs.VAR_INT.encode(buffer, pin.antenna.ordinal());
        Frequency.STREAM_CODEC.encode(buffer, pin.frequency);
        ByteBufCodecs.VAR_INT.encode(buffer, pin.height);
        ByteBufCodecs.VAR_INT.encode(buffer, (int) Math.round(pin.aim * 2));
        ByteBufCodecs.VAR_INT.encode(buffer, CABLES.indexOf(pin.cable));
    }

    private static DraftPin read(ByteBuf buffer) {
        UUID id = UUIDUtil.STREAM_CODEC.decode(buffer);
        String name = ByteBufCodecs.stringUtf8(NAME_LIMIT).decode(buffer);
        int x = buffer.readInt(), z = buffer.readInt();
        DraftAntenna antenna = DraftAntenna.values()[Math.clamp(ByteBufCodecs.VAR_INT.decode(buffer), 0,
                DraftAntenna.values().length - 1)];
        Frequency frequency = Frequency.STREAM_CODEC.decode(buffer);
        int height = ByteBufCodecs.VAR_INT.decode(buffer);
        double aim = ByteBufCodecs.VAR_INT.decode(buffer) / 2.0;
        Feeder cable = CABLES.get(Math.clamp(ByteBufCodecs.VAR_INT.decode(buffer), 0, CABLES.size() - 1));
        return new DraftPin(id, name, x, z, antenna, frequency, height, aim, cable);
    }

    public static Optional<Frequency> frequencyOf(String text) {
        Optional<Frequency> typed = Frequency.parse(text);
        if (typed.isEmpty()) return typed;
        double number = typed.get().megahertz();
        if (number < LOWEST_KILOHERTZ || number > HIGHEST_KILOHERTZ) return typed;
        return Optional.of(Frequency.ofHundredths((int) Math.round(number / 10.0)));
    }

    public DraftPin checked(FrequencyBand band) {
        String clean = StringUtil.filterText(name);
        Frequency kept = antenna.fits(frequency) && band.contains(frequency) ? frequency : antenna.usualFrequency();
        return new DraftPin(id, clean, x, z, antenna, kept, height, aim, cable);
    }

    public DraftPin named(String name) {
        return new DraftPin(id, name, x, z, antenna, frequency, height, aim, cable);
    }

    public DraftPin movedTo(int x, int z) {
        return new DraftPin(id, name, x, z, antenna, frequency, height, aim, cable);
    }

    public DraftPin with(DraftAntenna antenna) {
        boolean keeps = antenna.fits(frequency);
        return new DraftPin(id, name, x, z, antenna, keeps ? frequency : antenna.usualFrequency(),
                keeps ? height : antenna.usualHeight(), aim, cable);
    }

    public DraftPin on(Frequency frequency) {
        return new DraftPin(id, name, x, z, antenna, frequency, height, aim, cable);
    }

    public DraftPin tall(int height) {
        return new DraftPin(id, name, x, z, antenna, frequency, height, aim, cable);
    }

    public DraftPin aimed(double aim) {
        return new DraftPin(id, name, x, z, antenna, frequency, height, aim, cable);
    }

    public DraftPin with(Feeder cable) {
        return new DraftPin(id, name, x, z, antenna, frequency, height, aim, cable);
    }

    @Override
    public List<Frequency> sends() {
        return List.of(frequency);
    }

    @Override
    public Antenna standing(ResourceKey<Level> dimension, BlockSource ground) {
        int height = ground.surface(x, z);
        return standingOn(dimension, height == BlockSource.UNKNOWN || height == BlockSource.NO_SURFACE
                ? TerrainProfile.UNKNOWN_GROUND_Y : height);
    }

    public Antenna standingOn(ResourceKey<Level> dimension, int ground) {
        Antenna bare = Antenna.upright(id, dimension, new Vec3(x + 0.5, ground, z + 0.5), height, Set.of(), true, cable);
        return switch (antenna) {
            case TOWER -> bare;
            case DIPOLE -> bare.withFmDipole();
            case COLLINEAR_2, COLLINEAR_3 -> bare.withCollinear(Collinear.cutFor(antenna.sections(), frequency));
            case PANEL -> bare.withPanels(List.of(Antenna.Panel.upright(aim(), 0)));
            case YAGI_SHORT, YAGI_LONG, LOG_PERIODIC_1, LOG_PERIODIC_2, LOG_PERIODIC_3 -> bare.withPanels(List.of(Antenna.Panel.upright(aim(), 0)
                    .withBeam(antenna.beamFor(frequency))));
        };
    }
}
