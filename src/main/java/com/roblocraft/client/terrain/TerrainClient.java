package com.roblocraft.client.terrain;

import com.roblocraft.client.PartMaterials;
import com.roblocraft.luau.client.ClientHost;
import com.roblocraft.luau.client.VisualLighting;
import com.roblocraft.terrain.TerrainGrid;
import com.roblocraft.terrain.TerrainMesher;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.PriorityQueue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

public final class TerrainClient {
    public static final TerrainGrid GRID=TerrainGrid.CLIENT;
    private static final int WORKERS=2,BATCH=8,MAX_UPLOAD=16<<20;
    private static final long MAX_GPU=1500L<<20;

    static final class Section {
        final int cx,cy,cz;
        int vao,vbo,count,waterVao,waterVbo,waterCount;
        float[] grass;
        int grassVao,grassVbo,grassCount,grassVersion,grassBuilt,grassHiresVao,grassHiresVbo,grassHiresCount,grassHiresBuilt;
        boolean grassBusy,grassHiresBusy;
        Section(int cx,int cy,int cz){this.cx=cx;this.cy=cy;this.cz=cz;}
    }
    private record Done(long key,int cx,int cy,int cz,TerrainMesher.Mesh mesh,int generation){}

    static final HashMap<Long,Section> SECTIONS=new HashMap<>();
    private static final HashSet<Long> REMESH=new HashSet<>();
    private static final ConcurrentLinkedQueue<Done> DONE=new ConcurrentLinkedQueue<>();
    private static final AtomicInteger RUNNING=new AtomicInteger();
    private static final ThreadLocal<TerrainMesher.Work> WORK=ThreadLocal.withInitial(TerrainMesher.Work::new);
    private static final ExecutorService WORKER=Executors.newFixedThreadPool(WORKERS,task->{Thread thread=new Thread(task,"Roblocraft Terrain Mesher");thread.setDaemon(true);thread.setPriority(Thread.MIN_PRIORITY+1);return thread;});
    private static final ExecutorService DECODER=Executors.newSingleThreadExecutor(task->{Thread thread=new Thread(task,"Roblocraft Terrain Decoder");thread.setDaemon(true);return thread;});
    private static volatile int generation;
    private static volatile boolean hide;
    private static boolean current=true;
    private static long gpuBytes;
    private static int shapeVersion;

    private TerrainClient(){}

    public static boolean hidesBlocks(){return hide;}
    public static int shapeVersion(){return shapeVersion;}

    public static void receive(byte[] data){
        DECODER.execute(()->{
            try{GRID.decode(data);}
            catch(java.io.IOException|RuntimeException failure){com.roblocraft.Roblocraft.LOGGER.warn("[Terrain] bad chunk message",failure);}
        });
    }

    public static void reset(){
        generation++;
        DECODER.execute(GRID::reset);
        REMESH.clear();
        DONE.clear();
        for(Section s:SECTIONS.values())delete(s);
        SECTIONS.clear();
        gpuBytes=0;
        hide=false;
        TerrainTextures.reset();
        TerrainWater.reset();
    }

