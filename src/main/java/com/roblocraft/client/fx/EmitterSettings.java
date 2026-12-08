package com.roblocraft.client.fx;

import org.joml.Vector3f;

public final class EmitterSettings {
    public enum Shader { ADD, MODULATE, CRAZY, CRAZY_SPARKLES }
    public enum Blend { ADDITIVE, ALPHA, ALPHA_ONE, PREMULTIPLIED, MODULATE }
    public record Appearance(String main, String color, String alpha, Shader shader, Blend blend,
                             float ratio, float r, float g, float b, float a, float z) {}
    public final String name;
    public float rate, lifeMin=1, lifeMax=1;
    public float sizeXMin=1, sizeXMax=1, sizeYMin=1, sizeYMax=1, sx=1, sy=1;
    public float growthX, growthY, growth;
    public float speedMin, speedMax, spreadTheta, spreadPhi, spread;
    public float dirTheta=(float)(Math.PI/2), dirPhi=(float)(Math.PI/2);
    public float rotationMin, rotationMax, spinMin, spinMax, drag;
    public float inheritMotion, velocityInheritance, brightenOnThrottle;
    public float zOffset, blendRatio, colorStripBaseline=-1;
    public boolean locked;
    public final Vector3f boxMin=new Vector3f(-.5f,-.5f,-.5f), boxMax=new Vector3f(.5f,.5f,.5f);
    public float box=.5f;
    public Vector3f birthExtents;
    public Vector3f localForce=new Vector3f(), globalForce=new Vector3f(), offset=new Vector3f();
    public Appearance appearance;
    public EmitterSettings(String name, String main, String color, String alpha, Shader shader, Blend blend, float ratio) {
        this.name=name;blendRatio=ratio;
        appearance=new Appearance(main,color,alpha,shader,blend,ratio,1,1,1,1,0);
    }
    public EmitterSettings life(float min,float max){
        if(min>max){float t=min;min=max;max=t;}
        lifeMin=Math.clamp(min,0,20);lifeMax=Math.clamp(max,0,20);return this;
    }
    public EmitterSettings size(float x,float y,float grow){
        sx=sizeXMin=sizeXMax=x;sy=sizeYMin=sizeYMax=y;growth=growthX=growthY=grow;return this;
    }
    public EmitterSettings speed(float min,float max,float cone){speedMin=min;speedMax=max;spread=spreadTheta=spreadPhi=cone;return this;}
    public EmitterSettings rotate(float min,float max,float spin0,float spin1){rotationMin=min;rotationMax=max;spinMin=spin0;spinMax=spin1;return this;}
    public EmitterSettings color(int rgb,float multiplier,float alpha){var a=appearance;appearance=new Appearance(a.main,a.color,a.alpha,a.shader,a.blend,a.ratio,(rgb>>16&255)/255f*multiplier,(rgb>>8&255)/255f*multiplier,(rgb&255)/255f*multiplier,alpha,a.z);return this;}
    public EmitterSettings z(float z){zOffset=z;var a=appearance;appearance=new Appearance(a.main,a.color,a.alpha,a.shader,a.blend,a.ratio,a.r,a.g,a.b,a.a,z);return this;}
    public EmitterSettings box(float half){box=half;boxMin.set(-half,-half,-half);boxMax.set(half,half,half);return this;}
}
