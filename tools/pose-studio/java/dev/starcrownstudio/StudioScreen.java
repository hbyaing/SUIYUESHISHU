package dev.starcrownstudio;

import dev.starcrown.GripProfile;
import dev.starcrown.GripProfile.*;
import static dev.starcrown.GripProfile.Channel.*;
import java.util.ArrayDeque;
import java.util.Locale;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/** Client-side third-person pose editor. All edits are staged until Save. */
public final class StudioScreen extends Screen {
    private static final int TEXT=0xffecf2f5, DIM=0xff9aaebd, GOLD=0xffffce76, AQUA=0xff66e1ce,
            PANEL=0xff14202c, LINE=0xff314352, BG=0xff0b141e, ACTIVE=0xff204d50;
    private static final String[] STATES={"待机","行走","疾跑","拄剑","格挡"};
    private static final String[] LABELS={"左右","高度","前后","朝向","仰角","翻刃","屈肘方向"};
    private static final Channel[] KEYS=Channel.values();
    private final GripProfile project=GripProfile.current();
    private final Mannequin actor;
    private final ArrayDeque<Edit> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    private record Edit(Slot slot,Pose pose){}
    private Pose copied;
    private boolean ea,playing=true,dirty,markers=true;
    private int mode,w,h,split,top,step,drag=-1,mx,my;
    private float scale,yaw=-32,pitch=6,zoom=1,panX,panY;
    private long noticeUntil,closeUntil;
    private String notice="";
    private String saved=project.encode();
    private int anchorX,anchorY,tipX,tipY;
    public StudioScreen(LocalPlayer player) {
        super(Component.literal("动作制作台"));
        actor=new Mannequin(player);
        ea=player.getMainHandItem().is(dev.starcrown.StarcrownDoll.EA.get());
        select(ea,0);
        if(!PoseStudio.Client.warning.isEmpty()) message(PoseStudio.Client.warning);
    }
    @Override protected void init() {
        scale=Math.min(Math.min(width/484F,height/282F),Math.max(1F,Math.min(width/660F,height/374F)));
        w=(int)(width/scale);h=(int)(height/scale);
        split=w-Mth.clamp((int)(w*.34F),174,216);
        top=73;step=(h-126)/7;
    }
    @Override public void tick() {if(playing && drag<0) actor.step();}
    private void select(boolean useEa,int index) {
        ea=useEa;mode=Math.min(index,ea?2:4);
        actor.setSlot(Slot.values()[(ea?5:0)+mode]);actor.pose=project.get(actor.slot);
    }
    private void remember() {
        if(undo.size()>=96)undo.removeLast();
        undo.push(new Edit(actor.slot,actor.pose.copy()));redo.clear();closeUntil=0;
    }
    private void changed() {dirty=!project.encode().equals(saved);closeUntil=0;noticeUntil=0;}
    private void history(boolean back) {
        var from=back?undo:redo;var to=back?redo:undo;
        if(from.isEmpty())return;
        var e=from.pop();to.push(new Edit(e.slot,project.get(e.slot).copy()));
        int i=e.slot.ordinal();project.put(e.slot,e.pose);select(i>=5,i%5);changed();
    }
    private void message(String text) {notice=text;noticeUntil=Util.getMillis()+4200;}
    private void output(boolean zip) {
        try {
            if(zip) {
                var file=PoseStudio.Client.export(minecraft,project);
                message("已导出到 resourcepacks  /  "+file.getFileName());
            } else {
                PoseStudio.Client.save(minecraft,project);saved=project.encode();dirty=false;message("已保存工程，返回游戏即可查看");
            }
        } catch(Exception ex) {
            message("写入失败，请检查游戏目录和可用空间");
            com.mojang.logging.LogUtils.getLogger().error("Unable to write poses",ex);
        }
    }
    private void text(GuiGraphics g,String s,int x,int y,int color){g.drawString(font,s,x,y,color,false);}
    private void center(GuiGraphics g,String s,int x,int y,int color){text(g,s,x-font.width(s)/2,y,color);}
    private boolean over(int x,int y,int dx,int dy){return mx>=x && mx<x+dx && my>=y && my<y+dy;}
    private void button(GuiGraphics g,String name,int x,int y,int width,int color,boolean selected) {
        boolean hover=over(x,y,width,18);
        g.fill(x,y,x+width,y+18,selected?ACTIVE:hover?0xff354857:0xff223241);
        if(selected||hover)g.fill(x,y+17,x+width,y+18,selected?AQUA:color);
        center(g,name,x+width/2,y+5,selected?AQUA:color);
    }
    private void mark(GuiGraphics g,int x,int y,int color) {
        g.fill(x-4,y-4,x+5,y+5,BG);g.renderOutline(x-4,y-4,9,9,color);
        g.fill(x-1,y-1,x+2,y+2,color);
        if(over(x-7,y-7,15,15))g.renderOutline(x-6,y-6,13,13,TEXT);
    }
    private void scene(GuiGraphics g) {
        boolean low=!ea && mode==3;
        float extent=low?2.65F:ea?3.12F:mode==4?2.96F:2.55F;
        int x=split/2+9,unit=Math.round(Math.min((h-123)/extent,(split-32)*.28F)*zoom);
        int y=h-65-(low?Math.round((h-124)*.185F):0);
        g.fillGradient(8,54,split-5,h-35,0xff112334,0xff1b2e3a);
        int grid=Math.max(8,unit/4);
        for(int u=x%grid;u<split-5;u+=grid)if(u>8)g.fill(u,54,u+1,h-35,0xff203442);
        for(int v=y%grid;v<h-35;v+=grid)if(v>54)g.fill(8,v,split-5,v+1,0xff203442);
        g.fill(8,y,split-5,y+1,0xff3c5463);
        g.fill(x,54,x+1,h-35,0xff304753);
        g.enableScissor((int)(scale*8),(int)(54*scale),(int)((split-5)*scale),(int)((h-35)*scale));
        actor.projected=false;
        var turn=new Quaternionf().rotationZ(Mth.PI).rotateX(pitch*Mth.DEG_TO_RAD).rotateY(yaw*Mth.DEG_TO_RAD);
        var dispatch=minecraft.getEntityRenderDispatcher();
        var old=new Quaternionf(dispatch.cameraOrientation());
        try {
            InventoryScreen.renderEntityInInventory(g,x+Math.round(panX),y+Math.round(panY+(zoom-1)*(h-112)*.38F),
                    unit,turn,new Quaternionf().rotationX(pitch*Mth.DEG_TO_RAD),actor);
        } finally {dispatch.overrideCameraOrientation(old);g.disableScissor();}
        g.pose().pushPose();g.pose().translate(0,0,410);
        if(actor.projected && markers) {
            anchorX=Math.round(actor.hand.x/scale);anchorY=Math.round(actor.hand.y/scale);
            tipX=Mth.clamp(Math.round(actor.tip.x/scale),16,split-13);
            tipY=Mth.clamp(Math.round(actor.tip.y/scale),62,h-63);
            if(tipY<145 && tipX<53)tipX=53;
            if(tipY<83 && tipX>split-53)tipX=split-53;
            if(anchorX>12 && anchorX<split-10 && anchorY>58 && anchorY<h-59) mark(g,anchorX,anchorY,GOLD);
            mark(g,tipX,tipY,AQUA);
        }
        button(g,"正面",13,59,31,DIM,false);button(g,"侧面",13,79,31,DIM,false);button(g,"背面",13,99,31,DIM,false);
        button(g,"复位",13,119,31,DIM,false);
        button(g,playing?"暂停":"播放",split-45,59,35,TEXT,!playing);
        if(actor.limited) text(g,"已到手臂可及范围",15,h-72,GOLD);
        g.fill(8,h-55,split-5,h-35,0xf3101e29);
        text(g,"■ 剑柄",15,h-49,GOLD);text(g,"■ 剑尖",56,h-49,AQUA);
        text(g,"拖空白旋转  ·  右键平移  ·  滚轮缩放",101,h-49,DIM);
        g.pose().popPose();
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial) {
        mx=(int)(mouseX/scale);my=(int)(mouseY/scale);
        g.fill(0,0,width,height,BG);g.pose().pushPose();g.pose().scale(scale,scale,1);
        g.fill(0,0,w,27,PANEL);g.fill(10,8,13,19,GOLD);
        text(g,"动作制作台",19,9,TEXT);text(g,"/  第三人称",78,9,DIM);
        button(g,"圣剑",149,5,45,TEXT,!ea);button(g,"乖离剑 Ea",196,5,65,TEXT,ea);
        button(g,"保存并应用",w-162,5,68,TEXT,false);button(g,"导出 ZIP",w-91,5,59,GOLD,false);button(g,"×",w-28,5,20,TEXT,false);
        for(int i=0;i<(ea?3:5);i++) button(g,STATES[i],8+i*42,31,40,TEXT,mode==i);
        button(g,markers?"隐藏点":"显示点",split-91,31,42,DIM,false);
        button(g,actor.arm==HumanoidArm.RIGHT?"右手":"左手",split-46,31,41,DIM,false);
        scene(g);
        g.pose().pushPose();g.pose().translate(0,0,420);
        g.fill(split,31,w-8,h-35,PANEL);
        text(g,"姿势微调",split+9,39,TEXT);text(g,"右键单项归零",w-79,39,DIM);
        g.fill(split+8,55,w-16,56,LINE);
        int start=split+52,end=w-56;
        for(int i=0;i<KEYS.length;i++) {
            Channel c=KEYS[i];int y=top+step*i;
            float v=actor.pose.get(c);int color=i<3?GOLD:AQUA;
            boolean focus=drag==i||over(start-5,y-9,end-start+10,18);
            text(g,LABELS[i],split+9,y-4,focus?TEXT:DIM);
            int at=Math.round(Mth.lerp((v/c.limit+1)*.5F,start,end));
            int mid=(start+end)/2;
            g.fill(start,y-1,end,y+1,0xff405562);g.fill(mid,y-3,mid+1,y+3,0xff718695);
            g.fill(Math.min(at,mid),y-1,Math.max(at,mid),y+1,color);
            g.fill(at-2,y-4,at+3,y+4,focus?TEXT:color);
            String value=String.format(Locale.ROOT,i<3?"%.1f":"%.0f°",v);
            text(g,value,w-16-font.width(value),y-4,v!=0?color:TEXT);
        }
        int span=(w-22-split)/3;
        button(g,"复制",split+6,h-58,span-2,TEXT,false);button(g,"粘贴",split+6+span,h-58,span-2,copied==null?DIM:TEXT,false);
        button(g,"重置",split+6+span*2,h-58,span,TEXT,false);
        button(g,"撤销",8,h-26,36,undo.isEmpty()?DIM:TEXT,false);button(g,"重做",46,h-26,36,redo.isEmpty()?DIM:TEXT,false);
        String status=Util.getMillis()<noticeUntil?notice:dirty?"有未保存的调整    Ctrl + S 保存":"拖动彩色控制点调整持剑，双手自动跟随";
        text(g,font.plainSubstrByWidth(status,w-194),91,h-21,dirty?GOLD:DIM);
        button(g,"资源包目录",w-84,h-26,76,TEXT,false);
        g.pose().popPose();g.pose().popPose();
    }
    private void slider(int index,float x) {
        Channel key=KEYS[index]; float t=(x-split-52)/(w-split-108);
        float rounding=index<3?10:1;
        actor.pose.set(key,Math.round((2*t-1)*key.limit*rounding)/rounding);changed();
    }
    private int row() {
        int i=Math.round((my-top)/(float)step);
        return i>=0 && i<7 && Math.abs(my-top-step*i)<=9 && mx>split+3 && mx<w-8?i:-1;
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        mx=(int)(x/scale);my=(int)(y/scale);
        int i=row();
        if(i>=0) {
            if(button==1){remember();actor.pose.set(KEYS[i],0);changed();}
            else if(mx>=split+47 && mx<=w-51){remember();drag=i;slider(i,mx);}
            return true;
        }
        if(button==1 && over(8,54,split-13,h-109)) {drag=10;return true;}
        if(button!=0) return false;
        int span=(w-22-split)/3;
        if(over(149,5,45,18))select(false,mode);
        else if(over(196,5,65,18))select(true,mode);
        else if(over(w-162,5,68,18))output(false);
        else if(over(w-91,5,59,18))output(true);
        else if(over(w-28,5,20,18))onClose();
        else if(over(8,31,(ea?3:5)*42,18))select(ea,(mx-8)/42);
        else if(over(split-91,31,42,18)) markers=!markers;
        else if(over(split-46,31,41,18)) actor.arm=actor.arm.getOpposite();
        else if(over(13,59,31,78)) {
            int index=(my-59)/20;yaw=new float[]{0,-90,180,-32}[index];pitch=index==3?6:0;zoom=1;panX=panY=0;
        } else if(over(split-45,59,35,18))playing=!playing;
        else if(over(split+6,h-58,span,18)){copied=actor.pose.copy();message("已复制，可切换动作后粘贴");}
        else if(over(split+6+span,h-58,span,18)) {
            if(copied!=null) {remember();project.put(actor.slot,copied);actor.pose=project.get(actor.slot);changed();}
        } else if(over(split+6+span*2,h-58,span,18)) {
            remember();project.put(actor.slot,new Pose());actor.pose=project.get(actor.slot);changed();
        } else if(over(8,h-26,36,18))history(true);
        else if(over(46,h-26,36,18))history(false);
        else if(over(w-84,h-26,76,18))Util.getPlatform().openFile(minecraft.getResourcePackDirectory().toFile());
        else if(over(8,54,split-13,h-109)) {
            if(markers && actor.projected && over(anchorX-8,anchorY-8,17,17)) {remember();drag=7;}
            else if(markers && actor.projected && over(tipX-8,tipY-8,17,17)) {remember();drag=8;}
            else drag=9;
        }
        return true;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if(drag<0) return false;
        float u=(float)(dx/scale),v=(float)(dy/scale);
        int sign=actor.arm==HumanoidArm.RIGHT?1:-1;
        if(drag<7)slider(drag,(float)x/scale);
        else if(drag==9) {yaw-=u*.9F;pitch=Mth.clamp(pitch+v*.65F,-80F,80F);}
        else if(drag==10) {panX+=u;panY+=v;}
        else if(drag==7) {
            var offset=new Matrix4f(actor.transform).invert().transformDirection((float)dx,(float)dy,0,new Vector3f());
            actor.pose.set(LATERAL,actor.pose.get(LATERAL)-sign*offset.x);
            actor.pose.set(LIFT,actor.pose.get(LIFT)-offset.y);
            actor.pose.set(FORWARD,actor.pose.get(FORWARD)-offset.z);changed();
        } else {
            // Screen-space Jacobian. A small damping term keeps the handle usable
            // with a nearly vertical blade or an edge-on viewing angle.
            var d=actor.direction;
            var across=new Vector3f(-d.z,0,d.x);
            if(across.lengthSquared()<.001F)across.set(1,0,0);
            var a=new Vector3f(0,sign,0).cross(d);var b=across.normalize().negate().cross(d);
            actor.transform.transformDirection(a);actor.transform.transformDirection(b);
            float k=Math.max(1,a.x*a.x+a.y*a.y+b.x*b.x+b.y*b.y)*.013F;
            float aa=a.x*a.x+a.y*a.y+k,bb=b.x*b.x+b.y*b.y+k,ab=a.x*b.x+a.y*b.y;
            float ad=(float)(a.x*dx+a.y*dy),bd=(float)(b.x*dx+b.y*dy),det=aa*bb-ab*ab;
            actor.pose.set(YAW,actor.pose.get(YAW)+Mth.RAD_TO_DEG*(ad*bb-bd*ab)/det);
            actor.pose.set(PITCH,actor.pose.get(PITCH)+Mth.RAD_TO_DEG*(bd*aa-ad*ab)/det);changed();
        }
        return true;
    }
    @Override public boolean mouseReleased(double x,double y,int button){drag=-1;return true;}
    @Override public boolean mouseScrolled(double x,double y,double step) {
        mx=(int)(x/scale);my=(int)(y/scale);
        int i=row();
        if(i>=0) {
            remember();Channel key=KEYS[i];actor.pose.set(key,actor.pose.get(key)+(float)step*(i<3?.1F:1F));changed();
        } else if(mx<split)zoom=Mth.clamp(zoom+(float)step*.1F,.48F,2.6F);
        return true;
    }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        if(hasControlDown()) {
            if(key==GLFW.GLFW_KEY_S){output(false);return true;}
            if(key==GLFW.GLFW_KEY_Z){history(!hasShiftDown());return true;}
            if(key==GLFW.GLFW_KEY_Y){history(false);return true;}
        }
        if(key==GLFW.GLFW_KEY_SPACE) {playing=!playing;return true;}
        return super.keyPressed(key,scan,mods);
    }
    @Override public void onClose() {
        if(dirty && Util.getMillis()>closeUntil){message("有未保存的调整，再按一次 Esc 放弃");closeUntil=Util.getMillis()+3000;return;}
        super.onClose();
    }
    @Override public boolean isPauseScreen(){return false;}
}
