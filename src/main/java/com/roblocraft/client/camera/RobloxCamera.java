package com.roblocraft.client.camera;

import com.roblocraft.client.RobloxPlayerState;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import com.roblocraft.mixin.client.CameraAccess;
import com.roblocraft.mixin.client.GameRendererAccess;
import static com.roblocraft.humanoid.RobloxConstants.*;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

public final class RobloxCamera {
    public static final RobloxCamera INSTANCE = new RobloxCamera();
    private double zoom = CAMERA_START;
    private float yaw;
    private float pitch = (float)Math.toDegrees(Math.atan(CAMERA_SPAWN_TILT));
    private boolean shiftLock;
    private boolean orbit;
    private boolean arrowForward,arrowBack;
    private boolean temporaryGrab;
    private double savedX, savedY;
    private double actualDistance = CAMERA_START;
    private float transparency;
    private double fade;
    private boolean fading;
    private double popHistory, lastZoomLevel;
    private Vec3 aliveFocus;
    private Vec3 probeFocus=Vec3.ZERO;
    public Vec3 probeFocus(){return probeFocus;}
    private long lastFrame,lastUserPan;
    private Vec3 followPosition;
    private double tweenSpeed;
    private boolean wasActive;
    private CameraType previousType = CameraType.FIRST_PERSON;
    public String moduleMovement;
    public boolean moduleFirstPerson;
    public boolean scriptable;
    public boolean fixed;
    public boolean fovSet;
    public double scriptFov = CAMERA_FOV;
    public double zoomMin = CAMERA_MIN;
    public double zoomMax = CAMERA_MAX;
    public Vec3 scriptPos = Vec3.ZERO;
    public float scriptYaw;
    public float scriptPitch;
    public final org.joml.Quaternionf scriptRotation = new org.joml.Quaternionf();
    public Vec3 subjectPoint;
    public float[] cameraOffset;
    public static final int POPPER_SKIP_CAP = 4096;
    private final IntOpenHashSet popperSkip = new IntOpenHashSet();
    public String cursorMode = "Default";
    public boolean cursorShown = true;
    private Vec3 fixedHold;
    public double lockX, lockY;

