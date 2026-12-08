package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxBrickColor;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxColor3;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayList;
import java.util.function.Consumer;

public class BasePart extends Instance {
    public RbxCFrame cframe = RbxCFrame.IDENTITY;
    public float sx = 4, sy = 1.2f, sz = 2;
    public boolean anchored;
    public boolean canCollide = true;
    public boolean canTouch = true;
    public boolean canQuery = true;
    public boolean locked;
    public boolean massless;
    public float transparency;
    public float reflectance;
    public RbxColor3 color = RbxBrickColor.byNumber(194).color;
    public String material = "Plastic";
    public String shape = "Block";
    public String formFactor = "Brick";
    public String collisionGroup="Default";
    public LuaVector velocity = new LuaVector(0f, 0f, 0f);
    public LuaVector angularVelocity = new LuaVector(0f, 0f, 0f);
    public Object hostHandle;
    public int replicatedEntity;
    public int localMask;
    public float localFade;
    public Player netOwner;
    public boolean netHeld;
    public float[] syncPose;
    public int velocityHeld;
    public LuaVector pendingImpulse;
    public LuaVector pendingImpulseAt;
    public LuaVector pendingAngularImpulse;
    public final byte[] surface = {1, 2, 0, 0, 0, 0};
    public int surfaceBits() {
        int bits = 0;
        for (int i = 0; i < 6; i++) bits |= (surface[i] & 15) << (i * 4);
        return bits;
    }
    public int rootPriority;
    public RbxCFrame pivotOffset = RbxCFrame.IDENTITY;
    public boolean movingAlone;
    long scriptMoves;
    boolean cframeOnly;
    public boolean neutral = true;
    public int forceFieldDuration = 10;
    public boolean spawnEnabled = true;
    public RbxBrickColor spawnTeamColor = RbxBrickColor.byNumber(194);
    public boolean allowTeamChangeOnTouch;
    public com.roblocraft.luau.env.types.RbxPhysicalProperties customPhys;
    public Player characterOwner;
    public Player bodyRootOf;
    public int characterLimb = -1;
    final ArrayList<BasePart> touching = new ArrayList<>();
    final ArrayList<BasePart> touchConfirmed = new ArrayList<>();
    boolean touchPrimed;
    boolean touchMoved;
    boolean touchDirty = true;
    boolean touchWasListening;
    int touchSweep;
    int touchEpoch;
    int qx0 = Integer.MAX_VALUE, qy0, qz0, qx1, qy1, qz1;
    boolean qLarge, qInGrid;

    BasePart(RbxEnv env, ClassDesc cls) {
        super(env, cls);
        if (cls.name.equals("Part") || cls.name.equals("SpawnLocation")) {
            sx = 4;
            sy = 1.2f;
            sz = 2;
        }
    }

    @Override
    protected int memorySize() {
        return 1024;
    }

    public LuaVector position() {
        return new LuaVector(cframe.x, cframe.y, cframe.z);
    }

    public void bindEntity(int id) {
        if (replicatedEntity != 0 && replicatedEntity != id && env.byEntity.get(replicatedEntity) == this) env.byEntity.remove(replicatedEntity);
        replicatedEntity = id;
        if (id != 0) env.byEntity.put(id, this);
    }

    public int mcEntityId() {
        if (hostHandle instanceof net.minecraft.world.entity.Entity entity) return entity.getId();
        return replicatedEntity;
    }

    public static boolean finite(RbxCFrame c) {
        return Float.isFinite(c.x) && Float.isFinite(c.y) && Float.isFinite(c.z) && Float.isFinite(c.r00) && Float.isFinite(c.r01) && Float.isFinite(c.r02)
            && Float.isFinite(c.r10) && Float.isFinite(c.r11) && Float.isFinite(c.r12) && Float.isFinite(c.r20) && Float.isFinite(c.r21) && Float.isFinite(c.r22);
    }