    static void tick(Vec3 camera){
        hide=VisualLighting.placeMaterials()&&GRID.any();
        if(!hide&&SECTIONS.isEmpty())return;
        boolean wanted=PartMaterials.use2022(ClientHost.materialService());
        if(wanted!=current){
            current=wanted;
            for(long key:SECTIONS.keySet())REMESH.add(key);
            for(TerrainGrid.Chunk c:GRID.chunks())REMESH.add(TerrainGrid.key(c.cx,c.cy,c.cz));
        }
        if(GRID.hasDirty())for(long key:GRID.drainDirty()){
            int cx=TerrainGrid.keyX(key),cy=TerrainGrid.keyY(key),cz=TerrainGrid.keyZ(key);
            for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++)REMESH.add(TerrainGrid.key(cx+dx,cy+dy,cz+dz));
        }
        schedule(camera);
        upload();
    }

    private static void schedule(Vec3 camera){
        if(REMESH.isEmpty()||RUNNING.get()>=WORKERS)return;
        double scale=TerrainGrid.SIZE*1.44,half=scale/2;
        record Near(long key,double distance){}
        PriorityQueue<Near> farthest=new PriorityQueue<>((a,b)->Double.compare(b.distance(),a.distance()));
        int room=(WORKERS-RUNNING.get())*BATCH;
        for(long key:REMESH){
            double dx=TerrainGrid.keyX(key)*scale+half-camera.x,dy=TerrainGrid.keyY(key)*scale+half-camera.y,dz=TerrainGrid.keyZ(key)*scale+half-camera.z,distance=dx*dx+dy*dy+dz*dz;
            if(farthest.size()<room)farthest.add(new Near(key,distance));
            else if(distance<farthest.peek().distance()){farthest.poll();farthest.add(new Near(key,distance));}
        }
        ArrayList<Long> keys=new ArrayList<>(farthest.size());
        for(Near near:farthest)keys.add(near.key());
        for(long key:keys)REMESH.remove(key);
        int built=generation;
        boolean table=current;
        for(int start=0;start<keys.size();start+=BATCH){
            var part=keys.subList(start,Math.min(keys.size(),start+BATCH));
            RUNNING.incrementAndGet();
            WORKER.execute(()->{
                try{
                    TerrainMesher.Work work=WORK.get();
                    for(long key:part){
                        int cx=TerrainGrid.keyX(key),cy=TerrainGrid.keyY(key),cz=TerrainGrid.keyZ(key);
                        DONE.add(new Done(key,cx,cy,cz,TerrainMesher.mesh(GRID,cx,cy,cz,table,work),built));
                    }
                }catch(Throwable failure){com.roblocraft.Roblocraft.LOGGER.warn("[Terrain] mesh failed",failure);}
                finally{RUNNING.decrementAndGet();}
            });
        }
    }

    private static void upload(){
        int budget=MAX_UPLOAD;
        Done done;
        boolean changed=false;
        int oldVao=-1,oldArray=0;
        while(budget>0&&(done=DONE.poll())!=null){
            if(done.generation()!=generation)continue;
            if(oldVao<0){oldVao=GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);oldArray=GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);}
            budget-=done.mesh().solid().length+done.mesh().water().length+256;
            Section section=SECTIONS.get(done.key());
            if(done.mesh().empty()){
                if(section!=null){delete(section);SECTIONS.remove(done.key());changed=true;}
                continue;
            }
            if(section==null){section=new Section(done.cx(),done.cy(),done.cz());SECTIONS.put(done.key(),section);}
            gpuBytes-=(section.count+section.waterCount)*(long)TerrainMesher.CORNER;
            section.count=done.mesh().solid().length/TerrainMesher.CORNER;
            section.waterCount=done.mesh().water().length/TerrainMesher.CORNER;
            gpuBytes+=(section.count+section.waterCount)*(long)TerrainMesher.CORNER;
            if(section.vao==0&&section.count>0){section.vao=GL30.glGenVertexArrays();section.vbo=GL15.glGenBuffers();attributes(section.vao,section.vbo);}
            if(section.waterVao==0&&section.waterCount>0){section.waterVao=GL30.glGenVertexArrays();section.waterVbo=GL15.glGenBuffers();attributes(section.waterVao,section.waterVbo);}
            if(section.vbo!=0)store(section.vbo,done.mesh().solid());
            if(section.waterVbo!=0)store(section.waterVbo,done.mesh().water());
            section.grass=done.mesh().grass();
            section.grassVersion+=64;
            changed=true;
        }
        if(oldVao>=0){GL30.glBindVertexArray(oldVao);GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,oldArray);}
        if(changed)shapeVersion++;
    }

    private static void attributes(int vao,int vbo){
        GL30.glBindVertexArray(vao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,vbo);
        int stride=TerrainMesher.CORNER;
        GL20.glEnableVertexAttribArray(0);GL20.glVertexAttribPointer(0,4,GL11.GL_SHORT,false,stride,0L);
        GL20.glEnableVertexAttribArray(1);GL20.glVertexAttribPointer(1,4,GL11.GL_UNSIGNED_BYTE,false,stride,8L);
        GL20.glEnableVertexAttribArray(2);GL20.glVertexAttribPointer(2,4,GL11.GL_UNSIGNED_BYTE,false,stride,12L);
        GL20.glEnableVertexAttribArray(3);GL20.glVertexAttribPointer(3,4,GL11.GL_UNSIGNED_BYTE,false,stride,16L);
    }

    private static void store(int vbo,byte[] data){
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,vbo);
        if(data.length==0){GL15.glBufferData(GL15.GL_ARRAY_BUFFER,0L,GL15.GL_STATIC_DRAW);return;}
        ByteBuffer buffer=MemoryUtil.memAlloc(data.length);
        buffer.put(data).flip();
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER,buffer,GL15.GL_STATIC_DRAW);
        MemoryUtil.memFree(buffer);
    }

    static void submit(Runnable task){WORKER.execute(task);}

    private static void delete(Section s){
        TerrainGrass.remove(s);
        s.grass=null;
        if(s.vao!=0){GL30.glDeleteVertexArrays(s.vao);GL15.glDeleteBuffers(s.vbo);}
        if(s.waterVao!=0){GL30.glDeleteVertexArrays(s.waterVao);GL15.glDeleteBuffers(s.waterVbo);}
        gpuBytes-=(s.count+s.waterCount)*(long)TerrainMesher.CORNER;
        s.vao=0;s.vbo=0;s.waterVao=0;s.waterVbo=0;s.count=0;s.waterCount=0;
    }
}
