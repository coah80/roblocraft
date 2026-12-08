package com.roblocraft.client;

import com.mojang.blaze3d.platform.GlStateManager;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

public final class LightShadows {
    public static final int SIZE=2048,TILE=256,ROW=SIZE/TILE,TILES=ROW*ROW;
    private static final int MAX_FACES=6,REFRESH=1200,IDLE=120,STRIDE=20;
    private static final float NEAR=.02f,MAX_TAN=3.73f;
    private static final float[][][] CUBE={
        {{0,0,1},{0,1,0},{1,0,0}},{{0,0,-1},{0,1,0},{-1,0,0}},{{1,0,0},{0,0,1},{0,1,0}},
        {{-1,0,0},{0,0,1},{0,-1,0}},{{-1,0,0},{0,1,0},{0,0,1}},{{1,0,0},{0,1,0},{0,0,-1}}};
    private static final class Slot{int first,faces,rendered=Integer.MIN_VALUE,seen,at;long pose;double x,y,z,reach;float near;boolean dirty=true,nearDirty;}
    private static final HashMap<Object,Slot> SLOTS=new HashMap<>();
    private static final boolean[] TAKEN=new boolean[TILES];
    private static final Slot[] DUE=new Slot[MAX_FACES];
    private static final Matrix4f MATRIX=new Matrix4f();
    private static int frame;
    private LightShadows(){}
    public static int texture(){return PartShadows.localTexture();}
    public static void update(Vec3 camera,float[] lights,Object[] owners,int[] picks,int count){
        frame++;
        Arrays.sort(picks,0,count);
        int faces=0;
        boolean swept=false;
        for(int i=0;i<count;i++){
            int at=picks[i]&0xFFFFF;
            Object owner=owners[at];
            int base=at*STRIDE;
            boolean point=lights[base+8]==0&&lights[base+9]==0&&lights[base+10]==0;
            Slot slot=SLOTS.get(owner);
            if(slot==null||slot.faces!=(point?6:1)){
                if(slot!=null){release(slot);SLOTS.remove(owner);}
                int first=claim(point?6:1);
                for(int far=count-1;first<0&&far>i&&!swept;far--){
                    Slot other=SLOTS.remove(owners[picks[far]&0xFFFFF]);
                    if(other==null)continue;
                    release(other);
                    first=claim(point?6:1);
                }
                if(first<0){swept=true;lights[base+7]=-1;continue;}
                slot=new Slot();slot.first=first;slot.faces=point?6:1;SLOTS.put(owner,slot);
            }
            slot.seen=frame;slot.at=base;
            lights[base+7]=slot.first;
            float back=point?0:Math.max(lights[base+15],lights[base+19])/tangent(lights[base+11]);
            double x=camera.x+lights[base]-lights[base+8]*back,y=camera.y+lights[base+1]-lights[base+9]*back,z=camera.z+lights[base+2]-lights[base+10]*back;
            double reach=lights[base+3]+lights[base+15]+lights[base+19]+back;
            slot.near=NEAR+back;
            long pose=Math.round(x*16)*31+Math.round(y*16)*17+Math.round(z*16)*7+Math.round(reach*16)*5;
            for(int k=8;k<12;k++)pose=pose*131+Math.round(lights[base+k]*1024);
            if(pose!=slot.pose){slot.pose=pose;slot.dirty=true;}
            slot.x=x;slot.y=y;slot.z=z;slot.reach=reach;
            if(!slot.dirty&&!slot.nearDirty&&PartShadows.changedNear(x,y,z,reach))slot.nearDirty=true;
            if(slot.dirty||(slot.nearDirty&&frame-slot.rendered>=3)||frame-slot.rendered>=REFRESH)faces+=slot.faces;
        }
        for(Iterator<Map.Entry<Object,Slot>> it=SLOTS.entrySet().iterator();it.hasNext();){
            Slot slot=it.next().getValue();
            if(frame-slot.seen>IDLE){release(slot);it.remove();}
        }
        if(faces==0||!PartShadows.beginLocal())return;
        int budget=MAX_FACES,due=0;
        double x0=Double.MAX_VALUE,y0=x0,z0=x0,x1=-x0,y1=-x0,z1=-x0;
        for(int i=0;i<count&&budget>0;i++){
            int at=picks[i]&0xFFFFF;
            Slot slot=SLOTS.get(owners[at]);
            if(slot==null||slot.seen!=frame||(!slot.dirty&&!(slot.nearDirty&&frame-slot.rendered>=3)&&frame-slot.rendered<REFRESH))continue;
            DUE[due++]=slot;
            budget-=slot.faces;
            x0=Math.min(x0,slot.x-slot.reach);y0=Math.min(y0,slot.y-slot.reach);z0=Math.min(z0,slot.z-slot.reach);
            x1=Math.max(x1,slot.x+slot.reach);y1=Math.max(y1,slot.y+slot.reach);z1=Math.max(z1,slot.z+slot.reach);
        }
        PartShadows.narrowLocal(x0,y0,z0,x1,y1,z1);
        for(int i=0;i<due;i++){draw(DUE[i],lights);DUE[i]=null;}
        PartShadows.endLocal();
    }
    private static void draw(Slot slot,float[] lights){
        int base=slot.at;
        float far=2*(float)slot.reach;
        float a=(far+slot.near)/(far-slot.near),b=-2*far*slot.near/(far-slot.near);
        PartShadows.gatherLocal(slot.x,slot.y,slot.z,far*.5f);
        for(int face=0;face<slot.faces;face++){
            int tile=slot.first+face;
            float rx,ry,rz,ux,uy,uz,dx,dy,dz,scale=1;
            if(slot.faces==6){
                float[][] c=CUBE[face];
                rx=c[0][0];ry=c[0][1];rz=c[0][2];ux=c[1][0];uy=c[1][1];uz=c[1][2];dx=c[2][0];dy=c[2][1];dz=c[2][2];
            }else{
                rx=lights[base+12];ry=lights[base+13];rz=lights[base+14];ux=lights[base+16];uy=lights[base+17];uz=lights[base+18];dx=lights[base+8];dy=lights[base+9];dz=lights[base+10];
                float cos=lights[base+11];
                scale=1/tangent(cos);
            }
            MATRIX.set(rx*scale,ux*scale,a*dx,dx,ry*scale,uy*scale,a*dy,dy,rz*scale,uz*scale,a*dz,dz,0,0,b,0);
            int x=(tile%ROW)*TILE,y=(tile/ROW)*TILE;
            GlStateManager._viewport(x,y,TILE,TILE);
            GlStateManager._scissorBox(x,y,TILE,TILE);
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            PartShadows.drawLocal(MATRIX,dx,dy,dz);
        }
        slot.rendered=frame;slot.dirty=false;slot.nearDirty=false;
    }
    public static float tangent(float cos){
        if(cos<=.26f)return MAX_TAN;
        return Math.min((float)Math.sqrt(Math.max(1-cos*cos,1e-6f))/cos,MAX_TAN);
    }
    private static int claim(int faces){
        for(int first=0;first+faces<=TILES;first++){
            boolean free=true;
            for(int k=0;k<faces;k++)if(TAKEN[first+k]){free=false;break;}
            if(!free)continue;
            for(int k=0;k<faces;k++)TAKEN[first+k]=true;
            return first;
        }
        return -1;
    }
    private static void release(Slot slot){for(int k=0;k<slot.faces;k++)TAKEN[slot.first+k]=false;}
    static void reset(){SLOTS.clear();Arrays.fill(TAKEN,false);}
}
