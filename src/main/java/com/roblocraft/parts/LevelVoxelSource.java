package com.roblocraft.parts;

import com.roblocraft.physics.*;
import net.minecraft.server.level.ServerLevel;
import java.util.List;

final class LevelVoxelSource implements VoxelSource {
    private final SectionVoxelCache cache;
    LevelVoxelSource(ServerLevel level){cache=new SectionVoxelCache(level,false);}
    void clear(){cache.trim();}
    boolean terrainActive(){return cache.terrain()!=null;}
    public boolean loaded(double x,double z){return cache.loaded(x,z);}
    public long changeEpoch(){return cache.changeEpoch();}
    public int shapeStamp(int x,int y,int z){return cache.shapeStamp(x,y,z);}
    public List<Voxel> collisionBoxes(int x,int y,int z){return cache.collisionBoxes(x,y,z);}
    public List<GridCell> solidCells(Bounds bounds){return cache.solidCells(bounds);}
    public Fluid fluid(int x,int y,int z){return cache.fluid(x,y,z);}
    public boolean fluidNear(double minX,double minY,double minZ,double maxX,double maxY,double maxZ){return cache.fluidNear(minX,minY,minZ,maxX,maxY,maxZ);}
    public long revision(Bounds bounds){return cache.revision(bounds);}
    public long revision(double minX,double minY,double minZ,double maxX,double maxY,double maxZ){return cache.revision(minX,minY,minZ,maxX,maxY,maxZ);}
}
