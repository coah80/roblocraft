package com.roblocraft.client.mob;

import com.roblocraft.physics.*;
import com.roblocraft.parts.SectionVoxelCache;
import net.minecraft.client.multiplayer.ClientLevel;
import java.util.List;

public final class ClientVoxels implements VoxelSource {
    private final SectionVoxelCache cache;
    public ClientVoxels(ClientLevel level){cache=new SectionVoxelCache(level,true);}
    public boolean loaded(double x,double z){return cache.loaded(x,z);}
    public int shapeStamp(int x,int y,int z){return cache.shapeStamp(x,y,z);}
    public List<Voxel> collisionBoxes(int x,int y,int z){cache.trim();return cache.collisionBoxes(x,y,z);}
    public Fluid fluid(int x,int y,int z){return cache.fluid(x,y,z);}
    public boolean fluidNear(double minX,double minY,double minZ,double maxX,double maxY,double maxZ){return cache.fluidNear(minX,minY,minZ,maxX,maxY,maxZ);}
    public long revision(Bounds bounds){return cache.revision(bounds);}
    public long revision(double minX,double minY,double minZ,double maxX,double maxY,double maxZ){return cache.revision(minX,minY,minZ,maxX,maxY,maxZ);}
}
