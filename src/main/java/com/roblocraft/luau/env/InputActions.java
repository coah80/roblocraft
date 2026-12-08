package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxVector2;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;

public final class InputActions {
    public static final int LOWEST = Integer.MIN_VALUE, HIGHEST = Integer.MAX_VALUE;
    private static final int UP = 1, DOWN = 2, LEFT = 4, RIGHT = 8, FORWARD = 16, BACKWARD = 32;
    private static final int DEFAULT_CONTROLS_PRIORITY = 2000;
    private static final String[] DIRECTIONS = {"Up", "Down", "Left", "Right", "Forward", "Backward"};

    static final class Action extends Folder {
        double pressedAt=Double.NaN;
        Object state;

        Action(RbxEnv env, ClassDesc cls) {
            super(env, cls);
            env.inputActions.all.add(this);
        }

        @Override
        protected void onDestroyed() {
            env.inputActions.all.remove(this);
        }
    }

    static final class Binding extends Folder {
        boolean active;
        int dirs;
        Object framed;

        Binding(RbxEnv env, ClassDesc cls) {
            super(env, cls);
        }
    }

    private final RbxEnv env;
    private final ArrayList<Action> all = new ArrayList<>();
    private final HashSet<Instance> pressed = new HashSet<>();
    private double wheelNotches;
    private long lastFrame = System.nanoTime();

    InputActions(RbxEnv env) {
        this.env = env;
    }

    static void classes(RbxEnv env) {
        ClassDesc instance = env.cls("Instance");
        env.register(new ClassDesc("InputAction", instance, true, false, e -> new Action(e, e.cls("InputAction"))));
        env.register(new ClassDesc("InputBinding", instance, true, false, e -> new Binding(e, e.cls("InputBinding"))));
        env.register(new ClassDesc("InputContext", instance, true, false, e -> new Folder(e, e.cls("InputContext"))));
    }

    static void members(RbxEnv env) {
        ClassDesc action = env.cls("InputAction"), binding = env.cls("InputBinding");
        ApiCompat.property(env, env.cls("Workspace"), "AuthorityMode", "Enum:AuthorityMode", "Automatic", true, false);
        action.method("GetState", (e, s, a) -> a.push(e.inputActions.state((Action) s)));
        action.method("Fire", (e, s, a) -> e.inputActions.fire((Action) s, a.get(1), a, "Action:Fire()"));
        action.readonly("PreferredBinding", "InputBinding", (e, s) -> {
            Binding preferred = preferred(s);
            return preferred == null ? null : preferred.userdata(e);
        });
        binding.method("Fire", (e, s, a) -> {
            if (!"Scriptable".equals(Visuals.text(s, "Type"))) throw a.fail("InputBinding:Fire() can only be called when Type is Scriptable");
            return s.parent() instanceof Action parent ? e.inputActions.fire(parent, a.get(1), a, "InputBinding:Fire()") : 0;
        });
        watchEnabled(action);
        watchEnabled(env.cls("InputContext"));
        watchType(action);
    }

    private static void watchEnabled(ClassDesc c) {
        if (!(c.member("Enabled") instanceof ClassDesc.Property p)) return;
        c.members.put("Enabled", new ClassDesc.Property(p.name, p.type, p.getter, (e, s, v) -> {
            p.setter.set(e, s, v);
            if (Boolean.FALSE.equals(v)) e.inputActions.disabled(s);
        }, p.converter, p.scriptable, p.replicatesChanged));
    }

    private static void watchType(ClassDesc c) {
        if (!(c.member("Type") instanceof ClassDesc.Property p)) return;
        c.members.put("Type", new ClassDesc.Property(p.name, p.type, p.getter, (e, s, v) -> {
            String before = Visuals.text(s, "Type");
            p.setter.set(e, s, v);
            if (!before.equals(Visuals.text(s, "Type"))) e.inputActions.retyped((Action) s);
        }, p.converter, p.scriptable, p.replicatesChanged));
    }

    public boolean serverAuthority() {
        return "Server".equals(Visuals.text(env.workspace(), "AuthorityMode"));
    }

