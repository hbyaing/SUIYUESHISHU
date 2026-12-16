package dev.starcrownstudio;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The same pose solver drives the preview, local playback and exported samples. */
final class MotionRig {
    static final int PROP=16,TIP=17,ROLL=18,RIGHT_WRIST=19,LEFT_WRIST=20,RIGHT_FOOT=21,LEFT_FOOT=22;
    static final String[] LABELS={"胯部","腰","胸口","头","右肩","右肘","右手","右胯","右膝","右脚","左肩","左肘","左手","左胯","左膝","左脚","剑柄","剑尖","剑面","右手腕","左手腕","右脚尖","左脚尖"};
    final Vector3f[] pos=new Vector3f[18];final Quaternionf[] rot=new Quaternionf[18];
    private final Vector3f[] delta=new Vector3f[LABELS.length];
    final float[] sample;
    final boolean ea;
    // Format 2 offsets and detached card anchors use the original authoring pivot.
    // Only the evaluated row gets the display offset, once, after the arm solve.
    static final float REF=1.68F, SOLO=-.26F, REAR=-2.62F, PAIR=REAR+2*REF;
    // The low pose keeps the front hand against the gold trim. Moving both
    // sockets together preserves the authored distance between the palms.
    static final float LOW_FRONT=-.12F, LOW_REAR=LOW_FRONT-2*REF;
    private final Vector3f authorPivot;
    private final float front, rear;
    boolean limited,boundRight,boundLeft;
    static Vector3f diff(Vector3f a,Vector3f b){return new Vector3f(a).sub(b);}
    static Vector3f local(float[] f,int i){int k=i*7;return new Vector3f(f[k],f[k+1],f[k+2]);}
    static Quaternionf rotation(float[] f,int i){int k=i*7+3;return new Quaternionf(f[k],f[k+1],f[k+2],f[k+3]).normalize();}
    MotionRig(MotionBook.Action act,boolean first,int frame,MotionBook.Node changes){
        ea=act.ea();sample=act.base(first,frame).clone();
        for(int i=0;i<18;i++){pos[i]=local(sample,i);rot[i]=rotation(sample,i);}
        int r=changes==null?1:changes.socket(6,act),l=changes==null?(ea?0:2):changes.socket(12,act);
        boundRight=r!=0;boundLeft=l!=0;
        boolean free=!boundRight&&!boundLeft;
        Boolean released=changes==null?null:changes.loosePair;
        boolean pair=r==2 || l==2 || (free && Boolean.TRUE.equals(released));
        boolean low=!ea&&!first&&changes!=null&&changes.lowGrip;
        front=ea?REF:low?LOW_FRONT:pair?PAIR:SOLO;
        rear=ea?-REF:low?LOW_REAR:REAR;
        solvePose(act,first,frame,changes,r,l);
        authorPivot=new Vector3f(pos[PROP]);
        if(!ea && (!free||released!=null)){
            pos[PROP].fma(REF-front,axis());
            MotionTrack.put(sample,PROP,pos[PROP],rot[PROP]);
        }
    }
    boolean paired(){return front==PAIR||front==LOW_FRONT;}
    Vector3f pivot(){return new Vector3f(authorPivot);}
    float[] anchor(){
        var row=sample.clone();int k=PROP*7;
        row[k]=authorPivot.x;row[k+1]=authorPivot.y;row[k+2]=authorPivot.z;
        return row;
    }
    private boolean atSocket(int hand,int id){
        if(id==0)return true;
        var expected=new Vector3f(pos[PROP]).fma(id==1?REF:-REF,axis());
        return pos[hand].distanceSquared(expected)<.000001F;
    }
    private void solvePose(MotionBook.Action act,boolean first,int frame,MotionBook.Node changes,int r,int l){
        if(changes==null||changes.curves.isEmpty()&&changes.right==null&&changes.left==null)return;
        boolean same=true;
        for(int i=0;i<delta.length;i++){
            delta[i]=changes.get(i,frame,act);if(delta[i].lengthSquared()>1e-9F)same=false;
        }
        // A carried pose with matching bindings already has a solved elbow.
        // Re-solving a straight arm would introduce bend on an empty next card.
        if(same && atSocket(6,r) && atSocket(12,l))return;
        // The feet stay planted when the centre moves. Chest and head share a flexible spine.
        Vector3f shift=bounded(delta[0],3.2F);
        for(int n:new int[]{0,1,2,3,4,7,10,13,16})pos[n].add(shift);
        Quaternionf waist=turn(delta[1],.095F),chest=turn(delta[2],.085F);
        if(!first){
            orbit(1,waist,2,3,4,10,16);orbit(2,chest,3,4,10,16);
            rot[3].premul(turn(delta[3],.14F)).normalize();
            pos[7].add(bounded(delta[7],1.4F));pos[13].add(bounded(delta[13],1.4F));
        }
        pos[4].add(bounded(delta[4],2.6F));pos[10].add(bounded(delta[10],2.6F));
        Vector3f axis=axis();Vector3f wanted=new Vector3f(axis).mul(14).add(delta[TIP]);
        if(wanted.lengthSquared()>.0001F)rot[16].premul(new Quaternionf().rotationTo(axis,wanted.normalize())).normalize();
        rot[16].rotateY(delta[ROLL].x*.22F).normalize();
        var pivot=pos[16].add(bounded(delta[PROP],12));var requested=new Vector3f(pivot);
        // A socket is a point on the prop, not a world-space pin. A released hand
        // follows its own motion without moving the prop or the other hand.
        var right=axis().mul(r==1?REF:-REF);var left=axis().mul(l==1?REF:-REF);
        var gripR=diff(pos[4],right);var gripL=diff(pos[10],left);
        float reachR=reach(4,7.998F),reachL=reach(10,7.998F);
        for(int i=0;i<12;i++){
            if(r!=0)clamp(pivot,gripR,reachR);
            if(l!=0)clamp(pivot,gripL,reachL);
        }
        limited=pivot.distanceSquared(requested)>.014F;
        for(int i:new int[]{4,10}){
            if((i==4?r:l)==0){pos[i+2].add(shift).add(bounded(delta[i+2],18));continue;}
            pos[i+2].set(pivot).add(i==4?right:left);
            if(pos[i].distance(pos[i+2])>8){clamp(pos[i],pos[i+2],7.998F);limited=true;}
        }
        solve(4,4.002F,RIGHT_WRIST);solve(10,4.002F,LEFT_WRIST);
        if(!first){
            pos[9].add(bounded(delta[9],10));pos[15].add(bounded(delta[15],10));
            solve(7,5.252F,RIGHT_FOOT);solve(13,5.252F,LEFT_FOOT);
        }
        for(int i=0;i<17;i++){
            int k=7*i;Vector3f p=pos[i];Quaternionf q=rot[i].normalize();
            sample[k]=p.x;sample[k+1]=p.y;sample[k+2]=p.z;sample[k+3]=q.x;sample[k+4]=q.y;sample[k+5]=q.z;sample[k+6]=q.w;
        }
    }
    private static Quaternionf turn(Vector3f offset,float gain){
        float h=Mth.clamp(offset.x*gain,-1.35F,1.35F),v=Mth.clamp(offset.y*gain,-1.35F,1.35F),d=Mth.clamp(offset.z*gain,-1.35F,1.35F);
        return new Quaternionf().rotationYXZ(-h,v,d);
    }
    private void orbit(int pivot,Quaternionf q,int... parts){
        rot[pivot].premul(q);for(int i:parts){pos[i].sub(pos[pivot]).rotate(q).add(pos[pivot]);rot[i].premul(q);}
    }
    private static Vector3f bounded(Vector3f d,float len){return d.lengthSquared()>len*len?new Vector3f(d).normalize(len):d;}
    private static void clamp(Vector3f p,Vector3f center,float max){if(p.distanceSquared(center)>max*max)p.sub(center).normalize(max).add(center);}
    private float reach(int root,float max){
        // A perfectly straight limb has no bend direction. Bring the end in a little
        // when the user explicitly moves its elbow or knee.
        float pull=Math.min(1.48F,delta[root+1].length()*.42F);
        return max-pull;
    }
    private void solve(int root,float segment,int endControl){
        Vector3f a=pos[root],b=pos[root+1],c=pos[root+2];
        var source=local(sample,root);var bend=local(sample,root+1);var target=local(sample,root+2);
        if(a.distanceSquared(source)<1e-10F && c.distanceSquared(target)<1e-10F && delta[root+1].lengthSquared()<1e-10F){
            rot[root+2].premul(turn(delta[endControl],.18F));return;
        }
        var d=diff(c,a);float len=d.length();
        if(len<.01F)d.set(0,1,0);else d.div(len);
        boolean locked=root==4&&boundRight||root==10&&boundLeft;
        float reach=Mth.clamp(len,.12F,locked?2*segment-.004F:reach(root,2*segment-.004F));
        if(len>segment*2+.01F)limited=true;
        c.set(a).fma(reach,d);
        // Transport the original bend to the dragged direction. This keeps the existing twist.
        var along=diff(target,source).normalize();var move=new Quaternionf().rotationTo(along,d);
        var pole=diff(bend,source).rotate(move);
        pole.fma(-pole.dot(d),d);
        if(pole.lengthSquared()<.002F) {
            if(root==4||root==10)pole.set(root==4?-1.5F:1.5F,2,.8F);
            else pole.set(root==7?-.16F:.16F,0,-1.5F);
        }
        pole.add(bounded(delta[root+1],8));
        pole.fma(-pole.dot(d),d);
        if(pole.lengthSquared()<.0001F){pole.set(Math.abs(d.x)<.8F?1:0,0,Math.abs(d.x)<.8F?0:1);pole.fma(-pole.dot(d),d);}
        float half=reach*.5F;float height=(float)Math.sqrt(Math.max(.0001F,segment*segment-half*half));
        b.set(a).fma(half,d).fma(height,pole.normalize());
        var upper=new Quaternionf().rotationTo(diff(bend,source).normalize(),diff(b,a).normalize());
        var lower=new Quaternionf().rotationTo(diff(target,bend).normalize(),diff(c,b).normalize());
        rot[root].set(upper).mul(rotation(sample,root));rot[root+1].premul(lower);
        if(root==4||root==10)rot[root+2].premul(lower);
        rot[root+2].premul(turn(delta[endControl],.18F));
    }
    void blendFrom(float[] origin,float t){
        float[] mixed=MotionTrack.mix(origin,sample,t);System.arraycopy(mixed,0,sample,0,126);
        for(int i=0;i<18;i++){pos[i]=local(sample,i);rot[i]=rotation(sample,i);}
    }
    Vector3f socket(int id){return axis().mul(id==1?front:rear).add(pos[PROP]);}
    Vector3f axis(){return rot[16].transform(new Vector3f(0,1,0)).normalize();}
    Vector3f handle(int i){
        if(i==TIP)return new Vector3f(pos[16]).fma(ea?29.58F:24.79F,axis());
        if(i==ROLL)return new Vector3f(pos[16]).fma(4.1F,axis());
        if(i==3)return new Vector3f(0,-4,0).rotate(rot[3]).add(pos[3]);
        if(i==1)return new Vector3f(0,-1.9F,0).rotate(rot[1]).add(pos[1]);
        if(i==2)return new Vector3f(0,-2.4F,0).rotate(rot[2]).add(pos[2]);
        if(i>=19){int j=switch(i){case 19->6;case 20->12;case 21->9;default->15;};return new Vector3f(0,1.25F,-1).rotate(rot[j]).add(pos[j]);}
        return new Vector3f(pos[i]);
    }
}
