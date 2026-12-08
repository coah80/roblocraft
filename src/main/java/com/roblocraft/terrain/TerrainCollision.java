package com.roblocraft.terrain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

public final class TerrainCollision {
    public interface BoxSink{void box(double minX,double minY,double minZ,double maxX,double maxY,double maxZ);}
    public record Hit(double distance,float x,float y,float z,float nx,float ny,float nz,int material){}

    private static final int SUB=4,SIDE=16*SUB,COLUMNS=SIDE*SIDE,MAX_COLUMNS=1024,MAX_MESHES=128,MACRO=8,BUCKETS=TerrainGrid.SIZE*TerrainMesher.CELL_STUDS/MACRO+2;
    private static final double STUD=.36,SUB_MC=1.0/SUB;
    public static final TerrainCollision CLIENT=new TerrainCollision(TerrainGrid.CLIENT);
    private static volatile TerrainCollision server;

    private static final class Column{
        final int[] offset=new int[COLUMNS+1];
        float[] spans;
        float minY,maxY;
        int stamp;
    }
    private static final class ChunkMesh{
        final int ox,oy,oz;
        final float[] solid,water;
        final byte[] materials;
        int[][] solidBuckets,waterBuckets;
        ChunkMesh(int cx,int cy,int cz,float[] solid,float[] water,byte[] materials){ox=cx*TerrainMesher.CHUNK_STUDS;oy=cy*TerrainMesher.CHUNK_STUDS;oz=cz*TerrainMesher.CHUNK_STUDS;this.solid=solid;this.water=water;this.materials=materials;}
    }

    private final TerrainGrid grid;
    private final LinkedHashMap<Long,Column> columns=new LinkedHashMap<>(256,.75f,true){@Override protected boolean removeEldestEntry(Map.Entry<Long,Column> eldest){return size()>MAX_COLUMNS;}};
    private final LinkedHashMap<Long,ChunkMesh> meshes=new LinkedHashMap<>(256,.75f,true){@Override protected boolean removeEldestEntry(Map.Entry<Long,ChunkMesh> eldest){return size()>MAX_MESHES;}};
    private final TerrainMesher.Work work=new TerrainMesher.Work();
    private int seen,nextStamp=1;
    private float[] BOTTOM=new float[64],TOP=new float[64];
    private int[] CELL=new int[64];
    private boolean[] USED=new boolean[64];
    private float[][] crossing=new float[COLUMNS][];
    private final int[] crossings=new int[COLUMNS];

    public TerrainCollision(TerrainGrid grid){this.grid=grid;}

    public static TerrainCollision server(){return server;}
    public static void server(TerrainGrid grid){server=new TerrainCollision(grid);}
    public boolean active(){return grid.any();}
    public TerrainGrid grid(){return grid;}

