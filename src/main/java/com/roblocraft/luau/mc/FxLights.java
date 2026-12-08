package com.roblocraft.luau.mc;

import com.roblocraft.luau.env.FxInstance;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

final class FxLights extends SavedData {
    final Set<Long> saved=new HashSet<>();
    final Map<Integer,Set<BlockPos>> live=new HashMap<>();
    final Map<Long,Integer> uses=new HashMap<>();
    final Map<Integer,Set<BlockPos>> wantedLast=new HashMap<>();
    final Map<Integer,Integer> levelLast=new HashMap<>();
    final Set<net.minecraft.world.level.ChunkPos> pending=new HashSet<>();
    void cleanChunk(ServerLevel l,net.minecraft.world.level.chunk.LevelChunk chunk){pending.add(chunk.getPos());}
    void cleanPending(ServerLevel l){for(var chunk:new ArrayList<>(pending)){if(l.getChunkSource().getChunkNow(chunk.x,chunk.z)==null)continue;pending.remove(chunk);for(long p:new ArrayList<>(saved)){BlockPos pos=BlockPos.of(p);if(pos.getX()>>4!=chunk.x||pos.getZ()>>4!=chunk.z||uses.containsKey(p))continue;if(l.getBlockState(pos).is(Blocks.LIGHT))l.removeBlock(pos,false);saved.remove(p);setDirty();}}}
    static FxLights load(CompoundTag n,HolderLookup.Provider r){FxLights d=new FxLights();for(long p:n.getLongArray("Blocks"))d.saved.add(p);return d;}
    static FxLights get(ServerLevel l){return l.getDataStorage().computeIfAbsent(new Factory<>(FxLights::new,FxLights::load,null),"roblocraft_luau_lights");}
    @Override public CompoundTag save(CompoundTag n,HolderLookup.Provider r){n.putLongArray("Blocks",saved.stream().mapToLong(Long::longValue).toArray());return n;}
    void clean(ServerLevel l){for(long p:new ArrayList<>(saved)){BlockPos pos=BlockPos.of(p);if(!l.hasChunkAt(pos))continue;if(l.getBlockState(pos).is(Blocks.LIGHT))l.removeBlock(pos,false);saved.remove(p);setDirty();}live.clear();uses.clear();wantedLast.clear();levelLast.clear();}
    boolean unused(){return live.isEmpty()&&saved.isEmpty();}
    void link(Set<BlockPos> positions){for(BlockPos p:positions)uses.merge(p.asLong(),1,Integer::sum);}
    void unlink(Set<BlockPos> positions){for(BlockPos p:positions){long key=p.asLong();Integer n=uses.get(key);if(n==null||n<=1)uses.remove(key);else uses.put(key,n-1);}}
    void remove(ServerLevel l,int id){wantedLast.remove(id);levelLast.remove(id);Set<BlockPos> old=live.remove(id);if(old==null)return;unlink(old);for(BlockPos p:old){if(uses.containsKey(p))continue;if(l.getBlockState(p).is(Blocks.LIGHT))l.removeBlock(p,false);saved.remove(p.asLong());}setDirty();}
    void step(ServerLevel l,List<FxInstance> lights){
        cleanPending(l);
        Set<Integer> seen=new HashSet<>();int n=0;
        for(FxInstance f:lights){if(!f.bool("Enabled")||!f.inWorld()||f.part()==null||n++>=8192)continue;seen.add(f.fxId);
            var frame=f.worldFrame();BlockPos center=BlockPos.containing(frame.x*.36,frame.y*.36,frame.z*.36);if(!l.hasChunkAt(center))continue;
            Set<BlockPos> wanted=new HashSet<>();wanted.add(center);
            if(!f.isA("PointLight")){float[] axis=switch(f.text("Face")){case "Right"->new float[]{1,0,0};case "Left"->new float[]{-1,0,0};case "Top"->new float[]{0,1,0};case "Bottom"->new float[]{0,-1,0};case "Back"->new float[]{0,0,1};default->new float[]{0,0,-1};};var d=frame.vectorToWorld(axis[0],axis[1],axis[2]);int reach=Math.min(6,(int)Math.ceil(f.number("Range")*.36));for(int i=1;i<=reach;i++)wanted.add(BlockPos.containing(center.getX()+.5+d[0]*i,center.getY()+.5+d[1]*i,center.getZ()+.5+d[2]*i));}
            if(!f.isA("PointLight")&&f.number("Angle")>0){
                var direction=switch(f.text("Face")){case "Right"->new org.joml.Vector3f(1,0,0);case "Left"->new org.joml.Vector3f(-1,0,0);case "Top"->new org.joml.Vector3f(0,1,0);case "Bottom"->new org.joml.Vector3f(0,-1,0);case "Back"->new org.joml.Vector3f(0,0,1);default->new org.joml.Vector3f(0,0,-1);};
                var u=new org.joml.Vector3f(direction).cross(Math.abs(direction.y)>.9?new org.joml.Vector3f(1,0,0):new org.joml.Vector3f(0,1,0)).normalize();var v=new org.joml.Vector3f(direction).cross(u).normalize();int reach=Math.min(6,(int)Math.ceil(f.number("Range")*.36));double width=Math.min(4,Math.tan(Math.toRadians(f.number("Angle")/2))*reach);
                if(width>=.5)for(var axis:List.of(u,new org.joml.Vector3f(u).negate(),v,new org.joml.Vector3f(v).negate())){var local=new org.joml.Vector3f(direction).mul(reach).fma((float)width,axis);float[] d=frame.vectorToWorld(local.x,local.y,local.z);wanted.add(BlockPos.containing(center.getX()+.5+d[0],center.getY()+.5+d[1],center.getZ()+.5+d[2]));}
            }
            Set<BlockPos> old=wantedLast.get(f.fxId);wantedLast.put(f.fxId,wanted);
            if(!wanted.equals(old))remove(l,f.fxId);
            int level=Math.clamp((int)Math.round(9+3*(Math.min(16,f.number("Range"))-8)/8+Math.log(Math.max(.05,f.number("Brightness")))/Math.log(2)*2),0,15);
            if(f.number("Brightness")<=0||f.number("Range")<=0)level=0;
            if(wanted.equals(old)&&level==levelLast.getOrDefault(f.fxId,-1)&&live.containsKey(f.fxId))continue;
            levelLast.put(f.fxId,level);
            Set<BlockPos> placed=new HashSet<>();
            for(BlockPos p:wanted){if(!l.hasChunkAt(p))continue;boolean ours=saved.contains(p.asLong());if(l.getBlockState(p).isAir()||ours&&l.getBlockState(p).is(Blocks.LIGHT)){l.setBlock(p,Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL,level),3);placed.add(p);saved.add(p.asLong());}}
            Set<BlockPos> previous=live.put(f.fxId,placed);if(previous!=null)unlink(previous);link(placed);setDirty();
        }
        for(int id:new ArrayList<>(live.keySet()))if(!seen.contains(id))remove(l,id);
    }
}
