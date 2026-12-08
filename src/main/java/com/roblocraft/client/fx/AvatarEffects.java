package com.roblocraft.client.fx;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.*;
import com.roblocraft.client.avatar.*;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

/**
 * Lights and particle emitters that avatar accessories carry. Fire, Smoke and Sparkles reuse the ported engine emitters; ParticleEmitter is simulated here with its own
 * NumberSequence / ColorSequence curves, spread, drag, flipbooks and light emission; PointLight, SpotLight and SurfaceLight have no world lighting to feed, so each is a soft additive
 * glow at the light, plus the light level of the wearer (see {@link #lightLevel}).
 */
public final class AvatarEffects {
    private static final float STUD=ParticleEmitter.STUD;
    private static final Random RANDOM=new Random();
    private static final ResourceLocation DOT=ResourceLocation.fromNamespaceAndPath("roblocraft","fx/soft_dot");
    private static boolean dotReady;
    private static long lastFrame;

    private static final class Particle {final Vector3f position=new Vector3f(),velocity=new Vector3f();final long born=System.nanoTime();float age,life,rotation,spin,sizeScale=1,flipStart,depth;}
    private static final Comparator<Particle> FAR_FIRST=(a,b)->Float.compare(a.depth,b.depth);
    private static final class ParsedProps {
        final float timeScale,drag,inherit,rate,emission,zoffset,influence,brightness,fps0,maxSize;
        final boolean enabled,locked,additive,flipRandom;
        final float[] life,speed,spread,rotation,spin;
        final Vector3f accel,dir,u,v;
        final int shape,shapeInOut,layout,mode,grid,orientation;
        final boolean surface;
        final Curve size,transparency,squash;
        final ColorCurve colors;
        ParsedProps(JsonObject p){
            timeScale=number(p,"TimeScale",1);
            enabled=!p.has("Enabled")||p.get("Enabled").getAsBoolean();
            locked=p.has("LockedToPart")&&p.get("LockedToPart").getAsBoolean();
            life=range(p,"Lifetime",1,2);speed=range(p,"Speed",5,10);spread=pair(p,"SpreadAngle",0,0);rotation=range(p,"Rotation",0,0);spin=range(p,"RotSpeed",0,0);
            drag=number(p,"Drag",0);inherit=number(p,"VelocityInheritance",0);
            rate=Math.min(number(p,"Rate",20),10000);
            accel=vec(p,"Acceleration");
            dir=axis((int)number(p,"EmissionDirection",1));
            u=new Vector3f();v=new Vector3f();
            dir.cross(Math.abs(dir.y)>.9f?new Vector3f(1,0,0):new Vector3f(0,1,0),u).normalize();
            dir.cross(u,v).normalize();
            shape=(int)number(p,"Shape",0);surface=(int)number(p,"ShapeStyle",0)==1;shapeInOut=(int)number(p,"ShapeInOut",0);
            emission=number(p,"LightEmission",0);zoffset=number(p,"ZOffset",0);additive=emission>.3f;
            size=sequence(p,"Size",1);transparency=sequence(p,"Transparency",0);colors=colorSequence(p,"Color");squash=sequence(p,"Squash",0);
            float ms=0;for(float sv:size.values())if(sv>ms)ms=sv;
            float mq=1;for(float qv:squash.values()){float c=Math.clamp(qv,-.99f,100);float f=c>=0?1+c:1-c;if(f>mq)mq=f;}
            maxSize=ms*STUD*1.5f*mq+Math.abs(zoffset)*STUD;
            layout=(int)number(p,"FlipbookLayout",0);mode=(int)number(p,"FlipbookMode",0);grid=layout==1?2:layout==2?4:layout==3?8:1;
            fps0=range(p,"FlipbookFramerate",1,1)[0];
            influence=number(p,"LightInfluence",1);
            flipRandom=grid>1&&p.has("FlipbookStartRandom")&&p.get("FlipbookStartRandom").getAsBoolean();
            brightness=(float)Math.sqrt(Math.max(0,number(p,"Brightness",1)));
            orientation=(int)number(p,"Orientation",0);
        }
    }
    private static final class Modern {
        JsonObject props,cachedProps;ParsedProps parsed;ResourceLocation texture;final int part;final Matrix4f local;final List<Particle> particles=new ArrayList<>();final Matrix4f frame=new Matrix4f();float carry;int burst;boolean script;Vector3f extents=new Vector3f();
        float minX,minY,minZ,maxX,maxY,maxZ;
        boolean wasVisible=true;
        float pendingDt;
        Modern(AvatarDefinition.Effect e){props=e.props();texture=e.texture();part=e.part();local=e.local();}
        ParsedProps parsed(){if(cachedProps!=props||parsed==null){cachedProps=props;parsed=new ParsedProps(props);}return parsed;}
    }
    /** A Beam or Trail on an accessory: a textured ribbon between the accessory's two attachments (CFrames in handle studs), drawn with the trail shader family (texture times color, brightness, premultiplied alpha). */
    private static final class Ribbon {
        record Sample(Vector3f a,Vector3f b,float time) {}
        final JsonObject props;final ResourceLocation texture;final int part;final Matrix4f local;final boolean beam;
        final Matrix4f matrix=new Matrix4f();final List<Sample> samples=new ArrayList<>();final float[] a0,a1;float blocksPerStud=1;
        Sample head;
        Ribbon(AvatarDefinition.Effect e){props=e.props();texture=e.texture();part=e.part();local=e.local();beam=e.kind().equals("Beam");a0=array(props,"A0");a1=array(props,"A1");}
    }
    private record Glow(int part,Matrix4f local,float r,float g,float b,float size,float alpha) {}
    private static final class Holder {final Object key;final List<Modern> modern=new ArrayList<>();final List<Ribbon> ribbons=new ArrayList<>();final List<Glow> glows=new ArrayList<>();final List<ParticleEmitter> engine=new ArrayList<>();final List<Integer> engineParts=new ArrayList<>();final List<Matrix4f> engineLocals=new ArrayList<>();Holder(Object key){this.key=key;}}
    private static final Map<UUID,Holder> HOLDERS=new HashMap<>();

    /** Block light level the wearer's lights add to their own lighting (0 when none). */
    public static int lightLevel(AvatarDefinition definition){
        int level=0;
        for(var e:definition.effects())if(e.kind().endsWith("Light"))level=Math.max(level,Math.min(15,(int)(number(e.props(),"Brightness",1)*Math.min(number(e.props(),"Range",8),16)/1.2)));
        return level;
    }
    public static int light(AvatarDefinition definition,int light){
        int level=lightLevel(definition);if(level==0)return light;
        return LightTexture.pack(Math.max(LightTexture.block(light),level),LightTexture.sky(light));
    }

