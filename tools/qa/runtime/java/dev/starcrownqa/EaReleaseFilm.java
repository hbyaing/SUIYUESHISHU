package dev.starcrownqa;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.StandardOpenOption;
import net.minecraft.client.Minecraft;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Optional lossless GPU readback for the isolated demonstration, never included in the mod. */
final class EaReleaseFilm {
    private static FileChannel stream;
    private static PrintWriter times;
    private static ByteBuffer pixels;
    private static int frame;
    private static double last=-1;
    private static final double INTERVAL=Boolean.getBoolean("holy.duel")?.12:.31;
    private EaReleaseFilm() {}

    static boolean capture(Minecraft mc,double worldTime,float age,long release){
        if(worldTime<last+INTERVAL || frame>=1260)return false;
        last=worldTime;
        try{
            var target=mc.getMainRenderTarget();
            if(stream==null){
                var root=mc.gameDirectory.toPath();
                stream=FileChannel.open(root.resolve("cast.rgba"),StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
                pixels=BufferUtils.createByteBuffer(target.width*target.height*4);
                times=new PrintWriter(root.resolve("frames.txt").toFile());
                times.println(target.width+" "+target.height);
            }
            int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            try{
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,target.frameBufferId);
                pixels.clear();
                GL11.glReadPixels(0,0,target.width,target.height,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,pixels);
            }finally{GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);}
            while(pixels.hasRemaining())stream.write(pixels);
            times.println(frame+" "+worldTime+" "+age+" "+release+" "+GL11.glGetError());
            if((++frame&31)==0)times.flush();
            return true;
        }catch(IOException e){throw new IllegalStateException(e);}
    }

    static void close(){
        if(stream==null)return;
        times.close();
        try{stream.close();}catch(IOException e){throw new IllegalStateException(e);}
    }
}
