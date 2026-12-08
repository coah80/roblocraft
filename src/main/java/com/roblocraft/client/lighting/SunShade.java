package com.roblocraft.client.lighting;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

/**
 * The sun visibility of the Roblox light grid (LightGrid.cpp 939-1000: the light direction swept through occupancy, 4 stud cells, trilinear soft edges) for the Minecraft world:
 * a few rays from a point towards the sun or moon through the blocks, so walls and trees cast their shade onto Roblox things whatever the sky light says.
 * The result rides in the high bits of the packed light (bits 24-30) and rbx_part multiplies it into the sun term, next to the sky light visibility.
 */
public final class SunShade {
    private static final float REACH=24f,STEP=.6f,SPREAD=.35f;
    private static final int LIFETIME=10,BUDGET=48;
    private static final Long2LongOpenHashMap CACHE=new Long2LongOpenHashMap();
    private static final BlockPos.MutableBlockPos CURSOR=new BlockPos.MutableBlockPos();
    private static final Vector3f U=new Vector3f(),V=new Vector3f();
    private static int spent;
    private static long frame;
    private SunShade(){}
    public static boolean unlimited;
    private static boolean deferred;
    public static boolean takeDeferred(){boolean value=deferred;deferred=false;return value;}
    public static void frame(long gameTime) {
        spent=0;frame=gameTime;
        if(CACHE.size()>4096)CACHE.clear();
    }
    /** The packed light with this point's sun visibility added (1 means unlit, 127 fully lit; 0 means not computed). */
    public static int apply(int packed,Level level,double x,double y,double z) {
        return packed&0x00ffffff|code(level,x,y,z)<<24;
    }
    private static int code(Level level,double x,double y,double z) {
        long key=BlockPos.asLong(net.minecraft.util.Mth.floor(x),net.minecraft.util.Mth.floor(y),net.minecraft.util.Mth.floor(z));
        long entry=CACHE.getOrDefault(key,-1L);
        if(entry!=-1&&(entry>>8)>frame)return (int)(entry&255);
        if(!unlimited&&spent>=BUDGET&&entry!=-1)return (int)(entry&255);
        if(!unlimited&&spent>=BUDGET){deferred=true;return 127;}
        spent++;
        int value=1+Math.round(visibility(level,x,y,z)*126);
        CACHE.put(key,(frame+LIFETIME)<<8|value);
        return value;
    }
    private static float visibility(Level level,double x,double y,double z) {
        Vector3f light=RbxLighting.LIGHT;
        if(light.y<-.05f)return 0;
        if(com.roblocraft.client.terrain.TerrainClient.hidesBlocks())return 1;
        U.set(light).cross(0,1,0);if(U.lengthSquared()<1e-4f)U.set(1,0,0);U.normalize();V.set(light).cross(U);
        float total=ray(level,x,y,z,0,0)+ray(level,x,y,z,SPREAD,SPREAD)+ray(level,x,y,z,-SPREAD,SPREAD)+ray(level,x,y,z,SPREAD,-SPREAD)+ray(level,x,y,z,-SPREAD,-SPREAD);
        return total/5;
    }
    private static float ray(Level level,double x,double y,double z,float a,float b) {
        Vector3f light=RbxLighting.LIGHT;
        double ox=x+U.x*a+V.x*b+light.x*.7,oy=y+U.y*a+V.y*b+light.y*.7,oz=z+U.z*a+V.z*b+light.z*.7;
        float clear=1;
        int top=level.getMaxBuildHeight();
        for(float s=0;s<REACH;s+=STEP) {
            double py=oy+light.y*s;
            if(py>=top)break;
            CURSOR.set(net.minecraft.util.Mth.floor(ox+light.x*s),net.minecraft.util.Mth.floor(py),net.minecraft.util.Mth.floor(oz+light.z*s));
            var state=level.getBlockState(CURSOR);
            if(state.isAir())continue;
            if(state.isSolidRender(level,CURSOR))return 0;
            if(state.is(BlockTags.LEAVES))clear*=.8f;
            if(clear<.05f)return 0;
        }
        return clear;
    }
}
