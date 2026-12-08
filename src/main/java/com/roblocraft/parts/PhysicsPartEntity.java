package com.roblocraft.parts;

import com.roblocraft.physics.*;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;

import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.Optional;

public final class PhysicsPartEntity extends Entity {
    public net.minecraft.core.SectionPos trackingSection;
    private static final EntityDataAccessor<Vector3f> SIZE =
            SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Quaternionf> ROTATION =
            SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.QUATERNION);
    private static final EntityDataAccessor<Integer> COLOR =
            SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PAINT_TINT =
            SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<BlockState>> BLOCK =
            SynchedEntityData.defineId(
                    PhysicsPartEntity.class, EntityDataSerializers.OPTIONAL_BLOCK_STATE);
    private static final EntityDataAccessor<Boolean> SLEEPING =
            SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> ANCHORED =
            SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> MATERIAL =
            SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> FORCE_FIELD =
            SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.BOOLEAN);
    public boolean forceField() { return entityData.get(FORCE_FIELD); }
    public void setForceField(boolean value) { entityData.set(FORCE_FIELD, value); }
    private static final EntityDataAccessor<Integer> OWNER =
            SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.INT);
    public final com.roblocraft.netown.PartNet netown = new com.roblocraft.netown.PartNet();
    private int ownerId = -1;
    public int proxySeen;
    public int owner() { return ownerId; }
    public void setOwner(int id) { entityData.set(OWNER, id); }
    public boolean remoteOwned() { return ownerId >= 0; }
    private static final EntityDataAccessor<Integer> AVATAR = SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> AVATAR_PART = SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<java.util.UUID>> AVATAR_OWNER = SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    public java.util.UUID avatarOwner() { return entityData.get(AVATAR_OWNER).orElse(null); }
    public void setAvatarOwner(java.util.UUID owner) { entityData.set(AVATAR_OWNER, Optional.of(owner)); }
    private java.util.UUID bodyOwner;
    public java.util.UUID bodyOwner() { return avatarPartCache < 0 ? bodyOwner : null; }
    public boolean hiddenBody() {
        if (bodyOwner == null || avatarPartCache >= 0) return false;
        var owner = level().getPlayerByUUID(bodyOwner);
        return owner != null && !com.roblocraft.RobloxServer.visual(owner);
    }
    public boolean ghostFor(Entity other) { return bodyOwner != null && avatarPartCache < 0 && (other != null && bodyOwner.equals(other.getUUID()) || hiddenBody()); }
    public void bodyModeChanged() { dataVersion++; boundsDirty = true; demoteStatic(); }
    public enum RenderMode { BOX, AVATAR_PART, BLOCKSTATE }
    public RenderMode renderMode() { return blockState() != null ? RenderMode.BLOCKSTATE : avatarPart() >= 0 ? RenderMode.AVATAR_PART : RenderMode.BOX; }
    public int avatarId() { return entityData.get(AVATAR); }
    private int avatarPartCache=-1;
    public int avatarPart() { return avatarPartCache; }
    /** Avatar parts at or above this value are R15 parts (index minus this value); below it they are R6 parts 0 to 5. */
    public static final int R15_PART = 100;
    public void setAvatarPart(int avatar, int part) { entityData.set(AVATAR, avatar); entityData.set(AVATAR_PART, part >= R15_PART ? Math.clamp(part, R15_PART, R15_PART + 14) : Math.clamp(part, 0, 5)); }
    private static final EntityDataAccessor<CompoundTag> EFFECTS=SynchedEntityData.defineId(PhysicsPartEntity.class,EntityDataSerializers.COMPOUND_TAG);
    private boolean effectsFlag;
    public boolean hasEffects(){return effectsFlag;}
    public CompoundTag effects(){return entityData.get(EFFECTS).copy();}
    public void setEffects(CompoundTag tag){entityData.set(EFFECTS,tag.copy());}
    private static final EntityDataAccessor<CompoundTag> BUILDING=SynchedEntityData.defineId(PhysicsPartEntity.class,EntityDataSerializers.COMPOUND_TAG);
    private String buildingShape="Normal";
    private int buildingRevision;
    private boolean buildingVisuals;
    public CompoundTag building(){return entityData.get(BUILDING).copy();}
    public CompoundTag buildingView(){return entityData.get(BUILDING);}
    public void setBuilding(CompoundTag tag){entityData.set(BUILDING,com.roblocraft.f3x.F3xProperties.validate(tag));}
    public String buildingShape(){return buildingShape;}
    public int buildingRevision(){return buildingRevision;}
    public boolean hasBuildingVisuals(){return buildingVisuals;}
    private static final EntityDataAccessor<Boolean> F3X = SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.BOOLEAN);
    public boolean f3x() { return entityData.get(F3X); }
    public void setF3x() { entityData.set(F3X,true);lifetime=-1; }
    private static final EntityDataAccessor<Boolean> CHARACTER_COLLISION = SynchedEntityData.defineId(PhysicsPartEntity.class,EntityDataSerializers.BOOLEAN);
    public boolean characterCollision(){return entityData.get(CHARACTER_COLLISION);}
    private boolean characterArmed;
    public void setCharacterCollision(boolean value){entityData.set(CHARACTER_COLLISION,value);characterArmed=value;}
    private static final EntityDataAccessor<Boolean> CAN_COLLIDE = SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> TRANSPARENCY = SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> REFLECTANCE = SynchedEntityData.defineId(PhysicsPartEntity.class, EntityDataSerializers.FLOAT);
    public boolean canCollide() { return entityData.get(CAN_COLLIDE); }
    public void setCanCollide(boolean value) { entityData.set(CAN_COLLIDE, value); if(body != null) body.canCollide = value; }
    public int collisionGroup;
    public void setCollisionGroup(int id) { collisionGroup = id; if(body != null) body.collisionGroup = id; }
    public static java.util.function.BiPredicate<Entity, PhysicsPartEntity> clientGroups = (mover, part) -> true;
    public boolean groupAllows(Entity mover) { return mover == null || (level().isClientSide ? clientGroups.test(mover, this) : com.roblocraft.luau.mc.LuauServer.groupAllows(mover, this)); }
    public float transparency() { return entityData.get(TRANSPARENCY); }
    public float reflectance() { return entityData.get(REFLECTANCE); }
    public void setTransparency(float value) { if(!Float.isFinite(value)||value<0||value>1)throw new IllegalArgumentException("Transparency must be 0 to 1");entityData.set(TRANSPARENCY,value); }
    public void setReflectance(float value) { if(!Float.isFinite(value)||value<0||value>1)throw new IllegalArgumentException("Reflectance must be 0 to 1");entityData.set(REFLECTANCE,value); }
    private Vec3 slicesPosition;
    private Quaternionf slicesRotation;
    private Vector3f slicesSize;
    private java.util.List<AABB> slices = java.util.List.of();
    public java.util.List<AABB> collisionSlices() {
        if(!canCollide())return java.util.List.of();
        var q=rotation();var size=size();
        if(!position().equals(slicesPosition)||!q.equals(slicesRotation)||!size.equals(slicesSize)){
            slicesPosition=position();slicesRotation=q;slicesSize=size;
            var csg=com.roblocraft.luau.mc.CsgCollision.slices(this);
            if(csg!=null){slices=csg;return slices;}
            var solid=new Vector3d(size);
            if(!f3x()&&buildingShape.equals("Ball"))solid.set(Math.min(size.x,Math.min(size.y,size.z)));
            else if(!f3x()&&buildingShape.equals("Cylinder"))solid.y=solid.z=Math.min(size.y,size.z);
            slices=com.roblocraft.f3x.F3xGeometry.collisionSlices(buildingShape,new Vector3d(getX(),getY(),getZ()),solid,new org.joml.Quaterniond(q));
        }
        return slices;
    }
    private int localRevision=-1;
    private java.util.List<float[]> localBoxes=java.util.List.of();
    public java.util.List<float[]> localCollisionBoxes() {
        if(localRevision!=buildingRevision){localRevision=buildingRevision;localBoxes=com.roblocraft.luau.mc.CsgCollision.localBoxes(this);}
        return localBoxes;
    }
    public void stopMotion(){if(!level().isClientSide&&body!=null)PhysicsParts.manager((net.minecraft.server.level.ServerLevel)level()).ownership().claim(this);savedVelocity.zero();savedAngular.zero();setDeltaMovement(Vec3.ZERO);if(body!=null){body.linearVelocity.zero();body.angularVelocity.zero();}}
    public RigidBox body;
    public boolean scriptOwned;
    public double[] hostSeen;
    @Override public boolean shouldBeSaved() { return !scriptOwned && super.shouldBeSaved(); }
    final java.util.ArrayList<net.minecraft.server.level.ServerPlayer> trackingPlayers=new java.util.ArrayList<>();
    int craterQuietTicks;
    int simSlot;
    boolean tickDetached;
    public boolean clientTickActive,clientTickDetached;
    DormantPartTrackers quietBy;
    Object quietTracker;
    private void stirTracker(){var by=quietBy;if(by!=null)by.wake(this);}
    public void sectionCheck(){
        if(quietBy==null)return;
        var section=trackingSection;var position=blockPosition();
        if(section==null||section.getX()!=(position.getX()>>4)||section.getY()!=(position.getY()>>4)||section.getZ()!=(position.getZ()>>4))stirTracker();
    }
    @Override protected void markHurt(){super.markHurt();stirTracker();}
    public Material material = Material.Plastic;
    public boolean anchored;
    public boolean rigFrozen;
    public boolean converted;
    public int lifetime = -1;
    public long born;
    private Vec3 currentPose = Vec3.ZERO, previousPose = Vec3.ZERO;
    private final Quaternionf currentRotation = new Quaternionf();
    private long receivedTick = -1;
    private static final long SAMPLE_NANOS = 50_000_000L, DELAY_NANOS = 70_000_000L;
    private final Vec3[] samplePose = {Vec3.ZERO, Vec3.ZERO, Vec3.ZERO};
    private final Quaternionf[] sampleRotation = {new Quaternionf(), new Quaternionf(), new Quaternionf()};
    private final long[] sampleNanos = new long[3];
    private final PartRenderPose avatarRenderPose=new PartRenderPose();
    private boolean sentSleeping;
    private boolean boundsDirty=true;
    public Object clientVisual;
    public Object clientStatic;
    public Object clientFlow;
    public int clientMeshEpoch = -1, clientMeshVersion = -1;
    public boolean clientMeshMissing, clientPlain;
    public int clientPlainVersion = -1, clientPlainUntil;
    public int clientMeshReject;
    public long clientMeshChanged = -1_000_000L;
    public Object clientShadow;
    public Object clientLook;
    public Object clientSky;
    public static java.util.function.Consumer<PhysicsPartEntity> staticDemote;
    public static java.util.function.Consumer<PhysicsPartEntity> effectChanged;
    public long clientPoseTime() { return receivedTick; }
    private void demoteStatic() { if (clientStatic != null && staticDemote != null) staticDemote.accept(this); }
    private void trackingChanged(){if(managed&&level() instanceof ServerLevel server)PhysicsParts.manager(server).world.changed();}
    @Override protected void addPassenger(Entity passenger){super.addPassenger(passenger);trackingChanged();demoteStatic();stirTracker();}
    @Override protected void removePassenger(Entity passenger){super.removePassenger(passenger);trackingChanged();demoteStatic();stirTracker();}
    @Override public boolean startRiding(Entity vehicle,boolean force){boolean result=super.startRiding(vehicle,force);trackingChanged();demoteStatic();stirTracker();return result;}
    @Override public void stopRiding(){super.stopRiding();trackingChanged();demoteStatic();stirTracker();}
    @Override
    public void setPos(double x, double y, double z) {
        if(managed&&!level().isClientSide&&body!=null&&body.sleeping&&(x!=getX()||y!=getY()||z!=getZ()))PhysicsParts.manager((ServerLevel)level()).world.changed();
        if (clientStatic != null && (x != getX() || y != getY() || z != getZ())) demoteStatic();
        super.setPos(x, y, z);
        boundsDirty=true;
        if(largeSeen!=null&&body==null&&level().isClientSide)LargeParts.update(this);
    }
    public int staticIndex=-1;
    public com.roblocraft.luau.env.BasePart clientPart;
    AABB largeSeen;
    boolean largeOwned;
    int largeStamp,largeX0,largeZ0,largeX1,largeZ1;
    private double boundsX=Double.NaN,boundsY,boundsZ,boundsQx,boundsQy,boundsQz,boundsQw,boundsHx,boundsHy,boundsHz;
    public int dataVersion;
    private boolean sleepingFlag;
    private byte sharedFlags;
    private double clientSpeed;
    private Vector3d savedVelocity = new Vector3d(), savedAngular = new Vector3d();

    public PhysicsPartEntity(EntityType<? extends PhysicsPartEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER, -1);
        builder.define(EFFECTS,new CompoundTag());
        builder.define(BUILDING,new CompoundTag());
        builder.define(F3X,false);
        builder.define(CAN_COLLIDE,true);
        builder.define(CHARACTER_COLLISION,true);
        builder.define(TRANSPARENCY,0f);
        builder.define(REFLECTANCE,0f);
        builder.define(AVATAR_OWNER, Optional.empty());
        builder.define(AVATAR, 0);
        builder.define(AVATAR_PART, -1);
        builder.define(SIZE, new Vector3f(1));
        builder.define(ROTATION, new Quaternionf());
        builder.define(COLOR, 0xaaaaaa);
        builder.define(PAINT_TINT, -1);
        builder.define(BLOCK, Optional.empty());
        builder.define(SLEEPING, false);
        builder.define(ANCHORED, false);
        builder.define(MATERIAL, Material.Plastic.ordinal());
        builder.define(FORCE_FIELD, false);
    }

    public Vector3f size() {
        return new Vector3f(entityData.get(SIZE));
    }

    public Vector3f size(Vector3f out){return out.set(entityData.get(SIZE));}

    public Quaternionf rotation() {
        return receivedTick < 0 ? new Quaternionf(entityData.get(ROTATION)) : new Quaternionf(currentRotation);
    }

    public void setColor(int rgb){entityData.set(COLOR,rgb&0xffffff);}

    public int color() {
        return entityData.get(COLOR);
    }

    public BlockState blockState() {
        return entityData.get(BLOCK).orElse(null);
    }

    public int paintTint() { return entityData.get(PAINT_TINT); }

    public void setPaintTint(int rgb) { entityData.set(PAINT_TINT, rgb < 0 ? -1 : rgb & 0xffffff); }

    public boolean sleeping() {
        return sleepingFlag;
    }

    public void configure(
            Vector3f size,
            Quaternionf rotation,
            Material material,
            int color,
            BlockState state,
            int lifetime,
            boolean asleep) {
        entityData.set(SIZE, new Vector3f(size));
        Quaternionf safeRotation = new Quaternionf(rotation);
        if (!Float.isFinite(safeRotation.lengthSquared()) || safeRotation.lengthSquared() < 1e-12)
            safeRotation.identity();
        if(Math.abs(safeRotation.lengthSquared()-1)>1e-6)safeRotation.normalize();
        entityData.set(ROTATION, safeRotation);
        entityData.set(COLOR, color);
        entityData.set(BLOCK, Optional.ofNullable(state));
        entityData.set(SLEEPING, asleep);
        this.material = material;
        entityData.set(MATERIAL, material.ordinal());
        entityData.set(ANCHORED, anchored);
        this.lifetime = lifetime;
        born = level().getGameTime();
        updateBounds();
    }

    public void attach() {
        if (body != null) return;
        body =
                new RigidBox(
                        getId(),
                        new Vector3d(getX(), getY(), getZ()),
                        new Vector3d(size()),
                        material);
        body.orientation.set(rotation());
        body.linearVelocity.set(savedVelocity);
        body.angularVelocity.set(savedAngular);
        body.canCollide = canCollide();
        body.collisionGroup = collisionGroup;
        body.anchored = anchored;
        body.sleeping = sleeping();
        body.refresh();
        if("Ball".equals(buildingShape))body.asBall();
        body.hulls = hullShapes();
        sentSleeping = false;
    }

    private com.roblocraft.physics.ConvexShape[] meshHulls, primitiveHulls;
    private String primitiveShape;
    private Vector3f primitiveSize;

    public void setMeshHulls(com.roblocraft.physics.ConvexShape[] shapes) {
        meshHulls = shapes;
        refreshHulls();
    }

    public com.roblocraft.physics.ConvexShape[] hullShapes() {
        if (meshHulls != null) return meshHulls;
        String shape = buildingShape == null ? "" : buildingShape;
        if (!shape.equals("RbxWedge") && !shape.equals("RbxCorner") && !shape.equals("Cylinder")) return null;
        Vector3f s = size();
        if (!shape.equals(primitiveShape) || !s.equals(primitiveSize)) {
            primitiveShape = shape;
            primitiveSize = new Vector3f(s);
            double hx = s.x * .5, hy = s.y * .5, hz = s.z * .5;
            com.roblocraft.physics.ConvexShape made = switch (shape) {
                case "RbxWedge" -> com.roblocraft.physics.ConvexShape.wedge(hx, hy, hz);
                case "RbxCorner" -> com.roblocraft.physics.ConvexShape.corner(hx, hy, hz);
                default -> com.roblocraft.physics.ConvexShape.cylinder(hx, hy, hz, 16);
            };
            primitiveHulls = made == null ? null : new com.roblocraft.physics.ConvexShape[] {made};
        }
        return primitiveHulls;
    }

    private void refreshHulls() {
        if (body == null) return;
        var next = hullShapes();
        if (next != body.hulls) { body.hulls = next; body.wake(); }
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        if(managed&&!level().isClientSide&&body!=null&&body.sleeping)PhysicsParts.manager((ServerLevel)level()).world.changed();
        super.onSyncedDataUpdated(key);
        stirTracker();
        dataVersion++;
        if (clientStatic != null) demoteStatic();
        if(key==EFFECTS){effectsFlag=!entityData.get(EFFECTS).isEmpty();if(level().isClientSide&&effectChanged!=null)effectChanged.accept(this);}
        if(key==DATA_SHARED_FLAGS_ID)sharedFlags=entityData.get(DATA_SHARED_FLAGS_ID);
        if(key==SLEEPING)sleepingFlag=entityData.get(SLEEPING);
        if(key==AVATAR_PART)avatarPartCache=entityData.get(AVATAR_PART);
        if(key==AVATAR_OWNER)bodyOwner=entityData.get(AVATAR_OWNER).orElse(null);
        if(key==OWNER)ownerId=entityData.get(OWNER);
        if(key==SIZE||key==ROTATION){boundsDirty=true;if(level().isClientSide&&largeSeen!=null&&body==null){boundsDirty=false;updateBounds();}}
        if(key==BUILDING){
            var tag=entityData.get(BUILDING);
            buildingShape=com.roblocraft.f3x.F3xProperties.shape(tag);
            buildingVisuals=!buildingShape.equals("Normal")||tag.contains("Mesh")||tag.contains("Surfaces")||tag.contains("Textures");
            buildingRevision++;
            slicesPosition=null;
            if(!buildingShape.equals("Seat")&&!buildingShape.equals("VehicleSeat"))ejectPassengers();
            if(body!=null&&"Ball".equals(buildingShape)&&!body.ball)body.asBall();
            refreshHulls();
        }
        if(key==SIZE)refreshHulls();
        if (key == OWNER && level().isClientSide && owner() < 0) netown.streamed = false;
        if (key == ANCHORED) anchored = entityData.get(ANCHORED);
        if (key == MATERIAL)
            material =
                    Material.values()[
                            Math.clamp(entityData.get(MATERIAL), 0, Material.values().length - 1)];
    }

    public void syncBody() {
        entityData.set(ANCHORED, anchored);
        if(getX()!=body.position.x||getY()!=body.position.y||getZ()!=body.position.z)setPos(body.position.x,body.position.y,body.position.z);
        if(body.sleeping||anchored){var old=entityData.get(ROTATION);var q=body.orientation;if(old.x!=(float)q.x||old.y!=(float)q.y||old.z!=(float)q.z||old.w!=(float)q.w)entityData.set(ROTATION,new Quaternionf(q));}
        entityData.set(SLEEPING, body.sleeping);
        updateBounds();
        if(body.sleeping)rememberSleep();else sleepKnown=false;
    }

    private final double[] sleepSnapshot=new double[10];
    private boolean sleepKnown;
    private void rememberSleep(){
        var b=body;var q=b.orientation;var h=b.halfExtents;var s=sleepSnapshot;
        s[0]=b.position.x;s[1]=b.position.y;s[2]=b.position.z;s[3]=q.x;s[4]=q.y;s[5]=q.z;s[6]=q.w;s[7]=h.x;s[8]=h.y;s[9]=h.z;
        sleepKnown=true;
    }

    public void unsettle(){sleepKnown=false;}

    public boolean sleepSettled(){
        if(!sleepKnown)return false;
        var b=body;
        if(!b.sleeping||!sentSleeping||anchored){sleepKnown=false;return false;}
        var q=b.orientation;var h=b.halfExtents;var s=sleepSnapshot;
        return s[0]==b.position.x&&s[1]==b.position.y&&s[2]==b.position.z&&s[3]==q.x&&s[4]==q.y&&s[5]==q.z&&s[6]==q.w&&s[7]==h.x&&s[8]==h.y&&s[9]==h.z&&getX()==s[0]&&getY()==s[1]&&getZ()==s[2];
    }

    public PartPosePayload.Pose pose() {
        var q = body.orientation;
        return new PartPosePayload.Pose(
                getId(),
                getX(),
                getY(),
                getZ(),
                (float) q.x,
                (float) q.y,
                (float) q.z,
                (float) q.w,
                body.sleeping);
    }

    /** Anchored parts are skipped by the per-tick pose batch, so a part something moves by hand (a Grab or Clone drag) sends its own pose. */
    public void pushPose() {
        if (body == null || level().isClientSide) return;
        var sender = PhysicsParts.manager((ServerLevel) level()).sender();
        int tick = (int) level().getGameTime();
        for (int i = 0; i < trackingPlayers.size(); i++) sender.sendExact(trackingPlayers.get(i), this, tick);
    }

    public boolean trackedBy(net.minecraft.server.level.ServerPlayer player) { return trackingPlayers.contains(player); }

    private final double[] sentPose = new double[7];
    private boolean sentPoseValid;

    public boolean poseChangedSinceSent() {
        if (!sentPoseValid || body == null) return true;
        var q = body.orientation;
        return getX() != sentPose[0] || getY() != sentPose[1] || getZ() != sentPose[2] || (float) q.x != (float) sentPose[3] || (float) q.y != (float) sentPose[4] || (float) q.z != (float) sentPose[5] || (float) q.w != (float) sentPose[6];
    }

    public void markPoseSent() {
        if (body == null) return;
        var q = body.orientation;
        sentPose[0] = getX(); sentPose[1] = getY(); sentPose[2] = getZ(); sentPose[3] = q.x; sentPose[4] = q.y; sentPose[5] = q.z; sentPose[6] = q.w;
        sentPoseValid = true;
    }

    public boolean needsSync() {
        boolean send = !body.sleeping || !sentSleeping;
        sentSleeping = body.sleeping;
        return send;
    }

    public void receive(PartPosePayload.Pose p) {
        if (netown.owned || netown.streamed) return;
        applyPose(p.x(), p.y(), p.z(), p.qx(), p.qy(), p.qz(), p.qw(), p.sleeping(), -1);
    }

    public void receive(double x, double y, double z, float qx, float qy, float qz, float qw, boolean sleeping, int serverTick) {
        if (netown.owned || netown.streamed) return;
        applyPose(x, y, z, qx, qy, qz, qw, sleeping, serverTick);
    }

    public void applyPose(double x, double y, double z, Quaternionf rotation, boolean sleeping) {
        applyPose(x, y, z, rotation.x, rotation.y, rotation.z, rotation.w, sleeping, -1);
    }

    private int lastPoseTick = -1;
    private boolean lastPoseSleeping;
    private long delayNanos = DELAY_NANOS, delayTarget = DELAY_NANOS;

    public void applyPose(double x, double y, double z, float qx, float qy, float qz, float qw, boolean sleeping, int serverTick) {
        if (clientStatic != null) {
            if (sleeping && sleepingFlag && currentPose.x == x && currentPose.y == y && currentPose.z == z && Math.abs(currentRotation.x - qx) < 1e-5f && Math.abs(currentRotation.y - qy) < 1e-5f && Math.abs(currentRotation.z - qz) < 1e-5f && Math.abs(currentRotation.w - qw) < 1e-5f) return;
            demoteStatic();
        }
        long now = System.nanoTime();
        var incoming = new Vec3(x, y, z);
        float length = (float) Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
        if (!(length > 1e-9f)) { qx = qy = qz = 0; qw = 1; length = 1; }
        int ticks = serverTick >= 0 && lastPoseTick >= 0 && !lastPoseSleeping ? Math.clamp(serverTick - lastPoseTick, 1, 16) : 1;
        if (serverTick >= 0) lastPoseTick = serverTick;
        lastPoseSleeping = sleeping;
        long spacing = ticks * SAMPLE_NANOS;
        if (receivedTick < 0) {
            for (int i = 0; i < 3; i++) { samplePose[i] = incoming; sampleRotation[i].set(qx / length, qy / length, qz / length, qw / length); sampleNanos[i] = now - (2 - i) * spacing; }
            currentRotation.set(qx / length, qy / length, qz / length, qw / length);
            previousPose = incoming;
        } else {
            long expected = sampleNanos[2] + spacing, error = now - expected;
            long time = Math.abs(error) <= SAMPLE_NANOS / 2 ? expected + error / 8 : Math.max(now, sampleNanos[2] + SAMPLE_NANOS / 5);
            long middle = time - sampleNanos[2] > 2 * spacing ? time - spacing : sampleNanos[2];
            sampleNanos[0] = sampleNanos[1] < middle ? sampleNanos[1] : middle - spacing;
            sampleNanos[1] = middle;
            sampleNanos[2] = time;
            var recycled = sampleRotation[0];
            samplePose[0] = samplePose[1]; samplePose[1] = samplePose[2]; samplePose[2] = incoming;
            sampleRotation[0] = sampleRotation[1]; sampleRotation[1] = sampleRotation[2]; sampleRotation[2] = recycled.set(qx / length, qy / length, qz / length, qw / length);
            previousPose = samplePose[1];
            currentRotation.set(sampleRotation[2]);
        }
        delayTarget = Math.max(DELAY_NANOS, spacing + 20_000_000L);
        if (delayTarget > delayNanos) delayNanos = delayTarget;
        currentPose = incoming;
        if(avatarPartCache>=0)avatarRenderPose.receive(currentPose,currentRotation);
        clientSpeed = currentPose.distanceTo(previousPose) * 20 / ticks;
        receivedTick = level().getGameTime();
        setPos(currentPose);
        if (sleeping) entityData.set(ROTATION, new Quaternionf(currentRotation));
        entityData.set(SLEEPING, sleeping);
        boundsDirty=false;
        updateBounds();
    }

    @Override
    protected boolean getSharedFlag(int flag) {
        return (sharedFlags&1<<flag)!=0;
    }

    @Override
    public boolean isCurrentlyGlowing() {
        return false;
    }

    private Vec3 probe=Vec3.ZERO;
    @Override
    public Vec3 getLightProbePosition(float partialTicks) {
        double y=getY()+getEyeHeight();
        if(probe.x!=getX()||probe.y!=y||probe.z!=getZ())probe=new Vec3(getX(),y,getZ());
        return probe;
    }

    public boolean clientMoving() { return receivedTick >= 0 && !sleepingFlag && (sampleNanos[2] > System.nanoTime() - 400_000_000L); }

    public Vec3 currentPose() { return receivedTick < 0 ? position() : currentPose; }
    public Quaternionf currentRotation() { return rotation(); }

    private int segment;
    private double segmentAlpha;
    private void locate() {
        long drawn = System.nanoTime() - delayNanos;
        segment = drawn >= sampleNanos[1] ? 1 : 0;
        segmentAlpha = Math.clamp((drawn - sampleNanos[segment]) / (double) (sampleNanos[segment + 1] - sampleNanos[segment]), 0, 1);
    }

    public Vec3 interpolatedPosition(float partial) {
        if(avatarPart()>=0&&avatarRenderPose.initialized())return avatarRenderPose.position(partial);
        if (receivedTick < 0) return position();
        locate();
        return samplePose[segment].lerp(samplePose[segment + 1], segmentAlpha);
    }

    public Quaternionf interpolatedRotation(float partial) {
        if(avatarPart()>=0&&avatarRenderPose.initialized())return avatarRenderPose.rotation(partial);
        if (receivedTick < 0) return rotation();
        locate();
        return new Quaternionf(sampleRotation[segment]).slerp(sampleRotation[segment + 1], (float) segmentAlpha);
    }

    public void interpolate(float partial,long now,Vector3d position,Quaternionf rotation){
        if(avatarPartCache>=0&&avatarRenderPose.initialized()){avatarRenderPose.position(partial,position);avatarRenderPose.rotation(partial,rotation);return;}
        if(receivedTick<0){position.set(getX(),getY(),getZ());rotation.set(entityData.get(ROTATION));return;}
        if(delayNanos>delayTarget)delayNanos=Math.max(delayTarget,delayNanos-1_000_000L);
        long drawn=now-delayNanos;
        if(drawn>=sampleNanos[2]){var last=samplePose[2];position.set(last.x,last.y,last.z);rotation.set(sampleRotation[2]);return;}
        int at=drawn>=sampleNanos[1]?1:0;
        double alpha=Math.clamp((drawn-sampleNanos[at])/(double)(sampleNanos[at+1]-sampleNanos[at]),0,1);
        var a=samplePose[at];var b=samplePose[at+1];
        position.set(a.x+(b.x-a.x)*alpha,a.y+(b.y-a.y)*alpha,a.z+(b.z-a.z)*alpha);
        rotation.set(sampleRotation[at]).slerp(sampleRotation[at+1],(float)alpha);
    }


    public Vector3d interpolatedPosition(float partial,Vector3d out){
        if(avatarPart()>=0&&avatarRenderPose.initialized())return avatarRenderPose.position(partial,out);
        if(receivedTick<0)return out.set(getX(),getY(),getZ());
        locate();
        var a=samplePose[segment];var b=samplePose[segment+1];
        return out.set(net.minecraft.util.Mth.lerp(segmentAlpha,a.x,b.x),net.minecraft.util.Mth.lerp(segmentAlpha,a.y,b.y),net.minecraft.util.Mth.lerp(segmentAlpha,a.z,b.z));
    }
    public Quaternionf interpolatedRotation(float partial,Quaternionf out){
        if(avatarPart()>=0&&avatarRenderPose.initialized())return avatarRenderPose.rotation(partial,out);
        if(receivedTick<0)return out.set(entityData.get(ROTATION));
        locate();
        return out.set(sampleRotation[segment]).slerp(sampleRotation[segment + 1],(float)segmentAlpha);
    }

    private void updateBounds() {
        updatePartBounds();
        LargeParts.update(this);
    }

    @Override
    protected AABB makeBoundingBox() {
        if(body!=null||!sizeKnown())return super.makeBoundingBox();
        return partBounds(getX(),getY(),getZ());
    }

    private boolean sizeKnown(){var s=entityData.get(SIZE);return s!=null&&s.x>0&&s.y>0&&s.z>0;}

    private void updatePartBounds() {
        if(body!=null){
            double ex=0,ey=0,ez=0;for(int i=0;i<3;i++){double h=body.halfExtents.get(i);ex+=Math.abs(body.axes[i].x)*h;ey+=Math.abs(body.axes[i].y)*h;ez+=Math.abs(body.axes[i].z)*h;}
            double x=body.position.x,y=body.position.y,z=body.position.z;AABB old=getBoundingBox();
            if(old.minX!=x-ex||old.minY!=y-ey||old.minZ!=z-ez||old.maxX!=x+ex||old.maxY!=y+ey||old.maxZ!=z+ez)setBoundingBox(new AABB(x-ex,y-ey,z-ez,x+ex,y+ey,z+ez));return;
        }
        setBoundingBox(partBounds(getX(),getY(),getZ()));
    }

    private AABB partBounds(double cx,double cy,double cz) {
        Vector3f half = size().mul(.5f);
        Quaternionf q = currentRotation == null ? new Quaternionf(entityData.get(ROTATION)) : rotation();
        Vector3f x = q.transform(new Vector3f(half.x, 0, 0)),
                y = q.transform(new Vector3f(0, half.y, 0)),
                z = q.transform(new Vector3f(0, 0, half.z));
        double ex = Math.abs(x.x) + Math.abs(y.x) + Math.abs(z.x),
                ey = Math.abs(x.y) + Math.abs(y.y) + Math.abs(z.y),
                ez = Math.abs(x.z) + Math.abs(y.z) + Math.abs(z.z);
        return new AABB(cx - ex, cy - ey, cz - ez, cx + ex, cy + ey, cz + ez);
    }

    boolean managed,managedAnchored,crater,settledNow;

    @Override
    public boolean addTag(String tag) {
        boolean added = super.addTag(tag);
        if (added && tag.equals("roblocraft_crater")) crater = true;
        return added;
    }

    @Override
    public boolean removeTag(String tag) {
        boolean removed = super.removeTag(tag);
        if (removed && tag.equals("roblocraft_crater")) crater = false;
        return removed;
    }

    private void sleepingTick() {
        if (!managed || managedAnchored != anchored) PhysicsParts.manager((ServerLevel) level()).add(this);
        if (lifetime >= 0 && com.roblocraft.DebrisRule.enabled((ServerLevel)level()) && (lifetime == 0 || !getTags().contains("roblocraft_drag") && --lifetime == 0)) expire();
        if (getY() < level().getMinBuildHeight() - 64) discard();
    }

    private long boundsRevision = -1;
    boolean idleAnchored() { return anchored && managed && managedAnchored && characterArmed && lifetime < 0 && !boundsDirty && body.poseRevision() == boundsRevision && !isPassenger(); }
    private boolean boundsMoved() {
        long revision = body.poseRevision();
        if (revision == boundsRevision) return false;
        boundsRevision = revision;
        var p = body.position;
        var q = body.orientation;
        var h = body.halfExtents;
        if (boundsX == p.x && boundsY == p.y && boundsZ == p.z && boundsQx == q.x && boundsQy == q.y && boundsQz == q.z && boundsQw == q.w && boundsHx == h.x && boundsHy == h.y && boundsHz == h.z) return false;
        boundsX = p.x; boundsY = p.y; boundsZ = p.z; boundsQx = q.x; boundsQy = q.y; boundsQz = q.z; boundsQw = q.w; boundsHx = h.x; boundsHy = h.y; boundsHz = h.z;
        return true;
    }

    private void clientTick() {
        if(avatarPart()>=0&&avatarRenderPose.initialized())avatarRenderPose.tick();
        firstTick=false;
        if(boundsDirty||body!=null){boundsDirty=false;updateBounds();}
    }

    @Override
    public void tick() {
        if(level().isClientSide){clientTick();return;}
        if(!characterArmed){if(characterCollision())characterArmed=true;else if(level().getGameTime()-born>=60)setCharacterCollision(true);}
        if (body != null && body.sleeping) { sleepingTick(); return; }
        if (body != null && anchored && managed && managedAnchored && !isPassenger()) {
            sleepingTick();
            if (boundsDirty || boundsMoved()) { boundsDirty = false; updateBounds(); }
            return;
        }
        super.tick();
        if (!level().isClientSide) {
            PhysicsParts.manager((ServerLevel) level()).add(this);
            if (com.roblocraft.DebrisRule.enabled((ServerLevel)level()) && (lifetime == 0 || lifetime > 0 && !getTags().contains("roblocraft_drag") && --lifetime == 0)) expire();
            if (getY() < level().getMinBuildHeight() - 64) discard();
        }
        updateBounds();
    }

    @Override
    public boolean isPickable() {
        return !isRemoved() && !(level().isClientSide && hiddenBody());
    }

    @Override
    public boolean updateFluidHeightAndDoFluidPushing(net.minecraft.tags.TagKey<net.minecraft.world.level.material.Fluid> fluid,double speed){
        return !(scriptOwned&&body!=null)&&!LargeParts.huge(this)&&super.updateFluidHeightAndDoFluidPushing(fluid,speed);
    }

    @Override
    public boolean canBeCollidedWith() {
        if (!level().isClientSide && remoteOwned()) return false;
        return !isRemoved() && canCollide()
                && (f3x() || anchored || sleeping()
                        || (body == null ? clientSpeed < 1 : body.linearVelocity.length() < 1));
    }

    @Override
    public boolean canCollideWith(Entity other) {
        return (!(other instanceof net.minecraft.world.entity.LivingEntity)||characterCollision())&&canBeCollidedWith() && !other.isPassengerOfSameVehicle(this);
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return !anchored && !isRemoved();
    }

    @Override
    public net.minecraft.world.InteractionResult interact(Player player,net.minecraft.world.InteractionHand hand) {
        if(!buildingShape.equals("Seat")&&!buildingShape.equals("VehicleSeat"))return net.minecraft.world.InteractionResult.PASS;
        if(player.isSpectator()||!player.isAlive())return net.minecraft.world.InteractionResult.PASS;
        if(!level().isClientSide){
            if(player.getVehicle()==this)player.stopRiding();
            else if(!isVehicle())player.startRiding(this);
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    protected void positionRider(Entity passenger,Entity.MoveFunction move) {
        if(hasPassenger(passenger)){
            Vec3 seat=com.roblocraft.f3x.F3xGeometry.seatPosition(this);
            move.accept(passenger,seat.x,seat.y,seat.z);
        }
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        Vec3 center=com.roblocraft.f3x.F3xGeometry.seatPosition(this);
        double offset=Math.max(size().x,size().z)*.5+passenger.getBbWidth()+.2;
        for(int i=0;i<4;i++){
            double angle=i*Math.PI*.5;
            Vec3 candidate=center.add(Math.cos(angle)*offset,.05,Math.sin(angle)*offset);
            AABB bounds=passenger.getBoundingBox().move(candidate.subtract(passenger.position()));
            if(level().noCollision(passenger,bounds))return candidate;
        }
        return center.add(0,passenger.getBbHeight()+.1,0);
    }

    @Override
    public void push(Entity other) {
        if (!level().isClientSide && other instanceof LivingEntity && body != null && !remoteOwned() && !com.roblocraft.luau.mc.LuauServer.seated(other)) {
            Vec3 v = other.getDeltaMovement();
            PhysicsParts.applyImpulse(
                    this, new Vec3(v.x * body.mass * 4, 0, v.z * body.mass * 4), position(), false);
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!level().isClientSide && com.roblocraft.luau.mc.NpcDamage.humanoid(this) != null && source.getEntity() instanceof LivingEntity attacker) {
            return com.roblocraft.luau.mc.NpcDamage.melee(this, attacker);
        }
        if (scriptOwned) return false;
        if (source.getEntity() instanceof Player && !isRemoved()) {
            if (!level().isClientSide) breakPart((Player)source.getEntity());
            return true;
        }
        return false;
    }

    private void expire() {
        if (level() instanceof ServerLevel server && blockState() != null && !f3x() && !scriptOwned && avatarPart() < 0) {
            BlockState state = blockState();
            var pos = net.minecraft.core.BlockPos.containing(position());
            server.levelEvent(2001, pos, net.minecraft.world.level.block.Block.getId(state));
            if (converted && server.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOBLOCKDROPS)) {
                var loot=new net.minecraft.world.level.storage.loot.LootParams.Builder(server)
                    .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN,position())
                    .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.TOOL,net.minecraft.world.item.ItemStack.EMPTY);
                if(getTags().contains("roblocraft_tnt_decay"))loot.withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.EXPLOSION_RADIUS,4f);
                for(var item:state.getDrops(loot))spawnAtLocation(item);
            }
        }
        discard();
    }

    public void breakPart() { breakPart(null); }

    public void breakPart(Player player) {
        if (level() instanceof ServerLevel server) {
            BlockState state = blockState();
            if (state != null && player != null && com.roblocraft.gear.GearRules.drops(converted,player.isCreative(),player.hasCorrectToolForDrops(state))) {
                var pos = net.minecraft.core.BlockPos.containing(position());
                for (var item : net.minecraft.world.level.block.Block.getDrops(state,server,pos,null,player,player.getMainHandItem())) spawnAtLocation(item);
            } else server.sendParticles(ParticleTypes.POOF,getX(),getY(),getZ(),8,.2,.2,.2,.02);
            discard();
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        Vector3f size = size();
        Quaternionf q = body == null ? rotation() : new Quaternionf(body.orientation);
        tag.putFloat("SizeX", size.x);
        tag.putFloat("SizeY", size.y);
        tag.putFloat("SizeZ", size.z);
        tag.putFloat("QX", q.x);
        tag.putFloat("QY", q.y);
        tag.putFloat("QZ", q.z);
        tag.putFloat("QW", q.w);
        if (avatarOwner() != null) tag.putUUID("AvatarOwner", avatarOwner());
        tag.putInt("Avatar", avatarId());
        tag.putInt("AvatarPart", avatarPart());
        tag.putInt("Color", color());
        tag.putString("Material", material.name());
        tag.putBoolean("ForceField", forceField());
        tag.putBoolean("Anchored", anchored);
        tag.putBoolean("F3x",f3x());
        tag.put("Effects",effects());
        tag.put("Building",building());
        tag.putBoolean("CanCollide", canCollide());
        tag.putBoolean("CharacterCollision",characterCollision());
        tag.putFloat("Transparency", transparency());
        tag.putFloat("Reflectance", reflectance());
        tag.putBoolean("Converted", converted);
        tag.putBoolean("Sleeping", sleeping());
        tag.putInt("Lifetime", lifetime);
        tag.putLong("Born", born);
        if (blockState() != null) tag.put("Block", NbtUtils.writeBlockState(blockState()));
        tag.putInt("PaintTint", paintTint());
        Vector3d v = body == null ? savedVelocity : body.linearVelocity,
                w = body == null ? savedAngular : body.angularVelocity;
        tag.putDouble("VX", v.x);
        tag.putDouble("VY", v.y);
        tag.putDouble("VZ", v.z);
        tag.putDouble("WX", w.x);
        tag.putDouble("WY", w.y);
        tag.putDouble("WZ", w.z);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        try {
            material = Material.valueOf(tag.getString("Material"));
        } catch (IllegalArgumentException e) {
            material = Material.Plastic;
        }
        entityData.set(F3X,tag.getBoolean("F3x"));
        setForceField(tag.getBoolean("ForceField"));
        setEffects(tag.getCompound("Effects"));
        setBuilding(tag.getCompound("Building"));
        setCanCollide(!tag.contains("CanCollide") || tag.getBoolean("CanCollide"));
        setTransparency(Math.clamp(tag.getFloat("Transparency"),0,1));
        setReflectance(Math.clamp(tag.getFloat("Reflectance"),0,1));
        anchored = tag.getBoolean("Anchored");
        converted = tag.getBoolean("Converted");
        setCharacterCollision(!tag.contains("CharacterCollision")||tag.getBoolean("CharacterCollision"));
        BlockState state =
                tag.contains("Block")
                        ? NbtUtils.readBlockState(
                                level().holderLookup(Registries.BLOCK), tag.getCompound("Block"))
                        : null;
        int tint = tag.contains("PaintTint") ? tag.getInt("PaintTint") : -1;
        if (tag.contains("DropBlock")) {
            state = NbtUtils.readBlockState(level().holderLookup(Registries.BLOCK), tag.getCompound("DropBlock"));
            tint = com.roblocraft.gear.SubspaceMineEntity.HOT_PINK;
        }
        setPaintTint(tint);
        configure(
                new Vector3f(
                        Math.max(.01f, tag.getFloat("SizeX")),
                        Math.max(.01f, tag.getFloat("SizeY")),
                        Math.max(.01f, tag.getFloat("SizeZ"))),
                new Quaternionf(
                        tag.getFloat("QX"),
                        tag.getFloat("QY"),
                        tag.getFloat("QZ"),
                        tag.getFloat("QW")),
                material,
                tag.getInt("Color"),
                state,
                tag.getInt("Lifetime"),
                tag.getBoolean("Sleeping"));
        if (tag.hasUUID("AvatarOwner")) setAvatarOwner(tag.getUUID("AvatarOwner"));
        if (tag.contains("AvatarPart") && tag.getInt("AvatarPart") >= 0) setAvatarPart(tag.getInt("Avatar"), tag.getInt("AvatarPart"));
        born = tag.getLong("Born");
        crater = getTags().contains("roblocraft_crater");
        savedVelocity.set(tag.getDouble("VX"), tag.getDouble("VY"), tag.getDouble("VZ"));
        savedAngular.set(tag.getDouble("WX"), tag.getDouble("WY"), tag.getDouble("WZ"));
    }
}
