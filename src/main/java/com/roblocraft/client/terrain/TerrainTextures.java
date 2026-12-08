package com.roblocraft.client.terrain;

import com.roblocraft.client.PartMaterials;
import com.roblocraft.luau.client.ClientHost;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.Terrain;
import com.roblocraft.roblox.SmoothGrid;
import com.roblocraft.terrain.TerrainTable;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import net.minecraft.client.Minecraft;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.EXTTextureFilterAnisotropic;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

final class TerrainTextures {
    static final int SIZE=512,LEVELS=10,ROWS=69,UNIT_ALBEDO=19,UNIT_SURFACE=20,UNIT_EMISSIVE=30;
    private static final String[] BANDS={"Top","Side","Bottom"};
    private static final long REFRESH_NANOS=250_000_000L;
    private static final float MAX_ANISOTROPY=8f,ORGANIC_DETILING=3.3f;
    private static final FloatBuffer ROW=BufferUtils.createFloatBuffer(ROWS*4),TINT=BufferUtils.createFloatBuffer(ROWS*4),BLEND=BufferUtils.createFloatBuffer(ROWS*4);
    private static final HashMap<String,Integer> LAYERS=new HashMap<>();
    private static final ArrayList<byte[][][]> DATA=new ArrayList<>();
    private static final HashMap<String,Integer> EMISSIVE_LAYERS=new HashMap<>();
    private static final ArrayList<byte[][]> EMISSIVE=new ArrayList<>();
    private static int albedo,surface,capacity,emissive;
    private static long lastRefresh;
    private static int generation;

    private TerrainTextures(){}

    static FloatBuffer rows(){return ROW;}
    static FloatBuffer tints(){return TINT;}
    static FloatBuffer blends(){return BLEND;}

    static float[] meanColor(int row){
        int layer=Math.round(ROW.get(row*4+3));
        if(layer<=0||layer>DATA.size())return new float[]{1f,1f,1f};
        byte[][] levels=DATA.get(layer-1)[0];
        byte[] last=levels[levels.length-1];
        float r=0,g=0,b=0;
        int count=last.length/4;
        for(int i=0;i<count;i++){r+=last[i*4]&255;g+=last[i*4+1]&255;b+=last[i*4+2]&255;}
        float scale=1f/(count*255f);
        return new float[]{r*scale,g*scale,b*scale};
    }

    static void reset(){
        generation++;
        LAYERS.clear();DATA.clear();EMISSIVE_LAYERS.clear();EMISSIVE.clear();
        if(albedo!=0){GL11.glDeleteTextures(albedo);GL11.glDeleteTextures(surface);}
        if(emissive!=0)GL11.glDeleteTextures(emissive);
        albedo=0;surface=0;capacity=0;emissive=0;lastRefresh=0;
    }

    static void refresh(long used,Terrain terrain){
        long now=System.nanoTime();
        if(albedo==0)allocate(8);
        if(now-lastRefresh<REFRESH_NANOS)return;
        lastRefresh=now;
        Instance service=ClientHost.materialService();
        boolean current=PartMaterials.use2022(service);
        for(int material=2;material<SmoothGrid.MATERIALS.length;material++){
            if((used>>material&1)==0)continue;
            String name=SmoothGrid.MATERIALS[material];
            TerrainTable.Entry entry=TerrainTable.entry(material,current);
            for(int band=0;band<3;band++){
                PartMaterials.TerrainSource source=PartMaterials.terrainSource(name,BANDS[band],service);
                boolean variant=source!=null&&source.variant();
                boolean hue=!current&&!variant;
                int layer=source==null?0:layer(source);
                TerrainTable.Face face=entry.face(band);
                int at=(material*3+band)*4;
                float tiling=source!=null&&source.studs()>0?1f/source.studs():face.tiling()*.25f;
                float detiling=variant?source.organic()?ORGANIC_DETILING:1f:face.detiling();
                ROW.put(at,tiling).put(at+1,1f/detiling).put(at+2,variant?0f:face.rotation()).put(at+3,layer);
                float[] blend=variant?TerrainTable.variantBlend():TerrainTable.blend(material,band,current);
                float blendX=1f/(blend[1]-blend[0]);
                Integer glow=source==null?null:EMISSIVE_LAYERS.get(source.key());
                BLEND.put(at,blendX).put(at+1,-blend[0]*blendX).put(at+2,blend[2]).put(at+3,glow==null?0f:glow+1f);
                tint(at,name,terrain,entry.baseColor(),hue);
            }
        }
    }

