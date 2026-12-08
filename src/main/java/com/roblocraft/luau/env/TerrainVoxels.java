package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.env.types.RbxRegion3;
import com.roblocraft.luau.env.types.RbxTypes;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.roblox.SmoothGrid;
import com.roblocraft.terrain.TerrainFill;
import com.roblocraft.terrain.TerrainGrid;
import java.util.HashMap;

final class TerrainVoxels {
    private static final int LIMIT=4194304;
    private static final HashMap<String,Integer> IDS=new HashMap<>();
    static{for(int i=0;i<SmoothGrid.MATERIALS.length;i++)IDS.put(SmoothGrid.MATERIALS[i],i);}

    static final class Copy extends Instance {
        int nx,ny,nz;
        byte[] material,solid,water;
        Copy(RbxEnv e,ClassDesc c){super(e,c);}
    }

    private TerrainVoxels(){}

    static boolean active(Terrain t){return t.env.placeWorld||t.env.client&&t.grid.any();}

    private static int id(Args a,String name){
        Integer id=IDS.get(name);
        if(id==null)throw a.fail("Material %s is not a terrain material",name);
        return id;
    }
    private static String name(TerrainGrid g,int x,int y,int z){
        int m=g.material(x,y,z);
        return m>=2?SmoothGrid.MATERIALS[m]:g.water(x,y,z)>0?"Water":"Air";
    }
    static boolean solid(TerrainGrid g,int x,int y,int z){return g.material(x,y,z)>=2;}
    private static double[] rotation(RbxCFrame c){return new double[]{c.r00,c.r01,c.r02,c.r10,c.r11,c.r12,c.r20,c.r21,c.r22};}
    private static int stored(double v){return v<=0?0:Math.max(1,(int)(Math.min(v,1)*255));}

    static void shape(Terrain t,Args a,TerrainFill.Kind kind,RbxCFrame c,double hx,double hy,double hz,String material){
        double ex=Math.abs(c.r00)*hx+Math.abs(c.r01)*hy+Math.abs(c.r02)*hz,ey=Math.abs(c.r10)*hx+Math.abs(c.r11)*hy+Math.abs(c.r12)*hz,ez=Math.abs(c.r20)*hx+Math.abs(c.r21)*hy+Math.abs(c.r22)*hz;
        for(double v:new double[]{c.x,c.y,c.z,ex,ey,ez})if(!Double.isFinite(v))throw a.fail("Terrain operation too large");
        if(((ex/2+2)*(ey/2+2)*(ez/2+2))>LIMIT)throw a.fail("Terrain operation too large");
        TerrainFill.shape(t.grid,kind,c.x,c.y,c.z,rotation(c),hx,hy,hz,id(a,material));
    }

    private static int[] cells(RbxRegion3 r,Args a){
        if(a.number(2)!=4)throw a.fail("Resolution has to be 4");
        LuaVector lo=r.min(),size=r.size();
        for(float v:new float[]{lo.x,lo.y,lo.z,size.x,size.y,size.z})if(!Float.isFinite(v))throw a.fail("Terrain operation too large");
        int[] g={(int)Math.floor(lo.x/4),(int)Math.floor(lo.y/4),(int)Math.floor(lo.z/4),(int)(size.x/4),(int)(size.y/4),(int)(size.z/4)};
        if(g[3]<0||g[4]<0||g[5]<0||(long)g[3]*g[4]*g[5]>LIMIT)throw a.fail("Terrain operation too large");
        return g;
    }

    static void fillRegion(Terrain t,Args a,RbxRegion3 r,String material){
        int[] g=cells(r,a);
        TerrainFill.region(t.grid,g[0],g[1],g[2],g[0]+g[3],g[1]+g[4],g[2]+g[5],id(a,material));
    }

