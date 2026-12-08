package com.roblocraft.parts;

import com.roblocraft.physics.*;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import java.util.*;
import java.util.function.Predicate;

public final class SectionVoxelCache implements VoxelSource {
    private static final class Section {
        final int[] states=new int[4096],materials=new int[4096];
        final List<Voxel>[] cells;
        @SuppressWarnings("unchecked") Section(){Arrays.fill(states,-1);cells=(List<Voxel>[])new List<?>[4096];}
    }
    private static final Predicate<BlockState> HAS_FLUID=state->!state.getFluidState().isEmpty();
    private final Level level;
    private final boolean cosmetic;
    private final BlockPos.MutableBlockPos position=new BlockPos.MutableBlockPos();
    private final Long2ObjectOpenHashMap<Section> sections=new Long2ObjectOpenHashMap<>();
    public SectionVoxelCache(Level level,boolean cosmetic){this.level=level;this.cosmetic=cosmetic;}
    com.roblocraft.terrain.TerrainCollision terrain(){
        if(level.dimension()!=Level.OVERWORLD)return null;
        var collision=level.isClientSide?com.roblocraft.terrain.TerrainCollision.CLIENT:com.roblocraft.terrain.TerrainCollision.server();
        return collision!=null&&collision.active()?collision:null;
    }
    @Override public long changeEpoch(){
        if(level.isClientSide||!(level instanceof BlockEpoch epoch))return UNKNOWN_EPOCH;
        var terrain=terrain();
        return terrain==null?epoch.roblocraft$epoch():epoch.roblocraft$epoch()+((long)terrain.grid().version()<<24);
    }
    public void trim(){if(sections.size()>256)sections.clear();}
    /** ClientLevel.hasChunk is a constant true (a client never refuses a chunk position), so a client asks its chunk cache whether the chunk really arrived: an unloaded one reads as void air with no collision. */
    @Override public boolean loaded(double x,double z){int cx=(int)Math.floor(x)>>4,cz=(int)Math.floor(z)>>4;return level.isClientSide?level.getChunkSource().getChunk(cx,cz,net.minecraft.world.level.chunk.status.ChunkStatus.FULL,false)!=null:level.hasChunk(cx,cz);}
    private net.minecraft.world.level.chunk.LevelChunk chunk(int x,int z){return level.getChunkSource().getChunkNow(x>>4,z>>4);}
    @Override public int shapeStamp(int x,int y,int z){var terrain=terrain();if(terrain!=null)return terrain.stamp(x,z);if(!loaded(x,z))return 0;var chunk=chunk(x,z);if(chunk==null)return 0;position.set(x,y,z);return Block.getId(chunk.getBlockState(position));}
    @Override public List<Voxel> collisionBoxes(int x,int y,int z){
        var terrain=terrain();
        if(terrain!=null)return terrainBoxes(terrain,x,y,z);
        if(!loaded(x,z))return List.of();var chunk=chunk(x,z);if(chunk==null)return List.of();position.set(x,y,z);BlockState state=chunk.getBlockState(position);
        long key=net.minecraft.core.SectionPos.asLong(x>>4,y>>4,z>>4);Section section=sections.get(key);
        if(section==null){section=new Section();sections.put(key,section);}
        int cell=(y&15)<<8|(z&15)<<4|(x&15),id=Block.getId(state);
        if(section.states[cell]==id&&!state.getBlock().hasDynamicShape())return section.cells[cell];
        List<Voxel> boxes=new ArrayList<>();Material material=cosmetic?Material.Plastic:PhysicsParts.material(state);
        var shapes=state.getCollisionShape(level,position).toAabbs();
        for(int i=0;i<shapes.size();i++){var box=shapes.get(i);boxes.add(new Voxel(new Bounds(x+box.minX,y+box.minY,z+box.minZ,x+box.maxX,y+box.maxY,z+box.maxZ),material));}
        section.cells[cell]=boxes.isEmpty()?List.of():List.copyOf(boxes);section.states[cell]=id;section.materials[cell]=material.ordinal();return section.cells[cell];
    }
    private List<Voxel> terrainBoxes(com.roblocraft.terrain.TerrainCollision terrain,int x,int y,int z){
        long key=net.minecraft.core.SectionPos.asLong(x>>4,y>>4,z>>4);Section section=sections.get(key);
        if(section==null){section=new Section();sections.put(key,section);}
        int cell=(y&15)<<8|(z&15)<<4|(x&15),stamp=terrain.stamp(x,z);
        if(section.states[cell]==stamp)return section.cells[cell];
        List<Voxel> boxes=new ArrayList<>();Material material=cosmetic?Material.Plastic:terrainMaterial(terrain,x,y,z);
        terrain.boxes(x,y,z,(a,b,c,d,e,f)->boxes.add(new Voxel(new Bounds(a,b,c,d,e,f),material)));
        section.cells[cell]=boxes.isEmpty()?List.of():List.copyOf(boxes);section.states[cell]=stamp;return section.cells[cell];
    }
    private static Material terrainMaterial(com.roblocraft.terrain.TerrainCollision terrain,int x,int y,int z){
        var grid=terrain.grid();
        int cx=(int)Math.floor((x+.5)/1.44),cy=(int)Math.floor((y+.5)/1.44),cz=(int)Math.floor((z+.5)/1.44);
        int id=grid.material(cx,cy,cz);
        if(id<2)id=grid.material(cx,cy-1,cz);
        if(id<2)return Material.Plastic;
        return PhysicsParts.material(com.roblocraft.luau.mc.TerrainMaterials.block(com.roblocraft.roblox.SmoothGrid.MATERIALS[id]));
    }
    @Override public Fluid fluid(int x,int y,int z){
        if(!loaded(x,z))return null;var chunk=chunk(x,z);if(chunk==null)return null;position.set(x,y,z);
        var state=chunk.getFluidState(position);if(state.isEmpty())return null;
        var flow=state.getFlow(level,position);
        return new Fluid(state.is(FluidTags.LAVA)?FluidKind.LAVA:FluidKind.WATER,state.getHeight(level,position),flow.x,flow.z);
    }
    private final it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap fluidSections=new it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap();
    @Override public List<GridCell> solidCells(Bounds bounds){
        var result=new ArrayList<GridCell>();
        int x0=(int)Math.floor(bounds.minX()),x1=(int)Math.floor(bounds.maxX()),z0=(int)Math.floor(bounds.minZ()),z1=(int)Math.floor(bounds.maxZ());
        int y0=Math.max(level.getMinBuildHeight(),(int)Math.floor(bounds.minY())),y1=Math.min(level.getMaxBuildHeight()-1,(int)Math.floor(bounds.maxY()));
        for(int cx=x0>>4;cx<=x1>>4;cx++)for(int cz=z0>>4;cz<=z1>>4;cz++){
            var chunk=level.getChunkSource().getChunkNow(cx,cz);if(chunk==null)continue;
            for(int sy=y0>>4;sy<=y1>>4;sy++){
                int index=chunk.getSectionIndexFromSectionY(sy);if(index<0||index>=chunk.getSections().length)continue;
                var section=chunk.getSections()[index];
                if(terrain()!=null){
                    for(int x=Math.max(x0,cx<<4);x<=Math.min(x1,(cx<<4)+15);x++)for(int y=Math.max(y0,sy<<4);y<=Math.min(y1,(sy<<4)+15);y++)for(int z=Math.max(z0,cz<<4);z<=Math.min(z1,(cz<<4)+15);z++)if(!collisionBoxes(x,y,z).isEmpty())result.add(new GridCell(x,y,z));
                    continue;
                }
                if(section.hasOnlyAir())continue;
                for(int x=Math.max(x0,cx<<4);x<=Math.min(x1,(cx<<4)+15);x++)for(int y=Math.max(y0,sy<<4);y<=Math.min(y1,(sy<<4)+15);y++)for(int z=Math.max(z0,cz<<4);z<=Math.min(z1,(cz<<4)+15);z++)if(!section.getBlockState(x&15,y&15,z&15).isAir()&&!collisionBoxes(x,y,z).isEmpty())result.add(new GridCell(x,y,z));
            }
        }
        return result;
    }
    private long fluidEpoch=UNKNOWN_EPOCH;
    private boolean sectionHasFluid(int cx,int sy,int cz,long epoch){
        long key=net.minecraft.core.SectionPos.asLong(cx,sy,cz);
        if(epoch!=UNKNOWN_EPOCH){byte known=fluidSections.get(key);if(known!=0)return known>0;}
        var chunk=level.getChunkSource().getChunkNow(cx,cz);
        boolean has=false;
        if(chunk!=null){var sections=chunk.getSections();int index=chunk.getSectionIndexFromSectionY(sy);has=index>=0&&index<sections.length&&sections[index].maybeHas(HAS_FLUID);}
        if(epoch!=UNKNOWN_EPOCH&&chunk!=null)fluidSections.put(key,(byte)(has?1:-1));
        return has;
    }
    @Override public boolean fluidNear(double minX,double minY,double minZ,double maxX,double maxY,double maxZ){
        long epoch=changeEpoch();
        if(epoch!=fluidEpoch){fluidSections.clear();fluidEpoch=epoch;}
        int sy0=Math.max(level.getMinSection(),(int)Math.floor(minY)>>4),sy1=Math.min(level.getMaxSection()-1,(int)Math.floor(maxY)>>4);
        for(int cx=(int)Math.floor(minX)>>4;cx<=(int)Math.floor(maxX)>>4;cx++)for(int cz=(int)Math.floor(minZ)>>4;cz<=(int)Math.floor(maxZ)>>4;cz++)
            for(int sy=sy0;sy<=sy1;sy++)if(sectionHasFluid(cx,sy,cz,epoch))return true;
        return false;
    }
    @Override public long revision(Bounds b){return revision(b.minX(),b.minY(),b.minZ(),b.maxX(),b.maxY(),b.maxZ());}
    @Override public long revision(double minX,double minY,double minZ,double maxX,double maxY,double maxZ){
        int x0=(int)Math.floor(minX),x1=(int)Math.floor(maxX),y0=(int)Math.floor(minY),y1=(int)Math.floor(maxY),z0=(int)Math.floor(minZ),z1=(int)Math.floor(maxZ);
        if((long)(x1-x0+1)*(y1-y0+1)*(z1-z0+1)>4096)return changeEpoch();
        var t=terrain();
        if(t!=null){
            long hash=1;
            for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
                int stamp=t.stamp(x,z);
                for(int y=y0;y<=y1;y++)hash=31*hash+stamp;
            }
            return hash;
        }
        int minSy=level.getMinSection(),maxSy=level.getMaxSection()-1;
        int sy0=Math.max(minSy,y0>>4),sy1=Math.min(maxSy,y1>>4);
        boolean anySolid=false;
        outer:
        for(int cx=x0>>4;cx<=x1>>4;cx++)for(int cz=z0>>4;cz<=z1>>4;cz++){
            var ch=level.getChunkSource().getChunkNow(cx,cz);
            if(ch==null)continue;
            var secs=ch.getSections();
            for(int sy=sy0;sy<=sy1;sy++){
                int idx=ch.getSectionIndexFromSectionY(sy);
                if(idx>=0&&idx<secs.length&&!secs[idx].hasOnlyAir()){anySolid=true;break outer;}
            }
        }
        if(!anySolid)return 1L;
        long hash=1;
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
            var ch=level.getChunkSource().getChunkNow(x>>4,z>>4);
            if(ch==null)continue;
            for(int y=y0;y<=y1;y++){position.set(x,y,z);hash=31*hash+Block.getId(ch.getBlockState(position));}
        }
        return hash;
    }
}