    static String keyName(String key, String type) {
        if ("Keyboard".equals(type)) return key == null || "Unknown".equals(key) ? null : key;
        return switch (type == null ? "" : type) {
            case "MouseButton1" -> "MouseLeftButton";
            case "MouseButton2" -> "MouseRightButton";
            case "MouseButton3" -> "MouseMiddleButton";
            default -> null;
        };
    }

    private static String type(Instance action) {
        return Visuals.text(action, "Type");
    }

    private static boolean automatic(Instance binding) {
        return "Automatic".equals(Visuals.text(binding, "Type"));
    }

    private static Instance context(Instance action) {
        for (Instance p = action.parent(); p != null; p = p.parent()) if (p.isA("InputContext")) return p;
        return null;
    }

    private static int priority(Instance action) {
        return (int) Visuals.number(context(action), "Priority", 1000);
    }

    private boolean live(Action a) {
        Instance context = context(a);
        return context != null && a.isDescendantOf(env.game) && Visuals.bool(a, "Enabled", true) && Visuals.bool(context, "Enabled", true);
    }

    private ArrayList<Action> ordered(int above, int atMost) {
        ArrayList<Action> out = new ArrayList<>();
        for (Action a : all) {
            if (!live(a)) continue;
            int p = priority(a);
            if (p > above && p <= atMost) out.add(a);
        }
        if (out.size() > 1) out.sort(Comparator.comparingInt((Action a) -> -priority(a)));
        return out;
    }

    private static Object defaults(String type) {
        return switch (type) {
            case "Bool" -> Boolean.FALSE;
            case "Direction1D" -> Double.valueOf(0);
            case "Direction3D" -> new LuaVector(0, 0, 0);
            case "ViewportPosition" -> new RbxVector2(-1, -1).toLua();
            default -> new RbxVector2(0, 0).toLua();
        };
    }

    Object state(Action a) {
        return a.state != null ? a.state : defaults(type(a));
    }

    private void publish(Action a, Object value) {
        if (env.client && a.netId != 0 && env.localPlayer != null && a.isDescendantOf(env.localPlayer)) env.ownerWrites.input(a, value);
        if (value instanceof Boolean on) {
            RbxSignal edge = a.eventIfExists(on ? "Pressed" : "Released");
            if (edge != null) edge.fire();
        }
        RbxSignal changed = a.eventIfExists("StateChanged");
        if (changed != null) changed.fire(value);
    }

    private void set(Action a, Object value) {
        if (InstanceLib.sameValue(state(a), value)) return;
        a.state = value;
        publish(a, value);
    }

    private static void forget(Action a) {
        for (Instance child : a.children()) {
            if (!(child instanceof Binding b)) continue;
            b.active = false;
            b.dirs = 0;
            b.framed = null;
        }
    }

    private void disabled(Instance disabled) {
        for (Action a : new ArrayList<>(all)) {
            if (a != disabled && !a.isDescendantOf(disabled)) continue;
            forget(a);
            set(a, defaults(type(a)));
        }
    }

    private void retyped(Action a) {
        forget(a);
        a.state = null;
        if (live(a)) publish(a, state(a));
    }

    private static boolean accepts(String type, Object value) {
        return switch (type) {
            case "Bool" -> value instanceof Boolean;
            case "Direction1D" -> value instanceof Double;
            case "Direction3D" -> value instanceof LuaVector;
            default -> RbxVector2.from(value) != null;
        };
    }

    private int fire(Action a, Object value, Args args, String caller) {
        if (!live(a)) return 0;
        String type = type(a);
        if (!accepts(type, value)) throw args.fail("%s on InputActionType.%s should be called with a %s state", caller, type, switch (type) {
            case "Bool" -> "bool";
            case "Direction1D" -> "number";
            case "Direction3D" -> "Vector3";
            default -> "Vector2";
        });
        set(a, value);
        return 0;
    }

    void remote(Action a, Object value) {
        if (!serverAuthority() || !live(a) || !accepts(type(a), value)) return;
        double now = env.scheduler.gameTime();
        if (Boolean.FALSE.equals(value) && a.pressedAt == now) { env.addTimer(now + Scheduler.FRAME, () -> remote(a, false)); return; }
        if (Boolean.TRUE.equals(value)) a.pressedAt = now;
        boolean applying = env.applying, mute = env.muteSignals;
        env.applying = false;
        env.muteSignals = false;
        try {
            set(a, value);
        } finally {
            env.applying = applying;
            env.muteSignals = mute;
        }
    }

