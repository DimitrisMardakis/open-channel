package dev.openchannel.cable;

import net.minecraft.world.phys.Vec3;

public record CableDrum(Vec3 axis, Vec3 along, Vec3 out, double radius, double rest, double lean) {
    public CableDrum(Vec3 axis, Vec3 along, Vec3 out, double radius) {
        this(axis, along, out, radius, 0, AnchorRows.MOST_LEAN);
    }

    CableDrum settled(Vec3 in, Vec3 on) {
        if (rest == 0) return this;
        boolean lies = in.normalize().add(on.normalize()).dot(out) < 0;
        return lies ? new CableDrum(axis, along, out, rest, rest, lean) : new CableDrum(axis, along, out, radius, 0, lean);
    }
}
