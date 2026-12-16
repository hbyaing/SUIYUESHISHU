package dev.starcrownstudio;

import dev.starcrownstudio.MotionBook.*;
import java.util.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A card owns its edits. A wire supplies the live starting pose of its successor.
 * Only the connected chain is baked. No game trigger or skill duration is changed. */
final class MotionTrack {
    final Action slot;
    final boolean hands;
    final Take take;
    record Step(int id,Action action,Node node,float[] previous){}
    private final Map<Integer,Step> cache=new HashMap<>();
    MotionTrack(Action a,boolean first,Take t){slot=a;hands=first;take=t;}
    static Take fresh(Action slot,boolean hands){
        Take t=new Take();t.vanilla=!hands&&slot.key.equals("ready");return t;
    }
    static void check(float[] row){
        if(row.length!=126)throw new IllegalArgumentException("Width");
        for(float v:row)if(!Float.isFinite(v)||Math.abs(v)>=256)throw new IllegalArgumentException("Transform");
        for(int j=3;j<126;j+=7){float n=0;for(int k=j;k<j+4;k++)n+=row[k]*row[k];if(Math.abs(n-1)>.01F)throw new IllegalArgumentException("Rotation");}
    }
    static void put(float[] row,int i,Vector3f p,Quaternionf q){
        int j=i*7;row[j]=p.x;row[j+1]=p.y;row[j+2]=p.z;row[j+3]=q.x;row[j+4]=q.y;row[j+5]=q.z;row[j+6]=q.w;
    }
    /** Straight legs and body, relaxed empty arm, vanilla item arm at -18 degrees. */
    static float[] standing(){
        float[] row=new float[126];
        float[] x={0,0,0,0,-6,-6,-6,-2,-2,-2,6,6,6,2,2,2,0,0};
        float[] y={12,11,6,0,2,6,10,12,17.25F,22.5F,2,6,10,12,17.25F,22.5F,0,0};
        for(int i=0;i<18;i++)put(row,i,new Vector3f(x[i],y[i],0),new Quaternionf());
        var arm=new Quaternionf().rotationX(-(float)Math.PI/10);
        for(int i=4;i<=6;i++)put(row,i,arm.transform(new Vector3f(0,4*(i-4),0)).add(-6,2,0),arm);
        var item=new Quaternionf(arm).rotateX(-(float)Math.PI/2).rotateY((float)Math.PI/2);
        var centre=MotionRig.local(row,6).sub(item.transform(new Vector3f(0,MotionRig.REF,0)));
        put(row,16,centre,item);return row;
    }
    static Mark mark(String s,int f){var m=new Mark();m.name=s;m.frame=f;m.tick=f*.5F;return m;}
    static Action blank(Action slot,float[] row){
        var a=new Action();a.key=slot.key;a.label="自制动作";a.length=40;
        a.marks=new Mark[]{mark("接上一个姿势",0),mark("中间",20),mark("结束姿势",40)};
        a.first=a.third=new float[41][];Arrays.fill(a.first,row);return a;
    }
    private static Action standing(Action slot){
        var a=blank(slot,standing());a.length=slot.length;a.loop=true;a.label="原版站立";
        a.first=a.third=new float[a.length+1][];Arrays.fill(a.first,standing());
        a.marks=new Mark[]{mark("站立",0),mark("中间",a.length/2),mark("回到开头",a.length)};return a;
    }
    static float[] mix(float[] a,float[] b,float t){
        if(t<=0)return a.clone();if(t>=1)return b.clone();float[] row=new float[126];
        for(int i=0;i<18;i++)put(row,i,MotionRig.local(a,i).lerp(MotionRig.local(b,i),t),MotionRig.rotation(a,i).slerp(MotionRig.rotation(b,i),t).normalize());
        // A linear palm path cuts the corner when the prop turns. Carry matching
        // bindings along the prop even when the two cards use opposite angles.
        for(int hand:new int[]{6,12}){
            float u=offset(a,hand),v=offset(b,hand);
            if(u==v || (front(u) && front(v)) || (rear(u) && rear(v)))
                put(row,hand,socket(row,u+(v-u)*t),MotionRig.rotation(row,hand));
        }
        return row;
    }
    private static final float[] SOCKETS={MotionRig.REF,-MotionRig.REF,MotionRig.SOLO,MotionRig.PAIR,MotionRig.REAR,MotionRig.LOW_FRONT,MotionRig.LOW_REAR};
    private static boolean front(float value){return value==MotionRig.SOLO || value==MotionRig.PAIR || value==MotionRig.LOW_FRONT;}
    private static boolean rear(float value){return value==MotionRig.REAR||value==MotionRig.LOW_REAR;}
    private static float offset(float[] row,int hand){
        var p=MotionRig.local(row,hand);
        for(float d:SOCKETS)if(socket(row,d).distanceSquared(p)<.0001F)return d;
        return Float.NaN;
    }
    private static Vector3f socket(float[] row,float offset){
        return MotionRig.rotation(row,16).transform(new Vector3f(0,offset,0)).add(MotionRig.local(row,16));
    }
    Step step(int id){
        if(cache.containsKey(id))return cache.get(id);
        Node node=take.node(id);int parent=take.parent(id);MotionRig previous=null;
        if(parent>=0){Step before=step(parent);previous=rig(parent,before.action.length);}
        Action base=id==0?slot:node.source.isEmpty()?blank(slot,previous==null?node.start:previous.anchor()):MotionBook.action(node.source);
        if(node.vanilla&&!hands)base=standing(base);
        var step=new Step(id,base,node,previous==null?null:previous.sample);cache.put(id,step);return step;
    }
    MotionRig rig(int id,int frame){
        var s=step(id);var r=new MotionRig(s.action,hands,frame,s.node);
        if(s.previous!=null && frame<8){float u=frame/8F;r.blendFrom(s.previous,u*u*(3-2*u));}
        return r;
    }
    int total(){int sum=0;for(int i=0;i!=-1;i=take.node(i).next)sum+=step(i).action.length;return sum;}
    boolean freeTime(){return slot.key.equals("ready")||slot.key.equals("ea_ready");}
    int duration(){return take.next>=0&&freeTime()?Math.min(1200,total()+12):slot.length;}
    int returnFrames(){return slot.loop&&take.next>=0?(freeTime()?12:Math.max(3,slot.length/9)):0;}
    int timeline(int tick){int space=duration()-returnFrames();return Math.min(total(),(int)((long)tick*total()/space));}
    float[][] bake(){
        int total=total();int span=duration(),active=span-returnFrames();float[][] rows=new float[span+1][];
        int id=0,begin=0;
        for(int i=0;i<=span;i++){
            double local=Math.min(active,i)*(double)total/active-begin;
            while(local>step(id).action.length && take.node(id).next!=-1){int len=step(id).action.length;local-=len;begin+=len;id=take.node(id).next;}
            int f=(int)local;var r=rig(id,f).sample;
            if(local>f&&f<step(id).action.length)r=mix(r,rig(id,f+1).sample,(float)(local-f));
            if(i>active){float u=(float)(i-active)/(span-active);r=mix(r,rows[0],u*u*(3-2*u));}
            check(r);rows[i]=r;
        }
        return rows;
    }
}
