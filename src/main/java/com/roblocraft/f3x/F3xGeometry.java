package com.roblocraft.f3x;

import com.roblocraft.parts.PhysicsPartEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;

public final class F3xGeometry {
    public record Face(float[][] points, float nx, float ny, float nz, int side) {}
    private record Rod(Vector3d center, Vector3d size, Quaterniond rotation) {}
    private static final Map<String, List<Face>> FACES = new HashMap<>();
    private static final List<Rod> TRUSS = new ArrayList<>();
    private static final List<List<Face>> CONNECTORS = new ArrayList<>();
    private static boolean initialized;

    static {
        List<Face> box = new ArrayList<>();
        cuboid(box, new Vector3d(), new Vector3d(1), new Quaterniond());
        FACES.put("Normal", List.copyOf(box));
        for (String name : List.of("Seat", "VehicleSeat", "Spawn", "Brick")) FACES.put(name, FACES.get("Normal"));
        List<Face> wedge = new ArrayList<>();
        polygon(wedge, 1, p(-.5,-.5,-.5), p(.5,-.5,-.5), p(.5,-.5,.5), p(-.5,-.5,.5));
        polygon(wedge, 3, p(.5,-.5,-.5), p(-.5,-.5,-.5), p(-.5,.5,-.5), p(.5,.5,-.5));
        polygon(wedge, 0, p(-.5,.5,-.5), p(-.5,-.5,.5), p(.5,-.5,.5), p(.5,.5,-.5));
        polygon(wedge, 4, p(.5,-.5,.5), p(.5,-.5,-.5), p(.5,.5,-.5));
        polygon(wedge, 5, p(-.5,-.5,-.5), p(-.5,-.5,.5), p(-.5,.5,-.5));
        FACES.put("Wedge", List.copyOf(wedge));
        List<Face> corner = new ArrayList<>();
        polygon(corner, 1, p(-.5,-.5,-.5), p(.5,-.5,-.5), p(.5,-.5,.5), p(-.5,-.5,.5));
        polygon(corner, 3, p(.5,-.5,-.5), p(-.5,-.5,-.5), p(-.5,.5,-.5));
        polygon(corner, 5, p(-.5,-.5,-.5), p(-.5,-.5,.5), p(-.5,.5,-.5));
        polygon(corner, 0, p(-.5,.5,-.5), p(-.5,-.5,.5), p(.5,-.5,.5));
        polygon(corner, 4, p(-.5,.5,-.5), p(.5,-.5,.5), p(.5,-.5,-.5));
        FACES.put("Corner", List.copyOf(corner));
        List<Face> placeWedge = new ArrayList<>();
        polygon(placeWedge, 1, p(-.5,-.5,-.5), p(.5,-.5,-.5), p(.5,-.5,.5), p(-.5,-.5,.5));
        polygon(placeWedge, 2, p(-.5,-.5,.5), p(.5,-.5,.5), p(.5,.5,.5), p(-.5,.5,.5));
        polygon(placeWedge, 0, p(.5,.5,.5), p(.5,-.5,-.5), p(-.5,-.5,-.5), p(-.5,.5,.5));
        polygon(placeWedge, 5, p(-.5,-.5,-.5), p(-.5,-.5,.5), p(-.5,.5,.5));
        polygon(placeWedge, 4, p(.5,-.5,.5), p(.5,-.5,-.5), p(.5,.5,.5));
        FACES.put("RbxWedge", List.copyOf(placeWedge));
        List<Face> placeCorner = new ArrayList<>();
        polygon(placeCorner, 1, p(-.5,-.5,-.5), p(.5,-.5,-.5), p(.5,-.5,.5), p(-.5,-.5,.5));
        polygon(placeCorner, 4, p(.5,-.5,.5), p(.5,-.5,-.5), p(.5,.5,-.5));
        polygon(placeCorner, 3, p(.5,-.5,-.5), p(-.5,-.5,-.5), p(.5,.5,-.5));
        polygon(placeCorner, 0, p(.5,.5,-.5), p(-.5,-.5,-.5), p(-.5,-.5,.5));
        polygon(placeCorner, 2, p(.5,.5,-.5), p(-.5,-.5,.5), p(.5,-.5,.5));
        FACES.put("RbxCorner", List.copyOf(placeCorner));
        FACES.put("Ball", sphere());
        FACES.put("Sphere", FACES.get("Ball"));
        FACES.put("Cylinder", cylinder());
        for (double x : new double[]{-.45,.45}) for (double z : new double[]{-.45,.45}) rod(new Vector3d(x,-.5,z),new Vector3d(x,.5,z),.10);
        for (int i=0;i<=4;i++) {
            double y=-.46+i*.23;
            for (double z : new double[]{-.45,.45}) rod(new Vector3d(-.45,y,z),new Vector3d(.45,y,z),.08);
            for (double x : new double[]{-.45,.45}) rod(new Vector3d(x,y,-.45),new Vector3d(x,y,.45),.08);
            if(i<4) for(double z:new double[]{-.45,.45}) rod(new Vector3d(i%2==0?-.45:.45,y,z),new Vector3d(i%2==0?.45:-.45,y+.23,z),.06);
        }
        List<Face> truss = new ArrayList<>();
        for (Rod rod : TRUSS) cuboid(truss, rod.center, rod.size, rod.rotation);
        FACES.put("Truss", List.copyOf(truss));
        Vector3d[] normals={new Vector3d(0,1,0),new Vector3d(0,-1,0),new Vector3d(0,0,1),new Vector3d(0,0,-1),new Vector3d(1,0,0),new Vector3d(-1,0,0)};
        for(Vector3d normal:normals) {
            List<Face> connector=new ArrayList<>();
            Quaterniond q=new Quaterniond().rotationTo(new Vector3d(1,0,0),normal);
            Vector3d center=new Vector3d(normal).mul(.58);
            for(Face face:FACES.get("Cylinder")) {
                float[][] points=new float[4][];
                for(int i=0;i<4;i++){float[] p=face.points()[i];Vector3d v=q.transform(new Vector3d(p[0]*.16,p[1]*.14,p[2]*.14)).add(center);points[i]=p(v.x,v.y,v.z);}
                Vector3d n=q.transform(new Vector3d(face.nx(),face.ny(),face.nz()));
                connector.add(new Face(points,(float)n.x,(float)n.y,(float)n.z,face.side()));
            }
            CONNECTORS.add(List.copyOf(connector));
        }
    }