    private static boolean desktopKey(String key) {
        return !key.isEmpty() && !key.equals("None") && !key.equals("Unknown") && !key.startsWith("Button") && !key.startsWith("DPad") && !key.startsWith("Thumbstick") && !key.startsWith("Touch");
    }

    private static Binding preferred(Instance action) {
        for (Instance child : action.children()) {
            if (!(child instanceof Binding b) || !automatic(b)) continue;
            if (desktopKey(Visuals.text(b, "KeyCode"))) return b;
            for (String direction : DIRECTIONS) if (desktopKey(Visuals.text(b, direction))) return b;
        }
        return null;
    }

    private boolean held(String key) {
        if (key.isEmpty() || key.equals("None") || key.equals("Unknown")) return true;
        String button = switch (key) {
            case "MouseLeftButton" -> "MouseButton1";
            case "MouseRightButton" -> "MouseButton2";
            case "MouseMiddleButton" -> "MouseButton3";
            default -> null;
        };
        return Boolean.TRUE.equals(button != null ? env.input.buttons.get(button) : env.input.keys.get(key));
    }

    private boolean modifiersHeld(Binding b) {
        Object ui = Visuals.get(b, "UIModifier");
        return held(Visuals.text(b, "PrimaryModifier")) && held(Visuals.text(b, "SecondaryModifier")) && (!(ui instanceof Instance) || pressed.contains(ui));
    }

    private static int direction(Binding b, String key, String type) {
        int allowed = switch (type) {
            case "Direction1D" -> UP | DOWN;
            case "Direction2D" -> UP | DOWN | LEFT | RIGHT;
            case "Direction3D" -> UP | DOWN | LEFT | RIGHT | FORWARD | BACKWARD;
            default -> 0;
        };
        int found = 0;
        for (int i = 0; i < DIRECTIONS.length; i++) if ((allowed & 1 << i) != 0 && key.equals(Visuals.text(b, DIRECTIONS[i]))) found |= 1 << i;
        return found;
    }

    private static int bit(Binding b, int mask) {
        return (b.dirs & mask) != 0 ? 1 : 0;
    }

    private static Object scaled(String type, Binding b, float x, float y, float z) {
        float scale = (float) Visuals.number(b, "Scale", 1);
        if (type.equals("Direction3D")) {
            LuaVector s = Visuals.get(b, "Vector3Scale") instanceof LuaVector v ? v : new LuaVector(1, 1, 1);
            return new LuaVector(x * scale * s.x, y * scale * s.y, z * scale * s.z);
        }
        RbxVector2 s = Visuals.get(b, "Vector2Scale") instanceof RbxVector2 v ? v : new RbxVector2(1, 1);
        return new RbxVector2((float) (x * scale * s.x), (float) (y * scale * s.y)).toLua();
    }

    private static Object composite(String type, Binding b) {
        float x = bit(b, RIGHT) - bit(b, LEFT), y = bit(b, UP) - bit(b, DOWN), z = bit(b, BACKWARD) - bit(b, FORWARD);
        if (type.equals("Direction1D")) return (double) (y * (float) Visuals.number(b, "Scale", 1));
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        if (length > 1 && Visuals.bool(b, "ClampMagnitudeToOne", true)) {
            x /= length;
            y /= length;
            z /= length;
        }
        return scaled(type, b, x, y, z);
    }

    private static Object direct(String type, Binding b, boolean on) {
        if (type.equals("Bool")) return on;
        return on ? (double) (float) Visuals.number(b, "Scale", 1) : Double.valueOf(0);
    }

    private boolean press(Action a, Binding b, String key) {
        String type = type(a);
        boolean direct = key.equals(Visuals.text(b, "KeyCode")) && (type.equals("Bool") || type.equals("Direction1D"));
        int dir = direct ? 0 : direction(b, key, type);
        if (!direct && dir == 0 || !modifiersHeld(b)) return false;
        if (direct) {
            b.active = true;
            set(a, direct(type, b, true));
        } else {
            b.dirs |= dir;
            set(a, composite(type, b));
        }
        return true;
    }

