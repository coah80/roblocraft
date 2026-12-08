package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import java.util.*;
import org.joml.Vector3d;

public final class SpatialQueries {
    final RbxEnv env;
    final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<ArrayList<BasePart>> cells=new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
    final LinkedHashSet<BasePart> allGrid=new LinkedHashSet<>();
    final LinkedHashSet<BasePart> large=new LinkedHashSet<>();
    static final double CELL=16;
    static final int CELL_MASK=0x1FFFFF,CELL_BIAS=0x100000;
    SpatialQueries(RbxEnv e){env=e;}
    int minCellY=Integer.MAX_VALUE,maxCellY=Integer.MIN_VALUE;
    static long key(int x,int y,int z){return ((long)((x+CELL_BIAS)&CELL_MASK)<<42)|((long)((y+CELL_BIAS)&CELL_MASK)<<21)|((long)((z+CELL_BIAS)&CELL_MASK));}
    Collection<BasePart> column(double x0,double z0,double x1,double z1) {
        int low=minCellY>maxCellY?0:minCellY,high=minCellY>maxCellY?0:maxCellY;
        return candidates(new double[]{x0,low*CELL,z0,x1-1e-6,(high+1)*CELL-1e-6,z1-1e-6});
    }
    private void removeFromCells(BasePart p){
        if(p.qInGrid){
            for(int x=p.qx0;x<=p.qx1;x++)for(int y=p.qy0;y<=p.qy1;y++)for(int z=p.qz0;z<=p.qz1;z++){
                long k=key(x,y,z);
                ArrayList<BasePart> list=cells.get(k);
                if(list==null)continue;
                int last=list.size()-1;
                for(int i=0;i<=last;i++)if(list.get(i)==p){
                    if(i!=last)list.set(i,list.get(last));
                    list.remove(last);
                    break;
                }
                if(list.isEmpty())cells.remove(k);
            }
            allGrid.remove(p);
            p.qInGrid=false;
        }
        if(p.qLarge){large.remove(p);p.qLarge=false;}
    }
    void update(BasePart p) {
        p.touchDirty=true;
        if(env.pathGrid!=null)env.pathGrid.touch(p);
        if(!p.inWorld()||p instanceof Terrain){removeFromCells(p);return;}
        RbxCFrame cf=p.cframe;
        double hx=p.sx*.5,hy=p.sy*.5,hz=p.sz*.5;
        double ex=Math.abs(cf.r00)*hx+Math.abs(cf.r01)*hy+Math.abs(cf.r02)*hz;
        double ey=Math.abs(cf.r10)*hx+Math.abs(cf.r11)*hy+Math.abs(cf.r12)*hz;
        double ez=Math.abs(cf.r20)*hx+Math.abs(cf.r21)*hy+Math.abs(cf.r22)*hz;
        int x0=cell(cf.x-ex),y0=cell(cf.y-ey),z0=cell(cf.z-ez),x1=cell(cf.x+ex),y1=cell(cf.y+ey),z1=cell(cf.z+ez);
        boolean isLarge=(double)(x1-x0+1)*(y1-y0+1)*(z1-z0+1)>256;
        if(isLarge){
            if(p.qLarge&&!p.qInGrid)return;
            removeFromCells(p);
            large.add(p);p.qLarge=true;
            return;
        }
        if(p.qInGrid&&!p.qLarge&&p.qx0==x0&&p.qy0==y0&&p.qz0==z0&&p.qx1==x1&&p.qy1==y1&&p.qz1==z1)return;
        removeFromCells(p);
        minCellY=Math.min(minCellY,y0);maxCellY=Math.max(maxCellY,y1);
        for(int x=x0;x<=x1;x++)for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++){
            long k=key(x,y,z);
            ArrayList<BasePart> list=cells.get(k);
            if(list==null){list=new ArrayList<>(4);cells.put(k,list);}
            list.add(p);
        }
        allGrid.add(p);
        p.qx0=x0;p.qy0=y0;p.qz0=z0;p.qx1=x1;p.qy1=y1;p.qz1=z1;p.qInGrid=true;
    }
    static int cell(double n){return (int)Math.clamp(Math.floor(n/CELL),-1_000_000,1_000_000);}
    Collection<BasePart> candidates(double[] b) {
        if(scope!=null){ArrayList<Instance> all=new ArrayList<>();scope.descendants(all);LinkedHashSet<BasePart> inside=new LinkedHashSet<>();for(Instance i:all)if(i instanceof BasePart p&&!(p instanceof Terrain))inside.add(p);return inside;}
        int x0=cell(b[0]),y0=cell(b[1]),z0=cell(b[2]),x1=cell(b[3]),y1=cell(b[4]),z1=cell(b[5]);
        if((double)(x1-x0+1)*(y1-y0+1)*(z1-z0+1)>32768){LinkedHashSet<BasePart> out=new LinkedHashSet<>(large.size()+allGrid.size());out.addAll(large);out.addAll(allGrid);return out;}
        if(x0==x1&&y0==y1&&z0==z1&&large.isEmpty()){ArrayList<BasePart> list=cells.get(key(x0,y0,z0));return list==null?List.of():list;}
        LinkedHashSet<BasePart> out=new LinkedHashSet<>(large);
        for(int x=x0;x<=x1;x++)for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++){var list=cells.get(key(x,y,z));if(list!=null)out.addAll(list);}return out;
    }
    static boolean descendant(BasePart p,List<Object> list){if(list==null)return false;for(Object o:list){Instance i=Instance.from(o);if(i!=null&&(p==i||p.isDescendantOf(i)))return true;}return false;}
    Instance scope;
    boolean allowed(BasePart p, QueryParams q) {
        if(scope!=null&&!p.isDescendantOf(scope))return false;
        if(p.destroyed()||(scope==null&&!p.inWorld())||(q!=null&&q.respectCanCollide()?!p.canCollide:!p.canQuery))return false;
        if(q==null)return env.collisionGroups.collide(p.collisionGroup,"Default");
        if(!env.collisionGroups.collide(p.collisionGroup,q.collisionGroup()))return false;
        if(descendant(p,q.excludeInstances()))return false;
        if(q.includeInstances()!=null&&!descendant(p,q.includeInstances()))return false;
        boolean in=descendant(p,q.filterDescendantsInstances());return q.isExclude()?!in:in;
    }
    public RbxRaycastResult cast(QueryGeometry.Shape start,LuaVector direction,RbxRaycastParams q,BasePart ignore,double max) {
        Vector3d d=QueryGeometry.vector(direction);double length=d.length();if(!Double.isFinite(length))throw env.error("Invalid direction");if(length>max)d.mul(max/length);
        double[] b=start.bounds(),end=start.shift(d).bounds();for(int i=0;i<3;i++){b[i]=Math.min(b[i],end[i]);b[i+3]=Math.max(b[i+3],end[i+3]);}
        QueryGeometry.Contact best=null;BasePart hit=null;
        for(BasePart p:candidates(b)) {
            if(p==ignore||!allowed(p,q))continue;
            PartHulls.Set hulls=PartHulls.of(p);
            QueryGeometry.Contact c=hulls!=null?PartHulls.cast(p,hulls,start,d):QueryGeometry.cast(start,new QueryGeometry.Shape(p),d);
            if(c!=null&&(best==null||c.distance()<best.distance())){best=c;hit=p;}
        }
        RbxRaycastResult result=best==null?null:new RbxRaycastResult(hit.userdata(env),QueryGeometry.vector(best.point()),QueryGeometry.vector(best.normal()),hit.material,best.distance());
        Terrain terrain=env.game.workspace.terrain;
        if(terrain!=null&&allowed(terrain,q)) {
            var block=env.host.castTerrain(start,QueryGeometry.vector(d),q!=null&&q.ignoreWater());
            if(block!=null&&(result==null||block.distance()<result.distance()))result=new RbxRaycastResult(terrain.userdata(env),block.position(),block.normal(),block.material(),block.distance());
        }
        return result;
    }
    ArrayList<Instance> overlap(QueryGeometry.Shape shape,RbxOverlapParams q,BasePart ignore,boolean exact,boolean radius) {
        ArrayList<Instance> result=new ArrayList<>();
        for(BasePart p:candidates(shape.bounds())){
            if(p==ignore||p instanceof Terrain||!allowed(p,q))continue;
            QueryGeometry.Shape target=new QueryGeometry.Shape(p);
            if(!exact)target=new QueryGeometry.Shape(p.cframe,p.sx/2.0,p.sy/2.0,p.sz/2.0,"Block");
            if(radius){float[] p0=p.cframe.pointToObject(shape.c().x,shape.c().y,shape.c().z);double dx=Math.max(0,Math.abs(p0[0])-p.sx/2.0),dy=Math.max(0,Math.abs(p0[1])-p.sy/2.0),dz=Math.max(0,Math.abs(p0[2])-p.sz/2.0);if(dx*dx+dy*dy+dz*dz>shape.x()*shape.x())continue;}else if(QueryGeometry.distance(shape,target).distance()>1e-5||exact&&!PartHulls.overlaps(p,shape))continue;
            result.add(p);if(q!=null&&q.maxParts()>0&&result.size()>=q.maxParts())break;
        }
        return result;
    }
    static LuaVector vec(Args a,int n){Object v=a.required(n);if(v instanceof LuaVector p){if(!Float.isFinite(p.x)||!Float.isFinite(p.y)||!Float.isFinite(p.z))throw a.fail("Invalid Vector3");return p;}throw a.fail("Unable to cast %s to Vector3",RbxEnv.typeName(a.L,v));}
    static RbxRaycastParams rayParams(Args a,int n){Object o=a.get(n);if(o==null)return null;RbxRaycastParams p=RbxRaycastParams.from(o);if(p==null)throw a.fail("Unable to cast %s to RaycastParams",RbxEnv.typeName(a.L,o));return p;}
    static RbxOverlapParams overlapParams(Args a,int n){Object o=a.get(n);if(o==null)return null;RbxOverlapParams p=RbxOverlapParams.from(o);if(p==null)throw a.fail("Unable to cast %s to OverlapParams",RbxEnv.typeName(a.L,o));return p;}
    static QueryGeometry.Shape box(Args a,int n){RbxCFrame cf=RbxCFrame.from(a.required(n));if(cf==null)throw a.fail("Unable to cast %s to CoordinateFrame",RbxEnv.typeName(a.L,a.get(n)));LuaVector sz=vec(a,n+1);if(!BasePart.finite(cf))throw a.fail("Invalid CFrame");if(!Float.isFinite(sz.x)||!Float.isFinite(sz.y)||!Float.isFinite(sz.z)||sz.x<0||sz.y<0||sz.z<0)throw a.fail("Invalid size");return new QueryGeometry.Shape(cf,sz.x/2.0,sz.y/2.0,sz.z/2.0,"Block");}
    static Object result(RbxRaycastResult r){return r==null?null:r.toLua();}
    static void castSize(Args a,QueryGeometry.Shape s){if(s.x()<0||s.y()<0||s.z()<0||s.x()>256||s.y()>256||s.z()>256)throw a.fail("Invalid size");}
    static void register(RbxEnv env,ClassDesc root) {
        root.method("Raycast",(e,s,a)->{a.need(2);if(s.isA("WorldModel")){e.queries.scope=s;try{return a.push(result(e.queries.cast(QueryGeometry.point(vec(a,1)),vec(a,2),rayParams(a,3),null,15000)));}finally{e.queries.scope=null;}}return a.push(result(e.queries.cast(QueryGeometry.point(vec(a,1)),vec(a,2),rayParams(a,3),null,15000)));})
        .method("Blockcast",(e,s,a)->{a.need(3);var b=box(a,1);castSize(a,b);return a.push(result(e.queries.cast(b,vec(a,3),rayParams(a,4),null,1024)));})
        .method("Spherecast",(e,s,a)->{a.need(3);LuaVector p=vec(a,1);double r=a.number(2);if(!Double.isFinite(r)||r<0||r>512)throw a.fail("Invalid radius");var b=QueryGeometry.point(p);return a.push(result(e.queries.cast(new QueryGeometry.Shape(b.c(),r,r,r,"Ball"),vec(a,3),rayParams(a,4),null,1024)));})
        .method("Shapecast",(e,s,a)->{a.need(2);if(!(a.instance(1) instanceof BasePart p))throw a.fail("Unable to cast Instance to BasePart");var b=new QueryGeometry.Shape(p);castSize(a,b);return a.push(result(e.queries.cast(b,vec(a,2),rayParams(a,3),p,1024)));})
        .method("GetPartBoundsInBox",(e,s,a)->Classes.pushList(e,a,e.queries.overlap(box(a,1),overlapParams(a,3),null,false,false)))
        .method("GetPartBoundsInRadius",(e,s,a)->{var p=QueryGeometry.point(vec(a,1));double r=a.number(2);if(!Double.isFinite(r)||r<0||r>Float.MAX_VALUE)throw a.fail("Invalid radius");return Classes.pushList(e,a,e.queries.overlap(new QueryGeometry.Shape(p.c(),r,r,r,"Ball"),overlapParams(a,3),null,false,true));})
        .method("GetPartsInPart",(e,s,a)->{if(!(a.instance(1) instanceof BasePart p))throw a.fail("Unable to cast Instance to BasePart");if(p instanceof Terrain)throw a.fail("GetPartsInPart does not support Terrain.");return Classes.pushList(e,a,e.queries.overlap(new QueryGeometry.Shape(p),overlapParams(a,2),p,true,false));})
        .method("ArePartsTouchingOthers",(e,s,a)->{var list=touching(a);double ignored=a.optNumber(2,.0002);for(BasePart p:list){var shape=new QueryGeometry.Shape(p.cframe,Math.max(0,p.sx/2.0-ignored),Math.max(0,p.sy/2.0-ignored),Math.max(0,p.sz/2.0-ignored),p.shape);for(Instance o:e.queries.overlap(shape,null,p,true,false))if(!list.contains(o))return a.push(true);}return a.push(false);});
        for(String name:new String[]{"FindPartOnRay","FindPartOnRayWithIgnoreList","FindPartOnRayWithWhitelist"})root.method(name,(e,s,a)->legacyRay(e,a,name));
        for(String name:new String[]{"FindPartsInRegion3","FindPartsInRegion3WithIgnoreList","FindPartsInRegion3WithWhiteList","IsRegion3Empty","IsRegion3EmptyWithIgnoreList"})root.method(name,(e,s,a)->legacyRegion(e,a,name));
        root.alias("findPartOnRay","FindPartOnRay").alias("findPartsInRegion3","FindPartsInRegion3");
        env.cls("BasePart").method("GetClosestPointOnSurface",(e,s,a)->a.push(QueryGeometry.closestSurface((BasePart)s,vec(a,1))));
    }
    static LuaTable table(Args a,int n){if(a.count()<n)throw a.fail("Argument %d missing or nil",n);if(!(a.get(n) instanceof LuaTable t))throw a.fail("Expected table argument, got %s",RbxEnv.typeName(a.L,a.get(n)));return t;}
    static ArrayList<Instance> instances(Args a,int n){LuaTable t=table(a,n);ArrayList<Instance> result=new ArrayList<>();for(int i=1;i<=t.getn();i++){Object v=t.getnum(i);if(v==null)continue;Instance inst=Instance.from(v);if(inst==null)throw a.fail("Unable to cast value to Object");result.add(inst);}return result;}
    static ArrayList<BasePart> touching(Args a){LuaTable t=table(a,1);ArrayList<BasePart> result=new ArrayList<>();for(int i=1;i<=t.getn();i++){Object v=t.getnum(i);Instance inst=Instance.from(v);if(inst==null&&v!=null)throw a.fail("Unable to cast value to Object");if(!(inst instanceof BasePart p))throw a.fail("All objects passed to ArePartsTouchingOthers must be BaseParts, got a %s.",inst==null?"Nil":inst.className());result.add(p);}return result;}
    static int legacyRay(RbxEnv e,Args a,String name){
        if(a.get(1)==null)throw a.fail("Argument 1 missing or nil");
        RbxRay r=RbxRay.from(a.get(1));if(r==null)throw a.fail("Unable to cast %s to Ray",RbxEnv.typeName(a.L,a.get(1)));
        ArrayList<Instance> filter=name.equals("FindPartOnRay")?new ArrayList<>():instances(a,2);
        if(name.equals("FindPartOnRay")&&a.has(2))filter.add(a.instance(2));
        boolean water=a.bool(name.endsWith("Whitelist")?3:4,false);
        var q=new RbxRaycastParams();a.L.pushvalueRaw(q.toLua());int idx=a.L.lua_gettop();
        setFilter(a,idx,filter,name.endsWith("Whitelist"));a.L.lua_pushboolean(water);a.L.lua_setfield(idx,"IgnoreWater");
        var hit=e.queries.cast(QueryGeometry.point(r.origin),r.direction,q,null,15000);
        if(hit==null){a.pushInstance(null);a.push(new LuaVector(r.origin.x+r.direction.x,r.origin.y+r.direction.y,r.origin.z+r.direction.z));a.push(new LuaVector(0,0,0));a.push(RbxEnumItem.get("Material","Air").toLua());}
        else{a.push(hit.instance());a.push(hit.position());a.push(hit.normal());a.push(RbxEnumItem.get("Material",hit.material()).toLua());}return 4;
    }
    static void setFilter(Args a,int idx,List<Instance> list,boolean include){Classes.pushList(a.env,a,list);a.L.lua_setfield(idx,"FilterDescendantsInstances");a.L.pushvalueRaw(RbxEnumItem.get("RaycastFilterType",include?"Include":"Exclude").toLua());a.L.lua_setfield(idx,"FilterType");}
    static int legacyRegion(RbxEnv e,Args a,String name){
        if(a.get(1)==null)throw a.fail("Argument 1 missing or nil");
        RbxRegion3 r=RbxRegion3.from(a.get(1));if(r==null)throw a.fail("Unable to cast %s to Region3",RbxEnv.typeName(a.L,a.get(1)));var filter=new ArrayList<Instance>();
        if(name.endsWith("IgnoreList")||name.endsWith("WhiteList"))filter=instances(a,2);else if(a.has(2))filter.add(a.instance(2));
        double maxParts=a.optNumber(3,20);var q=new RbxOverlapParams();a.L.pushvalueRaw(q.toLua());int idx=a.L.lua_gettop();
        setFilter(a,idx,filter,name.endsWith("WhiteList"));a.L.lua_pushnumber(maxParts);a.L.lua_setfield(idx,"MaxParts");
        LuaVector size=r.size();var list=e.queries.overlap(new QueryGeometry.Shape(r.cframe(),size.x/2.0,size.y/2.0,size.z/2.0,"Block"),q,null,false,false);
        return name.startsWith("Is")?a.push(list.isEmpty()):Classes.pushList(e,a,list);
    }
}
