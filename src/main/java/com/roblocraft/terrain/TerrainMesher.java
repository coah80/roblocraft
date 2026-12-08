package com.roblocraft.terrain;

import java.util.Arrays;

public final class TerrainMesher {
    public static final int CORNER=20,MARGIN=2,CELL_STUDS=4,CHUNK_STUDS=TerrainGrid.SIZE*CELL_STUDS,SCALE=128,GRASS=java.util.Arrays.asList(com.roblocraft.roblox.SmoothGrid.MATERIALS).indexOf("Grass"),GRASS_STRIDE=10;
    private static final float GRASS_SLOPE_LOW=.62f,GRASS_SLOPE_HIGH=.68f;
    private static final int N=TerrainGrid.SIZE+2*MARGIN,D=N-1,N2=N*N,D2=D*D;
    private static final int[][] QUADS={{1,0,2,2,0,3},{1,2,0,0,2,3},{0,3,1,1,3,2},{0,1,3,3,1,2}};
    private static final int[] OFFSET={0,1,N,N+1,N2,N2+1,N2+N,N2+N+1};
    private static final int[] EDGE_A={0,2,4,6,0,1,4,5,0,1,2,3},EDGE_B={1,3,5,7,2,3,6,7,4,5,6,7},EDGE_AXIS={0,0,0,0,1,1,1,1,2,2,2,2};

    public record Mesh(byte[] solid,byte[] water,float[] grass){public boolean empty(){return solid.length==0&&water.length==0;}}

    public static final class Work {
        final byte[] material=new byte[N*N2],occupancy=new byte[N*N2],water=new byte[N*N2],kind=new byte[N*N2],level=new byte[N*N2];
        final int[] index=new int[D*D2];
        final int[] kinds=new int[8],weight=new int[8],pick=new int[8];
        final float[] local=new float[3];
        float[] x=new float[8192],y=new float[8192],z=new float[8192],nx=new float[8192],ny=new float[8192],nz=new float[8192];
        byte[] mat=new byte[8192],rnd=new byte[8192],wave=new byte[8192];
        int count;
        int[] quads=new int[1<<15];
        int quadCount;
        byte[] out=new byte[1<<18];
        int size;
        float[] grass=new float[1<<12];
        int grassSize;
    }

    private TerrainMesher(){}

    public static Mesh mesh(TerrainGrid grid,int cx,int cy,int cz,boolean current,Work t){
        int x0=(cx<<TerrainGrid.SHIFT)-MARGIN,y0=(cy<<TerrainGrid.SHIFT)-MARGIN,z0=(cz<<TerrainGrid.SHIFT)-MARGIN;
        if(!grid.window(x0,y0,z0,N,t.material,t.occupancy,t.water))return new Mesh(new byte[0],new byte[0],null);
        boolean solid=false,liquid=false,open=false;
        for(int i=0;i<N*N2;i++){
            int m=t.material[i]&255,o=t.occupancy[i]&255,w=t.water[i]&255;
            boolean isSolid=m>=2&&o!=0;
            t.kind[i]=(byte)(isSolid?2:w!=0?1:0);
            t.level[i]=(byte)o;
            solid|=isSolid;open|=!isSolid;liquid|=w!=0;
        }
        byte[] solidBytes=new byte[0],waterBytes=new byte[0];
        float[] grassTriangles=null;
        TerrainTable.Entry[] table=TerrainTable.table(current);
        if(solid&&open){
            vertices(t,false,x0,y0,z0,table);
            quads(t,false);
            normals(t);
            t.size=0;
            t.grassSize=0;
            for(int q=0;q<t.quadCount;q+=5)if((t.quads[q+4]&4)!=0)emitQuad(t,q,table);
            solidBytes=Arrays.copyOf(t.out,t.size);
            if(t.grassSize>0)grassTriangles=Arrays.copyOf(t.grass,t.grassSize);
        }
        if(liquid){
            for(int i=0;i<N*N2;i++){
                int m=t.material[i]&255,o=t.occupancy[i]&255,w=t.water[i]&255;
                t.kind[i]=(byte)(w!=0?1:m>=2&&o!=0?2:0);
                t.level[i]=(byte)w;
            }
            vertices(t,true,x0,y0,z0,table);
            quads(t,true);
            normals(t);
            t.size=0;
            for(int q=0;q<t.quadCount;q+=5)if((t.quads[q+4]&4)!=0)emitWaterQuad(t,q,table[1].cube());
            waterBytes=Arrays.copyOf(t.out,t.size);
        }
        return new Mesh(solidBytes,waterBytes,grassTriangles);
    }

