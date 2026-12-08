package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.LuaCFunction;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;

final class DefaultPlayerModule {
    static final String MARKER = "RoblocraftNativePlayerModule";
    static final String SOURCE = "return {}\n";
    final RbxEnv env;
    final LuaTable player, controls, cameras, controller, click;
    String lastMode;
    boolean lastFirst;
    boolean cameraActive;

    DefaultPlayerModule(RbxEnv env) {
        this.env = env;
        player = table(); controls = table(); cameras = table(); controller = table(); click = table();
        method(player, "GetControls", l -> push(l, controls));
        method(player, "GetCameras", l -> push(l, cameras));
        method(player, "GetClickToMoveController", l -> push(l, click));
        method(controls, "Enable", l -> { enable(l.lua_gettop() < 2 || l.lua_isnil(2) || l.lua_toboolean(2)); return 0; });
        method(controls, "Disable", l -> { enable(false); return 0; });
        method(controls, "GetMoveVector", l -> push(l, move()));
        method(controls, "GetActiveController", l -> push(l, scriptable() ? null : controller));
        method(controls, "GetClickToMoveController", l -> push(l, click));
        method(controls, "SelectComputerMovementModule", l -> {
            boolean supported = !"Touch".equals(setting(env.game.findService("UserInputService"), "PreferredInput", "KeyboardAndMouse"));
            push(l, supported && !scriptable() ? controller : null); l.lua_pushboolean(supported); return 2;
        });
        method(controls, "SelectTouchModule", l -> {
            push(l, "Scriptable".equals(setting(env.localPlayer, "DevTouchMovementMode", "UserChoice")) ? null : controller);
            l.lua_pushboolean(true); return 2;
        });
        method(controls, "GetEstimatedVRTorsoFrame", l -> push(l, RbxCFrame.IDENTITY.toLua()));
        for (LuaTable target : new LuaTable[] {controller, click}) {
            method(target, "Enable", l -> { enable(l.lua_gettop() < 2 || l.lua_isnil(2) || l.lua_toboolean(2)); return 0; });
            method(target, "GetMoveVector", l -> push(l, move()));
            method(target, "GetIsJumping", l -> push(l, env.input.controlsEnabled && env.input.controlJump));
            method(target, "IsMoveVectorCameraRelative", l -> push(l, true));
        }
        method(cameras, "GetCameraMovementModeFromSettings", l -> push(l, mode().toLua()));
        method(cameras, "ActivateCameraController", l -> { cameraActive = true; activate(); return 0; });
        method(cameras, "ActivateOcclusionModule", l -> {
            RbxEnumItem item = RbxEnumItem.from(l.luaA_toobject(2));
            if (item == null || !item.enumName.equals("DevCameraOcclusionMode")) throw new Args(env, l, 2).fail("Unable to cast value to DevCameraOcclusionMode");
            cameras.set(env.L, "occlusionMode", item.name);
            if (!item.name.equals("Zoom")) com.roblocraft.Roblocraft.LOGGER.debug("Native camera uses Zoom occlusion for {}", item.name);
            return 0;
        });
        method(cameras, "ShouldUseVehicleCamera", l -> {
            Camera cam = env.currentCamera();
            return push(l, cam != null && (cam.cameraType.equals("Custom") || cam.cameraType.equals("Follow")) && cam.subject != null && cam.subject.isA("VehicleSeat") && !"Invisicam".equals(cameras.getstr("occlusionMode")));
        });
        method(cameras, "Update", l -> {
            activate();
            Camera cam = env.currentCamera();
            if (cam == null) return 0;
            cam.poke(); push(l, cam.cframe.toLua()); push(l, cam.focus.toLua()); return 2;
        });
        controls.set(env.L, "controlsEnabled", true);
        cameras.set(env.L, "occlusionMode", "Zoom");
        env.transparency.enable(true);
        env.addFrameHook(() -> { if (cameraActive) activate(); env.transparency.update(); });
    }

    static void seed(RbxEnv env, Instance scripts) {
        if (scripts.findFirstChild("PlayerModule", false) == null) {
            Script module = module(env, "PlayerModule", "Player", null);
            module(env, "CameraModule", "Cameras", module);
            module(env, "ControlModule", "Controls", module);
            module.setParent(scripts);
        }
        if (scripts.findFirstChild("PlayerScriptsLoader", false) == null) {
            Script loader = (Script) env.create("LocalScript");
            loader.name = "PlayerScriptsLoader";
            loader.source = "require(script.Parent:WaitForChild(\"PlayerModule\"))\n";
            loader.setParent(scripts);
        }
    }