    private F3xGeometry() {}
    public static List<Face> faces(String shape) { return FACES.getOrDefault(shape, FACES.get("Normal")); }
    public static List<Face> connectorFaces(int side) { return CONNECTORS.get(side); }

    public record RayHit(Vec3 position, int side, Vec3 normal) {}

    public static Optional<RayHit> raycast(String shape, Vector3d center, Vector3d size,
                                           Quaterniond rotation, Vec3 start, Vec3 end) {
        Quaterniond inverse = new Quaterniond(rotation).conjugate();
        Vector3d from = inverse.transform(new Vector3d(start.x, start.y, start.z).sub(center));
        Vector3d to = inverse.transform(new Vector3d(end.x, end.y, end.z).sub(center));
        if (shape.equals("Normal") || shape.equals("Seat") || shape.equals("VehicleSeat") || shape.equals("Spawn") || shape.equals("RbxTruss")) {
            var hit = new AABB(-size.x/2, -size.y/2, -size.z/2, size.x/2, size.y/2, size.z/2)
                .clip(new Vec3(from.x, from.y, from.z), new Vec3(to.x, to.y, to.z));
            if (hit.isEmpty()) return Optional.empty();
            Vec3 point = hit.get();
            double[] distances = {Math.abs(point.y-size.y/2), Math.abs(point.y+size.y/2),
                Math.abs(point.z-size.z/2), Math.abs(point.z+size.z/2), Math.abs(point.x-size.x/2), Math.abs(point.x+size.x/2)};
            int side = 0;
            for (int i=1; i<6; i++) if (distances[i]<distances[side]) side=i;
            Vector3d normal = new Vector3d(side==4?1:side==5?-1:0, side==0?1:side==1?-1:0, side==2?1:side==3?-1:0);
            Vector3d world = rotation.transform(new Vector3d(point.x, point.y, point.z)).add(center);
            rotation.transform(normal);
            return Optional.of(new RayHit(new Vec3(world.x, world.y, world.z), side, new Vec3(normal.x, normal.y, normal.z)));
        }
        from.div(size); to.div(size);
        Vector3d direction = new Vector3d(to).sub(from);
        double nearest = Double.POSITIVE_INFINITY;
        Face selected = null;
        for (Face face : faces(shape)) {
            float[][] points = face.points();
            Vector3d a = new Vector3d(points[0][0], points[0][1], points[0][2]);
            for (int i=1; i<points.length-1; i++) {
                Vector3d edge1 = new Vector3d(points[i][0], points[i][1], points[i][2]).sub(a);
                Vector3d edge2 = new Vector3d(points[i+1][0], points[i+1][1], points[i+1][2]).sub(a);
                Vector3d cross = new Vector3d(direction).cross(edge2);
                double determinant = edge1.dot(cross);
                if (Math.abs(determinant)<1e-12) continue;
                Vector3d offset = new Vector3d(from).sub(a);
                double u = offset.dot(cross)/determinant;
                Vector3d q = new Vector3d(offset).cross(edge1);
                double v = direction.dot(q)/determinant, t = edge2.dot(q)/determinant;
                if (u>=-1e-9 && v>=-1e-9 && u+v<=1+1e-9 && t>=0 && t<=1 && t<nearest) {
                    nearest=t; selected=face;
                }
            }
        }
        if (selected==null) return Optional.empty();
        Vector3d world = rotation.transform(new Vector3d(direction).mul(nearest).add(from).mul(size)).add(center);
        Vector3d normal = rotation.transform(new Vector3d(selected.nx(),selected.ny(),selected.nz()).div(size)).normalize();
        return Optional.of(new RayHit(new Vec3(world.x,world.y,world.z),selected.side(),new Vec3(normal.x,normal.y,normal.z)));
    }

