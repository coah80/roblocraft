package com.roblocraft.parts;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.*;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

public final class LargeParts {
    private static final int CELL_SHIFT=6,MAX_PART_CELLS=64,MAX_QUERY_CELLS=256;
    private static final class World{
        final Set<PhysicsPartEntity> all=Collections.newSetFromMap(new IdentityHashMap<>());
        final Long2ObjectOpenHashMap<ArrayList<PhysicsPartEntity>> cells=new Long2ObjectOpenHashMap<>();
        final ArrayList<PhysicsPartEntity> wide=new ArrayList<>();
        int stamp;
    }
    private static final Map<Level,World> worlds=new WeakHashMap<>();
    private static final Map<PhysicsPartEntity,ChunkPos> tickets=new IdentityHashMap<>();
    private static final net.minecraft.server.level.TicketType<Integer> ticketType=net.minecraft.server.level.TicketType.create("roblocraft_large_part",Integer::compare);
    private LargeParts() {}
    public static void update(PhysicsPartEntity part){
        if(part.largeSeen==part.getBoundingBox()&&part.largeOwned==part.scriptOwned&&!part.isRemoved())return;
        refresh(part);
    }
    private static synchronized void refresh(PhysicsPartEntity part){
        if(part.isRemoved()){remove(part);return;}
        var b=part.getBoundingBox();
        part.largeSeen=b;
        part.largeOwned=part.scriptOwned;
        if(b.getXsize()>4||b.getYsize()>4||b.getZsize()>4)index(worlds.computeIfAbsent(part.level(),k->new World()),part,b);
        else{var world=worlds.get(part.level());if(world!=null)drop(part.level(),world,part);}
        if(part.level() instanceof net.minecraft.server.level.ServerLevel level){
            var old=tickets.get(part);
            var next=part.scriptOwned||huge(part)?part.chunkPosition():null;
            if(!Objects.equals(old,next)){
                if(old!=null)level.getChunkSource().removeRegionTicket(ticketType,old,0,part.getId());
                if(next==null)tickets.remove(part);
                else{tickets.put(part,next);level.getChunkSource().addRegionTicket(ticketType,next,0,part.getId());}
            }
        }
    }
    private static boolean wide(int x0,int z0,int x1,int z1){return (long)(x1-x0+1)*(z1-z0+1)>MAX_PART_CELLS;}
    private static void index(World world,PhysicsPartEntity part,AABB b){
        int x0=Mth.floor(b.minX)>>CELL_SHIFT,z0=Mth.floor(b.minZ)>>CELL_SHIFT,x1=Mth.floor(b.maxX)>>CELL_SHIFT,z1=Mth.floor(b.maxZ)>>CELL_SHIFT;
        if(!world.all.add(part)){
            if(part.largeX0==x0&&part.largeZ0==z0&&part.largeX1==x1&&part.largeZ1==z1)return;
            unindex(world,part);
        }
        part.largeX0=x0;part.largeZ0=z0;part.largeX1=x1;part.largeZ1=z1;
        if(wide(x0,z0,x1,z1)){world.wide.add(part);return;}
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
            long key=ChunkPos.asLong(x,z);
            var cell=world.cells.get(key);
            if(cell==null){cell=new ArrayList<>(4);world.cells.put(key,cell);}
            cell.add(part);
        }
    }
    private static void unindex(World world,PhysicsPartEntity part){
        if(wide(part.largeX0,part.largeZ0,part.largeX1,part.largeZ1)){world.wide.remove(part);return;}
        for(int x=part.largeX0;x<=part.largeX1;x++)for(int z=part.largeZ0;z<=part.largeZ1;z++){
            long key=ChunkPos.asLong(x,z);
            var cell=world.cells.get(key);
            if(cell==null)continue;
            cell.remove(part);
            if(cell.isEmpty())world.cells.remove(key);
        }
    }
    private static void drop(Level level,World world,PhysicsPartEntity part){
        if(!world.all.remove(part))return;
        unindex(world,part);
        if(world.all.isEmpty())worlds.remove(level);
    }
    public static synchronized void remove(PhysicsPartEntity part){
        part.largeSeen=null;
        var world=worlds.get(part.level());if(world!=null)drop(part.level(),world,part);
        var chunk=tickets.remove(part);
        if(chunk!=null&&part.level() instanceof net.minecraft.server.level.ServerLevel level)level.getChunkSource().removeRegionTicket(ticketType,chunk,0,part.getId());
    }
    public static synchronized List<PhysicsPartEntity> in(Level level,AABB box){
        var world=worlds.get(level);
        if(world==null)return List.of();
        int x0=Mth.floor(box.minX)>>CELL_SHIFT,z0=Mth.floor(box.minZ)>>CELL_SHIFT,x1=Mth.floor(box.maxX)>>CELL_SHIFT,z1=Mth.floor(box.maxZ)>>CELL_SHIFT;
        if((long)(x1-x0+1)*(z1-z0+1)>MAX_QUERY_CELLS)return new ArrayList<>(world.all);
        var out=new ArrayList<PhysicsPartEntity>(world.wide.size()+8);
        out.addAll(world.wide);
        int stamp=++world.stamp;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
            var cell=world.cells.get(ChunkPos.asLong(x,z));
            if(cell==null)continue;
            for(int i=0;i<cell.size();i++){
                var part=cell.get(i);
                if(part.largeStamp!=stamp){part.largeStamp=stamp;out.add(part);}
            }
        }
        return out;
    }
    public static synchronized void clear(boolean server){
        if(server)tickets.clear();
        worlds.entrySet().removeIf(entry->{if(entry.getKey().isClientSide()==server)return false;for(var part:entry.getValue().all)part.largeSeen=null;return true;});
    }
    public static boolean huge(PhysicsPartEntity part){var b=part.getBoundingBox();return b.getXsize()>32||b.getYsize()>32||b.getZsize()>32;}
}
