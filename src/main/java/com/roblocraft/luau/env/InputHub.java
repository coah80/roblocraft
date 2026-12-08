package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;

public final class InputHub {
    public final HashMap<String, Boolean> keys = new HashMap<>();
    public final HashMap<String, Boolean> buttons = new HashMap<>();
    public double x, y, dx, dy, frameDx, frameDy, wheel;
    public String behavior = "Default";
    public String lastType = "MouseMovement";
    public boolean icon = true;
    public boolean hintBehavior;
    public boolean hintIcon;
    public double sensitivity = 1;
    public boolean focus = true;
    public boolean controlsEnabled = true;
    public LuaVector controlMove = new LuaVector(0, 0, 0);
    public boolean controlJump;
    public final ArrayList<Bound> actions = new ArrayList<>();
    public long actionOrder;

    public static final class Bound {
        public String name;
        public Object fn;
        public int priority;
        public long order;
        public boolean touch;
        public String title, description, image;
        public Script owner;
        public final ArrayList<String> keys = new ArrayList<>();
        public final ArrayList<String> types = new ArrayList<>();
    }

    public boolean handle(RbxEnv env, String key, String type, String state, double px, double py, double pz, double ddx, double ddy, boolean processed) {
        if (type != null && !type.equals(lastType)) {
            lastType = type;
            Instance service = env.game.findService("UserInputService");
            RbxSignal changed = service == null ? null : service.eventIfExists("LastInputTypeChanged");
            if (changed != null) changed.fire(EnumBridge.item(env, "UserInputType", type));
        }
        if ("Keyboard".equals(type) && key != null && !"Unknown".equals(key)) keys.put(key, "Begin".equals(state));
        if (type != null && type.startsWith("MouseButton")) buttons.put(type, "Begin".equals(state));
        if ("MouseMovement".equals(type)) {
            dx += ddx;
            dy += ddy;
        }
        if ("MouseWheel".equals(type)) wheel = pz;
        x = px;
        y = py;
        boolean guiConsume=GuiClasses.peekConsume(env,type,state,px,py);
        InputObject obj = (InputObject) env.create("InputObject");
        obj.key = key == null ? "Unknown" : key;
        obj.kind = type == null ? "None" : type;
        obj.state = state;
        obj.position = new LuaVector((float) px, (float) py, (float) pz);
        obj.delta = new LuaVector((float) ddx, (float) ddy, (float) ("MouseWheel".equals(type) ? pz : 0));
        String signal = "Change".equals(state) ? "InputChanged" : "End".equals(state) || "Cancel".equals(state) ? "InputEnded" : "InputBegan";
        Instance uis = env.game.findService("UserInputService");
        GuiClasses.guiEvent(env,obj,px,py);
        boolean interactionConsume=env.interactions.input(obj,processed||guiConsume);
        boolean suppressMouse=guiConsume&&((("MouseButton1".equals(type)||"MouseButton2".equals(type))&&("Begin".equals(state)||"End".equals(state)))||"Keyboard".equals(type));
        Mouse mouse = env.localPlayer == null ? null : env.localPlayer.mouse;
        if (mouse != null&&!suppressMouse&&!interactionConsume) mouseEvent(mouse, obj);
        if (uis != null) {
            RbxSignal ev = uis.eventIfExists(signal);
            if (ev != null) ev.fire(obj.userdata(env), processed||guiConsume||interactionConsume);
        }
        if ("Space".equals(key) && "Begin".equals(state) && "Keyboard".equals(type) && uis != null&&!guiConsume) {
            RbxSignal jump = uis.eventIfExists("JumpRequest");
            if (jump != null) jump.fire();
        }
        if ("MouseMovement".equals(type)) env.inputActions.move(px, py);
        boolean begin = "Begin".equals(state), end = "End".equals(state) || "Cancel".equals(state);
        String actionKey = begin || end ? InputActions.keyName(key, type) : null;
        if(guiConsume||interactionConsume){
            if (actionKey != null) env.inputActions.key(actionKey, begin, true, InputActions.LOWEST, InputActions.HIGHEST);
            return true;
        }
        if ("MouseWheel".equals(type)) env.inputActions.wheel(pz);
        if (actionKey == null) return sink(env, obj, processed);
        int cas = InputActions.LOWEST;
        for (Bound b : actions) if (matches(b, obj)) cas = Math.max(cas, b.priority);
        if (env.inputActions.key(actionKey, begin, processed, cas, InputActions.HIGHEST)) return true;
        boolean casSink = sink(env, obj, processed);
        boolean low = env.inputActions.key(actionKey, begin, processed || casSink, InputActions.LOWEST, cas);
        return casSink || low;
    }