    static int read(Terrain t,Args a){
        int[] g=cells(RbxRegion3.check(a.L,a.first),a);
        TerrainGrid grid=t.grid;
        LuaTable mats=new LuaTable(),occ=new LuaTable();
        for(int i=1;i<=g[3];i++){
            LuaTable my=new LuaTable(),oy=new LuaTable();
            mats.setnum(a.L,i,my);occ.setnum(a.L,i,oy);
            for(int j=1;j<=g[4];j++){
                LuaTable mz=new LuaTable(),oz=new LuaTable();
                my.setnum(a.L,j,mz);oy.setnum(a.L,j,oz);
                for(int k=1;k<=g[5];k++){
                    int x=g[0]+i-1,y=g[1]+j-1,z=g[2]+k-1,m=grid.material(x,y,z),water=grid.water(x,y,z);
                    mz.setnum(a.L,k,RbxEnumItem.get("Material",name(grid,x,y,z)).toLua());
                    oz.setnum(a.L,k,m>=2?(grid.occupancy(x,y,z)+1)/256.0:water>0?(water+1)/256.0:0.0);
                }
            }
        }
        LuaVector size=new LuaVector(g[3],g[4],g[5]);
        mats.setstr(a.L,"Size",size);occ.setstr(a.L,"Size",size);
        a.push(mats);a.push(occ);
        return 2;
    }

    private static Object entry(Args a,LuaTable root,int i,int j,int k,String argument,int[] g){
        if(root.getnum(i) instanceof LuaTable y&&y.getnum(j) instanceof LuaTable z&&z.getnum(k)!=null&&countMatches(root,g))return z.getnum(k);
        throw a.fail("Bad argument %s to 'WriteVoxels' (%dx%dx%d array expected)",argument,g[3],g[4],g[5]);
    }
    private static boolean countMatches(LuaTable root,int[] g){return root.getn()==g[3];}

    static int write(Terrain t,Args a){
        int[] g=cells(RbxRegion3.check(a.L,a.first),a);
        LuaTable mats=Terrain.table(a.required(3),a),occ=Terrain.table(a.required(4),a);
        TerrainGrid grid=t.grid;
        for(int i=1;i<=g[3];i++)for(int j=1;j<=g[4];j++)for(int k=1;k<=g[5];k++){
            Object m=entry(a,mats,i,j,k,"materials",g),o=entry(a,occ,i,j,k,"occupancies",g);
            double v=Terrain.occupancy(o,a);
            int material=id(a,RbxEnumItem.coerce(a.L,"Material",m,"material").name),x=g[0]+i-1,y=g[1]+j-1,z=g[2]+k-1,value=stored(v);
            if(material==TerrainFill.AIR||value==0)grid.set(x,y,z,0,0,0);
            else if(material==TerrainFill.WATER)grid.set(x,y,z,0,0,value);
            else grid.set(x,y,z,material,value,0);
        }
        return 0;
    }

    static int readChannels(Terrain t,Args a,java.util.ArrayList<String> want){
        int[] g=cells(RbxRegion3.check(a.L,a.first),a);
        TerrainGrid grid=t.grid;
        LuaTable out=new LuaTable();
        for(String channel:want){
            LuaTable root=new LuaTable();
            out.setstr(a.L,channel,root);
            for(int i=1;i<=g[3];i++){
                LuaTable ys=new LuaTable();
                root.setnum(a.L,i,ys);
                for(int j=1;j<=g[4];j++){
                    LuaTable zs=new LuaTable();
                    ys.setnum(a.L,j,zs);
                    for(int k=1;k<=g[5];k++){
                        int x=g[0]+i-1,y=g[1]+j-1,z=g[2]+k-1,m=grid.material(x,y,z);
                        zs.setnum(a.L,k,switch(channel){
                            case "SolidMaterial"->RbxEnumItem.get("Material",m>=2?SmoothGrid.MATERIALS[m]:"Air").toLua();
                            case "SolidOccupancy"->m>=2?Math.min(1.0,(grid.occupancy(x,y,z)+1)/255.0):0.0;
                            default->grid.water(x,y,z)>0?Math.min(1.0,(grid.water(x,y,z)+1)/255.0):0.0;
                        });
                    }
                }
            }
        }
        out.setstr(a.L,"Size",new LuaVector(g[3],g[4],g[5]));
        a.push(out);
        return 1;
    }

