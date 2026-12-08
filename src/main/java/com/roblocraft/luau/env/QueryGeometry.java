package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.vm.LuaVector;
import org.joml.Vector3d;
import java.util.ArrayList;

public final class QueryGeometry {
    public record Shape(RbxCFrame c, double x, double y, double z, String kind, float[][] vertices) {
        public Shape(RbxCFrame c, double x, double y, double z, String kind) { this(c, x, y, z, kind, null); }
        public Shape(BasePart p) { this(p.bodyFrame(), halfWidth(p, p.sx, false), halfWidth(p, p.sy, true), halfWidth(p, p.sz, true), p.shape); }
        private static double halfWidth(BasePart p, float side, boolean round) {
            if ("Ball".equals(p.shape)) return Math.min(p.sx, Math.min(p.sy, p.sz)) / 2.0;
            if (round && "Cylinder".equals(p.shape)) return Math.min(p.sy, p.sz) / 2.0;
            return side / 2.0;
        }
        public Shape shift(Vector3d d) { return new Shape(PartClasses.withPosition(c, (float)(c.x + d.x), (float)(c.y + d.y), (float)(c.z + d.z)), x, y, z, kind, vertices); }
        public Vector3d support(Vector3d d) {
            double dx = c.r00*d.x+c.r10*d.y+c.r20*d.z, dy=c.r01*d.x+c.r11*d.y+c.r21*d.z, dz=c.r02*d.x+c.r12*d.y+c.r22*d.z;
            double px,py,pz;
            if (vertices != null) {
                double best=-Double.MAX_VALUE;px=py=pz=0;
                for (float[] p:vertices) { double v=p[0]*dx+p[1]*dy+p[2]*dz; if(v>best){best=v;px=p[0];py=p[1];pz=p[2];} }
            } else if (kind.equals("Ball")) {
                double n = Math.sqrt(dx*dx*x*x+dy*dy*y*y+dz*dz*z*z);
                if (n < 1e-15) { px=x; py=0; pz=0; }
                else { px=dx*x*x/n; py=dy*y*y/n; pz=dz*z*z/n; }
            } else if (kind.equals("Cylinder")) {
                double n=Math.hypot(dy*y,dz*z);
                px=dx>=0?x:-x; py=n<1e-15?y:dy*y*y/n; pz=n<1e-15?0:dz*z*z/n;
            } else {
                px=dx>=0?x:-x; py=dy>=0?y:-y; pz=dz>=0?z:-z;
                if (kind.equals("Wedge") || kind.equals("CornerWedge")) {
                    double best=-Double.MAX_VALUE;
                    double[][] points=kind.equals("Wedge")?new double[][]{{-x,-y,-z},{x,-y,-z},{-x,-y,z},{x,-y,z},{-x,y,z},{x,y,z}}:
                        new double[][]{{-x,-y,-z},{x,-y,-z},{-x,-y,z},{x,-y,z},{x,y,-z}};
                    for (double[] p:points) { double v=p[0]*dx+p[1]*dy+p[2]*dz; if(v>best){best=v;px=p[0];py=p[1];pz=p[2];} }
                }
            }
            return new Vector3d(c.x+c.r00*px+c.r01*py+c.r02*pz,c.y+c.r10*px+c.r11*py+c.r12*pz,c.z+c.r20*px+c.r21*py+c.r22*pz);
        }
        public double[] bounds() {
            double ex=Math.abs(c.r00)*x+Math.abs(c.r01)*y+Math.abs(c.r02)*z, ey=Math.abs(c.r10)*x+Math.abs(c.r11)*y+Math.abs(c.r12)*z, ez=Math.abs(c.r20)*x+Math.abs(c.r21)*y+Math.abs(c.r22)*z;
            return new double[]{c.x-ex,c.y-ey,c.z-ez,c.x+ex,c.y+ey,c.z+ez};
        }
    }
    public record Contact(double distance, Vector3d normal, Vector3d point) {}
    record Vertex(Vector3d v, Vector3d b) {}
    record Closest(Vector3d v, Vector3d b, double[] weights) {}
    static Closest closest(ArrayList<Vertex> points) {
        int n=points.size(); double best=Double.MAX_VALUE; Closest result=null;
        for(int mask=1;mask<(1<<n);mask++) {
            int count=Integer.bitCount(mask); int[] ids=new int[count]; int k=0;
            for(int i=0;i<n;i++)if((mask&(1<<i))!=0)ids[k++]=i;
            double[][] m=new double[count+1][count+2];
            for(int i=0;i<count;i++){for(int j=0;j<count;j++)m[i][j]=points.get(ids[i]).v.dot(points.get(ids[j]).v);m[i][count]=1;m[count][i]=1;}
            m[count][count+1]=1;
            boolean valid=true;
            for(int i=0;i<=count;i++) {
                int pivot=i;for(int j=i+1;j<=count;j++)if(Math.abs(m[j][i])>Math.abs(m[pivot][i]))pivot=j;
                if(Math.abs(m[pivot][i])<1e-14){valid=false;break;}
                double[] row=m[i];m[i]=m[pivot];m[pivot]=row;double divisor=m[i][i];for(int j=i;j<count+2;j++)m[i][j]/=divisor;
                for(int j=0;j<=count;j++)if(j!=i){double f=m[j][i];for(int t=i;t<count+2;t++)m[j][t]-=f*m[i][t];}
            }
            if(!valid)continue;
            Vector3d v=new Vector3d(),b=new Vector3d();double[] w=new double[n];
            for(int i=0;i<count;i++){double t=m[i][count+1];if(t< -1e-8){valid=false;break;}w[ids[i]]=Math.max(0,t);v.fma(w[ids[i]],points.get(ids[i]).v);b.fma(w[ids[i]],points.get(ids[i]).b);}
            if(valid&&v.lengthSquared()<best){best=v.lengthSquared();result=new Closest(v,b,w);}
        }
        return result;
    }
    public static Contact distance(Shape a, Shape b) {
        Vector3d d=new Vector3d(a.c.x-b.c.x,a.c.y-b.c.y,a.c.z-b.c.z);if(d.lengthSquared()<1e-12)d.set(1,0,0);
        ArrayList<Vertex> simplex=new ArrayList<>(4);Closest q=null;
        for(int iteration=0;iteration<48;iteration++) {
            Vector3d pa=a.support(new Vector3d(d).negate()),pb=b.support(d),v=pa.sub(pb);
            if(q!=null&&q.v.lengthSquared()-q.v.dot(v)<1e-9*Math.max(1,q.v.lengthSquared()))break;
            simplex.add(new Vertex(v,pb));q=closest(simplex);if(q==null)break;
            if(q.v.lengthSquared()<1e-12)return new Contact(0,new Vector3d(d).normalize(),q.b);
            for(int i=simplex.size()-1;i>=0;i--)if(q.weights[i]<1e-9)simplex.remove(i);
            d.set(q.v);
        }
        if(q==null)return new Contact(Double.POSITIVE_INFINITY,new Vector3d(0,1,0),new Vector3d());
        double length=q.v.length();return new Contact(length,new Vector3d(q.v).div(Math.max(length,1e-15)),q.b);
    }
    public static Contact cast(Shape a, Shape b, Vector3d direction) {
        if(a.x==0&&a.y==0&&a.z==0)return ray(a,b,direction);
        double len=direction.length();if(len<1e-12)return null;
        Vector3d unit=new Vector3d(direction).div(len);double t=0;Contact c=distance(a,b);
        if(c.distance<1e-5)return null;
        for(int i=0;i<64;i++) {
            if(c.distance<1e-5)return faceContact(a.shift(new Vector3d(unit).mul(t)),b,unit,new Contact(t,c.normal,c.point));
            double closing=-unit.dot(c.normal);if(closing<=1e-10)return null;
            t+=c.distance/closing;if(t>len+1e-5)return null;
            c=distance(a.shift(new Vector3d(unit).mul(t)),b);
        }
        return null;
    }
    private static Contact faceContact(Shape a,Shape b,Vector3d unit,Contact fallback){
        if(!b.kind.equals("Block")||!(a.kind.equals("Block")||a.kind.equals("Ball")))return fallback;
        RbxCFrame f=b.c,g=a.c;
        double[][] axes={{f.r00,f.r10,f.r20},{f.r01,f.r11,f.r21},{f.r02,f.r12,f.r22}};
        double[][] own={{g.r00,g.r10,g.r20},{g.r01,g.r11,g.r21},{g.r02,g.r12,g.r22}};
        double[] half={b.x,b.y,b.z},size={a.x,a.y,a.z},p=new double[3],reach=new double[3];
        double rx=g.x-f.x,ry=g.y-f.y,rz=g.z-f.z;
        boolean ball=a.kind.equals("Ball");
        double bestAlign=0;int face=0;double bestGap=Double.NEGATIVE_INFINITY;
        for(int i=0;i<3;i++){
            p[i]=axes[i][0]*rx+axes[i][1]*ry+axes[i][2]*rz;
            if(ball)reach[i]=size[0];
            else for(int j=0;j<3;j++)reach[i]+=Math.abs(axes[i][0]*own[j][0]+axes[i][1]*own[j][1]+axes[i][2]*own[j][2])*size[j];
            double gap=Math.abs(p[i])-half[i]-reach[i];
            if(gap>bestGap){bestGap=gap;face=i;}
        }
        if(bestGap<-1e-3)return fallback;
        double sign=p[face]<0?-1:1;
        Vector3d normal=new Vector3d(axes[face][0],axes[face][1],axes[face][2]).mul(sign);
        if(normal.dot(unit)>=0)return fallback;
        if(!ball){
            for(int j=0;j<3;j++)bestAlign=Math.max(bestAlign,Math.abs(axes[face][0]*own[j][0]+axes[face][1]*own[j][1]+axes[face][2]*own[j][2]));
            if(bestAlign<1-1e-4)return fallback;
        }
        Vector3d point=new Vector3d(f.x,f.y,f.z).fma(sign*half[face],new Vector3d(axes[face][0],axes[face][1],axes[face][2]));
        for(int i=0;i<3;i++){
            if(i==face)continue;
            if(ball&&Math.abs(p[i])>half[i])return fallback;
            double lo=Math.max(p[i]-(ball?0:reach[i]),-half[i]),hi=Math.min(p[i]+(ball?0:reach[i]),half[i]);
            point.fma((lo+hi)/2,new Vector3d(axes[i][0],axes[i][1],axes[i][2]));
        }
        return new Contact(fallback.distance,normal,point);
    }
    static Contact ray(Shape a,Shape b,Vector3d direction){
        RbxCFrame c=b.c;double px=a.c.x-c.x,py=a.c.y-c.y,pz=a.c.z-c.z;
        double[] p={c.r00*px+c.r10*py+c.r20*pz,c.r01*px+c.r11*py+c.r21*pz,c.r02*px+c.r12*py+c.r22*pz};
        double[] d={c.r00*direction.x+c.r10*direction.y+c.r20*direction.z,c.r01*direction.x+c.r11*direction.y+c.r21*direction.z,c.r02*direction.x+c.r12*direction.y+c.r22*direction.z};
        double t=0,exit=1;Vector3d normal=new Vector3d();boolean inside=true;
        if(b.kind.equals("Ball")){
            double A=0,B=0,C=-1;double[] r={b.x,b.y,b.z};for(int i=0;i<3;i++){if(r[i]<=0)return null;double pi=p[i]/r[i],di=d[i]/r[i];A+=di*di;B+=2*pi*di;C+=pi*pi;}
            if(C<0)return null;double disc=B*B-4*A*C;if(disc<0||A<1e-20)return null;t=(-B-Math.sqrt(disc))/(2*A);if(t<0||t>1)return null;
            normal.set((p[0]+d[0]*t)/(b.x*b.x),(p[1]+d[1]*t)/(b.y*b.y),(p[2]+d[2]*t)/(b.z*b.z)).normalize();
        }else{
            ArrayList<double[]> planes=new ArrayList<>();planes.add(new double[]{1,0,0,b.x});planes.add(new double[]{-1,0,0,b.x});planes.add(new double[]{0,1,0,b.y});planes.add(new double[]{0,-1,0,b.y});planes.add(new double[]{0,0,1,b.z});planes.add(new double[]{0,0,-1,b.z});
            if(b.kind.equals("Wedge"))planes.add(new double[]{0,1/b.y,-1/b.z,0});
            if(b.kind.equals("CornerWedge")){planes.add(new double[]{0,1/b.y,1/b.z,0});planes.add(new double[]{-1/b.x,1/b.y,0,0});}
            if(b.kind.equals("Cylinder")){
                planes.removeIf(v->v[0]==0);double A=d[1]*d[1]/(b.y*b.y)+d[2]*d[2]/(b.z*b.z),B=2*(p[1]*d[1]/(b.y*b.y)+p[2]*d[2]/(b.z*b.z)),C=p[1]*p[1]/(b.y*b.y)+p[2]*p[2]/(b.z*b.z)-1;
                if(C>0)inside=false;
                if(A<1e-20){if(C>0)return null;}else{double disc=B*B-4*A*C;if(disc<0)return null;double lo=(-B-Math.sqrt(disc))/(2*A),hi=(-B+Math.sqrt(disc))/(2*A);if(lo>t){t=lo;normal.set(0,(p[1]+d[1]*t)/(b.y*b.y),(p[2]+d[2]*t)/(b.z*b.z)).normalize();}exit=Math.min(exit,hi);}
            }
            boolean touching=false;
            for(double[] plane:planes){double dist=plane[0]*p[0]+plane[1]*p[1]+plane[2]*p[2]-plane[3],den=plane[0]*d[0]+plane[1]*d[1]+plane[2]*d[2];if(dist>1e-8)inside=false;if(Math.abs(den)<1e-15){if(dist>0)return null;continue;}double time=-dist/den;if(den<0){if(dist>-1e-8)touching=true;if(time>t||(time==0&&dist>-1e-8)){t=time;normal.set(plane[0],plane[1],plane[2]).normalize();}}else exit=Math.min(exit,time);if(t>exit)return null;}
            if((inside&&!touching)||t<0||t>1)return null;
        }
        Vector3d n=new Vector3d(c.r00*normal.x+c.r01*normal.y+c.r02*normal.z,c.r10*normal.x+c.r11*normal.y+c.r12*normal.z,c.r20*normal.x+c.r21*normal.y+c.r22*normal.z);
        return new Contact(t*direction.length(),n,new Vector3d(a.c.x,a.c.y,a.c.z).fma(t,direction));
    }
    public static LuaVector vector(Vector3d v) { return new LuaVector((float)v.x,(float)v.y,(float)v.z); }
    public static LuaVector closestSurface(BasePart part,LuaVector point){
        Shape shape=new Shape(part);Contact contact=distance(point(point),shape);
        if(contact.distance()>1e-5)return vector(contact.point());
        float[] local=part.cframe.pointToObject(point.x,point.y,point.z);double[] p={local[0],local[1],local[2]},r={shape.x,shape.y,shape.z};
        double[] result=p.clone();
        if(shape.kind.equals("Ball"))result=ellipse(p,r);
        else if(shape.kind.equals("Cylinder")){
            double[] side=ellipse(new double[]{p[1],p[2]},new double[]{r[1],r[2]});double cap=r[0]-Math.abs(p[0]);
            if(cap<=Math.hypot(side[0]-p[1],side[1]-p[2]))result[0]=p[0]>=0?r[0]:-r[0];else{result[1]=side[0];result[2]=side[1];}
        }else{
            double closest=Double.POSITIVE_INFINITY;double[] normal=new double[3];
            for(int i=0;i<3;i++){double d=r[i]-Math.abs(p[i]);if(d<closest){closest=d;java.util.Arrays.fill(normal,0);normal[i]=p[i]>=0?1:-1;}}
            if(shape.kind.equals("Wedge")||shape.kind.equals("CornerWedge")){
                double[][] slopes=shape.kind.equals("Wedge")?new double[][]{{0,1/r[1],-1/r[2]}}:new double[][]{{0,1/r[1],1/r[2]},{-1/r[0],1/r[1],0}};
                for(double[] n:slopes){double len=Math.sqrt(n[0]*n[0]+n[1]*n[1]+n[2]*n[2]);double d=-(n[0]*p[0]+n[1]*p[1]+n[2]*p[2])/len;if(d<closest){closest=d;for(int i=0;i<3;i++)normal[i]=n[i]/len;}}
            }
            for(int i=0;i<3;i++)result[i]+=closest*normal[i];
        }
        float[] world=part.cframe.pointToWorld((float)result[0],(float)result[1],(float)result[2]);return new LuaVector(world[0],world[1],world[2]);
    }
    static double[] ellipse(double[] p,double[] r){
        double smallest=Double.POSITIVE_INFINITY;int axis=0;for(int i=0;i<r.length;i++)if(r[i]*r[i]<smallest){smallest=r[i]*r[i];axis=i;}
        double low=-smallest+Math.max(1e-15,smallest*1e-12),high=0;double sum=0;
        for(int i=0;i<r.length;i++){double v=r[i]*p[i]/(r[i]*r[i]+low);sum+=v*v;}
        double[] result=new double[p.length];
        if(sum<1){double used=0;for(int i=0;i<r.length;i++)if(r[i]*r[i]>smallest+1e-12){result[i]=r[i]*r[i]*p[i]/(r[i]*r[i]-smallest);used+=result[i]*result[i]/(r[i]*r[i]);}result[axis]=r[axis]*Math.sqrt(Math.max(0,1-used));return result;}
        for(int step=0;step<80;step++){double t=(low+high)/2;sum=0;for(int i=0;i<r.length;i++){double v=r[i]*p[i]/(r[i]*r[i]+t);sum+=v*v;}if(sum>1)low=t;else high=t;}
        double t=(low+high)/2;for(int i=0;i<r.length;i++)result[i]=r[i]*r[i]*p[i]/(r[i]*r[i]+t);return result;
    }
    public static Vector3d vector(LuaVector v) { return new Vector3d(v.x,v.y,v.z); }
    public static Shape point(LuaVector v) { return new Shape(PartClasses.withPosition(RbxCFrame.IDENTITY,v.x,v.y,v.z),0,0,0,"Block"); }
}