    private static net.minecraft.world.entity.player.Player firstPlayer(net.minecraft.client.multiplayer.ClientLevel level){return level.players().isEmpty()?null:level.players().getFirst();}
    public static void clear(){for(var h:HOLDERS.values())FxSystem.stop(h.engine);HOLDERS.clear();}

    public static void render(WorldRenderContext c){
        var level=c.world();if(level==null)return;
        float partial=c.tickCounter().getGameTimeDeltaPartialTick(false);
        var visible=new HashSet<UUID>();
        for(var p:level.players()){
            if(!(p instanceof AbstractClientPlayer player)||!player.isAlive()||player.isInvisible()||!com.roblocraft.RobloxServer.visual(player))continue;
            if(player==Minecraft.getInstance().player&&com.roblocraft.client.camera.RobloxCamera.INSTANCE.firstPerson())continue;
            if(player.distanceToSqr(c.camera().getPosition())>96*96)continue;
            var definition=AvatarClient.definition(player);if(definition.effects().isEmpty())continue;
            visible.add(player.getUUID());
            var holder=HOLDERS.get(player.getUUID());
            if(holder==null||holder.key!=definition.effects()){if(holder!=null)FxSystem.stop(holder.engine);holder=build(definition);HOLDERS.put(player.getUUID(),holder);}
            Matrix4f[] pose=definition.isR15()?AvatarClient.poses15(player,partial):AvatarClient.poses(player,partial);
            var base=new Matrix4f().translation((float)player.getX(),(float)player.getY(),(float)player.getZ());
            var interpolated=player.getPosition(partial);base.translation((float)interpolated.x,(float)interpolated.y,(float)interpolated.z).scale(STUD).mul(VanillaAvatarPose.root(player,partial));
            for(int i=0;i<holder.engine.size();i++){
                var e=holder.engine.get(i);e.frame.set(world(base,pose,holder.engineParts.get(i),holder.engineLocals.get(i))).translate(new Vector3f(e.settings.offset).mul(STUD));FxSystem.inherit(e,player);
            }
            long now=System.nanoTime();float dt=lastFrame==0?0:Math.min(.066f,(now-lastFrame)*1e-9f);if(player==firstPlayer(level))lastFrame=now;
            for(var m:holder.modern){m.frame.set(world(base,pose,m.part,m.local));update(m,dt,player);}
            for(var r:holder.ribbons)if(r.part>=0&&r.part<pose.length&&pose[r.part]!=null){r.matrix.set(base).mul(pose[r.part]).mul(r.local);follow(r,now*1e-9f);}
            scene=sceneLight(level,player,partial);
            draw(c,holder,base,pose);
        }
        for(var it=HOLDERS.entrySet().iterator();it.hasNext();){var e=it.next();if(!visible.contains(e.getKey())){FxSystem.stop(e.getValue().engine);it.remove();}}
    }
    /** The 2016 scene light on the wearer (white albedo, upward normal, no highlight), or null where rbx_part is not the avatar's lighting (previews, no shader). Particles and ribbons with LightInfluence blend toward it. */
    private static float[] scene;
    private static float[] sceneLight(net.minecraft.client.multiplayer.ClientLevel level,AbstractClientPlayer player,float partial){
        var mode=com.roblocraft.client.lighting.RbxRender.refresh();
        var native_=mode==com.roblocraft.client.lighting.RbxRender.Mode.NATIVE;
        if(mode!=com.roblocraft.client.lighting.RbxRender.Mode.INLINE&&mode!=com.roblocraft.client.lighting.RbxRender.Mode.DEFERRED&&!native_)return null;
        var at=player.getPosition(partial).add(0,player.getBbHeight()*.5,0);
        if(native_){
            int light=net.minecraft.client.renderer.LevelRenderer.getLightColor(level,net.minecraft.core.BlockPos.containing(at));
            var lit=new Vector3f();com.roblocraft.client.lighting.RbxLighting.lightmap(net.minecraft.client.renderer.LightTexture.block(light),net.minecraft.client.renderer.LightTexture.sky(light),lit);
            return new float[]{lit.x,lit.y,lit.z};
        }
        int packed=com.roblocraft.client.lighting.RbxRender.shade(net.minecraft.client.renderer.LevelRenderer.getLightColor(level,net.minecraft.core.BlockPos.containing(at)),level,at.x,at.y,at.z);
        var out=new Vector3f();
        com.roblocraft.client.lighting.RbxLighting.reference(new Vector3f(0,1,0),new Vector3f(),new Vector3f(0,0,1),packed,1,1,1,0,1,out);
        return new float[]{out.x,out.y,out.z};
    }
    /** Roblox LightInfluence: the colour is lerped between its own value and its value under the scene light. */
    private static float[] influenced(float[] color,float influence){
        if(scene==null||influence<=0)return color;
        float i=Math.min(influence,1);return new float[]{color[0]*(1-i+scene[0]*i),color[1]*(1-i+scene[1]*i),color[2]*(1-i+scene[2]*i)};
    }
    /** Rotation and translation (blocks) of an effect frame: world, root, rig part, then the effect's own frame without its scale. */
    private static Matrix4f world(Matrix4f base,Matrix4f[] pose,int part,Matrix4f local){
        var m=new Matrix4f(base);if(part>=0&&part<pose.length&&pose[part]!=null)m.mul(pose[part]);
        var q=local.getNormalizedRotation(new Quaternionf());var t=local.getTranslation(new Vector3f());
        return m.translate(t).rotate(q).scale(1/STUD);
    }

    private static Holder build(AvatarDefinition definition){
        var holder=new Holder(definition.effects());
        for(var e:definition.effects()){
            var p=e.props();
            switch(e.kind()){
                case "ParticleEmitter"->holder.modern.add(new Modern(e));
                case "Beam","Trail"->{if(array(p,"A0")!=null&&array(p,"A1")!=null)holder.ribbons.add(new Ribbon(e));}
                case "PointLight","SpotLight","SurfaceLight"->{
                    float[] color=color(p,"Color",new float[]{1,1,1});float brightness=number(p,"Brightness",1),range=number(p,"Range",8);
                    holder.glows.add(new Glow(e.part(),e.local(),color[0],color[1],color[2],Math.clamp(.5f+range*.08f,.6f,2.4f)*Math.min(1.6f,.7f+brightness*.3f),Math.clamp(.25f+brightness*.12f,.2f,.7f)));
                }
                case "Fire"->{
                    float size=number(p,"size_xml",number(p,"Size",5)),heat=number(p,"heat_xml",number(p,"Heat",9));
                    attach(holder,e,EffectDefinitions.fire(size,heat,rgb(color(p,"Color",new float[]{1,.4f,0})),rgb(color(p,"SecondaryColor",new float[]{.8f,0,0}))));
                }
                case "Smoke"->attach(holder,e,EffectDefinitions.smoke(number(p,"size_xml",number(p,"Size",1)),number(p,"riseVelocity_xml",number(p,"RiseVelocity",1)),number(p,"opacity_xml",number(p,"Opacity",.5f)),rgb(color(p,"Color",new float[]{1,1,1}))));
                case "Sparkles"->attach(holder,e,EffectDefinitions.sparkles(rgb(color(p,"SparkleColor",new float[]{.56f,.1f,1}))));
                default->{}
            }
        }
        return holder;
    }
    private static void attach(Holder holder,AvatarDefinition.Effect e,List<EmitterSettings> settings){
        for(var emitter:FxSystem.attach(settings,new Matrix4f())){holder.engine.add(emitter);holder.engineParts.add(e.part());holder.engineLocals.add(e.local());}
    }

