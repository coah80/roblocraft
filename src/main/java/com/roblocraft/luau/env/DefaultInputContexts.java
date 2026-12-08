package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.env.types.RbxVector2;

final class DefaultInputContexts {
    private DefaultInputContexts() {}

    private static final String[] ABILITY_KEYS = {
        "Space", "ButtonA", "LeftShift", "ButtonL1", "LeftControl", "ButtonB", "R", "ButtonX", "MouseLeftButton", "ButtonR2", "Q", "ButtonY",
        "X", "ButtonR1", "C", "ButtonL2", "F", "DPadLeft", "G", "DPadRight", "V", "DPadDown"
    };

    private static boolean inputActionSystem(RbxEnv env) {
        return "Enabled".equals(Visuals.text(env.workspace(), "PlayerScriptsUseInputActionSystem"));
    }

    static Instance template(RbxEnv env) {
        if (env.client || !(env.inputActions.serverAuthority() || inputActionSystem(env))) return null;
        if (!(env.game.findService("StarterPlayer") instanceof StarterPlayer starter)) return null;
        Instance module = starter.findFirstChild("PlayerModule", false);
        if (module == null) {
            module = DefaultPlayerModule.module(env, "PlayerModule", "Player", null);
            module.setParent(starter);
        }
        Instance contexts = module.findFirstChild("InputContexts", false);
        if (contexts != null) return contexts;
        contexts = env.create("Folder");
        contexts.name = "InputContexts";
        character(env, contexts);
        camera(env, contexts);
        Instance transformer = context(env, contexts, "TransformerContext", 300, true, true);
        action(env, transformer, "ThumbstickAction", "ViewportPosition", false);
        Instance vehicle = context(env, contexts, "VehicleContext", 200, true, false);
        bind(env, action(env, vehicle, "ThrottleAction", "Direction1D", true), "GamepadBinding", "Down=ButtonL2", "Up=ButtonR2");
        bind(env, action(env, vehicle, "SteerAction", "Direction1D", true), "KeyboardBinding", "Down=Left", "Up=Right");
        contexts.setParent(module);
        return contexts;
    }

    static void give(Player player) {
        if (!player.env.inputActions.serverAuthority() || player.findFirstChild("InputContexts", false) != null) return;
        Instance template = template(player.env);
        Instance clone = template == null ? null : template.cloneInstance();
        if (clone != null) clone.setParent(player);
    }

    static void local(Player player, Instance scripts) {
        if (player.env.inputActions.serverAuthority() || !inputActionSystem(player.env)) return;
        Instance module = scripts.findFirstChild("PlayerModule", false);
        if (module == null || module.findFirstChild("InputContexts", false) != null) return;
        Instance template = template(player.env);
        Instance clone = template == null ? null : template.cloneInstance();
        if (clone != null) clone.setParent(module);
    }

    private static void character(RbxEnv env, Instance root) {
        Instance c = context(env, root, "CharacterContext", 150, false, true);
        Instance click = action(env, c, "ClickToMoveAction", null, false);
        bind(env, click, "MouseBinding", "KeyCode=MouseRightButton");
        bind(env, click, "TouchBinding", "KeyCode=TouchPosition");
        Instance clickAt = action(env, c, "ClickToMovePositionAction", "ViewportPosition", true);
        bind(env, clickAt, "MouseBinding", "KeyCode=MousePosition");
        bind(env, clickAt, "TouchBinding", "KeyCode=TouchPosition");
        Instance move = action(env, c, "MoveAction", "Direction2D", true);
        bind(env, move, "KeyboardPrimaryBinding", "Left=A", "Right=D", "Down=S", "Up=W");
        bind(env, move, "KeyboardSecondaryBinding", "Down=Down", "Up=Up");
        bind(env, move, "GamepadBinding", "KeyCode=Thumbstick1");
        bind(env, move, "DynamicThumbstickScriptableBinding", "Type=Scriptable");
        bind(env, move, "ClassicThumbstickScriptableBinding", "Type=Scriptable");
        bind(env, move, "ClickToMoveScriptableBinding", "Type=Scriptable");
        Instance jump = action(env, c, "JumpAction", null, true);
        bind(env, jump, "KeyboardBinding", "KeyCode=Space");
        bind(env, jump, "GamepadBinding", "KeyCode=ButtonA");
        bind(env, jump, "TouchBinding");
        bind(env, jump, "ClickToMoveScriptableBinding", "Type=Scriptable");
        for (int i = 0; i < ABILITY_KEYS.length / 2; i++) {
            Instance ability = action(env, c, "AbilityAction" + (i + 1), null, true);
            bind(env, ability, "KeyboardBinding", "KeyCode=" + ABILITY_KEYS[i * 2]);
            bind(env, ability, "GamepadBinding", "KeyCode=" + ABILITY_KEYS[i * 2 + 1]);
            bind(env, ability, "TouchBinding");
        }
        for (int i = 1; i <= 3; i++) bind(env, action(env, c, "OverflowAction" + i, null, true), "TouchBinding");
        bind(env, action(env, c, "RotationAction", null, true), "RotationScriptableBinding", "Type=Scriptable");
    }