    public static void initialize() {
        if (initialized) return;
        initialized = true;
        F3xSpawn.initialize();
    }

    public static Vec3 seatPosition(PhysicsPartEntity part) {
        var up = part.rotation().transform(new org.joml.Vector3f(0,part.size().y*.5f,0));
        return part.position().add(up.x,up.y,up.z);
    }

    public static List<AABB> collisionSlices(String shape, Vector3d center, Vector3d size, Quaterniond rotation) {
        if (shape.equals("Normal")||shape.equals("Seat")||shape.equals("VehicleSeat")||shape.equals("Spawn")||shape.equals("RbxTruss")) return PartSlices.create(center,size,rotation);
        if (shape.equals("Truss")) {
            return sampled(shape,center,size,rotation);
        }
        return sampled(shape,center,size,rotation);
    }

    private static List<AABB> sampled(String shape,Vector3d center,Vector3d size,Quaterniond rotation) {
        Vector3d half=new Vector3d(size).mul(.5);
        Vector3d[] axes={rotation.transform(new Vector3d(1,0,0)),rotation.transform(new Vector3d(0,1,0)),rotation.transform(new Vector3d(0,0,1))};
        double ex=0,ey=0,ez=0;
        for(int i=0;i<3;i++){ex+=Math.abs(axes[i].x)*half.get(i);ey+=Math.abs(axes[i].y)*half.get(i);ez+=Math.abs(axes[i].z)*half.get(i);}
        int nx=Math.min(256,Math.max(1,(int)Math.ceil(ex*2/.09))),nz=Math.min(256,Math.max(1,(int)Math.ceil(ez*2/.09)));
        Quaterniond inverse=new Quaterniond(rotation).conjugate();
        Vector3d direction=inverse.transform(new Vector3d(0,1,0)).div(size);
        List<AABB> result=new ArrayList<>();
        for(int ix=0;ix<nx;ix++)for(int iz=0;iz<nz;iz++) {
            double x0=-ex+ix*2*ex/nx,x1=-ex+(ix+1)*2*ex/nx,z0=-ez+iz*2*ez/nz,z1=-ez+(iz+1)*2*ez/nz;
            int solids=shape.equals("Truss")?TRUSS.size():1;
            for(int solid=0;solid<solids;solid++) {
                double low=Double.POSITIVE_INFINITY,high=Double.NEGATIVE_INFINITY;
                for(int sx=0;sx<3;sx++)for(int sz=0;sz<3;sz++) {
                    Vector3d origin=inverse.transform(new Vector3d(x0+(x1-x0)*sx*.5,0,z0+(z1-z0)*sz*.5)).div(size);
                    double[] interval=interval(shape,origin,direction,-ey,ey,solid);
                    if(interval!=null){low=Math.min(low,interval[0]);high=Math.max(high,interval[1]);}
                }
                if(high>low+1e-8) result.add(new AABB(center.x+x0,center.y+low,center.z+z0,center.x+x1,center.y+high,center.z+z1));
            }
        }
        return List.copyOf(result);
    }

