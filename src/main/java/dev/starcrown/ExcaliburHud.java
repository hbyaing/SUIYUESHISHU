package dev.starcrown;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.ClientChatReceivedEvent;

/** Three fixed clocks. The two badges occupy their parent skill's column only while earned. */
final class ExcaliburHud {
    private static final ResourceLocation ASSET=new ResourceLocation(StarcrownDoll.ID,"textures/gui/excalibur_hud.png");
    private static final ResourceLocation SWEEP=new ResourceLocation(StarcrownDoll.ID,"textures/gui/excalibur_sunwave.png");
    private static final String PREFIX="message.starcrowndoll.excalibur.";
    private static final int[] COOLDOWN={ExcaliburCombat.WIND_CD,ExcaliburCombat.BURST_CD,ExcaliburCombat.LIGHT_CD};
    private static final long[] READY=new long[3];
    private static long blocked;
    private final GuiGraphics g;
    private final float partial;
    private final int size,left,top;

    ExcaliburHud(GuiGraphics g,float partial) {
        this.g=g;
        this.partial=partial;
        int free=g.guiWidth()/2-119;
        size=free>=69?19:free>=57?15:14;
        left=free>=57?7:4;
        top=g.guiHeight()-size-(free>=57?7:49);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    static void clear() { java.util.Arrays.fill(READY,-200); blocked=-200; }
    static void ready(int skill) { READY[skill]=ExcaliburVisuals.beamClock(); }

    static void message(ClientChatReceivedEvent.System e) {
        if(!e.isOverlay() || !(e.getMessage().getContents() instanceof TranslatableContents text)
                || !text.getKey().startsWith(PREFIX))return;
        var p=Minecraft.getInstance().player;
        if(p==null || !p.isHolding(StarcrownDoll.EXCALIBUR.get()))return;
        switch(text.getKey().substring(PREFIX.length())) {
            case "blocked" -> blocked=ExcaliburVisuals.beamClock();
            case "chant","wind","interrupted","burst","light","cancel","cooldown","perfect","counter" -> {}
            default -> {return;}
        }
        e.setCanceled(true);
    }

    private void slice(int px,int py,int w,int h,int u,int v,int sw,int sh) {
        if(w>0 && h>0)g.blit(ASSET,px,py,w,h,(float)u,(float)v,sw,sh,1024,512);
    }

    private int x(int id) {return left+id*(size+2);}
    private void icon(int id,boolean sweep,int y,int v,int height) {
        if(height<=0)return;
        if(sweep)g.blit(SWEEP,0,y,128,height,0f,(float)v,128,height,128,256);
        else slice(0,y,128,height,128*id,v,128,height);
    }
    private void skill(int id,int ticks,boolean sweep) {
        int x=x(id);
        double clock=ExcaliburVisuals.beamClock()+partial;
        if(id==1 && clock-blocked<7 && clock>=blocked)x+=Math.round((float)Math.sin((clock-blocked)*2)*1.2f);
        // Source and destination are both 128 units. GUI scaling preserves subpixel time even at 1x.
        var pose=g.pose();
        pose.pushPose();
        try {
            pose.translate(x,top,0);
            pose.scale(size/128f,size/128f,1);
            if(ticks>0) {
                int y=Mth.clamp(Math.round(128*(1-(ticks-partial)/COOLDOWN[id])),0,128);
                icon(id,sweep,y,128+y,128-y);
                icon(id,sweep,0,0,y);
                if(y>2 && y<126) {
                    int edge=Math.max(0,18-Math.min(y,128-y));
                    slice(edge,y-12,128-2*edge,25,sweep?256:id*128,256,128,25);
                }
            } else {
                float t=(float)(clock-READY[id]);
                float flash=t>=0 && t<6?.52f*Mth.sin(t*Mth.PI/6):0;
                RenderSystem.setShaderColor(1+flash,1+flash,1+flash,1);
                icon(id,sweep,0,0,128);
            }
        } finally {
            RenderSystem.setShaderColor(1,1,1,1);
            pose.popPose();
        }
    }
    private void badge(int column,int id,float flash) {
        int w=Math.round(size*.61f+flash);
        RenderSystem.setShaderColor(1+flash*.25f,1+flash*.25f,1+flash*.25f,1);
        slice(x(column)+(size-w)/2,top-w-2,w,w,id*128,0,128,128);
        RenderSystem.setShaderColor(1,1,1,1);
    }
    void skills(int wind,int burst,int light,int follow,boolean counter,boolean gold,int mana) {
        skill(0,wind,gold);
        skill(1,burst,false);
        skill(2,light,false);
        if(mana<100 && light==0) slice(x(2),top,size,size,256,128,128,128);
        if(counter)badge(0,4,0);
        if(follow>0)badge(1,3,follow<20?.5f+.5f*Mth.cos((follow-partial)*.95f):0);
    }

    // One continuous gauge: its length is either earned mana or remaining golden time.
    void meter(int mana,int ticks) {
        boolean surge=ticks>0, gold=surge || mana>=100;
        float time=Math.max(0,ticks-partial);
        float progress=surge?time/ExcaliburSurge.LIFE:mana/100F;
        int w=Math.max(74,Math.min(132,g.guiWidth()-2*(x(2)+size+19)));
        int x=(g.guiWidth()-w)/2,y=g.guiHeight()-61;
        int pixels=Math.round(Mth.clamp(progress,0,1)*w);
        float age=ExcaliburVisuals.beamClock()+partial-READY[2];
        float flash=!surge && gold && age>=0 && age<14?Mth.sin(age*Mth.PI/14F):0;
        float pulse=surge && time<100?.19F*(1+Mth.cos(.35F*time)):0;
        slice(x,y,w,8,0,288,608,40);
        RenderSystem.setShaderColor(1+flash+pulse,1+flash+pulse,1+.8F*flash,1);
        if(pixels>0)slice(x,y,pixels,8,0,gold?368:328,Math.max(1,608*pixels/w),40);
        if(pixels>1 && pixels<w)slice(x+pixels-7,y-2,14,12,848,290,74,60);
        if(flash>0)slice(x+Math.round(w*age/14F)-9,y-3,18,14,848,290,74,60);
        slice(x+w-5,y-2,10,12,622+(gold?128:0),288,56,64);
        RenderSystem.setShaderColor(1,1,1,1);
        int n=Mth.ceil(time*.5F);
        String label=surge?(n/10)+"."+(n%10)+"s":mana+"%";
        var font=Minecraft.getInstance().font;
        var pose=g.pose();pose.pushPose();
        pose.translate(g.guiWidth()*.5F,y-7,0);pose.scale(.82F,.82F,1);
        g.drawString(font,label,-font.width(label)/2,0,gold?0xffffe89c:0xffa4f5ff,true);
        pose.popPose();
    }
}
