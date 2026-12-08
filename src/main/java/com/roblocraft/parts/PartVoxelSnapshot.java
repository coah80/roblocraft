package com.roblocraft.parts;

import com.roblocraft.physics.*;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.server.level.ServerLevel;
import java.util.List;

final class PartVoxelSnapshot {
    private static final class Section {
        int[] stamps;
        List<VoxelSource.Voxel>[] boxes;
        VoxelSource.Fluid[] fluids;
        boolean dynamic;
        int emptyStamp;
        @SuppressWarnings("unchecked") void allocate(){stamps=new int[4096];boxes=(List<VoxelSource.Voxel>[])new List<?>[4096];}
    }
    static final class Snapshot implements VoxelSource {
        final Long2ObjectOpenHashMap<Section> sections;
        final Long2BooleanOpenHashMap chunks;
        final long epoch;
        volatile boolean incomplete;
        Snapshot(Long2ObjectOpenHashMap<Section> sections,Long2BooleanOpenHashMap chunks,long epoch){this.sections=sections;this.chunks=chunks;this.epoch=epoch;}
        public long changeEpoch(){return epoch;}
        public boolean loaded(double x,double z){long key=ChunkPos.asLong((int)Math.floor(x)>>4,(int)Math.floor(z)>>4);if(!chunks.containsKey(key))incomplete=true;return chunks.get(key);}
        private Section section(int x,int y,int z){var s=sections.get(SectionPos.asLong(x>>4,y>>4,z>>4));if(s==null&&(loaded(x,z)||!chunks.containsKey(ChunkPos.asLong(x>>4,z>>4))))incomplete=true;return s;}
        private static int cell(int x,int y,int z){return (y&15)<<8|(z&15)<<4|(x&15);}
        public int shapeStamp(int x,int y,int z){var s=section(x,y,z);return s==null?0:s.stamps==null?s.emptyStamp:s.stamps[cell(x,y,z)];}
        public List<Voxel> collisionBoxes(int x,int y,int z){var s=section(x,y,z);if(s==null||s.boxes==null)return List.of();return s.boxes[cell(x,y,z)];}
        public Fluid fluid(int x,int y,int z){var s=section(x,y,z);return s==null||s.fluids==null?null:s.fluids[cell(x,y,z)];}
        public List<GridCell> solidCells(Bounds bounds){
            var result=new java.util.ArrayList<GridCell>();
            for(var entry:sections.long2ObjectEntrySet()){
                var section=entry.getValue();if(section.boxes==null)continue;
                long key=entry.getLongKey();int x0=SectionPos.x(key)<<4,y0=SectionPos.y(key)<<4,z0=SectionPos.z(key)<<4;
                if(x0+16<bounds.minX()||x0>bounds.maxX()||y0+16<bounds.minY()||y0>bounds.maxY()||z0+16<bounds.minZ()||z0>bounds.maxZ())continue;
                for(int i=0;i<4096;i++)if(section.boxes[i]!=null&&!section.boxes[i].isEmpty()){
                    int x=x0+(i&15),y=y0+(i>>8),z=z0+((i>>4)&15);
                    if(x+1>=bounds.minX()&&x<=bounds.maxX()&&y+1>=bounds.minY()&&y<=bounds.maxY()&&z+1>=bounds.minZ()&&z<=bounds.maxZ())result.add(new GridCell(x,y,z));
                }
            }
            return result;
        }
        public boolean fluidNear(double x,double y,double z,double u,double v,double w){
            for(int cx=(int)Math.floor(x)>>4;cx<=(int)Math.floor(u)>>4;cx++)for(int cy=(int)Math.floor(y)>>4;cy<=(int)Math.floor(v)>>4;cy++)for(int cz=(int)Math.floor(z)>>4;cz<=(int)Math.floor(w)>>4;cz++){var s=sections.get(SectionPos.asLong(cx,cy,cz));if(s!=null&&s.fluids!=null)return true;}
            return false;
        }
        public long revision(double x,double y,double z,double u,double v,double w){if((Math.floor(u)-Math.floor(x)+1)*(Math.floor(v)-Math.floor(y)+1)*(Math.floor(w)-Math.floor(z)+1)>4096)return epoch;long h=1;for(int bx=(int)Math.floor(x);bx<=Math.floor(u);bx++)for(int by=(int)Math.floor(y);by<=Math.floor(v);by++)for(int bz=(int)Math.floor(z);bz<=Math.floor(w);bz++)if(loaded(bx,bz))h=31*h+shapeStamp(bx,by,bz);return h;}
    }
    private final ServerLevel level;
    private final LevelVoxelSource source;
    private final Long2ObjectOpenHashMap<Section> cached=new Long2ObjectOpenHashMap<>();
    private final BlockPos.MutableBlockPos position=new BlockPos.MutableBlockPos();
    private final double[] lo=new double[3],hi=new double[3];
    private long epoch=VoxelSource.UNKNOWN_EPOCH;
    PartVoxelSnapshot(ServerLevel level,LevelVoxelSource source){this.level=level;this.source=source;}
    Snapshot capture(List<RigidBox> bodies){
        long now=source.changeEpoch();if(now!=epoch){cached.clear();epoch=now;}
        if(cached.size()>4096)cached.clear();
        var selected=new Long2ObjectOpenHashMap<Section>();var chunks=new Long2BooleanOpenHashMap();
        for(int i=0;i<bodies.size();i++){
            var b=bodies.get(i);b.writeBounds(lo,hi);
            double margin=b.sleeping||b.anchored?1:8,dx=Math.abs(b.linearVelocity.x)*.1,dy=Math.abs(b.linearVelocity.y)*.1,dz=Math.abs(b.linearVelocity.z)*.1;
            int x0=(int)Math.floor(lo[0]-margin-dx)>>4,x1=(int)Math.floor(hi[0]+margin+dx)>>4,y0=(int)Math.floor(lo[1]-margin-dy)>>4,y1=(int)Math.floor(hi[1]+margin+dy)>>4,z0=(int)Math.floor(lo[2]-margin-dz)>>4,z1=(int)Math.floor(hi[2]+margin+dz)>>4;
            for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
                long ck=ChunkPos.asLong(x,z);boolean loaded=chunks.containsKey(ck)?chunks.get(ck):source.loaded(x*16,z*16);chunks.put(ck,loaded);if(!loaded)continue;
                for(int y=y0;y<=y1;y++){
                    long key=SectionPos.asLong(x,y,z);if(selected.containsKey(key))continue;
                    var section=cached.get(key);
                    if(section==null||section.dynamic){section=read(x,y,z);cached.put(key,section);}
                    selected.put(key,section);
                }
            }
        }
        return new Snapshot(selected,chunks,now);
    }
    private Section read(int x,int y,int z){
        var result=new Section();var chunk=level.getChunkSource().getChunkNow(x,z);
        int index=level.getSectionIndexFromSectionY(y);
        if(chunk==null||index<0||index>=chunk.getSections().length){result.emptyStamp=Block.getId(Blocks.VOID_AIR.defaultBlockState());return result;}
        var data=chunk.getSection(index);boolean terrain=source.terrainActive();if(terrain){result.allocate();for(int dy=0;dy<16;dy++)for(int dz=0;dz<16;dz++)for(int dx=0;dx<16;dx++){int cell=dy<<8|dz<<4|dx,bx=x*16+dx,by=y*16+dy,bz=z*16+dz;result.stamps[cell]=source.shapeStamp(bx,by,bz);result.boxes[cell]=source.collisionBoxes(bx,by,bz);}if(data.maybeHas(s->!s.getFluidState().isEmpty())){result.fluids=new VoxelSource.Fluid[4096];for(int dy=0;dy<16;dy++)for(int dz=0;dz<16;dz++)for(int dx=0;dx<16;dx++)result.fluids[dy<<8|dz<<4|dx]=source.fluid(x*16+dx,y*16+dy,z*16+dz);}return result;}if(data.hasOnlyAir()){var state=data.getBlockState(0,0,0);if(!data.maybeHas(s->s!=state)){result.emptyStamp=Block.getId(state);return result;}}
        result.allocate();boolean fluid=data.maybeHas(s->!s.getFluidState().isEmpty());if(fluid)result.fluids=new VoxelSource.Fluid[4096];
        for(int dy=0;dy<16;dy++)for(int dz=0;dz<16;dz++)for(int dx=0;dx<16;dx++){
            int cell=dy<<8|dz<<4|dx,bx=x*16+dx,by=y*16+dy,bz=z*16+dz;position.set(bx,by,bz);
            var state=level.getBlockState(position);result.stamps[cell]=Block.getId(state);result.boxes[cell]=source.collisionBoxes(bx,by,bz);result.dynamic|=state.getBlock().hasDynamicShape();if(fluid)result.fluids[cell]=source.fluid(bx,by,bz);
        }
        return result;
    }
}
