package dev.starcrown;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Data-only client animation overrides. A pack and a built-in asset share the
 * same format and precedence rules as other Minecraft resources. */
@Mod.EventBusSubscriber(modid=StarcrownDoll.ID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class GripProfile {
    public static final String PATH="poses/weapon_grips.json";
    public enum Slot { READY, WALK, SPRINT, REST, GUARD, EA_READY, EA_WALK, EA_SPRINT }
    public enum Channel {
        LATERAL(6), LIFT(6), FORWARD(6), YAW(180), PITCH(150), ROLL(180), ELBOW(65);
        public final int limit;
        Channel(int limit) { this.limit=limit; }
    }
    public static final class Pose {
        private final float[] data=new float[Channel.values().length];
        public float get(Channel key) { return data[key.ordinal()]; }
        public void set(Channel key,float value) {
            if (!Float.isFinite(value)) throw new IllegalArgumentException("Non-finite joint angle");
            data[key.ordinal()]=Mth.clamp(value,-key.limit,key.limit);
        }
        public Pose copy() { var p=new Pose(); System.arraycopy(data,0,p.data,0,data.length); return p; }
        private void add(Pose p,float w) {
            if (p!=null && w>0) for (int i=0;i<data.length;i++) data[i]+=w*p.data[i];
        }
        public boolean empty() { for (float x:data) if (x!=0) return false; return true; }
    }
    /** A renderer can supply an isolated, posed mannequin without changing world state. */
    public interface Preview {
        Slot slot();
        Pose pose();
        void project(Matrix4f model, Vector3f hand, Vector3f tip, boolean limited);
    }
    private final Map<Slot,Pose> poses=new EnumMap<>(Slot.class);
    public Pose get(Slot key) { return poses.computeIfAbsent(key,k->new Pose()); }
    public void put(Slot key,Pose value) { poses.put(key,value.copy()); }
    public GripProfile copy() { var out=new GripProfile();poses.forEach(out::put);return out; }
    public String encode() {
        var root=new JsonObject();root.addProperty("format",1);
        var table=new JsonObject();root.add("poses",table);
        for(var slot:Slot.values()) {
            Pose p=poses.get(slot);if(p==null || p.empty()) continue;
            var json=new JsonObject();table.add(slot.name().toLowerCase(Locale.ROOT),json);
            for(var key:Channel.values()) json.addProperty(key.name().toLowerCase(Locale.ROOT),p.get(key));
        }
        return new GsonBuilder().setPrettyPrinting().create().toJson(root)+"\n";
    }
    public static GripProfile read(Reader reader) {
        var root=JsonParser.parseReader(reader).getAsJsonObject();
        if(root.get("format").getAsInt()!=1) throw new IllegalArgumentException("Unknown grip format");
        var out=new GripProfile();
        for(var entry:root.getAsJsonObject("poses").entrySet()) {
            var slot=Slot.valueOf(entry.getKey().toUpperCase(Locale.ROOT));
            for(var v:entry.getValue().getAsJsonObject().entrySet())
                out.get(slot).set(Channel.valueOf(v.getKey().toUpperCase(Locale.ROOT)),v.getValue().getAsFloat());
        }
        return out;
    }
    private static GripProfile resources=new GripProfile(), local;
    public static GripProfile current() {return (local==null?resources:local).copy();}
    public static void applyLocal(GripProfile profile) {local=profile==null?null:profile.copy();}
    @SubscribeEvent public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener)manager->{
            StudioClips.reload(manager);
            resources=new GripProfile();
            var id=new ResourceLocation(StarcrownDoll.ID,PATH);
            var stack=manager.getResourceStack(id);
            for(int i=stack.size()-1;i>=0;i--) {
                try(var r=stack.get(i).openAsReader()) {resources=read(r);break;}
                catch(Exception ex) {com.mojang.logging.LogUtils.getLogger().warn("Skipping invalid grip poses from {}",stack.get(i).sourcePackId(),ex);}
            }
        });
    }
    static Pose sample(Player p,boolean ea,float sprint,float guard,float rest,float amount,float partial) {
        if(p instanceof Preview actor) return actor.pose();
        var src=local!=null && p==Minecraft.getInstance().player?local:resources;
        if(src.poses.isEmpty() || amount<.001F) return null;
        float walk=ExcaliburSwordStroke.ease(p.walkAnimation.speed(partial),.03F,.48F);
        Pose out=new Pose();
        if(!ea) {
            out.add(src.poses.get(Slot.REST),amount*rest); amount*=1-rest;
            out.add(src.poses.get(Slot.GUARD),amount*guard); amount*=1-guard;
        }
        out.add(src.poses.get(ea?Slot.EA_SPRINT:Slot.SPRINT),amount*sprint);amount*=1-sprint;
        out.add(src.poses.get(ea?Slot.EA_WALK:Slot.WALK),amount*walk);
        out.add(src.poses.get(ea?Slot.EA_READY:Slot.READY),amount*(1-walk));
        return out.empty()?null:out;
    }
}
