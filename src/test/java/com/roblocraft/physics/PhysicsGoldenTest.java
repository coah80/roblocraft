package com.roblocraft.physics;

import org.junit.jupiter.api.Test;
import org.joml.Vector3d;
import org.joml.Quaterniond;
import java.lang.Math;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;

class PhysicsGoldenTest {
    @Test void engineMatchesRecordedScenes() throws IOException {
        long[] reference=new long[PhysicsEvidence.SCENES.length];
        long awakeReference=0;
        String prior=System.getProperty("roblocraft.physics.workers");
        try {for(int workers:new int[]{1,2,4,8}){
        System.setProperty("roblocraft.physics.workers",Integer.toString(workers));
        int sceneIndex=0;
        for(String name:PhysicsEvidence.SCENES) {
            long hash=1;
            var world=PhysicsEvidence.scene(name);
            double maxPosition=0,maxAngle=0,maxVelocity=0,finalPosition=0;
            try(var in=new DataInputStream(new GZIPInputStream(Files.newInputStream(PhysicsEvidence.GOLD.resolve(name+".bin.gz"))))) {
                assertTrue(in.readUTF().startsWith("legacy2016:"));
                int ticks=in.readInt();assertEquals(PhysicsEvidence.TICKS,ticks);assertEquals(world.bodies().size(),in.readInt());
                for(int tick=0;tick<ticks;tick++) {
                    world.tick();
                    for(var b:world.bodies()) {
                        for(double value:PhysicsEvidence.state(b))hash=31*hash+Double.doubleToLongBits(value);
                        hash=31*hash+(b.sleeping?1:0);
                        double[] expected=new double[13];for(int i=0;i<13;i++)expected[i]=in.readDouble();boolean sleeping=in.readBoolean();
                        Vector3d pos=new Vector3d(expected[0],expected[1],expected[2]);
                        double distance=pos.distance(b.position);
                        double dot=Math.abs(b.orientation.dot(new Quaterniond(expected[3],expected[4],expected[5],expected[6])));
                        double angle=Math.toDegrees(2*Math.acos(Math.min(1,dot)));
                        assertTrue(Double.isFinite(distance)&&Double.isFinite(angle),name+" nonfinite tick="+tick);
                        if(tick<40){maxPosition=Math.max(maxPosition,distance);maxAngle=Math.max(maxAngle,angle);assertTrue(distance<=.02&&angle<=2,name+" tick="+tick+" id="+b.id+" position="+distance+" degrees="+angle);}
                        maxVelocity=Math.max(maxVelocity,b.linearVelocity.distance(new Vector3d(expected[7],expected[8],expected[9])));
                        if(tick==ticks-1){finalPosition=Math.max(finalPosition,distance);assertEquals(sleeping,b.sleeping,name+" rest class id="+b.id);assertTrue(distance<=.15,name+" final position id="+b.id+" distance="+distance);}
                    }
                }
                assertEquals(-1,in.read());
            }
            if(workers==1)reference[sceneIndex]=hash;
            else assertEquals(reference[sceneIndex],hash,name+" scheduling-independent trace workers="+workers);
            sceneIndex++;
            System.out.println("EQUIVALENCE workers="+workers+" "+name+" first2sPosition="+maxPosition+" degrees="+maxAngle+" finalPosition="+finalPosition+" maxVelocityDelta="+maxVelocity);
        }
        long awakeHash=1;
        var awake=PhysicsEvidence.awakeScene(1000);
        for(int tick=0;tick<80;tick++){
            PhysicsEvidence.forceAwake(awake);awake.tick();
            for(var b:awake.bodies()){
                for(double value:PhysicsEvidence.state(b))awakeHash=31*awakeHash+Double.doubleToLongBits(value);
                awakeHash=31*awakeHash+(b.sleeping?1:0);
            }
        }
        if(workers==1)awakeReference=awakeHash;
        else assertEquals(awakeReference,awakeHash,"1000 awake scheduling-independent trace workers="+workers);
        System.out.println("SCHEDULING workers="+workers+" awake1000 hash="+awakeHash);
        }} finally {if(prior==null)System.clearProperty("roblocraft.physics.workers");else System.setProperty("roblocraft.physics.workers",prior);}
    }
}
