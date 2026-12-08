package com.roblocraft.parts;

import com.roblocraft.physics.PhysicsWorld;
import java.util.ArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

final class SleepingParts {
    private final ServerLevel level;
    private final PhysicsWorld world;
    private final LevelVoxelSource voxels;
    private final ArrayList<PhysicsPartEntity> parts;
    private long revision=Long.MIN_VALUE,epoch;
    private long rejectedRevision=Long.MIN_VALUE;
    private double minX,minY,minZ,maxX,maxY,maxZ;
    SleepingParts(ServerLevel level,PhysicsWorld world,LevelVoxelSource voxels,ArrayList<PhysicsPartEntity> parts){this.level=level;this.world=world;this.voxels=voxels;this.parts=parts;}
    boolean current(){return revision==world.activityVersion()&&epoch==voxels.changeEpoch();}
    boolean ready(ArrayList<LivingEntity> living){
        if(parts.size()<=800||level.getGameTime()%200==0||!current())return false;
        for(int i=0;i<living.size();i++){var entity=living.get(i);if(!entity.isAlive()||entity.isSpectator())continue;var box=entity.getBoundingBox();if(box.maxX>minX-.03&&box.minX<maxX+.03&&box.maxY>minY-.03&&box.minY<maxY+.03&&box.maxZ>minZ-.03&&box.minZ<maxZ+.03)return false;}
        for(int i=0;i<parts.size();i++){
            var p=parts.get(i);var b=p.body;
            if(p.isRemoved()||!p.tickDetached||!p.managed||p.managedAnchored!=p.anchored||p.lifetime>=0||p.scriptOwned||p.avatarPart()>=0||!b.sleeping||b.activationDelay>0||p.isPassenger()||!p.getPassengers().isEmpty()||p.getX()!=b.position.x||p.getY()!=b.position.y||p.getZ()!=b.position.z)return false;
        }
        return true;
    }
    void prime(){
        if(parts.size()<=800||current()||rejectedRevision==world.activityVersion()&&level.getGameTime()%200!=0)return;
        minX=minY=minZ=Double.POSITIVE_INFINITY;maxX=maxY=maxZ=Double.NEGATIVE_INFINITY;
        for(int i=0;i<parts.size();i++){
            var p=parts.get(i);
            if(p.isRemoved()||!p.tickDetached||p.lifetime>=0||p.scriptOwned||p.avatarPart()>=0||!p.sleepSettled()){revision=Long.MIN_VALUE;rejectedRevision=world.activityVersion();return;}
            var box=p.getBoundingBox();minX=Math.min(minX,box.minX);minY=Math.min(minY,box.minY);minZ=Math.min(minZ,box.minZ);maxX=Math.max(maxX,box.maxX);maxY=Math.max(maxY,box.maxY);maxZ=Math.max(maxZ,box.maxZ);
        }
        revision=world.activityVersion();rejectedRevision=Long.MIN_VALUE;epoch=voxels.changeEpoch();
    }
    void tick(){for(int i=0;i<parts.size();i++)parts.get(i).tickCount++;world.sleepingTick();}
}