    private static double[] interval(String shape,Vector3d origin,Vector3d direction,double low,double high,int solid) {
        if(shape.equals("Truss")) {
            Rod rod=TRUSS.get(solid);Quaterniond inv=new Quaterniond(rod.rotation).conjugate();
            origin=inv.transform(new Vector3d(origin).sub(rod.center)).div(rod.size);
            direction=inv.transform(new Vector3d(direction)).div(rod.size);
        }
        double[] range={low,high};
        for(int axis=0;axis<3;axis++) {
            double o=origin.get(axis),d=direction.get(axis);
            if(Math.abs(d)<1e-12){if(Math.abs(o)>.5+1e-9)return null;}
            else {double a=(-.5-o)/d,b=(.5-o)/d;range[0]=Math.max(range[0],Math.min(a,b));range[1]=Math.min(range[1],Math.max(a,b));}
        }
        if(shape.equals("Ball")||shape.equals("Cylinder")) {
            double a=0,b=0,c=-.25;
            for(int axis=shape.equals("Cylinder")?1:0;axis<3;axis++){double o=origin.get(axis),d=direction.get(axis);a+=d*d;b+=2*o*d;c+=o*o;}
            if(a<1e-12){if(c>0)return null;}
            else {double disc=b*b-4*a*c;if(disc<0)return null;double root=Math.sqrt(disc);range[0]=Math.max(range[0],(-b-root)/(2*a));range[1]=Math.min(range[1],(-b+root)/(2*a));}
        } else if(shape.equals("Wedge")||shape.equals("Corner")) {
            if(!plane(range,origin.y+origin.z,direction.y+direction.z))return null;
            if(shape.equals("Corner")&&!plane(range,origin.y+origin.x,direction.y+direction.x))return null;
        } else if(shape.equals("RbxWedge")) {
            if(!plane(range,origin.y-origin.z,direction.y-direction.z))return null;
        } else if(shape.equals("RbxCorner")) {
            if(!plane(range,origin.y-origin.x,direction.y-direction.x)||!plane(range,origin.y+origin.z,direction.y+direction.z))return null;
        }
        return range[1]>range[0]+1e-9?range:null;
    }

