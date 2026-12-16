package dev.starcrownstudio;

import com.mojang.blaze3d.platform.InputConstants;
import dev.starcrown.GripProfile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod("starcrownstudio")
public final class PoseStudio {
    @Mod.EventBusSubscriber(modid="starcrownstudio",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static final class Keys {
        public static final KeyMapping OPEN=new KeyMapping("key.starcrownstudio.open",KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_K,"key.categories.starcrowndoll");
        @SubscribeEvent public static void register(RegisterKeyMappingsEvent e) {e.register(OPEN);}
    }
    @Mod.EventBusSubscriber(modid="starcrownstudio",value=Dist.CLIENT)
    public static final class Client {
        @SubscribeEvent public static void name(net.minecraftforge.client.event.RenderNameTagEvent e) {
            if(e.getEntity() instanceof Mannequin) e.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
        }
        private static boolean loaded;
        static String warning="";
        @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
            if(e.phase!=TickEvent.Phase.END) return;
            var mc=Minecraft.getInstance();
            if(mc.player==null || mc.level==null) return;
            if(!loaded) {
                loaded=true;MotionBook.loadLocal();
                var path=path(mc);
                if(Files.isRegularFile(path)) try(var input=Files.newBufferedReader(path)) {
                    GripProfile.applyLocal(GripProfile.read(input));
                } catch(Exception ex) {
                    warning="工程无法读取，已使用资源包";
                    com.mojang.logging.LogUtils.getLogger().warn("Cannot read local pose project",ex);
                }
            }
            while(Keys.OPEN.consumeClick()) if(mc.screen==null) mc.setScreen(new MotionScreen(mc.player));
        }
        private static Path path(Minecraft mc) {return mc.gameDirectory.toPath().resolve("config/starcrownstudio/grips.json");}
        static void save(Minecraft mc,GripProfile project) throws IOException {
            Path target=path(mc),folder=Files.createDirectories(target.getParent());
            Path temp=Files.createTempFile(folder,"grips-",".tmp");
            try {
                Files.writeString(temp,project.encode());
                if(Files.isRegularFile(target)) Files.copy(target,folder.resolve("grips.previous.json"),StandardCopyOption.REPLACE_EXISTING);
                try {Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
                catch(AtomicMoveNotSupportedException ex) { Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING); }
                GripProfile.applyLocal(project);warning="";
            } finally {Files.deleteIfExists(temp);}
        }
        static Path export(Minecraft mc,GripProfile project) throws IOException {
            Path dir=Files.createDirectories(mc.getResourcePackDirectory());
            String date=DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").format(LocalDateTime.now());
            Path target=dir.resolve("Starcrown-Poses-"+date+".zip");
            Path temp=Files.createTempFile(dir,"pose-",".tmp");
            try {
                try(var zip=new ZipOutputStream(Files.newOutputStream(temp))) {
                    zip.putNextEntry(new ZipEntry("pack.mcmeta"));
                    zip.write("{\"pack\":{\"pack_format\":15,\"description\":\"以神戴冠 · 第三人称持剑动作\"}}".getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                    zip.putNextEntry(new ZipEntry("assets/starcrowndoll/"+GripProfile.PATH));
                    zip.write(project.encode().getBytes(StandardCharsets.UTF_8));zip.closeEntry();
                }
                Files.move(temp,target);
                return target;
            } finally {Files.deleteIfExists(temp);}
        }
    }
}