    static void writeChannels(Terrain t,Args a,LuaTable mats,LuaTable solid,LuaTable liquid){
        int[] g=cells(RbxRegion3.check(a.L,a.first),a);
        TerrainGrid grid=t.grid;
        for(int i=1;i<=g[3];i++)for(int j=1;j<=g[4];j++)for(int k=1;k<=g[5];k++){
            int x=g[0]+i-1,y=g[1]+j-1,z=g[2]+k-1;
            Object m=Terrain.channelValue(mats,i,j,k,a),so=Terrain.channelValue(solid,i,j,k,a),lo=Terrain.channelValue(liquid,i,j,k,a);
            int oldMaterial=grid.material(x,y,z);
            int material=m!=null?id(a,RbxEnumItem.coerce(a.L,"Material",m,"material").name):oldMaterial>=2?oldMaterial:0;
            int value=so==null?grid.occupancy(x,y,z):stored(Terrain.occupancy(so,a)),water=lo==null?grid.water(x,y,z):stored(Terrain.occupancy(lo,a));
            grid.set(x,y,z,material<2?0:material,material<2?0:value,water);
        }
    }

    static void replace(Terrain t,Args a){
        int[] g=cells(RbxRegion3.check(a.L,a.first),a);
        int source=id(a,Terrain.material(a,3)),target=id(a,Terrain.material(a,4));
        if(source==TerrainFill.AIR)return;
        TerrainGrid grid=t.grid;
        for(int y=g[1];y<g[1]+g[4];y++)for(int z=g[2];z<g[2]+g[5];z++)for(int x=g[0];x<g[0]+g[3];x++){
            int water=grid.water(x,y,z),m=grid.material(x,y,z),o=grid.occupancy(x,y,z);
            if(source==TerrainFill.WATER){
                if(water==0)continue;
                if(target==TerrainFill.AIR)grid.set(x,y,z,m,o,0);
                else if(target!=TerrainFill.WATER&&m<2)grid.set(x,y,z,target,water,0);
            }else if(m==source){
                if(target==TerrainFill.AIR)grid.set(x,y,z,0,0,water);
                else if(target==TerrainFill.WATER)grid.set(x,y,z,0,0,Math.max(o,water));
                else grid.set(x,y,z,target,o,water);
            }
        }
    }

    static int count(Terrain t){
        long total=0;
        for(TerrainGrid.Chunk c:t.grid.chunks())for(int i=0;i<TerrainGrid.VOLUME;i++)if(c.material(i)>=2||c.water(i)>0)total++;
        return (int)Math.min(total,Integer.MAX_VALUE);
    }

    static Object copy(Terrain t,RbxEnv x,Args a){
        Object region=RbxTypes.region16From(a.required(1));
        if(region==null)throw a.fail("Region3int16 expected");
        short[] r=RbxTypes.region16Parts(region);
        int nx=r[3]-r[0]+1,ny=r[4]-r[1]+1,nz=r[5]-r[2]+1;
        if(nx<=0||ny<=0||nz<=0||(long)nx*ny*nz>LIMIT)throw a.fail("Terrain operation too large");
        Copy copy=new Copy(x,x.cls("TerrainRegion"));
        copy.nx=nx;copy.ny=ny;copy.nz=nz;
        copy.material=new byte[nx*ny*nz];copy.solid=new byte[nx*ny*nz];copy.water=new byte[nx*ny*nz];
        TerrainGrid grid=t.grid;
        int at=0;
        for(int y=0;y<ny;y++)for(int z=0;z<nz;z++)for(int i=0;i<nx;i++,at++){
            copy.material[at]=(byte)grid.material(r[0]+i,r[1]+y,r[2]+z);
            copy.solid[at]=(byte)grid.occupancy(r[0]+i,r[1]+y,r[2]+z);
            copy.water[at]=(byte)grid.water(r[0]+i,r[1]+y,r[2]+z);
        }
        return Classes.ud(x,copy);
    }

    static void paste(Terrain t,Args a){
        if(!(Instance.from(a.required(1)) instanceof Copy copy))throw a.fail("TerrainRegion expected");
        Object corner=RbxTypes.vector16From(a.required(2));
        if(corner==null)throw a.fail("Vector3int16 expected");
        short[] c=RbxTypes.vector16Parts(corner);
        boolean empty=a.get(3)==Boolean.TRUE;
        TerrainGrid grid=t.grid;
        int at=0;
        for(int y=0;y<copy.ny;y++)for(int z=0;z<copy.nz;z++)for(int i=0;i<copy.nx;i++,at++){
            int m=copy.material[at]&255,w=copy.water[at]&255;
            if(!empty&&m==0&&w==0)continue;
            grid.set(c[0]+i,c[1]+y,c[2]+z,m,copy.solid[at]&255,w);
        }
    }
}
