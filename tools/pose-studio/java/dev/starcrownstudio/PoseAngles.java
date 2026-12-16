package dev.starcrownstudio;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Measurements of the final frame, including mirroring, IK and card transitions. */
final class PoseAngles {
    private static final int[] PARENT={-1,0,1,2,2,4,5,0,7,8,2,10,11,0,13,14};
    final float yaw,lift,roll,viewYaw,viewPitch,rightElbow,leftElbow;
    final Vector3f joint;
    final int bone;
    final boolean vertical;
    private static float deg(double rad){return (float)Math.toDegrees(rad);}
    private static float bend(MotionRig rig,int root){
        var a=MotionRig.diff(rig.pos[root+1],rig.pos[root]);
        var b=MotionRig.diff(rig.pos[root+2],rig.pos[root+1]);
        return deg(Math.atan2(a.cross(b,new Vector3f()).length(),a.dot(b)));
    }
    PoseAngles(MotionRig rig,int handle,boolean left,boolean pov,float cameraYaw,float cameraPitch){
        float sign=left?-1:1;
        // Studio space has -Z forward and -Y up. For the blade, +yaw points to
        // the avatar's right. Roll is zero with the prop's local X pointing up.
        var d=rig.axis();float ground=(float)Math.hypot(d.x,d.z);
        vertical=ground<.00001F;
        var side=vertical?new Vector3f(1,0,0):new Vector3f(-d.z/ground,0,d.x/ground);
        var up=new Vector3f(d).cross(side).normalize();
        var face=rig.rot[MotionRig.PROP].transform(new Vector3f(1,0,0));
        yaw=vertical?0:sign*deg(Math.atan2(-d.x,-d.z));
        lift=deg(Math.atan2(-d.y,ground));roll=sign*deg(Math.atan2(-face.dot(side),face.dot(up)));
        if(pov){
            var f=new Quaternionf(rig.rot[17]).conjugate().transform(new Vector3f(0,0,-1));
            viewYaw=sign*deg(Math.atan2(-f.x,-f.z));viewPitch=deg(Math.atan2(-f.y,Math.hypot(f.x,f.z)));
        }else{viewYaw=Mth.wrapDegrees(cameraYaw);viewPitch=cameraPitch;}
        rightElbow=bend(rig,left?10:4);leftElbow=bend(rig,left?4:10);
        bone=switch(handle){case 19->6;case 20->12;case 21->9;case 22->15;default->Math.min(handle,16);};
        var q=new Quaternionf(rig.rot[bone]);
        if(bone<16 && PARENT[bone]>=0)q.premul(new Quaternionf(rig.rot[PARENT[bone]]).conjugate());
        if(left){q.y=-q.y;q.z=-q.z;}
        joint=q.normalize().getEulerAnglesYXZ(new Vector3f()).mul(Mth.RAD_TO_DEG);
    }
    static String angle(float value){return Math.round(value*10F)/10F+"°";}
    String heading(){return vertical?"竖直":angle(yaw);}
}