    // ---- ParticleEmitter simulation ----
    private static Vector3f axis(int face){return switch(face){case 0->new Vector3f(1,0,0);case 1->new Vector3f(0,1,0);case 2->new Vector3f(0,0,1);case 3->new Vector3f(-1,0,0);case 4->new Vector3f(0,-1,0);default->new Vector3f(0,0,-1);};}
    private static void update(Modern m,float dt,AbstractClientPlayer player){
        update(m,dt,player.getDeltaMovement());
    }
    private static final Vector3f UPD_D=new Vector3f(),UPD_LOCAL=new Vector3f();
    private static void update(Modern m,float dt,net.minecraft.world.phys.Vec3 motion){
        ParsedProps cfg=m.parsed();
        if(!cfg.enabled&&m.burst==0&&m.particles.isEmpty())return;
        if(m.script&&!m.wasVisible&&m.burst==0&&!m.particles.isEmpty()){
            m.pendingDt+=dt;
            if(m.pendingDt<.05f)return;
            dt=m.pendingDt;
            m.pendingDt=0;
        }else if(m.pendingDt>0){
            dt+=m.pendingDt;
            m.pendingDt=0;
        }
        dt*=cfg.timeScale;
        if(cfg.enabled||m.burst>0){
            if(cfg.enabled)m.carry+=dt*cfg.rate*(m.script?1:Math.clamp(FxSystem.throttle(),.1f,1));
            int count=(int)m.carry;m.carry-=count;count=Math.min(count+m.burst,m.script?10000:40);m.burst=0;
            float inheritScale=m.script?cfg.inherit:20*cfg.inherit;
            for(int i=0;i<count;i++){
                var particle=new Particle();
                float ax=(float)Math.toRadians(cfg.spread[0])*(RANDOM.nextFloat()*2-1),ay=(float)Math.toRadians(cfg.spread[1])*(RANDOM.nextFloat()*2-1);
                UPD_D.set(cfg.dir).fma((float)Math.tan(Math.clamp(ax,-1.5f,1.5f)),cfg.u).fma((float)Math.tan(Math.clamp(ay,-1.5f,1.5f)),cfg.v).normalize();
                float s=cfg.speed[0]+RANDOM.nextFloat()*(cfg.speed[1]-cfg.speed[0]);
                UPD_LOCAL.set(RANDOM.nextFloat()-.5f,RANDOM.nextFloat()-.5f,RANDOM.nextFloat()-.5f).mul(.4f);
                if(m.script){
                    UPD_LOCAL.set(RANDOM.nextFloat()*2-1,RANDOM.nextFloat()*2-1,RANDOM.nextFloat()*2-1);
                    if(cfg.shape==1){UPD_LOCAL.normalize().mul(cfg.surface?1:(float)Math.cbrt(RANDOM.nextFloat()));}
                    else if(cfg.shape==2||cfg.shape==3){float theta=RANDOM.nextFloat()*(float)(2*Math.PI),radius=cfg.surface?1:(float)Math.sqrt(RANDOM.nextFloat());UPD_LOCAL.x=(float)Math.cos(theta)*radius;UPD_LOCAL.z=(float)Math.sin(theta)*radius;if(cfg.shape==3)UPD_LOCAL.y=0;}
                    else if(cfg.surface){int face=RANDOM.nextInt(3);UPD_LOCAL.setComponent(face,RANDOM.nextBoolean()?1:-1);}
                    UPD_LOCAL.mul(m.extents);
                    if(cfg.shape!=0&&UPD_LOCAL.lengthSquared()>1e-9){UPD_D.set(UPD_LOCAL).normalize();if(cfg.shapeInOut==1||cfg.shapeInOut==2&&RANDOM.nextBoolean())UPD_D.negate();}
                }
                if(cfg.locked)particle.position.set(UPD_LOCAL).mul(STUD);else m.frame.transformPosition(UPD_LOCAL.mul(STUD),particle.position);
                if(cfg.locked)particle.velocity.set(UPD_D).mul(s*STUD);else m.frame.transformDirection(UPD_D,particle.velocity).mul(s*STUD);
                if(!cfg.locked&&inheritScale!=0)particle.velocity.add((float)motion.x*inheritScale,(float)motion.y*inheritScale,(float)motion.z*inheritScale);
                particle.life=cfg.life[0]+RANDOM.nextFloat()*(cfg.life[1]-cfg.life[0]);particle.rotation=(float)Math.toRadians(cfg.rotation[0]+RANDOM.nextFloat()*(cfg.rotation[1]-cfg.rotation[0]));particle.spin=(float)Math.toRadians(cfg.spin[0]+RANDOM.nextFloat()*(cfg.spin[1]-cfg.spin[0]));
                particle.flipStart=RANDOM.nextFloat();
                if(m.particles.size()<(m.script?10000:1500))m.particles.add(particle);
            }
        }
        if(m.particles.isEmpty())return;
        float damping=cfg.drag==0?1f:(m.script?(float)Math.pow(2,-cfg.drag*dt):Math.max(0,1-cfg.drag*dt));
        float ax=cfg.accel.x*STUD*dt,ay=cfg.accel.y*STUD*dt,az=cfg.accel.z*STUD*dt;
        boolean accelOn=ax!=0||ay!=0||az!=0,dampOn=damping!=1f;
        float minX=Float.MAX_VALUE,minY=Float.MAX_VALUE,minZ=Float.MAX_VALUE,maxX=-Float.MAX_VALUE,maxY=-Float.MAX_VALUE,maxZ=-Float.MAX_VALUE;
        for(int i=m.particles.size()-1;i>=0;i--){
            var q=m.particles.get(i);q.age+=dt;
            if(q.age>=q.life){
                int last=m.particles.size()-1;
                if(i!=last)m.particles.set(i,m.particles.get(last));
                m.particles.remove(last);
                continue;
            }
            if(accelOn)q.velocity.add(ax,ay,az);
            if(dampOn)q.velocity.mul(damping);
            q.position.fma(dt,q.velocity);q.rotation+=q.spin*dt;
            float px=q.position.x,py=q.position.y,pz=q.position.z;
            if(px<minX)minX=px;if(px>maxX)maxX=px;
            if(py<minY)minY=py;if(py>maxY)maxY=py;
            if(pz<minZ)minZ=pz;if(pz>maxZ)maxZ=pz;
        }
        m.minX=minX;m.minY=minY;m.minZ=minZ;m.maxX=maxX;m.maxY=maxY;m.maxZ=maxZ;
    }

