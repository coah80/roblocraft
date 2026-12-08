package com.roblocraft.gear;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class GearMathTest {
    @Test void allGripFramesAreProperRotations(){
        for(var kind:GearKind.values())for(boolean lunge:new boolean[]{false,true})assertEquals(1,kind.grip(lunge).determinant(),1e-5,kind.id);
    }
    @Test void scalesPlayersAndMobs(){assertEquals(20,GearMath.damage(100,20,true));assertEquals(40,GearMath.damage(100,40,true));assertEquals(6,GearMath.damage(30,200,false));}
    @Test void cubeIncludesCornersAndIntersectingBounds(){assertTrue(GearMath.cube(3.9,3.9,3.9,5,5,5,0,0,0,4));assertFalse(GearMath.cube(4.1,0,0,5,1,1,0,0,0,4));assertTrue(GearMath.cube(4,0,0,5,1,1,0,0,0,4));}
    @Test void pressureUsesBoundingRadiusSquared(){assertEquals(500000*4/4560d,GearMath.impulse(500000,2),1e-10);assertEquals(0,GearMath.impulse(0,2));}
    @Test void lungeWindowIsStrictAndFirstClickSlashes(){assertFalse(GearMath.lunge(100,-100));assertTrue(GearMath.lunge(103,100));assertFalse(GearMath.lunge(104,100));assertFalse(GearMath.lunge(105,100));}
    @Test void wallHasTwelveNonoverlappingCenters(){
        var centers=GearMath.wall();assertEquals(12,centers.size());assertEquals(12,centers.stream().distinct().count());
        for(var p:centers){assertTrue(p.x>=-4&&p.x<=4);assertTrue(p.y>=.6-1e-9&&p.y<=4.2+1e-9);assertEquals(1,p.z);}
        assertEquals(3,centers.stream().map(p->p.x).distinct().count());assertEquals(4,centers.stream().map(p->p.y).distinct().count());
        for(int i=0;i<centers.size();i++)for(int j=i+1;j<centers.size();j++){
            var a=centers.get(i);var b=centers.get(j);
            assertTrue(Math.abs(a.x-b.x)>=4-1e-9||Math.abs(a.y-b.y)>=1.2-1e-9);
        }
    }
    @Test void lowTrajectoryHitsTheRequestedPoint(){double theta=GearMath.launchAngle(20,3),t=20/(85*Math.cos(theta));assertEquals(3,85*Math.sin(theta)*t-.5*196.2*t*t,1e-8);assertEquals(Math.PI/4,GearMath.launchAngle(1000,0));}
}
