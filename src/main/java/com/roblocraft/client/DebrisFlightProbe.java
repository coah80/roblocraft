package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.gear.RobloxExplosion;
import com.roblocraft.parts.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import java.util.*;

final class DebrisFlightProbe {
    private static final class Sample {
        final PhysicsPartEntity part;
        final Vec3 start, velocity;
        final int born;
        double rise, travel, sleep = -1;
        Sample(PhysicsPartEntity p, int tick) {
            part=p; start=p.position(); born=tick;
            velocity=new Vec3(p.body.linearVelocity.x,p.body.linearVelocity.y,p.body.linearVelocity.z);
        }
    }
    private final Map<Integer,Sample> samples=new LinkedHashMap<>();
    private final String name;
    private final ServerLevel level;
    private int tick;
    private long launchTime;
    private final ServerPlayer owner;
    private final int scene;
    private double wholePeak, solverPeak, conversionMs;
    DebrisFlightProbe(ServerLevel level, ServerPlayer owner, int scene) {
        this.level=level; this.owner=owner; this.scene=scene; name=new String[]{"rocket_ground","timebomb_ground","rocket_wall"}[scene];
        level.random.setSeed(1200+scene);
        level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(true,owner.server);
        for(int x=-12;x<=12;x++)for(int z=-6;z<=22;z++)for(int y=-60;y<=-49;y++) {
            var state=y<-56?Blocks.STONE.defaultBlockState():y<-54?Blocks.DIRT.defaultBlockState():y==-54?Blocks.GRASS_BLOCK.defaultBlockState():Blocks.AIR.defaultBlockState();
            if(scene==2&&z>=7&&y>=-54&&y<=-49)state=Blocks.STONE.defaultBlockState();
            level.setBlock(new BlockPos(x,y,z),state,2);
        }
        owner.teleportTo(.5,-53,-3.5);
    }
    void launch() {
        launchTime=level.getGameTime();
        long begin=System.nanoTime();
        Vec3 center=scene==2?new Vec3(.5,-51.5,6.8):new Vec3(.5,-53.9,6.5);
        RobloxExplosion.explode(level,center,scene==1?12:4,scene==1?1000000:500000,owner,false);
        conversionMs=(System.nanoTime()-begin)/1e6;
        sample();
    }
    void sample() {
        if(tick>0){long[] times=owner.server.getTickTimesNanos();wholePeak=Math.max(wholePeak,times[Math.floorMod(owner.server.getTickCount()-1,times.length)]/1e6);solverPeak=Math.max(solverPeak,PhysicsParts.manager(level).milliseconds());}
        for(var p:PhysicsParts.manager(level).parts())if(p.getTags().contains("roblocraft_crater")&&p.born>=launchTime) {
            var s=samples.computeIfAbsent(p.getId(),id->new Sample(p,tick));
            s.rise=Math.max(s.rise,p.getY()-s.start.y);
            s.travel=Math.max(s.travel,Math.hypot(p.getX()-s.start.x,p.getZ()-s.start.z));
            if(p.sleeping()&&s.sleep<0)s.sleep=(tick-s.born)*.05;
        }
        tick++;
    }
    void benchmark() {Roblocraft.LOGGER.info("[DebrisFlight] scene={} BENCHMARK conversionMs={} managerPeakMs={} wholeTickPeakMs={}",name,conversionMs,solverPeak,wholePeak);}
    void finish() {
        benchmark();
        double rise=samples.values().stream().mapToDouble(s->s.rise).average().orElse(0);
        double travel=samples.values().stream().mapToDouble(s->s.travel).average().orElse(0);
        long raised=samples.values().stream().filter(s->s.rise>=1.5).count();
        long sleeping=samples.values().stream().filter(s->s.part.sleeping()).count();
        long slept=samples.values().stream().filter(s->s.sleep>=0).count();
        long awake=samples.values().stream().filter(s->!s.part.isRemoved()&&!s.part.sleeping()).count();
        long embedded=samples.values().stream().filter(s->embedded(s.part)).count();
        double away=samples.values().stream().mapToDouble(s->s.start.z-s.part.getZ()).average().orElse(0);
        for(var s:samples.values())Roblocraft.LOGGER.info("[DebrisFlight] scene={} id={} start={} initialVelocity={} maxRise={} horizontalTravel={} sleepSeconds={} finalVelocity={} finalSpin={}",name,s.part.getId(),s.start,s.velocity,s.rise,s.travel,s.sleep,s.part.body.linearVelocity,s.part.body.angularVelocity);
        Roblocraft.LOGGER.info("[DebrisFlight] scene={} count={} riseMean={} raisedFraction={} travelMean={} awayMean={} sleeping={} embedded={}",name,samples.size(),rise,(double)raised/Math.max(1,samples.size()),travel,away,sleeping,embedded);
        AutotestResults.check("worldfx",name+"_flight",!samples.isEmpty()&&(name.equals("rocket_ground")?rise>=.75&&travel>=.75:name.equals("timebomb_ground")?rise>=3:away>0),"rise="+rise+" raised="+raised+"/"+samples.size()+" travel="+travel+" away="+away);
        AutotestResults.check("worldfx",name+"_rest",!samples.isEmpty()&&awake==0&&slept*20>=samples.size()*19L&&embedded==0,"slept="+slept+"/"+samples.size()+" awake="+awake+" embedded="+embedded);
    }
    private boolean embedded(PhysicsPartEntity p) { return depth(p)>.05; }
    private double depth(PhysicsPartEntity p) {
        double worst=0;
        var bounds=p.getBoundingBox();
        for(var pos:BlockPos.betweenClosed(BlockPos.containing(bounds.minX,bounds.minY,bounds.minZ),BlockPos.containing(bounds.maxX,bounds.maxY,bounds.maxZ)))
            for(var local:level.getBlockState(pos).getCollisionShape(level,pos).toAabbs()) {
                var block=local.move(pos);var center=block.getCenter();
                var delta=new org.joml.Vector3d(center.x-p.getX(),center.y-p.getY(),center.z-p.getZ());
                var half=new org.joml.Vector3d(block.getXsize()/2,block.getYsize()/2,block.getZsize()/2);
                double penetration=Double.POSITIVE_INFINITY;
                var axis=new org.joml.Vector3d();
                for(int i=0;i<15;i++) {
                    if(i<3)axis.set(p.body.axes[i]);else if(i<6)axis.zero().setComponent(i-3,1);
                    else axis.set(p.body.axes[(i-6)/3]).cross(new org.joml.Vector3d().setComponent((i-6)%3,1));
                    if(axis.lengthSquared()<1e-8)continue;axis.normalize();
                    double radius=Math.abs(axis.x)*half.x+Math.abs(axis.y)*half.y+Math.abs(axis.z)*half.z;
                    for(int j=0;j<3;j++)radius+=Math.abs(axis.dot(p.body.axes[j]))*p.body.halfExtents.get(j);
                    penetration=Math.min(penetration,radius-Math.abs(axis.dot(delta)));
                }
                if(penetration>worst)worst=penetration;
            }
        return worst;
    }
}
