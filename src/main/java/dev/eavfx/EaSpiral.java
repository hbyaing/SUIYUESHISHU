package dev.eavfx;

import net.minecraft.world.phys.Vec3;

/** One world-space frame for the three gouges and their visible leading edges.
 *  The carve is spatial, never a time-integrated union of rotating circles. */
final class EaSpiral {
    static final double INNER = 7.25;
    static final double OUTER = 9.5;
    static final double PITCH = 48.0;
    static final double THIRD = Math.PI*2/3;
    final Vec3 axis, side, up;
    final double phase;

    EaSpiral(Vec3 direction, long seed) {
        axis = direction.normalize();
        Vec3 helper = Math.abs(axis.y)>.92 ? new Vec3(1,0,0) : new Vec3(0,1,0);
        side = axis.cross(helper).normalize();
        up = side.cross(axis);
        phase = (seed & 0xffff)*Math.PI*2/65536;
    }

    /** Bend the outer lip back on itself. The three grooves wind once every 48 blocks. */
    static double angle(double phase, double z, double rim) {
        double twist = z*(Math.PI*2/PITCH);
        return phase + twist + .09*Math.sin(3*twist+phase) + rim*.74;
    }

    static double opening(double z) {
        return clamp(z/9);
    }

    /** Same tapered, expanding pressure envelope on both sides of the network. */
    static double windRadius(double distance,double age,double front) {
        double d=Math.max(0,distance-.55);
        double grow=clamp(age/6), tip=clamp((front-distance)/10);
        return EaServer.BEAM_RADIUS*(.33+.67*grow)*(.045+.955*(1-Math.exp(-d*.255)))
                *(1+.32*clamp((d-.05)/3.15))*(.035+.965*tip);
    }

    private static double clamp(double t){
        t=Math.max(0,Math.min(1,t));
        return t*t*(3-2*t);
    }

    enum Cell { OUTSIDE, BORE, LIP }

    /** A circular silhouette with three swept recesses cut into its inside wall.
     * LIP cells are removed only at a pre-existing open face, never along the whole bore. */
    Cell classify(double dx,double dy,double dz,double from,double to) {
        double z = dx*axis.x + dy*axis.y + dz*axis.z;
        if (z<from || z>=to) return Cell.OUTSIDE;
        double d2 = dx*dx + dy*dy + dz*dz - z*z;
        if (d2<=EaServer.BEAM_RADIUS*EaServer.BEAM_RADIUS) return Cell.BORE;
        if (d2>OUTER*OUTER) return Cell.OUTSIDE;
        double open = opening(z);
        double base = EaServer.BEAM_RADIUS+(INNER-EaServer.BEAM_RADIUS)*open;
        if (d2<=base*base) return Cell.BORE;
        double depth = (OUTER-INNER)*open;
        if (depth<=0 || d2>(base+depth)*(base+depth)) return Cell.LIP;
        double rim = (Math.sqrt(d2)-base)/depth;
        double theta = Math.atan2(dx*up.x + dy*up.y + dz*up.z,dx*side.x + dy*side.y + dz*side.z);
        double curl = .5+.5*Math.cos(3*(theta-angle(phase,z,rim)));
        // Broad channels with steeper leading shoulders, all inside the same circle.
        return rim<=clamp((curl-.09)/.79) ? Cell.BORE : Cell.LIP;
    }

    static double extent(double component) {
        return OUTER*Math.sqrt(Math.max(0,1-component*component));
    }
}