    private void release(Action a, Binding b, String key) {
        String type = type(a);
        if (key.equals(Visuals.text(b, "PrimaryModifier")) || key.equals(Visuals.text(b, "SecondaryModifier"))) {
            letGo(a, b, type);
            return;
        }
        if (b.active && key.equals(Visuals.text(b, "KeyCode"))) {
            b.active = false;
            set(a, direct(type, b, false));
            return;
        }
        int dir = direction(b, key, type);
        if ((b.dirs & dir) == 0) return;
        b.dirs &= ~dir;
        set(a, composite(type, b));
    }

    private void letGo(Action a, Binding b, String type) {
        if (!b.active && b.dirs == 0) return;
        b.active = false;
        b.dirs = 0;
        set(a, type.equals("Bool") ? Boolean.FALSE : defaults(type));
    }

    public boolean key(String key, boolean down, boolean blocked, int above, int atMost) {
        if (all.isEmpty()) return false;
        int sunkAt = LOWEST;
        boolean stop = false;
        for (Action a : ordered(above, atMost)) {
            int priority = priority(a);
            boolean allowed = !blocked && priority >= sunkAt, bound = false;
            for (Instance child : new ArrayList<>(a.children())) {
                if (!(child instanceof Binding b) || !automatic(b)) continue;
                if (!down) release(a, b, key);
                else if (allowed && press(a, b, key)) bound = true;
            }
            if (!bound || !Visuals.bool(context(a), "Sink", false)) continue;
            sunkAt = Math.max(sunkAt, priority);
            stop |= priority > DEFAULT_CONTROLS_PRIORITY;
        }
        return stop;
    }

    public void move(double x, double y) {
        if (all.isEmpty()) return;
        for (Action a : ordered(LOWEST, HIGHEST)) {
            if (!"ViewportPosition".equals(type(a))) continue;
            for (Instance child : new ArrayList<>(a.children())) if (child instanceof Binding b && automatic(b) && "MousePosition".equals(Visuals.text(b, "KeyCode"))) set(a, new RbxVector2((float) x, (float) y).toLua());
        }
    }

    public void wheel(double notches) {
        wheelNotches += notches;
    }

    public void frame() {
        long now = System.nanoTime();
        double dt = Math.max((now - lastFrame) / 1e9, 1e-3), notches = wheelNotches;
        lastFrame = now;
        wheelNotches = 0;
        if (all.isEmpty()) return;
        InputHub in = env.input;
        boolean free = !"Default".equals(in.behavior) || Boolean.TRUE.equals(in.buttons.get("MouseButton2"));
        float dx = free ? (float) (in.frameDx * in.sensitivity) : 0, dy = free ? (float) (in.frameDy * in.sensitivity) : 0;
        for (Action a : ordered(LOWEST, HIGHEST)) {
            String type = type(a);
            for (Instance child : new ArrayList<>(a.children())) {
                if (!(child instanceof Binding b) || !automatic(b)) continue;
                String key = Visuals.text(b, "KeyCode");
                Object value;
                if (key.equals("MouseDelta") && type.equals("Direction2D")) value = scaled(type, b, dx, dy, 0);
                else if (key.equals("MouseWheel") && type.equals("Direction1D")) value = notches / dt * Visuals.number(b, "Scale", 1);
                else continue;
                if (b.framed != null ? InstanceLib.sameValue(b.framed, value) : InstanceLib.sameValue(defaults(type), value)) continue;
                b.framed = value;
                set(a, value);
            }
        }
    }

    public void button(Instance button, boolean down) {
        if (down) pressed.add(button);
        else pressed.remove(button);
        if (all.isEmpty()) return;
        for (Action a : ordered(LOWEST, HIGHEST)) {
            String type = type(a);
            boolean simple = type.equals("Bool") || type.equals("Direction1D");
            for (Instance child : new ArrayList<>(a.children())) {
                if (!(child instanceof Binding b) || !automatic(b)) continue;
                if (!down && Visuals.get(b, "UIModifier") == button) letGo(a, b, type);
                if (!simple || Visuals.get(b, "UIButton") != button) continue;
                if (down && modifiersHeld(b)) {
                    b.active = true;
                    set(a, direct(type, b, true));
                } else if (!down && b.active) {
                    b.active = false;
                    set(a, direct(type, b, false));
                }
            }
        }
    }
}