    public void setCFrameInternal(RbxCFrame cf, boolean fromHost) {
        if (!fromHost && !finite(cf)) {
            env.output.warn("Ignored a non-finite CFrame assigned to " + fullName(), env.currentScript());
            return;
        }
        if (cframe.x == cf.x && cframe.y == cf.y && cframe.z == cf.z && cframe.r00 == cf.r00 && cframe.r01 == cf.r01 && cframe.r02 == cf.r02
            && cframe.r10 == cf.r10 && cframe.r11 == cf.r11 && cframe.r12 == cf.r12 && cframe.r20 == cf.r20 && cframe.r21 == cf.r21 && cframe.r22 == cf.r22)
            return;
        if (!fromHost && !env.applying && characterOwner != null) {
            if (name.equals("HumanoidRootPart") || name.equals("Torso")) {
                env.players().moveCharacter(characterOwner, cf);
                announceMove();
            }
            return;
        }
        if (!fromHost && !env.applying && bodyRootOf != null && !anchored) {
            env.players().moveCharacter(bodyRootOf, cf);
            announceMove();
            return;
        }
        cframe = cf;
        if (env.touches.primed(this)) touchMoved = true;
        touchDirty = true;
        if (!fromHost) scriptMoves++;
        env.joints.partChanged(this);
        env.queries.update(this);
        if (!fromHost && !env.applying) env.host.partChanged(this, "CFrame");
        boolean replicate = !(fromHost && (hostHandle instanceof net.minecraft.world.entity.Entity || replicatedEntity != 0));
        if (fromHost) {
            simulatedChange("CFrame", replicate);
            simulatedChange("Position", replicate);
            simulatedChange("Orientation", replicate);
            simulatedChange("Rotation", replicate);
            return;
        }
        changed("CFrame", replicate);
        if (cframeOnly) return;
        changed("Position", replicate);
        changed("Orientation", replicate);
        changed("Rotation", replicate);
    }

    private void announceMove() {
        changed("CFrame", false);
        changed("Position", false);
        changed("Orientation", false);
        changed("Rotation", false);
    }

    public void setCFrame(RbxCFrame cf) {
        if (!env.applying && characterOwner == null && bodyRootOf == null && inWorld() && finite(cf)) env.joints.carry(this, cf);
        setCFrameInternal(cf, false);
    }

    public void place(RbxCFrame cf) {
        if (characterOwner != null || bodyRootOf != null || env.applying || !inWorld() || !finite(cf)) { setCFrameInternal(cf, false); return; }
        env.joints.placed(this, cf);
        movingAlone = true;
        try { setCFrameInternal(cf, false); } finally { movingAlone = false; }
    }