    private static void tint(int at,String name,Terrain terrain,int base,boolean hue){
        int index=java.util.Arrays.asList(SmoothGrid.COLOR_ORDER).indexOf(name);
        int color=terrain!=null?terrain.colorOf(name):index<0?base:SmoothGrid.DEFAULT_RGB[index];
        if(!hue){
            TINT.put(at,(color>>16&255)/255f).put(at+1,(color>>8&255)/255f).put(at+2,(color&255)/255f).put(at+3,1f);
            return;
        }
        float[] from=hsv(base),to=hsv(color);
        float value=ratio(to[2],from[2]),chroma=ratio(to[1],from[1])*value;
        double angle=(to[0]-from[0])*2*Math.PI;
        TINT.put(at,value).put(at+1,(float)(Math.cos(angle)*chroma)).put(at+2,(float)(Math.sin(angle)*chroma)).put(at+3,0f);
    }

    private static float ratio(float a,float b){
        float r=a/b;
        return Float.isNaN(r)?1f:Math.min(2f,Math.max(0f,r));
    }

    private static float[] hsv(int c){
        float r=(c>>16&255)/255f,g=(c>>8&255)/255f,b=(c&255)/255f,max=Math.max(r,Math.max(g,b)),delta=max-Math.min(r,Math.min(g,b));
        if(max<=0f||delta<=0f)return new float[]{0f,0f,max};
        float h=max==r?(g-b)/delta:max==g?(b-r)/delta+2f:(r-g)/delta+4f;
        return new float[]{(h<0f?h+6f:h)/6f,delta/max,max};
    }

    private static int layer(PartMaterials.TerrainSource source){
        Integer known=LAYERS.get(source.key());
        if(known!=null)return known;
        LAYERS.put(source.key(),0);
        int built=generation;
        try{
            com.roblocraft.luau.mc.FxAssets.EXECUTOR.execute(()->{
                try{
                    byte[][][] maps=PartMaterials.terrainLayer(source,SIZE);
                    Minecraft.getInstance().execute(()->{if(built==generation)store(source.key(),maps);});
                }catch(Exception failure){com.roblocraft.Roblocraft.LOGGER.warn("[Terrain] texture {} failed: {}",source.key(),failure.toString());}
            });
        }catch(java.util.concurrent.RejectedExecutionException full){LAYERS.remove(source.key());}
        return 0;
    }

    private static void store(String key,byte[][][] maps){
        if(DATA.size()+1>=capacity){
            allocate(capacity*2);
            for(int i=0;i<DATA.size();i++)write(i+1,DATA.get(i));
        }
        DATA.add(maps);
        int layer=DATA.size();
        write(layer,maps);
        LAYERS.put(key,layer);
        if(maps.length>2&&maps[2]!=null){
            EMISSIVE_LAYERS.put(key,EMISSIVE.size());
            EMISSIVE.add(maps[2]);
            int unit=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            if(emissive!=0)GL11.glDeleteTextures(emissive);
            emissive=create(EMISSIVE.size(),UNIT_EMISSIVE);
            for(int i=0;i<EMISSIVE.size();i++){
                int size=SIZE;
                byte[][] levels=EMISSIVE.get(i);
                for(int level=0;level<LEVELS&&level<levels.length;level++){
                    ByteBuffer buffer=MemoryUtil.memAlloc(levels[level].length);
                    buffer.put(levels[level]).flip();
                    GL12.glTexSubImage3D(GL30.GL_TEXTURE_2D_ARRAY,level,0,0,i,size,size,1,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,buffer);
                    MemoryUtil.memFree(buffer);
                    size=Math.max(1,size/2);
                }
            }
            GL13.glActiveTexture(unit);
        }
        lastRefresh=0;
    }

