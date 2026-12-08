package com.roblocraft.client.fx;

import com.roblocraft.client.ui.UiConfig;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ParticleEmitterTest {
    private static final Vector3f ORIGIN=new Vector3f(), LOOK=new Vector3f(0,0,1);
    private static EmitterSettings settings(){return new EmitterSettings("probe","fire_main","fire_color","fire_alpha",EmitterSettings.Shader.CRAZY,EmitterSettings.Blend.PREMULTIPLIED,.4f).box(0);}
    @Test void emissionAndLifetime(){
        boolean automatic=UiConfig.graphicsAutomatic;int quality=UiConfig.graphicsQuality;
        UiConfig.graphicsAutomatic=true;UiConfig.graphicsQuality=10;
        try{
            var s=settings();s.rate=7;s.lifeMin=s.lifeMax=1;var e=new ParticleEmitter(s);e.frame.identity();
            for(int i=0;i<102;i++)e.update(.01f,ORIGIN,LOOK);
            assertEquals(6,e.particles.size());e.emitting=false;
            for(int i=0;i<102;i++)e.update(.01f,ORIGIN,LOOK);
            assertTrue(e.particles.isEmpty());
        }finally{UiConfig.graphicsAutomatic=automatic;UiConfig.graphicsQuality=quality;}
    }
    @Test void automaticThrottleUsesResolvedQuality(){
        boolean automatic=UiConfig.graphicsAutomatic;int quality=UiConfig.graphicsQuality;
        try{
            UiConfig.graphicsAutomatic=true;
            UiConfig.graphicsQuality=1;assertEquals(1/22f,FxSystem.throttle(),1e-6);
            UiConfig.graphicsQuality=5;assertEquals(10/22f,FxSystem.throttle(),1e-6);
            UiConfig.graphicsQuality=10;assertEquals(21/22f,FxSystem.throttle(),1e-6);
            UiConfig.graphicsAutomatic=false;
            UiConfig.graphicsQuality=5;assertEquals(10/22f,FxSystem.throttle(),1e-6);
            UiConfig.graphicsQuality=1;assertEquals(1/22f,FxSystem.throttle(),1e-6);
        }finally{UiConfig.graphicsAutomatic=automatic;UiConfig.graphicsQuality=quality;}
    }
    @Test void linearDragMatchesEmitterCpp(){
        var s=settings().life(1,1).size(1,1,1);s.drag=.5f;s.globalForce.set(0,2,0);
        var e=new ParticleEmitter(s);e.emitting=false;
        var p=new ParticleEmitter.Particle();p.life=p.lifeSpan=1;p.sx=p.sy=ParticleEmitter.STUD;p.velocity.set(ParticleEmitter.STUD,0,0);
        e.particles.add(p);
        for(int i=0;i<3;i++)e.update(.1f,ORIGIN,LOOK);
        assertEquals(.7f,p.life,1e-5f);
        assertEquals(.10269f,p.position.x,1e-4f);assertEquals(.030978f,p.position.y,1e-4f);assertEquals(0f,p.position.z,1e-5f);
        assertEquals(.308655f,p.velocity.x,1e-4f);assertEquals(.195111f,p.velocity.y,1e-4f);assertEquals(0f,p.velocity.z,1e-5f);
        assertEquals(.468f,p.sx,1e-4f);assertEquals(.468f,p.sy,1e-4f);
    }
    @Test void sharedRngMatchesAcrossReseed(){
        var s=EffectDefinitions.explosion().getFirst().settings();
        FxSystem.reseed();var a=new ParticleEmitter(s);a.emitting=false;a.emit(100);
        FxSystem.reseed();var b=new ParticleEmitter(s);b.emitting=false;b.emit(100);
        var other=new ParticleEmitter(s);other.emitting=false;other.emit(100);
        assertNotEquals(a.particles.getFirst().velocity,other.particles.getFirst().velocity);
        boolean positive=false,negative=false;
        for(int i=0;i<100;i++){var p=a.particles.get(i);var q=b.particles.get(i);assertEquals(p.position,q.position);assertEquals(p.velocity,q.velocity);assertEquals(p.cline,q.cline);positive|=p.spin>0;negative|=p.spin<0;assertTrue(p.row()>=0&&p.row()<=1);}
        assertTrue(positive&&negative);
    }
}