    private static boolean plane(double[] range,double o,double d) {
        if(Math.abs(d)<1e-12)return o<=1e-9;
        if(d>0)range[1]=Math.min(range[1],-o/d);else range[0]=Math.max(range[0],-o/d);
        return range[1]>range[0];
    }

    private static float[] p(double x,double y,double z){return new float[]{(float)x,(float)y,(float)z};}
    private static void polygon(List<Face> out,int side,float[]... points) {
        Vector3d a=new Vector3d(points[1][0]-points[0][0],points[1][1]-points[0][1],points[1][2]-points[0][2]);
        Vector3d b=new Vector3d(points[2][0]-points[0][0],points[2][1]-points[0][1],points[2][2]-points[0][2]);
        Vector3d n=a.cross(b).normalize();
        if(!Double.isFinite(n.x))return;
        if(points.length==3)points=new float[][]{points[0],points[1],points[2],points[2]};
        out.add(new Face(points,(float)n.x,(float)n.y,(float)n.z,side));
    }
    private static void cuboid(List<Face> out,Vector3d center,Vector3d size,Quaterniond rotation) {
        float[][] v=new float[8][];
        for(int i=0;i<8;i++){Vector3d p=rotation.transform(new Vector3d((i&1)==0?-.5:.5,(i&2)==0?-.5:.5,(i&4)==0?-.5:.5).mul(size)).add(center);v[i]=p(p.x,p.y,p.z);}
        int[][] indices={{6,7,3,2},{0,1,5,4},{4,5,7,6},{1,0,2,3},{5,1,3,7},{0,4,6,2}};
        for(int side=0;side<6;side++){int[] f=indices[side];polygon(out,side,v[f[0]],v[f[1]],v[f[2]],v[f[3]]);}
    }
    private static List<Face> sphere() {
        List<Face> out=new ArrayList<>();
        for(int y=0;y<16;y++)for(int x=0;x<32;x++) {
            float[] a=spherePoint(y,x),b=spherePoint(y,x+1),c=spherePoint(y+1,x+1),d=spherePoint(y+1,x);
            if(y==0)polygon(out,1,a,d,c);else if(y==15)polygon(out,0,a,c,b);else polygon(out,side(a),a,d,c,b);
        }
        return List.copyOf(out);
    }
    private static float[] spherePoint(int y,int x) {double lat=-Math.PI*.5+Math.PI*y/16,lon=2*Math.PI*x/32;return p(.5*Math.cos(lat)*Math.cos(lon),.5*Math.sin(lat),.5*Math.cos(lat)*Math.sin(lon));}
    private static int side(float[] p){float x=p[0],y=p[1],z=p[2];if(Math.abs(y)>=Math.max(Math.abs(x),Math.abs(z)))return y>=0?0:1;if(Math.abs(z)>=Math.abs(x))return z>=0?2:3;return x>=0?4:5;}
    private static List<Face> cylinder() {
        List<Face> out=new ArrayList<>();
        for(int i=0;i<32;i++) {
            double a=2*Math.PI*i/32,b=2*Math.PI*(i+1)/32;
            float[] p=p(-.5,.5*Math.cos(a),.5*Math.sin(a)),q=p(.5,p[1],p[2]),r=p(.5,.5*Math.cos(b),.5*Math.sin(b)),s=p(-.5,r[1],r[2]);
            polygon(out,side(p(0,p[1],p[2])),p,s,r,q);
            polygon(out,5,p( -.5,0,0),s,p);
            polygon(out,4,p( .5,0,0),q,r);
        }
        return List.copyOf(out);
    }
    private static void rod(Vector3d a,Vector3d b,double width) {
        Vector3d delta=new Vector3d(b).sub(a);double length=delta.length();
        TRUSS.add(new Rod(new Vector3d(a).add(b).mul(.5),new Vector3d(width,length,width),new Quaterniond().rotationTo(new Vector3d(0,1,0),delta.div(length))));
    }
}
