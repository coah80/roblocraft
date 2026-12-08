package com.roblocraft.gear;

import com.roblocraft.parts.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.AABB;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;

/** Oriented boxes, Block face frames (Block.cpp getSurfaceCoordInBody) and the overlap tests RunDragger.cpp needs, in blocks. */
final class GearGeometry {
    static final double STUD=GearMath.STUD,TOL=.01*STUD;
    /** NormalId order of the 2016 block faces: +x +y +z -x -y -z. */
    static final Vector3d[] NORMAL={new Vector3d(1,0,0),new Vector3d(0,1,0),new Vector3d(0,0,1),new Vector3d(-1,0,0),new Vector3d(0,-1,0),new Vector3d(0,0,-1)};
    /** Block.cpp BLOCK_FACE_TO_VERTEX[face][2]: the corner a face's surface frame is anchored at. */
    private static final int[][] CORNER={{1,-1,-1},{-1,1,-1},{-1,-1,1},{-1,-1,-1},{-1,-1,-1},{-1,-1,-1}};
    static int faceOf(Direction d){return switch(d){case EAST->0;case UP->1;case SOUTH->2;case WEST->3;case DOWN->4;case NORTH->5;};}
    static Direction direction(int face){return switch(face){case 0->Direction.EAST;case 1->Direction.UP;case 2->Direction.SOUTH;case 3->Direction.WEST;case 4->Direction.DOWN;default->Direction.NORTH;};}
    /** Math::getWellFormedRotForZVector: x,y of the frame whose z is the face normal. */
    static Vector3d[] frame(Vector3d z){
        Vector3d y=new Vector3d(0,1,0).fma(-z.y,z);
        if(y.length()<1e-6)y=new Vector3d(0,0,1).fma(-z.z,z);
        y.normalize();return new Vector3d[]{new Vector3d(y).cross(z),y,new Vector3d(z)};
    }
    /** A box: centre, orthonormal axes and half extents. */
    static final class Box {
        final Vector3d c=new Vector3d();final Vector3d[] a={new Vector3d(1,0,0),new Vector3d(0,1,0),new Vector3d(0,0,1)};final double[] h=new double[3];
        static Box of(Vector3d centre,Quaterniond q,Vector3d half){
            Box b=new Box();b.c.set(centre);q.transform(b.a[0].set(1,0,0));q.transform(b.a[1].set(0,1,0));q.transform(b.a[2].set(0,0,1));b.h[0]=half.x;b.h[1]=half.y;b.h[2]=half.z;return b;
        }
        static Box of(PhysicsPartEntity p){return of(p.body.position,p.body.orientation,p.body.halfExtents);}
        static Box of(AABB b){Box r=new Box();r.c.set((b.minX+b.maxX)/2,(b.minY+b.maxY)/2,(b.minZ+b.maxZ)/2);r.h[0]=b.getXsize()/2;r.h[1]=b.getYsize()/2;r.h[2]=b.getZsize()/2;return r;}
        AABB bounds(double grow){
            double x=grow,y=grow,z=grow;for(int i=0;i<3;i++){x+=Math.abs(a[i].x)*h[i];y+=Math.abs(a[i].y)*h[i];z+=Math.abs(a[i].z)*h[i];}
            return new AABB(c.x-x,c.y-y,c.z-z,c.x+x,c.y+y,c.z+z);
        }
    }
    /** One face of a box in world space: surface frame origin, axes (z = outward normal), centroid and in-plane half sizes. */
    record Face(Vector3d o,Vector3d x,Vector3d y,Vector3d z,Vector3d c,double hx,double hy,int id){}
    static Face face(Vector3d centre,Quaterniond q,Vector3d half,int f){
        Vector3d n=NORMAL[f];Vector3d[] body=frame(n);
        Vector3d corner=new Vector3d(CORNER[f][0]*half.x,CORNER[f][1]*half.y,CORNER[f][2]*half.z),mid=new Vector3d(n.x*half.x,n.y*half.y,n.z*half.z);
        return new Face(q.transform(corner).add(centre),q.transform(new Vector3d(body[0])),q.transform(new Vector3d(body[1])),q.transform(new Vector3d(body[2])),q.transform(mid).add(centre),
            Math.abs(body[0].x)*half.x+Math.abs(body[0].y)*half.y+Math.abs(body[0].z)*half.z,Math.abs(body[1].x)*half.x+Math.abs(body[1].y)*half.y+Math.abs(body[1].z)*half.z,f);
    }
    /** The voxel face of a world block, the Terrain stand-in: its snap lattice is the world's stud grid, not the voxel corner. */
    static Face terrain(BlockPos pos,Direction d){
        Face f=face(new Vector3d(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5),new Quaterniond(),new Vector3d(.5),faceOf(d));
        return new Face(new Vector3d(f.z).mul(f.z.dot(f.c)),f.x,f.y,f.z,f.c,.5,.5,f.id);
    }
    /** Geometry::getMostAlignedSurface: the box face whose normal points closest to {@code want}. */
    static int mostAligned(Quaterniond q,Vector3d want){
        int best=0;double score=-2;
        for(int i=0;i<6;i++){double s=q.transform(new Vector3d(NORMAL[i])).dot(want);if(s>score+1e-12){score=s;best=i;}}
        return best;
    }
    /** Geometry::closestSurfaceToPoint on a box: the face plane nearest the point. */
    static int closestFace(Box b,Vector3d p){
        double[] l={(p.x-b.c.x)*b.a[0].x+(p.y-b.c.y)*b.a[0].y+(p.z-b.c.z)*b.a[0].z,(p.x-b.c.x)*b.a[1].x+(p.y-b.c.y)*b.a[1].y+(p.z-b.c.z)*b.a[1].z,(p.x-b.c.x)*b.a[2].x+(p.y-b.c.y)*b.a[2].y+(p.z-b.c.z)*b.a[2].z};
        int best=0;double score=Double.POSITIVE_INFINITY;
        for(int i=0;i<6;i++){Vector3d n=NORMAL[i];double d=Math.abs(n.x*l[0]+n.y*l[1]+n.z*l[2]-(Math.abs(n.x)*b.h[0]+Math.abs(n.y)*b.h[1]+Math.abs(n.z)*b.h[2]));if(d<score){score=d;best=i;}}
        return best;
    }
    /** Ray against an oriented box; the entry distance, or -1. */
    static double ray(Vector3d o,Vector3d d,Box b){
        double lo=0,hi=Double.POSITIVE_INFINITY;Vector3d rel=new Vector3d(o).sub(b.c);
        for(int i=0;i<3;i++){
            double p=rel.dot(b.a[i]),v=d.dot(b.a[i]);
            if(Math.abs(v)<1e-12){if(Math.abs(p)>b.h[i])return -1;continue;}
            double t0=(-b.h[i]-p)/v,t1=(b.h[i]-p)/v;if(t0>t1){double t=t0;t0=t1;t1=t;}
            lo=Math.max(lo,t0);hi=Math.min(hi,t1);if(lo>hi)return -1;
        }
        return lo;
    }
    /** Separating-axis overlap of two boxes with {@code a} grown by {@code grow} (negative shrinks): true when they overlap. */
    static boolean overlap(Box a,Box b,double grow){
        Vector3d t=new Vector3d(b.c).sub(a.c);double[][] r=new double[3][3],ar=new double[3][3];
        for(int i=0;i<3;i++)for(int j=0;j<3;j++){r[i][j]=a.a[i].dot(b.a[j]);ar[i][j]=Math.abs(r[i][j])+1e-9;}
        double[] ta={t.dot(a.a[0]),t.dot(a.a[1]),t.dot(a.a[2])};double[] ha={a.h[0]+grow,a.h[1]+grow,a.h[2]+grow};
        for(int i=0;i<3;i++)if(Math.abs(ta[i])>ha[i]+b.h[0]*ar[i][0]+b.h[1]*ar[i][1]+b.h[2]*ar[i][2])return false;
        for(int j=0;j<3;j++)if(Math.abs(ta[0]*r[0][j]+ta[1]*r[1][j]+ta[2]*r[2][j])>ha[0]*ar[0][j]+ha[1]*ar[1][j]+ha[2]*ar[2][j]+b.h[j])return false;
        for(int i=0;i<3;i++)for(int j=0;j<3;j++){
            int i1=(i+1)%3,i2=(i+2)%3,j1=(j+1)%3,j2=(j+2)%3;
            double ra=ha[i1]*ar[i2][j]+ha[i2]*ar[i1][j],rb=b.h[j1]*ar[i][j2]+b.h[j2]*ar[i][j1];
            if(Math.abs(ta[i2]*r[i1][j]-ta[i1]*r[i2][j])>ra+rb)return false;
        }
        return true;
    }
    /** Joint::FacesOverlapped for two coplanar rectangles. */
    static boolean facesOverlap(Face a,Face b){
        Vector3d d=new Vector3d(b.c).sub(a.c);
        for(Vector3d axis:new Vector3d[]{a.x,a.y,b.x,b.y}){
            double ra=a.hx*Math.abs(a.x.dot(axis))+a.hy*Math.abs(a.y.dot(axis)),rb=b.hx*Math.abs(b.x.dot(axis))+b.hy*Math.abs(b.y.dot(axis));
            if(Math.abs(d.dot(axis))>ra+rb+1e-6)return false;
        }
        return true;
    }
    /** ContactManager::intersectingOthers: does a box overlap terrain, another part or a body by more than {@code tolerance} (negative: touches within it). */
    static boolean collides(ServerLevel level,Box box,Collection<PhysicsPartEntity> ignore,double tolerance,boolean world,boolean parts,boolean bodies){
        AABB bounds=box.bounds(Math.max(0,-tolerance)+.002);
        if(world&&blocks(level,box,bounds,-tolerance))return true;
        if(parts)for(var p:PhysicsParts.manager(level).parts())
            if(p.body!=null&&!p.isRemoved()&&p.canCollide()&&!ignore.contains(p)&&p.getBoundingBox().intersects(bounds)&&overlap(box,Box.of(p),-tolerance))return true;
        if(bodies)for(var e:level.getEntities((net.minecraft.world.entity.Entity)null,bounds,e->e.isAlive()&&!e.isSpectator()&&(e instanceof LivingEntity||e instanceof Boat||e instanceof AbstractMinecart)))
            if(overlap(box,Box.of(e.getBoundingBox()),-tolerance))return true;
        return false;
    }
    static boolean blocks(ServerLevel level,Box box,AABB bounds,double grow){
        for(var shape:level.getBlockCollisions(null,bounds))for(AABB b:shape.toAabbs())if(overlap(box,Box.of(b),grow))return true;
        return false;
    }
    /** Dragger::searchUpGross + searchFine: lift a box straight up until it clears everything, then settle it back down onto what it cleared. */
    static double liftClear(ServerLevel level,Vector3d position,Quaterniond q,Vector3d half,Collection<PhysicsPartEntity> ignore){
        Box box=Box.of(position,q,half);
        if(!collides(level,box,ignore,TOL,true,true,true))return 0;
        double step=1.2*STUD,lift=0;
        for(int i=0;i<256;i++){lift+=step;box.c.set(position.x,position.y+lift,position.z);if(!collides(level,box,ignore,TOL,true,true,true))break;}
        double lo=lift-step,hi=lift;
        for(int i=0;i<12;i++){double mid=(lo+hi)/2;box.c.set(position.x,position.y+mid,position.z);if(collides(level,box,ignore,0,true,true,true))lo=mid;else hi=mid;}
        return hi;
    }
}
