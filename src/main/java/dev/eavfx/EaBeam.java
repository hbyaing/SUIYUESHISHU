package dev.eavfx;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.util.Mth;
import net.minecraft.client.renderer.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;
import java.io.IOException;

/** Rounded launch cap blended into a solid, shader-lit cylinder. */
public final class EaBeam extends RenderType {
    private static final ResourceLocation FLOW = new ResourceLocation("starcrown_ea", "textures/effect/beam_flow.png");
    private static ShaderInstance core, glow;
    private static final MultiBufferSource.BufferSource BUFFER = MultiBufferSource.immediate(new BufferBuilder(262144));
    private static final RenderType CORE = type(false), GLOW = type(true);
    private static final int SIDES=48,CAP_RINGS=12;

    private EaBeam() { super("ea_beam_unused", DefaultVertexFormat.POSITION_COLOR_TEX, VertexFormat.Mode.QUADS, 256, false, false, ()->{}, ()->{}); }

    private static RenderType type(boolean emission) {
        return create(emission ? "ea_beam_glow" : "ea_beam_core", DefaultVertexFormat.POSITION_COLOR_TEX,
                VertexFormat.Mode.QUADS, 262144, false, !emission,
                CompositeState.builder().setShaderState(new ShaderStateShard(() -> emission ? glow : core))
                        .setTextureState(new TextureStateShard(FLOW, true, false))
                        .setTransparencyState(emission ? ADDITIVE_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
                        .setCullState(CULL).setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(emission?COLOR_WRITE:COLOR_DEPTH_WRITE)
                        .createCompositeState(false));
    }

    public static void registerShader(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), new ResourceLocation("starcrown_ea", "beam"), DefaultVertexFormat.POSITION_COLOR_TEX), s -> core=s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), new ResourceLocation("starcrown_ea", "beam_glow"), DefaultVertexFormat.POSITION_COLOR_TEX), s -> glow=s);
    }

    static void draw(PoseStack pose, Vec3 origin, Vec3 forward, Vec3 side, Vec3 up, EaFrame frame, boolean pack) {
        if (frame.length() <= .01 || frame.fade() <= 0) return;
        if (pack) {
            drawPack(pose, origin, forward, side, up, frame);
            return;
        }
        if (core == null || glow == null) return;
        float time = EaClient.visualTick()/20f;
        for (int pass=0; pass<2; pass++) {
            ShaderInstance shader = pass==0 ? core : glow;
            if (shader.getUniform("Time") != null) shader.getUniform("Time").set(time);
            RenderType type = pass==0 ? CORE : GLOW;
            VertexConsumer out = BUFFER.getBuffer(type);
            double length = frame.length();
            double growth=Math.min(1,length/8.0);
            double radius=EaServer.BEAM_RADIUS*growth*(pass==0?1:1.009);
            double cap=Math.min(EaServer.BEAM_RADIUS,length*.5);
            for(int ring=0;ring<CAP_RINGS;ring++){
                double start=ring*Math.PI*.5/CAP_RINGS,end=(ring+1)*Math.PI*.5/CAP_RINGS;
                band(out,pose,origin,forward,side,up,cap*(1-Math.cos(start)),cap*(1-Math.cos(end)),
                        radius*Math.sin(start),radius*Math.sin(end),-Math.cos(start),-Math.cos(end),radius,frame.fade());
            }
            band(out,pose,origin,forward,side,up,cap,length-cap,radius,radius,0,0,radius,frame.fade());
            for(int ring=CAP_RINGS;ring>0;ring--){
                double start=ring*Math.PI*.5/CAP_RINGS,end=(ring-1)*Math.PI*.5/CAP_RINGS;
                band(out,pose,origin,forward,side,up,length-cap*(1-Math.cos(start)),
                        length-cap*(1-Math.cos(end)),radius*Math.sin(start),radius*Math.sin(end),
                        Math.cos(start),Math.cos(end),radius,frame.fade());
            }
            BUFFER.endBatch(type);
        }
    }

    private record Ring(double y, double radius, double axialNormal) {}
    private record Sample(Vec3 position, Vec3 normal, float r, float g, float b, float alpha) {}

    /** A bounded, rounded vanilla entity mesh with a travelling gold core and crimson corona. */
    private static void drawPack(PoseStack pose, Vec3 origin, Vec3 forward, Vec3 side, Vec3 up, EaFrame frame) {
        final int sides = origin.lengthSqr() > 52*52 ? 24 : 32, capRings = 6;
        double length = frame.length(), growth = Math.min(1, length / 8.0);
        double radius = EaServer.BEAM_RADIUS * growth, cap = Math.min(EaServer.BEAM_RADIUS, length * .5);
        int middle = Math.max(1, Math.min(24, (int)Math.ceil((length - 2 * cap) / 2.0)));
        Ring[] rings = new Ring[2 * capRings + middle + 1];
        for (int i=0; i <= capRings; i++) {
            double a = i * Math.PI * .5 / capRings, x = cap * (1 - Math.cos(a)), r = radius * Math.sin(a);
            rings[i] = new Ring(x, r, -Math.cos(a));
            rings[rings.length - 1 - i] = new Ring(length - x, r, Math.cos(a));
        }
        for (int i=1; i < middle; i++) {
            rings[i + capRings] = new Ring(cap + (length - 2 * cap) * i / middle, radius, 0);
        }
        Vec3 eye = WeaponPackGeometry.eye(WeaponPackGeometry.inverseView(pose.last()));
        Vec3[] radials = new Vec3[sides];
        for (int i=0; i < sides; i++) radials[i] = radial(side, up, (float)i / sides);
        double clock = EaClient.visualTick() / 20.0;
        for (int pass=0; pass<2; pass++) {
            RenderType type = pass==0
                    ? RenderType.entityTranslucentCull(WeaponPackGeometry.WHITE) : WeaponPackGeometry.EMISSIVE;
            VertexConsumer out = BUFFER.getBuffer(type);
            Sample[] lower=new Sample[sides], upper=new Sample[sides];
            samplePack(lower, rings[0], radials, origin, forward, eye, radius, clock, frame.fade(), pass!=0);
            for (int j=1; j<rings.length; j++) {
                if (rings[j].y() - rings[j-1].y() < 1e-7) continue;
                samplePack(upper, rings[j], radials, origin, forward, eye, radius, clock, frame.fade(), pass!=0);
                for (int i=0; i<sides; i++) {
                    int next=(i+1)%sides;
                    putPack(out,pose.last(),lower[i]); putPack(out,pose.last(),upper[i]);
                    putPack(out,pose.last(),upper[next]); putPack(out,pose.last(),lower[next]);
                }
                Sample[] swap=lower; lower=upper; upper=swap;
            }
            BUFFER.endBatch(type);
        }
    }

    private static void samplePack(Sample[] dest, Ring ring, Vec3[] radials, Vec3 origin,
                                   Vec3 axis, Vec3 eye, double radius, double clock, float fade, boolean glow) {
        Vec3 center=origin.add(axis.scale(ring.y()));
        Vec3 axial=axis.scale(ring.axialNormal());
        for (int i=0; i<radials.length; i++) {
            double turn=2*Math.PI*i/radials.length, y=ring.y();
            Vec3 p=center.add(radials[i].scale(ring.radius()*(glow?1.014:1)));
            Vec3 n=axial.add(radials[i].scale(ring.radius()/radius)).normalize();
            float facing=(float)Math.abs(n.dot(eye.subtract(p).normalize()));
            float rim=(float)Math.pow(1-Mth.clamp(facing,0,1),2.2);
            float vein=.5f+.5f*Mth.cos((float)(4*turn-y*.61+clock*8));
            vein*=vein; vein*=vein;
            if (glow) {
                dest[i]=new Sample(p,n,1,.042f+.19f*vein,.03f,fade*(.21f*rim+.19f*vein));
            } else {
                float plasma=.5f+.5f*Mth.sin((float)(2*turn+y*.87-clock*5+.83*Math.sin(3*turn-y*.34+clock*6)));
                float core=.2f+.8f*plasma;
                float lower=.5f-.5f*Mth.sin((float)turn);
                float corona=Mth.clamp(1.08f*rim+.32f*lower*(.4f+.6f*vein),0,1);
                dest[i]=new Sample(p,n,Mth.lerp(corona,1,.57f+.43f*vein),
                        Mth.lerp(corona,.62f+.38f*core,.016f+.09f*vein),
                        Mth.lerp(corona,.29f+.63f*core,.022f),fade);
            }
        }
    }

    private static void putPack(VertexConsumer out,PoseStack.Pose pose,Sample sample) {
        WeaponPackGeometry.put(out,pose,sample.position(),sample.normal(),.5f,.5f,
                sample.r(),sample.g(),sample.b(),sample.alpha());
    }

    private static void band(VertexConsumer out,PoseStack pose,Vec3 origin,Vec3 axis,Vec3 side,Vec3 up,
                             double start,double end,double radius0,double radius1,
                             double axialNormal0,double axialNormal1,double radius,float alpha){
        if(end-start<1e-7)return;
        Vec3 center0=origin.add(axis.scale(start)),center1=origin.add(axis.scale(end));
        for(int facet=0;facet<SIDES;facet++){
            float u0=facet/(float)SIDES,u1=(facet+1)/(float)SIDES;
            Vec3 radial0=radial(side,up,u0),radial1=radial(side,up,u1);
            Vec3 along0=axis.scale(axialNormal0),along1=axis.scale(axialNormal1);
            put(out,pose,center0.add(radial0.scale(radius0)),along0.add(radial0.scale(radius0/radius)),start,u0,alpha);
            put(out,pose,center1.add(radial0.scale(radius1)),along1.add(radial0.scale(radius1/radius)),end,u0,alpha);
            put(out,pose,center1.add(radial1.scale(radius1)),along1.add(radial1.scale(radius1/radius)),end,u1,alpha);
            put(out,pose,center0.add(radial1.scale(radius0)),along0.add(radial1.scale(radius0/radius)),start,u1,alpha);
        }
    }
    private static Vec3 radial(Vec3 side,Vec3 up,float fraction){
        double angle=fraction*2*Math.PI;
        return side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
    }
    private static void put(VertexConsumer out,PoseStack pose,Vec3 p,Vec3 normal,double distance,float across,float alpha) {
        var n=pose.last().normal().transform(new org.joml.Vector3f((float)normal.x,(float)normal.y,(float)normal.z)).normalize();
        out.vertex(pose.last().pose(),(float)p.x,(float)p.y,(float)p.z)
                .color(n.x*.5f+.5f,n.y*.5f+.5f,n.z*.5f+.5f,alpha)
                .uv((float)distance,across).endVertex();
    }
}
