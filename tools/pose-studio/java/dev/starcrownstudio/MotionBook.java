package dev.starcrownstudio;

import com.google.gson.*;
import dev.starcrown.StudioClips;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.*;
import net.minecraft.client.Minecraft;
import org.joml.Vector3f;

/** Editable offsets over the bundled reference poses. Only authored takes leave this add-on. */
final class MotionBook {
    static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();
    static final class Mark { String name; int frame; float tick; }
    static final class Action {
        String key,label,group; int length; boolean loop; Mark[] marks;
        transient float[][] third,first;
        boolean ea(){return key.startsWith("ea_");}
        String path(boolean hands){return (hands?"first/":"third/")+key;}
        float[] base(boolean hands,int frame){return (hands?first:third)[Math.max(0,Math.min(frame,length))];}
        int focus(){return switch(key){
            case "rest" -> length; case "swing","return","rise","sweep","drop","back","sunwave" -> 14;
            case "walk","sprint","sprint_fast","ea_walk","ea_sprint" -> length/4;case "guard" -> 24;case "blink","wind" -> 8;
            case "excalibur" -> 292;case "dash" -> 10;default -> 0;};}
    }
    static final class Library {
        String[] bones; Action[] actions;
        static InputStream stream(String file)throws IOException {
            var in=MotionBook.class.getResourceAsStream("/studio/"+file);
            if(in==null)throw new FileNotFoundException(file);return in;
        }
        static Library load() {
            try(var in=new InputStreamReader(stream("actions.json"),StandardCharsets.UTF_8)) {
                var lib=JSON.fromJson(in,Library.class);
                if(lib.actions.length!=23||lib.bones.length!=18)throw new IOException("Unexpected reference library");
                for(boolean first:new boolean[]{false,true}) {
                    try(var data=new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream(first?"first.dat.gz":"third.dat.gz"))))) {
                        for(var a:lib.actions) {
                            float[][] rows=new float[a.length+1][126];
                            for(var row:rows)for(int i=0;i<row.length;i++)row[i]=data.readFloat();
                            if(first)a.first=rows;else a.third=rows;
                        }
                        if(data.read()!=-1)throw new IOException("Extra samples");
                    }
                }
                // Both run stages edit offsets over the same reference stride. Keep the
                // existing 23-action binary library and older projects byte-compatible.
                var all=new ArrayList<Action>();
                for(var a:lib.actions){
                    all.add(a);
                    if(!a.key.equals("sprint"))continue;
                    var fast=new Action();fast.key="sprint_fast";fast.label="B 压身冲刺";fast.group=a.group;
                    fast.length=a.length;fast.loop=a.loop;fast.marks=a.marks;fast.third=a.third;
                    all.add(fast);
                }
                lib.actions=all.toArray(Action[]::new);
                return lib;
            } catch(IOException ex){throw new UncheckedIOException(ex);}
        }
    }
    private static Library library;
    static Library library(){if(library==null)library=Library.load();return library;}
    static Action action(String key){for(var a:library().actions)if(a.key.equals(key))return a;throw new IllegalArgumentException(key);}
    // Keys are independent per handle. A whole-take adjustment preserves the original motion.
    static final class Curve {
        float[] offset=new float[3];
        TreeMap<Integer,float[]> keys=new TreeMap<>();
        static Vector3f value(float[] p){return new Vector3f(p[0],p[1],p[2]);}
        static float[] array(Vector3f p){
            if(!p.isFinite())throw new IllegalArgumentException("Invalid move");
            if(p.lengthSquared()>96*96)p.normalize(96);return new float[]{p.x,p.y,p.z};
        }
        Vector3f at(int frame,Action a){
            var v=value(offset);if(keys.isEmpty())return v;
            if(a.loop && frame==a.length)frame=0;
            var before=keys.floorEntry(frame);var after=keys.ceilingEntry(frame);
            if(before!=null&&before.getKey()==frame)return v.add(value(before.getValue()));
            int l=before==null?0:before.getKey(), r=after==null?a.length:after.getKey();
            Vector3f p=before==null?new Vector3f():value(before.getValue());
            Vector3f q=after!=null?value(after.getValue()):a.loop&&keys.containsKey(0)?value(keys.get(0)):new Vector3f();
            float u=(float)(frame-l)/Math.max(1,r-l);
            return v.add(p.lerp(q,u*u*(3-2*u)));
        }
        void change(int frame,Action a,boolean whole,Vector3f by){
            if(whole)offset=array(value(offset).add(by));
            else keys.put(a.loop&&frame==a.length?0:frame,array(at(frame,a).sub(value(offset)).add(by)));
        }
        void validate(Action a){
            check(offset);for(var e:keys.entrySet()){
                if(e.getKey()<0||e.getKey()>a.length)throw new IllegalArgumentException("Time range");check(e.getValue());
            }
        }
        static void check(float[] v){if(v==null||v.length!=3)throw new IllegalArgumentException();for(float x:v)if(!Float.isFinite(x)||Math.abs(x)>1000)throw new IllegalArgumentException();}
    }
    static class Node {
        int next=-1;
        Integer right,left;
        // Remember which visual pivot to keep when releasing the last palm.
        // An old, already-free prop has no calibration and must stay in place.
        Boolean loosePair;
        // Keep the original placement of every older project unless a card opts in.
        boolean lowGrip;
        String source="";
        float[] start;
        boolean vanilla;
        int socket(int part, Action a){
            if(part==6)return right!=null?right:1;
            return left!=null?left:vanilla||a.ea()?0:2;
        }
        void bind(int part,int socket){if(part==6)right=socket;else left=socket;}
        static int other(int part){return part==6?12:6;}
        void verify(Action a){
            int r=socket(6,a),l=socket(12,a);
            if(r<0||r>2||l<0||l>2||(r!=0&&l==r))throw new IllegalArgumentException("Bad binding");
            if(start!=null) MotionTrack.check(start);
            validate(a);
        }
        TreeMap<Integer,Curve> curves=new TreeMap<>();
        Vector3f get(int part,int frame,Action a){var c=curves.get(part);return c==null?new Vector3f():c.at(frame,a);}
        void change(int part,int frame,Action a,boolean whole,Vector3f by){curves.computeIfAbsent(part,k->new Curve()).change(frame,a,whole,by);}
        void clearKey(int frame,Action a){
            for(var c:curves.values())c.keys.remove(a.loop&&frame==a.length?0:frame);
            curves.values().removeIf(c->c.keys.isEmpty()&&Curve.value(c.offset).lengthSquared()<.000001F);
        }
        void validate(Action a){for(var e:curves.entrySet()){
            if(e.getKey()<0||e.getKey()>=MotionRig.LABELS.length)throw new IllegalArgumentException("Unknown handle");e.getValue().validate(a);
        }}
    }
    static final class Take extends Node {
        final ArrayList<Node> extra=new ArrayList<>();
        Node node(int id){return id==0?this:extra.get(id-1);}
        int size(){return 1+extra.size();}
        int parent(int id){for(int i=0;i<size();i++)if(node(i).next==id)return i;return -1;}
        boolean linked(int id){for(int i=0;i<size();i++){if(id==0)return true;id=parent(id);if(id<0)return false;}return false;}
        int end(){int id=0;for(int i=0;i<size();i++){int n=node(id).next;if(n<0)return id;id=n;}throw new IllegalArgumentException("Link cycle");}
        boolean allowed(int from,int to){
            if(from<0||from>=size()||to<=0||to>=size())return false;
            for(int i=0;i<size();i++){if(to==from)return false;to=node(to).next;if(to==-1)return true;}
            return false;
        }
        void validateTrack(Action a){
            if(size()>12||!source.isEmpty()||start!=null||vanilla&&!a.key.equals("ready"))throw new IllegalArgumentException("Invalid track");
            var incoming=new HashSet<Integer>();
            for(int i=0;i<size();i++){
                Node n=node(i);
                if(n.next!=-1&&(!allowed(i,n.next)||!incoming.add(n.next)))throw new IllegalArgumentException("Invalid wire");
                if(i>0 && (n.start==null||n.vanilla&&!n.source.equals("ready")))throw new IllegalArgumentException("Missing pose");
                Action base=i==0?a:n.source.isEmpty()?MotionTrack.blank(a,n.start):action(n.source);
                if(base.ea()!=a.ea()) throw new IllegalArgumentException("Different item");
                n.verify(base);
            }
        }
    }
    private int format=2;
    final TreeMap<String,Take> takes=new TreeMap<>();
    static String problem="";
    private static boolean protectProject;
    private static Path folder(){return Minecraft.getInstance().gameDirectory.toPath().resolve("config/starcrownstudio");}
    static Path project(){return folder().resolve("motions.json");}
    static Path draft(){return folder().resolve("unfinished.json");}
    static MotionBook parse(String s){
        var book=JSON.fromJson(s,MotionBook.class);
        if(book==null||book.format!=2||book.takes.size()>47)throw new IllegalArgumentException("Bad project");
        for(var e:book.takes.entrySet()){
            String[] p=e.getKey().split("/",-1);
            if(p.length!=2||!Set.of("first","third").contains(p[0]))throw new IllegalArgumentException("Bad view");
            if(p[0].equals("first") && p[1].equals("sprint_fast"))throw new IllegalArgumentException("Full body only");
            var take=e.getValue();
            if(p[0].equals("first") && take.extra.stream().anyMatch(n->"sprint_fast".equals(n.source)))
                throw new IllegalArgumentException("Full body only");
            take.validateTrack(action(p[1]));
        }
        return book;
    }
    static MotionBook read(Path path){
        if(path.equals(project()))protectProject=false;
        if(Files.isRegularFile(path))try{return parse(Files.readString(path));}
        catch(Exception ex){
            try{Files.copy(path,path.resolveSibling("unreadable-"+System.currentTimeMillis()+"-"+path.getFileName()));}
            catch(IOException copy){protectProject=true;problem="文件打不开，已暂停覆盖保存";return new MotionBook();}
            problem="有一份动作没读出来，原文件已保留";com.mojang.logging.LogUtils.getLogger().warn("Cannot read {}",path,ex);}
        return new MotionBook();
    }
    String encode(){return JSON.toJson(this);}
    static void write(Path path,String text,boolean backup)throws IOException{
        Files.createDirectories(folder());var temp=Files.createTempFile(folder(),"motion-",".tmp");
        try {
            Files.writeString(temp,text,StandardCharsets.UTF_8);
            if(backup&&Files.isRegularFile(path))Files.copy(path,folder().resolve("motions.previous.json"),StandardCopyOption.REPLACE_EXISTING);
            try{Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException ex){Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING);}
        } finally {Files.deleteIfExists(temp);}
    }
    Map<String,float[][]> bake(){
        Map<String,float[][]> map=new TreeMap<>();
        for(var e:takes.entrySet()){
            String key=e.getKey();boolean first=key.startsWith("first/");var a=action(key.substring(6));
            map.put(key,new MotionTrack(a,first,e.getValue()).bake());
        }
        return map;
    }
    static void loadLocal(){
        try{StudioClips.applyLocal(read(project()).bake());}
        catch(Exception ex){problem="上次的动作没能载入";com.mojang.logging.LogUtils.getLogger().warn("Pose Studio local project",ex);}
    }
    void save() throws IOException{
        String text=encode();parse(text);var clips=bake();
        if(protectProject)throw new IOException("Cannot protect existing project");
        if(!Files.isRegularFile(project())||!Files.readString(project()).equals(text))write(project(),text,true);
        StudioClips.applyLocal(clips);Files.deleteIfExists(draft());problem="";
    }
    Path export(Minecraft mc)throws IOException{
        var dir=Files.createDirectories(mc.getResourcePackDirectory());
        String suffix=DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").format(LocalDateTime.now());
        var target=dir.resolve("Starcrown-Motion-"+suffix+".zip");var tmp=Files.createTempFile(dir,"motion-",".tmp");
        try{
            try(var z=new ZipOutputStream(Files.newOutputStream(tmp))){
                entry(z,"pack.mcmeta","{\"pack\":{\"pack_format\":15,\"description\":\"以神戴冠 · 我的动作\"}}");
                for(var e:bake().entrySet()){
                    var obj=new JsonObject();String[] key=e.getKey().split("/");
                    obj.addProperty("format",2);obj.addProperty("view",key[0]);obj.addProperty("slot",key[1]);
                    obj.addProperty("fps",40);obj.addProperty("ticks",(e.getValue().length-1)*.5F);
                    obj.add("channels",JSON.toJsonTree(library().bones));obj.add("frames",JSON.toJsonTree(e.getValue()));
                    entry(z,"assets/starcrowndoll/poses/studio/"+e.getKey()+".json",JSON.toJson(obj));
                }
            }
            Files.move(tmp,target);return target;
        } finally {Files.deleteIfExists(tmp);}
    }
    private static void entry(ZipOutputStream z,String name,String data)throws IOException{
        z.putNextEntry(new ZipEntry(name));z.write(data.getBytes(StandardCharsets.UTF_8));z.closeEntry();
    }
}