    private static void camera(RbxEnv env, Instance root) {
        Instance c = context(env, root, "CameraContext", 100, false, true);
        bind(env, action(env, c, "CameraGamepadZoomAction", null, false), "GamepadBinding", "KeyCode=ButtonR3");
        Instance zoom = action(env, c, "CameraZoomAction", "Direction1D", true);
        bind(env, zoom, "KeyboardBinding", "Scale=6", "Down=I", "Up=O");
        bind(env, zoom, "MouseBinding", "Scale=-1", "KeyCode=MouseWheel");
        bind(env, zoom, "TrackpadBinding", "Scale=-1", "KeyCode=TrackpadPinch");
        bind(env, zoom, "TouchBinding", "Scale=-0.04", "KeyCode=TouchPinch");
        Instance rotation = action(env, c, "CameraRotationAction", "Direction2D", true);
        bind(env, rotation, "KeyboardBinding", "Scale=2", "Right=Right", "Left=Left");
        bind(env, rotation, "GamepadBinding", "Vector2Scale=4.189,-3.225", "ResponseCurve=2", "KeyCode=Thumbstick2");
        bind(env, rotation, "MouseBinding", "Vector2Scale=0.008727,0.006720", "KeyCode=MouseDelta");
        bind(env, rotation, "TrackpadBinding", "Vector2Scale=0.12217,0.09407", "KeyCode=TrackpadPan");
        bind(env, rotation, "TouchBinding", "Vector2Scale=0.01745,0.01152", "KeyCode=TouchDelta");
        Instance pan = action(env, c, "CameraPanActiveAction", null, false);
        bind(env, pan, "MouseBinding", "KeyCode=MouseRightButton");
        bind(env, pan, "TouchBinding", "KeyCode=TouchPosition");
        Instance lock = action(env, c, "MouseLockSwitchAction", null, false);
        bind(env, lock, "KeyboardPrimaryBinding", "KeyCode=LeftShift");
        bind(env, lock, "KeyboardSecondaryBinding", "KeyCode=RightShift");
        bind(env, action(env, c, "CameraGamepadResetAction", null, false), "GamepadBinding", "KeyCode=ButtonL3");
        bind(env, action(env, c, "CameraToggleAction", null, false), "MouseBinding", "KeyCode=MouseRightButton");
        bind(env, action(env, c, "CameraAction", "Direction3D", true), "CameraScriptableBinding", "Type=Scriptable");
    }

    private static Instance node(RbxEnv env, Instance parent, String className, String name) {
        Instance node = env.create(className);
        node.name = name;
        node.setParent(parent);
        return node;
    }

    private static void assign(RbxEnv env, Instance target, String property, Object value) {
        if (value != null && target.cls.member(property) instanceof ClassDesc.Property p) MetaFile.assign(env, target, p, value);
    }

    private static Instance context(RbxEnv env, Instance root, String name, int priority, boolean sink, boolean enabled) {
        Instance context = node(env, root, "InputContext", name);
        assign(env, context, "Priority", (double) priority);
        if (sink) assign(env, context, "Sink", true);
        if (!enabled) assign(env, context, "Enabled", false);
        return context;
    }

    private static Instance action(RbxEnv env, Instance context, String name, String type, boolean enabled) {
        Instance action = node(env, context, "InputAction", name);
        if (type != null) assign(env, action, "Type", item("InputActionType", type));
        if (!enabled) assign(env, action, "Enabled", false);
        return action;
    }

    private static void bind(RbxEnv env, Instance action, String name, String... properties) {
        Instance binding = node(env, action, "InputBinding", name);
        for (String property : properties) {
            int split = property.indexOf('=');
            String key = property.substring(0, split), value = property.substring(split + 1);
            assign(env, binding, key, switch (key) {
                case "Type" -> item("InputBindingType", value);
                case "Scale", "ResponseCurve" -> Double.valueOf(value);
                case "Vector2Scale" -> {
                    String[] xy = value.split(",");
                    yield new RbxVector2(Float.parseFloat(xy[0]), Float.parseFloat(xy[1])).toLua();
                }
                default -> item("KeyCode", value);
            });
        }
    }

    private static Object item(String enumName, String name) {
        RbxEnumItem found = RbxEnumItem.get(enumName, name);
        return found == null ? null : found.toLua();
    }
}