    static Script module(RbxEnv env, String name, String kind, Instance parent) {
        Script script = (Script) env.create("ModuleScript");
        script.name = name;
        script.source = SOURCE;
        script.attributes.put(MARKER, kind);
        if (parent != null) script.setParent(parent);
        return script;
    }

    static Object value(RbxEnv env, Script module) {
        if (!SOURCE.equals(module.source) || !(module.attributes.get(MARKER) instanceof String kind)) return null;
        if (!java.util.Set.of("Player", "Controls", "Cameras").contains(kind)) return null;
        if (env.defaultPlayerModule == null) env.defaultPlayerModule = new DefaultPlayerModule(env);
        DefaultPlayerModule nativeModule = env.defaultPlayerModule;
        nativeModule.cameraActive = true;
        return switch (kind) { case "Player" -> nativeModule.player; case "Controls" -> nativeModule.controls; default -> nativeModule.cameras; };
    }

    void roots(java.util.Collection<Object> out) {
        out.add(player); out.add(controls); out.add(cameras); out.add(controller); out.add(click);
    }

    LuaTable table() { return new LuaTable(env.L, 0, 12); }
    void method(LuaTable table, String name, LuaCFunction fn) {
        env.L.lua_pushcfunction(fn, name);
        Object closure = env.L.luaA_toobject(-1);
        env.L.lua_pop(1);
        table.set(env.L, name, closure);
    }
    static int push(LuaState l, Object value) { l.pushvalueRaw(value); return 1; }
    void enable(boolean value) {
        env.input.controlsEnabled = value;
        controls.set(env.L, "controlsEnabled", value);
        if (!value) { env.input.controlMove = new LuaVector(0, 0, 0); env.input.controlJump = false; }
    }
    boolean scriptable() { return "Scriptable".equals(setting(env.localPlayer, "DevComputerMovementMode", "UserChoice")); }
    LuaVector move() { return env.input.controlsEnabled && !scriptable() ? env.input.controlMove : new LuaVector(0, 0, 0); }
    String setting(Instance instance, String name, String fallback) {
        Object raw = instance == null ? null : TextChatServices.read(env, instance, name);
        RbxEnumItem item = RbxEnumItem.from(raw);
        return item == null ? fallback : item.name;
    }
    RbxEnumItem mode() {
        Player local = env.localPlayer;
        if ("LockFirstPerson".equals(setting(local, "CameraMode", "Classic"))) return RbxEnumItem.get("ComputerCameraMovementMode", "Classic");
        boolean touch = "Touch".equals(setting(env.game.findService("UserInputService"), "PreferredInput", "KeyboardAndMouse"));
        String name = setting(local, touch ? "DevTouchCameraMode" : "DevComputerCameraMode", "UserChoice");
        if (name.equals("UserChoice")) name = setting(env.game.service("UserGameSettings"), touch ? "TouchCameraMovementMode" : "ComputerCameraMovementMode", "Classic");
        if (name.equals("Default")) name = env.view == null ? "Classic" : env.view.cameraUserMode();
        RbxEnumItem item = RbxEnumItem.get("ComputerCameraMovementMode", name);
        return item == null ? RbxEnumItem.get("ComputerCameraMovementMode", "Classic") : item;
    }
    void activate() {
        Camera cam = env.currentCamera();
        if (cam == null) return;
        boolean first = "LockFirstPerson".equals(setting(env.localPlayer, "CameraMode", "Classic"));
        String mode = switch (cam.cameraType) {
            case "Follow" -> "Follow";
            case "Track" -> "Classic";
            case "Orbital" -> "Orbital";
            default -> mode().name;
        };
        if (env.view != null && (!mode.equals(lastMode) || first != lastFirst)) {
            lastMode = mode; lastFirst = first;
            env.view.cameraMovement(mode, first);
        }
        if (!cam.cameraType.equals("Scriptable") && (cam.subject == null || cam.subject.destroyed()) && env.localPlayer != null && env.localPlayer.humanoid() != null) {
            cam.subject = env.localPlayer.humanoid(); cam.changed("CameraSubject");
        }
        cam.poke();
    }
}
