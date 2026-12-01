package dev.starcrown;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Geometry shared by the rendered shaft and its server-side footprint. */
final class ExcaliburImpact {
    static final double HEIGHT = 32;
    static final double CORE_WIDTH = 9;
    static final int CRATER_RADIUS = 32, CRATER_DEPTH = 32;
    static final double FOOT_OFFSET = .11;

    static Vec3 axis(Direction face) {
        Vec3 up = new Vec3(0, 1, 0);
        if (face == null) return up;
        Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
        return face.getAxis().isVertical() ? normal : up.add(normal.scale(.48)).normalize();
    }

    static int craterLayers(double dx, double dz) {
        // Account for the tiny horizontal drift in Minecraft's straight-up/down look vector.
        double inward = CRATER_RADIUS - Math.hypot(dx, dz) + .00001;
        return inward < 0 ? 0 : Math.min(CRATER_DEPTH, 1 + (int)(inward * CRATER_DEPTH / CRATER_RADIUS));
    }
}