    public float getYaw() { return yaw; }
    public float getPitch() { return pitch; }
    public double getZoom() { return zoom; }
    public double distance() { return actualDistance; }
    public float getLocalTransparency() { return transparency; }
    public boolean firstPerson() { return zoom < CAMERA_FIRST_PERSON; }
    public boolean cameraRelative() { return firstPerson() || shiftLock; }
    public boolean shiftLocked() { return shiftLock; }
    public boolean freeCursor() { return active() && !cameraRelative() && !orbit; }
    public boolean active() { return RobloxPlayerState.INSTANCE.active(); }
    public boolean orbitGrab() { return temporaryGrab && !cameraRelative(); }
    public double cursorX() { var mc=Minecraft.getInstance(); try{if(com.roblocraft.client.ui.GuiInput.hasModal()){if(orbitGrab())return savedX;return mc.mouseHandler.xpos();}}catch(RuntimeException ex){com.roblocraft.Roblocraft.LOGGER.warn("Gui modal check failed",ex);} return cameraRelative()?mc.getWindow().getScreenWidth()/2.0:orbitGrab()?savedX:mc.mouseHandler.xpos(); }
    public double cursorY() { var mc=Minecraft.getInstance(); try{if(com.roblocraft.client.ui.GuiInput.hasModal()){if(orbitGrab())return savedY;return mc.mouseHandler.ypos();}}catch(RuntimeException ex){com.roblocraft.Roblocraft.LOGGER.warn("Gui modal check failed",ex);} return cameraRelative()?mc.getWindow().getScreenHeight()/2.0:orbitGrab()?savedY:mc.mouseHandler.ypos(); }
    public boolean orbitMove(double x,double y) {
        if(!orbitGrab())return false;
        if(x!=savedX||y!=savedY) {
            rotate(x-savedX,y-savedY);
            GLFW.glfwSetCursorPos(Minecraft.getInstance().getWindow().getWindow(),savedX,savedY);
        }
        return true;
    }
    public boolean wantsGrab() {
        try{if(com.roblocraft.client.ui.GuiInput.hasModal())return false;}catch(RuntimeException ex){com.roblocraft.Roblocraft.LOGGER.warn("Gui modal check failed",ex);}
        return lockedCursor() || cameraRelative() && !com.roblocraft.client.ui.AvatarContextMenu.open() || orbit;
    }
    public boolean lockedCursor() { return "LockCenter".equals(cursorMode) || "LockCurrentPosition".equals(cursorMode); }
    public void applyCursor() {
        var mc = Minecraft.getInstance();
        if ("LockCurrentPosition".equals(cursorMode)) { lockX = mc.mouseHandler.xpos(); lockY = mc.mouseHandler.ypos(); }
        long window = mc.getWindow().getWindow();
        if (!cursorShown && mc.screen == null) GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_HIDDEN);
        else if (!wantsGrab() && mc.screen == null) GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
        syncMouse();
    }
    public void spawn(LocalPlayer player) {
        yaw = player.getYRot(); pitch = (float)Math.toDegrees(Math.atan(CAMERA_SPAWN_TILT));
        lastFrame = 0; aliveFocus = null;followPosition=null;tweenSpeed=0;popHistory=0;fading=false;
    }
    public void resetZoom() { zoom = CAMERA_START; actualDistance = zoom; }
    public void behindCharacter() {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        yaw = player.yBodyRot; pitch = (float)Math.toDegrees(Math.atan(CAMERA_SPAWN_TILT));
        followPosition=null;tweenSpeed=0;
        writeFirstPerson();
    }
    public void setView(float yaw, float pitch, double distance) {
        this.yaw = yaw; this.pitch = pitch; zoom = distance; actualDistance = distance;followPosition=null;
        writeFirstPerson();
        syncMouse();
    }
    /** First person aims the player itself, which is how Minecraft enacts the CameraRelative rotation. */
    private void writeFirstPerson() {
        var player = Minecraft.getInstance().player;
        if (firstPerson() && player != null) { player.setYRot(yaw); player.setXRot(pitch); }
    }
    public void modeChanged() {
        var mc = Minecraft.getInstance();
        RightClickInput.cancel();
        releaseOrbitMouse();
        orbit = false;
        if (!RobloxPlayerState.INSTANCE.isEnabled()) { mc.options.setCameraType(previousType); if (mc.screen == null) mc.mouseHandler.grabMouse(); }
        else { previousType = mc.options.getCameraType(); syncMouse(); }
    }
    public void shiftLock() { if(!com.roblocraft.client.ui.UiConfig.shiftLockEnabled)return;shiftLock = !shiftLock;followPosition=null; syncMouse(); }
    public void shiftLockAllowedChanged(){if(!com.roblocraft.client.ui.UiConfig.shiftLockEnabled)shiftLock=false;syncMouse();}
    public void orbitAt(double x, double y) {
        savedX=x; savedY=y; orbit=true;
        temporaryGrab=true;
        var mc=Minecraft.getInstance();
        var access=(com.roblocraft.mixin.client.MouseAccess)mc.mouseHandler;
        access.robloxGrabbed(true);
        access.robloxDeltaX(0); access.robloxDeltaY(0);
        GLFW.glfwSetInputMode(mc.getWindow().getWindow(),GLFW.GLFW_CURSOR,GLFW.GLFW_CURSOR_HIDDEN);
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(),savedX,savedY);
        double[] currentX=new double[1],currentY=new double[1];
        GLFW.glfwGetCursorPos(mc.getWindow().getWindow(),currentX,currentY);
        access.robloxCursorX(currentX[0]); access.robloxCursorY(currentY[0]); access.robloxIgnoreMove(true);
    }
    public void orbit(boolean down) {
        if(down && !orbit) {
            double[] x=new double[1],y=new double[1];
            GLFW.glfwGetCursorPos(Minecraft.getInstance().getWindow().getWindow(),x,y);
            orbitAt(x[0],y[0]);
        } else if(!down) { orbit=false; releaseOrbitMouse(); syncMouse(); }
    }
    public boolean releaseOrbitMouse() {
        if(!temporaryGrab)return false;
        temporaryGrab=false; orbit=false;
        var mc=Minecraft.getInstance();
        var access=(com.roblocraft.mixin.client.MouseAccess)mc.mouseHandler;
        long window=mc.getWindow().getWindow();
        access.robloxGrabbed(false);
        GLFW.glfwSetInputMode(window,GLFW.GLFW_CURSOR,GLFW.GLFW_CURSOR_NORMAL);
        GLFW.glfwSetCursorPos(window,savedX,savedY);
        access.robloxCursorX(savedX); access.robloxCursorY(savedY);
        access.robloxDeltaX(0); access.robloxDeltaY(0); access.robloxIgnoreMove(true);
        return true;
    }
    public void rotate(double dx, double dy) {
        if(dx!=0||dy!=0){lastUserPan=System.nanoTime();tweenSpeed=0;}
        // The slider stands in for GameSettings.MouseSensitivity, which scales the raw deltas and is 1 at its default (vanilla's 50%).
        double sensitivity=Math.pow(Minecraft.getInstance().options.sensitivity().get()*.6+.2,3)*8;
        yaw += (float)(dx * CAMERA_YAW_PER_PIXEL*sensitivity);
        pitch = (float)Mth.clamp(pitch + (Minecraft.getInstance().options.invertYMouse().get()?-dy:dy) * CAMERA_PITCH_PER_PIXEL*sensitivity, -CAMERA_PITCH_LIMIT, CAMERA_PITCH_LIMIT);
        writeFirstPerson();
    }
    public void pan(double yawDegrees, double pitchDegrees) {
        if(yawDegrees==0&&pitchDegrees==0)return;
        lastUserPan=System.nanoTime();tweenSpeed=0;
        yaw += (float)yawDegrees;
        pitch = (float)Mth.clamp(pitch + pitchDegrees, -CAMERA_PITCH_LIMIT, CAMERA_PITCH_LIMIT);
        writeFirstPerson();
    }
    /** `,` and `.` snap to the 45 degree headings (turn 3/4 of a step, then round); PageUp/PageDown tilt 15 degrees. Returns whether the key was a camera key. */
    public boolean key(int key) {
        var mc = Minecraft.getInstance();
        if (!active() || mc.screen != null || mc.getOverlay() != null || orbit || RightClickInput.tracking()) return false;
        switch (key) {
            case GLFW.GLFW_KEY_COMMA, GLFW.GLFW_KEY_PERIOD -> {
                int turn = key == GLFW.GLFW_KEY_COMMA ? -1 : 1;
                double target = Math.round((yaw + turn * CAMERA_SNAP * .75) / CAMERA_SNAP) * CAMERA_SNAP;
                if (target != yaw) { yaw = (float)target; lastUserPan = System.nanoTime(); }
            }
            case GLFW.GLFW_KEY_PAGE_UP -> pitch = (float)Mth.clamp(pitch + CAMERA_TILT, -CAMERA_PITCH_LIMIT, CAMERA_PITCH_LIMIT);
            case GLFW.GLFW_KEY_PAGE_DOWN -> pitch = (float)Mth.clamp(pitch - CAMERA_TILT, -CAMERA_PITCH_LIMIT, CAMERA_PITCH_LIMIT);
            default -> { return false; }
        }
        followPosition = null;
        writeFirstPerson();
        return true;
    }
    public void zoomBy(double v) {
        double p = actualDistance;
        double sign = v < 0 ? -1 : 1;
        double a1 = sign * Math.max(1, p / CAMERA_ZOOM_SCALE + CAMERA_ZOOM_BIAS);
        double v2 = v + a1 / 2;
        double a2 = sign * Math.max(1, (p + v / 2) / CAMERA_ZOOM_SCALE + CAMERA_ZOOM_BIAS);
        double v3 = v + a2 / 2;
        double a3 = sign * Math.max(1, (p + v2 / 2) / CAMERA_ZOOM_SCALE + CAMERA_ZOOM_BIAS);
        double v4 = v + a3;
        zoom = Mth.clamp(p + (v + 2 * v2 + 2 * v3 + v4) / 6, zoomMin, zoomMax);
        actualDistance = zoom;
        writeFirstPerson();
        syncMouse();
    }
    public void setPopperSkip(int[] ids, int n) {
        popperSkip.clear();
        if (ids == null || n <= 0) return;
        int cap = Math.min(n, POPPER_SKIP_CAP);
        for (int i = 0; i < cap; i++) if (ids[i] != 0) popperSkip.add(ids[i]);
    }
    boolean popperSkips(int entityId) { return popperSkip.contains(entityId); }
    public void clampZoom() {
        double next = Mth.clamp(getZoom(), zoomMin, zoomMax);
        if (next == zoom && next == actualDistance) return;
        zoom = next;
        actualDistance = next;
        writeFirstPerson();
        syncMouse();
    }
    public void tick() {
        var mc = Minecraft.getInstance();
        boolean enabled = active();
        if (enabled != wasActive) {
            if (enabled) previousType = mc.options.getCameraType();
            else { mc.options.setCameraType(previousType); if (mc.player != null && mc.screen == null) mc.mouseHandler.grabMouse(); }
            wasActive = enabled;
        }
        if (!enabled) return;
        while (mc.options.keyTogglePerspective.consumeClick()) {}
        mc.options.setCameraType(firstPerson() ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
        syncMouse();
    }
    public void syncMouse() {
        var mc = Minecraft.getInstance();
        if (!active() || mc.screen != null || mc.getOverlay() != null) return;
        if (wantsGrab()) { if (!mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse(); }
        else if (mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.releaseMouse();
    }
    private void arrowMovement(Minecraft mc){
        long window=mc.getWindow().getWindow();
        boolean up=mc.screen==null&&GLFW.glfwGetKey(window,GLFW.GLFW_KEY_UP)==GLFW.GLFW_PRESS,down=mc.screen==null&&GLFW.glfwGetKey(window,GLFW.GLFW_KEY_DOWN)==GLFW.GLFW_PRESS;
        if(up!=arrowForward){arrowForward=up;mc.options.keyUp.setDown(up||bound(window,mc.options.keyUp));}
        if(down!=arrowBack){arrowBack=down;mc.options.keyDown.setDown(down||bound(window,mc.options.keyDown));}
    }
    private static boolean bound(long window,net.minecraft.client.KeyMapping mapping){
        var key=com.mojang.blaze3d.platform.InputConstants.getKey(mapping.saveString());
        return key.getType()==com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM&&com.mojang.blaze3d.platform.InputConstants.isKeyDown(window,key.getValue());
    }
    public void setup(Camera camera, float partial) {
        if (scriptable) {
            CameraAccess access = (CameraAccess)camera;
            access.robloxPosition(scriptPos);
            access.robloxRotation(scriptYaw, scriptPitch);
            camera.rotation().set(scriptRotation);
            camera.getLookVector().set(0, 0, -1).rotate(scriptRotation);
            camera.getUpVector().set(0, 1, 0).rotate(scriptRotation);
            camera.getLeftVector().set(-1, 0, 0).rotate(scriptRotation);
            return;
        }
        if (!active()) return;
        var mc = Minecraft.getInstance();
        var player = mc.player;
        long now = System.nanoTime();
        double dt = lastFrame == 0 ? 0 : Math.min(0.1, (now - lastFrame) / 1e9);
        lastFrame = now;
        TrackpadScroll.INSTANCE.frame();
        com.roblocraft.client.SmoothAutotest.beforeCamera(dt);
        // Arrow keys and an orbit drag are UserPanningTheCamera: they stop the autorotate tween and restart its 2 s grace.
        boolean panning = orbit, vehicle = player.isPassenger();
        if(mc.screen==null&&!vehicle){
            long window=mc.getWindow().getWindow();
            if(GLFW.glfwGetKey(window,GLFW.GLFW_KEY_LEFT)==GLFW.GLFW_PRESS){yaw-=CAMERA_ARROW_RATE*dt;panning=true;}
            if(com.roblocraft.client.SmoothAutotest.arrow()||GLFW.glfwGetKey(window,GLFW.GLFW_KEY_RIGHT)==GLFW.GLFW_PRESS){yaw+=CAMERA_ARROW_RATE*dt;panning=true;}
        }
        arrowMovement(mc);
        if (panning) { lastUserPan = now; tweenSpeed = 0; }
        if (firstPerson()) { yaw = player.getYRot(); pitch = (float)Mth.clamp(player.getXRot(), -CAMERA_PITCH_LIMIT, CAMERA_PITCH_LIMIT); }
        CameraAccess access = (CameraAccess)camera;
        access.robloxRotation(yaw, pitch);
        if(com.roblocraft.client.FlyAutotest.inspectionView())access.robloxRotation(yaw+65,10);
        Vec3 focus = subjectPoint != null ? subjectPoint : subject(player, partial);
        if (fixed) { if (fixedHold == null) fixedHold = focus; focus = fixedHold; }
        else fixedHold = null;
        if (!player.isAlive() && aliveFocus != null) focus = deadSubject(player, partial);
        else aliveFocus = focus;
        // Classic only turns the camera for a vehicle; Follow also turns for climbing and swings toward wherever the subject moved since the last frame.
        boolean follow = moduleMovement == null ? com.roblocraft.client.ui.UiConfig.followCamera : moduleMovement.equals("Follow");
        boolean climbing = follow && RobloxPlayerState.INSTANCE.controls(player) && RobloxPlayerState.INSTANCE.getController().getState() == com.roblocraft.humanoid.HumanoidController.State.Climbing;
        if (!shiftLock && !firstPerson() && !panning && mc.screen == null && now - lastUserPan > CAMERA_AUTO_ROTATE_DELAY * 1e9 && followPosition != null) {
            if (vehicle || climbing) {
                tweenSpeed = Mth.clamp(tweenSpeed + Math.toRadians(CAMERA_TWEEN_ACCELERATION) * dt, 0, Math.toRadians(CAMERA_TWEEN_MAX_SPEED));
                yaw += (float)(Mth.wrapDegrees(player.yBodyRot - yaw) * Mth.clamp(tweenSpeed * dt, 0, 1));
            } else if (follow) {
                var toward = focus.subtract(followPosition);
                if (toward.horizontalDistanceSqr() > 1e-12) yaw += Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-toward.x, toward.z)) - yaw);
            }
            access.robloxRotation(yaw, pitch);
        }
        double angle = Math.toRadians(yaw);
        if (shiftLock && !firstPerson()) focus = focus.add(-Math.cos(angle) * CAMERA_SHOULDER * STUD, 0, -Math.sin(angle) * CAMERA_SHOULDER * STUD);
        probeFocus=focus;
        access.robloxPosition(focus);
        double placed = Math.max(zoom, zoomMin);
        double fov = ((GameRendererAccess)Minecraft.getInstance().gameRenderer).robloxFov(camera, partial, true);
        double largest = PopperCam.cutoff(camera, focus, placed, fov, partial);
        if (Math.abs(placed - lastZoomLevel) > .001) popHistory = 0;
        double pop = Math.max(largest, popHistory);
        popHistory = Math.max(0, pop - CAMERA_POP_RECOVERY * dt / DT);
        lastZoomLevel = placed;
        double distance = placed - pop;
        actualDistance = distance;
        double lookYaw = Math.toRadians(yaw), lookPitch = Math.toRadians(pitch);
        followPosition = focus.subtract(new Vec3(-Math.sin(lookYaw) * Math.cos(lookPitch), -Math.sin(lookPitch), Math.cos(lookYaw) * Math.cos(lookPitch)).scale(placed * STUD));
        access.robloxMove((float)(-distance * STUD), 0, 0);
        fade(distance, dt);
    }
    private void fade(double distance, double dt) {
        double target = (FADE_START - distance) / FADE_RANGE;
        if (target < 0.5) target = 0;
        double next = target;
        if (fading) {
            double delta = target - fade;
            if (target < 1 && fade < 0.95) delta = Mth.clamp(delta, -TRANSPARENCY_RATE * dt, TRANSPARENCY_RATE * dt);
            next = fade + delta;
        }
        fade = Mth.clamp(next, 0, 1);
        fading = true;
        transparency = (float)fade;
    }
    /** Humanoid camera subject: the Torso's render position plus (0, 1.5, 0) turned by the Torso, so a tipped torso carries the camera with it. */
    private Vec3 subject(LocalPlayer player, float partial) {
        double head = com.roblocraft.client.avatar.AvatarClient.cameraHeight(player);
        Vec3 focus = new Vec3(Mth.lerp(partial, player.xo, player.getX()), Mth.lerp(partial, player.yo, player.getY()) + head * STUD, Mth.lerp(partial, player.zo, player.getZ()));
        // The simulated body tips about its torso centre (HIP_HEIGHT above the feet) for either rig, the same pivot the avatar is drawn with.
        if (!RobloxPlayerState.INSTANCE.flying() && RobloxPlayerState.INSTANCE.controls(player)) focus = focus.add(torsoLift(RobloxPlayerState.INSTANCE.bodyOrientation(partial), head - HIP_HEIGHT));
        if (player.isPassenger()) focus = focus.add(0, -com.roblocraft.client.avatar.AvatarClient.hipHeight(player) * STUD, 0);
        if (RobloxPlayerState.INSTANCE.flying()) {
            double bodyPitch=Math.toRadians(com.roblocraft.client.avatar.AvatarClient.flyPitch(player,partial));
            double bodyYaw=Math.toRadians(com.roblocraft.client.avatar.AvatarClient.flyYaw(player,partial));
            double offset=HEAD_OFFSET*STUD,s=Math.sin(bodyPitch);
            focus=focus.add(-Math.sin(bodyYaw)*s*offset,(Math.cos(bodyPitch)-1)*offset,Math.cos(bodyYaw)*s*offset);
        }
        if (cameraOffset != null && !shiftLock) {
            double turn = Math.PI - Math.toRadians(com.roblocraft.client.avatar.AvatarClient.bodyYaw(player, partial)), c = Math.cos(turn), s = Math.sin(turn);
            focus = focus.add((cameraOffset[0] * c + cameraOffset[2] * s) * STUD, cameraOffset[1] * STUD, (cameraOffset[2] * c - cameraOffset[0] * s) * STUD);
        }
        return focus;
    }
    /** How far the torso's turned (0, studs, 0) sits from the upright one, in blocks. */
    private static Vec3 torsoLift(org.joml.Quaternionf torso, double studs) {
        var lift = torso.transform(new Vector3f(0, (float)(studs * STUD), 0));
        return new Vec3(lift.x, lift.y - studs * STUD, lift.z);
    }
    private Vec3 deadSubject(LocalPlayer player, float partial) {
        int head = com.roblocraft.parts.PhysicsPartEntity.R15_PART + com.roblocraft.client.avatar.R15Rig.HEAD;
        for (var part : com.roblocraft.client.ClientEntities.parts()) if ((part.avatarPart() == 0 || part.avatarPart() == head) && player.getUUID().equals(part.avatarOwner()))
            return part.interpolatedPosition(partial);
        return aliveFocus;
    }
    /** World direction through a window-space cursor position for a camera that was just set up. */
    private Vec3 direction(Camera camera, float partial, double cursorX, double cursorY) {
        var mc = Minecraft.getInstance();
        double fov = ((GameRendererAccess)mc.gameRenderer).robloxFov(camera, partial, true);
        double tan = Math.tan(Math.toRadians(fov) / 2);
        double width = mc.getWindow().getScreenWidth();
        double height = mc.getWindow().getScreenHeight();
        float x = (float)((2 * cursorX / width - 1) * tan * width / height);
        float y = (float)((1 - 2 * cursorY / height) * tan);
        return new Vec3(new Vector3f(x, y, -1).rotate(camera.rotation()).normalize());
    }
    /** The camera ray through a window-space cursor position: {origin, unit direction}. */
    public Vec3[] ray(float partial, double cursorX, double cursorY) {
        var mc = Minecraft.getInstance();
        Camera camera = mc.gameRenderer.getMainCamera();
        if(active())camera.setup(mc.level, mc.player, !firstPerson(), false, partial);
        return new Vec3[] { camera.getPosition(), direction(camera, partial, cursorX, cursorY) };
    }
    public void pick(float partial) {
        var mc = Minecraft.getInstance();
        if (!active() || mc.level == null) return;
        Camera camera = mc.gameRenderer.getMainCamera();
        camera.setup(mc.level, mc.player, !firstPerson(), false, partial);
        Vec3 ray = direction(camera, partial, cursorX(), cursorY());
        Vec3 start = camera.getPosition();
        Vec3 eye = mc.player.getEyePosition(partial);
        boolean gear=com.roblocraft.gear.GearServer.holding(mc.player);
        boolean hammer = gear && ((com.roblocraft.gear.GearItem)mc.player.getMainHandItem().getItem()).kind == com.roblocraft.gear.GearKind.HAMMER;
        double blockReach = hammer?com.roblocraft.RobloxServer.CURSOR_BLOCK_REACH:gear?(((com.roblocraft.gear.GearItem)mc.player.getMainHandItem().getItem()).kind.buildTool()?60*.36:1000):Math.min(com.roblocraft.RobloxServer.CURSOR_BLOCK_REACH, mc.player.blockInteractionRange());
        double entityReach = gear?blockReach:Math.min(com.roblocraft.RobloxServer.CURSOR_BLOCK_REACH, mc.player.entityInteractionRange());
        double range = Math.max(blockReach, entityReach);
        double rayRange = range;
        if (!gear || hammer) {
            ray = ray.normalize();
            Vec3 offset = start.subtract(eye);
            double projection = offset.dot(ray);
            double discriminant = projection * projection - offset.lengthSqr() + range * range;
            double exit = discriminant < 0 ? -1 : -projection + Math.sqrt(discriminant);
            if (exit < 0) {
                mc.hitResult = BlockHitResult.miss(start, Direction.getNearest(ray.x, ray.y, ray.z), BlockPos.containing(start));
                mc.crosshairPickEntity = null;
                return;
            }
            double entry = Math.max(0, -projection - Math.sqrt(discriminant));
            start = start.add(ray.scale(entry));
            rayRange = exit - entry;
        }
        Vec3 end = start;
        for (double d = 0; d <= rayRange; d += .5) {
            Vec3 point = start.add(ray.scale(d));
            if (!mc.level.hasChunkAt(BlockPos.containing(point))) break;
            end = point;
        }
        if ((!gear || hammer) && start.distanceTo(end) + .5 > rayRange) {
            Vec3 point = start.add(ray.scale(rayRange));
            if (mc.level.hasChunkAt(BlockPos.containing(point))) end = point;
        }
        BlockHitResult block = mc.level.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if ((!gear || hammer) && block.getType() != HitResult.Type.MISS && eye.distanceTo(block.getLocation()) > blockReach)
            block = BlockHitResult.miss(block.getLocation(), Direction.getNearest(ray.x, ray.y, ray.z), block.getBlockPos());
        HitResult selected = block;
        double closest = block.getType() == HitResult.Type.MISS ? Double.POSITIVE_INFINITY : start.distanceToSqr(block.getLocation());
        for (var entity : mc.level.getEntities(mc.player, new AABB(start, end).inflate(1), e -> !e.isSpectator() && e.isPickable())) {
            var hit = entity.getBoundingBox().inflate(entity.getPickRadius()).clip(start, end);
            if (hit.isPresent() && eye.distanceTo(hit.get()) <= entityReach && start.distanceToSqr(hit.get()) < closest) {
                selected = new EntityHitResult(entity, hit.get()); closest = start.distanceToSqr(hit.get());
            }
        }
        Vec3 point = selected.getLocation();
        double reach = selected instanceof EntityHitResult ? entityReach : blockReach;
        boolean blocked = false;
        if (selected instanceof EntityHitResult) {
            var visible = mc.level.clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
            blocked = visible.getType() != HitResult.Type.MISS && visible.getLocation().distanceTo(point) > 0.05;
        }
        if (eye.distanceTo(point) > reach || blocked) selected = BlockHitResult.miss(point, Direction.getNearest(ray.x, ray.y, ray.z), BlockPos.containing(point));
        mc.hitResult = selected;
        mc.crosshairPickEntity = selected instanceof EntityHitResult entityHit ? entityHit.getEntity() : null;
        Vec3 aim = point.subtract(eye).normalize();
        if (!Double.isFinite(aim.x) || !Double.isFinite(aim.y) || !Double.isFinite(aim.z)) return;
        if (!firstPerson() && !mc.player.isPassenger()) {
            mc.player.setYRot((float)Math.toDegrees(Math.atan2(-aim.x, aim.z)));
            mc.player.setXRot((float)-Math.toDegrees(Math.asin(Mth.clamp(aim.y, -1, 1))));
        }
    }
}