    private static void vertices(Work t,boolean water,int x0,int y0,int z0,TerrainTable.Entry[] table){
        Arrays.fill(t.index,-1);
        t.count=0;
        byte[] kind=t.kind,level=t.level;
        int[] k=t.kinds;
        float[] local=t.local;
        for(int dy=0;dy<D;dy++)for(int dz=0;dz<D;dz++)for(int dx=0;dx<D;dx++){
            int s=dx+dz*N+dy*N2;
            int first=kind[s];
            boolean mixed=false;
            for(int c=0;c<8;c++){k[c]=kind[s+OFFSET[c]];mixed|=k[c]!=first;}
            if(!mixed)continue;
            float sx=0,sy=0,sz=0;
            int hits=0;
            for(int e=0;e<12;e++){
                int a=EDGE_A[e],b=EDGE_B[e],ka=k[a],kb=k[b];
                if(water?ka+kb!=1:(ka==2)==(kb==2))continue;
                float f=kb<ka?((level[s+OFFSET[a]]&255)+1)/256f:1-((level[s+OFFSET[b]]&255)+1)/256f;
                float px=a&1,pz=a>>1&1,py=a>>2&1;
                int axis=EDGE_AXIS[e];
                if(axis==0)px=f;else if(axis==1)pz=f;else py=f;
                sx+=px;sy+=py;sz+=pz;hits++;
            }
            if(hits==0)continue;
            local[0]=sx/hits;local[1]=sy/hits;local[2]=sz/hits;
            int rnd=hash(x0+dx,z0+dz,y0+dy),material=1;
            int wave=255;
            if(water){
                local[1]-=.5f;
                for(int c=0;c<8;c++)if(k[c]==2)wave=0;
            }
            else{
                material=material(t,s);
                deform(table[Math.min(material,table.length-1)],rnd,local);
            }
            for(int i=0;i<3;i++)local[i]=Math.clamp(local[i],0f,1f);
            int v=t.count++;
            if(v==t.x.length)grow(t);
            t.index[dx+dz*D+dy*D2]=v;
            t.x[v]=(dx-MARGIN+.5f+local[0])*CELL_STUDS;
            t.y[v]=(dy-MARGIN+.5f+local[1])*CELL_STUDS;
            t.z[v]=(dz-MARGIN+.5f+local[2])*CELL_STUDS;
            t.nx[v]=0;t.ny[v]=0;t.nz[v]=0;
            t.mat[v]=(byte)material;t.rnd[v]=(byte)rnd;t.wave[v]=(byte)wave;
        }
    }

    private static void grow(Work t){
        int size=t.x.length*2;
        t.x=Arrays.copyOf(t.x,size);t.y=Arrays.copyOf(t.y,size);t.z=Arrays.copyOf(t.z,size);
        t.nx=Arrays.copyOf(t.nx,size);t.ny=Arrays.copyOf(t.ny,size);t.nz=Arrays.copyOf(t.nz,size);
        t.mat=Arrays.copyOf(t.mat,size);t.rnd=Arrays.copyOf(t.rnd,size);t.wave=Arrays.copyOf(t.wave,size);
    }

    private static int material(Work t,int s){
        int n=0;
        for(int c=0;c<8;c++){
            if(t.kinds[c]!=2)continue;
            int at=s+OFFSET[c];
            t.weight[n]=(t.occupancy[at]&255)+1;
            t.pick[n]=t.material[at]&255;
            n++;
        }
        for(int i=n;i<8;i++){t.weight[i]=0;t.pick[i]=255;}
        merge(t,0,1);merge(t,2,3);merge(t,0,2);
        if(n>4){merge(t,4,5);merge(t,6,7);merge(t,4,6);merge(t,0,4);}
        return t.pick[0];
    }

