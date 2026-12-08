package com.roblocraft.client;

import com.roblocraft.client.lighting.PlaceLight;
import com.roblocraft.client.lighting.RbxRender;
import com.roblocraft.luau.client.ClientHost;
import com.roblocraft.luau.client.NpcClient;
import com.roblocraft.luau.client.VisualLighting;
import com.roblocraft.parts.PhysicsPartEntity;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

public final class PartSkylight {
    private static final int N=64,LAYER=N*N,CELLS=LAYER*N,SNAP=8,SLICES=8,RESHAPE=4,UNIT=12,MAX_SPLIT=256,MAX_SPAN=64,MAX_TRIANGLES=60000,MAX_CACHED=4_000_000;
    private static final float CELL=1.44f,SIZE=N*CELL,WALL=.7f,EDGE=.0025f,LEAST=.004f;
    private static final long GAP=120_000_000L,REST=4;
    private static final float[][] KERNEL={{.00962f,.00315f,.0034f,.00315f,.00962f},{.00315f,.11502f,.11566f,.11502f,.00315f},{.0034f,.11566f,0f,.11566f,.0034f},{.00315f,.11502f,.11566f,.11502f,.00315f},{.00962f,.00315f,.0034f,.00315f,.00962f}};
    private static final int[] TAP_X=new int[24],TAP_Z=new int[24],TAP_AT=new int[24];
    private static final float[] TAP_WEIGHT=new float[24];
    static {
        int t=0;
        for(int z=-2;z<=2;z++)for(int x=-2;x<=2;x++){
            float weight=KERNEL[z+2][x+2];
            if(weight<=0)continue;
            TAP_X[t]=x;TAP_Z[t]=z;TAP_AT[t]=z*N+x;TAP_WEIGHT[t]=weight;t++;
        }
    }
    private static final double[] FOCUS=new double[3];
    private static final Vector3d POSITION=new Vector3d();
    private static final Quaternionf ROTATION=new Quaternionf();
    private static final NpcClient.ShadowShape SHAPE=new NpcClient.ShadowShape();
    private static final HashMap<String,float[]> UNITS=new HashMap<>();
    private static final ExecutorService WORKER=Executors.newSingleThreadExecutor(task->{Thread thread=new Thread(task,"Roblocraft Skylight");thread.setDaemon(true);thread.setPriority(Thread.MIN_PRIORITY+1);return thread;});

    private static final class Track {
        int version=-1;
        float keep,sx,sy,sz,ox,oy,oz,reach;
        float[] vertices;
        int stride;
        Item item;
    }
    private static final class Item {
        final double px,py,pz,x,y,z;
        final float qx,qy,qz,qw,sx,sy,sz,ox,oy,oz,keep,reach;
        final float[] vertices;
        final int stride;
        int[] cells;
        float[] values;
        int baseX,baseY,baseZ;
        boolean clipped;
        Item(Track t,double px,double py,double pz,Quaternionf q){
            this.px=px;this.py=py;this.pz=pz;qx=q.x;qy=q.y;qz=q.z;qw=q.w;
            sx=t.sx;sy=t.sy;sz=t.sz;ox=t.ox;oy=t.oy;oz=t.oz;keep=t.keep;reach=t.reach;vertices=t.vertices;stride=t.stride;
            float tx=2*(qy*oz-qz*oy),ty=2*(qz*ox-qx*oz),tz=2*(qx*oy-qy*ox);
            x=px+ox+qw*tx+qy*tz-qz*ty;y=py+oy+qw*ty+qz*tx-qx*tz;z=pz+oz+qw*tz+qx*ty-qy*tx;
        }
        boolean same(Track t,Vector3d p,Quaternionf q){
            return vertices==t.vertices&&keep==t.keep&&sx==t.sx&&sy==t.sy&&sz==t.sz&&ox==t.ox&&oy==t.oy&&oz==t.oz
                &&Math.abs(px-p.x)<1e-3&&Math.abs(py-p.y)<1e-3&&Math.abs(pz-p.z)<1e-3
                &&Math.abs(qx-q.x)<1e-4f&&Math.abs(qy-q.y)<1e-4f&&Math.abs(qz-q.z)<1e-4f&&Math.abs(qw-q.w)<1e-4f;
        }
    }
    private record Result(byte[] data,int ox,int oy,int oz,int generation){}

