package com.roblocraft.physics;

import org.joml.Vector3d;
import org.joml.Quaterniond;
import java.lang.Math;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import jdk.jfr.*;

public final class PhysicsEvidence {
    static final String[] SCENES={"drop","stack10","trowel_rocket","scatter50","pile300","crater4","crater12","r6","anchored"};
    static final int TICKS=240;
    static final Path GOLD=Path.of("src/test/resources/physics-golden");
    static final VoxelSource FLOOR=new VoxelSource(){
        final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<List<Voxel>> cells=new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
        public List<Voxel> collisionBoxes(int x,int y,int z){
            if(y!=-1)return List.of();long key=((long)x<<32)^(z&0xffffffffL);List<Voxel> cell=cells.get(key);
            if(cell==null){cell=List.of(new Voxel(new Bounds(x,y,z,x+1,y+1,z+1),Material.Slate));cells.put(key,cell);}return cell;
        }
    };
    static PhysicsWorld awakeScene(int count){
        PhysicsWorld world=new PhysicsWorld(FLOOR);
        for(int i=0;i<count;i++){RigidBox b=new RigidBox(i+1,new Vector3d(i%50*1.5,.35,i/50*1.5),new Vector3d(.7),Material.Brick);b.anchored=count==8000;world.add(b);}
        return world;
    }
    static void forceAwake(PhysicsWorld world){List<RigidBox> bodies=world.bodies();for(int i=0;i<bodies.size();i++)bodies.get(i).wake();}