    private static void merge(Work t,int a,int b){
        if(t.weight[b]==0)return;
        if(t.weight[a]==0){t.weight[a]=t.weight[b];t.pick[a]=t.pick[b];return;}
        if(t.pick[a]==t.pick[b])t.weight[a]+=t.weight[b];
        else if(t.weight[b]>t.weight[a]||t.weight[b]==t.weight[a]&&t.pick[b]<t.pick[a]){t.weight[a]=t.weight[b];t.pick[a]=t.pick[b];}
    }

    public static int hash(int i,int j,int k){
        long a=i;
        long h=a+0x9e3779b9L;
        h=h^((h>>>2)+(long)j+a*64+0x282c15e7f9L);
        int u=(int)h;
        u=((int)(h>>>2)+k+u*0x40-0x61c88647)^u;
        u=u+~(u<<15);
        u=(u>>>10^u)*9;
        u=u^(u>>>6);
        int v=u+~(u<<11);
        return (v>>>16)^v;
    }

    public static void deform(TerrainTable.Entry entry,int r,float[] v){
        float value=entry.value();
        switch(entry.deform()){
            case TerrainTable.SHIFT->{
                v[0]+=(2*(r&255)/255f-1)*value;
                v[1]+=(2*(r>>8&255)/255f-1)*value;
                v[2]+=(2*(r>>16&255)/255f-1)*value;
            }
            case TerrainTable.CUBIFY->{for(int i=0;i<3;i++)v[i]=(.5f-v[i])*value+v[i];}
            case TerrainTable.QUANTIZE->{
                for(int i=0;i<3;i++){
                    float f=(v[i]-.5f)/value;
                    f+=f>=0?.5f:-.5f;
                    v[i]=(int)f*value+.5f;
                }
            }
            case TerrainTable.BARREL->v[1]=(.5f-v[1])*value+v[1];
            default->{}
        }
    }

    private static int dual(Work t,int x,int y,int z){return t.index[x+z*D+y*D2];}

    private static void quads(Work t,boolean water){
        t.quadCount=0;
        byte[] kind=t.kind;
        int last=D-1;
        for(int ey=1;ey<=last;ey++)for(int ez=1;ez<=last;ez++)for(int ex=1;ex<=last;ex++){
            int s=ex+ez*N+ey*N2,ka=kind[s];
            boolean owned=ex>=MARGIN&&ey>=MARGIN&&ez>=MARGIN&&ex<N-MARGIN&&ey<N-MARGIN&&ez<N-MARGIN;
            int kb=kind[s+1];
            if(water?ka+kb==1:(ka==2)!=(kb==2))quad(t,dual(t,ex,ey,ez),dual(t,ex,ey-1,ez),dual(t,ex,ey-1,ez-1),dual(t,ex,ey,ez-1),ka>kb,owned);
            kb=kind[s+N2];
            if(water?ka+kb==1:(ka==2)!=(kb==2))quad(t,dual(t,ex,ey,ez),dual(t,ex-1,ey,ez),dual(t,ex-1,ey,ez-1),dual(t,ex,ey,ez-1),ka<kb,owned);
            kb=kind[s+N];
            if(water?ka+kb==1:(ka==2)!=(kb==2))quad(t,dual(t,ex,ey,ez),dual(t,ex-1,ey,ez),dual(t,ex-1,ey-1,ez),dual(t,ex,ey-1,ez),ka>kb,owned);
        }
    }

    private static void quad(Work t,int v0,int v1,int v2,int v3,boolean winding,boolean owned){
        if(v0<0||v1<0||v2<0||v3<0)return;
        if(t.quadCount+5>t.quads.length)t.quads=Arrays.copyOf(t.quads,t.quads.length*2);
        byte[] mat=t.mat;
        boolean flip=mat[v1]==mat[v3]&&(mat[v1]==mat[v2]||mat[v1]==mat[v0]);
        int[] q=t.quads;
        int at=t.quadCount;
        q[at]=v0;q[at+1]=v1;q[at+2]=v2;q[at+3]=v3;
        q[at+4]=(winding?1:0)|(flip?2:0)|(owned?4:0);
        t.quadCount=at+5;
    }

