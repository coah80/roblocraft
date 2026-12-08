package com.roblocraft.physics;

import org.junit.jupiter.api.Test;
import org.joml.Vector3d;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class CosmeticPhysicsTest {
    private static final VoxelSource FLOOR=(x,y,z)->y==-1?List.of(new VoxelSource.Voxel(new Bounds(x,-1,z,x+1,0,z+1),Material.Plastic)):List.of();
    @Test void rotatedCorpseLandsWithoutPassingThroughTerrain(){var world=new PhysicsWorld(FLOOR);world.cosmetic=true;var body=new RigidBox(1,new Vector3d(.5,3,.5),new Vector3d(.3,.6,.3),Material.Plastic);body.orientation.rotateZ(.3);body.refresh();world.add(body);for(int i=0;i<400;i++)world.advance(.0125,1);assertTrue(body.position.y>0);assertTrue(body.bounds().minY()>-.05);assertTrue(body.linearVelocity.length()<.5);}
    @Test void sameMobPiecesSeparateAndGroupFilterSkipsOtherMobs(){var world=new PhysicsWorld((x,y,z)->List.of());world.cosmetic=true;world.pairFilter=(a,b)->a.collisionGroup==b.collisionGroup;var a=new RigidBox(1,new Vector3d(0,5,0),new Vector3d(1),Material.Plastic);var b=new RigidBox(2,new Vector3d(.5,5,0),new Vector3d(1),Material.Plastic);a.collisionGroup=1;b.collisionGroup=1;world.add(a);world.add(b);world.advance(.01,1);assertTrue(b.position.x-a.position.x>.5, ()->"dx="+(b.position.x-a.position.x)+" y="+a.position.y);var c=new RigidBox(3,new Vector3d(a.position),new Vector3d(1),Material.Plastic);c.collisionGroup=2;world.add(c);double x=c.position.x;world.advance(.01,1);assertEquals(x,c.position.x,1e-9);}
}
