package com.roblocraft.client.terrain;

import com.roblocraft.luau.env.Terrain;
import com.roblocraft.luau.env.types.RbxColor3;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.EXTTextureFilterAnisotropic;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

final class TerrainWater {
    static final int UNIT_NORMALS=24,UNIT_COLOR=25,UNIT_DEPTH=26;
    private static final int FRAMES=25,SIZE=256;
    private static final double TWO_PI=6.283185307179586;
    private static final RbxColor3 DEFAULT_COLOR=new RbxColor3(12/255f,84/255f,92/255f);
    private static int texture;
    private static boolean requested,ready;
    private static double phase;
    private static long last;
    static float frequency,wavePhase,waveSize,lerp,frameA,frameB,red,green,blue,slope,offset,reflectance;

    private TerrainWater(){}

    static boolean ready(){
        if(ready)return true;
        if(!requested)request();
        return false;
    }

    static void reset(){
        if(texture!=0)GL11.glDeleteTextures(texture);
        texture=0;ready=false;requested=false;phase=0;last=0;
    }

    static void bind(){
        GL13.glActiveTexture(GL13.GL_TEXTURE0+UNIT_NORMALS);
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY,texture);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
    }

    static void update(Terrain terrain){
        long now=System.nanoTime();
        double dt=last==0?0:Math.min((now-last)/1e9,.25);
        last=now;
        RbxColor3 color=terrain==null?DEFAULT_COLOR:terrain.waterColor();
        double transparency=terrain==null?.3:terrain.waterTransparency(),size=terrain==null?.15:terrain.waterWaveSize(),speed=terrain==null?10:terrain.waterWaveSpeed();
        reflectance=terrain==null?1f:(float)terrain.waterReflectance();
        phase+=speed*dt;
        frequency=(float)(TWO_PI/Math.max(.001,Math.sqrt(Math.max(size,0))*85));
        wavePhase=(float)((phase*frequency)%TWO_PI);
        waveSize=(float)size;
        double frame=(phase/10%2)*.5*24;
        double whole=Math.floor(frame);
        lerp=(float)(frame-whole);
        frameA=(int)whole%FRAMES;
        frameB=((int)whole+1)%FRAMES;
        red=color.r*color.r;green=color.g*color.g;blue=color.b*color.b;
        double range=transparency*1990+10;
        slope=(float)(transparency/range);
        offset=(float)(1-transparency);
    }

    private static void request(){
        requested=true;
        try{
            com.roblocraft.luau.mc.FxAssets.EXECUTOR.execute(()->{
                try{
                    var assets=com.roblocraft.client.LuauFxClient.assets();
                    byte[][] frames=new byte[FRAMES][];
                    for(int i=0;i<FRAMES;i++)frames[i]=pixels(com.roblocraft.roblox.AvatarPipeline.image(assets.builtinTexture(String.format("water/normal_%02d.dds",i+1))));
                    Minecraft.getInstance().execute(()->store(frames));
                }catch(Exception failure){com.roblocraft.Roblocraft.LOGGER.warn("[Terrain] water normals failed: {}",failure.toString());}
            });
        }catch(java.util.concurrent.RejectedExecutionException full){requested=false;}
    }

    private static byte[] pixels(BufferedImage image){
        byte[] out=new byte[SIZE*SIZE*4];
        for(int y=0;y<SIZE;y++)for(int x=0;x<SIZE;x++){
            int c=image.getRGB(x*image.getWidth()/SIZE,y*image.getHeight()/SIZE),i=(x+y*SIZE)*4;
            out[i]=(byte)(c>>16);out[i+1]=(byte)(c>>8);out[i+2]=(byte)c;out[i+3]=(byte)(c>>>24);
        }
        return out;
    }

    private static void store(byte[][] frames){
        int unit=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0+UNIT_NORMALS);
        texture=GL11.glGenTextures();
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY,texture);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH,0);GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS,0);GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS,0);GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT,4);
        GL11.glPixelStorei(GL12.GL_UNPACK_IMAGE_HEIGHT,0);GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_IMAGES,0);
        GL12.glTexImage3D(GL30.GL_TEXTURE_2D_ARRAY,0,GL11.GL_RGBA8,SIZE,SIZE,FRAMES,0,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,(ByteBuffer)null);
        ByteBuffer buffer=MemoryUtil.memAlloc(SIZE*SIZE*4);
        for(int i=0;i<FRAMES;i++){
            buffer.clear();
            buffer.put(frames[i]).flip();
            GL12.glTexSubImage3D(GL30.GL_TEXTURE_2D_ARRAY,0,0,0,i,SIZE,SIZE,1,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,buffer);
        }
        MemoryUtil.memFree(buffer);
        GL30.glGenerateMipmap(GL30.GL_TEXTURE_2D_ARRAY);
        GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY,GL11.GL_TEXTURE_WRAP_S,GL11.GL_REPEAT);
        GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY,GL11.GL_TEXTURE_WRAP_T,GL11.GL_REPEAT);
        if(GL.getCapabilities().GL_EXT_texture_filter_anisotropic)GL11.glTexParameterf(GL30.GL_TEXTURE_2D_ARRAY,EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT,Math.min(8f,GL11.glGetFloat(EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT)));
        GL13.glActiveTexture(unit);
        ready=true;
    }
}