    public static final class ScriptParticles {
        final Holder holder=new Holder(this);
        final String kind;
        JsonObject previous;
        int cleared;
        public ScriptParticles(String kind){this.kind=kind;}
        public void update(JsonObject props,ResourceLocation texture,Matrix4f frame,Vector3f size,net.minecraft.world.phys.Vec3 velocity,int burst,int clear,float dt){
            if(kind.equals("ParticleEmitter")){
                if(holder.modern.isEmpty()){var m=new Modern(new AvatarDefinition.Effect(-1,new Matrix4f(),kind,props,texture));m.script=true;holder.modern.add(m);}
                var m=holder.modern.getFirst();m.props=props;m.texture=texture;m.frame.set(frame);m.extents.set(size).mul(.5f);if(clear!=cleared){m.particles.clear();cleared=clear;}m.burst+=burst;
                AvatarEffects.update(m,dt,velocity);
            }else{
                boolean enabled=!props.has("Enabled")||props.get("Enabled").getAsBoolean();
                if(previous==null||!previous.equals(props)||enabled&&holder.engine.stream().anyMatch(e->!FxSystem.emitters().contains(e))){FxSystem.stop(holder.engine);holder.engine.clear();List<EmitterSettings> settings=switch(kind){case "Fire"->EffectDefinitions.fire(number(props,"Size",5),number(props,"Heat",9),rgb(color(props,"Color",new float[]{1,.4f,0})),rgb(color(props,"SecondaryColor",new float[]{1,0,0})));case "Smoke"->EffectDefinitions.smoke(number(props,"Size",1),number(props,"RiseVelocity",1),number(props,"Opacity",.5f),rgb(color(props,"Color",new float[]{1,1,1})));default->EffectDefinitions.sparkles(rgb(color(props,"SparkleColor",new float[]{.56f,.1f,1})));};holder.engine.addAll(FxSystem.attach(settings,frame));previous=props.deepCopy();}
                for(var emitter:holder.engine){emitter.frame.set(frame).translate(new Vector3f(emitter.settings.offset).mul(STUD));emitter.emitting=!props.has("Enabled")||props.get("Enabled").getAsBoolean();emitter.timeScale=number(props,"TimeScale",1);}
            }
        }
        private static final Matrix4f IDENTITY_MAT=new Matrix4f();
        private static final Matrix4f[] EMPTY_POSE=new Matrix4f[0];
        public boolean empty(){for(var m:holder.modern)if(!m.particles.isEmpty())return false;return holder.glows.isEmpty()&&holder.ribbons.isEmpty();}
        public void draw(WorldRenderContext c){AvatarEffects.draw(c,holder,IDENTITY_MAT,EMPTY_POSE);}
        public int count(){int n=0;for(var m:holder.modern)n+=m.particles.size();for(var e:holder.engine)n+=e.particles.size();return n;}
        public void drop(int count){for(var m:holder.modern){int n=Math.min(count,m.particles.size());m.particles.subList(0,n).clear();count-=n;}for(var e:holder.engine){int n=Math.min(count,e.particles.size());e.particles.subList(0,n).clear();count-=n;}}
        public int birthTimes(long[] times,int at){for(var m:holder.modern)for(var p:m.particles)times[at++]=p.born;for(var e:holder.engine)for(var p:e.particles)times[at++]=p.born;return at;}
        public void dropBorn(long cutoff){
            for(var m:holder.modern){
                var list=m.particles;
                for(int i=list.size()-1;i>=0;i--)if(list.get(i).born<=cutoff){int last=list.size()-1;if(i!=last)list.set(i,list.get(last));list.remove(last);}
            }
            for(var e:holder.engine)e.particles.removeIf(p->p.born<=cutoff);
        }
        public void stop(){FxSystem.stop(holder.engine);for(var e:holder.engine)e.particles.clear();holder.modern.clear();holder.engine.clear();}
    }

