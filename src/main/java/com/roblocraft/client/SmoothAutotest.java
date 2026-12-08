package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.avatar.AvatarStatePayload;
import com.roblocraft.client.avatar.*;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.gear.*;
import com.roblocraft.humanoid.HumanoidController.State;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class SmoothAutotest {
    private static final boolean ENABLED=FabricLoader.getInstance().isDevelopmentEnvironment() && Boolean.getBoolean("roblocraft.autotest") && "smooth".equals(System.getProperty("roblocraft.autotest.scenario"));
    private static final Map<String,FrameStepStats> CHANNELS=new TreeMap<>();
    private static final Map<String,Matrix4f> ROOTS=new HashMap<>();
    private static volatile boolean prepared;
    private static boolean started;
    private static int ticks,frames;
    private static RemotePlayer remote;
    private static BufferedWriter trace;
    private static long firstFrame,lastFrame;
    private static double maxRootError;
    private static double fadeDistance=4.45;
    private static int previousCap,lastAnimationTick=Integer.MIN_VALUE,lastAdvances;
    private static boolean previousVsync,previousFollow,previousAutomatic;
    private static float followYaw,manualYaw;
    private static int animationErrors;
    private static double maxFlyFocusError;
    public static boolean running(){return ENABLED;}
    public static double forward(){return ticks>=35&&ticks<125 || ticks>=155&&ticks<235?1:0;}
    public static boolean jump(){return ticks==90;}
    public static boolean arrow(){return ENABLED&&ticks>=35&&ticks<125;}
    private static String phase(){return ticks>=45&&ticks<75?"circle":ticks>=95&&ticks<125?"jump":ticks>=165&&ticks<225?"fly":ticks>=260&&ticks<300?"fade":ticks>=332&&ticks<342?"death":ticks>=345&&ticks<375?"death_settle":"";}
    public static void initialize(){if(ENABLED){WorldRenderEvents.START.register(c->frames++);WorldRenderEvents.END.register(c->frame(c.matrixStack().last().pose(),c.tickCounter().getGameTimeDeltaPartialTick(false)));}}
    public static void beforeCamera(double dt){
        if(!ENABLED)return;
        if(ticks>=155&&ticks<235)RobloxCamera.INSTANCE.rotate(65*dt,30*Math.cos(ticks*.06)*dt);
        if(ticks>=310&&ticks<329)Minecraft.getInstance().player.setPos(Minecraft.getInstance().player.position().add(.5*dt,0,0));
        if(ticks>=245&&ticks<310){fadeDistance-=.15*dt;RobloxCamera.INSTANCE.setView(120,20,fadeDistance);}
    }
    public static void capture(AbstractClientPlayer p,float partial,Matrix4f root,Matrix4f[] joints,float yaw,float pitch,Matrix4f held){
        if(!ENABLED||phase().isEmpty()||VertexLighting.shadowPass())return;
        var mc=Minecraft.getInstance();String prefix=p==mc.player?"local":p==remote?"remote":null;if(prefix==null)return;
        if(p==remote&&ticks>=330)return;
        ROOTS.put(prefix,new Matrix4f(root));
        record(prefix+".root",partial,root.m30(),root.m31(),root.m32());
        record(prefix+".body_yaw",partial,yaw);
        if(prefix.equals("local")&&!AvatarClient.flying(p))record("local.humanoid_turn",partial,yaw);
        if(AvatarClient.flying(p)){record(prefix+".fly_yaw",partial,yaw);record(prefix+".fly_pitch",partial,pitch);}
        for(int i=0;i<6;i++)record(prefix+".joint_"+R6Rig.PARTS[i].replace(' ','_').toLowerCase(Locale.ROOT),partial,values(joints[i]));
        if(held!=null)record(prefix+".held",partial,values(held));
    }
    private static double[] values(Matrix4f m){float[] f=new float[16];m.get(f);double[] v=new double[16];for(int i=0;i<16;i++)v[i]=f[i];return v;}
    private static void record(String channel,float partial,double... value){
        String phase=phase();if(phase.isEmpty())return;
        var mc=Minecraft.getInstance();CHANNELS.computeIfAbsent(channel,k->new FrameStepStats(k.endsWith("yaw")||k.endsWith("pitch")||k.equals("local.humanoid_turn")||k.equals("camera.rotation"))).add(value,mc.player.tickCount,partial,phase);
        try{trace.write(frames+","+mc.player.tickCount+","+partial+","+phase+","+channel+",\""+Arrays.toString(value)+"\"");trace.newLine();}catch(IOException e){throw new UncheckedIOException(e);}
    }
    private static void frame(Matrix4f view,float partial){
        if(!ENABLED||!prepared)return;
        var mc=Minecraft.getInstance();if(mc.player==null)return;
        long now=System.nanoTime();if(firstFrame==0)firstFrame=now;lastFrame=now;
        var camera=mc.gameRenderer.getMainCamera();var pos=camera.getPosition();
        record("camera.position",partial,pos.x,pos.y,pos.z);
        record("camera.rotation",partial,camera.getYRot(),camera.getXRot());
        record("local.transparency",partial,RobloxCamera.INSTANCE.getLocalTransparency());
        int advances=AvatarClient.advances(mc.player);
        if(mc.player.isAlive()&&!phase().isEmpty() && lastAnimationTick!=Integer.MIN_VALUE && (mc.player.tickCount==lastAnimationTick?advances!=lastAdvances:advances-lastAdvances!=mc.player.tickCount-lastAnimationTick)){
            animationErrors++;Roblocraft.LOGGER.info("[RoblocraftTest] smooth animator mismatch tick={} previousTick={} advances={} previousAdvances={}",mc.player.tickCount,lastAnimationTick,advances,lastAdvances);
        }
        lastAnimationTick=mc.player.tickCount;lastAdvances=advances;
        if(RobloxPlayerState.INSTANCE.flying()){
            double pitch=Math.toRadians(AvatarClient.flyPitch(mc.player,partial)),yaw=Math.toRadians(AvatarClient.flyYaw(mc.player,partial)),head=1.5*.36;
            var expected=mc.player.getPosition(partial).add(-Math.sin(yaw)*Math.sin(pitch)*head,4.5*.36+(Math.cos(pitch)-1)*head,Math.cos(yaw)*Math.sin(pitch)*head);
            maxFlyFocusError=Math.max(maxFlyFocusError,expected.distanceTo(RobloxCamera.INSTANCE.probeFocus()));
        }
        if(!mc.player.isAlive())record("camera.death_focus",partial,RobloxCamera.INSTANCE.probeFocus().x,RobloxCamera.INSTANCE.probeFocus().y,RobloxCamera.INSTANCE.probeFocus().z);
        for(var entry:ROOTS.entrySet()){
            var p=entry.getKey().equals("local")?mc.player:remote;
            var relative=p.getPosition(partial).subtract(pos);
            var expected=new Matrix4f(view).translate((float)relative.x,(float)relative.y,(float)relative.z);
            var actual=entry.getValue();double error=Math.sqrt(Math.pow(expected.m30()-actual.m30(),2)+Math.pow(expected.m31()-actual.m31(),2)+Math.pow(expected.m32()-actual.m32(),2));
            maxRootError=Math.max(maxRootError,error);
            record(entry.getKey()+".root_camera_error",partial,error);
        }
        ROOTS.clear();
    }
    private static void check(String name, boolean ok, Object value) { AutotestResults.check("smooth", name, ok, value); }
    public static void tick(Minecraft mc){
        if(!started&&!mc.player.isAlive())return;
        if(!started){
            started=true;frames=0;previousAutomatic=com.roblocraft.client.ui.UiConfig.graphicsAutomatic;com.roblocraft.client.ui.UiConfig.graphicsAutomatic=false;previousFollow=com.roblocraft.client.ui.UiConfig.followCamera;com.roblocraft.client.ui.UiConfig.followCamera=false;previousVsync=mc.options.enableVsync().get();previousCap=mc.options.framerateLimit().get();mc.options.enableVsync().set(false);mc.options.framerateLimit().set(120);mc.getWindow().updateVsync(false);mc.getWindow().setFramerateLimit(120);
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);
            try{trace=Files.newBufferedWriter(mc.gameDirectory.toPath().resolve("logs/smooth-frames.csv"));trace.write("frame,tick,partial,phase,channel,value\n");}catch(IOException e){throw new UncheckedIOException(e);}
            var id=mc.player.getUUID();var server=mc.getSingleplayerServer();server.execute(()->{
                var p=server.getPlayerList().getPlayer(id);var level=p.serverLevel();p.setGameMode(GameType.CREATIVE);p.teleportTo(.5,-60,.5);p.getInventory().clearContent();p.getInventory().setItem(0,new net.minecraft.world.item.ItemStack(GearServer.ITEMS.get(GearKind.SWORD)));p.getInventory().selected=0;p.getAbilities().flying=false;p.onUpdateAbilities();((GearEffects)p).roblocraft$forceUntil(0);
                com.roblocraft.parts.PhysicsParts.manager(level).clear();
                var entities=new ArrayList<net.minecraft.world.entity.Entity>();level.getAllEntities().forEach(entities::add);for(var e:entities)if(e!=p)e.discard();
                for(int x=-25;x<=25;x++)for(int z=-25;z<=25;z++){level.setBlockAndUpdate(new BlockPos(x,-61,z),Blocks.BEDROCK.defaultBlockState());for(int y=-60;y<=-48;y++)level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());}
                level.setDayTime(6000);prepared=true;
            });
        }
        if(!prepared)return;ticks++;
        if(ticks==25){RobloxCamera.INSTANCE.setView(0,20,18);remote=new RemotePlayer(mc.level,new com.mojang.authlib.GameProfile(UUID.fromString("a2a5c1be-3735-4d8f-842d-c47a336a021a"),"coah_probe"));remote.setId(-222);remote.setPos(mc.player.position().add(2,0,2));mc.level.addEntity(remote);remote.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,new net.minecraft.world.item.ItemStack(GearServer.ITEMS.get(GearKind.SWORD)));}
        if(remote!=null&&ticks<330){
            var target=mc.player.position().add(2,0,2);remote.lerpTo(target.x,target.y,target.z,ticks*2,0,3);remote.yBodyRot=ticks*2;
            if(ticks%2==0){var payload=new AvatarStatePayload(remote.getUUID(),(ticks>=145?State.PlatformStanding:State.Running).ordinal(),16,0,0,16,ticks*2,0,"",new float[96],ticks>=145,(float)(30*Math.sin(ticks*.06)));AvatarClient.receive(remote,payload);}
        }
        if(ticks==55||ticks==65||ticks==175||ticks==185)GearClientStateReceive(mc);
        if(ticks==135){mc.player.getAbilities().flying=true;mc.player.onUpdateAbilities();mc.player.setPos(mc.player.getX(),80,mc.player.getZ());mc.player.xo=mc.player.getX();mc.player.yo=mc.player.getY();mc.player.zo=mc.player.getZ();RobloxPlayerState.INSTANCE.resetFly();}
        if(ticks==235){mc.player.getAbilities().flying=false;mc.player.onUpdateAbilities();mc.player.setDeltaMovement(Vec3.ZERO);var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->mc.getSingleplayerServer().getPlayerList().getPlayer(id).teleportTo(.5,-60,.5));}
        if(ticks==240)RobloxCamera.INSTANCE.setView(120,20,4.45);
        if(ticks==245)AvatarClient.animator(mc.player).playEmote("idle_a");
        if(ticks==310){com.roblocraft.client.ui.UiConfig.followCamera=true;RobloxCamera.INSTANCE.setView(0,20,18);followYaw=RobloxCamera.INSTANCE.getYaw();}
        if(ticks==318){check("follow_camera_rotates",Math.abs(net.minecraft.util.Mth.wrapDegrees(RobloxCamera.INSTANCE.getYaw()-followYaw))>.1,RobloxCamera.INSTANCE.getYaw());RobloxCamera.INSTANCE.rotate(30,0);manualYaw=RobloxCamera.INSTANCE.getYaw();}
        if(ticks==328){check("follow_manual_pan_grace",Math.abs(net.minecraft.util.Mth.wrapDegrees(RobloxCamera.INSTANCE.getYaw()-manualYaw))<.01,RobloxCamera.INSTANCE.getYaw());com.roblocraft.client.ui.UiConfig.followCamera=false;}

        if(ticks==330){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);p.setGameMode(GameType.SURVIVAL);((GearEffects)p).roblocraft$forceUntil(0);p.setDeltaMovement(new Vec3(.2,.8,.1));p.hurt(p.damageSources().genericKill(),1000);});}
        if(ticks==70||ticks==210||ticks==285||ticks==360)Screenshot.grab(mc.gameDirectory,"smooth-"+ticks+".png",mc.getMainRenderTarget(),m->{});
        if(ticks==380){
            try{trace.close();}catch(IOException e){throw new UncheckedIOException(e);}
            Map<String,Double> required=new LinkedHashMap<>();
            for(String prefix:List.of("local","remote")){
                required.put(prefix+".root",1.0);required.put(prefix+".body_yaw",15.0);
                required.put(prefix+".fly_yaw",15.0);required.put(prefix+".fly_pitch",15.0);
                required.put(prefix+".held",1.0);required.put(prefix+".root_camera_error",1e-4);
                for(String part:R6Rig.PARTS)required.put(prefix+".joint_"+part.replace(' ','_').toLowerCase(Locale.ROOT),1.0);
            }
            required.put("local.humanoid_turn",15.0);required.put("local.transparency",.02);
            required.put("camera.position",1.0);required.put("camera.rotation",15.0);required.put("camera.death_focus",.05);
            Set<String> moving=Set.of("local.root","local.body_yaw","local.fly_yaw","local.fly_pitch","local.held","local.transparency","remote.root","remote.body_yaw","remote.fly_yaw","remote.fly_pitch","remote.held","camera.position","camera.rotation","camera.death_focus");
            for(var entry:required.entrySet()){
                var stats=CHANNELS.get(entry.getKey());var result=stats==null?null:stats.result();
                check("continuous_"+entry.getKey(),result!=null&&result.frames()>=20&&result.invalid()==0&&result.steps()==0&&result.maxDelta()<=entry.getValue()&&(!moving.contains(entry.getKey())||result.moving()>=20),result);
            }
            double fps=frames/((lastFrame-firstFrame)/1e9);Roblocraft.LOGGER.info("[RoblocraftTest] smooth BENCHMARK frames={} fps={}",frames,fps);
            check("root_camera_alignment",maxRootError<1e-4,maxRootError);
            check("animator_once_per_tick",animationErrors==0,animationErrors);check("fly_focus_alignment",maxFlyFocusError<1e-6,maxFlyFocusError);
            com.roblocraft.client.ui.UiConfig.followCamera=previousFollow;com.roblocraft.client.ui.UiConfig.graphicsAutomatic=previousAutomatic;mc.options.enableVsync().set(previousVsync);mc.options.framerateLimit().set(previousCap);mc.getWindow().updateVsync(previousVsync);mc.getWindow().setFramerateLimit(previousCap);AutotestResults.finish("smooth");

        }
        if(ticks>=450&&mc.player.isAlive())mc.stop();
        if(ticks>=500){AutotestResults.fail("smooth","respawn_timeout",ticks);mc.stop();}
    }
    private static void GearClientStateReceive(Minecraft mc){com.roblocraft.client.gear.GearClientState.receive(new GearStatePayload(mc.player.getId(),GearKind.SWORD.ordinal(),0,mc.level.getGameTime(),2,false));}
}
