package dev.starcrownstudio;

import dev.starcrownstudio.MotionBook.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/** One visible task at a time. All button, point and socket hit tests use logical GUI coordinates. */
public final class MotionScreen extends Screen {
    private static final int INK=0xff101925,PANE=0xff182636,LINE=0xff364d62,BTN=0xff273c50,
            WHITE=0xfff4f8fa,MUTED=0xffb4c9d9,MINT=0xff6de7c6,GOLD=0xffffcb71,RED=0xffffad98,ON=0xff185951;
    private static final int[][] GROUPS={{16,17,18},{6,5,4,19},{12,11,10,20},{3,2,1,0},{9,8,7,21},{15,14,13,22}};
    private static final String[] PARTS={"剑","右手臂","左手臂","头和身体","右腿","左腿"};
    private enum Panel { NONE,ACTIONS,PARTS,MARKS,MORE,HELP,CLOSE,GRAPH,ADD,BASE,NUDGE,RESET,EXPORTED }
    private record Hit(String id,int x,int y,int width,int height,Runnable run){
        boolean inside(float a,float b){return a>=x&&a<x+width&&b>=y&&b<y+height;}
    }
    private record Change(String json,String key,boolean hands,int card,int frame,boolean whole,int group,int part){}
    private final ArrayDeque<Change> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    private final ArrayList<Hit> hits=new ArrayList<>();
    private final MotionStage stage;
    private MotionBook book;
    private String saved;
    private Action slot,action;
    private Take take;
    private Node node;
    private MotionTrack track;
    private MotionRig rig;
    private Panel panel=Panel.NONE;
    private int w,h,split,top,bottom,mx,my,frame,card,part=16,group,wire=-1,addFrom=-1;
    private int drag=-1,snap,playAt;
    private float[][] preview;
    private int playTick;
    private float scale,pressX,pressY;
    private Vector3f dragPoint;
    private Change before;
    private String dragSnapshot;
    private boolean hands,whole,playing,sequence,dirty,moved,hide,waitingOld;
    private boolean angles,angleDots;
    private long start,until;
    private String note="";
    private boolean pendingPlain;
    private Path exported;
    private final int[] dotX=new int[23],dotY=new int[23];
    private final int[] socketX=new int[3],socketY=new int[3];
    private final int[] cardX=new int[12],cardY=new int[12];
    private int cardW,cardH;
    public MotionScreen(LocalPlayer player){
        super(Component.literal("动作制作台"));stage=new MotionStage(player);
        book=MotionBook.read(MotionBook.project());saved=book.encode();
        if(Files.isRegularFile(MotionBook.draft()))try{
            var recovery=MotionBook.parse(Files.readString(MotionBook.draft()));
            book=recovery;dirty=!saved.equals(book.encode());if(dirty)notice("已找回上次没保存的动作");
        }catch(Exception ex){notice("草稿打不开，已载入上次保存的动作");}
        choose(MotionBook.action("ready"),false);
        if(!MotionBook.problem.isEmpty())notice(MotionBook.problem);
    }
    @Override protected void init(){
        scale=Math.min(Math.min(width/452F,height/270F),Math.max(1F,Math.min(width/552F,height/314F)));
        w=Math.round(width/scale);h=Math.round(height/scale);split=w-Mth.clamp(w*30/100,149,187);top=35;bottom=h-55;
        if(drag!=-1||wire>=0)cancelDrag();hits.clear();
    }
    private String path(){return slot.path(hands);}
    private void sync(){
        take=book.takes.getOrDefault(path(),MotionTrack.fresh(slot,hands));
        card=Mth.clamp(card,0,take.size()-1);node=take.node(card);track=new MotionTrack(slot,hands,take);
        action=track.step(card).action();frame=Mth.clamp(frame,0,action.length);
    }
    private void choose(Action a,boolean first){
        stop();slot=a;hands=first;card=0;frame=0;group=0;part=16;hide=false;stage.home();panel=Panel.NONE;sync();
        frame=Math.min(action.length,a.focus());whole=action.loop||a.key.equals("rest");
    }
    private void view(boolean first){
        if(first==hands)return;
        if(first&&slot.key.equals("sprint_fast")){
            choose(MotionBook.action("sprint"),true);notice("两段跑步共用第一人称动作");return;
        }
        int old=frame,oldCard=card;choose(slot,first);
        if(oldCard<take.size()){card=oldCard;frame=old;sync();if(card>0)whole=false;}
        notice(first?"看双手，只改第一人称":"看全身，只改第三人称");
    }
    private void selectCard(int id){
        stop();card=id;frame=0;sync();whole=card==0&&(action.loop||slot.key.equals("rest"));
        frame=card==0?action.focus():node.source.isEmpty()?action.length:Math.max(8,action.focus());panel=Panel.NONE;stage.home();
        if(card>0)notice(!take.linked(card)?"这段还没连上，可在动作连线里接好":node.source.isEmpty()?"拖圆点做结束姿势":"可以继续改这段动作");
    }
    private Change state(){return new Change(book.encode(),slot.key,hands,card,frame,whole,group,part);}
    private void restore(Change s){
        stop();book=MotionBook.parse(s.json);slot=MotionBook.action(s.key);hands=s.hands;card=s.card;frame=s.frame;
        group=s.group;part=s.part;whole=s.whole;panel=Panel.NONE;sync();
    }
    private void remember(Change past){
        if(past.json.equals(book.encode()))return;
        if(undo.size()>=72)undo.removeLast();undo.push(past);redo.clear();draft();
    }
    private void draft(){
        String data=book.encode();dirty=!saved.equals(data);
        try{if(dirty)MotionBook.write(MotionBook.draft(),data,false);else Files.deleteIfExists(MotionBook.draft());}
        catch(Exception ex){error("草稿没写入，请点保存",ex);}
    }
    private void history(boolean back){
        var from=back?undo:redo;var to=back?redo:undo;
        if(from.isEmpty()){notice(back?"已经回到最开始了":"没有可重做的步骤");return;}
        boolean graph=panel==Panel.GRAPH;to.push(state());restore(from.pop());draft();if(graph)panel=Panel.GRAPH;
        notice(back?"撤销了一步":"重做了一步");
    }
    private void edit(Runnable change){
        stop();Change past=state();book.takes.put(path(),take);change.run();sync();remember(past);
    }
    private void error(String msg,Exception ex){notice(msg);com.mojang.logging.LogUtils.getLogger().warn(msg,ex);}
    private void notice(String msg){note=msg;until=Util.getMillis()+3100;}
    private boolean save(){
        stop();try{
            if(!book.takes.containsKey(path())&&take.vanilla&&!dirty&&book.takes.isEmpty()&&undo.isEmpty())edit(()->{});
            book.save();saved=book.encode();dirty=false;panel=Panel.NONE;notice("已保存，点右上角的返回就能试");return true;
        }catch(Exception ex){error("保存失败，改动还在，请重试",ex);return false;}
    }
    private void export(){
        if(!save())return;
        if(book.takes.isEmpty()){notice("先拖动一个圆点再导出");return;}
        try{exported=book.export(minecraft);panel=Panel.EXPORTED;}catch(Exception ex){error("导出失败，请重试",ex);}
    }
    private void leave(boolean discard){
        if(discard)try{Files.deleteIfExists(MotionBook.draft());}catch(Exception ex){error("草稿还在，请重试",ex);return;}
        if(waitingOld)minecraft.setScreen(new StudioScreen(minecraft.player));else super.onClose();
    }
    private void requestClose(boolean old){stop();waitingOld=old;if(dirty)panel=Panel.CLOSE;else leave(false);}
    @Override public void onClose(){if(drag!=-1||wire>=0){cancelDrag();return;}if(panel!=Panel.NONE)back();else if(angles)toggleAngles();else requestClose(false);}
    private void back(){panel=panel==Panel.ADD?Panel.GRAPH:Panel.NONE;wire=-1;waitingOld=false;}
    private void show(Panel p){stop();panel=p;wire=-1;until=0;}
    @Override public boolean isPauseScreen(){return true;}
    private void stop(){playing=sequence=false;preview=null;}
    private void play(boolean chain){
        if(playing){stop();return;}
        if(chain&&take.size()>1&&take.next<0){selectCard(0);notice("还没连线，只播放动作 1");}
        panel=Panel.NONE;sequence=chain&&take.next!=-1;
        if(sequence){card=0;sync();preview=track.bake();playTick=0;}
        playing=true;start=Util.getMillis();playAt=0;frame=0;
    }
    private void advance(){
        if(!playing)return;
        long elapsed=Util.getMillis()-start;
        int t=(int)(elapsed/25);
        if(!hands && !sequence && (action.key.equals("sprint") || action.key.equals("sprint_fast"))) {
            float rate=dev.starcrown.StudioClips.sprintCyclesPerSecond(action.key.equals("sprint_fast"));
            t=(int)(elapsed*.001*rate*action.length);
        }
        if(sequence){
            playTick=Math.min(t,preview.length-1);t=track.timeline(playTick);
            int pos=0,id=0;
            while(t-pos>=track.step(id).action().length&&take.node(id).next>=0){pos+=track.step(id).action().length;id=take.node(id).next;}
            if(id!=card){card=id;sync();whole=card==0&&action.loop;}
            frame=Math.min(t-pos,action.length);
            if(playTick==preview.length-1){if(slot.loop){card=0;frame=0;sync();whole=true;}stop();}
        }else if(action.loop)frame=(playAt+t)%action.length;
        else{frame=Math.min(action.length,playAt+t);if(frame==action.length)stop();}
    }
    private void seek(int f){stop();frame=Mth.clamp(f,0,action.length);panel=Panel.NONE;}
    private void seekX(float x){seek(Math.round((x-20)/(w-40F)*action.length));}
    private int at(int f){return 20+Math.round((w-40F)*f/action.length);}
    private String moment(){
        if(card>0&&frame==0&&take.parent(card)>=0)return "接上一个姿势";
        Mark m=action.marks[0];for(Mark next:action.marks)if(next.frame<=frame)m=next;
        return m.name.replace("静立满 160 刻","开始拄剑").replace("完美格挡窗结束","格挡结束");
    }
    private void step(int dir){
        int target=dir>0?action.length:0;
        for(var m:action.marks)if(dir>0&&m.frame>frame)target=Math.min(target,m.frame);else if(dir<0&&m.frame<frame)target=Math.max(target,m.frame);
        seek(target);
    }
    private void standingBase(boolean plain){
        choose(MotionBook.action("ready"),false);
        if(book.takes.containsKey(path())&&(!node.curves.isEmpty()||node.right!=null||node.left!=null)){
            pendingPlain=plain;show(Panel.BASE);return;
        }
        if(take.vanilla!=plain||!book.takes.containsKey(path()))base(plain);
    }
    private void base(boolean plain){
        edit(()->{take.vanilla=plain;take.curves.clear();take.right=take.left=null;take.loosePair=null;take.lowGrip=false;});
        selectCard(0);notice(plain?"已换成原版站立，拖圆点开始改":"已换成双手站立");
    }
    private void createCard(String source){
        if(take.size()>=12){panel=Panel.GRAPH;notice("这套已有 12 段，请先移除一段");return;}
        int from=addFrom<0?card:addFrom;var prev=track.step(from);
        var original=source.isEmpty()?null:book.takes.get(MotionBook.action(source).path(hands));
        Node added=original==null?new Node():MotionBook.JSON.fromJson(MotionBook.JSON.toJson(original,Node.class),Node.class);
        added.next=-1;
        added.source=source;added.start=track.rig(from,prev.action().length).anchor();
        if(source.isEmpty()){added.right=prev.node().socket(6,slot);added.left=prev.node().socket(12,slot);added.loosePair=prev.node().loosePair;added.lowGrip=prev.node().lowGrip;}
        int id=take.size();edit(()->{
            take.extra.add(added);
            if(addFrom>=0){added.next=take.node(from).next;take.node(from).next=id;}
        });
        if(addFrom<0){panel=Panel.GRAPH;notice("从右边圆点拖到新卡左边的圆点");}else selectCard(id);
    }
    private void connect(int from,int to){
        if(!take.allowed(from,to)){notice("请连到后面的另一张卡片");return;}
        edit(()->{
            int old=take.parent(to);int replaced=take.node(from).next;
            if(replaced>=0&&replaced!=to)take.node(replaced).start=track.rig(from,track.step(from).action().length).anchor();
            if(old>=0)take.node(old).next=-1;
            take.node(from).next=to;
        });notice("已连接，点整套播放看看");
    }
    private void unlink(int from){
        int id=take.node(from).next;if(id<0)return;
        float[] last=track.rig(from,track.step(from).action().length).anchor();
        edit(()->{take.node(id).start=last;take.node(from).next=-1;});notice("线已断开，动作还在");
    }
    private void removeCard(){
        if(card==0)return;
        int id=card,prev=take.parent(id);edit(()->{
            if(prev!=-1)take.node(prev).next=take.node(id).next;
            take.extra.remove(id-1);for(int i=0;i<take.size();i++){var n=take.node(i);if(n.next>id)n.next--;}
            card=prev<0?0:prev>id?prev-1:prev;
        });selectCard(card);panel=Panel.GRAPH;notice("已移除，可点撤销找回");
    }
    private boolean palm(){return part==6||part==12;}
    private String label(int i){String s=MotionRig.LABELS[i];return mirror(s);}
    private String mirror(String s){return stage.left?s.replace("右","#").replace("左","右").replace("#","左"):s;}
    private void setSocket(int hand,int socket){
        int prior=node.socket(hand,slot);if(prior==socket)return;
        int other=Node.other(hand);
        if(socket!=0&&node.socket(other,slot)==socket){notice("这个点已有一只手，请选另一个");return;}
        var start=rig.handle(hand);node.bind(hand,socket);node.curves.remove(hand);
        node.loosePair=socket==0&&node.socket(other,slot)==0&&!slot.ea()?rig.paired():null;
        if(socket!=0&&node.socket(other,slot)!=0&&!hands&&node.vanilla){
            // Move both palms in front of the body when adding a second hand to the
            // relaxed vanilla stance. The user can continue from here in any direction.
            var pivot=rig.pivot();var target=new Vector3f(pivot);
            if(target.z>-3.4F||Math.abs(target.x)>3.6F){
                target.x=Mth.clamp(target.x,-.7F,.7F);target.y=Mth.clamp(target.y,4.9F,5.95F);target.z=-3.86F;
                node.change(16,frame,action,true,target.sub(pivot));
            }
        }
        if(socket==0){
            var loose=new MotionRig(action,hands,frame,node);
            // If the old grip was at its reach limit, removing the constraint must
            // not throw the free prop out to an earlier, unreachable drag target.
            if(node.socket(other,slot)==0){
                var shift=rig.pivot().sub(loose.pivot());
                if(shift.lengthSquared()>.000001F)node.change(MotionRig.PROP,frame,action,true,shift);
            }
            node.change(hand,frame,action,true,start.sub(loose.handle(hand)));
        }
    }
    private void bind(int socket){
        if(!palm()||node.socket(part,slot)==socket)return;
        if(socket!=0&&node.socket(Node.other(part),slot)==socket){notice("这个点已经有手了");return;}
        edit(()->setSocket(part,socket));notice(socket==0?label(part)+"已松开，可自由拖动":label(part)+"已吸住剑柄");
    }
    private void adjust(Vector3f by){
        if(palm()&&node.socket(part,slot)!=0)setSocket(part,0);
        node.change(part,frame,action,whole,by);
    }
    private void nudge(float x,float y,float z){
        if(card>0&&frame==0&&take.parent(card)>=0){panel=Panel.NONE;notice("开头跟随上一段，请先选中间或结尾");return;}
        edit(()->adjust(new Vector3f(x,y,z).mul(.36F)));panel=Panel.NONE;
    }
    private void clearFrame(){
        edit(()->{node.clearKey(frame,action);if(take.size()==1&&node.curves.isEmpty()&&node.right==null&&node.left==null&&!node.vanilla)book.takes.remove(path());});
        panel=Panel.NONE;notice("当前时间点已还原");
    }
    private void reset(){edit(()->{book.takes.remove(path());card=0;});selectCard(0);notice("这套动作已还原，可以撤销");}
    private static void rect(GuiGraphics g,int x,int y,int width,int height,int c){if(width>0&&height>0)g.fill(x,y,x+width,y+height,c);}
    private static void box(GuiGraphics g,int x,int y,int width,int height,int c){
        rect(g,x+2,y,width-4,height,c);rect(g,x,y+2,2,height-4,c);rect(g,x+width-2,y+2,2,height-4,c);
        rect(g,x+1,y+1,1,height-2,c);rect(g,x+width-2,y+1,1,height-2,c);
    }
    private void text(GuiGraphics g,String s,int x,int y,int c){g.drawString(font,s,x,y,c,false);}
    private void mid(GuiGraphics g,String s,int x,int y,int c){text(g,s,x-font.width(s)/2,y-4,c);}
    private void line(GuiGraphics g,int x,int y,int xx,int yy,int color){
        int n=Math.max(1,Math.max(Math.abs(x-xx),Math.abs(y-yy)));
        for(int i=0;i<=n;i++)rect(g,x+(xx-x)*i/n,y+(yy-y)*i/n,1,1,color);
    }
    private void disc(GuiGraphics g,int x,int y,int r,int color){
        for(int i=-r;i<=r;i++){int run=(int)Math.sqrt(r*r-i*i);rect(g,x-run,y+i,2*run+1,1,color);}
    }
    private void point(GuiGraphics g,int x,int y,int color,boolean active){
        disc(g,x,y,active?7:6,INK);disc(g,x,y,active?6:5,color);disc(g,x,y,3,INK);disc(g,x,y,1,WHITE);
    }
    private boolean over(int x,int y,int a,int b){return mx>=x&&mx<x+a&&my>=y&&my<y+b;}
    private void hit(String id,int x,int y,int width,int height,Runnable r){hits.add(new Hit(id,x,y,width,height,r));}
    private void button(GuiGraphics g,String id,String s,int x,int y,int width,int height,int tint,Runnable run){
        boolean hot=over(x,y,width,height);boolean bright=tint==MINT||tint==GOLD;
        box(g,x,y,width,height,hot?(bright?WHITE:0xff47708a):tint);
        mid(g,s,x+width/2,y+height/2,bright?INK:tint==ON?MINT:WHITE);
        hit(id,x,y,width,height,run);
    }
    private void btn(GuiGraphics g,String id,String s,int x,int y,int width,int height,Runnable run){button(g,id,s,x,y,width,height,BTN,run);}
    private void header(GuiGraphics g){
        rect(g,0,0,w,top-3,PANE);rect(g,9,10,3,12,GOLD);text(g,"动作制作台",18,12,WHITE);
        button(g,"third","看全身",83,5,55,22,!hands?ON:BTN,()->view(false));
        button(g,"first","看双手",141,5,55,22,hands?ON:BTN,()->view(true));
        button(g,"angles",angles?"返回编辑":"看角度",199,5,51,22,angles?ON:BTN,this::toggleAngles);
        btn(g,"undo","撤销",w-198,5,44,22,()->history(true));btn(g,"more","更多",w-151,5,43,22,()->show(Panel.MORE));
        button(g,"save","保存",w-105,5,52,22,MINT,this::save);btn(g,"close","返回",w-50,5,42,22,this::onClose);
        if(dirty)disc(g,w-99,10,2,0xff1b645e);
    }
    private boolean hideDots(){return angles?!angleDots:hide;}
    private void toggleAngles(){
        angles=!angles;angleDots=false;until=0;
    }
    private PoseAngles readings(){
        return new PoseAngles(rig,part,stage.left,hands&&!stage.side,stage.yaw,stage.pitch);
    }
    private String viewName(){return hands?(stage.side?"双手侧视":"第一人称"):"第三人称";}
    private String gripName(int hand){int id=node.socket(hand,slot);return id==0?"松开":"握点"+id;}
    private String shotText(){
        var a=readings();
        var text=new StringBuilder("动作制作台 2.0.3  ").append(viewName()).append("  ").append(action.label)
                .append("  第").append(card+1).append("段  第").append(frame).append("帧 / ").append(action.length)
                .append(stage.left?"  左手预览":"  右手预览")
                .append("\n镜头左右 ").append(PoseAngles.angle(a.viewYaw)).append("  镜头俯仰 ").append(PoseAngles.angle(a.viewPitch))
                .append("  缩放 ").append(Math.round(stage.zoom*100F)).append('%')
                .append("\n剑尖左右 ").append(a.heading()).append("  抬高 ").append(PoseAngles.angle(a.lift)).append("  剑面翻转 ").append(PoseAngles.angle(a.roll))
                .append("\n右肘弯曲 ").append(PoseAngles.angle(a.rightElbow)).append("  左肘弯曲 ").append(PoseAngles.angle(a.leftElbow))
                .append("  右手").append(gripName(stage.left?12:6)).append("  左手").append(gripName(stage.left?6:12));
        if(a.bone<16)text.append('\n').append(label(part)).append("  局部 X ").append(PoseAngles.angle(a.joint.x))
                .append("  Y ").append(PoseAngles.angle(a.joint.y)).append("  Z ").append(PoseAngles.angle(a.joint.z));
        // Copy only this evaluated frame. No player, server, file path or other clips.
        var data=new LinkedHashMap<String,Object>();
        data.put("view",path());data.put("action",action.key);data.put("card",card+1);data.put("frame",frame);
        if(sequence)data.put("playTick",playTick);
        data.put("left",stage.left);data.put("side",stage.side);data.put("handle",part);
        data.put("camera",new float[]{a.viewYaw,a.viewPitch,stage.zoom,stage.panX,stage.panY});
        data.put("stage",new float[]{w,h,split,top,bottom,scale});
        data.put("grips",new int[]{node.socket(6,slot),node.socket(12,slot)});data.put("pose",rig.sample);
        return text.append('\n').append(MotionBook.JSON.toJson(data)).toString();
    }
    private void copyShot(){
        try{minecraft.keyboardHandler.setClipboard(shotText());notice("参数已复制，可以和截图一起发");}
        catch(RuntimeException e){error("复制失败，直接截右边的数字也可以",e);}
    }
    private void angleRow(GuiGraphics g,int x,int y,int width,String name,String value,int color){
        text(g,name,x,y,MUTED);text(g,value,x+width-font.width(value),y,color);
    }
    private void anglePanel(GuiGraphics g){
        var a=readings();int x=split+9,bw=w-x-11;int line=Math.min(23,(bottom-top-58)/9);
        int y=top+8;box(g,split,top,w-split-3,bottom-top,PANE);
        String name=action.label+"  ·  "+(card+1)+"段  "+frame+"/"+action.length+"帧";
        if(font.width(name)>bw)name=slot.label+"  "+(card+1)+"段  "+frame+"帧";
        mid(g,name,x+bw/2,y+4,WHITE);y+=15;rect(g,x,y-3,bw,1,LINE);
        angleRow(g,x,y,bw,"镜头左右",PoseAngles.angle(a.viewYaw),MINT);y+=line;
        angleRow(g,x,y,bw,"镜头俯仰",PoseAngles.angle(a.viewPitch),MINT);y+=line;
        angleRow(g,x,y,bw,viewName(),Math.round(stage.zoom*100F)+"%",MINT);y+=line+3;
        angleRow(g,x,y,bw,"剑尖左右",a.heading(),GOLD);y+=line;
        angleRow(g,x,y,bw,"剑尖抬高",PoseAngles.angle(a.lift),GOLD);y+=line;
        angleRow(g,x,y,bw,"剑面翻转",PoseAngles.angle(a.roll),GOLD);y+=line+3;
        if(a.bone==16){
            angleRow(g,x,y,bw,"右肘弯曲",PoseAngles.angle(a.rightElbow),WHITE);y+=line;
            angleRow(g,x,y,bw,"左肘弯曲",PoseAngles.angle(a.leftElbow),WHITE);y+=line;
            angleRow(g,x,y,bw,"右手"+gripName(stage.left?12:6),"左手"+gripName(stage.left?6:12),MUTED);
        }else{
            angleRow(g,x,y,bw,label(part)+"  X",PoseAngles.angle(a.joint.x),WHITE);y+=line;
            angleRow(g,x,y,bw,label(part)+"  Y",PoseAngles.angle(a.joint.y),WHITE);y+=line;
            angleRow(g,x,y,bw,label(part)+"  Z",PoseAngles.angle(a.joint.z),WHITE);
        }
        button(g,"copyShot","复制参数",x-2,bottom-28,bw+4,22,MINT,this::copyShot);
    }
    private void controls(GuiGraphics g){
        if(angles){anglePanel(g);return;}
        int sx=split+6,bw=w-sx-8,ah=bottom-top-10,gh=Math.min(26,(ah-22)/6),gap=Math.max(3,(ah-6*gh-14)/6),y=top+5;
        box(g,split,top,w-split-3,bottom-top,PANE);
        String label=!hands&&action.key.equals("sprint")?"A 稳步跑":action.label;
        String name=card==0?label:"动作 "+(card+1)+"  "+label;
        button(g,"actions","选动作  ·  "+(card==0?name:slot.label),sx,y,bw,gh,GOLD,()->show(Panel.ACTIONS));y+=gh+gap;
        btn(g,"parts","选部位  ·  "+mirror(PARTS[group]),sx,y,bw,gh,()->show(Panel.PARTS));y+=gh+gap;
        int count=GROUPS[group].length;int span=(bw+2)/count;
        for(int i=0;i<count;i++){
            int k=GROUPS[group][i];String title=label(k);
            if(group!=0)title=title.replace("左","").replace("右","");
            button(g,"part"+k,title,sx+span*i,y,i==count-1?bw-span*i:span-2,gh,k==part?ON:BTN,()->{stop();part=k;hide=false;});
        }
        y+=gh+gap;
        if(palm()){
            int bound=node.socket(part,slot);int unit=(bw+3)/3;
            for(int i=0;i<3;i++){
                int n=i;String s=i==0?(bound==0?"已松开":"松开"):i==1?"握点 1":"握点 2";
                boolean busy=i!=0&&node.socket(Node.other(part),slot)==i;
                button(g,"socket"+i,busy?"已占用":s,sx+unit*i,y,i==2?bw-unit*2:unit-3,gh,i==bound?ON:busy?INK:BTN,()->bind(n));
            }
        }else if(group==0){
            int half=(bw-3)/2;
            btn(g,"rightPalm",mirror("调右手"),sx,y,half,gh,()->pickGroup(1));btn(g,"leftPalm",mirror("调左手"),sx+half+3,y,bw-half-3,gh,()->pickGroup(2));
        }else btn(g,"fine","微调"+label(part),sx,y,bw,gh,()->show(Panel.NUDGE));
        y+=gh+gap;
        int half=(bw-3)/2;
        button(g,"whole","整段都改",sx,y,half,gh,whole?ON:BTN,()->whole=true);
        button(g,"here","只改这里",sx+half+3,y,bw-half-3,gh,whole?BTN:ON,()->whole=false);
        y+=gh+gap;
        button(g,"graph",take.size()==1?"+  接下个动作":"动作连线   ("+take.size()+" 段)",sx,y,bw,gh,0xff344b67,()->show(Panel.GRAPH));
        mid(g,card>0?name:(hands?"第一人称":"第三人称")+"  ·  动作 1",sx+bw/2,(y+gh+bottom)/2,MUTED);
    }
    private void pickGroup(int id){stop();group=id;part=GROUPS[group][0];panel=Panel.NONE;hide=false;until=0;}
    private void timeline(GuiGraphics g){
        int y=h-39;box(g,4,h-52,w-8,49,PANE);rect(g,20,y-1,w-40,3,LINE);rect(g,20,y-1,at(frame)-20,3,MINT);
        for(var mark:action.marks)disc(g,at(mark.frame),y,2,MUTED);
        for(var c:node.curves.values())for(int f:c.keys.keySet())rect(g,at(f)-1,y-4,3,9,GOLD);
        disc(g,at(frame),y,5,INK);disc(g,at(frame),y,4,MINT);
        y=h-28;
        button(g,"play",playing?"暂停":take.next==-1?"播放看看":"整套播放",10,y,72,21,MINT,()->play(true));
        btn(g,"previous","上一步",86,y,51,21,()->step(-1));
        btn(g,"marks",moment(),140,y,113,21,()->show(Panel.MARKS));
        btn(g,"next","下一步",256,y,51,21,()->step(1));
        if(take.size()>1)btn(g,"single","只播这段",312,y,60,21,()->play(false));
        else if(w>492)text(g,dirty?"已记住，点保存就能用":"拖动上面的线看动作",319,y+7,dirty?GOLD:MUTED);
        btn(g,"help","怎么用",w-66,y,55,21,()->show(Panel.HELP));
    }
    private String guide(){
        if(playing&&(!angles||Util.getMillis()>=until))return "正在播放动作 "+(card+1);
        if(Util.getMillis()<until&&drag<0)return note;
        if(angles&&drag<0)return "可以直接截图，也可以复制参数";
        if(hideDots())return "点显示圆点，继续修改";
        if(drag>=0&&drag<23&&rig.limited&&snap==0&&(part==16||part==17||palm()))return "手够不到了，往身体这边拖一点";
        if(card>0&&frame==0&&take.parent(card)>=0)return "这里接着上一段，点下一步再拖";
        if(palm())return snap>0?"松开就能吸住握点 "+snap:node.socket(part,slot)>0?
            label(part)+"已握住剑，点松开可以放手":"把手拖到握点，也可以点右边的握点";
        if(part==18)return "左右拖动剑面，看看它怎么转";
        if(group==0)return "按住彩色圆点，拖动剑柄或剑尖";
        return "按住圆点，拖动"+label(part);
    }
    private void handles(GuiGraphics g){
        Arrays.fill(dotX,-200);Arrays.fill(dotY,-200);
        if(playing||hideDots())return;
        int minX=18,maxX=split-17,minY=top+13,maxY=bottom-14;
        if(palm()){
            for(int i=1;i<=2;i++){
                var p=stage.project(rig.socket(i));int x=Mth.clamp(Math.round(p.x),minX,maxX),y=Mth.clamp(Math.round(p.y),minY,maxY);
                socketX[i]=x;socketY[i]=y;
                int color=node.socket(Node.other(part),slot)==i?MUTED:snap==i?WHITE:GOLD;
                disc(g,x,y,4,INK);disc(g,x,y,3,color);int tx=Mth.clamp(x+(i==1?27:-27),minX+9,maxX-9);int ty=Mth.clamp(y+(i==1?-18:14),minY,maxY);
                line(g,x,y,tx,ty,color);box(g,tx-10,ty-7,21,15,INK);mid(g,"点"+i,tx,ty,color);
            }
        }
        int[] list=group==0&&part!=18?new int[]{16,17}:new int[]{part};
        for(int n=0;n<list.length;n++){
            int i=list[n];var projected=stage.project(rig.handle(i));int px=Math.round(projected.x),py=Math.round(projected.y);
            int x=Mth.clamp(px,minX,maxX),y=Mth.clamp(py,minY,maxY);
            if(y<top+31&&hands&&!stage.side&&x>split/2-118&&x<split/2+118)y=top+33;
            if(y<top+29&&x>split-77)y=top+33;
            if(y<top+78&&x<64)x=65;
            if(y>bottom-26&&(!hands||stage.side)&&Math.abs(x-split/2)<112)y=bottom-31;
            if(n==1&&Math.abs(dotX[16]-x)<24&&Math.abs(dotY[16]-y)<20)y+=y>(minY+maxY)/2?-23:23;
            dotX[i]=x;dotY[i]=y;int color=i==16?GOLD:MINT;
            if(px!=x||py!=y)line(g,x,y,Mth.clamp(px,6,split-6),Mth.clamp(py,top+2,bottom-2),color);
            boolean active=i==part||over(x-10,y-10,20,20);
            String name=label(i);int tw=font.width(name)+10;
            boolean right=(i==16||palm())?x<maxX-tw-13:x<minX+tw+16;
            int tx=right?x+13:x-13-tw;
            int ty=palm()?Mth.clamp(y+30,minY,maxY):y;
            line(g,x,y,right?tx:tx+tw,ty,color);box(g,tx,ty-7,tw,15,INK);mid(g,name,tx+tw/2,ty,color);
            point(g,x,y,color,active);
            hit("dot"+i,x-10,y-10,21,21,()->begin(i));hit("label"+i,tx,ty-7,tw,15,()->begin(i));
        }
    }
    private void drawStage(GuiGraphics g){
        int sw=split-6;
        g.fillGradient(4,top,split-3,bottom,0xff1e3043,0xff263d51);
        for(int x=split/2%24;x<sw;x+=24)if(x>4)rect(g,x,top,1,bottom-top,0x102badcd);
        for(int y=top+22;y<bottom;y+=24)rect(g,5,y,sw-2,1,0x102badcd);
        if(!hands){var foot=stage.project(new Vector3f(0,24,0));if(foot.y>top&&foot.y<bottom)rect(g,6,(int)foot.y,sw-4,1,0x605f899c);}
        stage.draw(g,rig,slot,hands,w,h,scale,5,top,split-3,bottom);
        if(!playing){
            btn(g,"home",hands?"看双手":"转正",10,top+5,43,19,()->{stage.home();stage.yaw=0;stage.pitch=0;});
            btn(g,"side","侧面",10,top+27,43,19,()->{stage.home();stage.side=true;stage.yaw=-80;});
            btn(g,"center","复位",10,top+49,43,19,stage::home);
            btn(g,"dots",hideDots()?"显示圆点":"隐藏圆点",split-67,top+5,58,19,()->{if(angles)angleDots=!angleDots;else hide=!hide;});
        }
        var hint=guide();int cw=font.width(hint)+18;
        int y=hands&&!stage.side?top+15:bottom-13;
        box(g,(split-cw)/2,y-8,cw,17,0xe30d1b29);mid(g,hint,split/2,y,drag>=0||Util.getMillis()<until?GOLD:WHITE);
        handles(g);
    }
    private int modal(GuiGraphics g,String title,int width,int height){
        int x=(w-width)/2,y=(h-height)/2;
        box(g,x-1,y-1,width+2,height+2,LINE);box(g,x,y,width,height,PANE);
        text(g,title,x+14,y+13,WHITE);btn(g,"back","返回",x+width-56,y+6,49,20,this::back);
        return y+33;
    }
    private void actionList(GuiGraphics g,boolean add){
        int width=Math.min(w-18,478),x=(w-width)/2+10,span=(width-17)/4;
        int row=Math.min(32,(h-56)/7);int y=modal(g,add?"下一段要怎么做？":"选择要改的动作",width,row*7+41);
        if(add){
            button(g,"blank","从上一个姿势开始，自己做",x,y,width-20,row-3,MINT,()->createCard(""));
        }else{
            button(g,"plain","原版站立",x,y,2*span-3,row-3,MINT,()->standingBase(true));
            btn(g,"two","双手站立",x+span*2,y,2*span-3,row-3,()->standingBase(false));
        }
        y+=row;int i=0;
        for(Action a:MotionBook.library().actions){
            if(add&&slot.ea()!=a.ea())continue;
            if(hands&&a.key.equals("sprint_fast"))continue;
            String name=!hands&&a.key.equals("sprint")?"A 稳步跑":a.label;
            if(add&&book.takes.containsKey(a.path(hands)))name="我的"+name;
            if(!add&&a.key.equals("ready"))name=book.takes.containsKey(a.path(hands))?"我的站立":"站立";
            int tint=a==slot&&!add?ON:BTN;
            button(g,"act-"+a.key,name,x+(i%4)*span,y+(i/4)*row,span-3,row-3,tint,()->{if(add)createCard(a.key);else choose(a,hands);});i++;
        }
    }
    private void graph(GuiGraphics g){
        int width=Math.min(w-12,600),height=Math.min(h-10,340),x=(w-width)/2,y=(h-height)/2;
        modal(g,"动作连线",width,height);
        String tip=wire!=-1?"把线拉到下一张卡的左边，松开鼠标":Util.getMillis()<until?note:take.size()==1?"点右边的 + 做动作 2，就会自动连好":"点卡片改动作。拖右边的圆点到下一张卡的左圆点。";
        text(g,tip,x+14,y+36,wire!=-1||Util.getMillis()<until?GOLD:MUTED);
        int rows=(take.size()+3)/4,cols=take.size()<=2?2:take.size()<=3?3:4;
        boolean wide=take.size()<=2;
        int stepX=(width-16)/cols,stepY=(height-124)/Math.max(1,rows);
        cardW=wide?Math.min(153,stepX-62):stepX-34;cardH=Math.min(wide?68:50,stepY-11);
        for(int i=0;i<take.size();i++){
            int row=i/cols,col=i%cols;if((row&1)==1)col=cols-1-col;
            cardX[i]=x+8+(stepX-cardW)/2+stepX*col;cardY[i]=y+52+stepY*row+(stepY-cardH)/2;
        }
        for(int i=0;i<take.size();i++){
            int j=take.node(i).next;if(j==-1)continue;
            int a=cardX[i]+cardW,b=cardY[i]+cardH/2,c=cardX[j],d=cardY[j]+cardH/2;
            int color=take.linked(i)?MINT:MUTED;
            if(c>a&&d==b&&j==i+1){
                rect(g,a,b-1,c-a,3,color);int arrow=(a+c)/2+2;
                for(int k=0;k<6;k++)rect(g,arrow-k,b-k,1,2*k+1,color);
            }
            else{
                int via=cardY[i]+cardH+4;
                rect(g,a,b-1,10,2,color);rect(g,a+9,b,2,via-b+1,color);
                rect(g,Math.min(a+9,c-11),via,Math.abs(c-11-a-9)+1,2,color);
                rect(g,c-11,Math.min(via,d),2,Math.abs(d-via)+2,color);rect(g,c-11,d-1,11,2,color);
            }
        }
        if(take.size()==1){
            int tx=cardX[0]+stepX,ty=cardY[0],cy=ty+cardH/2;
            for(int k=cardX[0]+cardW+9;k<tx-6;k+=7)rect(g,k,cy,4,2,LINE);
            box(g,tx-1,ty-1,cardW+2,cardH+2,LINE);box(g,tx,ty,cardW,cardH,over(tx,ty,cardW,cardH)?BTN:INK);
            mid(g,"+ 做动作 2",tx+cardW/2,cy-6,GOLD);mid(g,"自动接上动作 1",tx+cardW/2,cy+10,MUTED);
            hit("ghost",tx-10,ty,cardW+10,cardH,()->{addFrom=0;show(Panel.ADD);});
        }
        if(wire>=0){int a=cardX[wire]+cardW,b=cardY[wire]+cardH/2;line(g,a,b,mx,my,GOLD);line(g,a,b+1,mx,my+1,GOLD);}
        for(int i=0;i<take.size();i++){
            int id=i,cx=cardX[i],cy=cardY[i],ch=cy+cardH/2;boolean linked=take.linked(i),current=i==card;
            box(g,cx-1,cy-1,cardW+2,cardH+2,current?GOLD:linked?MINT:LINE);
            box(g,cx,cy,cardW,cardH,over(cx,cy,cardW,cardH)?0xff325166:BTN);
            String name=track.step(id).action().label;
            if(wide){
                box(g,cx,cy,cardW,21,current?0xff805627:0xff265d55);
                mid(g,"动作 "+(i+1),cx+cardW/2,cy+10,WHITE);
                mid(g,linked?name:"还没连上",cx+cardW/2,ch+2,current?GOLD:WHITE);
                mid(g,"点这里修改",cx+cardW/2,ch+20,MUTED);
            }else{
            mid(g,"动作 "+(i+1),cx+cardW/2,ch-6,WHITE);
            mid(g,linked?name:"还没连上",cx+cardW/2,ch+6,current?GOLD:MUTED);
            }
            hit("card"+id,cx,cy,cardW,cardH,()->selectCard(id));
            if(id>0){point(g,cx,ch,wire>=0&&take.allowed(wire,id)?GOLD:MINT,false);hit("in"+id,cx-9,ch-10,19,21,()->{if(wire>=0)connect(wire,id);});}
            point(g,cx+cardW,ch,wire==id?GOLD:MINT,false);
            hit("out"+id,cx+cardW-9,ch-10,20,21,()->wire=id);
        }
        int row=y+height-68,span=(width-20)/4;
        button(g,"append","+ 接下一段",x+10,row,span-3,25,GOLD,()->{addFrom=card;show(Panel.ADD);});
        btn(g,"newcard","单独建一张",x+10+span,row,span-3,25,()->{addFrom=-1;show(Panel.ADD);});
        int predecessor=take.parent(card);int source=take.node(card).next>=0?card:predecessor;
        button(g,"unlink","断开连线",x+10+span*2,row,span-3,25,source<0?INK:BTN,()->{if(source>=0)unlink(source);else notice("这张卡还没连线");});
        button(g,"remove","移除这一段",x+10+span*3,row,span-3,25,card==0?INK:BTN,()->{if(card>0)removeCard();else notice("动作 1 是起点，请选别的卡片");});
        btn(g,"graphUndo","撤销",x+10,row+30,54,26,()->history(true));
        btn(g,"graphEdit","编辑动作 "+(card+1),x+68,row+30,87,26,()->selectCard(card));
        button(g,"graphPlay","整套播放",x+width-100,row+30,88,26,MINT,()->play(true));
        mid(g,"只播和动作 1 连好的卡片",x+(width+56)/2,row+43,MUTED);
    }
    private void overlay(GuiGraphics g){
        hits.clear();rect(g,0,0,w,h,0xbd050b13);
        switch(panel){
            case ACTIONS,ADD -> actionList(g,panel==Panel.ADD);
            case GRAPH -> graph(g);
            case PARTS -> {
                int y=modal(g,"想拖哪里？",322,hands?86:125),x=(w-322)/2+10;
                for(int i=0;i<(hands?3:6);i++){int id=i;button(g,"group"+i,mirror(PARTS[i]),x+(i%3)*102,y+(i/3)*39,98,35,i==group?ON:BTN,()->pickGroup(id));}
            }
            case MARKS -> {
                int width=414,x=(w-width)/2+10,cols=3;int rows=(action.marks.length+2)/3;
                int y=modal(g,"想改哪一步？",width,rows*30+46);
                for(int i=0;i<action.marks.length;i++){
                    var m=action.marks[i];String s=m.name.replace("静立满 160 刻","开始拄剑");
                    button(g,"mark"+i,s,x+(i%cols)*132,y+(i/cols)*30,128,27,frame==m.frame?ON:BTN,()->seek(m.frame));
                }
            }
            case MORE -> {
                int y=modal(g,"更多操作",340,215),x=(w-340)/2+10;
                btn(g,"redo","重做",x,y,158,28,()->history(false));
                btn(g,"fine","微调"+label(part),x+162,y,158,28,()->show(Panel.NUDGE));
                btn(g,"clear","还原这个时间点",x,y+32,158,28,this::clearFrame);
                btn(g,"reset","还原这套动作",x+162,y+32,158,28,()->show(Panel.RESET));
                btn(g,"mirror",stage.left?"切到右手预览":"切到左手预览",x,y+64,158,28,()->{stage.left=!stage.left;back();notice("仅改变预览，游戏跟随你的惯用手");});
                btn(g,"old","旧版姿势",x+162,y+64,158,28,()->requestClose(true));
                button(g,"export","保存并导出动作包",x,y+96,158,28,MINT,this::export);
                btn(g,"folder","打开动作包文件夹",x+162,y+96,158,28,this::folder);
                mid(g,"新动作会优先使用。还原这套动作后，可用旧姿势。",w/2,y+151,MUTED);
            }
            case HELP -> {
                int y=modal(g,"怎么做一个动作",348,224),x=(w-348)/2+18;
                String[] lines={"1    点选动作，挑一个姿势。","2    按住彩色圆点，拖到你喜欢的位置。","3    点播放看看。拖错了就点撤销。","4    点保存，再点返回，回游戏试一试。"};
                for(int i=0;i<4;i++)text(g,lines[i],x,y+i*24,WHITE);
                text(g,"要握住剑，点调左手或调右手，再点握点。",x,y+106,MINT);
                text(g,"要接动作，点接下个动作，再点 + 接下一段。",x,y+124,MINT);
                text(g,"拖空白处能转身。滚轮可以放大。复位能回正。",x,y+142,MUTED);
                text(g,"点看角度，可以一边看动作一边复制参数。",x,y+160,MUTED);
            }
            case CLOSE -> {
                int y=modal(g,"还有改动没保存",312,132),x=(w-312)/2+12;
                button(g,"saveClose",waitingOld?"保存，打开旧版":"保存，回游戏",x,y,288,34,MINT,()->{if(save())leave(false);});
                btn(g,"cancel","继续修改",x,y+41,142,27,this::back);btn(g,"discard","放弃这次改动",x+146,y+41,142,27,()->leave(true));
                if(Util.getMillis()<until)mid(g,note,w/2,y+82,RED);
            }
            case BASE -> {
                int y=modal(g,"要换掉动作 1 的姿势吗？",318,129),x=(w-318)/2+12;
                mid(g,"会换成"+(pendingPlain?"原版站立":"双手站立")+"。后面的卡片会保留。",w/2,y+11,WHITE);
                mid(g,"换错了可以点撤销。",w/2,y+31,MUTED);
                btn(g,"replace","换姿势",x,y+50,144,29,()->base(pendingPlain));
                button(g,"keep","继续改原来的",x+148,y+50,146,29,MINT,this::back);
            }
            case RESET -> {
                int y=modal(g,"还原这套动作？",316,126),x=(w-316)/2+12;
                mid(g,"只移除当前视角的「"+slot.label+"」和它的连线。",w/2,y+11,WHITE);
                mid(g,"旧姿势和其他动作都会保留。",w/2,y+30,MUTED);
                btn(g,"confirmReset","还原",x,y+49,144,29,this::reset);button(g,"cancel","取消",x+148,y+49,144,29,MINT,this::back);
            }
            case NUDGE -> {
                int y=modal(g,"微调"+label(part),316,125),x=(w-316)/2+12;
                if(part==18){btn(g,"n0","向左转",x,y,144,38,()->nudge(-1,0,0));btn(g,"n1","向右转",x+148,y,144,38,()->nudge(1,0,0));}
                else{
                    String[] names={"向左","向上","向右","靠前","向下","靠后"};
                    int[][] dir={{-1,0,0},{0,-1,0},{1,0,0},{0,0,-1},{0,1,0},{0,0,1}};
                    for(int i=0;i<6;i++){int[] d=dir[i];btn(g,"n"+i,names[i],x+i%3*98,y+i/3*36,94,32,()->nudge(d[0]*(stage.left^hands?-1:1),d[1],d[2]));}
                }
            }
            case EXPORTED -> {
                int y=modal(g,"动作包做好了",352,126),x=(w-352)/2+12;
                mid(g,exported.getFileName().toString(),w/2,y+9,WHITE);mid(g,"把这个文件发给我，就能合进本体。",w/2,y+29,MUTED);
                button(g,"openFolder","打开动作包文件夹",x,y+48,328,30,MINT,this::folder);
            }
            default -> {}
        }
    }
    private void folder(){
        try{Util.getPlatform().openFile(Files.createDirectories(minecraft.getResourcePackDirectory()).toFile());}
        catch(Exception ex){panel=Panel.NONE;error("没能打开文件夹",ex);}
    }
    @Override public void render(GuiGraphics g,int x,int y,float partial){
        mx=Math.round(x/scale);my=Math.round(y/scale);advance();hits.clear();
        rig=track.rig(card,frame);if(sequence&&preview!=null)rig.blendFrom(preview[playTick],0);g.fill(0,0,width,height,INK);g.pose().pushPose();g.pose().scale(scale,scale,1);
        drawStage(g);header(g);controls(g);timeline(g);
        if(panel!=Panel.NONE)overlay(g);
        g.pose().popPose();g.flush();
    }
    private void begin(int i){
        stop();part=i;until=0;
        if(card>0&&frame==0&&take.parent(card)>=0){notice("这里跟着上一段走，请点下一步再拖");return;}
        drag=i;dragPoint=rig.handle(i);before=state();snap=0;moved=false;
        dragSnapshot=MotionBook.JSON.toJson(take);
    }
    private void cancelDrag(){if(before!=null)restore(before);drag=-1;wire=-1;before=null;snap=0;}
    @Override public boolean mouseClicked(double x,double y,int button){
        if(drag!=-1||wire>=0)return true;
        pressX=(float)(x/scale);pressY=(float)(y/scale);mx=Math.round(pressX);my=Math.round(pressY);
        if(button==0)for(int i=hits.size()-1;i>=0;i--){var a=hits.get(i);if(a.inside(pressX,pressY)){
            var current=panel;a.run.run();if(panel!=current)hits.clear();return true;
        }}
        if(panel!=Panel.NONE){if(button==1)back();return true;}
        if(button==0&&my>=h-52&&my<h-29){drag=25;seekX(pressX);return true;}
        if(over(5,top,split-8,bottom-top))drag=button==1||hands&&!stage.side?24:23;
        return true;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(wire>=0)return true;
        float ax=(float)(x/scale),ay=(float)(y/scale),u=ax-pressX,v=ay-pressY;
        if(drag<0)return false;
        if(drag==25){seekX(ax);return true;}
        if(drag==24){stage.panX=Mth.clamp(stage.panX+(float)(dx/scale),-split*.45F,split*.45F);stage.panY=Mth.clamp(stage.panY+(float)(dy/scale),-h*.4F,h*.4F);return true;}
        if(drag==23){stage.yaw-=(float)(dx/scale)*.95F;stage.pitch=Mth.clamp(stage.pitch+(float)(dy/scale)*.7F,-80F,80F);return true;}
        if(!moved&&Math.abs(u)+Math.abs(v)<1.1F)return true;
        moved=true;
        // Recompute from the same initial pose, irrespective of mouse event frequency.
        book.takes.put(path(),MotionBook.JSON.fromJson(dragSnapshot,Take.class));sync();rig=track.rig(card,frame);
        Vector3f delta=stage.move(dragPoint,u,v);
        if(drag==17)delta.mul(14F/(slot.ea()?29.58F:24.79F));
        if(drag==18)delta.set(u*.14F,0,0);
        if((drag>=1&&drag<=3)||drag>=19)delta.set((stage.left^(hands&&!stage.side)?-u:u)*.16F,v*.16F,0);
        if(delta.isFinite()){if(delta.lengthSquared()>4096)delta.normalize(64);adjust(delta);}sync();snap=0;
        if(palm()){
            float best=12*12;
            for(int i=1;i<=2;i++){
                if(node.socket(Node.other(part),slot)==i)continue;
                float a=ax-socketX[i],b=ay-socketY[i];
                if(a*a+b*b<best){best=a*a+b*b;snap=i;}
            }
        }
        return true;
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        if(wire>=0){
            int from=wire;wire=-1;float px=(float)(x/scale),py=(float)(y/scale);
            if(take.size()==1)for(var hit:hits)if(hit.id.equals("ghost")&&hit.inside(px,py)){hit.run.run();return true;}
            for(int i=1;i<take.size();i++)if(Math.abs(px-cardX[i])<=15&&Math.abs(py-cardY[i]-cardH/2)<=16){connect(from,i);return true;}
            notice("把线拖到另一张卡左边的圆点上");return true;
        }
        if(drag>=0&&drag<23&&moved){
            if(snap>0){setSocket(part,snap);sync();notice(label(part)+"已吸住握点 "+snap);}else notice("已记住。点保存，回游戏试试");
            remember(before);
        }
        drag=-1;before=null;snap=0;moved=false;return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double amount){
        if(panel!=Panel.NONE||drag>=0)return true;
        if(y/scale>bottom)seek(frame+(amount>0?1:-1));
        else if(x/scale<split)stage.zoom=Mth.clamp(stage.zoom+(float)amount*.12F,.4F,3.4F);
        return true;
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==GLFW.GLFW_KEY_ESCAPE){onClose();return true;}
        if(drag!=-1||wire!=-1)return true;
        if(hasControlDown()){
            if(key==GLFW.GLFW_KEY_S){save();return true;}
            if(key==GLFW.GLFW_KEY_Z||key==GLFW.GLFW_KEY_Y){history(key==GLFW.GLFW_KEY_Z&&!hasShiftDown());return true;}
        }
        if(panel==Panel.NONE){
            if(key==GLFW.GLFW_KEY_SPACE){play(true);return true;}
            if(key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_RIGHT){seek(frame+(key==GLFW.GLFW_KEY_LEFT?-1:1));return true;}
        }
        return super.keyPressed(key,scan,mods);
    }
}