    // ---- drawing ----
    private static void ensureDot(){
        if(dotReady)return;dotReady=true;
        var image=new NativeImage(64,64,false);
        for(int y=0;y<64;y++)for(int x=0;x<64;x++){float dx=(x+.5f)/32-1,dy=(y+.5f)/32-1,r=(float)Math.sqrt(dx*dx+dy*dy);float a=Math.clamp(1-r,0,1);a=a*a*(3-2*a);int v=(int)(a*255);image.setPixelRGBA(x,y,v<<24|v<<16|v<<8|v);}
        Minecraft.getInstance().getTextureManager().register(DOT,new DynamicTexture(image));
    }
    private static RenderType type(ResourceLocation texture,boolean additive){return AvatarRenderType.particle(texture,additive);}
    private static final Matrix4f DRAW_CLIP=new Matrix4f();
    private static final Vector3f DRAW_CAM=new Vector3f(),DRAW_RIGHT=new Vector3f(),DRAW_POS=new Vector3f(),DRAW_PR=new Vector3f(),DRAW_PU=new Vector3f(),DRAW_SWAP=new Vector3f(),DRAW_CENTER=new Vector3f();
    private static final ArrayList<Particle> VISIBLE_PARTICLES=new ArrayList<>();
    private static final float[] COLOR_SCRATCH=new float[3];
    private static boolean drawPrepared;
    private static float drawEdgeX,drawEdgeY,drawSeconds;
    private static Vector3f drawUp,drawViewDir;
    private static PoseStack.Pose drawPoseMatrix;
    private static net.minecraft.client.renderer.MultiBufferSource drawConsumers;
    public static void beginDraw(WorldRenderContext c){
        var consumers=c.consumers();
        if(consumers==null){drawPrepared=false;return;}
        ensureDot();
        var camera=c.camera();var camVec=camera.getPosition();DRAW_CAM.set((float)camVec.x,(float)camVec.y,(float)camVec.z);
        var left=camera.getLeftVector();drawUp=camera.getUpVector();drawViewDir=camera.getLookVector();
        DRAW_RIGHT.set(-left.x,-left.y,-left.z);drawPoseMatrix=c.matrixStack().last();
        drawConsumers=consumers;drawSeconds=System.nanoTime()*1e-9f;
        DRAW_CLIP.set(c.projectionMatrix()).mul(c.positionMatrix()).mul(drawPoseMatrix.pose());
        drawEdgeX=Math.abs(c.projectionMatrix().m00())+1;drawEdgeY=Math.abs(c.projectionMatrix().m11())+1;
        drawPrepared=true;
    }
    public static void endDraw(){drawPrepared=false;drawConsumers=null;drawPoseMatrix=null;}
    private static void draw(WorldRenderContext c,Holder holder,Matrix4f base,Matrix4f[] pose){
        if(holder.glows.isEmpty()&&holder.ribbons.isEmpty()&&holder.modern.isEmpty())return;
        if(!drawPrepared){
            ensureDot();
            var camera=c.camera();var camVec=camera.getPosition();DRAW_CAM.set((float)camVec.x,(float)camVec.y,(float)camVec.z);
            var left=camera.getLeftVector();drawUp=camera.getUpVector();drawViewDir=camera.getLookVector();
            DRAW_RIGHT.set(-left.x,-left.y,-left.z);drawPoseMatrix=c.matrixStack().last();
            drawConsumers=c.consumers();if(drawConsumers==null)return;
            drawSeconds=System.nanoTime()*1e-9f;
            DRAW_CLIP.set(c.projectionMatrix()).mul(c.positionMatrix()).mul(drawPoseMatrix.pose());
            drawEdgeX=Math.abs(c.projectionMatrix().m00())+1;drawEdgeY=Math.abs(c.projectionMatrix().m11())+1;
        }
        var up=drawUp;var viewDir=drawViewDir;var poseMatrix=drawPoseMatrix;var consumers=drawConsumers;
        float seconds=drawSeconds,edgeX=drawEdgeX,edgeY=drawEdgeY;
        for(var g:holder.glows){
            var center=world(base,pose,g.part(),g.local()).getTranslation(DRAW_CENTER);
            quad(consumers.getBuffer(type(DOT,true)),poseMatrix,center,DRAW_CAM,DRAW_RIGHT,up,g.size()*STUD,0,g.r()*g.alpha(),g.g()*g.alpha(),g.b()*g.alpha(),1,0,0,1,1,LightTexture.FULL_BRIGHT,0);
        }
        for(var rb:holder.ribbons)drawRibbon(rb,seconds,poseMatrix,DRAW_CAM,new Vector3f(viewDir.x,viewDir.y,viewDir.z),consumers);
        for(int mi=0,mn=holder.modern.size();mi<mn;mi++){
            var m=holder.modern.get(mi);
            int pCount=m.particles.size();
            if(pCount==0)continue;
            ParsedProps cfg=m.parsed();
            float cx0=(m.minX+m.maxX)*.5f,cy0=(m.minY+m.maxY)*.5f,cz0=(m.minZ+m.maxZ)*.5f;
            float rx0=(m.maxX-m.minX)*.5f,ry0=(m.maxY-m.minY)*.5f,rz0=(m.maxZ-m.minZ)*.5f;
            float rad=(float)Math.sqrt(rx0*rx0+ry0*ry0+rz0*rz0)+cfg.maxSize;
            DRAW_CENTER.set(cx0,cy0,cz0);
            if(cfg.locked)m.frame.transformPosition(DRAW_CENTER);
            float bex=DRAW_CENTER.x-DRAW_CAM.x,bey=DRAW_CENTER.y-DRAW_CAM.y,bez=DRAW_CENTER.z-DRAW_CAM.z;
            float bDepth=DRAW_CLIP.m03()*bex+DRAW_CLIP.m13()*bey+DRAW_CLIP.m23()*bez+DRAW_CLIP.m33();
            if(bDepth<-rad||Math.abs(DRAW_CLIP.m00()*bex+DRAW_CLIP.m10()*bey+DRAW_CLIP.m20()*bez+DRAW_CLIP.m30())>bDepth+rad*edgeX||Math.abs(DRAW_CLIP.m01()*bex+DRAW_CLIP.m11()*bey+DRAW_CLIP.m21()*bez+DRAW_CLIP.m31())>bDepth+rad*edgeY){m.wasVisible=false;continue;}
            m.wasVisible=true;
            VISIBLE_PARTICLES.clear();
            float maxSpan=cfg.maxSize;
            for(int i=0;i<pCount;i++){
                var q=m.particles.get(i);
                DRAW_POS.set(q.position);
                if(cfg.locked)m.frame.transformPosition(DRAW_POS);
                float ex=DRAW_POS.x-DRAW_CAM.x,ey=DRAW_POS.y-DRAW_CAM.y,ez=DRAW_POS.z-DRAW_CAM.z;
                float depth=DRAW_CLIP.m03()*ex+DRAW_CLIP.m13()*ey+DRAW_CLIP.m23()*ez+DRAW_CLIP.m33();
                if(depth<-maxSpan||Math.abs(DRAW_CLIP.m00()*ex+DRAW_CLIP.m10()*ey+DRAW_CLIP.m20()*ez+DRAW_CLIP.m30())>depth+maxSpan*edgeX||Math.abs(DRAW_CLIP.m01()*ex+DRAW_CLIP.m11()*ey+DRAW_CLIP.m21()*ez+DRAW_CLIP.m31())>depth+maxSpan*edgeY)continue;
                if(!cfg.additive)q.depth=-ex*viewDir.x-ey*viewDir.y-ez*viewDir.z;
                VISIBLE_PARTICLES.add(q);
            }
            int vCount=VISIBLE_PARTICLES.size();
            if(vCount==0)continue;
            if(!cfg.additive&&vCount>1)VISIBLE_PARTICLES.sort(FAR_FIRST);
            var texture=m.texture!=null?m.texture:DOT;var buffer=consumers.getBuffer(type(texture,cfg.additive));
            boolean sceneLit=scene!=null&&!cfg.additive;int light=cfg.influence>.5f&&!cfg.additive&&!sceneLit?LightTexture.pack(8,15):LightTexture.FULL_BRIGHT;
            int grid=cfg.grid,mode=cfg.mode,orientation=cfg.orientation;
            float zoffset=cfg.zoffset*STUD;
            for(int i=0;i<vCount;i++){
                var q=VISIBLE_PARTICLES.get(i);
                float t=q.age/q.life;float s=cfg.size.at(t)*STUD;float alpha=1-cfg.transparency.at(t);if(alpha<=.004f||s<=0)continue;
                cfg.colors.at(t,COLOR_SCRATCH);
                float cr=COLOR_SCRATCH[0],cg=COLOR_SCRATCH[1],cb=COLOR_SCRATCH[2];
                if(sceneLit){float keep=1-cfg.influence;cr*=keep+scene[0]*cfg.influence;cg*=keep+scene[1]*cfg.influence;cb*=keep+scene[2]*cfg.influence;}
                DRAW_POS.set(q.position);if(cfg.locked)m.frame.transformPosition(DRAW_POS);
                float u0=0,v0=0,u1=1,v1=1;
                if(grid>1){
                    int frames=grid*grid;float f=(q.age*cfg.fps0)+(cfg.flipRandom?q.flipStart*frames:0);
                    int cell=switch(mode){case 1->Math.min(frames-1,(int)(t*frames));case 2->{int fi=(int)f%(2*frames-2);yield fi<frames?fi:2*frames-2-fi;}case 3->(int)(q.flipStart*frames);default->(int)f%frames;};
                    int cx=cell%grid,cy=cell/grid;u0=(float)cx/grid;u1=(float)(cx+1)/grid;v0=(float)cy/grid;v1=(float)(cy+1)/grid;
                }
                float mult=(cfg.additive?alpha:1)*cfg.brightness;
                float r=cr*mult,g=cg*mult,b=cb*mult;
                DRAW_PR.set(DRAW_RIGHT);DRAW_PU.set(up);
                if(orientation==1){DRAW_PU.set(0,1,0);DRAW_PR.set(viewDir).cross(DRAW_PU);if(DRAW_PR.lengthSquared()>1e-9)DRAW_PR.normalize();else DRAW_PR.set(DRAW_RIGHT);}
                else if((orientation==2||orientation==3)&&q.velocity.lengthSquared()>1e-9){DRAW_PU.set(q.velocity).normalize();DRAW_PR.set(viewDir).cross(DRAW_PU);if(DRAW_PR.lengthSquared()>1e-9)DRAW_PR.normalize();else DRAW_PR.set(DRAW_RIGHT);if(orientation==3){DRAW_SWAP.set(DRAW_PR);DRAW_PR.set(DRAW_PU);DRAW_PU.set(DRAW_SWAP);}}
                float sq=Math.clamp(cfg.squash.at(t),-.99f,100);DRAW_PR.mul(sq>=0?1/(1+sq):1-sq);DRAW_PU.mul(sq>=0?1+sq:1/(1-sq));
                quad(buffer,poseMatrix,DRAW_POS,DRAW_CAM,DRAW_PR,DRAW_PU,s,q.rotation,r,g,b,cfg.additive?1:alpha,u0,v0,u1,v1,light,zoffset);
            }
        }
    }
    // ---- Beam and Trail ----
    private static final ResourceLocation SOLID=ResourceLocation.fromNamespaceAndPath("roblocraft","fx/solid_white");
    private static boolean solidReady;
    private static void ensureSolid(){
        if(solidReady)return;solidReady=true;
        var image=new NativeImage(4,4,false);for(int y=0;y<4;y++)for(int x=0;x<4;x++)image.setPixelRGBA(x,y,0xffffffff);
        Minecraft.getInstance().getTextureManager().register(SOLID,new DynamicTexture(image));
    }
    private static Vector3f middle(Ribbon.Sample s){return new Vector3f(s.a()).add(s.b()).mul(.5f);}
    /** Moves the live ends of a ribbon and, for a Trail, records a sample when the ends moved MinLength studs, dropping samples older than Lifetime or beyond MaxLength. */
    private static void follow(Ribbon r,float time){
        Vector3f a=r.matrix.transformPosition(new Vector3f(r.a0[0],r.a0[1],r.a0[2])),b=r.matrix.transformPosition(new Vector3f(r.a1[0],r.a1[1],r.a1[2]));
        r.blocksPerStud=r.matrix.transformDirection(new Vector3f(1,0,0)).length();
        r.head=new Ribbon.Sample(a,b,time);
        if(r.beam)return;
        var p=r.props;float lifetime=Math.max(.01f,number(p,"Lifetime",2)),minLength=number(p,"MinLength",.1f)*r.blocksPerStud,maxLength=number(p,"MaxLength",0)*r.blocksPerStud;
        boolean enabled=!p.has("Enabled")||p.get("Enabled").getAsBoolean();
        if(!r.samples.isEmpty()&&middle(r.head).distance(middle(r.samples.getFirst()))>30*r.blocksPerStud)r.samples.clear();
        if(enabled&&(r.samples.isEmpty()||middle(r.head).distance(middle(r.samples.getFirst()))>=Math.max(minLength,.001f)))r.samples.addFirst(r.head);
        r.samples.removeIf(s->time-s.time()>lifetime);
        if(maxLength>0){float length=0;for(int i=0;i+1<r.samples.size();i++){length+=middle(r.samples.get(i)).distance(middle(r.samples.get(i+1)));if(length>maxLength){while(r.samples.size()>i+2)r.samples.removeLast();break;}}}
    }
    private static void drawRibbon(Ribbon r,float time,PoseStack.Pose pose,Vector3f cam,Vector3f lookDir,net.minecraft.client.renderer.MultiBufferSource consumers){
        if(r.head==null)return;var p=r.props;
        if(r.beam&&p.has("Enabled")&&!p.get("Enabled").getAsBoolean())return;
        ensureSolid();
        var texture=r.texture!=null?r.texture:SOLID;boolean additive=number(p,"LightEmission",0)>.5f;
        var buffer=consumers.getBuffer(type(texture,additive));
        var transparency=sequence(p,"Transparency",0);var colors=colorSequence(p,"Color");
        float brightness=(float)Math.sqrt(Math.max(0,number(p,"Brightness",1)));float length=Math.max(.001f,number(p,"TextureLength",1));int mode=(int)number(p,"TextureMode",0);
        float influence=number(p,"LightInfluence",0);boolean sceneLit=scene!=null&&!additive;int light=!additive&&influence>.5f&&!sceneLit?LightTexture.pack(8,15):LightTexture.FULL_BRIGHT;
        boolean faceCamera=!p.has("FaceCamera")||p.get("FaceCamera").getAsBoolean();
        float perStud=Math.max(r.blocksPerStud,1e-6f);
        if(r.beam){
            int segments=Math.clamp((int)number(p,"Segments",10),1,64);
            Vector3f p0=new Vector3f(r.a0[0],r.a0[1],r.a0[2]),p3=new Vector3f(r.a1[0],r.a1[1],r.a1[2]);
            // Attachment.Axis is the attachment's X axis; the curve bends along it.
            Vector3f ax0=new Vector3f(r.a0[3],r.a0[6],r.a0[9]).normalize(),ax1=new Vector3f(r.a1[3],r.a1[6],r.a1[9]).normalize();
            Vector3f p1=new Vector3f(p0).fma(number(p,"CurveSize0",0),ax0),p2=new Vector3f(p3).fma(number(p,"CurveSize1",0),ax1);
            var up0=new Vector3f(r.a0[4],r.a0[7],r.a0[10]);r.matrix.transformDirection(up0);
            float w0=number(p,"Width0",1),w1=number(p,"Width1",1),scroll=number(p,"TextureSpeed",0)*time;
            var points=new Vector3f[segments+1];
            for(int i=0;i<=segments;i++){float t=(float)i/segments,u=1-t;points[i]=r.matrix.transformPosition(new Vector3f(p0).mul(u*u*u).fma(3*u*u*t,p1).fma(3*u*t*t,p2).fma(t*t*t,p3));}
            float total=0;for(int i=0;i<segments;i++)total+=points[i].distance(points[i+1]);
            var left=new Vector3f[segments+1];var right=new Vector3f[segments+1];
            for(int i=0;i<=segments;i++){
                var tangent=new Vector3f(points[Math.min(i+1,segments)]).sub(points[Math.max(i-1,0)]);if(tangent.lengthSquared()<1e-12f)tangent.set(0,1,0);tangent.normalize();
                var side=new Vector3f();
                if(faceCamera)tangent.cross(new Vector3f(points[i]).sub(cam),side);
                else{side.set(up0).fma(-up0.dot(tangent),tangent);if(side.lengthSquared()<1e-8f)tangent.cross(lookDir,side);}
                if(side.lengthSquared()<1e-12f)side.set(1,0,0);side.normalize();
                float half=(w0+(w1-w0)*i/segments)*.5f*r.blocksPerStud;
                left[i]=new Vector3f(points[i]).fma(-half,side);right[i]=new Vector3f(points[i]).fma(half,side);
            }
            float studs=total/perStud;
            for(int i=0;i<segments;i++){
                float t0=(float)i/segments,t1=(float)(i+1)/segments,tm=(t0+t1)/2;
                float alpha=1-transparency.at(tm);if(alpha<=.004f)continue;var col=colors.at(tm);if(sceneLit)col=influenced(col,influence);
                float u0=mode==0?t0*length+scroll:t0*studs/length+scroll,u1=mode==0?t1*length+scroll:t1*studs/length+scroll;
                ribbonQuad(buffer,pose,cam,left[i],right[i],right[i+1],left[i+1],u0,u1,col,brightness,alpha,additive,light);
            }
        }else{
            var all=new ArrayList<Ribbon.Sample>();all.add(r.head);all.addAll(r.samples);if(all.size()<2)return;
            float lifetime=Math.max(.01f,number(p,"Lifetime",2));var width=sequence(p,"WidthScale",1);
            float[] cumulative=new float[all.size()];for(int i=1;i<all.size();i++)cumulative[i]=cumulative[i-1]+middle(all.get(i-1)).distance(middle(all.get(i)));
            float total=Math.max(cumulative[all.size()-1],1e-6f);
            for(int i=0;i+1<all.size();i++){
                var s0=all.get(i);var s1=all.get(i+1);
                float t0=Math.clamp(Math.max((time-s0.time())/lifetime,cumulative[i]/total),0,1),t1=Math.clamp(Math.max((time-s1.time())/lifetime,cumulative[i+1]/total),0,1),tm=(t0+t1)/2;
                float alpha=1-transparency.at(tm);if(alpha<=.004f)continue;var col=colors.at(tm);if(sceneLit)col=influenced(col,influence);
                var m0=middle(s0);var m1=middle(s1);float k0=width.at(t0),k1=width.at(t1);
                Vector3f l0=new Vector3f(m0).fma(k0,new Vector3f(s0.a()).sub(m0)),r0=new Vector3f(m0).fma(k0,new Vector3f(s0.b()).sub(m0)),l1=new Vector3f(m1).fma(k1,new Vector3f(s1.a()).sub(m1)),r1=new Vector3f(m1).fma(k1,new Vector3f(s1.b()).sub(m1));
                float u0=mode==0?cumulative[i]/total:cumulative[i]/perStud/length,u1=mode==0?cumulative[i+1]/total:cumulative[i+1]/perStud/length;
                ribbonQuad(buffer,pose,cam,l0,r0,r1,l1,u0,u1,col,1,alpha,additive,light);
            }
        }
    }
    /** One strip piece: edge points a0 b0 at the start, b1 a1 at the end, u along the ribbon and v across it. */
    private static void ribbonQuad(VertexConsumer out,PoseStack.Pose pose,Vector3f cam,Vector3f a0,Vector3f b0,Vector3f b1,Vector3f a1,float u0,float u1,float[] color,float brightness,float alpha,boolean additive,int light){
        float f=additive?alpha:1;
        int packed=(int)(Math.clamp(additive?1:alpha,0,1)*255)<<24|(int)(Math.clamp(color[0]*brightness*f,0,1)*255)<<16|(int)(Math.clamp(color[1]*brightness*f,0,1)*255)<<8|(int)(Math.clamp(color[2]*brightness*f,0,1)*255);
        Vector3f[] corner={a0,b0,b1,a1};float[][] uv={{u0,0},{u0,1},{u1,1},{u1,0}};
        for(int i=0;i<4;i++)out.addVertex(pose,corner[i].x-cam.x,corner[i].y-cam.y,corner[i].z-cam.z).setColor(packed).setUv(uv[i][0],uv[i][1]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,1,0);
    }

