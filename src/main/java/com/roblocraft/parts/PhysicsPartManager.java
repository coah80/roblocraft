package com.roblocraft.parts;

import com.roblocraft.physics.PhysicsWorld;

import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import com.roblocraft.f3x.F3xJoints;
import net.minecraft.nbt.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;

public final class PhysicsPartManager {
    private final ServerLevel level;
    private final LevelVoxelSource voxels;
    public final PhysicsWorld world;
    private final com.roblocraft.netown.PartOwnership ownership;
    private final it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<PhysicsPartEntity> parts=new it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<>();
    private final it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<PhysicsPartEntity> simulated=new it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<>();
    private final ArrayList<PhysicsPartEntity> simulationList=new ArrayList<>();
    private final ArrayList<LivingEntity> living=new ArrayList<>();
    private final ArrayList<LivingEntity> activeLiving=new ArrayList<>();
    private final it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<net.minecraft.world.entity.Entity> nonParts=new it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap<>();
    void addNonPart(net.minecraft.world.entity.Entity entity){nonParts.put(entity.getId(),entity);}
    void removeNonPart(net.minecraft.world.entity.Entity entity){nonParts.remove(entity.getId());}
    public Iterable<net.minecraft.world.entity.Entity> spawningEntities(){return nonParts.values();}
    private final Map<UUID,PhysicsPartEntity> byUuid=new HashMap<>();
    private final Map<UUID,ListTag> weldMetadata=new HashMap<>();
    private static final class Disconnects extends SavedData {
        final Map<UUID,Set<UUID>> pending=new HashMap<>();
        static Disconnects load(CompoundTag tag,HolderLookup.Provider registries){
            var result=new Disconnects();for(var entry:tag.getList("Edges",Tag.TAG_COMPOUND)){var edge=(CompoundTag)entry;if(edge.hasUUID("Part")&&edge.hasUUID("Peer"))result.pending.computeIfAbsent(edge.getUUID("Part"),id->new HashSet<>()).add(edge.getUUID("Peer"));}return result;
        }
        @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries){
            var edges=new ListTag();pending.forEach((part,peers)->peers.forEach(peer->{var edge=new CompoundTag();edge.putUUID("Part",part);edge.putUUID("Peer",peer);edges.add(edge);}));tag.put("Edges",edges);return tag;
        }
    }
    private Disconnects disconnects;
    public int scriptAnchoredCap;
    private Disconnects disconnects(){if(disconnects==null)disconnects=level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Disconnects::new,Disconnects::load,DataFixTypes.LEVEL),"roblocraft_f3x_disconnects");return disconnects;}
    private final PartPoseSender sender=new PartPoseSender();
    private final Collection<PhysicsPartEntity> partView=Collections.unmodifiableCollection(parts.values());
    public PartPoseSender sender(){return sender;}
    public com.roblocraft.netown.PartOwnership ownership(){return ownership;}
    public PhysicsPartEntity part(int id){return parts.get(id);}
    void addLiving(LivingEntity entity){if(!living.contains(entity))living.add(entity);}
    void removeLiving(LivingEntity entity){living.remove(entity);}
    private final ArrayList<PhysicsPartEntity> loose=new ArrayList<>(),late=new ArrayList<>();
    private void detach(PhysicsPartEntity p,boolean detach){
        if(detach==p.tickDetached)return;
        var ticks=((com.roblocraft.mixin.PartServerTickAccess)level).roblocraft$partTicks();
        if(detach)ticks.remove(p);else ticks.add(p);
        p.tickDetached=detach;
    }
    public List<PhysicsPartEntity> loose(){return loose;}
    private void simulate(PhysicsPartEntity entity){if(!simulated.containsKey(entity.getId())){simulated.put(entity.getId(),entity);entity.simSlot=simulationList.size();simulationList.add(entity);if(!entity.anchored)loose.add(entity);}}
    private void unsimulate(PhysicsPartEntity entity){
        if(simulated.remove(entity.getId())==null)return;
        int slot=entity.simSlot,last=simulationList.size()-1;
        if(slot<0||slot>last||simulationList.get(slot)!=entity){simulationList.remove(entity);for(int i=0;i<simulationList.size();i++)simulationList.get(i).simSlot=i;return;}
        PhysicsPartEntity moved=simulationList.remove(last);
        if(slot!=last){simulationList.set(slot,moved);moved.simSlot=slot;}
    }
    private double milliseconds;
    private com.roblocraft.physics.AsyncPartWorld async;
    private final PartVoxelSnapshot snapshots;
    private PartVoxelSnapshot.Snapshot submittedSnapshot;
    private long asyncBlockedUntil;
    private static final boolean ASYNC=!Boolean.getBoolean("roblocraft.physics.noasync");
    private static final boolean IDLE=!Boolean.getBoolean("roblocraft.physics.noIdleManager");
    private static final boolean SLEEP_CACHE=!Boolean.getBoolean("roblocraft.physics.noSleepCache");
    private final SleepingParts sleepingParts;
    public void collectStep(){
        if(async==null)return;
        async.await();
        if(submittedSnapshot!=null&&(submittedSnapshot.incomplete||submittedSnapshot.epoch!=voxels.changeEpoch())){async.discardStep();stopStep();submittedSnapshot=null;asyncBlockedUntil=level.getGameTime()+20;world.tick();publishPoses();com.roblocraft.Roblocraft.LOGGER.warn("Physics voxel snapshot became stale; using the main-thread step");return;}
        async.collect();
        publishPoses();
    }
    private void publishPoses(){
        for(int i=0;i<simulationList.size();i++){var p=simulationList.get(i);var b=p.body;if(!p.isRemoved()&&!p.anchored&&(p.getX()!=b.position.x||p.getY()!=b.position.y||p.getZ()!=b.position.z||p.sleeping()!=b.sleeping||b.angularVelocity.lengthSquared()>0))p.syncBody();}
    }
    public void stopStep(){if(async!=null){async.close();async=null;}}
    public void close(){stopStep();world.close();}
    private long filterTime;
    private int jointEditDepth;
    private boolean jointsDirty;
    public void beginJointEdit(){jointEditDepth++;}
    public void endJointEdit(){if(jointEditDepth<=0)throw new IllegalStateException("No joint edit in progress");if(--jointEditDepth==0&&jointsDirty)refreshJoints();}


    PhysicsPartManager(ServerLevel level) {
        this.level = level;
        voxels = new LevelVoxelSource(level);
        snapshots = new PartVoxelSnapshot(level,voxels);
        world = new PhysicsWorld(voxels);
        world.paced = true;
        sleepingParts=new SleepingParts(level,world,voxels,simulationList);
        sender.activity(world::changed);
        ownership = new com.roblocraft.netown.PartOwnership(this, level);
        world.pairFilter=(a,b)->!(a.crater&&b.crater&&filterTime-Math.max(a.born,b.born)<10);
    }

    public Collection<PhysicsPartEntity> parts() {
        return partView;
    }

    public double milliseconds() {
        return milliseconds;
    }

    public void add(PhysicsPartEntity entity) {
        if (entity.isRemoved()) return;
        if (parts.containsKey(entity.getId())) {
            if(entity.managedAnchored!=entity.anchored)world.dirtyCompounds();
            entity.managed = true;entity.managedAnchored = entity.anchored;
            entity.body.anchored = entity.anchored;
            if(entity.anchored&&entity.f3x())unsimulate(entity);
            else simulate(entity);
            return;
        }
        entity.attach();
        entity.body.frozen=false;
        entity.netown.switchAfter=level.getGameTime()+com.roblocraft.netown.NetOwn.SWITCH_DELAY_TICKS;
        parts.put(entity.getId(), entity);
        LargeParts.update(entity);
        entity.managed = true;entity.managedAnchored = entity.anchored;
        counted(entity,1);
        byUuid.put(entity.getUUID(),entity);
        Set<UUID> pending=disconnects().pending.remove(entity.getUUID());
        if(pending!=null){for(UUID peer:pending)F3xJoints.disconnect(entity,peer);disconnects().setDirty();}
        ListTag edges=F3xJoints.links(entity);if(!edges.isEmpty())weldMetadata.put(entity.getUUID(),edges.copy());
        if(!entity.anchored||!entity.f3x())simulate(entity);
        world.add(entity.body);
        if(!weldMetadata.isEmpty())refreshJoints();
    }

    public void remove(PhysicsPartEntity p) {
        if(parts.get(p.getId())!=p)return;
        LargeParts.remove(p);
        ownership.forget(p);
        if(p.isRemoved()&&p.getRemovalReason()!=null&&p.getRemovalReason().shouldDestroy())breakJoints(List.of(p));
        p.craterQuietTicks=0;
        parts.remove(p.getId());
        p.tickDetached=false;
        p.managed = false;
        counted(p,-1);
        byUuid.remove(p.getUUID());weldMetadata.remove(p.getUUID());
        unsimulate(p);
        if (p.body != null){if(p.isRemoved()&&p.getRemovalReason()!=null&&p.getRemovalReason().shouldDestroy())world.discard(p.body);else world.remove(p.body);}
        if(!weldMetadata.isEmpty())refreshJoints();
    }

    public void refreshJoints(){
        if(jointEditDepth>0){jointsDirty=true;return;}jointsDirty=false;
        world.beginJointEdit();
        try {
        world.clearJoints();weldMetadata.clear();
        for(var p:parts.values()){ListTag edges=F3xJoints.links(p);if(!edges.isEmpty())weldMetadata.put(p.getUUID(),edges.copy());p.body.jointIncomplete=false;}
        for(var entry:weldMetadata.entrySet()){
            PhysicsPartEntity p=byUuid.get(entry.getKey());ListTag edges=entry.getValue();
            for(int i=0;i<edges.size();i++){
                CompoundTag edge=edges.getCompound(i);if(!edge.hasUUID("Peer"))continue;
                PhysicsPartEntity peer=byUuid.get(edge.getUUID("Peer"));
                if(peer==null){p.body.jointIncomplete=true;continue;}
                ListTag reverse=weldMetadata.get(peer.getUUID());boolean reciprocal=false;
                if(reverse!=null)for(int j=0;j<reverse.size();j++){var back=reverse.getCompound(j);if(back.hasUUID("Peer")&&back.getUUID("Peer").equals(p.getUUID())){reciprocal=true;break;}}
                if(reciprocal&&p.getUUID().compareTo(peer.getUUID())<0){
                    var offset=new org.joml.Vector3d(edge.getDouble("X"),edge.getDouble("Y"),edge.getDouble("Z")).mul(.36);
                    var rotation=new org.joml.Quaterniond(edge.getDouble("QX"),edge.getDouble("QY"),edge.getDouble("QZ"),edge.getDouble("QW"));
                    if(offset.isFinite()&&Double.isFinite(rotation.lengthSquared())&&rotation.lengthSquared()>1e-12)world.weld(p.body,peer.body,offset,rotation);
                }
            }
        }
        } finally { world.endJointEdit(); }
    }

    public void breakJoints(Collection<PhysicsPartEntity> affected){
        for(var p:affected)if(p.body!=null)world.breakJoints(p.body);
        if(affected.isEmpty()||weldMetadata.isEmpty())return;
        Set<UUID> selected=new HashSet<>();for(var p:affected)selected.add(p.getUUID());
        boolean changed=false;
        for(var p:affected){ListTag edges=F3xJoints.links(p);for(int i=0;i<edges.size();i++){
            var edge=edges.getCompound(i);if(!edge.hasUUID("Peer"))continue;UUID id=edge.getUUID("Peer");var peer=byUuid.get(id);
            if(peer==null){disconnects().pending.computeIfAbsent(id,key->new HashSet<>()).add(p.getUUID());disconnects().setDirty();}
            else F3xJoints.disconnect(peer,p.getUUID());changed=true;
        }if(!edges.isEmpty()){var building=p.building().copy();building.remove("Welds");p.setBuilding(building);changed=true;}}
        for(var p:parts.values())if(!selected.contains(p.getUUID())){ListTag edges=F3xJoints.links(p);for(int i=0;i<edges.size();i++){var edge=edges.getCompound(i);if(edge.hasUUID("Peer")&&selected.contains(edge.getUUID("Peer"))){F3xJoints.disconnect(p,edge.getUUID("Peer"));changed=true;}}}
        if(changed)refreshJoints();
    }

    private long countTick=Long.MIN_VALUE;
    private int dynamicParts,anchoredParts,scriptAnchored;
    private void recount(){
        long now=level.getGameTime();
        if(countTick==now)return;
        int dynamic=0,anchored=0,scriptAnch=0;
        for(PhysicsPartEntity p:parts.values()){
            boolean pooled=p.anchored&&(p.f3x()||p.scriptOwned&&scriptAnchoredCap>0);
            if(!pooled)dynamic++;
            if(p.anchored)anchored++;
            if(p.anchored&&p.scriptOwned&&!p.f3x())scriptAnch++;
        }
        dynamicParts=dynamic;anchoredParts=anchored;scriptAnchored=scriptAnch;countTick=now;
    }
    private void counted(PhysicsPartEntity p,int delta){if(countTick==level.getGameTime()){boolean pooled=p.anchored&&(p.f3x()||p.scriptOwned&&scriptAnchoredCap>0);if(!pooled)dynamicParts+=delta;if(p.anchored)anchoredParts+=delta;if(p.anchored&&p.scriptOwned&&!p.f3x())scriptAnchored+=delta;}}
    private int scriptAnchoredCount(){recount();return scriptAnchored;}

    private int anchoredCount() {
        recount();
        return anchoredParts;
    }

    private boolean limitWarned;
    public long dynamicCount() {
        world.ensureCompounds();
        var assemblies=new IdentityHashMap<com.roblocraft.physics.RigidBox,boolean[]>();
        for(var p:parts.values())if(p.body!=null){var state=assemblies.computeIfAbsent(p.body.assemblyBody(),k->new boolean[2]);state[0]|=p.anchored;state[1]|=p.body.limitFrozen;}
        long count=0;for(var state:assemblies.values())if(!state[0]&&!state[1])count++;
        return count;
    }

    private int limitCheckedParts=-1;

    public void enforceLimit() {
        world.ensureCompounds();
        if(parts.size()==limitCheckedParts&&level.getGameTime()%20!=0)return;
        limitCheckedParts=parts.size();
        var assemblies=new LinkedHashMap<com.roblocraft.physics.RigidBox,ArrayList<PhysicsPartEntity>>();
        for(var p:parts.values())if(p.body!=null&&!p.body.importPending)assemblies.computeIfAbsent(p.body.assemblyBody(),k->new ArrayList<>()).add(p);
        int count=0;
        for(var entry:assemblies.entrySet()){
            var body=entry.getKey();var members=entry.getValue();
            boolean grounded=false;for(var p:members)grounded|=p.anchored;
            boolean frozen=!grounded&&count++>=PhysicsLimit.get(),wake=false;
            for(var p:members){
                if(p.body.limitFrozen!=frozen){p.body.limitFrozen=frozen;p.body.frozen=frozen;wake|=!frozen;world.changed();}
                if(frozen&&p.remoteOwned())ownership.freeze(p);
            }
            body.limitFrozen=frozen;body.frozen=frozen;
            if(wake)body.wake();
            if(frozen&&!limitWarned){limitWarned=true;com.roblocraft.Roblocraft.LOGGER.warn("Physics part limit reached; extra assemblies stay frozen");}
        }
    }

    public boolean makeRoom() { return true; }

    public void clear() {
        for (PhysicsPartEntity p : List.copyOf(parts.values())) {
            p.discard();
            remove(p);
        }
        parts.clear();byUuid.clear();weldMetadata.clear();
        simulated.clear();simulationList.clear();loose.clear();late.clear();countTick=Long.MIN_VALUE;
    }

    public void tick() {
        long start = System.nanoTime();
        enforceLimit();
        if (simulated.isEmpty()) {
            world.idleTick();
            sender.flush((int)level.getGameTime());
            milliseconds = (System.nanoTime() - start) / 1e6;
            return;
        }
        long t0=System.nanoTime();
        if(SLEEP_CACHE&&sleepingParts.ready(living)){
            ownership.tick(level.getGameTime());
            if(ownership.remoteCount()==0&&sleepingParts.current()){
                sleepingParts.tick();if(async!=null)async.idle();sender.flush((int)level.getGameTime());ownership.relay(level.getGameTime());milliseconds=(System.nanoTime()-start)/1e6;return;
            }
        }
        for(int i=simulationList.size()-1;i>=0;i--){var p=simulationList.get(i);if(p.tickDetached&&!p.isRemoved()){p.tickCount++;if(!p.idleAnchored()&&(p.lifetime>=0||!p.body.sleeping||!p.managed||p.managedAnchored!=p.anchored||p.getY()<level.getMinBuildHeight()-64))p.tick();}}
        for(int i=simulationList.size()-1;i>=0;i--)if(simulationList.get(i).isRemoved())remove(simulationList.get(i));
        voxels.clear();
        ownership.tick(level.getGameTime());
        filterTime=level.getGameTime();
        activeLiving.clear();
        for(int i=0;i<living.size();i++){var entity=living.get(i);if(entity.isAlive()&&!entity.isSpectator()&&!com.roblocraft.luau.mc.LuauServer.seated(entity))activeLiving.add(entity);}
        boolean anyLiving=!activeLiving.isEmpty();
        boolean idleStepped=false;
        if(IDLE&&!anyLiving&&simulationList.size()>800){
            boolean settled=true;
            for(int i=0;i<simulationList.size();i++){var p=simulationList.get(i);if(!p.tickDetached||!p.managed||p.managedAnchored!=p.anchored||p.isPassenger()||!p.getPassengers().isEmpty()||!p.sleepSettled()){settled=false;break;}}
            if(settled){
                world.tick();idleStepped=true;
                if(async!=null)async.idle();
                if(world.allAsleep()){sender.flush((int)level.getGameTime());ownership.relay(level.getGameTime());if(SLEEP_CACHE)sleepingParts.prime();milliseconds=(System.nanoTime()-start)/1e6;return;}
            }
        }
        loose.clear();late.clear();
        for(int i=0;i<simulationList.size();i++){
            PhysicsPartEntity p=simulationList.get(i);
            boolean settled=p.settledNow=p.sleepSettled();
            var body=p.body;
            if(!settled){boolean held=p.anchored||p.remoteOwned();if(body.anchored!=held)body.anchored=held;if(body.crater!=p.crater)body.crater=p.crater;if(body.born!=p.born)body.born=p.born;}
            if(!p.anchored)loose.add(p);
            if(p.anchored&&p.managedAnchored){detach(p,PartsTickPolicy.SERVER&&!p.isPassenger()&&p.getPassengers().isEmpty());p.unsettle();}
            else late.add(p);
            if(!anyLiving||p.anchored||body.anchored)continue;
            var box=p.getBoundingBox();boolean checked=false;
            for(int j=0;j<activeLiving.size();j++){
                LivingEntity entity=activeLiving.get(j);var other=entity.getBoundingBox();
                if(other.maxX<=box.minX-.03||other.minX>=box.maxX+.03||other.maxY<=box.minY-.03||other.minY>=box.maxY+.03||other.maxZ<=box.minZ-.03||other.minZ>=box.maxZ+.03)continue;
                if(!checked){if(!p.canCollide()||!voxels.loaded(p.getX(),p.getZ()))break;checked=true;}
                double x=entity.getX()-p.getX(),z=entity.getZ()-p.getZ(),horizontal=Math.hypot(x,z);if(horizontal<.01)continue;Vec3 velocity=entity.getDeltaMovement();
                if(velocity.horizontalDistanceSqr()>.0004)world.applyImpulse(p.body,velocity.x*p.body.mass*4,0,velocity.z*p.body.mass*4,p.getX(),p.getY(),p.getZ());
                double speed=p.body.linearVelocity.length();if(speed>1){double amount=Math.min(.3,speed*.015);entity.push(x/horizontal*amount,.03,z/horizontal*amount);}
            }
        }
        long t1=System.nanoTime();
        if(idleStepped){}
        else if(world.allAsleep()){world.tick();if(async!=null)async.idle();}
        else if(ASYNC&&level.getGameTime()>=asyncBlockedUntil&&simulationList.size()>800&&!world.hasConstraints()){
            if(async==null)async=new com.roblocraft.physics.AsyncPartWorld(world);
            submittedSnapshot=snapshots.capture(world.bodies());
            async.submit(submittedSnapshot,level.getGameTime());
        }else if(async!=null&&!world.hasConstraints())async.synchronous(voxels,level.getGameTime());
        else {if(async!=null)stopStep();world.tick();}
        long t2=System.nanoTime();
        for(int i=0;i<late.size();i++){
            PhysicsPartEntity p=late.get(i);
            detach(p,PartsTickPolicy.SERVER&&(p.body.sleeping||p.anchored&&p.managedAnchored)&&!p.isPassenger()&&p.getPassengers().isEmpty());
            if(p.anchored){p.unsettle();continue;}
            if(p.settledNow&&p.body.sleeping)continue;
            if(p.sleepSettled())continue;
            if(p.remoteOwned()){p.syncBody();continue;}
            if(p.crater&&!p.body.frozen&&!p.body.sleeping&&level.getGameTime()-p.born>=100&&p.body.linearVelocity.length()<.03&&p.body.angularVelocity.length()*p.body.radius<.03){if(++p.craterQuietTicks>=20)world.settle(p.body);}else p.craterQuietTicks=0;
            p.syncBody();
            if(p.needsSync()&&!p.body.frozen)sender.offer(p,(int)level.getGameTime());
        }
        long t3=System.nanoTime();
        sender.flush((int)level.getGameTime());
        ownership.relay(level.getGameTime());
        if(SLEEP_CACHE&&world.allAsleep())sleepingParts.prime();
        milliseconds = (System.nanoTime() - start) / 1e6;
        if(PhysicsWorld.TRACE&&simulationList.size()>=8)com.roblocraft.Roblocraft.LOGGER.info("[PhysicsTrace] t={} total={} entities={} living={} pre={} world={} sync={} send={} | {}",level.getGameTime(),String.format("%.2f",milliseconds),simulationList.size(),living.size(),String.format("%.2f",(t1-t0)/1e6),String.format("%.2f",(t2-t1)/1e6),String.format("%.2f",(t3-t2)/1e6),String.format("%.2f",(System.nanoTime()-t3)/1e6),world.trace());
    }
}
