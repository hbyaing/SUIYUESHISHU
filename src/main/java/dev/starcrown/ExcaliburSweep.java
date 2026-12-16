package dev.starcrown;

import java.util.ArrayDeque;
import java.util.function.UnaryOperator;
import net.minecraft.world.phys.Vec3;

import static dev.starcrown.ExcaliburWindMesh.*;

/** Swept surface of the two transformed item sockets, from wind-up through
 * follow-through. Samples live in world space or in the hand projection, never both. */
final class ExcaliburSweep {
    private static final double STEP=.125, START=4.80, END=8.85;
    private record Slice(double age,Vec3 root,Vec3 tip,double arc) {}
    private final ArrayDeque<Slice> history=new ArrayDeque<>();
    private Slice last;
    private double next, stroke;

    boolean expired(double clock) {
        return last==null || clock-stroke>12 || clock-stroke<0;
    }

    // Only the part of the stroke actually swept before contact may seed
    // the projectile. Never borrow a previous action or a hand-space sample.
    Vec3 release(long contact,Vec3 aim) {
        if(Math.abs(stroke+7-contact)>.01)return null;
        Vec3 best=null;
        double error=1.25*1.25;
        for(Slice p:history) {
            if(p.age<5.95 || p.age>7.001)continue;
            Vec3 point=p.root.lerp(p.tip,.93);
            double e=point.distanceToSqr(aim);
            if(e<error) { best=point; error=e; }
        }
        return best;
    }

    // Interpolate the axis separately. A straight chord between successive tips
    // would shorten the blade on the quickest part of a low frame-rate swing.
    private static Slice between(Slice a,Slice b,double age) {
        double t=sat((age-a.age)/(b.age-a.age));
        Vec3 root=a.root.lerp(b.root,t), u=a.tip.subtract(a.root), v=b.tip.subtract(b.root);
        Vec3 axis=u.normalize().lerp(v.normalize(),t).normalize();
        Vec3 tip=root.add(axis.scale(u.length()*(1-t)+v.length()*t));
        return new Slice(age,root,tip,a.arc+t*(b.arc-a.arc));
    }

    private void sample(Vec3 root,Vec3 tip,double now,double age) {
        double start=now-age;
        if(last==null || Math.abs(start-stroke)>.01 || age<last.age-1.e-4 || age-last.age>1.5
                || root.distanceToSqr(last.root)>4 || tip.subtract(root).normalize().dot(last.tip.subtract(last.root).normalize())<-.72) {
            firstSample(root,tip,start,age);
            return;
        }
        if(age<=last.age+1.e-5 || last.age>=END)return;
        Slice here=new Slice(age,root,tip,last.arc+tip.distanceTo(last.tip));
        while(next<=Math.min(END,age)) {
            history.add(between(last,here,next));
            next+=STEP;
        }
        last=age>END?between(last,here,END):here;
    }

    private void firstSample(Vec3 root,Vec3 tip,double start,double age) {
        history.clear();
        stroke=start;
        last=new Slice(age,root,tip,0);
        if(age>=START && age<=END)history.add(last);
        next=Math.max(START,age+STEP);
    }

    void draw(ExcaliburWindMesh m,Vec3 root,Vec3 tip,UnaryOperator<Vec3> project,
              double now,double age,boolean first,boolean blue) {
        if(age<=END || last!=null && last.age<END)sample(root,tip,now,age);
        double life=first?1.90:2.68;
        while(!history.isEmpty() && age-history.peekFirst().age>life)history.removeFirst();
        if(last==null || history.isEmpty() || age>=END+life)return;
        double size=tip.distanceTo(root);
        double length=last.arc-history.peekFirst().arc;
        if(length<size*.003)return;
        double energy=ease((age-START)/.85)*ease(length/(.30*size))*(first?.84:1.0);
        // The extra end sample is never put in the history queue. It closes the
        // remaining fraction of a time step exactly on the currently drawn item.
        boolean live=last.age>history.peekLast().age+.0001;
        if(live)history.addLast(last);
        try {
            int fire=blue?0x127aff:0xff760b, tint=blue?0x44deff:0xffbd2e;
            int pearl=blue?0xe0fbff:0xfff4bd;
            var film=m.strip(SAIL,fire);
            var bloom=m.strip(BRUSH,fire);
            var edge=m.strip(BRUSH,tint);
            var hot=m.strip(THREAD,pearl);
            var inner=m.strip(BRUSH,tint);
            var streak=m.strip(THREAD,WHITE);
            var fine=m.strip(THREAD,tint);
            for(Slice p:history) {
                double old=sat((age-p.age)/life), fade=1-ease(old);
                double intensity=energy*fade*ease((p.age-START)/.66)*(1-ease((p.age-8.08)/.77));
                // Keep a stable UV at each physical section even when the tail expires.
                double arc=p.arc/size, s=.24+.52*sat(arc/3.7);
                Vec3 a=project.apply(p.root), b=project.apply(p.tip), d=b.subtract(a);
                double ripple=.020*Math.sin(6.1*arc-2*old)+.009*Math.cos(14*arc);
                double lobe=.5+.5*Math.sin(8.6*arc-1.1+2.8*old);
                double r=.30+.70*fade;
                film.edge(a.add(d.scale(.02+.52*old+.11*lobe)),b,s,(.65+.41*lobe)*intensity);
                bloom.push(a.lerp(b,.87),d.scale(.47*r),s,.84*intensity);
                edge.push(a.lerp(b,.962),d.scale(.17*r),s,1.12*intensity);
                hot.push(a.lerp(b,.993),d.scale(.059*r),s,1.27*intensity);
                inner.push(a.lerp(b,.68+.19*old+ripple),d.scale((.12+.065*lobe)*r),s,(.29+.66*lobe)*intensity);
                streak.push(a.lerp(b,.78+.15*old-.63*ripple),d.scale(.045*r),s,(.26+.66*lobe)*intensity);
                fine.push(a.lerp(b,.39+1.5*ripple+.38*old),d.scale(.045*r),s,.72*intensity*(1-lobe));
            }
        } finally {
            if(live)history.removeLast();
        }
    }
}