    public void window(RbxEnv env, boolean focused) {
        if (focus == focused) return;
        focus = focused;
        if (!focused) env.interactions.cancel();
        Instance uis = env.game.findService("UserInputService");
        if (uis == null) return;
        RbxSignal ev = uis.eventIfExists(focused ? "WindowFocused" : "WindowFocusReleased");
        if (ev != null) ev.fire();
    }

    void mouseEvent(Mouse mouse, InputObject obj) {
        String name = switch (obj.kind) {
            case "MouseButton1" -> "Begin".equals(obj.state) ? "Button1Down" : "End".equals(obj.state) ? "Button1Up" : null;
            case "MouseButton2" -> "Begin".equals(obj.state) ? "Button2Down" : "End".equals(obj.state) ? "Button2Up" : null;
            case "MouseMovement" -> "Move";
            case "MouseWheel" -> obj.position.z > 0 ? "WheelForward" : obj.position.z < 0 ? "WheelBackward" : null;
            case "Keyboard" -> "Begin".equals(obj.state) ? "KeyDown" : "End".equals(obj.state) ? "KeyUp" : null;
            default -> null;
        };
        if (name == null) return;
        RbxSignal ev = mouse.eventIfExists(name);
        if (ev == null) return;
        if ("KeyDown".equals(name) || "KeyUp".equals(name)) ev.fire(obj.key.toLowerCase(java.util.Locale.ROOT));
        else ev.fire();
    }

    public void beginFrame(RbxEnv env) {
        frameDx = dx;
        frameDy = dy;
        dx = 0;
        dy = 0;
        env.inputActions.frame();
        if (frameDx != 0 || frameDy != 0) return;
        Mouse mouse = env.localPlayer == null ? null : env.localPlayer.mouse;
        if (mouse == null) return;
        RbxSignal idle = mouse.eventIfExists("Idle");
        if (idle != null) idle.fire();
    }

    boolean sink(RbxEnv env, InputObject obj, boolean processed) {
        if (processed) return false;
        ArrayList<Bound> list = new ArrayList<>();
        for (Bound b : actions) if (matches(b, obj)) list.add(b);
        list.sort(Comparator.<Bound>comparingInt(b -> -b.priority).thenComparing(Comparator.comparingLong((Bound b) -> b.order).reversed()));
        for (Bound b : list) {
            if (pass(env, b, obj)) continue;
            return true;
        }
        return false;
    }

    static boolean matches(Bound b, InputObject obj) {
        if (b.keys.contains(obj.key)) return true;
        return b.types.contains(obj.kind);
    }

    static boolean pass(RbxEnv env, Bound b, InputObject obj) {
        if (b.fn == null) return false;
        boolean[] allow = {false};
        LuaState worker = env.scheduler.newThread(null);
        worker.pushvalueRaw(b.fn);
        worker.lua_pushstring(b.name);
        worker.pushvalueRaw(RbxEnumItem.get("UserInputState", obj.state).toLua());
        worker.pushvalueRaw(obj.userdata(env));
        env.scheduler.onComplete(worker, (t, status) -> {
            if (status != Lua.LUA_OK || t.lua_gettop() < 1) return;
            RbxEnumItem item = RbxEnumItem.from(t.luaA_toobject(1));
            allow[0] = item != null && "Pass".equals(item.name);
        });
        env.scheduler.resume(worker, 3);
        return allow[0];
    }

    public Bound bind(RbxEnv env, String name, Object fn, boolean touch, int priority, ArrayList<String> keys, ArrayList<String> types) {
        Bound found = null;
        for (Bound b : actions) if (b.name.equals(name)) found = b;
        if (found == null) {
            if (actions.size() >= 512) return null;
            found = new Bound();
            found.name = name;
            actions.add(found);
        }
        found.owner = env.currentScript();
        found.fn = fn;
        found.touch = touch;
        found.priority = priority;
        found.order = ++actionOrder;
        found.keys.clear();
        found.keys.addAll(keys);
        found.types.clear();
        found.types.addAll(types);
        return found;
    }
}