    public void setSize(float x, float y, float z) {
        float minimum = 0.001f;
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) {
            env.output.warn("Ignored a non-finite Size assigned to " + fullName(), env.currentScript());
            return;
        }
        sx = Math.clamp(x, minimum, 2048f);
        sy = Math.clamp(y, minimum, 2048f);
        sz = Math.clamp(z, minimum, 2048f);
        env.joints.partChanged(this);
        env.queries.update(this);
        env.host.partChanged(this, "Size");
        changed("Size");
    }

    public double robloxMass() {
        double volume;
        if ("Ball".equals(shape)) {
            double radius = Math.min(sx, Math.min(sy, sz)) / 2.0;
            volume = 4.0 / 3.0 * Math.PI * radius * radius * radius;
        } else if ("Cylinder".equals(shape)) {
            double radius = Math.min(sy, sz) / 2.0;
            volume = Math.PI * radius * radius * sx;
        } else {
            volume = (double) sx * sy * sz;
            if (isA("WedgePart") || "Wedge".equals(shape)) volume *= 0.5;
            else if (isA("CornerWedgePart") || "CornerWedge".equals(shape)) volume /= 3.0;
        }
        return volume * (customPhys != null ? customPhys : com.roblocraft.luau.env.types.RbxPhysicalProperties.forMaterial(material)).density;
    }

    public float[] shapeCenter() { return null; }

    public float[] localCenterOfMass() {
        if (isA("WedgePart") || "Wedge".equals(shape)) return new float[] {0f, -sy / 6f, sz / 6f};
        if (isA("CornerWedgePart") || "CornerWedge".equals(shape)) return new float[] {sx / 8f, -sy / 4f, -sz / 8f};
        return null;
    }

    public RbxCFrame bodyFrame() {
        float[] center = shapeCenter();
        if (center == null) return cframe;
        float[] p = cframe.pointToWorld(center[0], center[1], center[2]);
        return new RbxCFrame(p[0], p[1], p[2], cframe.r00, cframe.r01, cframe.r02, cframe.r10, cframe.r11, cframe.r12, cframe.r20, cframe.r21, cframe.r22);
    }

    public RbxCFrame fromBody(RbxCFrame body) {
        float[] center = shapeCenter();
        if (center == null) return body;
        float[] p = body.pointToWorld(-center[0], -center[1], -center[2]);
        return new RbxCFrame(p[0], p[1], p[2], body.r00, body.r01, body.r02, body.r10, body.r11, body.r12, body.r20, body.r21, body.r22);
    }

    public void hostChanged(String property) {
        changed(property);
    }

    @Override
    public RbxSignal event(String name) {
        RbxSignal s = super.event(name);
        if (name.equals("Touched") || name.equals("TouchEnded")) env.touches.refresh(this);
        return s;
    }

    void set(String property, Runnable apply) {
        apply.run();
        if (property.equals("Anchored")) { env.touches.refresh(this); env.joints.anchorChanged(this); }
        else env.joints.partChanged(this);
        if (env.pathGrid != null && (property.equals("CanCollide") || property.equals("Material"))) env.pathGrid.touch(this);
        env.host.partChanged(this, property);
        changed(property);
    }

    @Override
    protected void onWorldChanged(boolean inWorld) {
        env.joints.dirty();
        env.queries.update(this);
        if (inWorld) env.host.partAdded(this);
        else {
            env.joints.removeSurfaceJoints(this);
            env.host.partRemoved(this);
            endAllTouches();
        }
        env.touches.membershipChanged(this, inWorld);
    }

    void endAllTouches() {
        for (BasePart other : new ArrayList<>(touching)) env.touches.end(this, other);
    }

    @Override
    protected void onDestroyed() {
        if (replicatedEntity != 0 && env.byEntity.get(replicatedEntity) == this) env.byEntity.remove(replicatedEntity);
        endAllTouches();
    }

    @Override
    protected void copyPropertiesTo(Instance copy) {
        BasePart p = (BasePart) copy;
        p.cframe = cframe;
        p.sx = sx;
        p.sy = sy;
        p.sz = sz;
        p.anchored = anchored;
        p.canCollide = canCollide;
        p.canTouch = canTouch;
        p.canQuery = canQuery;
        p.locked = locked;
        p.massless = massless;
        p.transparency = transparency;
        p.reflectance = reflectance;
        p.color = color;
        p.material = material;
        p.shape = shape;
        p.formFactor = formFactor;
        p.collisionGroup=collisionGroup;
        p.velocity=velocity;p.angularVelocity=angularVelocity;
        p.neutral = neutral;
        p.forceFieldDuration = forceFieldDuration;
        p.spawnEnabled = spawnEnabled;
        p.spawnTeamColor = spawnTeamColor;
        p.allowTeamChangeOnTouch = allowTeamChangeOnTouch;
        p.customPhys = customPhys;
        System.arraycopy(surface, 0, p.surface, 0, 6);
        p.rootPriority = rootPriority;
        p.pivotOffset = pivotOffset;
    }

    @Override
    protected void traceExtra(Consumer<Object> marker) {
        for (BasePart t : touching) marker.accept(t.userdata(env));
    }
}
