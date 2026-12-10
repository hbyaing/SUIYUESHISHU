package dev.starcrown;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

final class EternalHaloStages {
    private static final ResourceLocation SOLID = new ResourceLocation(StarcrownDoll.ID,"textures/accessory/eternal_stage_solid.png");
    private static final float TAU = (float)(Math.PI*2);
    record Stage(float heat,boolean unbound,boolean wingsVisible,boolean resonant) {}

    static Stage resolve(LivingEntity entity,ItemStack stack) {
        var local=entity==Minecraft.getInstance().player
                ? EternalReturnClient.state():EternalReturnNetwork.State.EMPTY;
        float fuel=Mth.clamp((float)EternalReturn.kindling(stack)/EternalReturn.CAP,0,1);
        float turns=Mth.clamp((float)local.recursions()/EternalReturn.CAP,0,1);
        float heat=(float)Math.sqrt(Math.max(fuel,turns));
        boolean unbound=local.activeTicks()>0 || local.recursions()>=EternalReturn.CAP;
        return new Stage(heat,unbound,EternalReturn.showsWings(stack,unbound),local.worn() && local.resonant());
    }

    static void details(PoseStack pose,MultiBufferSource buffers,float age,Stage stage) {
        float charge=stage.unbound()?1:stage.heat();
        // Let the genuine gold geometry cast shadows, never the translucent fire veins.
        if(charge<=0||ShaderPackCompat.shadowPass())return;
        emitVeins(pose.last(),buffers.getBuffer(RenderType.entityTranslucentEmissive(SOLID)),age,charge,stage.unbound());
    }

    // Local, stationary fire veins on the outer thorns; no orbiting amber
    // bands or circling pink markers, including when resonant or fully awakened.
    private static void emitVeins(PoseStack.Pose m,VertexConsumer out,float age,float charge,boolean unbound) {
        for(int i=0;i<8;i++) {
            if(!unbound && (i+.35f)/8>charge) continue;
            float a=TAU*i/8 + .14f;
            float z=.049f;
            int ember=(i%3==0)?0xFFCF75:0xF77A39;
            float radius=.34f + .105f*(i%4)/3;
            float x=Mth.cos(a)*radius,y=Mth.sin(a)*radius;
            float b=a+.13f*(i%2==0?1:-1);
            float x1=Mth.cos(b)*(radius+.039f),y1=Mth.sin(b)*(radius+.039f);
            float x2=Mth.cos(a-.04f)*(radius+.083f),y2=Mth.sin(a-.04f)*(radius+.083f);
            int alpha=(int)(95+120*charge+26*Mth.sin(age*.17f+i));
            stripe(out,m,x,y,x1,y1,.010f,z,ember,alpha);
            stripe(out,m,x1,y1,x2,y2,.008f,z,ember,alpha-15);
        }
    }
    private static void stripe(VertexConsumer out,PoseStack.Pose m,float x,float y,float x2,float y2,float w,
            float z,int rgb,int alpha) {
        float dx=x2-x,dy=y2-y,f=(w*.5f)/Mth.sqrt(dx*dx+dy*dy),u=-dy*f,v=dx*f;
        quad(out,m,x-u,y-v,x2-u,y2-v,x2+u,y2+v,x+u,y+v,z,rgb,alpha);
    }
    private static void quad(VertexConsumer out,PoseStack.Pose m,float x0,float y0,float x1,float y1,
            float x2,float y2,float x3,float y3,float z,int rgb,int a) {
        v(out,m,x0,y0,z,rgb,a);v(out,m,x1,y1,z,rgb,a);v(out,m,x2,y2,z,rgb,a);v(out,m,x3,y3,z,rgb,a);
    }
    private static void v(VertexConsumer out,PoseStack.Pose m,float x,float y,float z,int rgb,int a) {
        out.vertex(m.pose(),x,y,z).color(rgb>>16&255,rgb>>8&255,rgb&255,a).uv(.5f,.5f)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(m.normal(),0,0,1).endVertex();
    }
    private EternalHaloStages() {}
}