    static PhysicsWorld scene(String name) {
        Random random=new Random(1212);
        PhysicsWorld world=new PhysicsWorld(FLOOR);
        int count=switch(name){case "stack10"->10;case "trowel_rocket"->12;case "scatter50"->50;case "pile300"->300;case "r6"->6;case "anchored"->14;default->1;};
        if(name.startsWith("crater")) {
            double radius=name.equals("crater4")?4*.36:12*.36;
            Set<String> carved=new HashSet<>();
            var boxes=new ArrayList<RigidBox>();
            Vector3d center=new Vector3d(.5,.1,.5);
            for(int x=-5;x<=5;x++)for(int y=-5;y<=0;y++)for(int z=-5;z<=5;z++) {
                Vector3d pos=new Vector3d(x+.5,y+.5,z+.5);
                if(pos.distanceSquared(center)>radius*radius)continue;
                carved.add(x+","+y+","+z);
                RigidBox b=new RigidBox(boxes.size()+1,pos,new Vector3d(.96),y< -2?Material.Slate:Material.Ground);
                Vector3d dir=new Vector3d(pos).sub(center).normalize();
                double j=(name.equals("crater4")?500000:1000000)*Math.pow(b.radius/.36,2)/4560*.36;
                b.impulse(dir.mul(j),pos);boxes.add(b);
            }
            world=new PhysicsWorld((x,y,z)->y<=0&&!carved.contains(x+","+y+","+z)?List.of(new VoxelSource.Voxel(new Bounds(x,y,z,x+1,y+1,z+1),y< -2?Material.Slate:Material.Ground)):List.of());
            for(var b:boxes)world.add(b);
            return world;
        }
        for(int i=0;i<count;i++) {
            Vector3d size=new Vector3d(1),pos=new Vector3d(.5,5,.5);
            Material material=Material.Plastic;
            switch(name) {
                case "stack10"->{size.set(1.44,.432,.72);pos.set(.5,.216+i*.433,.5);material=Material.Brick;}
                case "trowel_rocket"->{size.set(1.44,.432,.72);pos.set((i%3-1)*1.44,.216+(i/3)*.432,0);}
                case "scatter50"->{size.set(.7);pos.set((i%10)*2,1+(i/10)*1.1,(i/10)*2);material=Material.Brick;}
                case "pile300"->{size.set(.7);pos.set((i%10)*.72,.35+(i/100)*.72,(i/10%10)*.72);material=Material.Brick;}
                case "r6"->{size.set(i==0?.72:i==1?.72:.36,i==0?.36:.72,.36);pos.set(i<2?0:i%2==0?-.55:.55, i==0?2.7:i<4?2.1:1.3,0);}
                case "anchored"->{size.set(1.44,.432,.72);pos.set((i%4)*1.44,.216+(i/4)*.433,0);}
            }
            RigidBox b=new RigidBox(i+1,pos,size,material);
            if(name.equals("scatter50")) {
                b.orientation.rotateXYZ(random.nextDouble(),random.nextDouble(),random.nextDouble());b.refresh();
                b.linearVelocity.set(random.nextDouble()*8-4,4+random.nextDouble()*5,random.nextDouble()*8-4);
                b.angularVelocity.set(random.nextDouble()*5,random.nextDouble()*5,random.nextDouble()*5);
            }
            if(name.equals("r6")){b.linearVelocity.set(2,1,0);b.angularVelocity.set(random.nextDouble()*4-2,random.nextDouble()*4-2,random.nextDouble()*4-2);}
            if(name.equals("anchored")&&i<8)b.anchored=true;
            world.add(b);
        }
        if(name.equals("trowel_rocket")) {
            world.markExplosion(world.bodies());
            for(var b:world.bodies()) {
                Vector3d dir=new Vector3d(b.position).sub(0,1,-1).normalize();
                double j=500000*Math.pow(b.radius/.36,2)/4560*.36;
                world.applyImpulse(b,dir.mul(j),b.position);
            }
        }
        return world;
    }
    static double[] state(RigidBox b) {
        return new double[]{b.position.x,b.position.y,b.position.z,b.orientation.x,b.orientation.y,b.orientation.z,b.orientation.w,b.linearVelocity.x,b.linearVelocity.y,b.linearVelocity.z,b.angularVelocity.x,b.angularVelocity.y,b.angularVelocity.z};
    }
    static void capture() throws IOException {
        Files.createDirectories(GOLD);
        for(String name:SCENES) {
            var world=scene(name);
            Path path=GOLD.resolve(name+".bin.gz");
            if(Files.exists(path))throw new IOException("Refusing to overwrite golden trace "+path);
            try(var out=new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(path)))) {
                out.writeUTF("legacy2016:fixed seed1212:dt0.05:12 world steps");out.writeInt(TICKS);out.writeInt(world.bodies().size());
                for(int tick=0;tick<TICKS;tick++) {
                    world.tick();
                    for(var b:world.bodies()){for(double value:state(b))out.writeDouble(value);out.writeBoolean(b.sleeping);}
                }
            }
            System.out.println("CAPTURE "+name+" bodies="+world.bodies().size()+" sleeping="+world.sleepingCount());
        }
    }
    static void benchmark(String label) throws IOException {
        Files.createDirectories(Path.of("build/physics-perf"));
        try(var recording=new Recording(Configuration.getConfiguration("profile"))) {
            recording.start();
            try(var out=new PrintWriter(Files.newBufferedWriter(Path.of("build/physics-perf/"+label+"-bench.csv")))) {
                out.println("workload,mean_ms,p95_ms,max_ms,collision_ms,velocity_ms,position_ms,sleep_ms");
                for(int count:new int[]{300,1000,2000,8000}) {
                    var world=awakeScene(count);
                    var measured=new ArrayList<Double>();
                    double[] phases=new double[4];
                    for(int tick=0;tick<400;tick++) {
                        if(count!=8000)forceAwake(world);
                        world.tick();
                        if(tick>=200){measured.add(world.milliseconds());String[] tokens=world.profile().split(" ");for(int i=0;i<4;i++)phases[i]+=Double.parseDouble(tokens[i].split("=")[1])/200;}
                    }
                    measured.sort(Double::compare);
                    String row=count+","+measured.stream().mapToDouble(Double::doubleValue).average().orElseThrow()+","+measured.get(190)+","+measured.getLast()+","+phases[0]+","+phases[1]+","+phases[2]+","+phases[3];
                    out.println(row);System.out.println("BENCH "+row);
                }
                for(String name:new String[]{"pile300","crater4","crater12"}) {
                    for(int round=0;round<2;round++) {
                        var world=scene(name);var times=new ArrayList<Double>();
                        for(int tick=0;tick<160;tick++){world.tick();times.add(world.milliseconds());}
                        if(round==1){times.sort(Double::compare);String row=name+","+times.stream().mapToDouble(Double::doubleValue).average().orElseThrow()+","+times.get(152)+","+times.getLast()+",0,0,0,0";out.println(row);System.out.println("BENCH "+row);}
                    }
                }
            }
            recording.stop();recording.dump(Path.of("build/physics-perf/"+label+".jfr"));
        } catch(java.text.ParseException e){throw new IOException(e);}
    }
    public static void main(String[] args) throws Exception {
        if(args[0].equals("capture"))capture();else benchmark(args[0]);
    }
}
