package com.roblocraft.client.fx;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EffectDefinitionsTest {
    @Test void propertyTranslations(){
        var fire=EffectDefinitions.fire(5,9,0xec8b46,0x8b5037);var p=fire.getFirst();var sparks=fire.getLast();
        assertEquals(65,p.rate);assertEquals(1.5714286,p.sx,1e-6);assertEquals(3.405102,p.localForce.y,1e-6);assertEquals(.8832653,p.speedMin,1e-6);assertEquals(2.635714,sparks.offset.y,1e-6);
        assertEquals(.8016327,sparks.speedMin,1e-6);assertEquals(-.14285714,sparks.growth,1e-6);
        var big=EffectDefinitions.fire(300,250,0xffffff,0xffffff).getFirst();assertEquals(9.428571,big.sx,1e-5);assertEquals(17.933673,big.localForce.y,1e-5);
        var smoke=EffectDefinitions.smoke(1,1,.5f,0xffffff).getFirst();assertEquals(7,smoke.rate);assertEquals(5,smoke.lifeMin);assertEquals(2,smoke.growth);assertEquals(.5,smoke.appearance.a());assertEquals(.4,smoke.globalForce.z,1e-6);
        assertEquals(-25,EffectDefinitions.smoke(-10,-100,2,0xffffff).getFirst().speedMax);assertEquals(.1,EffectDefinitions.smoke(-10,-100,2,0xffffff).getFirst().sx,1e-6);
        var sparkle=EffectDefinitions.sparkles(0x9019ff);assertEquals(.37,sparkle.getFirst().sx,1e-6);assertEquals(5,sparkle.getFirst().speedMin);assertEquals(.2,sparkle.getFirst().drag,1e-6);assertEquals(4,sparkle.getLast().offset.y);
    }
    @Test void blockFireAgesShrinkEmission() {
        var fresh=FirecraftFx.blockFire(0);var dying=FirecraftFx.blockFire(15);
        for(int i=0;i<2;i++) {
            assertTrue(dying.get(i).sx<fresh.get(i).sx);
            assertEquals(65,fresh.get(i).rate);
            assertEquals(45.5,dying.get(i).rate,1e-5);
            assertEquals(fresh.get(i).sx,FirecraftFx.blockFire(-1).get(i).sx);
            assertEquals(dying.get(i).sx,FirecraftFx.blockFire(16).get(i).sx);
        }
        assertEquals(1.2571429,fresh.getFirst().sx,1e-6);
        assertEquals(.9428571,dying.getFirst().sx,1e-6);
    }
    @Test void signalSmokeRisesHigherAndWider() {
        var normal=new ParticleEmitter(FirecraftFx.campfire(false).getLast());
        var signal=new ParticleEmitter(FirecraftFx.campfire(true).getLast());
        normal.emitting=false;signal.emitting=false;FxSystem.reseed();normal.emit(1);FxSystem.reseed();signal.emit(1);
        var origin=new org.joml.Vector3f();var look=new org.joml.Vector3f(0,0,1);
        for(int i=0;i<240;i++){normal.update(1/120f,origin,look);signal.update(1/120f,origin,look);}
        var n=normal.particles.getFirst();var s=signal.particles.getFirst();
        assertTrue(s.position.y>n.position.y+2);
        assertTrue(s.sx>n.sx);
    }
    @Test void explosionComposition(){
        var bursts=EffectDefinitions.explosion();assertEquals(215,bursts.stream().mapToInt(EffectDefinitions.Burst::count).sum());
        var core=bursts.get(0).settings();var shock=bursts.get(2).settings();var smoke=bursts.get(3).settings();var flash=bursts.get(4).settings();
        assertEquals(EmitterSettings.Blend.PREMULTIPLIED,core.appearance.blend());assertEquals(.2,core.appearance.ratio(),1e-6);
        assertEquals(EmitterSettings.Blend.ALPHA_ONE,shock.appearance.blend());assertEquals(200,shock.growth);assertEquals(0,shock.sx);
        assertEquals(EmitterSettings.Blend.ALPHA,smoke.appearance.blend());assertEquals(EmitterSettings.Shader.MODULATE,smoke.appearance.shader());
        assertEquals(EmitterSettings.Blend.ADDITIVE,flash.appearance.blend());assertEquals(20,flash.sx);
        assertEquals(2.75,EffectDefinitions.explosionLifetime(4));assertEquals(2.9166667,EffectDefinitions.explosionLifetime(12),1e-6);assertEquals(3,EffectDefinitions.explosionLifetime(0));
    }
}
