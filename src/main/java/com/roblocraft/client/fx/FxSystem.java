package com.roblocraft.client.fx;

import com.mojang.blaze3d.vertex.*;
import com.roblocraft.client.avatar.*;
import com.roblocraft.gear.*;
import net.fabricmc.fabric.api.client.rendering.v1.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import org.joml.*;
import java.lang.Math;
import java.util.*;

public final class FxSystem {
    public static boolean legacyForceField;
    private static final List<ParticleEmitter> EMITTERS=new ArrayList<>();
    private static final Map<UUID,List<ParticleEmitter>> SHIELDS=new HashMap<>(),FADING_SHIELDS=new HashMap<>();
    private record Decoration(net.minecraft.nbt.CompoundTag properties,List<ParticleEmitter> emitters) {}
    private static final Map<UUID,Decoration> DECORATIONS=new HashMap<>();
    private static long lastFrame;
    private static Object world;
    public static double frameMillis;
    public static double gpuMillis;
    public static void saveSettings(){
        try{var path=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("roblocraft.json");var o=java.nio.file.Files.exists(path)?com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(path)).getAsJsonObject():new com.google.gson.JsonObject();o.addProperty("legacyForceField",legacyForceField);java.nio.file.Files.writeString(path,new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(o)+"\n");}catch(Exception e){com.roblocraft.Roblocraft.LOGGER.warn("Could not save effects configuration",e);}
    }
    public static void initialize(){
        ParticleRenderType.initialize();
        net.fabricmc.fabric.api.resource.ResourceManagerHelper.get(net.minecraft.server.packs.PackType.CLIENT_RESOURCES).registerReloadListener(new net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener(){
            public net.minecraft.resources.ResourceLocation getFabricId(){return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("roblocraft","fx_sprites");}
            public void onResourceManagerReload(net.minecraft.server.packs.resources.ResourceManager manager){NativeParticles.reload();com.roblocraft.client.avatar.AvatarRenderType.reload();com.roblocraft.client.PaintTintAtlas.reload();}
        });
        FirecraftFx.initialize();
        try{var path=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("roblocraft.json");var o=java.nio.file.Files.exists(path)?com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(path)).getAsJsonObject():new com.google.gson.JsonObject();legacyForceField=o.has("legacyForceField")&&o.get("legacyForceField").getAsBoolean();o.addProperty("legacyForceField",legacyForceField);java.nio.file.Files.writeString(path,new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(o)+"\n");}catch(Exception e){com.roblocraft.Roblocraft.LOGGER.warn("Could not load effects configuration",e);}
        WorldRenderEvents.AFTER_ENTITIES.register(FxSystem::render);
        WorldRenderEvents.AFTER_TRANSLUCENT.register(c->{
            if(!VertexLighting.shadowPass()){
                if(VertexLighting.shaderPackInUse())EngineParticles.capture(c);
                else EngineParticles.render(c,EMITTERS);
            }
            com.roblocraft.client.FxAutotest.afterFrame(c);
        });
        WorldRenderEvents.END.register(c->com.roblocraft.client.FxAutotest.capture());
    }
    public static void clear(){AvatarEffects.clear();FirecraftFx.resetEmitters();EMITTERS.clear();SHIELDS.clear();FADING_SHIELDS.clear();DECORATIONS.clear();lastFrame=0;}
    public static void reseed(){G3dRandom.reseed();}
    public static List<ParticleEmitter> emitters(){return EMITTERS;}
    public static void prepareParticles(){EngineParticles.prepareFrame();}
    public static void drawParticlesAfterIris(){EngineParticles.drawAfterIris();}
    public static float throttle(){
        int slider=Math.clamp(com.roblocraft.client.ui.UiConfig.graphicsQuality,1,10);
        int level=slider==1?1:(int)Math.floor(21.0*slider/10.0);
        if(level==20)level=21;else if(level>22)level=21;
        return level/22f;
    }
    public static void clearBursts(){EMITTERS.removeIf(e->e.settings.rate==0);}
    public static List<ParticleEmitter> attach(List<EmitterSettings> settings,Matrix4f frame){
        var out=new ArrayList<ParticleEmitter>();for(var s:settings){var e=new ParticleEmitter(s);e.frame.set(frame).translate(new Vector3f(s.offset).mul(ParticleEmitter.STUD));EMITTERS.add(e);out.add(e);}return out;
    }
    public static void stop(List<ParticleEmitter> emitters){for(var e:emitters)e.emitting=false;}
    public static void explosion(ExplosionPayload payload){
        var mc=Minecraft.getInstance();if(mc.level==null||!payload.visible())return;
        var frame=new Matrix4f().translation((float)payload.center().x,(float)payload.center().y,(float)payload.center().z);
        for(var burst:EffectDefinitions.explosion()){var e=attach(List.of(burst.settings()),frame).getFirst();e.emitting=false;e.timeScale=payload.timeScale();e.duration=EffectDefinitions.explosionLifetime(payload.radius()/ParticleEmitter.STUD);e.emit(burst.count());}
    }
    public static int count(){int n=0;for(var e:EMITTERS)n+=e.particles.size();return n;}
    public static Map<String,Integer> counts(){var m=new TreeMap<String,Integer>();for(var e:EMITTERS)m.merge(e.settings.name,e.particles.size(),Integer::sum);return m;}
    public static Matrix4f torso(AbstractClientPlayer p,float partial){
        var pos=p.getPosition(partial);return new Matrix4f().translation((float)pos.x,(float)pos.y,(float)pos.z).scale(.36f).mul(VanillaAvatarPose.root(p,partial)).mul(AvatarClient.poses(p,partial)[1]).scale(1/.36f);
    }
    private static void shields(WorldRenderContext c){
        var visible=new HashSet<UUID>();float partial=c.tickCounter().getGameTimeDeltaPartialTick(false);
        for(var p:c.world().players())if(p instanceof AbstractClientPlayer player&&GearEffects.protectedByForceField(p)&&((GearEffects)p).roblocraft$forceVisible()){
            if(player==net.minecraft.client.Minecraft.getInstance().player&&com.roblocraft.client.camera.RobloxCamera.INSTANCE.firstPerson())continue;
            visible.add(p.getUUID());var frame=torso(player,partial);
            if(legacyForceField){LegacyForceField.render(player,frame,c);continue;}
            var emitters=SHIELDS.get(p.getUUID());
            if(emitters==null){
                emitters=FADING_SHIELDS.remove(p.getUUID());
                if(emitters!=null)for(var e:emitters)e.emitting=true;else emitters=attach(EffectDefinitions.forceField(),frame);
                SHIELDS.put(p.getUUID(),emitters);
            }
            follow(emitters,player,frame);
        }
        for(var it=SHIELDS.entrySet().iterator();it.hasNext();){var e=it.next();var player=c.world().getPlayerByUUID(e.getKey());if(player!=null&&GearEffects.protectedByForceField(player)&&!((GearEffects)player).roblocraft$forceVisible()){for(var emitter:e.getValue())emitter.particles.clear();EMITTERS.removeAll(e.getValue());it.remove();continue;}if(legacyForceField||!visible.contains(e.getKey())){stop(e.getValue());if(!legacyForceField)FADING_SHIELDS.put(e.getKey(),e.getValue());it.remove();}}
        for(var it=FADING_SHIELDS.entrySet().iterator();it.hasNext();){
            var e=it.next();var player=c.world().getPlayerByUUID(e.getKey());
            if(!(player instanceof AbstractClientPlayer shown)||e.getValue().stream().noneMatch(EMITTERS::contains)){it.remove();continue;}
            follow(e.getValue(),shown,torso(shown,partial));
        }
    }
    private static void follow(List<ParticleEmitter> emitters,AbstractClientPlayer player,Matrix4f frame){for(var e:emitters){e.frame.set(frame).translate(new Vector3f(e.settings.offset).mul(.36f));inherit(e,player);}}
    private static final HashSet<UUID> DECOR_VISIBLE=new HashSet<>();
    private static void decorations(WorldRenderContext c){
        var effectParts=com.roblocraft.client.ClientEntities.effectParts();
        if(effectParts.isEmpty()&&DECORATIONS.isEmpty())return;
        DECOR_VISIBLE.clear();float partial=c.tickCounter().getGameTimeDeltaPartialTick(false);
        for(int i=0,n=effectParts.size();i<n;i++){
            var part=effectParts.get(i);
            if(!part.hasEffects())continue;var props=part.effects();DECOR_VISIBLE.add(part.getUUID());
            var pos=part.interpolatedPosition(partial);var frame=new Matrix4f().translation((float)pos.x,(float)pos.y,(float)pos.z).rotate(part.interpolatedRotation(partial));
            var old=DECORATIONS.get(part.getUUID());
            if(old==null||!old.properties.equals(props)){
                if(old!=null)stop(old.emitters);var settings=new ArrayList<EmitterSettings>();
                for(String type:com.roblocraft.fx.EffectProperties.TYPES)if(props.contains(type)){
                    var p=props.getCompound(type);if(!p.getBoolean("Enabled"))continue;
                    settings.addAll(switch(type){case "Fire"->EffectDefinitions.fire(p.getFloat("Size"),p.getFloat("Heat"),p.getInt("Color"),p.getInt("SecondaryColor"));case "Smoke"->EffectDefinitions.smoke(p.getFloat("Size"),p.getFloat("RiseVelocity"),p.getFloat("Opacity"),p.getInt("Color"));default->EffectDefinitions.sparkles(p.getInt("Color"));});
                }
                old=new Decoration(props,attach(settings,frame));DECORATIONS.put(part.getUUID(),old);
            }
            for(var e:old.emitters){e.frame.set(frame).translate(new Vector3f(e.settings.offset).mul(.36f));inherit(e,part);}
        }
        for(var it=DECORATIONS.entrySet().iterator();it.hasNext();){var e=it.next();if(!DECOR_VISIBLE.contains(e.getKey())){stop(e.getValue().emitters);it.remove();}}
    }
    public static void step(float dt,Vector3f camera,Vector3f look){
        for(var e:EMITTERS)e.update(dt,camera,look);
        com.roblocraft.client.LuauFxClient.capParticles();
        int remaining=16000;
        for(var e:EMITTERS){int n=e.particles.size();e.drawn=n>0&&n<=remaining;if(e.drawn)remaining-=n;}
        EMITTERS.removeIf(e->!e.emitting&&e.particles.isEmpty());
    }
    static void inherit(ParticleEmitter e,net.minecraft.world.entity.Entity entity){
        var d=entity.getDeltaMovement();
        e.linear.set((float)d.x*20,(float)d.y*20,(float)d.z*20);
        e.angular.set((float)Math.toRadians(entity.getXRot()-entity.xRotO)*20,-(float)Math.toRadians(net.minecraft.util.Mth.wrapDegrees(entity.getYRot()-entity.yRotO))*20,0);
    }
    static void inherit(ParticleEmitter e,com.roblocraft.parts.PhysicsPartEntity part){
        var body=part.body;
        if(body==null){e.linear.zero();e.angular.zero();return;}
        e.linear.set((float)body.linearVelocity.x,(float)body.linearVelocity.y,(float)body.linearVelocity.z);
        e.angular.set((float)body.angularVelocity.x,(float)body.angularVelocity.y,(float)body.angularVelocity.z);
    }
    private static void render(WorldRenderContext c){
        if(VertexLighting.shadowPass())return;
        if(world!=c.world()){clear();world=c.world();}
        long now=System.nanoTime();float dt=lastFrame==0?0:Math.min(.066f,(now-lastFrame)*1e-9f);lastFrame=now;
        long start=System.nanoTime();
        shields(c);
        decorations(c);
        AvatarEffects.render(c);
        FirecraftFx.render(c);
        com.roblocraft.client.FxAutotest.beforeFrame(c,dt);
        var camera=c.camera();
        step(com.roblocraft.client.FxAutotest.fixedDt(dt),camera.getPosition().toVector3f(),camera.getLookVector());
        frameMillis=(System.nanoTime()-start)/1e6;
    }
    public static void submit(VertexConsumer out,net.minecraft.client.Camera camera){
        var look=camera.getLookVector();var cam=camera.getPosition().toVector3f();
        var sorted=new ArrayList<>(EMITTERS);
        sorted.sort(Comparator.comparingDouble((ParticleEmitter e)->{
            var at=e.frame.getTranslation(new Vector3f());
            return (at.x-cam.x)*look.x+(at.y-cam.y)*look.y+(at.z-cam.z)*look.z+(-(0.1f+e.settings.zOffset))*ParticleEmitter.STUD;
        }).reversed());
        for(var e:sorted){
            if(!e.drawn||e.particles.isEmpty())continue;
            e.particles.sort(Comparator.comparingDouble((ParticleEmitter.Particle p)->p.zpos).reversed());
            for(var particle:e.particles)NativeParticles.quad(out,camera,e,particle);
        }
    }
}