    private static void normals(Work t){
        int[] q=t.quads;
        for(int at=0;at<t.quadCount;at+=5){
            int[] order=QUADS[q[at+4]&3];
            for(int i=0;i<6;i+=3){
                int a=q[at+order[i]],b=q[at+order[i+1]],c=q[at+order[i+2]];
                float ux=t.x[b]-t.x[a],uy=t.y[b]-t.y[a],uz=t.z[b]-t.z[a],vx=t.x[c]-t.x[a],vy=t.y[c]-t.y[a],vz=t.z[c]-t.z[a];
                float nx=uy*vz-uz*vy,ny=uz*vx-ux*vz,nz=ux*vy-uy*vx;
                t.nx[a]+=nx;t.ny[a]+=ny;t.nz[a]+=nz;
                t.nx[b]+=nx;t.ny[b]+=ny;t.nz[b]+=nz;
                t.nx[c]+=nx;t.ny[c]+=ny;t.nz[c]+=nz;
            }
        }
        for(int v=0;v<t.count;v++){
            float length=(float)Math.sqrt(t.nx[v]*t.nx[v]+t.ny[v]*t.ny[v]+t.nz[v]*t.nz[v]);
            if(length<1e-6f){t.nx[v]=0;t.ny[v]=1;t.nz[v]=0;continue;}
            t.nx[v]/=length;t.ny[v]/=length;t.nz[v]/=length;
        }
    }

    public static int axis(float x,float y,float z,boolean cube){
        float ax=Math.abs(x),az=Math.abs(z);
        if(cube){
            if(y>ax&&y>az)return 8;
            if(y<-ax&&y<-az)return 13;
            return ax>az?(x<0?1:0):2+(z<0?1:0);
        }
        if(y>.9f)return 8;
        if(y>.4f)return ax>az?9+(x<0?1:0):11+(z<0?1:0);
        if(y<-.8f)return 13;
        if(y<-.6f)return ax>az?14+(x<0?1:0):16+(z<0?1:0);
        if(ax>2*az)return x<0?1:0;
        if(az>2*ax)return 2+(z<0?1:0);
        return (x<0?6:4)+(z<0?1:0);
    }

    private static final int NO_SUN_SPECULAR=8;

    private static void emitQuad(Work t,int at,TerrainTable.Entry[] table){
        int[] q=t.quads,order=QUADS[q[at+4]&3];
        for(int i=0;i<6;i+=3)emitTriangle(t,q[at+order[i]],q[at+order[i+1]],q[at+order[i+2]],table);
    }