    private static void allocate(int layers){
        int unit=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0+UNIT_ALBEDO);
        if(albedo!=0){GL11.glDeleteTextures(albedo);GL11.glDeleteTextures(surface);}
        albedo=create(layers,UNIT_ALBEDO);
        surface=create(layers,UNIT_SURFACE);
        capacity=layers;
        GL13.glActiveTexture(unit);
        placeholder();
    }

    private static int create(int layers,int unit){
        GL13.glActiveTexture(GL13.GL_TEXTURE0+unit);
        int id=GL11.glGenTextures();
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY,id);
        int size=SIZE;
        for(int level=0;level<LEVELS;level++){
            GL12.glTexImage3D(GL30.GL_TEXTURE_2D_ARRAY,level,GL11.GL_RGBA8,size,size,layers,0,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,(ByteBuffer)null);
            size=Math.max(1,size/2);
        }
        GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY,GL12.GL_TEXTURE_BASE_LEVEL,0);
        GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY,GL12.GL_TEXTURE_MAX_LEVEL,LEVELS-1);
        GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
        GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY,GL11.GL_TEXTURE_WRAP_S,GL11.GL_REPEAT);
        GL11.glTexParameteri(GL30.GL_TEXTURE_2D_ARRAY,GL11.GL_TEXTURE_WRAP_T,GL11.GL_REPEAT);
        GL11.glTexParameterf(GL30.GL_TEXTURE_2D_ARRAY,GL14.GL_TEXTURE_LOD_BIAS,0f);
        if(GL.getCapabilities().GL_EXT_texture_filter_anisotropic)GL11.glTexParameterf(GL30.GL_TEXTURE_2D_ARRAY,EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT,Math.min(MAX_ANISOTROPY,GL11.glGetFloat(EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT)));
        return id;
    }

    private static void placeholder(){
        byte[][][] flat=new byte[2][LEVELS][];
        int size=SIZE;
        for(int level=0;level<LEVELS;level++){
            byte[] color=new byte[size*size*4],map=new byte[size*size*4];
            for(int i=0;i<size*size*4;i+=4){color[i]=(byte)128;color[i+1]=(byte)128;color[i+2]=(byte)128;color[i+3]=(byte)255;map[i]=(byte)128;map[i+1]=(byte)128;map[i+2]=(byte)128;map[i+3]=0;}
            flat[0][level]=color;flat[1][level]=map;
            size=Math.max(1,size/2);
        }
        write(0,flat);
    }

    private static void write(int layer,byte[][][] maps){
        int unit=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH,0);GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS,0);GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS,0);GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT,4);
        GL11.glPixelStorei(GL12.GL_UNPACK_IMAGE_HEIGHT,0);GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_IMAGES,0);
        ByteBuffer buffer=MemoryUtil.memAlloc(SIZE*SIZE*4);
        for(int kind=0;kind<2;kind++){
            GL13.glActiveTexture(GL13.GL_TEXTURE0+(kind==0?UNIT_ALBEDO:UNIT_SURFACE));
            GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY,kind==0?albedo:surface);
            int size=SIZE;
            for(int level=0;level<LEVELS&&level<maps[kind].length;level++){
                buffer.clear();
                buffer.put(maps[kind][level]).flip();
                GL12.glTexSubImage3D(GL30.GL_TEXTURE_2D_ARRAY,level,0,0,layer,size,size,1,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,buffer);
                size=Math.max(1,size/2);
            }
        }
        MemoryUtil.memFree(buffer);
        GL13.glActiveTexture(unit);
    }

    static void bind(){
        GL13.glActiveTexture(GL13.GL_TEXTURE0+UNIT_ALBEDO);
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY,albedo);
        GL13.glActiveTexture(GL13.GL_TEXTURE0+UNIT_SURFACE);
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY,surface);
        GL13.glActiveTexture(GL13.GL_TEXTURE0+UNIT_EMISSIVE);
        GL11.glBindTexture(GL30.GL_TEXTURE_2D_ARRAY,emissive);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
    }
}
