package com.roblocraft.client;

import com.roblocraft.f3x.F3xGeometry;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

public final class PlaceShapes {
    public static final int FLOATS_PER_QUAD=32;
    private static final int CELLS=6,MAX_MESHES=1024,BRIDGE=1,NO_SUPPORTS=2;
    private static final float SIZE_SNAP=1024f;
    private static final double TILE=8,INNER=.74,RUNG=.26,BAY=2,ROOT_HALF=Math.sqrt(.5),BAND=RUNG*ROOT_HALF;
    private static final int[] QUAD_CORNERS={0,1,2,0,2,3};
    private static final int[][][] ALTERNATING={
        {{2,1,1,1},{2,-1,1,-1},{1,-1,2,1},{1,1,2,-1}},
        {{2,1,0,-1},{2,-1,0,1},{0,1,2,1},{0,-1,2,-1}},
        {{0,1,1,-1},{0,-1,1,1},{1,-1,0,-1},{1,1,0,1}}
    };
    private record Key(String shape,float x,float y,float z,int style){}
    private static final Map<Key,Mesh> MESHES=new LinkedHashMap<>(256,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<Key,Mesh> eldest){return size()>MAX_MESHES;}
    };

    public static final class Mesh {
        public final float[] quads;
        public final byte[] sides;
        private float[] triangles;
        Mesh(float[] quads,byte[] sides){this.quads=quads;this.sides=sides;}
        public float[] triangles(){
            if(triangles==null){
                triangles=new float[sides.length*18];
                int at=0;
                for(int i=0;i<sides.length;i++)for(int corner:QUAD_CORNERS)for(int axis=0;axis<3;axis++)triangles[at++]=quads[i*FLOATS_PER_QUAD+corner*8+axis];
            }
            return triangles;
        }
    }

    private static final class Builder {
        final double hx,hy,hz;
        float[] quads=new float[FLOATS_PER_QUAD*64];
        byte[] sides=new byte[64];
        int count;
        Builder(double hx,double hy,double hz){this.hx=hx;this.hy=hy;this.hz=hz;}
        double u(int side,double x,double z){return switch(side){case 2->x+hx;case 4->hz-z;case 5->z+hz;default->hx-x;};}
        double v(int side,double y,double z){return switch(side){case 0->hz-z;case 1->z+hz;default->hy-y;};}
        double[] flat(int side,double x,double y,double z,double nx,double ny,double nz){return new double[]{x,y,z,u(side,x,z)/TILE,v(side,y,z)/TILE,nx,ny,nz};}
        void quad(int side,double[] a,double[] b,double[] c,double[] d){
            double ex=b[0]-a[0],ey=b[1]-a[1],ez=b[2]-a[2],fx=c[0]-a[0],fy=c[1]-a[1],fz=c[2]-a[2];
            double gx=ey*fz-ez*fy,gy=ez*fx-ex*fz,gz=ex*fy-ey*fx;
            boolean flip=gx*a[5]+gy*a[6]+gz*a[7]<0;
            if(count==sides.length){quads=Arrays.copyOf(quads,quads.length*2);sides=Arrays.copyOf(sides,sides.length*2);}
            sides[count]=(byte)side;
            int at=count*FLOATS_PER_QUAD;
            for(double[] corner:flip?new double[][]{a,d,c,b}:new double[][]{a,b,c,d}){
                for(double value:corner)quads[at++]=(float)value;
            }
            count++;
        }
        void box(double[] lo,double[] hi,int skip){
            for(int axis=0;axis<3;axis++){
                if(axis==skip)continue;
                int e=(axis+1)%3,f=(axis+2)%3;
                for(int sign=0;sign<2;sign++){
                    int side=(axis==0?4:axis==1?0:2)+sign;
                    double[][] corners=new double[4][];
                    double[] normal=new double[3];
                    normal[axis]=sign==0?1:-1;
                    for(int i=0;i<4;i++){
                        double[] p=new double[3];
                        p[axis]=sign==0?hi[axis]:lo[axis];
                        p[e]=i==1||i==2?hi[e]:lo[e];
                        p[f]=i>=2?hi[f]:lo[f];
                        corners[i]=flat(side,p[0],p[1],p[2],normal[0],normal[1],normal[2]);
                    }
                    quad(side,corners[0],corners[1],corners[2],corners[3]);
                }
            }
        }
        Mesh done(){return new Mesh(Arrays.copyOf(quads,count*FLOATS_PER_QUAD),Arrays.copyOf(sides,count));}
    }

    private PlaceShapes(){}

    public static Mesh mesh(String shape,float x,float y,float z,int style){
        x=Math.round(x*SIZE_SNAP)/SIZE_SNAP;y=Math.round(y*SIZE_SNAP)/SIZE_SNAP;z=Math.round(z*SIZE_SNAP)/SIZE_SNAP;
        var key=new Key(shape,x,y,z,style);
        var mesh=MESHES.get(key);
        if(mesh==null){mesh=build(shape,Math.max(x,1e-4f),Math.max(y,1e-4f),Math.max(z,1e-4f),style);MESHES.put(key,mesh);}
        return mesh;
    }

    private static Mesh build(String shape,double x,double y,double z,int style){
        return switch(shape){
            case "Ball"->ball(Math.min(x,Math.min(y,z))/2);
            case "Cylinder"->cylinder(x/2,Math.min(y,z)/2);
            case "RbxWedge"->wedge(x/2,y/2,z/2);
            case "RbxCorner"->corner(x/2,y/2,z/2);
            case "RbxTruss"->truss(x,y,z,style);
            default->faces(shape,x,y,z);
        };
    }

    private static Mesh ball(double r){
        var out=new Builder(r,r,r);
        for(int side=0;side<6;side++)for(int i=0;i<CELLS;i++)for(int j=0;j<CELLS;j++)
            out.quad(side,ballVertex(out,side,i,j,r),ballVertex(out,side,i+1,j,r),ballVertex(out,side,i+1,j+1,r),ballVertex(out,side,i,j+1,r));
        return out.done();
    }

    private static double[] ballVertex(Builder out,int side,int i,int j,double r){
        double a=i*2d/CELLS-1,b=j*2d/CELLS-1,c=(side&1)==0?1:-1;
        double x=side<4?a:c,y=side<2?c:side<4?b:a,z=side<2||side>=4?b:c;
        double length=Math.sqrt(x*x+y*y+z*z),nx=x/length,ny=y/length,nz=z/length;
        return new double[]{nx*r,ny*r,nz*r,out.u(side,x*r,z*r)/TILE,out.v(side,y*r,z*r)/TILE,nx,ny,nz};
    }

    private static Mesh cylinder(double l,double r){
        var out=new Builder(l,r,r);
        for(int side=0;side<4;side++)for(int i=0;i<CELLS;i++){
            double[] a=rim(side,i),b=rim(side,i+1);
            out.quad(side,round(out,side,-l,a,r),round(out,side,-l,b,r),round(out,side,l,b,r),round(out,side,l,a,r));
            for(int cap=4;cap<6;cap++){
                double x=cap==4?l:-l,n=cap==4?1:-1;
                double[] middle=out.flat(cap,x,0,0,n,0,0),one=capVertex(out,cap,x,a,r,n),two=capVertex(out,cap,x,b,r,n);
                out.quad(cap,middle,one,two,two);
            }
        }
        return out.done();
    }

    private static double[] rim(int side,int i){
        double t=i*2d/CELLS-1,c=(side&1)==0?1:-1;
        return side<2?new double[]{c,t}:new double[]{t,c};
    }

    private static double[] round(Builder out,int side,double x,double[] box,double r){
        double length=Math.hypot(box[0],box[1]),ny=box[0]/length,nz=box[1]/length;
        return new double[]{x,ny*r,nz*r,out.u(side,x,box[1]*r)/TILE,out.v(side,box[0]*r,box[1]*r)/TILE,0,ny,nz};
    }

    private static double[] capVertex(Builder out,int cap,double x,double[] box,double r,double n){
        double length=Math.hypot(box[0],box[1]);
        return out.flat(cap,x,box[0]/length*r,box[1]/length*r,n,0,0);
    }

    private static Mesh wedge(double x,double y,double z){
        var out=new Builder(x,y,z);
        out.quad(1,out.flat(1,-x,-y,-z,0,-1,0),out.flat(1,x,-y,-z,0,-1,0),out.flat(1,x,-y,z,0,-1,0),out.flat(1,-x,-y,z,0,-1,0));
        out.quad(2,out.flat(2,-x,-y,z,0,0,1),out.flat(2,x,-y,z,0,0,1),out.flat(2,x,y,z,0,0,1),out.flat(2,-x,y,z,0,0,1));
        out.quad(5,out.flat(5,-x,-y,-z,-1,0,0),out.flat(5,-x,-y,z,-1,0,0),out.flat(5,-x,y,z,-1,0,0),out.flat(5,-x,y,z,-1,0,0));
        out.quad(4,out.flat(4,x,-y,z,1,0,0),out.flat(4,x,-y,-z,1,0,0),out.flat(4,x,y,z,1,0,0),out.flat(4,x,y,z,1,0,0));
        double length=Math.hypot(y,z),ny=z/length,nz=-y/length,slope=2*length/TILE,wide=2*x/TILE;
        double[] a={x,y,z,0,0,0,ny,nz},b={x,-y,-z,0,slope,0,ny,nz},c={-x,-y,-z,wide,slope,0,ny,nz},d={-x,y,z,wide,0,0,ny,nz};
        out.quad(0,a,b,c,d);
        return out.done();
    }

    private static Mesh corner(double x,double y,double z){
        var out=new Builder(x,y,z);
        out.quad(1,out.flat(1,-x,-y,-z,0,-1,0),out.flat(1,x,-y,-z,0,-1,0),out.flat(1,x,-y,z,0,-1,0),out.flat(1,-x,-y,z,0,-1,0));
        out.quad(4,out.flat(4,x,-y,z,1,0,0),out.flat(4,x,-y,-z,1,0,0),out.flat(4,x,y,-z,1,0,0),out.flat(4,x,y,-z,1,0,0));
        out.quad(3,out.flat(3,x,-y,-z,0,0,-1),out.flat(3,-x,-y,-z,0,0,-1),out.flat(3,x,y,-z,0,0,-1),out.flat(3,x,y,-z,0,0,-1));
        double lengthA=Math.hypot(x,y),nx=-y/lengthA,nyA=x/lengthA,slopeA=2*lengthA/TILE;
        double[] a={x,y,-z,0,0,nx,nyA,0},b={-x,-y,-z,0,slopeA,nx,nyA,0},c={-x,-y,z,2*z/TILE,slopeA,nx,nyA,0};
        out.quad(5,a,b,c,c);
        double lengthB=Math.hypot(z,y),nyB=z/lengthB,nz=y/lengthB,slopeB=2*lengthB/TILE,wide=2*x/TILE;
        double[] d={x,y,-z,wide,0,0,nyB,nz},e={-x,-y,z,0,slopeB,0,nyB,nz},f={x,-y,z,wide,slopeB,0,nyB,nz};
        out.quad(2,d,e,f,f);
        return out.done();
    }

    private static Mesh truss(double x,double y,double z,int style){
        int axis=x>=y&&x>=z?0:y>=z?1:2,b=(axis+1)%3,c=(axis+2)%3;
        double[] size={x,y,z};
        var out=new Builder(x/2,y/2,z/2);
        int bays=Math.max(1,(int)Math.floor(size[axis]/BAY));
        double start=-size[axis]/2,end=start+bays*BAY;
        for(int i=0;i<4;i++){
            double[] lo=new double[3],hi=new double[3];
            lo[axis]=start;hi[axis]=end;
            span(lo,hi,b,(i&1)==0);
            span(lo,hi,c,(i&2)==0);
            out.box(lo,hi,-1);
        }
        for(int bay=0;bay<=bays;bay++){
            double at=start+bay*BAY;
            for(int i=0;i<4;i++){
                int radial=i<2?b:c,tangent=i<2?c:b;
                double[] lo=new double[3],hi=new double[3];
                lo[axis]=Math.max(start,at-RUNG);hi[axis]=Math.min(end,at+RUNG);
                span(lo,hi,radial,(i&1)==0);
                lo[tangent]=-INNER;hi[tangent]=INNER;
                out.box(lo,hi,tangent);
            }
        }
        if(bays>1&&style!=NO_SUPPORTS)for(int bay=0;bay<bays;bay++){
            double center=start+(bay+.5)*BAY;
            if(style==BRIDGE){
                int face=axis==0?2:0,tangent=axis==1?2:1,slope=(axis==1?1:-1)*(bay>=bays/2?1:-1);
                diagonal(out,axis,face,1,tangent,center,slope);
                diagonal(out,axis,face,-1,tangent,center,slope);
            }else for(int[] side:ALTERNATING[axis])diagonal(out,axis,side[0],side[1],side[2],center,bay%2==0?side[3]:-side[3]);
        }
        return out.done();
    }

    private static void span(double[] lo,double[] hi,int axis,boolean positive){
        lo[axis]=positive?INNER:-1;
        hi[axis]=positive?1:-INNER;
    }

    private static void diagonal(Builder out,int axis,int face,int sign,int tangent,double center,int slope){
        double[][] outline={{INNER,INNER-BAND},{INNER,INNER},{INNER-BAND,INNER},{-INNER,BAND-INNER},{-INNER,-INNER},{BAND-INNER,-INNER}};
        int side=(face==0?4:face==1?0:2)+(sign>0?0:1),inner=side^1;
        for(int layer=0;layer<2;layer++){
            double depth=sign*(layer==0?1:INNER);
            double[] normal=new double[3];
            normal[face]=layer==0?sign:-sign;
            double[][] v=new double[6][];
            for(int i=0;i<6;i++)v[i]=barVertex(axis,face,tangent,center,slope,outline[i][0],outline[i][1],depth,(outline[i][0]-outline[i][1])*ROOT_HALF/TILE,normal);
            int id=layer==0?side:inner;
            out.quad(id,v[0],v[1],v[2],v[2]);
            out.quad(id,v[0],v[2],v[3],v[5]);
            out.quad(id,v[3],v[4],v[5],v[5]);
        }
        for(int wall=0;wall<2;wall++){
            double[] from=outline[wall==0?2:5],to=outline[wall==0?3:0],normal=new double[3];
            normal[tangent]=(wall==0?-1:1)*ROOT_HALF;
            normal[axis]=(wall==0?1:-1)*slope*ROOT_HALF;
            double[] a=barVertex(axis,face,tangent,center,slope,from[0],from[1],sign*1d,(sign*1d)/TILE,normal),b=barVertex(axis,face,tangent,center,slope,to[0],to[1],sign*1d,(sign*1d)/TILE,normal);
            double[] c=barVertex(axis,face,tangent,center,slope,to[0],to[1],sign*INNER,(sign*INNER)/TILE,normal),d=barVertex(axis,face,tangent,center,slope,from[0],from[1],sign*INNER,(sign*INNER)/TILE,normal);
            out.quad(side,a,b,c,d);
        }
    }

    private static double[] barVertex(int axis,int face,int tangent,double center,int slope,double across,double along,double depth,double u,double[] normal){
        double[] p=new double[3];
        p[tangent]=across;
        p[axis]=center+slope*along;
        p[face]=depth;
        return new double[]{p[0],p[1],p[2],u,(across+along)*ROOT_HALF/TILE,normal[0],normal[1],normal[2]};
    }

    private static Mesh faces(String shape,double x,double y,double z){
        var out=new Builder(x/2,y/2,z/2);
        for(var face:F3xGeometry.faces(shape)){
            double nx=face.nx()/x,ny=face.ny()/y,nz=face.nz()/z,length=Math.sqrt(nx*nx+ny*ny+nz*nz);
            double[][] corners=new double[4][];
            for(int i=0;i<4;i++){
                float[] p=face.points()[i];
                corners[i]=out.flat(face.side(),p[0]*x,p[1]*y,p[2]*z,nx/length,ny/length,nz/length);
            }
            out.quad(face.side(),corners[0],corners[1],corners[2],corners[3]);
        }
        return out.done();
    }
}