    private static void emitTriangle(Work t,int a,int b,int c,TerrainTable.Entry[] table){
        if(t.size+CORNER*3>t.out.length)t.out=Arrays.copyOf(t.out,t.out.length*2);
        float ux=t.x[b]-t.x[a],uy=t.y[b]-t.y[a],uz=t.z[b]-t.z[a],vx=t.x[c]-t.x[a],vy=t.y[c]-t.y[a],vz=t.z[c]-t.z[a];
        float fx=uy*vz-uz*vy,fy=uz*vx-ux*vz,fz=ux*vy-uy*vx,length=(float)Math.sqrt(fx*fx+fy*fy+fz*fz);
        if(length<1e-9f){fx=0;fy=1;fz=0;}else{fx/=length;fy/=length;fz/=length;}
        int grassCorners=(t.mat[a]==GRASS?1:0)+(t.mat[b]==GRASS?1:0)+(t.mat[c]==GRASS?1:0);
        if(grassCorners>0&&fy>GRASS_SLOPE_LOW){
            if(t.grassSize+GRASS_STRIDE>t.grass.length)t.grass=Arrays.copyOf(t.grass,t.grass.length*2);
            float[] g=t.grass;
            int at=t.grassSize;
            g[at]=t.x[a];g[at+1]=t.y[a];g[at+2]=t.z[a];
            g[at+3]=ux;g[at+4]=uy;g[at+5]=uz;
            g[at+6]=vx;g[at+7]=vy;g[at+8]=vz;
            g[at+9]=grassCorners/3f*Math.min((fy-GRASS_SLOPE_LOW)/(GRASS_SLOPE_HIGH-GRASS_SLOPE_LOW),1f);
            t.grassSize=at+GRASS_STRIDE;
        }
        int ta=0,tb=0,tc=0,aa=0,ab=0,ac=0;
        byte[] out=t.out;
        int start=t.size;
        for(int k=0;k<3;k++){
            int v=k==0?a:k==1?b:c,material=t.mat[v]&255;
            TerrainTable.Entry entry=table[Math.min(material,table.length-1)];
            float sx=t.nx[v],sy=t.ny[v],sz=t.nz[v],px=sx,py=sy,pz=sz;
            if(entry.type()==TerrainTable.HARD){sx=fx;sy=fy;sz=fz;px=fx;py=fy;pz=fz;}
            else if(entry.type()==TerrainTable.HARDSOFT){
                if(fx*sx+fy*sy+fz*sz<=.75f){px=fx;py=fy;pz=fz;}
                sx=fx;sy=fy;sz=fz;
            }
            int axis=axis(px,py,pz,entry.cube());
            int texture=material*3+(axis<8?1:axis<13?0:2);
            if(k==0){ta=texture;aa=axis;}else if(k==1){tb=texture;ab=axis;}else{tc=texture;ac=axis;}
            int p=start+k*CORNER;
            short2(out,p,Math.round(t.x[v]*SCALE));
            short2(out,p+2,Math.round(t.y[v]*SCALE));
            short2(out,p+4,Math.round(t.z[v]*SCALE));
            short2(out,p+6,k+1|(material==GRASS?NO_SUN_SPECULAR:0));
            out[p+8]=(byte)(int)(sx*127f+127.5f);
            out[p+9]=(byte)(int)(sy*127f+127.5f);
            out[p+10]=(byte)(int)(sz*127f+127.5f);
        }
        for(int k=0;k<3;k++){
            int p=start+k*CORNER;
            out[p+11]=t.rnd[a];
            out[p+12]=(byte)ta;out[p+13]=(byte)tb;out[p+14]=(byte)tc;out[p+15]=t.rnd[b];
            out[p+16]=(byte)aa;out[p+17]=(byte)ab;out[p+18]=(byte)ac;out[p+19]=t.rnd[c];
        }
        t.size=start+CORNER*3;
    }

    private static void emitWaterQuad(Work t,int at,boolean cube){
        int[] q=t.quads,order=QUADS[q[at+4]&3];
        for(int i=0;i<6;i+=3){
            if(t.size+CORNER*3>t.out.length)t.out=Arrays.copyOf(t.out,t.out.length*2);
            int a=q[at+order[i]],b=q[at+order[i+1]],c=q[at+order[i+2]];
            for(int k=0;k<3;k++){
                int v=k==0?a:k==1?b:c,p=t.size+k*CORNER;
                short2(t.out,p,Math.round(t.x[v]*SCALE));
                short2(t.out,p+2,Math.round(t.y[v]*SCALE));
                short2(t.out,p+4,Math.round(t.z[v]*SCALE));
                short2(t.out,p+6,k+1);
                t.out[p+8]=(byte)(int)(t.nx[v]*127f+127.5f);
                t.out[p+9]=(byte)(int)(t.ny[v]*127f+127.5f);
                t.out[p+10]=(byte)(int)(t.nz[v]*127f+127.5f);
                t.out[p+11]=t.rnd[a];
                t.out[p+12]=t.wave[a];t.out[p+13]=t.wave[b];t.out[p+14]=t.wave[c];
                t.out[p+15]=t.rnd[b];
                t.out[p+16]=(byte)axis(t.nx[a],t.ny[a],t.nz[a],cube);t.out[p+17]=(byte)axis(t.nx[b],t.ny[b],t.nz[b],cube);t.out[p+18]=(byte)axis(t.nx[c],t.ny[c],t.nz[c],cube);
                t.out[p+19]=t.rnd[c];
            }
            t.size+=CORNER*3;
        }
    }

    private static void short2(byte[] out,int at,int value){out[at]=(byte)value;out[at+1]=(byte)(value>>8);}
}
