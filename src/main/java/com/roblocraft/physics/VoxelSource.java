package com.roblocraft.physics;

import java.util.List;

public interface VoxelSource {
    List<Voxel> collisionBoxes(int x, int y, int z);
    record GridCell(int x,int y,int z) {}
    default List<GridCell> solidCells(Bounds bounds){
        var result=new java.util.ArrayList<GridCell>();
        for(int x=(int)Math.floor(bounds.minX());x<=Math.floor(bounds.maxX());x++)for(int y=(int)Math.floor(bounds.minY());y<=Math.floor(bounds.maxY());y++)for(int z=(int)Math.floor(bounds.minZ());z<=Math.floor(bounds.maxZ());z++)if(!collisionBoxes(x,y,z).isEmpty())result.add(new GridCell(x,y,z));
        return result;
    }

    default boolean loaded(double x, double z) {
        return true;
    }

    default int shapeStamp(int x, int y, int z) {
        return 0;
    }

    long UNKNOWN_EPOCH = Long.MIN_VALUE;

    default long changeEpoch() {
        return UNKNOWN_EPOCH;
    }

    default long revision(Bounds bounds) {
        return 0;
    }

    default long revision(double minX,double minY,double minZ,double maxX,double maxY,double maxZ){return revision(new Bounds(minX,minY,minZ,maxX,maxY,maxZ));}

    default Fluid fluid(int x, int y, int z) {
        return null;
    }

    default boolean fluidNear(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        return false;
    }

    record Voxel(Bounds bounds, Material material) {}

    enum FluidKind {
        WATER(1, 1, .9, 1.4),
        LAVA(2.5, 4, .7, .5);
        public final double density, viscosity, cap, flowSpeed;

        FluidKind(double density, double viscosity, double cap, double flowSpeed) {
            this.density = density;
            this.viscosity = viscosity;
            this.cap = cap;
            this.flowSpeed = flowSpeed;
        }
    }

    record Fluid(FluidKind kind, double height, double flowX, double flowZ) {}
}
