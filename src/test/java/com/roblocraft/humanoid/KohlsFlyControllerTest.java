package com.roblocraft.humanoid;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class KohlsFlyControllerTest {
    private KohlsFlyController controller() { var c=new KohlsFlyController();c.setActive(true);return c; }
    @Test void reachesKaiSpeedInOneSecond() {
        var c=controller();for(int i=0;i<60;i++)c.step(new Vector(0,0,1),0,0,false,false,.05);
        assertEquals(100,c.velocity().length(),10);
        for(int i=0;i<300;i++)c.step(new Vector(0,0,1),0,0,false,false,.05);
        assertEquals(100,c.velocity().length(),1e-5);
    }
    @Test void pitchedForwardFlightFollowsCameraLookAndKaiSteadySpeed() {
        for(double pitch:new double[]{-Math.PI/3,Math.PI/3}) {
            for(double yaw:new double[]{0,Math.PI/2,-Math.PI/4}) {
                var move=new Vector(-Math.sin(yaw),0,Math.cos(yaw));
                var look=new Vector(-Math.sin(yaw)*Math.cos(pitch),-Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch));
                double increment=5*Math.abs(move.dot(look));
                double steadySpeed=Math.min(100,increment/(1-.95));
                var c=controller();for(int i=0;i<300;i++)c.step(move,yaw,pitch,false,false,.05);
                assertTrue(c.velocity().y()*pitch<0);
                double angle=Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,c.velocity().normalized().dot(look)))));
                assertTrue(angle<1,"angle="+angle);
                assertEquals(steadySpeed,c.velocity().length(),steadySpeed*.02);
            }
        }
    }
    @Test void cameraAxesRemainOrthonormalAcrossYawAndPitch() {
        for(double yaw:new double[]{0,Math.PI/2,-Math.PI/4})for(double pitch:new double[]{-Math.PI/3,0,Math.PI/3}) {
            var c=controller();c.step(new Vector(Math.cos(yaw),0,Math.sin(yaw)),yaw,pitch,false,false,.05);
            var right=c.velocity().scale(.2);
            c.reset();c.setActive(true);c.step(Vector.ZERO,yaw,pitch,true,false,.05);
            var up=c.velocity().scale(.2);
            c.reset();c.setActive(true);c.step(new Vector(-Math.sin(yaw),0,Math.cos(yaw)),yaw,pitch,false,false,.05);
            var forward=c.velocity().scale(1/(5*Math.cos(pitch)));
            assertEquals(1,right.length(),1e-10);assertEquals(1,up.length(),1e-10);assertEquals(1,forward.length(),1e-10);
            assertEquals(0,right.dot(up),1e-10);assertEquals(0,right.dot(forward),1e-10);assertEquals(0,up.dot(forward),1e-10);
            assertEquals(-Math.sin(pitch),forward.y(),1e-10);
        }
    }
    @Test void spaceAndControlUseCameraUpWithSpacePriority() {
        var c=controller();c.step(Vector.ZERO,0,0,true,true,.05);assertEquals(5,c.velocity().y());
        c.reset();c.setActive(true);c.step(Vector.ZERO,0,0,false,true,.05);assertEquals(-5,c.velocity().y());
        c.reset();c.setActive(true);c.step(Vector.ZERO,0,Math.PI/3,true,false,.05);assertEquals(2.5,c.velocity().y(),1e-10);assertEquals(5*Math.sin(Math.PI/3),c.velocity().z(),1e-10);
    }
    @Test void releaseHalvesInFourteenFramesAndReachesHover() {
        var c=controller();for(int i=0;i<300;i++)c.step(new Vector(0,0,1),0,0,false,false,.05);
        double initial=c.velocity().length();for(int i=0;i<14;i++)c.step(Vector.ZERO,0,0,false,false,.05);
        assertEquals(.5,c.velocity().length()/initial,.02);
        for(int i=0;i<90;i++)c.step(Vector.ZERO,0,0,false,false,.05);assertTrue(c.velocity().length()<1);
    }
    @Test void abilitySpeedScalesOutput() {
        var normal=controller();var fast=controller();for(int i=0;i<60;i++){normal.step(new Vector(0,0,1),0,0,false,false,.05);fast.step(new Vector(0,0,1),0,0,false,false,.1);}
        assertEquals(normal.velocity().length()*2,fast.velocity().length(),1e-10);
    }
    @Test void momentumFollowsCameraAndSurvivesToggle() {
        var c=controller();c.step(new Vector(0,0,1),0,0,false,false,.05);c.setActive(false);assertEquals(Vector.ZERO,c.step(Vector.ZERO,0,0,false,false,.05));
        c.setActive(true);c.step(Vector.ZERO,Math.PI/2,0,false,false,.05);assertEquals(-4.75,c.velocity().x(),1e-10);assertEquals(0,c.velocity().z(),1e-10);
        c.reset();assertFalse(c.active());assertEquals(Vector.ZERO,c.velocity());
    }
    @Test void bodyTracksFullCameraRotation() {
        var c=controller();for(int i=0;i<12;i++)c.step(Vector.ZERO,Math.PI/2,Math.PI/3,false,false,.05);
        assertEquals(Math.PI/2,c.yaw(),.006);assertEquals(Math.PI/3,c.pitch(),.004);
    }
}
