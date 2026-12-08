package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.parts.*;
import com.roblocraft.physics.Material;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;

public final class PartsPerformanceProbe {
    public static final boolean ENABLED=System.getProperty("roblocraft.partsPerf")!=null;
    private static final ThreadMXBean ALLOCATION=(ThreadMXBean)ManagementFactory.getThreadMXBean();
    private static final double[] frames=new double[200];
    private static boolean started,ready,finished,screenshot,cleanup;
    private static volatile boolean clean;
    private static double oldScale;
    private static net.minecraft.world.level.GameType oldMode;
    private static Vec3 oldPosition;
    private static volatile boolean spawned;
    private static int ticks,frame,visible,minVisible=1000;
    private static long start,allocated,frameBytes,renderNanos,renderBytes,batchBytes,batchCalls;
    public static long allocated(){return ALLOCATION.getThreadAllocatedBytes(Thread.currentThread().threadId());}
    public static void batched(long bytes){if(ready&&frame>=200&&frame<400){batchCalls++;batchBytes+=bytes;}}
    public static void rendered(long nanos,long bytes){if(com.roblocraft.client.avatar.VertexLighting.shadowPass())return;if(ready&&!finished)visible++;if(ready&&frame>=200&&frame<400){renderNanos+=nanos;renderBytes+=bytes;}}
    public static void clientTick(Minecraft mc){
        if(!started){
            started=true;ALLOCATION.setThreadAllocatedMemoryEnabled(true);
            WorldRenderEvents.START.register(context->{if(!ready||finished)return;visible=0;start=System.nanoTime();allocated=allocated();});
            WorldRenderEvents.END.register(context->{
                if(!ready||finished)return;
                double elapsed=(System.nanoTime()-start)/1e6;long bytes=allocated()-allocated;
                if(frame>=200&&frame<400){frames[frame-200]=elapsed;frameBytes+=bytes;minVisible=Math.min(minVisible,visible);}
                frame++;
                if(frame==400){
                    finished=true;Arrays.sort(frames);double total=0;for(double value:frames)total+=value;
                    Roblocraft.LOGGER.info("[RoblocraftTest] parts-frame label={} count=1000 visibleMin={} meanMs={} p95Ms={} maxMs={} worldBytesPerFrame={} renderNsPerPart={} renderBytesPerPart={}",System.getProperty("roblocraft.partsPerf"),minVisible,total/200,frames[190],frames[199],frameBytes/200.0,renderNanos/200000.0,renderBytes/200000.0);
                    Roblocraft.LOGGER.info("[RoblocraftTest] parts-batch drawsPerFrame={} bytesPerFrame={}",batchCalls/200.0,batchBytes/200.0);
                    AutotestResults.check("parts","visible_thousand_part_fixture",minVisible==1000,minVisible);AutotestResults.finish("parts");
                    screenshot=true;
                }
            });
            var server=mc.getSingleplayerServer();var uuid=mc.player.getUUID();
            server.execute(()->{
                var player=server.getPlayerList().getPlayer(uuid);var level=player.serverLevel();PhysicsParts.manager(level).clear();
                for(int px=-16;px<=16;px++)for(int pz=-16;pz<=24;pz++){var pos=new net.minecraft.core.BlockPos(px,-60,pz);var state=level.getBlockState(pos);if(state.is(com.roblocraft.fire.Firecraft.FIRE)||state.is(com.roblocraft.fire.Firecraft.CAMPFIRE))level.setBlockAndUpdate(pos,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());}
                oldMode=player.gameMode.getGameModeForPlayer();oldPosition=player.position();player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);player.teleportTo(0,-10,-35);((com.roblocraft.gear.GearEffects)player).roblocraft$forceUntil(0);player.setYRot(0);player.setXRot(28);level.setDayTime(6000);level.setWeatherParameters(0,6000,false,false);
                for(int i=0;i<1000;i++){
                    var part=new PhysicsPartEntity(PhysicsParts.TYPE,level);part.setF3x();part.anchored=true;part.setPos((i%32-15.5)*.8,-40,(i/32)*.8+5);
                    part.configure(new Vector3f(.7f),new Quaternionf(),Material.Plastic,0xaaaaaa,null,-1,true);level.addFreshEntity(part);PhysicsParts.manager(level).add(part);
                }
                spawned=true;
            });
        }
        if(spawned&&!ready&&++ticks>=100){ready=true;oldScale=mc.options.entityDistanceScaling().get();mc.options.entityDistanceScaling().set(3.0);mc.player.setYRot(0);mc.player.setXRot(28);com.roblocraft.client.camera.RobloxCamera.INSTANCE.spawn(mc.player);com.roblocraft.client.camera.RobloxCamera.INSTANCE.setView(0,28,0);}
        if(screenshot){screenshot=false;Screenshot.grab(mc.gameDirectory,"parts-frame-"+System.getProperty("roblocraft.partsPerf")+".png",mc.getMainRenderTarget(),message->Roblocraft.LOGGER.info("[RoblocraftTest] screenshot={}",message.getString()));}
        if(finished&&++ticks>=140&&!cleanup){
            cleanup=true;mc.options.entityDistanceScaling().set(oldScale);var uuid=mc.player.getUUID();var server=mc.getSingleplayerServer();
            server.execute(()->{var player=server.getPlayerList().getPlayer(uuid);PhysicsParts.manager(player.serverLevel()).clear();player.setGameMode(oldMode);player.teleportTo(oldPosition.x,oldPosition.y,oldPosition.z);clean=true;});
        }
        if(clean)mc.stop();
    }
}
