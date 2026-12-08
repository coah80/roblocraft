package com.roblocraft.client.fx;

import java.util.List;
import static com.roblocraft.client.fx.EmitterSettings.Shader.*;
import static com.roblocraft.client.fx.EmitterSettings.Blend.*;

public final class EffectDefinitions {
    public record Burst(EmitterSettings settings,int count) {}
    private static final float PI=(float)Math.PI;
    private static float rad(float degrees){return degrees/57.3f;}
    public static float explosionLifetime(float studs){return studs>=1?3-1/studs:3;}
    public static List<Burst> explosion(){
        var core=new EmitterSettings("explosion.core","explosion01_core_main","explosion_color","explosion01_core_alpha",CRAZY,PREMULTIPLIED,.2f)
            .life(.5f,.7f).size(5,5,2).speed(20,20,PI).rotate(rad(400),rad(-400),rad(90),rad(-90));core.drag=4;core.box=1;
        var chunks=new EmitterSettings("explosion.chunks","explosion01_core_main","explosion_color","explosion01_core_alpha",CRAZY,PREMULTIPLIED,.15f)
            .life(1,1).size(1.3f,1.3f,-2).speed(60,80,PI).rotate(rad(100),rad(-100),0,0).z(.01f);chunks.drag=2;chunks.box=1;chunks.localForce.y=23;
        var shock=new EmitterSettings("explosion.shockwave","explosion01_shockwave_main","smoke_color","explosion01_core_alpha",ADD,ALPHA_ONE,0)
            .life(.5f,.7f).size(0,0,200).rotate(rad(100),rad(-100),0,0);shock.box=0;shock.colorStripBaseline=0;
        var smoke=new EmitterSettings("explosion.smoke","explosion01_core_main","explosion01_smoke_color_new","explosion01_smoke_alpha",EmitterSettings.Shader.MODULATE,ALPHA,0)
            .life(1,2).size(6,6,1).speed(5,20,PI).rotate(rad(200),rad(-200),rad(-30),rad(30)).z(.02f);smoke.drag=2;smoke.localForce.y=10;smoke.box=0;smoke.colorStripBaseline=0;
        var flash=new EmitterSettings("explosion.flash","explosion01_implosion_main","explosion01_implosion_color","explosion01_core_alpha",ADD,ADDITIVE,0)
            .life(.1f,.3f).size(20,20,14).speed(20,20,0).rotate(rad(300),rad(-300),0,0).z(-.02f);flash.box=0;flash.colorStripBaseline=0;
        return List.of(new Burst(core,100),new Burst(chunks,50),new Burst(shock,3),new Burst(smoke,60),new Burst(flash,2));
    }
    public static List<EmitterSettings> forceField(){
        var vortex=new EmitterSettings("forcefield.vortex","forcefield_vortex_main","forcefield_vortex_color","common_alpha",ADD,ALPHA_ONE,0)
            .size(2,.2f,1.6f).speed(2,2,rad(10)).rotate(rad(400),rad(400),rad(200),rad(200));
        vortex.rate=40;vortex.box=.5f;vortex.localForce.y=5;vortex.globalForce.y=-2;vortex.offset.y=-1.9f;vortex.locked=true;vortex.inheritMotion=1;
        var stars=new EmitterSettings("forcefield.stars","sparkle","forcefield_vortex_color","common_alpha",ADD,ALPHA_ONE,0)
            .life(1.3f,1.3f).size(.04f,.04f,.14f).speed(3,3,rad(30)).rotate(0,0,rad(-500),rad(500));
        stars.rate=12;stars.box=.8f;stars.localForce.y=2;stars.locked=true;
        var glow=new EmitterSettings("forcefield.glow","forcefield_glow_main","forcefield_glow_color","forcefield_glow_alpha",CRAZY,PREMULTIPLIED,.15f)
            .life(2,2).size(4.4f,4.4f,.5f).speed(0,0,rad(2)).rotate(0,0,rad(200),rad(200)).z(2.5f);
        glow.rate=15;glow.box=0;glow.offset.y=-.5f;glow.locked=true;glow.inheritMotion=1;glow.brightenOnThrottle=1;
        return List.of(vortex,stars,glow);
    }
    public static List<EmitterSettings> fire(float rawSize,float rawHeat,int color,int secondaryColor){
        float size=Math.clamp(rawSize,2,30)/3.5f,heat=Math.clamp(rawHeat,-25,25);
        var fire=new EmitterSettings("fire.main","fire_main","fire_color","fire_alpha",CRAZY,PREMULTIPLIED,.4f)
            .life(1,2).size(1.1f*size,1.1f*size,-.8f*size).speed(.4f*(.2f*size*size+.2f*heat),.4f*(.2f*size*size+.2f*heat),rad(10))
            .rotate(rad(-90),rad(90),rad(100),rad(100)).color(color,4,4);
        fire.rate=65;fire.box=size/8;fire.drag=.4f;fire.localForce.y=.5f*(size*size/4+.7f*heat);
        var sparks=new EmitterSettings("fire.sparks","fire_sparks_main","fire_sparks_color","common_alpha",ADD,ADDITIVE,0)
            .life(1,2).size(.2f*size,.2f*size,-.1f*size).speed(.4f*(.1f*size*size+.2f*heat),.4f*(.1f*size*size+.2f*heat),rad(10))
            .rotate(rad(-90),rad(90),rad(100),rad(100)).color(secondaryColor,1,1);
        sparks.rate=65;sparks.box=size/4;sparks.drag=.4f;sparks.localForce.set(fire.localForce);sparks.offset.y=3*(.3f*size+.05f*heat);sparks.brightenOnThrottle=1;
        return List.of(fire,sparks);
    }
    public static List<EmitterSettings> smoke(float size,float rise,float opacity,int color){
        size=Math.clamp(size,.1f,100);rise=Math.clamp(rise,-25,25);opacity=Math.clamp(opacity,0,1);
        var smoke=new EmitterSettings("smoke.main","smoke_main","smoke_color","common_alpha",EmitterSettings.Shader.MODULATE,ALPHA,0)
            .life(5,5).size(size,size,2).speed(.9f*rise,rise,rad(30)).rotate(rad(-90),rad(90),rad(-20),rad(20)).color(color,1,opacity);
        smoke.rate=7;smoke.box=1;smoke.drag=.1f;smoke.globalForce.z=.4f;return List.of(smoke);
    }
    public static List<EmitterSettings> sparkles(int color){
        var main=new EmitterSettings("sparkles.main","sparkles_main","sparkles_color","common_alpha",CRAZY_SPARKLES,PREMULTIPLIED,.6f)
            .life(1.3f,1.3f).size(.37f,.37f,.5f).speed(5,5,rad(100)).rotate(rad(-90),rad(90),rad(40),rad(100)).color(color,1,.9f);
        main.rate=30;main.box=.2f;main.drag=.2f;main.localForce.y=1;
        var secondary=new EmitterSettings("sparkles.secondary","sparkles_main","sparkles_color","common_alpha",CRAZY_SPARKLES,PREMULTIPLIED,.6f)
            .life(1.7f,1.7f).size(.1f,.1f,.2f).speed(8,8,rad(150)).rotate(rad(-90),rad(90),rad(-500),rad(500)).color(color,1,.9f);
        secondary.rate=5;secondary.box=.2f;secondary.drag=2;secondary.offset.y=4;return List.of(main,secondary);
    }
}
