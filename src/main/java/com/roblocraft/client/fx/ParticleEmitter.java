package com.roblocraft.client.fx;

import org.joml.*;
import java.lang.Math;
import java.util.List;

public final class ParticleEmitter {
    public static final float STUD=.36f;
    public static final int MAX_PER_EMITTER=60000;
    private static final float TWO_PI=2f*3.1415926f;
    public static final class Particle {
        public final long born=System.nanoTime();
        public final Vector3f position=new Vector3f(), velocity=new Vector3f();
        public float life, lifeSpan, sx, sy, rotation, spin, zpos;
        public int cline;
        public float age(){return Math.clamp(1-life/lifeSpan,0,1);}
        public float angle(){return rotation+spin*life;}
        public float row(){return cline/32767f;}
    }
    public final EmitterSettings settings;
    public final List<Particle> particles=new java.util.ArrayList<>();
    public final Matrix4f frame=new Matrix4f();
    public final Vector3f linear=new Vector3f(), angular=new Vector3f();
    public boolean drawn=true;
    public float emissionRateMul=1;
    public float timeScale=1;
    private final Matrix4f previous=new Matrix4f();
    private final Matrix4f displacement=new Matrix4f(), inverse=new Matrix4f();
    private final Vector3f acceleration=new Vector3f(), extra=new Vector3f(), offset=new Vector3f();
    private float counter;
    public boolean emitting=true;
    public float duration=Float.POSITIVE_INFINITY;
    private float elapsed;
    public ParticleEmitter(EmitterSettings settings){this.settings=settings;}
    private static float range(float a,float b){return G3dRandom.SHARED.uniform(a,b);}
    public static short quantizeSize(float studs){return (short)((studs-127f)*256f+.5f);}
    public static short quantizeAngle(float radians){return (short)(radians*(32767f/TWO_PI)+.5f);}
    public static short quantizeLife(float fraction){return (short)(fraction*32767f+.5f);}
    public int emit(int count){
        if(particles.isEmpty())previous.set(frame);
        count=Math.min(count,MAX_PER_EMITTER-particles.size());
        if(count<=0)return 0;
        float hx,hy,hz;
        if(settings.birthExtents!=null){hx=settings.birthExtents.x;hy=settings.birthExtents.y;hz=settings.birthExtents.z;}
        else {hx=hy=hz=settings.box;settings.boxMin.set(-hx,-hy,-hz);settings.boxMax.set(hx,hy,hz);}
        int fixed=0;
        if(settings.colorStripBaseline>=0)fixed=(int)(32766.99f*settings.colorStripBaseline/NativeParticles.stripHeight(settings.appearance.color()));
        var spawn=settings.locked?previous:frame;
        float lifeMin=Math.clamp(Math.min(settings.lifeMin,settings.lifeMax),0,20), lifeMax=Math.clamp(Math.max(settings.lifeMin,settings.lifeMax),0,20);
        for(int i=0;i<count;i++){
            var p=new Particle();
            p.position.set(range(-hx,hx),range(-hy,hy),range(-hz,hz)).mul(STUD);
            spawn.transformPosition(p.position);
            float theta=settings.dirTheta+range(-settings.spreadTheta,settings.spreadTheta);
            float phi=settings.dirPhi+range(-settings.spreadPhi,settings.spreadPhi);
            float speed=range(settings.speedMin,settings.speedMax);
            p.velocity.set(speed*(float)(Math.sin(phi)*Math.cos(theta)),speed*(float)(Math.sin(phi)*Math.sin(theta)),speed*(float)Math.cos(phi)).mul(STUD);
            spawn.transformDirection(p.velocity);
            if(!settings.locked&&settings.velocityInheritance!=0){
                frame.getTranslation(offset);
                extra.set(p.position).sub(offset);
                angular.cross(extra,extra);
                extra.add(linear).mul(settings.velocityInheritance);
                p.velocity.add(extra);
            }
            p.life=p.lifeSpan=range(lifeMin,lifeMax);
            p.sx=range(settings.sizeXMin,settings.sizeXMax)*STUD;
            p.sy=range(settings.sizeYMin,settings.sizeYMax)*STUD;
            p.rotation=range(settings.rotationMin,settings.rotationMax);
            p.spin=range(settings.spinMin,settings.spinMax);
            p.cline=settings.colorStripBaseline<0?(int)range(0,32766.99f):fixed;
            particles.add(p);
        }
        return count;
    }
    public void update(float dt,Vector3f camera,Vector3f look){
        dt*=timeScale;
        elapsed+=dt;
        if(elapsed>=duration){particles.clear();emitting=false;previous.set(frame);return;}
        emissionRateMul=Math.clamp(FxSystem.throttle(),.1f,1f);
        if(emitting){
            int requested=(int)counter;
            counter-=emit(requested);
            float dist=frame.getTranslation(offset).distance(camera)/STUD;
            float distFactor=Math.clamp(1f-(dist-200f)/800f,0f,1f);
            counter+=dt*Math.clamp(settings.rate,0f,400f)*emissionRateMul*distFactor;
        }
        if(settings.locked){
            frame.transformDirection(settings.globalForce,acceleration);
            frame.transformDirection(settings.localForce,extra);
            acceleration.add(extra);
            displacement.set(frame).mul(inverse.set(previous).invert());
        }else{
            frame.transformDirection(settings.localForce,acceleration);
            acceleration.add(settings.globalForce);
        }
        acceleration.mul(STUD);
        for(int j=0;j<particles.size();){
            var p=particles.get(j);
            if(p.life<.001f||p.sx<0||p.sy<0){
                int last=particles.size()-1;
                particles.set(j,particles.get(last));
                particles.remove(last);
                continue;
            }
            p.life=Math.max(0,p.life-dt);
            if(settings.locked){displacement.transformPosition(p.position);displacement.transformDirection(p.velocity);}
            p.position.fma(dt,p.velocity).fma(.5f*dt*dt,acceleration);
            p.velocity.fma(dt,acceleration).mul(1f-settings.drag*dt);
            p.sx+=settings.growthX*STUD*dt;
            p.sy+=settings.growthY*STUD*dt;
            p.zpos=(p.position.x-camera.x)*look.x+(p.position.y-camera.y)*look.y+(p.position.z-camera.z)*look.z;
            j++;
        }
        previous.set(frame);
    }
}
