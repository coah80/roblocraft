package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxRaycastResult;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.roblox.SmoothGrid;
import com.roblocraft.terrain.TerrainCollision;
import com.roblocraft.terrain.TerrainGrid;

public final class TerrainCast {
    private static final double STUD=.36;
    private static final long MAX_CELLS=200000;
    private TerrainCast(){}

    public static RbxRaycastResult cast(TerrainCollision collision,QueryGeometry.Shape shape,LuaVector direction,boolean ignoreWater,RbxEnv env){
        double[] b=shape.bounds();
        if(b[3]-b[0]<1e-6&&b[4]-b[1]<1e-6&&b[5]-b[2]<1e-6){
            TerrainCollision.Hit hit=collision.ray(b[0],b[1],b[2],direction.x,direction.y,direction.z,ignoreWater);
            return hit==null?null:new RbxRaycastResult(null,new LuaVector(hit.x(),hit.y(),hit.z()),new LuaVector(hit.nx(),hit.ny(),hit.nz()),SmoothGrid.MATERIALS[hit.material()],hit.distance());
        }
        return swept(collision,shape,direction,b,env);
    }

    private static RbxRaycastResult swept(TerrainCollision collision,QueryGeometry.Shape shape,LuaVector direction,double[] b,RbxEnv env){
        var d=QueryGeometry.vector(direction);
        int x0=(int)Math.floor(Math.min(b[0],b[0]+d.x)*STUD),x1=(int)Math.floor(Math.max(b[3],b[3]+d.x)*STUD),y0=(int)Math.floor(Math.min(b[1],b[1]+d.y)*STUD),y1=(int)Math.floor(Math.max(b[4],b[4]+d.y)*STUD),z0=(int)Math.floor(Math.min(b[2],b[2]+d.z)*STUD),z1=(int)Math.floor(Math.max(b[5],b[5]+d.z)*STUD);
        if((long)(x1-x0+1)*(y1-y0+1)*(z1-z0+1)>MAX_CELLS)throw env.error("Cast too large");
        QueryGeometry.Contact[] best={null};
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)for(int y=y0;y<=y1;y++)collision.boxes(x,y,z,(ax,ay,az,bx,by,bz)->{
            var c=new RbxCFrame((float)((ax+bx)/2/STUD),(float)((ay+by)/2/STUD),(float)((az+bz)/2/STUD),1,0,0,0,1,0,0,0,1);
            var hit=QueryGeometry.cast(shape,new QueryGeometry.Shape(c,(bx-ax)/2/STUD,(by-ay)/2/STUD,(bz-az)/2/STUD,"Block"),d);
            if(hit!=null&&(best[0]==null||hit.distance()<best[0].distance()))best[0]=hit;
        });
        if(best[0]==null)return null;
        LuaVector point=QueryGeometry.vector(best[0].point()),normal=QueryGeometry.vector(best[0].normal());
        return new RbxRaycastResult(null,point,normal,material(collision.grid(),point,normal),best[0].distance());
    }

    private static String material(TerrainGrid grid,LuaVector p,LuaVector n){
        int x=(int)Math.floor((p.x-n.x)/4),y=(int)Math.floor((p.y-n.y)/4),z=(int)Math.floor((p.z-n.z)/4);
        for(int dy=0;dy>=-1;dy--){int id=grid.material(x,y+dy,z);if(id>=2)return SmoothGrid.MATERIALS[id];}
        return "Plastic";
    }
}
