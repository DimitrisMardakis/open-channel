package dev.openchannel.block;

import dev.openchannel.rack.RackFace;
import dev.openchannel.rack.Surplus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

public final class MainframeFront {
    public static final double OUT = -1.2 * RackFace.PIXEL;
    public static final double PLATE_OUT = OUT + 0.1 * RackFace.PIXEL;
    public static final int LAMPS = 16;
    public static final float POWER_U = 3.2f, FAULT_U = 5.4f, STATUS_V = 13.6f;
    public static final float METER_U = 5f, METER_V = 9.7f, METER_SIZE = 1.25f;
    private static final int LAMPS_IN_ROW = 8;
    private static final float FIRST_U = 2.7f, STEP_U = 1.514f, FIRST_V = 2.9f, STEP_V = 1.9f;
    private static final float PLATE_LEFT = 1.5f, PLATE_RIGHT = 14.5f, PLATE_TOP = 1.4f, PLATE_BOTTOM = 6.3f;
    private static final float METER_HALF_WIDTH = 2.6f * METER_SIZE, METER_HALF_HEIGHT = 1.5f * METER_SIZE;
    private static final float LAMP_REACH = Surplus.SIZE;
    private static final double LEAST_WATTS = 100, DECADES = 3;
    private static final String KEY = "message.openchannel.mainframe_";

    public record Panel(boolean powered, int racks, int limit, int watts, int leftOut, boolean overLimit) {
        public static final Panel DARK = new Panel(false, 0, LAMPS, 0, 0, false);

        public int lit() {
            if (!powered || racks <= 0) return 0;
            return Math.clamp((long) racks * LAMPS / Math.max(LAMPS, limit), 1, LAMPS);
        }

        public double needle() {
            return !powered || watts <= LEAST_WATTS ? 0 : Math.min(1, Math.log10(watts / LEAST_WATTS) / DECADES);
        }

        public boolean fault() {
            return overLimit || leftOut > 0;
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putBoolean("powered", powered);
            tag.putInt("racks", racks);
            tag.putInt("limit", limit);
            tag.putInt("watts", watts);
            tag.putInt("left_out", leftOut);
            tag.putBoolean("over_limit", overLimit);
            return tag;
        }

        static Panel load(CompoundTag tag) {
            return new Panel(tag.getBoolean("powered"), tag.getInt("racks"), tag.getInt("limit"), tag.getInt("watts"),
                    tag.getInt("left_out"), tag.getBoolean("over_limit"));
        }
    }

    private MainframeFront() {}

    public static float lampU(int lamp) {
        return FIRST_U + STEP_U * (lamp % LAMPS_IN_ROW);
    }

    public static float lampV(int lamp) {
        return FIRST_V + STEP_V * (lamp / LAMPS_IN_ROW);
    }

    @Nullable
    public static Component at(Level level, BlockPos pos, Direction face, Vec3 hit) {
        if (!(level.getBlockEntity(pos) instanceof MainframeBlockEntity mainframe)
                || mainframe.getBlockState().getValue(MainframeBlock.FACING) != face) {
            return null;
        }
        return describe(mainframe.panel(), RackFace.u(pos, face, hit), RackFace.fromTop(pos, hit));
    }

    @Nullable
    public static Component describe(Panel panel, double u, double v) {
        if (u >= PLATE_LEFT && u <= PLATE_RIGHT && v >= PLATE_TOP && v <= PLATE_BOTTOM) {
            return Component.translatable(KEY + "racks", panel.racks(), panel.limit());
        }
        if (Math.abs(u - METER_U) <= METER_HALF_WIDTH && Math.abs(v - METER_V) <= METER_HALF_HEIGHT) {
            return panel.watts() == 0 ? Component.translatable(KEY + "uses_nothing")
                    : Component.translatable(KEY + (panel.powered() ? "uses" : "starved"), amount(panel.watts()));
        }
        if (Math.abs(v - STATUS_V) > LAMP_REACH) return null;
        if (Math.abs(u - POWER_U) <= LAMP_REACH) return Component.translatable(KEY + (panel.powered() ? "power_on" : "power_off"));
        if (Math.abs(u - FAULT_U) > LAMP_REACH) return null;
        if (panel.overLimit()) return Component.translatable(KEY + "fault_racks", panel.limit());
        return panel.leftOut() == 0 ? Component.translatable(KEY + "fault_none")
                : Component.translatable(KEY + "fault", panel.leftOut());
    }

    private static String amount(int watts) {
        return watts < 1000 ? watts + " W" : String.format(Locale.ROOT, "%.1f kW", watts / 1000.0);
    }
}
