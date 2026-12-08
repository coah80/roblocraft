package com.roblocraft.luau.mc;

import com.roblocraft.luau.env.BasePart;
import com.roblocraft.luau.env.RbxEnv;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.parts.PhysicsParts;
import com.roblocraft.physics.Material;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class McHost implements RbxEnv.Host {
    static final double STUD = 0.36;
    @Override public void toolEquipped(com.roblocraft.luau.env.BackpackItem tool,com.roblocraft.luau.env.Player player,boolean equipped){ToolBridge.equipped(tool,player,equipped);}
    @Override public void toolAction(com.roblocraft.luau.env.BackpackItem tool,int action){ToolBridge.action(tool,action);}
    @Override public void toolFrame(com.roblocraft.luau.env.Tool tool,com.roblocraft.luau.env.Player player){ToolBridge.frame(tool,player);}
    @Override public void toolAnimation(com.roblocraft.luau.env.Tool tool,com.roblocraft.luau.env.Player player,String name){ToolBridge.animation(tool,player,name);}
    @Override public void toolDropped(com.roblocraft.luau.env.Tool tool,com.roblocraft.luau.env.Player player){ToolBridge.dropped(tool,player);}
    static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> TERRAIN_PREFETCH =
        net.minecraft.server.level.TicketType.create("roblocraft_terrain_prefetch", java.util.Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong));
    final ArrayList<net.minecraft.world.level.ChunkPos> prefetched = new ArrayList<>();
    static final int TERRAIN_HELD_COLUMNS = 12288, TERRAIN_LIGHT_SECTIONS = 65536, TERRAIN_LIGHT_TILE = 3;
    final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<long[]> terrainLight = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
    java.util.concurrent.CompletableFuture<?> terrainLightBatch;
    static final int MAX_SCRIPT_PARTS = com.roblocraft.luau.env.RbxEnv.MAX_SCRIPT_PARTS;
    static final double WORLD_LIMIT = 2.9e7;
    static final double SPEED_LIMIT = 4096;

    final ServerLevel level;
    final IdentityHashMap<BasePart, PhysicsPartEntity> entities = new IdentityHashMap<>();
    private final it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<BasePart> byEntity = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();
    private final ArrayList<PhysicsPartEntity> untracked = new ArrayList<>();
    RbxEnv env;
    final FxSync fx;
    final NpcSim npcs;
    final ArrayList<BasePart> dormant = new ArrayList<>();
    int dormantTicks;
    public int anchoredCap;
    int anchoredParts;

    McHost(ServerLevel level) {
        this.level = level;
        fx = new FxSync(this);
        npcs = new NpcSim(this);
    }

    @Override
    public void collectRoots(Collection<Object> out) {}

    @Override
    public void shutdown(RbxEnv env) {
        gravityChanged(196.2);
        fx.close();
        for (PhysicsPartEntity e : new ArrayList<>(entities.values())) {
            if (!e.isRemoved()) e.discard();
            PhysicsParts.manager(level).remove(e);
        }
        entities.clear();
        byEntity.clear();
        dormant.clear();
        while(!terrainLight.isEmpty())sendTerrainLight();
        terrainPrefetchDone();
    }

    static Material material(String name) {
        try {
            return Material.valueOf(name);
        } catch (IllegalArgumentException e) {
            return Material.Plastic;
        }
    }

    static Quaternionf rotation(RbxCFrame c) {
        float[] q = c.quaternion();
        return new Quaternionf(q[0], q[1], q[2], q[3]);
    }

    static double bound(double blocks) {
        if (!(blocks == blocks)) return 0;
        return Math.max(-WORLD_LIMIT, Math.min(WORLD_LIMIT, blocks));
    }

    static double speed(double v) {
        if (!(v == v)) return 0;
        return Math.max(-SPEED_LIMIT, Math.min(SPEED_LIMIT, v));
    }

    void claim(PhysicsPartEntity e) {
        PhysicsParts.manager(level).ownership().claim(e);
    }

    Vector3f sizeBlocks(BasePart p) {
        float x = (float) (p.sx * STUD), y = (float) (p.sy * STUD), z = (float) (p.sz * STUD);
        return new Vector3f(x, y, z);
    }

    static boolean npcRigPart(BasePart part) {
        for (com.roblocraft.luau.env.Instance a = part.parent(); a != null; a = a.parent()) {
            if (a.isA("Model")) {
                for (var child : a.children()) if (child instanceof com.roblocraft.luau.env.Humanoid) return true;
            }
        }
        return false;
    }

    @Override
    public void partAdded(BasePart part) {
        if (part instanceof com.roblocraft.luau.env.Terrain || part.characterOwner != null || entities.containsKey(part)) return;
        boolean rigAnchored = npcRigPart(part);
        boolean pooled = anchoredCap > 0 && (part.anchored || rigAnchored);
        int cap = pooled ? anchoredCap : MAX_SCRIPT_PARTS;
        int count = pooled ? anchoredParts : anchoredCap > 0 ? entities.size() - anchoredParts : entities.size();
        if (count >= cap) {
            env.skippedScriptParts++;
            if (!env.deferPartLimitWarning && !env.partLimitAnnounced) {
                env.partLimitAnnounced = true;
                env.output.warn("Script part limit (" + cap + ") reached; extra parts are skipped", null);
            }
            return;
        }
        RbxCFrame c = part.bodyFrame();
        Vec3 center = new Vec3(bound(c.x * STUD), bound(c.y * STUD), bound(c.z * STUD));
        PhysicsPartEntity e = new PhysicsPartEntity(PhysicsParts.TYPE, level);
        e.scriptOwned = true;
        e.anchored = part.anchored || rigAnchored;
        e.rigFrozen = rigAnchored;
        e.addTag("roblocraft_luau");
        e.setPos(center);
        e.configure(sizeBlocks(part), rotation(c), material(part.material), part.color.toRgbInt(), null, -1, false);
        e.setForceField(part.material.equals("ForceField"));
        e.setCanCollide(part.canCollide);
        e.setCollisionGroup(env.collisionGroups.id(part.collisionGroup));
        PhysicsParts.manager(level).world.groupMasks = env.collisionGroups.published;
        e.setTransparency(Math.max(0, Math.min(1, part.transparency)));
        e.setReflectance(Math.max(0, Math.min(1, part.reflectance)));
        applyShape(e, part);
        level.addFreshEntity(e);
        PhysicsParts.manager(level).add(e);
        if (e.body != null) {
            e.body.importPending = !LuauServer.scriptsStarted;
            if (rigAnchored) e.body.anchored = true;
            e.body.massless = part.massless;
            applyPhysical(e, part);
            
            e.body.linearVelocity.set(speed(part.velocity.x * STUD), speed(part.velocity.y * STUD), speed(part.velocity.z * STUD));
            e.body.angularVelocity.set(speed(part.angularVelocity.x), speed(part.angularVelocity.y), speed(part.angularVelocity.z));
        }
        entities.put(part, e);
        byEntity.put(e.getId(), part);
        if (level.getEntity(e.getId()) != e) untracked.add(e);
        if (com.roblocraft.luau.env.Players.bodyOwner(part) instanceof com.roblocraft.luau.env.Player owner && owner.host instanceof McPlayerHost own) e.setAvatarOwner(own.player.getUUID());
        if (e.anchored && anchoredCap > 0) anchoredParts++;
        part.hostHandle = e;
        ReplicaBus.bindPart(part, e.getId());
    }

    void applyShape(PhysicsPartEntity e, BasePart part) {
        if (part instanceof com.roblocraft.luau.env.CsgPart || part instanceof com.roblocraft.luau.env.NpcClasses.MeshPart) CsgCollision.update(e,part);
        String building = switch (part.shape) {
            case "Ball" -> "Ball";
            case "Cylinder" -> "Cylinder";
            case "Wedge" -> "RbxWedge";
            case "CornerWedge" -> "RbxCorner";
            default -> "Normal";
        };
        if (part.className().equals("TrussPart")) building = "RbxTruss";
        var tag = e.building();
        if (building.equals("Normal")) tag.remove("Shape");
        else tag.putString("Shape", building);
        tag.putInt("Faces", part.surfaceBits());
        if (building.equals("RbxTruss")) tag.putInt("TrussStyle", com.roblocraft.f3x.F3xProperties.trussStyle(com.roblocraft.luau.env.Visuals.text(part, "Style")));
        e.setBuilding(tag);
    }

    @Override
    public void partRemoved(BasePart part) {
        dormant.remove(part);
        PhysicsPartEntity e = entities.remove(part);
        if (e != null && byEntity.get(e.getId()) == part) byEntity.remove(e.getId());
        part.hostHandle = null;
        ReplicaBus.bindPart(part, 0);
        if (e == null) return;
        if (e.anchored && anchoredCap > 0) anchoredParts--;
        PhysicsParts.manager(level).remove(e);
        if (!e.isRemoved()) e.discard();
    }

    void rebody(PhysicsPartEntity e, BasePart part) {
        var manager = PhysicsParts.manager(level);
        boolean massless = e.body != null && e.body.massless;
        manager.remove(e);
        e.body = null;
        manager.add(e);
        if (e.body != null) {
            e.body.importPending = !LuauServer.scriptsStarted;
            e.body.massless = massless;
            applyPhysical(e, part);
            
        }
    }

    private static void applyPhysical(PhysicsPartEntity e, BasePart part) {
        if (e.body == null) return;
        var properties = part.customPhys != null ? part.customPhys : com.roblocraft.luau.env.types.RbxPhysicalProperties.forMaterial(part.material);
        e.body.setPhysical(Math.max(part.robloxMass(), 1e-4), properties.density, properties.friction, properties.elasticity, properties.frictionWeight, properties.elasticityWeight);
        e.body.rootPriority = part.rootPriority;
        float[] com = part.localCenterOfMass(), center = part.shapeCenter();
        if (com == null) e.body.massOffset.zero();
        else e.body.massOffset.set((com[0] - (center == null ? 0 : center[0])) * STUD, (com[1] - (center == null ? 0 : center[1])) * STUD, (com[2] - (center == null ? 0 : center[2])) * STUD);
    }

    private void recenter(PhysicsPartEntity e, BasePart part) {
        RbxCFrame c = part.bodyFrame();
        e.setPos(bound(c.x * STUD), bound(c.y * STUD), bound(c.z * STUD));
    }

    @Override
    public void partChanged(BasePart part, String property) {
        PhysicsPartEntity e = entities.get(part);
        if (e == null || e.isRemoved()) {
            com.roblocraft.luau.env.CharacterPush.server(part, property);
            return;
        }
        switch (property) {
            case "CsgGeometry" -> {
                CsgCollision.update(e,part);
                RbxCFrame c = part.bodyFrame();
                boolean moved = Math.abs(e.getX() - c.x * STUD) + Math.abs(e.getY() - c.y * STUD) + Math.abs(e.getZ() - c.z * STUD) > 1e-3;
                if (moved) recenter(e, part);
                if (moved || e.body != null && Math.abs(e.body.mass - part.robloxMass()) > 1e-3 * e.body.mass) rebody(e, part);
            }
            case "CollisionFidelity" -> CsgCollision.update(e,part);
            case "CFrame", "Size", "Shape", "Material", "Anchored", "AssemblyLinearVelocity", "AssemblyAngularVelocity", "BreakJoints" -> claim(e);
            default -> {}
        }
        switch (property) {
            case "CFrame" -> {
                RbxCFrame c = part.bodyFrame();
                double px = bound(c.x * STUD), py = bound(c.y * STUD), pz = bound(c.z * STUD);
                if(part.anchored&&part.canCollide)carry(e,c,px,py,pz);
                e.setPos(px, py, pz);
                e.configure(e.size(), rotation(c), e.material, e.color(), null, -1, false);
                if (e.body != null) {
                    var q = rotation(c);
                    if (part.movingAlone) e.body.placeAlone(new org.joml.Vector3d(px, py, pz), new org.joml.Quaterniond(q.x, q.y, q.z, q.w));
                    else {
                        e.body.moveAssembly(new org.joml.Vector3d(px, py, pz), new org.joml.Quaterniond(q.x, q.y, q.z, q.w));
                        syncCompound(e);
                    }
                }
                if(part.anchored||e.anchored||e.body!=null&&e.body.anchored)e.pushPose();
            }
            case "Size" -> {
                e.configure(sizeBlocks(part), e.rotation(), e.material, e.color(), null, -1, false);
                if (part instanceof com.roblocraft.luau.env.CsgPart || part instanceof com.roblocraft.luau.env.NpcClasses.MeshPart) CsgCollision.update(e,part);
                if (part instanceof com.roblocraft.luau.env.CsgPart) recenter(e, part);
                rebody(e, part);
            }
            case "Shape" -> {
                applyShape(e, part);
                rebody(e, part);
            }
            case "TopSurface", "BottomSurface", "BackSurface", "FrontSurface", "RightSurface", "LeftSurface", "Style" -> applyShape(e, part);
            case "Material" -> {
                e.configure(e.size(), e.rotation(), material(part.material), e.color(), null, -1, false);
                e.setForceField(part.material.equals("ForceField"));
                rebody(e, part);
            }
            case "Anchored" -> {
                if (anchoredCap > 0 && e.anchored != part.anchored) anchoredParts += part.anchored ? 1 : -1;
                e.anchored = part.anchored;
                e.configure(e.size(), e.rotation(), e.material, e.color(), null, -1, false);
                PhysicsParts.manager(level).add(e);
                if (e.body != null) {
                    e.body.anchored = part.anchored;
                    if (part.anchored) e.stopMotion();
                }
            }
            case "CanCollide" -> { e.setCanCollide(part.canCollide); if (part instanceof com.roblocraft.luau.env.CsgPart || part instanceof com.roblocraft.luau.env.NpcClasses.MeshPart) CsgCollision.update(e,part); }
            case "CollisionGroup" -> {
                e.setCollisionGroup(env.collisionGroups.id(part.collisionGroup));
                if (e.body != null) PhysicsParts.manager(level).world.wake(e.body);
            }
            case "Transparency" -> e.setTransparency(Math.max(0, Math.min(1, part.transparency)));
            case "Reflectance" -> e.setReflectance(Math.max(0, Math.min(1, part.reflectance)));
            case "Color" -> e.setColor(part.color.toRgbInt());
            case "CustomPhysicalProperties", "Elasticity", "Friction", "SpecificGravity" -> {
                double mass = e.body == null ? 0 : e.body.mass;
                applyPhysical(e, part);
                if (e.body != null && e.body.inCompound() && e.body.mass != mass) PhysicsParts.manager(level).world.dirtyCompounds();
            }
            case "RootPriority" -> {
                if (e.body != null) {
                    e.body.rootPriority = part.rootPriority;
                    PhysicsParts.manager(level).world.dirtyCompounds();
                }
            }
            case "Massless" -> {
                if (e.body != null) {
                    e.body.massless = part.massless;
                    PhysicsParts.manager(level).world.dirtyCompounds();
                }
            }
            case "AssemblyLinearVelocity" -> {
                if (e.body != null) {
                    var body = e.body.solverBody();
                    body.linearVelocity.set(speed(part.velocity.x * STUD), speed(part.velocity.y * STUD), speed(part.velocity.z * STUD));
                    body.wake();
                }
            }
            case "AssemblyAngularVelocity" -> {
                if (e.body != null) {
                    var body = e.body.solverBody();
                    body.angularVelocity.set(speed(part.angularVelocity.x), speed(part.angularVelocity.y), speed(part.angularVelocity.z));
                    body.wake();
                }
            }
            case "ApplyImpulse" -> {
                if (e.body != null) {
                    var body = e.body.solverBody();
                    var world = PhysicsParts.manager(level).world;
                    if (part.pendingImpulse != null) {
                        var v = part.pendingImpulse;
                        var at = part.pendingImpulseAt;
                        Vec3 point = at == null ? e.position() : new Vec3(at.x * STUD, at.y * STUD, at.z * STUD);
                        world.applyImpulse(body, speed(v.x * STUD), speed(v.y * STUD), speed(v.z * STUD), point.x, point.y, point.z);
                    }
                    if (part.pendingAngularImpulse != null) {
                        var v = part.pendingAngularImpulse;
                        body.angularImpulse(new org.joml.Vector3d(speed(v.x * STUD * STUD), speed(v.y * STUD * STUD), speed(v.z * STUD * STUD)));
                        body.wake();
                    }
                }
                part.pendingImpulse = null;
                part.pendingImpulseAt = null;
                part.pendingAngularImpulse = null;
            }
            case "BreakJoints" -> PhysicsParts.breakJoints(e);
            default -> {}
        }
    }

    void syncCompound(PhysicsPartEntity moved) {
        var comp = moved.body.assemblyBody();
        if (comp == moved.body) return;
        var members = moved.body.assemblyMembers();
        if (members == null) return;
        for (var member : members) {
            if (member == moved.body) continue;
            BasePart part = byEntity.get(member.id);
            PhysicsPartEntity other = part == null ? null : entities.get(part);
            if (other == null || other.body != member) continue;
            var p = member.position;
            var q = member.orientation;
            part.setCFrameInternal(part.fromBody(RbxCFrame.fromQuaternion((float) (p.x / STUD), (float) (p.y / STUD), (float) (p.z / STUD), (float) q.x, (float) q.y,
                (float) q.z, (float) q.w)), true);
        }
    }

    void carry(PhysicsPartEntity entity,RbxCFrame next,double x,double y,double z){
        var oldPos=entity.position();var q=entity.rotation();var old=RbxCFrame.fromQuaternion((float)(oldPos.x/STUD),(float)(oldPos.y/STUD),(float)(oldPos.z/STUD),q.x,q.y,q.z,q.w);
        for(var p:level.players()){
            if(p.distanceToSqr(entity)>4096||p.getDeltaMovement().y>.08)continue;float[] local=old.pointToObject((float)(p.getX()/STUD),(float)(p.getY()/STUD),(float)(p.getZ()/STUD));
            double halfY=entity.size().y/STUD/2;
            if(Math.abs(local[0])>entity.size().x/STUD/2+.8||Math.abs(local[2])>entity.size().z/STUD/2+.8||Math.abs(local[1]-halfY)>.7)continue;
            float[] world=next.pointToWorld(local[0],local[1],local[2]);p.teleportTo(world[0]*STUD,world[1]*STUD,world[2]*STUD);p.connection.resetPosition();
        }
    }

    @Override public void npcDied(com.roblocraft.luau.env.Humanoid humanoid){npcs.onDied(humanoid);}
    @Override public void npcRigReleased(com.roblocraft.luau.env.Instance model){npcs.releaseModel(model);}
    void stepNpcs(){npcs.step();}
    @Override public void loadSound(com.roblocraft.luau.env.FxInstance sound){fx.loadSound(sound);}
    @Override public void loadAnimation(com.roblocraft.luau.env.FxInstance track){fx.loadAnimation(track);}
    @Override public void playOnRemove(com.roblocraft.luau.env.FxInstance sound){fx.playOnRemove(sound);}
    @Override public void fxRemoved(com.roblocraft.luau.env.FxInstance instance){fx.lights.remove(level,instance.fxId);}

    @Override
    public com.roblocraft.luau.env.Player networkOwner(BasePart part) {
        PhysicsPartEntity e = entities.get(part);
        if (e == null || e.body != null && e.body.limitFrozen) return null;
        int owner=e.netown.manualOwner>=0?e.netown.manualOwner:e.owner();
        if(owner<0)return null;
        for (var h : LuauServer.hosts.entrySet()) {
            if (h.getValue().player.getId() == owner) return LuauServer.players.get(h.getKey());
        }
        return null;
    }

    @Override
    public void setNetworkOwner(BasePart part, com.roblocraft.luau.env.Player owner) {
        PhysicsPartEntity e = entities.get(part);
        if (e == null || e.isRemoved()) return;
        var ownership = PhysicsParts.manager(level).ownership();
        if (owner == null) {
            e.netown.manualOwner = -1;
            ownership.hold(e, Integer.MAX_VALUE / 2);
            return;
        }
        if (!(owner.host instanceof McPlayerHost h)) return;
        e.netown.holdUntil = 0;
        e.netown.manualOwner = h.player.getId();
    }

    @Override
    public void setNetworkOwnershipAuto(BasePart part) {
        PhysicsPartEntity e = entities.get(part);
        if (e == null || e.isRemoved()) return;
        e.netown.manualOwner = -1;
        e.netown.holdUntil = 0;
    }

    @Override
    public boolean networkOwnershipAuto(BasePart part) {
        PhysicsPartEntity e = entities.get(part);
        return e == null || (e.netown.manualOwner < 0 && e.netown.holdUntil <= level.getGameTime());
    }

    void wakeDormant() {
        if (dormant.isEmpty() || ++dormantTicks < 20) return;
        dormantTicks = 0;
        for (BasePart part : new ArrayList<>(dormant)) {
            if (part.destroyed()) {
                dormant.remove(part);
                continue;
            }
            RbxCFrame c = part.cframe;
            var pos = net.minecraft.core.BlockPos.containing(bound(c.x * STUD), bound(c.y * STUD), bound(c.z * STUD));
            if (!level.hasChunkAt(pos)) continue;
            dormant.remove(part);
            partAdded(part);
        }
    }

    void left(PhysicsPartEntity e) { if (byEntity.get(e.getId()) != null) untracked.add(e); }

    private void collectRemoved() {
        for (int i = untracked.size() - 1; i >= 0; i--) {
            PhysicsPartEntity e = untracked.get(i);
            boolean removed = e.isRemoved();
            if (!removed && level.getEntity(e.getId()) != e) continue;
            untracked.set(i, untracked.get(untracked.size() - 1));
            untracked.remove(untracked.size() - 1);
            if (!removed) continue;
            BasePart part = byEntity.get(e.getId());
            if (part == null || entities.get(part) != e) continue;
            entities.remove(part);
            byEntity.remove(e.getId());
            part.hostHandle = null;
            var reason = e.getRemovalReason();
            boolean unloaded = reason == net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK
                || reason == net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_WITH_PLAYER;
            if (unloaded && !part.destroyed()) dormant.add(part);
            else if (!part.destroyed()) part.destroy();
        }
    }

    void syncFromWorld() {
        wakeDormant();
        collectRemoved();
        var loose = PhysicsParts.manager(level).loose();
        for (int i = 0; i < loose.size(); i++) {
            PhysicsPartEntity e = loose.get(i);
            if (!e.scriptOwned || e.isRemoved() || e.body == null || e.anchored) continue;
            BasePart part = byEntity.get(e.getId());
            if (part == null || part.anchored || part.hostHandle != e) continue;
            var p = e.body.position;
            var q = e.body.orientation;
            var lv = e.body.linearVelocity;
            var av = e.body.angularVelocity;
            double floor = env.fallenPartsDestroyHeight();
            double[] seen = e.hostSeen;
            if (seen == null) { seen = e.hostSeen = new double[14]; seen[0] = Double.NaN; }
            else if (seen[0] == p.x && seen[1] == p.y && seen[2] == p.z && seen[3] == q.x && seen[4] == q.y && seen[5] == q.z && seen[6] == q.w && seen[7] == lv.x && seen[8] == lv.y
                && seen[9] == lv.z && seen[10] == av.x && seen[11] == av.y && seen[12] == av.z && seen[13] == floor) continue;
            seen[0] = p.x; seen[1] = p.y; seen[2] = p.z; seen[3] = q.x; seen[4] = q.y; seen[5] = q.z; seen[6] = q.w;
            seen[7] = lv.x; seen[8] = lv.y; seen[9] = lv.z; seen[10] = av.x; seen[11] = av.y; seen[12] = av.z; seen[13] = floor;
            RbxCFrame cf = part.fromBody(RbxCFrame.fromQuaternion((float) (p.x / STUD), (float) (p.y / STUD), (float) (p.z / STUD), (float) q.x, (float) q.y, (float) q.z,
                (float) q.w));
            RbxCFrame old = part.cframe;
            part.velocity = new com.roblocraft.luau.vm.LuaVector((float) (e.body.linearVelocity.x / STUD), (float) (e.body.linearVelocity.y / STUD),
                (float) (e.body.linearVelocity.z / STUD));
            part.angularVelocity = new com.roblocraft.luau.vm.LuaVector((float) e.body.angularVelocity.x, (float) e.body.angularVelocity.y,
                (float) e.body.angularVelocity.z);
            if (old.x != cf.x || old.y != cf.y || old.z != cf.z || old.r00 != cf.r00 || old.r11 != cf.r11 || old.r22 != cf.r22 || old.r01 != cf.r01)
                part.setCFrameInternal(cf, true);
            if (cf.y < floor && !part.destroyed()) part.destroy();
        }
    }

    @Override public String terrainMaterial(int x,int y,int z){var p=new net.minecraft.core.BlockPos(x,y,z);return level.hasChunkAt(p)?TerrainMaterials.material(level.getBlockState(p)):"Air";}
    @Override public double physicsFps(){return 240*Math.min(1,50_000_000.0/Math.max(1,level.getServer().getAverageTickTimeNanos()));}
    @Override public int awakeParts(){int n=0;for(var p:PhysicsParts.manager(level).parts())if(p.body!=null&&!p.body.sleeping&&!p.body.anchored)n++;return n;}
    @Override public void explode(com.roblocraft.luau.vm.LuaVector position,double radius,double pressure,double joints,String type,boolean visible,double timeScale){com.roblocraft.gear.RobloxExplosion.explodeLuau(level,new Vec3(position.x*STUD,position.y*STUD,position.z*STUD),radius,pressure,joints,LuauWorldConfig.explosionCraters&&!type.equals("NoCraters"),visible,timeScale);if(joints>0&&env!=null)env.joints.explodeJoints(position,radius*joints);}

    @Override public com.roblocraft.physics.PhysicsWorld physicsWorld(){return PhysicsParts.manager(level).world;}
    @Override public void collisionGroupsChanged(){
        var world=PhysicsParts.manager(level).world;
        world.groupMasks=env.collisionGroups.published;
        for(var en:entities.entrySet()){var e=en.getValue();if(e.isRemoved())continue;e.setCollisionGroup(env.collisionGroups.id(en.getKey().collisionGroup));if(e.body!=null)world.wake(e.body);}
    }
    @Override public void gravityChanged(double value){if(!Double.isFinite(value))return;for(var l:level.getServer().getAllLevels())WorldGravity.set(l,value);for(var h:LuauServer.hosts.values()){WorldGravity.player(h.player,value);h.sendControls();}}
    @Override public void lightingTime(double hours){if(!Double.isFinite(hours))return;level.setDayTime(Math.round((((hours - 6) % 24 + 24) % 24) * 1000));}
    @Override public boolean terrainEdit(int x,int y,int z,String material){
        if(!LuauWorldConfig.terrainEdits&&!level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_MOBGRIEFING))return false;
        var p=new net.minecraft.core.BlockPos(x,y,z);if(!level.hasChunkAt(p)||level.isOutsideBuildHeight(p)||LuauWorldConfig.spawnProtected(level,p))return false;
        level.setBlockAndUpdate(p,TerrainMaterials.block(material));return true;
    }
    @Override public void terrainChunks(java.util.List<byte[]> messages){LuauServer.terrainChunks(null,messages);}
    @Override public void terrainPrefetch(long[] columns){
        var source=level.getChunkSource();
        for(long column:columns){var pos=new net.minecraft.world.level.ChunkPos((int)(column>>32),(int)column);source.addRegionTicket(TERRAIN_PREFETCH,pos,0,pos);prefetched.add(pos);}
    }
    @Override public void terrainPrefetchDone(){
        var source=level.getChunkSource();
        for(var pos:prefetched)source.removeRegionTicket(TERRAIN_PREFETCH,pos,0,pos);
        prefetched.clear();
    }
    @Override public boolean terrainLightBusy(boolean writing){
        if(terrainLightBatch!=null){if(!terrainLightBatch.isDone())return true;terrainLightBatch=null;}
        if(terrainLight.isEmpty()){if(writing&&prefetched.size()>=TERRAIN_HELD_COLUMNS)terrainPrefetchDone();return false;}
        if(writing&&terrainLight.size()<TERRAIN_LIGHT_SECTIONS&&prefetched.size()<TERRAIN_HELD_COLUMNS)return false;
        terrainLightBatch=sendTerrainLight();
        return true;
    }
    java.util.concurrent.CompletableFuture<?> sendTerrainLight(){
        long first=terrainLight.keySet().iterator().nextLong();
        int tileX=net.minecraft.core.SectionPos.x(first)>>TERRAIN_LIGHT_TILE,tileZ=net.minecraft.core.SectionPos.z(first)>>TERRAIN_LIGHT_TILE;
        var keys=new it.unimi.dsi.fastutil.longs.LongArrayList();var masks=new ArrayList<long[]>();
        for(int cx=tileX<<TERRAIN_LIGHT_TILE;cx<tileX+1<<TERRAIN_LIGHT_TILE;cx++)for(int cz=tileZ<<TERRAIN_LIGHT_TILE;cz<tileZ+1<<TERRAIN_LIGHT_TILE;cz++)for(int sy=level.getMinSection();sy<level.getMaxSection();sy++){
            long key=net.minecraft.core.SectionPos.asLong(cx,sy,cz);long[] mask=terrainLight.remove(key);
            if(mask!=null){keys.add(key);masks.add(mask);}
        }
        var light=level.getChunkSource().getLightEngine();
        int cx=tileX<<TERRAIN_LIGHT_TILE,cz=tileZ<<TERRAIN_LIGHT_TILE;
        light.checkBlock(new TerrainLightCells(cx<<4,0,cz<<4,keys.toLongArray(),masks.toArray(new long[0][])));
        return light.waitForPendingTasks(cx,cz);
    }
    @Override public boolean terrainImport(int x,int y,int z,String material){
        var p=new net.minecraft.core.BlockPos(x,y,z);if(level.isOutsideBuildHeight(p))return false;
        var source=level.getChunkSource();
        net.minecraft.world.level.chunk.LevelChunk chunk=source.getChunkNow(x>>4,z>>4);
        if(chunk==null){var c=new net.minecraft.world.level.ChunkPos(p);source.addRegionTicket(TERRAIN_PREFETCH,c,0,c);prefetched.add(c);chunk=level.getChunk(c.x,c.z);}
        var state=TerrainMaterials.block(material);
        var section=chunk.getSection(chunk.getSectionIndex(y));
        int lx=x&15,ly=y&15,lz=z&15;
        var old=section.getBlockState(lx,ly,lz);
        if(old==state)return true;
        if(old.hasBlockEntity()){level.setBlock(p,state,net.minecraft.world.level.block.Block.UPDATE_CLIENTS|net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);return true;}
        boolean wasEmpty=section.hasOnlyAir();
        section.setBlockState(lx,ly,lz,state);
        for(var type:TERRAIN_HEIGHTMAPS)chunk.getOrCreateHeightmapUnprimed(type).update(lx,y,lz,state);
        var light=source.getLightEngine();
        boolean empty=section.hasOnlyAir();
        if(wasEmpty!=empty)light.updateSectionStatus(p,empty);
        if(net.minecraft.world.level.lighting.LightEngine.hasDifferentLightProperties(chunk,p,old,state)){
            chunk.getSkyLightSources().update(chunk,lx,y,lz);
            long key=net.minecraft.core.SectionPos.asLong(x>>4,y>>4,z>>4);long[] mask=terrainLight.get(key);
            if(mask==null){mask=new long[64];terrainLight.put(key,mask);}
            int cell=ly<<8|lz<<4|lx;mask[cell>>>6]|=1L<<cell;
        }
        chunk.setUnsaved(true);
        source.blockChanged(p);
        return true;
    }
    static final net.minecraft.world.level.levelgen.Heightmap.Types[] TERRAIN_HEIGHTMAPS={net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
        net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR,net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE};
    double castTick=-1;long castBudget;
    com.roblocraft.luau.env.types.RbxRaycastResult castLargeTerrain(com.roblocraft.luau.env.QueryGeometry.Shape shape,com.roblocraft.luau.vm.LuaVector direction,boolean ignoreWater){
        var d=com.roblocraft.luau.env.QueryGeometry.vector(direction);double[] b=shape.bounds();
        int x0=(int)Math.floor(Math.min(b[0],b[0]+d.x)*STUD),x1=(int)Math.floor(Math.max(b[3],b[3]+d.x)*STUD),y0=Math.max(level.getMinBuildHeight(),(int)Math.floor(Math.min(b[1],b[1]+d.y)*STUD)),y1=Math.min(level.getMaxBuildHeight()-1,(int)Math.floor(Math.max(b[4],b[4]+d.y)*STUD)),z0=(int)Math.floor(Math.min(b[2],b[2]+d.z)*STUD),z1=(int)Math.floor(Math.max(b[5],b[5]+d.z)*STUD);
        com.roblocraft.luau.env.QueryGeometry.Contact best=null;String mat="Air";
        long candidates=0,limit=Math.min(200000,Math.max(0,1000000-castBudget));
        for(int cx=x0>>4;cx<=x1>>4;cx++)for(int cz=z0>>4;cz<=z1>>4;cz++){
            var chunk=level.getChunkSource().getChunkNow(cx,cz);if(chunk==null)continue;
            for(int sy=y0>>4;sy<=y1>>4;sy++){
                var section=chunk.getSection(level.getSectionIndex(sy*16));if(section.hasOnlyAir())continue;
                for(int px=Math.max(x0,cx*16);px<=Math.min(x1,cx*16+15);px++)for(int py=Math.max(y0,sy*16);py<=Math.min(y1,sy*16+15);py++)for(int pz=Math.max(z0,cz*16);pz<=Math.min(z1,cz*16+15);pz++){
                    if(++candidates>limit)throw env.error("Cast too large");
                    var state=section.getBlockState(px&15,py&15,pz&15);if(state.isAir())continue;var p=new net.minecraft.core.BlockPos(px,py,pz);var boxes=state.getCollisionShape(level,p).toAabbs();net.minecraft.world.phys.AABB fluid=null;
                    if((!ignoreWater&&state.getFluidState().is(net.minecraft.tags.FluidTags.WATER))||state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)){fluid=new net.minecraft.world.phys.AABB(0,0,0,1,state.getFluidState().getHeight(level,p),1);boxes=new java.util.ArrayList<>(boxes);boxes.add(fluid);}
                    for(var box:boxes){
                        var c=new RbxCFrame((float)((px+(box.minX+box.maxX)/2)/STUD),(float)((py+(box.minY+box.maxY)/2)/STUD),(float)((pz+(box.minZ+box.maxZ)/2)/STUD),1,0,0,0,1,0,0,0,1);
                        var target=new com.roblocraft.luau.env.QueryGeometry.Shape(c,box.getXsize()/2/STUD,box.getYsize()/2/STUD,box.getZsize()/2/STUD,"Block");
                        var hit=com.roblocraft.luau.env.QueryGeometry.cast(shape,target,d);if(hit!=null&&(best==null||hit.distance()<best.distance())){best=hit;mat=box==fluid?(state.getFluidState().is(net.minecraft.tags.FluidTags.WATER)?"Water":"CrackedLava"):TerrainMaterials.material(state);}
                    }
                }
            }
        }
        castBudget+=candidates;
        return best==null?null:new com.roblocraft.luau.env.types.RbxRaycastResult(null,com.roblocraft.luau.env.QueryGeometry.vector(best.point()),com.roblocraft.luau.env.QueryGeometry.vector(best.normal()),mat,best.distance());
    }
    @Override public com.roblocraft.luau.env.types.RbxRaycastResult castTerrain(com.roblocraft.luau.env.QueryGeometry.Shape shape,com.roblocraft.luau.vm.LuaVector direction,boolean ignoreWater){
        var d=com.roblocraft.luau.env.QueryGeometry.vector(direction);double len=d.length();if(len<1e-12)return null;
        var collision=com.roblocraft.terrain.TerrainCollision.server();
        if(collision!=null&&collision.active()&&env!=null&&env.placeWorld)return com.roblocraft.luau.env.TerrainCast.cast(collision,shape,direction,ignoreWater,env);
        if(env!=null){double now=env.scheduler.gameTime();if(now!=castTick){castTick=now;castBudget=0;}}
        double[] b=shape.bounds();double ex=(b[3]-b[0])/2*STUD,ey=(b[4]-b[1])/2*STUD,ez=(b[5]-b[2])/2*STUD;
        int rx=(int)Math.ceil(ex),ry=(int)Math.ceil(ey),rz=(int)Math.ceil(ez);
        if((long)(rx*2+1)*(ry*2+1)*(rz*2+1)>32768)return castLargeTerrain(shape,direction,ignoreWater);
        double ox=shape.c().x*STUD,oy=shape.c().y*STUD,oz=shape.c().z*STUD;
        int x=(int)Math.floor(ox),y=(int)Math.floor(oy),z=(int)Math.floor(oz),sx=d.x>=0?1:-1,sy=d.y>=0?1:-1,sz=d.z>=0?1:-1;
        double dx=d.x*STUD,dy=d.y*STUD,dz=d.z*STUD;
        if(ey==0&&(Math.max(oy,oy+dy)<level.getMinBuildHeight()||Math.min(oy,oy+dy)>=level.getMaxBuildHeight()))return null;
        double tx=dx==0?Double.POSITIVE_INFINITY:((sx>0?x+1:x)-ox)/dx,ty=dy==0?Double.POSITIVE_INFINITY:((sy>0?y+1:y)-oy)/dy,tz=dz==0?Double.POSITIVE_INFINITY:((sz>0?z+1:z)-oz)/dz;
        double stepx=dx==0?Double.POSITIVE_INFINITY:1/Math.abs(dx),stepy=dy==0?Double.POSITIVE_INFINITY:1/Math.abs(dy),stepz=dz==0?Double.POSITIVE_INFINITY:1/Math.abs(dz);
        com.roblocraft.luau.env.QueryGeometry.Contact best=null;String mat="Air";
        long candidates=0,limit=Math.min(200000,Math.max(0,1000000-castBudget));
        int moved=0;
        for(int steps=0;steps<20000;steps++){
            var center=new net.minecraft.core.BlockPos(x,y,z);if(!level.hasChunkAt(center))break;
            int px0=x-rx,px1=x+rx,py0=y-ry,py1=y+ry,pz0=z-rz,pz1=z+rz;
            if(moved==1)px0=px1=sx>0?x+rx:x-rx;else if(moved==2)py0=py1=sy>0?y+ry:y-ry;else if(moved==3)pz0=pz1=sz>0?z+rz:z-rz;
            for(int px=px0;px<=px1;px++)for(int py=py0;py<=py1;py++)for(int pz=pz0;pz<=pz1;pz++){
                if(++candidates>limit)throw env.error("Cast too large");
                var p=new net.minecraft.core.BlockPos(px,py,pz);if(!level.hasChunkAt(p))continue;
                var state=level.getBlockState(p);var boxes=state.getCollisionShape(level,p).toAabbs();net.minecraft.world.phys.AABB fluid=null;
                if((!ignoreWater&&state.getFluidState().is(net.minecraft.tags.FluidTags.WATER))||state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)){fluid=new net.minecraft.world.phys.AABB(0,0,0,1,state.getFluidState().getHeight(level,p),1);boxes=new java.util.ArrayList<>(boxes);boxes.add(fluid);}
                for(var box:boxes){
                    var c=new com.roblocraft.luau.env.types.RbxCFrame((float)((px+(box.minX+box.maxX)/2)/STUD),(float)((py+(box.minY+box.maxY)/2)/STUD),(float)((pz+(box.minZ+box.maxZ)/2)/STUD),1,0,0,0,1,0,0,0,1);
                    var target=new com.roblocraft.luau.env.QueryGeometry.Shape(c,box.getXsize()/2/STUD,box.getYsize()/2/STUD,box.getZsize()/2/STUD,"Block");
                    var hit=com.roblocraft.luau.env.QueryGeometry.cast(shape,target,d);if(hit!=null&&(best==null||hit.distance()<best.distance())){best=hit;mat=box==fluid?(state.getFluidState().is(net.minecraft.tags.FluidTags.WATER)?"Water":"CrackedLava"):TerrainMaterials.material(state);}
                }
            }
            double next=Math.min(tx,Math.min(ty,tz));if(next>1||best!=null&&next*len>best.distance()+Math.max(ex,Math.max(ey,ez))/STUD)break;
            if(tx<=ty&&tx<=tz){x+=sx;tx+=stepx;moved=1;}else if(ty<=tz){y+=sy;ty+=stepy;moved=2;}else{z+=sz;tz+=stepz;moved=3;}
        }
        castBudget+=candidates;
        return best==null?null:new com.roblocraft.luau.env.types.RbxRaycastResult(null,com.roblocraft.luau.env.QueryGeometry.vector(best.point()),com.roblocraft.luau.env.QueryGeometry.vector(best.normal()),mat,best.distance());
    }
}
