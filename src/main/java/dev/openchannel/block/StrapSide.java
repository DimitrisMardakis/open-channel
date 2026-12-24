package dev.openchannel.block;

import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

public enum StrapSide implements StringRepresentable {
    NONE(null), NORTH(Direction.NORTH), EAST(Direction.EAST), SOUTH(Direction.SOUTH), WEST(Direction.WEST);

    @Nullable
    private final Direction side;

    StrapSide(@Nullable Direction side) {
        this.side = side;
    }

    @Nullable
    public Direction side() {
        return side;
    }

    public static StrapSide of(@Nullable Direction side) {
        for (StrapSide one : values()) {
            if (one.side == side) return one;
        }
        return NONE;
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