    private static void quad(VertexConsumer out,PoseStack.Pose pose,Vector3f center,Vector3f cam,Vector3f right,Vector3f up,float size,float rotation,float r,float g,float b,float a,float u0,float v0,float u1,float v1,int light,float zoffset){
        float h=size*.5f,rxx,rxy,rxz,ryx,ryy,ryz;
        if(rotation==0f){
            rxx=right.x*h;rxy=right.y*h;rxz=right.z*h;
            ryx=up.x*h;ryy=up.y*h;ryz=up.z*h;
        }else{
            float cos=(float)Math.cos(rotation)*h,sin=(float)Math.sin(rotation)*h;
            rxx=right.x*cos+up.x*sin;rxy=right.y*cos+up.y*sin;rxz=right.z*cos+up.z*sin;
            ryx=up.x*cos-right.x*sin;ryy=up.y*cos-right.y*sin;ryz=up.z*cos-right.z*sin;
        }
        float cx=center.x-cam.x,cy=center.y-cam.y,cz=center.z-cam.z;
        if(zoffset!=0){float len2=cx*cx+cy*cy+cz*cz;if(len2>1e-8f){float s=-zoffset/(float)Math.sqrt(len2);cx+=cx*s;cy+=cy*s;cz+=cz*s;}}
        int color=(int)(Math.clamp(a,0,1)*255)<<24|(int)(Math.clamp(r,0,1)*255)<<16|(int)(Math.clamp(g,0,1)*255)<<8|(int)(Math.clamp(b,0,1)*255);
        if((pose.pose().properties()&Matrix4f.PROPERTY_IDENTITY)!=0){
            out.addVertex(cx-rxx-ryx,cy-rxy-ryy,cz-rxz-ryz).setColor(color).setUv(u0,v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,1,0);
            out.addVertex(cx+rxx-ryx,cy+rxy-ryy,cz+rxz-ryz).setColor(color).setUv(u1,v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,1,0);
            out.addVertex(cx+rxx+ryx,cy+rxy+ryy,cz+rxz+ryz).setColor(color).setUv(u1,v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,1,0);
            out.addVertex(cx-rxx+ryx,cy-rxy+ryy,cz-rxz+ryz).setColor(color).setUv(u0,v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,1,0);
        }else{
            out.addVertex(pose,cx-rxx-ryx,cy-rxy-ryy,cz-rxz-ryz).setColor(color).setUv(u0,v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,1,0);
            out.addVertex(pose,cx+rxx-ryx,cy+rxy-ryy,cz+rxz-ryz).setColor(color).setUv(u1,v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,1,0);
            out.addVertex(pose,cx+rxx+ryx,cy+rxy+ryy,cz+rxz+ryz).setColor(color).setUv(u1,v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,1,0);
            out.addVertex(pose,cx-rxx+ryx,cy-rxy+ryy,cz-rxz+ryz).setColor(color).setUv(u0,v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,1,0);
        }
    }