    private void refresh(){
        int now=grid.version();
        if(now==seen)return;
        seen=now;
        for(long key:grid.drainChanged()){
            int cx=TerrainGrid.keyX(key),cy=TerrainGrid.keyY(key),cz=TerrainGrid.keyZ(key);
            for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++)meshes.remove(TerrainGrid.key(cx+dx,cy+dy,cz+dz));
            int x0=(int)Math.floor(((cx-1)*TerrainMesher.CHUNK_STUDS)*STUD)>>4,x1=(int)Math.floor(((cx+2)*TerrainMesher.CHUNK_STUDS)*STUD)>>4,z0=(int)Math.floor(((cz-1)*TerrainMesher.CHUNK_STUDS)*STUD)>>4,z1=(int)Math.floor(((cz+2)*TerrainMesher.CHUNK_STUDS)*STUD)>>4;
            for(int z=z0;z<=z1;z++)for(int x=x0;x<=x1;x++)columns.remove(columnKey(x,z));
        }
    }

    private static long columnKey(int mx,int mz){return (long)mx<<32|(mz&0xffffffffL);}

    private ChunkMesh mesh(int cx,int cy,int cz){
        long key=TerrainGrid.key(cx,cy,cz);
        ChunkMesh mesh=meshes.get(key);
        if(mesh!=null||meshes.containsKey(key))return mesh;
        TerrainMesher.Mesh out=TerrainMesher.mesh(grid,cx,cy,cz,false,work);
        if(!out.empty())mesh=decode(cx,cy,cz,out);
        meshes.put(key,mesh);
        return mesh;
    }

    private static ChunkMesh decode(int cx,int cy,int cz,TerrainMesher.Mesh out){
        byte[] solid=out.solid();
        int corners=solid.length/TerrainMesher.CORNER;
        float[] positions=new float[corners*3];
        byte[] materials=new byte[corners/3];
        for(int i=0;i<corners;i++){
            int at=i*TerrainMesher.CORNER;
            positions[i*3]=short2(solid,at)/(float)TerrainMesher.SCALE;
            positions[i*3+1]=short2(solid,at+2)/(float)TerrainMesher.SCALE;
            positions[i*3+2]=short2(solid,at+4)/(float)TerrainMesher.SCALE;
            if(i%3==0)materials[i/3]=(byte)((solid[at+12]&255)/3);
        }
        byte[] waterBytes=out.water();
        int waterCorners=waterBytes.length/TerrainMesher.CORNER;
        float[] water=new float[waterCorners*3];
        for(int i=0;i<waterCorners;i++){
            int at=i*TerrainMesher.CORNER;
            water[i*3]=short2(waterBytes,at)/(float)TerrainMesher.SCALE;
            water[i*3+1]=short2(waterBytes,at+2)/(float)TerrainMesher.SCALE;
            water[i*3+2]=short2(waterBytes,at+4)/(float)TerrainMesher.SCALE;
        }
        return new ChunkMesh(cx,cy,cz,positions,water,materials);
    }

    private static int short2(byte[] data,int at){return (short)((data[at]&255)|data[at+1]<<8);}

    private Column column(int mx,int mz){
        refresh();
        long key=columnKey(mx,mz);
        Column column=columns.get(key);
        if(column==null){column=build(mx,mz);columns.put(key,column);}
        return column;
    }

    private Column build(int mx,int mz){
        Arrays.fill(crossings,0);
        double x0=mx*16/STUD,z0=mz*16/STUD,span=16/STUD;
        int reach=2*TerrainMesher.CELL_STUDS;
        int cx0=Math.floorDiv((int)Math.floor(x0)-reach,TerrainMesher.CHUNK_STUDS),cx1=Math.floorDiv((int)Math.ceil(x0+span)+reach,TerrainMesher.CHUNK_STUDS),cz0=Math.floorDiv((int)Math.floor(z0)-reach,TerrainMesher.CHUNK_STUDS),cz1=Math.floorDiv((int)Math.ceil(z0+span)+reach,TerrainMesher.CHUNK_STUDS);
        for(int cz=cz0;cz<=cz1;cz++)for(int cx=cx0;cx<=cx1;cx++)for(int cy=grid.minCy()-1;cy<=grid.maxCy()+1;cy++){
            ChunkMesh mesh=mesh(cx,cy,cz);
            if(mesh!=null)raster(mesh,mx,mz);
        }
        Column column=new Column();
        column.stamp=nextStamp++;
        float[] spans=new float[256];
        int size=0;
        for(int i=0;i<COLUMNS;i++){
            column.offset[i]=size;
            int count=crossings[i];
            if(count==0)continue;
            float[] values=crossing[i];
            sort(values,count);
            int at=count-1;
            while(at>=0){
                if(values[at*2+1]<0){at--;continue;}
                float top=values[at*2];
                at--;
                while(at>=0&&values[at*2+1]>0)at--;
                float bottom=at>=0?values[at*2]:top-4096;
                at--;
                if(size+2>spans.length)spans=Arrays.copyOf(spans,spans.length*2);
                spans[size++]=bottom;spans[size++]=top;
            }
        }
        column.offset[COLUMNS]=size;
        column.spans=Arrays.copyOf(spans,size);
        column.minY=Float.MAX_VALUE;column.maxY=-Float.MAX_VALUE;
        for(int s=0;s<size;s+=2){column.minY=Math.min(column.minY,spans[s]);column.maxY=Math.max(column.maxY,spans[s+1]);}
        return column;
    }

    private static void sort(float[] values,int count){
        for(int i=1;i<count;i++){
            float y=values[i*2],sign=values[i*2+1];
            int j=i-1;
            while(j>=0&&values[j*2]>y){values[(j+1)*2]=values[j*2];values[(j+1)*2+1]=values[j*2+1];j--;}
            values[(j+1)*2]=y;values[(j+1)*2+1]=sign;
        }
    }

    private void raster(ChunkMesh mesh,int mx,int mz){
        float[] p=mesh.solid;
        double originX=mx*16,originZ=mz*16;
        for(int t=0;t<p.length;t+=9){
            double ax=(p[t]+mesh.ox)*STUD,ay=(p[t+1]+mesh.oy)*STUD,az=(p[t+2]+mesh.oz)*STUD,bx=(p[t+3]+mesh.ox)*STUD,by=(p[t+4]+mesh.oy)*STUD,bz=(p[t+5]+mesh.oz)*STUD,cx=(p[t+6]+mesh.ox)*STUD,cy=(p[t+7]+mesh.oy)*STUD,cz=(p[t+8]+mesh.oz)*STUD;
            double area=(bx-ax)*(cz-az)-(bz-az)*(cx-ax);
            if(Math.abs(area)<1e-9)continue;
            int i0=Math.max(0,(int)Math.ceil((Math.min(ax,Math.min(bx,cx))-originX)*SUB-.5)),i1=Math.min(SIDE-1,(int)Math.floor((Math.max(ax,Math.max(bx,cx))-originX)*SUB-.5)),k0=Math.max(0,(int)Math.ceil((Math.min(az,Math.min(bz,cz))-originZ)*SUB-.5)),k1=Math.min(SIDE-1,(int)Math.floor((Math.max(az,Math.max(bz,cz))-originZ)*SUB-.5));
            if(i0>i1||k0>k1)continue;
            float sign=area<0?1:-1;
            double inverse=1/area;
            for(int k=k0;k<=k1;k++)for(int i=i0;i<=i1;i++){
                double px=originX+(i+.5)*SUB_MC,pz=originZ+(k+.5)*SUB_MC;
                double w1=((px-ax)*(cz-az)-(pz-az)*(cx-ax))*inverse,w2=((bx-ax)*(pz-az)-(bz-az)*(px-ax))*inverse;
                double w0=1-w1-w2;
                if(w0<0||w1<0||w2<0)continue;
                if(w0==0&&skipEdge(cx-bx,cz-bz)||w1==0&&skipEdge(ax-cx,az-cz)||w2==0&&skipEdge(bx-ax,bz-az))continue;
                add(i+k*SIDE,(float)(ay*w0+by*w1+cy*w2),sign);
            }
        }
    }

    private static boolean skipEdge(double dx,double dz){return dz<0||dz==0&&dx<0;}

    private void add(int index,float y,float sign){
        int count=crossings[index];
        float[] values=crossing[index];
        if(values==null)crossing[index]=values=new float[8];
        else if(count*2+2>values.length)crossing[index]=values=Arrays.copyOf(values,values.length*2);
        values[count*2]=y;values[count*2+1]=sign;
        crossings[index]=count+1;
    }

    public synchronized int spansAt(double studX,double studZ,float[] out){
        if(!active())return 0;
        double mx=studX*STUD,mz=studZ*STUD;
        int cx=(int)Math.floor(mx)>>4,cz=(int)Math.floor(mz)>>4;
        Column column=column(cx,cz);
        int i=Math.min(SIDE-1,Math.max(0,(int)Math.floor((mx-cx*16)*SUB))),k=Math.min(SIDE-1,Math.max(0,(int)Math.floor((mz-cz*16)*SUB))),index=i+k*SIDE,count=0;
        for(int s=column.offset[index];s<column.offset[index+1]&&count+2<=out.length;s+=2){
            out[count++]=(float)(column.spans[s]/STUD);
            out[count++]=(float)(column.spans[s+1]/STUD);
        }
        return count/2;
    }

    public synchronized int stamp(int x,int z){
        if(!active())return 0;
        return column(x>>4,z>>4).stamp;
    }

    public synchronized void boxes(int x,int y,int z,BoxSink sink){
        if(!active())return;
        Column column=column(x>>4,z>>4);
        float lo=y,hi=y+1;
        if(hi<=column.minY||lo>=column.maxY)return;
        int lx=(x&15)*SUB,lz=(z&15)*SUB;
        float[] bottom=BOTTOM,top=TOP;
        int[] cell=CELL;
        int count=0;
        for(int k=0;k<SUB;k++)for(int i=0;i<SUB;i++){
            int index=lx+i+(lz+k)*SIDE;
            for(int s=column.offset[index];s<column.offset[index+1];s+=2){
                float a=Math.max(lo,column.spans[s]),b=Math.min(hi,column.spans[s+1]);
                if(b-a<=1e-4f)continue;
                if(count==cell.length){bottom=BOTTOM=Arrays.copyOf(bottom,count*2);top=TOP=Arrays.copyOf(top,count*2);cell=CELL=Arrays.copyOf(cell,count*2);}
                bottom[count]=a;top[count]=b;cell[count]=i|k<<4;count++;
            }
        }
        if(count==0)return;
        if(USED.length<count)USED=new boolean[count];
        boolean[] used=USED;
        Arrays.fill(used,0,count,false);
        for(int n=0;n<count;n++){
            if(used[n])continue;
            used[n]=true;
            int i0=cell[n]&15,k0=cell[n]>>4,i1=i0,k1=k0;
            float a=bottom[n],b=top[n];
            while(i1+1<SUB&&take(cell,bottom,top,used,count,i1+1,k0,a,b))i1++;
            grow:
            while(k1+1<SUB){
                for(int i=i0;i<=i1;i++)if(find(cell,bottom,top,used,count,i,k1+1,a,b)<0)break grow;
                for(int i=i0;i<=i1;i++)take(cell,bottom,top,used,count,i,k1+1,a,b);
                k1++;
            }
            sink.box(x+i0*SUB_MC,a,z+k0*SUB_MC,x+(i1+1)*SUB_MC,b,z+(k1+1)*SUB_MC);
        }
    }

    private static int find(int[] cell,float[] bottom,float[] top,boolean[] used,int count,int i,int k,float a,float b){
        int wanted=i|k<<4;
        for(int n=0;n<count;n++)if(!used[n]&&cell[n]==wanted&&bottom[n]==a&&top[n]==b)return n;
        return -1;
    }
    private static boolean take(int[] cell,float[] bottom,float[] top,boolean[] used,int count,int i,int k,float a,float b){
        int n=find(cell,bottom,top,used,count,i,k,a,b);
        if(n<0)return false;
        used[n]=true;
        return true;
    }

    public synchronized Hit ray(double ox,double oy,double oz,double dx,double dy,double dz,boolean ignoreWater){
        if(!active())return null;
        refresh();
        double length=Math.sqrt(dx*dx+dy*dy+dz*dz);
        if(length<1e-9)return null;
        double step=TerrainMesher.CHUNK_STUDS;
        int reach=2*TerrainMesher.CELL_STUDS;
        double x0=Math.min(ox,ox+dx)-reach,x1=Math.max(ox,ox+dx)+reach,y0=Math.min(oy,oy+dy)-reach,y1=Math.max(oy,oy+dy)+reach,z0=Math.min(oz,oz+dz)-reach,z1=Math.max(oz,oz+dz)+reach;
        int cx0=(int)Math.floor(x0/step),cx1=(int)Math.floor(x1/step),cy0=Math.max(grid.minCy()-1,(int)Math.floor(y0/step)),cy1=Math.min(grid.maxCy()+1,(int)Math.floor(y1/step)),cz0=(int)Math.floor(z0/step),cz1=(int)Math.floor(z1/step);
        Hit best=null;
        double bestT=1;
        ArrayList<int[]> order=new ArrayList<>();
        for(int cy=cy0;cy<=cy1;cy++)for(int cz=cz0;cz<=cz1;cz++)for(int cx=cx0;cx<=cx1;cx++){
            double lox=cx*step-reach,hix=(cx+1)*step+reach,loy=cy*step-reach,hiy=(cy+1)*step+reach,loz=cz*step-reach,hiz=(cz+1)*step+reach;
            double t=enter(ox,oy,oz,dx,dy,dz,lox,loy,loz,hix,hiy,hiz);
            if(t<=1)order.add(new int[]{cx,cy,cz,(int)(t*1e6)});
        }
        order.sort((a,b)->Integer.compare(a[3],b[3]));
        for(int[] entry:order){
            if(entry[3]/1e6>bestT)break;
            ChunkMesh mesh=mesh(entry[0],entry[1],entry[2]);
            if(mesh==null)continue;
            Hit hit=cast(mesh,mesh.solid,false,ox,oy,oz,dx,dy,dz,length,bestT);
            if(hit!=null){best=hit;bestT=hit.distance/length;}
            if(!ignoreWater&&mesh.water.length>0){
                hit=cast(mesh,mesh.water,true,ox,oy,oz,dx,dy,dz,length,bestT);
                if(hit!=null){best=hit;bestT=hit.distance/length;}
            }
        }
        return best;
    }

    private static double enter(double ox,double oy,double oz,double dx,double dy,double dz,double x0,double y0,double z0,double x1,double y1,double z1){
        double near=0,far=1;
        for(int axis=0;axis<3;axis++){
            double o=axis==0?ox:axis==1?oy:oz,d=axis==0?dx:axis==1?dy:dz,lo=axis==0?x0:axis==1?y0:z0,hi=axis==0?x1:axis==1?y1:z1;
            if(Math.abs(d)<1e-12){if(o<lo||o>hi)return 2;continue;}
            double a=(lo-o)/d,b=(hi-o)/d;
            if(a>b){double swap=a;a=b;b=swap;}
            near=Math.max(near,a);far=Math.min(far,b);
            if(near>far)return 2;
        }
        return near;
    }

    private static int[][] buckets(float[] p){
        int[][] out=new int[BUCKETS*BUCKETS*BUCKETS][];
        int[] counts=new int[out.length];
        for(int t=0;t<p.length;t+=9){
            int x0=bucket(Math.min(p[t],Math.min(p[t+3],p[t+6]))),x1=bucket(Math.max(p[t],Math.max(p[t+3],p[t+6]))),y0=bucket(Math.min(p[t+1],Math.min(p[t+4],p[t+7]))),y1=bucket(Math.max(p[t+1],Math.max(p[t+4],p[t+7]))),z0=bucket(Math.min(p[t+2],Math.min(p[t+5],p[t+8]))),z1=bucket(Math.max(p[t+2],Math.max(p[t+5],p[t+8])));
            for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++)for(int x=x0;x<=x1;x++){
                int at=x+z*BUCKETS+y*BUCKETS*BUCKETS,count=counts[at];
                if(out[at]==null)out[at]=new int[4];
                else if(count==out[at].length)out[at]=Arrays.copyOf(out[at],count*2);
                out[at][count]=t;
                counts[at]=count+1;
            }
        }
        for(int i=0;i<out.length;i++)if(out[i]!=null)out[i]=Arrays.copyOf(out[i],counts[i]);
        return out;
    }

    private static int bucket(double v){return Math.max(0,Math.min(BUCKETS-1,(int)Math.floor((v+MACRO)/MACRO)));}

    private static Hit cast(ChunkMesh mesh,float[] p,boolean water,double wx,double wy,double wz,double dx,double dy,double dz,double length,double limit){
        if(p.length==0)return null;
        int[][] buckets;
        if(water){if(mesh.waterBuckets==null)mesh.waterBuckets=buckets(p);buckets=mesh.waterBuckets;}
        else{if(mesh.solidBuckets==null)mesh.solidBuckets=buckets(p);buckets=mesh.solidBuckets;}
        double ox=wx-mesh.ox,oy=wy-mesh.oy,oz=wz-mesh.oz;
        Hit best=null;
        double far=limit;
        double t=enter(ox,oy,oz,dx,dy,dz,-MACRO,-MACRO,-MACRO,TerrainMesher.CHUNK_STUDS+MACRO,TerrainMesher.CHUNK_STUDS+MACRO,TerrainMesher.CHUNK_STUDS+MACRO);
        if(t>far)return null;
        double sx=ox+dx*t,sy=oy+dy*t,sz=oz+dz*t;
        int x=bucket(sx),y=bucket(sy),z=bucket(sz),stepX=dx>0?1:-1,stepY=dy>0?1:-1,stepZ=dz>0?1:-1;
        double deltaX=dx==0?Double.POSITIVE_INFINITY:MACRO/Math.abs(dx),deltaY=dy==0?Double.POSITIVE_INFINITY:MACRO/Math.abs(dy),deltaZ=dz==0?Double.POSITIVE_INFINITY:MACRO/Math.abs(dz);
        double nextX=dx==0?Double.POSITIVE_INFINITY:t+((dx>0?x*MACRO:(x-1)*MACRO)-sx)/dx,nextY=dy==0?Double.POSITIVE_INFINITY:t+((dy>0?y*MACRO:(y-1)*MACRO)-sy)/dy,nextZ=dz==0?Double.POSITIVE_INFINITY:t+((dz>0?z*MACRO:(z-1)*MACRO)-sz)/dz;
        while(true){
            int[] list=buckets[x+z*BUCKETS+y*BUCKETS*BUCKETS];
            if(list!=null)for(int triangle:list){
                double hit=triangle(p,triangle,ox,oy,oz,dx,dy,dz);
                if(hit>=0&&hit<=far){
                    far=hit;
                    double ax=p[triangle],ay=p[triangle+1],az=p[triangle+2],ux=p[triangle+3]-ax,uy=p[triangle+4]-ay,uz=p[triangle+5]-az,vx=p[triangle+6]-ax,vy=p[triangle+7]-ay,vz=p[triangle+8]-az;
                    double nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx,size=Math.sqrt(nx*nx+ny*ny+nz*nz);
                    best=new Hit(hit*length,(float)(wx+dx*hit),(float)(wy+dy*hit),(float)(wz+dz*hit),(float)(nx/size),(float)(ny/size),(float)(nz/size),water?1:mesh.materials[triangle/9]&255);
                }
            }
            double next=Math.min(nextX,Math.min(nextY,nextZ));
            if(next>far)break;
            if(nextX<=nextY&&nextX<=nextZ){x+=stepX;nextX+=deltaX;if(x<0||x>=BUCKETS)break;}
            else if(nextY<=nextZ){y+=stepY;nextY+=deltaY;if(y<0||y>=BUCKETS)break;}
            else{z+=stepZ;nextZ+=deltaZ;if(z<0||z>=BUCKETS)break;}
        }
        return best;
    }

    private static double triangle(float[] p,int t,double ox,double oy,double oz,double dx,double dy,double dz){
        double ax=p[t],ay=p[t+1],az=p[t+2],ux=p[t+3]-ax,uy=p[t+4]-ay,uz=p[t+5]-az,vx=p[t+6]-ax,vy=p[t+7]-ay,vz=p[t+8]-az;
        double qx=dy*vz-dz*vy,qy=dz*vx-dx*vz,qz=dx*vy-dy*vx,det=ux*qx+uy*qy+uz*qz;
        if(det<1e-12)return -1;
        double inv=1/det,sx=ox-ax,sy=oy-ay,sz=oz-az,u=(sx*qx+sy*qy+sz*qz)*inv;
        if(u<-1e-7||u>1+1e-7)return -1;
        double rx=sy*uz-sz*uy,ry=sz*ux-sx*uz,rz=sx*uy-sy*ux,v=(dx*rx+dy*ry+dz*rz)*inv;
        if(v<-1e-7||u+v>1+1e-7)return -1;
        double hit=(vx*rx+vy*ry+vz*rz)*inv;
        return hit;
    }
}