    private static Object level;
    private static int tick,lastLive,originX,originY,originZ,texture,program,generation;
    private static boolean dirty=true,active,hasData;
    private static long lastBuild;
    private static volatile boolean running;
    private static volatile long buildNanos;
    private static volatile Result finished;
    private static volatile byte[] spare;
    private static volatile float[] box;
    private static double shownX,shownY,shownZ;
    private static float cameraX,cameraY,cameraZ;
    private static ByteBuffer pixels;
    private static float[] occupied,sky,passed,below,scratch;
    private static byte[] terrainMaterial,terrainOccupancy,terrainWater;
    private static int lastTerrain;
    private static final float[] FRACTION_X=new float[N],FRACTION_Z=new float[N],MATRIX=new float[9];
    private static int[] touched=new int[4096];
    private static final ArrayDeque<Item> CACHE=new ArrayDeque<>();
    private static long cached;

    private PartSkylight(){}
    public static void initialize(){WorldRenderEvents.START.register(PartSkylight::prepare);}
    public static void uniforms(ShaderInstance shader){
        int id=shader.getId();
        if(id!=program){
            program=id;
            int location=GL20.glGetUniformLocation(id,"RbxSkyMap");
            if(location>=0){int old=GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);GL20.glUseProgram(id);GL20.glUniform1i(location,UNIT);GL20.glUseProgram(old);}
        }
        shader.safeGetUniform("RbxSkyOn").set(active?1f:0f);
        shader.safeGetUniform("RbxGridBias").set(6*.36f);
        shader.safeGetUniform("RbxSkyOrigin").set(cameraX,cameraY,cameraZ);
        shader.safeGetUniform("RbxSkyScale").set(1f/SIZE);
        if(!active)return;
        GL13.glActiveTexture(GL13.GL_TEXTURE0+UNIT);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D,texture);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
    }
    private static void prepare(WorldRenderContext context){
        active=false;
        var mc=Minecraft.getInstance();
        if(level!=mc.level){level=mc.level;hasData=false;dirty=true;generation++;finished=null;lastLive=0;}
        if(mc.level==null||!VisualLighting.placeMaterials()||!RbxRender.ready())return;
        PartMaterials.watch(ClientHost.materialService());
        if(!PlaceLight.castsShadows())return;
        var renderer=PhysicsPartRenderer.instance();
        if(renderer==null)return;
        if(box==null)box=unit("Normal");
        var camera=context.camera().getPosition();
        if(!NpcClient.shadowFocus(FOCUS)){FOCUS[0]=camera.x;FOCUS[1]=camera.y;FOCUS[2]=camera.z;}
        int ox=snap(FOCUS[0]),oy=snap(FOCUS[1]),oz=snap(FOCUS[2]);
        if(ox!=originX||oy!=originY||oz!=originZ){originX=ox;originY=oy;originZ=oz;dirty=true;}
        scan(renderer,context.tickCounter().getGameTimeDeltaPartialTick(false));
        long now=System.nanoTime();
        if(dirty&&!running&&now-lastBuild>=Math.max(GAP,buildNanos*REST))start(now);
        Result ready=finished;
        if(ready!=null){
            finished=null;
            if(ready.generation==generation){upload(ready);shownX=ready.ox*(double)CELL;shownY=ready.oy*(double)CELL;shownZ=ready.oz*(double)CELL;hasData=true;}
            spare=ready.data;
        }
        if(!hasData)return;
        active=true;
        cameraX=(float)(shownX-camera.x);cameraY=(float)(shownY-camera.y);cameraZ=(float)(shownZ-camera.z);
    }
    private static int snap(double position){return Math.floorDiv((int)Math.floor(position/CELL)-N/2+SNAP/2,SNAP)*SNAP;}
    private static boolean overlaps(double x,double y,double z,float reach){
        double lowX=originX*(double)CELL,lowY=originY*(double)CELL,lowZ=originZ*(double)CELL;
        return x+reach>lowX&&x-reach<lowX+SIZE&&y+reach>lowY&&y-reach<lowY+SIZE&&z+reach>lowZ&&z-reach<lowZ+SIZE;
    }
    private static boolean overlaps(Item item){return overlaps(item.x,item.y,item.z,item.reach);}
    private static void scan(PhysicsPartRenderer renderer,float partial){
        tick++;
        long frame=PhysicsPartRenderer.frameStamp();
        var parts=ClientEntities.parts();
        int count=parts.size(),slices=Math.max(32,count/500);
        var loose=ClientEntities.dynamicParts();
        for(int i=0,n=loose.size();i<n;i++){
            var part=loose.get(i);
            if(!(part.clientSky instanceof Track track)||track.version!=part.dataVersion)scan(part,1,slices,renderer,partial,frame);
        }
        for(int i=Math.floorMod(-tick,slices);i<count;i+=slices)scan(parts.get(i),i+tick,slices,renderer,partial,frame);
        if(count!=lastLive){lastLive=count;dirty=true;}
        int terrainVersion=com.roblocraft.client.terrain.TerrainClient.GRID.version();
        if(terrainVersion!=lastTerrain){lastTerrain=terrainVersion;dirty=true;}
    }
    private static void scan(PhysicsPartEntity part,int phase,int slices,PhysicsPartRenderer renderer,float partial,long frame){
        if(part.isRemoved())return;
        Track track=(Track)part.clientSky;
        var look=ClientParts.of(part);
        if(part.clientStatic!=null&&track!=null&&track.version==part.dataVersion&&(track.item!=null||track.keep<=0)&&look==null)return;
        boolean changed=track==null;
        if(changed){track=new Track();part.clientSky=track;}
        changed|=track.version!=part.dataVersion;
        if(!changed&&phase%slices!=0)return;
        boolean slow=phase%(slices*(part.clientStatic!=null?RESHAPE*4:RESHAPE))==0,near=overlaps(part.getX(),part.getY(),part.getZ(),track.reach);
        if(!changed&&!near&&!slow)return;
        if(changed||look!=null||(part.clientStatic==null&&slow))reshape(part,track,renderer,look,near);
        if(track.keep<=0){
            if(track.item!=null){if(overlaps(track.item))dirty=true;track.item=null;}
            return;
        }
        if(part.clientStatic!=null&&track.item!=null&&!changed&&look==null)return;
        part.interpolate(partial,frame,POSITION,ROTATION);
        if(look!=null&&(look.mask&1)!=0){POSITION.set(look.x,look.y,look.z);ROTATION.set(look.rotation);}
        Item item=track.item;
        if(item!=null&&item.same(track,POSITION,ROTATION))return;
        boolean was=item!=null&&overlaps(item);
        track.item=new Item(track,POSITION.x,POSITION.y,POSITION.z,ROTATION);
        if(was||overlaps(track.item))dirty=true;
    }
    private static void reshape(PhysicsPartEntity part,Track track,PhysicsPartRenderer renderer,ClientParts.Look look,boolean near){
        var visual=renderer.instanceVisual(part);
        float bx=visual.sx,by=visual.sy,bz=visual.sz,transparency=visual.transparency;
        if(look!=null){
            if((look.mask&2)!=0){bx=look.sx;by=look.sy;bz=look.sz;}
            if((look.mask&8)!=0)transparency=look.transparency;
        }
        track.version=part.dataVersion;
        NpcClient.shadowShape(part,bx,by,bz,near,SHAPE);
        track.reach=.87f*Math.max(Math.abs(SHAPE.sizeX),Math.max(Math.abs(SHAPE.sizeY),Math.abs(SHAPE.sizeZ)))+Math.abs(SHAPE.ox)+Math.abs(SHAPE.oy)+Math.abs(SHAPE.oz);
        if(!SHAPE.casts||transparency>=.999f||NpcClient.characterPart(part)){track.keep=0;return;}
        track.keep=1-transparency;
        track.sx=SHAPE.sx;track.sy=SHAPE.sy;track.sz=SHAPE.sz;track.ox=SHAPE.ox;track.oy=SHAPE.oy;track.oz=SHAPE.oz;
        track.vertices=SHAPE.vertices!=null?SHAPE.vertices:unit(SHAPE.shape);
        track.stride=SHAPE.vertices!=null?SHAPE.stride:3;
        if(track.vertices==box)track.vertices=null;
    }
    private static float[] unit(String name){
        var faces=com.roblocraft.f3x.F3xGeometry.faces(name);
        if(box!=null&&faces==com.roblocraft.f3x.F3xGeometry.faces("Normal"))return box;
        float[] known=UNITS.get(name);
        if(known!=null)return known;
        int count=0;
        for(var face:faces)count+=Math.max(0,face.points().length-2)*9;
        float[] data=new float[count];
        int at=0;
        for(var face:faces){
            float[][] p=face.points();
            for(int i=1;i+1<p.length;i++)for(float[] corner:new float[][]{p[0],p[i],p[i+1]}){data[at++]=corner[0];data[at++]=corner[1];data[at++]=corner[2];}
        }
        UNITS.put(name,data);
        return data;
    }
    private static void start(long now){
        ArrayList<Item> items=new ArrayList<>();
        for(PhysicsPartEntity part:ClientEntities.parts())if(!part.isRemoved()&&part.clientSky instanceof Track track&&track.item!=null&&overlaps(track.item))items.add(track.item);
        dirty=false;lastBuild=now;running=true;
        int ox=originX,oy=originY,oz=originZ,built=generation;
        try{
            WORKER.execute(()->{
                long began=System.nanoTime();
                try{finished=build(items,ox,oy,oz,built);}
                catch(Throwable failure){com.roblocraft.Roblocraft.LOGGER.warn("[Skylight] build failed",failure);}
                finally{buildNanos=System.nanoTime()-began;running=false;}
            });
        }catch(RejectedExecutionException ignored){running=false;}
    }
    private static Result build(ArrayList<Item> items,int ox,int oy,int oz,int built){
        if(occupied==null){occupied=new float[CELLS];sky=new float[LAYER];passed=new float[LAYER];below=new float[LAYER];scratch=new float[N*N*N*3];}
        Arrays.fill(occupied,0f);
        for(Item item:items){
            matrix(item);
            if(item.vertices==null&&aligned())aligned(item,ox,oy,oz);
            else surfaces(item,ox,oy,oz);
        }
        terrain(ox,oy,oz);
        byte[] out=spare;
        spare=null;
        if(out==null)out=new byte[CELLS];
        sweep(out);
        return new Result(out,ox,oy,oz,built);
    }
    private static void terrain(int ox,int oy,int oz){
        var grid=com.roblocraft.client.terrain.TerrainClient.GRID;
        if(!grid.any())return;
        if(terrainMaterial==null){terrainMaterial=new byte[CELLS];terrainOccupancy=new byte[CELLS];terrainWater=new byte[CELLS];}
        if(!grid.window(ox,oy,oz,N,terrainMaterial,terrainOccupancy,terrainWater))return;
        for(int i=CELLS-1;i>=0;i--){
            if((terrainMaterial[i]&255)<2)continue;
            float solid=(terrainOccupancy[i]&255)/255f;
            occupied[i]=Math.max(occupied[i],solid);
            if(i+LAYER<CELLS)occupied[i+LAYER]=Math.max(occupied[i+LAYER],solid);
        }
    }
    private static void matrix(Item item){
        float x=item.qx,y=item.qy,z=item.qz,w=item.qw;
        MATRIX[0]=1-2*(y*y+z*z);MATRIX[1]=2*(x*y-w*z);MATRIX[2]=2*(x*z+w*y);
        MATRIX[3]=2*(x*y+w*z);MATRIX[4]=1-2*(x*x+z*z);MATRIX[5]=2*(y*z-w*x);
        MATRIX[6]=2*(x*z-w*y);MATRIX[7]=2*(y*z+w*x);MATRIX[8]=1-2*(x*x+y*y);
    }
    private static boolean aligned(){
        for(float entry:MATRIX){float size=Math.abs(entry);if(size>.0015f&&size<.9985f)return false;}
        return true;
    }
    private static void aligned(Item item,int ox,int oy,int oz){
        float ex=(Math.abs(MATRIX[0])*item.sx+Math.abs(MATRIX[1])*item.sy+Math.abs(MATRIX[2])*item.sz)*.5f/CELL;
        float ey=(Math.abs(MATRIX[3])*item.sx+Math.abs(MATRIX[4])*item.sy+Math.abs(MATRIX[5])*item.sz)*.5f/CELL;
        float ez=(Math.abs(MATRIX[6])*item.sx+Math.abs(MATRIX[7])*item.sy+Math.abs(MATRIX[8])*item.sz)*.5f/CELL;
        float cx=(float)(item.x/CELL-ox),cy=(float)(item.y/CELL-oy),cz=(float)(item.z/CELL-oz);
        int x0=Math.max((int)Math.floor(cx-ex),0),x1=Math.min((int)Math.ceil(cx+ex),N);
        int y0=Math.max((int)Math.floor(cy-ey),0),y1=Math.min((int)Math.ceil(cy+ey),N);
        int z0=Math.max((int)Math.floor(cz-ez),0),z1=Math.min((int)Math.ceil(cz+ez),N);
        for(int x=x0;x<x1;x++)FRACTION_X[x]=overlap(cx-ex,cx+ex,x);
        for(int z=z0;z<z1;z++)FRACTION_Z[z]=overlap(cz-ez,cz+ez,z);
        float keep=item.keep;
        for(int y=y0;y<y1;y++){
            float fy=overlap(cy-ey,cy+ey,y);
            if(fy<EDGE)continue;
            for(int z=z0;z<z1;z++){
                float fz=FRACTION_Z[z];
                if(fz<EDGE)continue;
                int at=(y*N+z)*N;
                for(int x=x0;x<x1;x++){
                    float fx=FRACTION_X[x];
                    if(fx<EDGE)continue;
                    occupied[at+x]+=Math.max(fx*fz,WALL*Math.max(fy*fz,fy*fx))*keep;
                }
            }
        }
    }
    private static float overlap(float low,float high,int cell){return Math.max(0f,Math.min(high,cell+1f)-Math.max(low,cell));}
    private static void surfaces(Item item,int ox,int oy,int oz){
        if(item.cells==null||item.clipped)raster(item,ox,oy,oz);
        int[] cells=item.cells;
        float[] values=item.values;
        for(int i=0;i<cells.length;i++){
            int cell=cells[i],x=item.baseX+(cell&1023)-ox,y=item.baseY+(cell>>10&1023)-oy,z=item.baseZ+(cell>>20&1023)-oz;
            if(x<0||y<0||z<0||x>=N||y>=N||z>=N)continue;
            occupied[(y*N+z)*N+x]+=values[i];
        }
    }
    private static void raster(Item item,int ox,int oy,int oz){
        float reach=item.reach/CELL;
        double cx=item.x/CELL,cy=item.y/CELL,cz=item.z/CELL;
        int x0=(int)Math.floor(cx-reach),x1=(int)Math.floor(cx+reach),y0=(int)Math.floor(cy-reach),y1=(int)Math.floor(cy+reach),z0=(int)Math.floor(cz-reach),z1=(int)Math.floor(cz+reach);
        boolean clip=x1-x0>=MAX_SPAN||y1-y0>=MAX_SPAN||z1-z0>=MAX_SPAN;
        if(clip){x0=Math.max(x0,ox);x1=Math.min(x1,ox+N-1);y0=Math.max(y0,oy);y1=Math.min(y1,oy+N-1);z0=Math.max(z0,oz);z1=Math.min(z1,oz+N-1);}
        item.clipped=clip;item.baseX=x0;item.baseY=y0;item.baseZ=z0;
        if(x1<x0||y1<y0||z1<z0){item.cells=new int[0];item.values=new float[0];return;}
        int dx=x1-x0+1,dy=y1-y0+1,dz=z1-z0+1,hits=0;
        float[] vertices=item.vertices==null?box:item.vertices;
        int stride=item.vertices==null?3:item.stride,triangles=vertices.length/(stride*3),skip=Math.max(1,triangles/MAX_TRIANGLES);
        float m00=MATRIX[0]*item.sx,m01=MATRIX[1]*item.sy,m02=MATRIX[2]*item.sz,m10=MATRIX[3]*item.sx,m11=MATRIX[4]*item.sy,m12=MATRIX[5]*item.sz,m20=MATRIX[6]*item.sx,m21=MATRIX[7]*item.sy,m22=MATRIX[8]*item.sz;
        float lx=(float)(cx-x0),ly=(float)(cy-y0),lz=(float)(cz-z0),unit=1f/CELL;
        for(int t=0;t<triangles;t+=skip){
            int a=t*stride*3,b=a+stride,c=b+stride;
            float ax=(m00*vertices[a]+m01*vertices[a+1]+m02*vertices[a+2])*unit+lx,ay=(m10*vertices[a]+m11*vertices[a+1]+m12*vertices[a+2])*unit+ly,az=(m20*vertices[a]+m21*vertices[a+1]+m22*vertices[a+2])*unit+lz;
            float ux=(m00*vertices[b]+m01*vertices[b+1]+m02*vertices[b+2])*unit+lx-ax,uy=(m10*vertices[b]+m11*vertices[b+1]+m12*vertices[b+2])*unit+ly-ay,uz=(m20*vertices[b]+m21*vertices[b+1]+m22*vertices[b+2])*unit+lz-az;
            float vx=(m00*vertices[c]+m01*vertices[c+1]+m02*vertices[c+2])*unit+lx-ax,vy=(m10*vertices[c]+m11*vertices[c+1]+m12*vertices[c+2])*unit+ly-ay,vz=(m20*vertices[c]+m21*vertices[c+1]+m22*vertices[c+2])*unit+lz-az;
            float nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx,twice=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
            if(twice<1e-9f)continue;
            float px=Math.abs(nx)*.5f,py=Math.abs(ny)*.5f,pz=Math.abs(nz)*.5f;
            float wx=vx-ux,wy=vy-uy,wz=vz-uz,longest=(float)Math.sqrt(Math.max(ux*ux+uy*uy+uz*uz,Math.max(vx*vx+vy*vy+vz*vz,wx*wx+wy*wy+wz*wz)));
            int split=Math.clamp((int)Math.ceil(longest*4f),1,MAX_SPLIT);
            float step=1f/split,share=(float)skip/(split*split);
            px*=share;py*=share;pz*=share;
            for(int i=0;i<split;i++)for(int j=0;j<split-i;j++){
                for(int upper=0;upper<2;upper++){
                    if(upper==1&&i+j>=split-1)continue;
                    float s=(i+(upper==0?.33333f:.66667f))*step,r=(j+(upper==0?.33333f:.66667f))*step;
                    int qx=(int)Math.floor(ax+ux*s+vx*r),qy=(int)Math.floor(ay+uy*s+vy*r),qz=(int)Math.floor(az+uz*s+vz*r);
                    if(qx<0||qy<0||qz<0||qx>=dx||qy>=dy||qz>=dz)continue;
                    int at=((qz*dy+qy)*dx+qx)*3;
                    if(scratch[at]==0&&scratch[at+1]==0&&scratch[at+2]==0){
                        if(hits==touched.length)touched=Arrays.copyOf(touched,hits*2);
                        touched[hits++]=at;
                    }
                    scratch[at]+=px;scratch[at+1]+=py;scratch[at+2]+=pz;
                }
            }
        }
        int[] cells=new int[hits];
        float[] values=new float[hits];
        int count=0;
        for(int i=0;i<hits;i++){
            int at=touched[i];
            float fraction=Math.min(1f,Math.max(scratch[at+1]*.5f,WALL*.5f*Math.max(scratch[at],scratch[at+2])))*item.keep;
            scratch[at]=0;scratch[at+1]=0;scratch[at+2]=0;
            if(fraction<LEAST)continue;
            int cell=at/3;
            cells[count]=cell%dx|(cell/dx%dy)<<10|(cell/dx/dy)<<20;
            values[count++]=fraction;
        }
        item.cells=count==hits?cells:Arrays.copyOf(cells,count);
        item.values=count==hits?values:Arrays.copyOf(values,count);
        if(clip||count==0)return;
        CACHE.add(item);
        cached+=count;
        while(cached>MAX_CACHED&&CACHE.size()>1){
            Item old=CACHE.poll();
            cached-=old.cells.length;
            old.cells=null;old.values=null;
        }
    }
    private static void sweep(byte[] out){
        float[] open=sky,through=passed,next=below;
        Arrays.fill(open,1f);
        int minX=N,maxX=-1,minZ=N,maxZ=-1;
        for(int y=N-1;y>=0;y--){
            int base=y*LAYER;
            Arrays.fill(out,base,base+LAYER,(byte)255);
            for(int z=minZ;z<=maxZ;z++){
                int row=z*N;
                for(int x=minX;x<=maxX;x++){
                    float closed=1-open[row+x],squared=closed*closed;
                    out[base+row+x]=(byte)(int)((1-squared*squared)*255f+.5f);
                }
            }
            System.arraycopy(open,0,through,0,LAYER);
            for(int i=0;i<LAYER;i++){
                float part=occupied[base+i];
                if(part<=0)continue;
                through[i]=Math.max(through[i]-part,0f);
                int x=i%N,z=i/N;
                if(x<minX)minX=x;if(x>maxX)maxX=x;if(z<minZ)minZ=z;if(z>maxZ)maxZ=z;
            }
            Arrays.fill(next,1f);
            if(maxX>=0){
                minX=Math.max(minX-2,0);maxX=Math.min(maxX+2,N-1);minZ=Math.max(minZ-2,0);maxZ=Math.min(maxZ+2,N-1);
                for(int z=minZ;z<=maxZ;z++){
                    boolean inner=z>=2&&z<N-2;
                    for(int x=minX;x<=maxX;x++){
                        int at=z*N+x;
                        float sum=0;
                        if(inner&&x>=2&&x<N-2)for(int t=0;t<24;t++)sum+=TAP_WEIGHT[t]*through[at+TAP_AT[t]];
                        else for(int t=0;t<24;t++){int tx=x+TAP_X[t],tz=z+TAP_Z[t];sum+=TAP_WEIGHT[t]*(tx<0||tz<0||tx>=N||tz>=N?1f:through[tz*N+tx]);}
                        next[at]=sum;
                    }
                }
            }
            float[] swap=open;open=next;next=swap;
        }
    }
    private static void upload(Result result){
        if(pixels==null)pixels=BufferUtils.createByteBuffer(CELLS);
        pixels.clear();
        pixels.put(result.data).flip();
        int unit=GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0+UNIT);
        boolean created=texture==0;
        if(created)texture=GL11.glGenTextures();
        GL11.glBindTexture(GL12.GL_TEXTURE_3D,texture);
        int alignment=GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT),row=GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH),skipRows=GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS),skipPixels=GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS),height=GL11.glGetInteger(GL12.GL_UNPACK_IMAGE_HEIGHT),skipImages=GL11.glGetInteger(GL12.GL_UNPACK_SKIP_IMAGES);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT,1);GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH,0);GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS,0);GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS,0);GL11.glPixelStorei(GL12.GL_UNPACK_IMAGE_HEIGHT,0);GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_IMAGES,0);
        if(created){
            GL12.glTexImage3D(GL12.GL_TEXTURE_3D,0,GL30.GL_R8,N,N,N,0,GL11.GL_RED,GL11.GL_UNSIGNED_BYTE,pixels);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D,GL11.GL_TEXTURE_WRAP_S,GL13.GL_CLAMP_TO_BORDER);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D,GL11.GL_TEXTURE_WRAP_T,GL13.GL_CLAMP_TO_BORDER);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D,GL12.GL_TEXTURE_WRAP_R,GL13.GL_CLAMP_TO_BORDER);
            GL11.glTexParameterfv(GL12.GL_TEXTURE_3D,GL11.GL_TEXTURE_BORDER_COLOR,new float[]{1f,1f,1f,1f});
        }else GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D,0,0,0,0,N,N,N,GL11.GL_RED,GL11.GL_UNSIGNED_BYTE,pixels);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT,alignment);GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH,row);GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS,skipRows);GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS,skipPixels);GL11.glPixelStorei(GL12.GL_UNPACK_IMAGE_HEIGHT,height);GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_IMAGES,skipImages);
        GL13.glActiveTexture(unit);
    }
}
