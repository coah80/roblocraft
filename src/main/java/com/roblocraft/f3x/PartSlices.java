package com.roblocraft.f3x;

import net.minecraft.world.phys.AABB;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.util.*;

public final class PartSlices {
    public static List<AABB> create(Vector3d center,Vector3d size,Quaterniond rotation) {
        var axes=new Vector3d[]{rotation.transform(new Vector3d(1,0,0)),rotation.transform(new Vector3d(0,1,0)),rotation.transform(new Vector3d(0,0,1))};
        var half=new Vector3d(size).mul(.5);
        double ex=0,ey=0,ez=0;for(int i=0;i<3;i++){ex+=Math.abs(axes[i].x)*half.get(i);ey+=Math.abs(axes[i].y)*half.get(i);ez+=Math.abs(axes[i].z)*half.get(i);}
        var box=new AABB(center.x-ex,center.y-ey,center.z-ez,center.x+ex,center.y+ey,center.z+ez);
        if(com.roblocraft.gear.GearRules.axisAligned(rotation))return List.of(box);
        var result=new ArrayList<AABB>();
        int nx=Math.max(1,(int)Math.ceil(ex*2/.12)),nz=Math.max(1,(int)Math.ceil(ez*2/.12));
        for(int ix=0;ix<nx;ix++)for(int iz=0;iz<nz;iz++){
            double x0=box.minX+ix*ex*2/nx,x1=box.minX+(ix+1)*ex*2/nx,z0=box.minZ+iz*ez*2/nz,z1=box.minZ+(iz+1)*ez*2/nz;
            double low=Double.POSITIVE_INFINITY,high=Double.NEGATIVE_INFINITY;
            for(double x:new double[]{x0,(x0+x1)/2,x1})for(double z:new double[]{z0,(z0+z1)/2,z1}){
                double a=-ey,b=ey;boolean valid=true;
                for(int i=0;i<3;i++){
                    var n=axes[i];double projected=n.x*(x-center.x)+n.z*(z-center.z),h=half.get(i);
                    if(Math.abs(n.y)<1e-10){if(Math.abs(projected)>h+1e-8){valid=false;break;}}
                    else {double p=(-h-projected)/n.y,q=(h-projected)/n.y;a=Math.max(a,Math.min(p,q));b=Math.min(b,Math.max(p,q));}
                }
                if(valid&&b>a+1e-8){low=Math.min(low,a);high=Math.max(high,b);}
            }
            if(high>low)result.add(new AABB(x0,Math.floor((center.y+low)*4096)/4096,z0,x1,Math.ceil((center.y+high)*4096)/4096,z1));
        }
        return List.copyOf(result);
    }
}
