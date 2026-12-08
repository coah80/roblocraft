package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.fx.*;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.gear.*;
import com.roblocraft.parts.*;
import com.roblocraft.physics.Material;
import com.roblocraft.f3x.*;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.*;
import java.lang.Math;
import java.util.*;

public final class FxAutotest {
    private static final boolean RUN=net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment()&&Boolean.getBoolean("roblocraft.autotest")&&"fx".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final float[] TIMES={.05f,.3f,1,2};
    private static final float[] GEAR_TIMES={.05f,.45f,.85f,1.25f,2};
    private static final List<Double> COSTS=new ArrayList<>();
    private static final List<Double> GPU_COSTS=new ArrayList<>();
    private static final List<String> ROWS=new ArrayList<>();
    private static int ticks,phase=-1,shot,frames;
    private static float age,step;
    private static boolean ready,configured,done;
    private static String pending;
    private static List<ParticleEmitter> moving;
    private static Vector3f tracked;
    private static volatile UUID decorated;
    private static volatile boolean transaction,undoApplied;
    private static volatile long decoratedTick;
    private static boolean stopAfterGrab;
    public static boolean running(){return RUN;}
    private static void check(String name,boolean ok,Object value){AutotestResults.check("fx",name,ok,value);}
    public static void tick(Minecraft mc){
        if(!RUN)return;if(System.getProperty("roblocraft.shaderRepro")!=null){ShaderReproduction.tick(mc);return;}ticks++;mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;
        if(ticks==1){

            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1920,1080);mc.options.fov().set(70);mc.options.framerateLimit().set(120);shadersEnabled(false);
            ROWS.add("phase,age,particles,frameMs,layers");
            var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{
                var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);var l=p.serverLevel();p.setGameMode(GameType.CREATIVE);p.teleportTo(.5,-60,.5);p.getInventory().clearContent();
                for(var e:new ArrayList<>(PhysicsParts.manager(l).parts())){PhysicsParts.manager(l).remove(e);e.discard();}
                for(var e:l.getEntities((net.minecraft.world.entity.Entity)null,new net.minecraft.world.phys.AABB(-30,-64,-30,30,-40,30),e->e!=p))e.discard();
                for(var rule:List.of(GameRules.RULE_DAYLIGHT,GameRules.RULE_WEATHER_CYCLE,GameRules.RULE_DOMOBSPAWNING))l.getGameRules().getRule(rule).set(false,p.server);
                l.setDayTime(6000);l.setWeatherParameters(0,6000,false,false);
                for(int x=-16;x<=16;x++)for(int z=-16;z<=16;z++){l.setBlockAndUpdate(new BlockPos(x,-61,z),net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState());for(int y=-60;y<-50;y++)l.setBlockAndUpdate(new BlockPos(x,y,z),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());}
                ((GearEffects)p).roblocraft$forceUntil(l.getGameTime());ready=true;
            });
        }
        if(ready&&phase<0&&ticks>=35&&(!com.roblocraft.client.avatar.VertexLighting.shaderPackInUse()||ticks>80)){RobloxCamera.INSTANCE.setView(145,12,24);phase=0;}
        if(phase==14&&!undoApplied){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);if(!undoApplied&&p.serverLevel().getGameTime()>=decoratedTick+2)undoApplied=F3xServer.execute(p,new F3xPayload(p.serverLevel().dimension().location().toString(),"undo",List.of(),List.of(),0,0,0,0,0,0,0,"Fire"));});}
        if(phase==15&&!done&&FirecraftAutotest.tick(mc))phase=16;
        if(phase==16&&!done)beginShaderPack();
        if(done&&!shadersClosed){shadersClosed=true;shadersEnabled(false);}
        if(done&&ticks>40){mc.options.hideGui=false;mc.stop();}
    }
    private static Matrix4f frame(float x,float y,float z){return new Matrix4f().translation(x,y,z);}
    private static void localShield(boolean enabled){var mc=Minecraft.getInstance();var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);if(enabled)GearServer.spawnProtection(p);else ((GearEffects)p).roblocraft$forceUntil(p.level().getGameTime());});}
    private static void configure(WorldRenderContext c){
        var mc=Minecraft.getInstance();FxSystem.clear();age=0;shot=0;frames=0;configured=true;
        RobloxCamera.INSTANCE.setView(145,12,24);
        if(phase==0||phase==1||phase==10){
            localShield(false);float radius=phase==1?12:4;
            if(phase==10)mc.getSingleplayerServer().execute(()->{var l=mc.getSingleplayerServer().overworld();l.setDayTime(18000);for(var e:l.getEntitiesOfClass(GearProjectile.class,new net.minecraft.world.phys.AABB(-30,-64,-30,30,-40,30)))e.discard();for(var p:new ArrayList<>(PhysicsParts.manager(l).parts())){PhysicsParts.manager(l).remove(p);p.discard();}});
            if(phase==0){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);RobloxExplosion.explode(p.serverLevel(),new Vec3(.5,-58.7,.5),4,500000,p,true);});}
            else FxSystem.explosion(new ExplosionPayload(new Vec3(.5,-58.7,.5),radius*.36f));
        }
        if(phase>=2&&phase<=4||phase==11){localShield(true);FxSystem.legacyForceField=phase==4;if(phase==3)RobloxCamera.INSTANCE.setView(55,10,24);}
        if(phase>=5&&phase<=8){
            localShield(false);FxSystem.legacyForceField=false;List<EmitterSettings> s=switch(phase){case 5->EffectDefinitions.fire(5,9,0xec8b46,0x8b5037);case 6->EffectDefinitions.smoke(1,1,.5f,0xffffff);case 7->EffectDefinitions.sparkles(0x9019ff);default->EffectDefinitions.fire(15,25,0xec8b46,0x8b5037);};
            FxSystem.attach(s,frame(.5f,-59.2f,.5f));
        }
        if(phase==9){
            localShield(false);var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{
                var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);var l=p.serverLevel();
                for(var kind:List.of(GearKind.ROCKET_LAUNCHER,GearKind.SUPERBALL,GearKind.SLINGSHOT,GearKind.TIMEBOMB,GearKind.PAINTBALL_GUN)){
                    var e=new GearProjectile(GearServer.PROJECTILE,l);float x=switch(kind){case ROCKET_LAUNCHER->-2;case SUPERBALL->2;case SLINGSHOT->1;case PAINTBALL_GUN->-1;default->0;};e.setPos(x,-58,.5);
                    Vec3 velocity=switch(kind){case ROCKET_LAUNCHER->new Vec3(0,0,10.8);case SUPERBALL->new Vec3(0,0,72);case SLINGSHOT->new Vec3(0,0,30.6);case PAINTBALL_GUN->new Vec3(0,-36,0);default->Vec3.ZERO;};
                    e.configure(kind,p,velocity,kind==GearKind.ROCKET_LAUNCHER?0x0d69ac:kind==GearKind.SLINGSHOT?0xa1a5a2:0xc4281c);l.addFreshEntity(e);
                }
                p.getInventory().setItem(0,new ItemStack(GearServer.ITEMS.get(GearKind.TROWEL)));p.getInventory().selected=0;
                GearServer.activate(p,new GearActivatePayload(0,new Vec3(-3,-60,2),new Vec3(-1,0,0)));

            });
        }
        if(phase==12){
            localShield(false);FxSystem.legacyForceField=false;
            for(int i=0;i<5;i++)FxSystem.attach(EffectDefinitions.forceField(),frame(i-2,-58.8f,0));
            for(int i=0;i<10;i++)FxSystem.attach(EffectDefinitions.fire(5,9,0xec8b46,0x8b5037),frame(i%5-2,-60,i/5+1));
            mc.getSingleplayerServer().execute(()->mc.getSingleplayerServer().overworld().setDayTime(6000));
        }
        if(phase==13){
            FxShaderProbe.verify();
            var camera=c.camera().getPosition().toVector3f();var look=c.camera().getLookVector();
            boolean automatic=com.roblocraft.client.ui.UiConfig.graphicsAutomatic;int quality=com.roblocraft.client.ui.UiConfig.graphicsQuality;com.roblocraft.client.ui.UiConfig.graphicsAutomatic=true;com.roblocraft.client.ui.UiConfig.graphicsQuality=10;
            int[] factors=new int[3];float[] studs=new float[]{200,600,1000};int[] expect=new int[]{6,3,0};
            for(int i=0;i<3;i++){
                FxSystem.clear();var fire=FxSystem.attach(EffectDefinitions.fire(5,9,0xec8b46,0x8b5037),frame(camera.x+studs[i]*ParticleEmitter.STUD,camera.y,camera.z)).getFirst();
                FxSystem.step(.1f,camera,look);FxSystem.step(.1f,camera,look);factors[i]=fire.particles.size();
                check("dist_factor_"+(int)studs[i],factors[i]==expect[i],factors[i]+" at "+(int)studs[i]+" studs; binary 128-block gate emits 0 here and packet_burst is a one-shot at the camera");
            }
            com.roblocraft.client.ui.UiConfig.graphicsAutomatic=automatic;com.roblocraft.client.ui.UiConfig.graphicsQuality=quality;
            FxSystem.clear();FxSystem.reseed();FxSystem.explosion(new ExplosionPayload(new Vec3(.5,-58.7,.5),1.44f));
            var first=new ArrayList<Vector3f>();for(var emitter:FxSystem.emitters())for(var p:emitter.particles)first.add(new Vector3f(p.position));
            FxSystem.clear();FxSystem.reseed();FxSystem.explosion(new ExplosionPayload(new Vec3(.5,-58.7,.5),1.44f));
            int index=0;boolean rng=first.size()==FxSystem.count();
            for(var emitter:FxSystem.emitters())for(var p:emitter.particles)rng&=index<first.size()&&p.position.equals(first.get(index++),0f);
            check("shared_rng_reseed",rng&&index==first.size(),index);FxSystem.clear();
            var budget=new EmitterSettings("budget","white","white","white",EmitterSettings.Shader.ADD,EmitterSettings.Blend.ADDITIVE,0);budget.rate=0;budget.life(1,1);
            var full=FxSystem.attach(List.of(budget),frame(camera.x,camera.y,camera.z)).getFirst();full.emitting=false;full.emit(16000);
            var extra=FxSystem.attach(List.of(budget),frame(camera.x,camera.y,camera.z)).getFirst();extra.emitting=false;extra.emit(1);
            FxSystem.step(0,camera,look);
            check("frame_budget_draws_nothing",full.drawn&&!extra.drawn&&extra.particles.size()==1&&FxSystem.count()==16001,FxSystem.count());FxSystem.clear();
            var s=EffectDefinitions.forceField().getFirst();moving=FxSystem.attach(List.of(s),frame(.5f,-58.8f,.5f));var m=moving.getFirst();m.emit(1);tracked=new Vector3f(m.particles.getFirst().position);m.frame.translate(2,0,0);m.update(0,camera,look);
            check("attached_motion",Math.abs(m.particles.getFirst().position.x-tracked.x-2)<1e-5,m.particles.getFirst().position);
            FxSystem.clear();decorate(mc);
        }
    }
    private static void decorate(Minecraft mc){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{
        var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);p.getInventory().setItem(0,new ItemStack(F3xServer.ITEM));p.getInventory().selected=0;p.server.getPlayerList().op(p.getGameProfile());p.server.getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(p.getGameProfile(),4,false));
        var part=PhysicsParts.spawnBox(p.serverLevel(),new Vec3(.5,-59.8,1),new Vector3f(.36f),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.Plastic,0xa3a2a5,-1,true);part.setF3x();decorated=part.getUUID();
        boolean applied=F3xServer.execute(p,new F3xPayload(p.serverLevel().dimension().location().toString(),"decorate",List.of(part.getUUID()),List.of(),0,0,1,0,0,0,0xec8b46,"Fire"));
        var live=(PhysicsPartEntity)p.serverLevel().getEntity(decorated);var tag=new net.minecraft.nbt.CompoundTag();live.saveWithoutId(tag);var loaded=new PhysicsPartEntity(PhysicsParts.TYPE,p.serverLevel());loaded.load(tag);
        transaction=applied&&loaded.effects().getCompound("Fire").getFloat("Heat")==9;
        decoratedTick=p.serverLevel().getGameTime();
    });}
    public static void beforeFrame(WorldRenderContext c,float dt){
        if(!RUN||phase<0||done||phase==15){step=dt;return;}
        if(phase==16){shaderFrame();return;}
        if(!configured)configure(c);
        if(phase==10&&c.world().getDayTime()%24000<17000){step=0;return;}
        if(phase==0&&FxSystem.counts().getOrDefault("explosion.core",0)==0&&age==0){step=0;return;}
        if(phase==0&&age==0)check("packet_burst",FxSystem.count()==215,FxSystem.counts());
        float target=(phase==0||phase==1||phase==10)?TIMES[Math.min(shot,3)]:phase==9?GEAR_TIMES[Math.min(shot,4)]:phase==12?5:phase==4?1.75f:2;
        step=Math.min(1/120f,Math.max(0,target-age));age+=step;frames++;
        if(phase==12&&frames==360)FxSystem.explosion(new ExplosionPayload(new Vec3(.5,-58.7,.5),4.32f));
        if(phase==3){var mc=Minecraft.getInstance();mc.player.setPos(.5+age*.6,-60,.5);}
    }
    public static float fixedDt(float dt){return RUN&&phase>=0&&!done?step:dt;}
    public static void afterFrame(WorldRenderContext c){
        if(RUN&&phase==15&&!done){FirecraftAutotest.afterFrame();return;}
        if(RUN&&phase==16&&!done){shaderAfter();return;}
        if(!RUN||phase<0||done||!configured)return;
        if(phase==12&&frames>368){COSTS.add(FxSystem.frameMillis);if(Double.isFinite(FxSystem.gpuMillis))GPU_COSTS.add(FxSystem.gpuMillis);}
        float target=phase==0||phase==1||phase==10?TIMES[Math.min(shot,3)]:phase==9?GEAR_TIMES[Math.min(shot,4)]:phase==12?5:phase==4?1.75f:2;
        if(age+1e-6<target)return;
        String name=switch(phase){case 0->"rocket-explosion";case 1->"timebomb-explosion";case 2->"forcefield-front";case 3->"forcefield-side-moving";case 4->"forcefield-legacy";case 5->"fire-default";case 6->"smoke-default";case 7->"sparkles-default";case 8->"fire-big";case 9->"gears";case 10->"night-explosion";case 11->"night-forcefield";case 12->"benchmark";case 13->"decorate";default->"decorate-undo";};
        if(phase==13){
            if(!transaction||decorated==null)return;var mc=Minecraft.getInstance();PhysicsPartEntity p=null;for(var e:mc.level.entitiesForRendering())if(e.getUUID().equals(decorated))p=(PhysicsPartEntity)e;if(p==null||p.effects().isEmpty())return;
            check("decorate_delivery",p.effects().getCompound("Fire").getFloat("Size")==5,p.effects());
        }
        if(phase==14){if(!undoApplied)return;var mc=Minecraft.getInstance();for(var e:mc.level.entitiesForRendering())if(e.getUUID().equals(decorated)&&e instanceof PhysicsPartEntity p){check("decorate_undo",p.effects().isEmpty(),p.effects());}}
        if(phase==9){var mc=Minecraft.getInstance();for(var e:mc.level.entitiesForRendering())if(e instanceof GearProjectile p)Roblocraft.LOGGER.info("[RoblocraftTest] fx gear age={} kind={} color={} position={}",age,p.kind(),Integer.toHexString(p.color()),p.position());}
        pending="fx-"+name+"-"+String.format(Locale.ROOT,"%.2f",age)+".png";
        ROWS.add(name+","+age+","+FxSystem.count()+","+FxSystem.frameMillis+",\""+FxSystem.counts()+"\"");
        Roblocraft.LOGGER.info("[RoblocraftTest] fx evidence={} age={} particles={} frameMs={} layers={}",pending,age,FxSystem.count(),FxSystem.frameMillis,FxSystem.counts());
        if((phase==0||phase==1||phase==10)&&++shot<4)return;
        if(phase==9&&++shot<5)return;
        if(phase==12){var sorted=new ArrayList<>(COSTS);Collections.sort(sorted);Roblocraft.LOGGER.info("[RoblocraftTest] fx benchmark width={} height={} samples={} meanMs={} p95Ms={} maxMs={}",Minecraft.getInstance().getWindow().getWidth(),Minecraft.getInstance().getWindow().getHeight(),sorted.size(),sorted.stream().mapToDouble(Double::doubleValue).average().orElse(0),sorted.get((int)(sorted.size()*.95)),sorted.getLast());}
        if(phase==12&&!GPU_COSTS.isEmpty()){var sorted=new ArrayList<>(GPU_COSTS);Collections.sort(sorted);Roblocraft.LOGGER.info("[RoblocraftTest] fx gpu samples={} meanMs={} p95Ms={} maxMs={}",sorted.size(),sorted.stream().mapToDouble(Double::doubleValue).average().orElse(0),sorted.get((int)(sorted.size()*.95)),sorted.getLast());}
        configured=false;phase++;
        if(phase==15){FxSystem.legacyForceField=false;try{java.nio.file.Files.write(Minecraft.getInstance().gameDirectory.toPath().resolve("logs/fx-frames.csv"),ROWS);}catch(Exception e){throw new RuntimeException(e);}}
    }
    private static final String[] PACKS={"","ComplementaryReimagined_r5.9.3.zip","photon_v1.3b.zip"};
    private static final String[] PACK_NAMES={"off","complementary","photon"};
    private static int pack,mode=1,shaderShot,shaderWait,shaderStuck;
    private static float shaderAge;
    private static boolean packStarted,shaderSpawned,shadersClosed;
    private static void beginShaderPack(){
        if(packStarted)return;
        packStarted=true;shaderAge=0;shaderShot=0;shaderWait=0;shaderStuck=0;shaderSpawned=false;mode=pack==0?4:1;
        FxSystem.clear();FirecraftFx.clear();FxSystem.legacyForceField=false;localShield(false);RobloxCamera.INSTANCE.setView(145,12,24);
        if(pack==0)wall(true);else usePack(PACKS[pack]);
    }
    private static void shaderFrame(){
        if(!packStarted){step=0;return;}
        boolean want=pack>0;
        if(com.roblocraft.client.avatar.VertexLighting.shaderPackInUse()!=want){step=0;if(++shaderStuck>600){check(PACK_NAMES[pack]+"_loaded",false,com.roblocraft.client.avatar.VertexLighting.shaderPackInUse());wall(false);done=true;AutotestResults.finish("fx");}return;}
        shaderStuck=0;
        if(shaderWait<40){shaderWait++;if(mode!=4&&shaderWait==2)wall(false);step=0;return;}
        if(!shaderSpawned){
            shaderSpawned=true;shaderAge=0;FxSystem.clear();
            if(mode==1)FxSystem.attach(EffectDefinitions.forceField(),frame(.5f,-58.8f,.5f));
            else if(mode==2||mode==4)FxSystem.explosion(new ExplosionPayload(new Vec3(.5,-58.7,.5),1.44f));
            else FxSystem.attach(EffectDefinitions.fire(5,9,0xec8b46,0x8b5037),frame(.5f,-59.2f,.5f));
        }
        float target=mode==2?TIMES[Math.min(shaderShot,2)]:mode==4?.3f:2f;
        step=Math.min(1/120f,Math.max(0,target-shaderAge));shaderAge+=step;
    }
    private static void shaderAfter(){
        if(!packStarted||com.roblocraft.client.avatar.VertexLighting.shaderPackInUse()!=(pack>0)||shaderWait<40||!shaderSpawned)return;
        float target=mode==2?TIMES[Math.min(shaderShot,2)]:mode==4?.3f:2f;
        if(shaderAge+1e-6<target)return;
        String label=switch(mode){case 1->"forcefield";case 2->"explosion-"+String.format(Locale.ROOT,"%.2f",shaderAge);case 3->"fire";default->"occlusion";};
        pending="fx-"+PACK_NAMES[pack]+"-"+label+".png";
        if(mode==2&&++shaderShot<3)return;
        shaderSpawned=false;shaderAge=0;shaderShot=0;
        if(mode==4){wall(false);if(++pack>=PACKS.length){stopAfterGrab=true;return;}packStarted=false;return;}
        if(++mode==4){wall(true);shaderWait=0;}
    }
    private static void wall(boolean on){
        var mc=Minecraft.getInstance();var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{
            var level=mc.getSingleplayerServer().getPlayerList().getPlayer(id).serverLevel();
            var stone=net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
            var state=on?stone:net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
            for(int y=-61;y<=-56;y++)for(int z=-2;z<=2;z++){
                var pos=new BlockPos(1,y,z);
                if(!on)level.setBlockAndUpdate(pos,stone);
                level.setBlockAndUpdate(pos,state);
            }
        });
    }
    private static void shadersEnabled(boolean enabled){
        try{var iris=Class.forName("net.irisshaders.iris.Iris");var config=iris.getMethod("getIrisConfig").invoke(null);config.getClass().getMethod("setShadersEnabled",boolean.class).invoke(config,enabled);config.getClass().getMethod("save").invoke(config);iris.getMethod("reload").invoke(null);}catch(ReflectiveOperationException ignored){}
    }
    private static void usePack(String file){
        try{
            var iris=Class.forName("net.irisshaders.iris.Iris");var config=iris.getMethod("getIrisConfig").invoke(null);
            config.getClass().getMethod("setShaderPackName",String.class).invoke(config,file);
            config.getClass().getMethod("setShadersEnabled",boolean.class).invoke(config,true);
            config.getClass().getMethod("save").invoke(config);
            iris.getMethod("reload").invoke(null);
            var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");var instance=api.getMethod("getInstance").invoke(null);
            boolean active=(boolean)api.getMethod("isShaderPackInUse").invoke(instance);
            String name=file.startsWith("Complementary")?"complementary":"photon";
            check(name+"_on",active,active);
        }catch(ReflectiveOperationException e){AutotestResults.fail("fx","shader_capture",e);}
    }
    public static void capture(){if(RUN&&phase>=15)FirecraftAutotest.capture();if(pending==null||phase==16&&com.roblocraft.client.avatar.VertexLighting.shaderPackInUse())return;grab();}
    public static void captureLate(){if(pending==null||!com.roblocraft.client.avatar.VertexLighting.shaderPackInUse())return;grab();}
    private static void grab(){var mc=Minecraft.getInstance();String name=pending;pending=null;Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),m->Roblocraft.LOGGER.info("[RoblocraftTest] fx screenshot={}",m.getString()));if(stopAfterGrab){stopAfterGrab=false;done=true;AutotestResults.finish("fx");}}
}