    // ---- property helpers ----
    private static final java.util.IdentityHashMap<JsonObject,java.util.HashMap<String,Object>> NUMBERS=new java.util.IdentityHashMap<>(),ARRAYS=new java.util.IdentityHashMap<>();
    private static final Object ABSENT=new Object();
    private static java.util.HashMap<String,Object> parsed(java.util.IdentityHashMap<JsonObject,java.util.HashMap<String,Object>> cache,JsonObject o){
        var known=cache.get(o);
        if(known==null){if(cache.size()>=1024)cache.clear();known=new java.util.HashMap<>();cache.put(o,known);}
        return known;
    }
    private static float number(JsonObject o,String key,float fallback){
        var known=parsed(NUMBERS,o);Object value=known.get(key);
        if(value==null){var e=o.get(key);value=e!=null&&e.isJsonPrimitive()&&e.getAsJsonPrimitive().isNumber()?(Object)e.getAsFloat():ABSENT;known.put(key,value);}
        return value instanceof Float f?f:fallback;
    }
    private static float[] array(JsonObject o,String key){
        var known=parsed(ARRAYS,o);Object value=known.get(key);
        if(value==null){
            var e=o.get(key);
            if(e!=null&&e.isJsonArray()){JsonArray a=e.getAsJsonArray();float[] out=new float[a.size()];for(int i=0;i<out.length;i++)out[i]=a.get(i).getAsFloat();value=out;}else value=ABSENT;
            known.put(key,value);
        }
        return value instanceof float[] a?a.clone():null;
    }
    private static float[] range(JsonObject o,String key,float lo,float hi){var a=array(o,key);return a==null||a.length<2?new float[]{lo,hi}:new float[]{Math.min(a[0],a[1]),Math.max(a[0],a[1])};}
    private static float[] pair(JsonObject o,String key,float x,float y){var a=array(o,key);return a==null||a.length<2?new float[]{x,y}:a;}
    private static Vector3f vec(JsonObject o,String key){var a=array(o,key);return a==null||a.length<3?new Vector3f():new Vector3f(a[0],a[1],a[2]);}
    private static float[] color(JsonObject o,String key,float[] fallback){var a=array(o,key);return a==null||a.length<3?fallback:a;}
    private static int rgb(float[] c){return (int)(Math.clamp(c[0],0,1)*255)<<16|(int)(Math.clamp(c[1],0,1)*255)<<8|(int)(Math.clamp(c[2],0,1)*255);}
    private record Curve(float[] times,float[] values) {
        float at(float t){
            int n=times.length;
            if(n==1)return values[0];
            if(n==0)return 0;
            if(t<=times[0])return values[0];
            if(n==2&&times[0]==0f&&times[1]==1f)return t>=1f?values[1]:values[0]+(values[1]-values[0])*t;
            for(int i=1;i<n;i++)if(t<=times[i]){float span=times[i]-times[i-1];return span<=0?values[i]:values[i-1]+(values[i]-values[i-1])*(t-times[i-1])/span;}
            return values[n-1];
        }
    }
    private static Curve sequence(JsonObject o,String key,float fallback){
        var a=array(o,key);if(a==null||a.length<3)return new Curve(new float[]{0},new float[]{fallback});
        int n=a.length/3;float[] t=new float[n],v=new float[n];boolean constant=true;float first=a[1];
        for(int i=0;i<n;i++){t[i]=a[i*3];v[i]=a[i*3+1];if(v[i]!=first)constant=false;}
        if(constant)return new Curve(new float[]{0},new float[]{first});
        return new Curve(t,v);
    }
    private record ColorCurve(float[] times,float[][] colors) {
        float[] at(float t){
            int n=times.length;
            if(n==1)return colors[0];
            if(n==0)return new float[]{1,1,1};
            if(t<=times[0])return colors[0];
            for(int i=1;i<n;i++)if(t<=times[i]){float span=times[i]-times[i-1],k=span<=0?1:(t-times[i-1])/span;var a=colors[i-1];var b=colors[i];return new float[]{a[0]+(b[0]-a[0])*k,a[1]+(b[1]-a[1])*k,a[2]+(b[2]-a[2])*k};}
            return colors[n-1];
        }
        void at(float t,float[] out){
            int n=times.length;
            if(n==1){var c=colors[0];out[0]=c[0];out[1]=c[1];out[2]=c[2];return;}
            if(n==0){out[0]=out[1]=out[2]=1;return;}
            if(t<=times[0]){var c=colors[0];out[0]=c[0];out[1]=c[1];out[2]=c[2];return;}
            for(int i=1;i<n;i++)if(t<=times[i]){float span=times[i]-times[i-1],k=span<=0?1:(t-times[i-1])/span;var a=colors[i-1];var b=colors[i];out[0]=a[0]+(b[0]-a[0])*k;out[1]=a[1]+(b[1]-a[1])*k;out[2]=a[2]+(b[2]-a[2])*k;return;}
            var c=colors[n-1];out[0]=c[0];out[1]=c[1];out[2]=c[2];
        }
    }
    private static ColorCurve colorSequence(JsonObject o,String key){
        var a=array(o,key);if(a==null||a.length<5)return new ColorCurve(new float[]{0},new float[][]{{1,1,1}});
        int n=a.length/5;float[] t=new float[n];float[][] c=new float[n][];boolean constant=true;float r0=a[1],g0=a[2],b0=a[3];
        for(int i=0;i<n;i++){t[i]=a[i*5];float r=a[i*5+1],g=a[i*5+2],b=a[i*5+3];c[i]=new float[]{r,g,b};if(r!=r0||g!=g0||b!=b0)constant=false;}
        if(constant)return new ColorCurve(new float[]{0},new float[][]{{r0,g0,b0}});
        return new ColorCurve(t,c);
    }
    public static void pointGlow(WorldRenderContext c,float x,float y,float z,float r,float g,float b,float size,float alpha){
        if(c.consumers()==null||c.matrixStack()==null||alpha<=0)return;
        ensureDot();
        var camera=c.camera();var cam=camera.getPosition().toVector3f();var right=new Vector3f(camera.getLeftVector()).negate();var up=new Vector3f(camera.getUpVector());
        quad(c.consumers().getBuffer(type(DOT,true)),c.matrixStack().last(),new Vector3f(x,y,z),cam,right,up,size*STUD,0,r*alpha,g*alpha,b*alpha,1,0,0,1,1,LightTexture.FULL_BRIGHT,0);
    }
}
