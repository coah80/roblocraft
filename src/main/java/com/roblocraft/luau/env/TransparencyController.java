package com.roblocraft.luau.env;

import java.util.ArrayList;

public final class TransparencyController {
    static final double MAX_TWEEN_RATE = 2.8;
    static final String[] CLASSES = {"BasePart", "Decal", "Beam", "ParticleEmitter", "Trail", "Fire", "Smoke", "Sparkles", "Explosion"};
    final RbxEnv env;
    final ArrayList<Instance> parts = new ArrayList<>();
    final ArrayList<Instance> walk = new ArrayList<>();
    Instance character;
    boolean enabled, dirty = true;
    Double last;
    double value;
    long stamped;
    int refreshAge;

    TransparencyController(RbxEnv env) {
        this.env = env;
    }

    public boolean enabled() { return enabled; }

    public double value() { return value; }

    public void enable(boolean on) {
        enabled = on;
        if (!on) teardown();
    }

    public void update() {
        if (System.nanoTime() - stamped < 100_000_000L) return;
        Camera cam = env.currentCamera();
        if (cam == null) return;
        double x = cam.focus.x - cam.cframe.x, y = cam.focus.y - cam.cframe.y, z = cam.focus.z - cam.cframe.z;
        double distance = Math.sqrt(x * x + y * y + z * z);
        update(env.view != null && env.view.firstPerson() ? Math.min(distance, .5) : distance, 0);
    }

    public void update(double distance, double dt) {
        long now = System.nanoTime();
        if (now - stamped < 1_000_000L) return;
        double frame = dt > 0 ? dt : Math.min(.25, Math.max(0, (now - stamped) / 1e9));
        stamped = now;
        if (!enabled || env.localPlayer == null) return;
        subject();
        if (character == null) { if (value != 0 || !parts.isEmpty()) teardown(); return; }
        double transparency = distance < 2 ? 1 - (distance - .5) / 1.5 : 0;
        if (transparency < .5) transparency = 0;
        if (last != null && transparency < 1 && last < .95) {
            double max = MAX_TWEEN_RATE * Math.min(frame, .1);
            transparency = last + Math.clamp(transparency - last, -max, max);
        } else dirty = true;
        transparency = Math.clamp(Math.floor(transparency * 100 + .5) / 100, 0, 1);
        if (dirty || last == null || last.doubleValue() != transparency) {
            write(transparency);
            last = transparency;
        }
    }

    void subject() {
        Camera cam = env.currentCamera();
        Instance next = null;
        if (cam != null && cam.subject instanceof Humanoid humanoid && humanoid.parent instanceof Model model && model.isA("Model")) next = model;
        boolean changed = next != character;
        if (changed) {
            character = next;
            dirty = true;
            last = null;
            parts.clear();
            refreshAge = 0;
        }
        if (character != null && (changed || ++refreshAge >= 10)) {
            refreshAge = 0;
            cache();
        }
    }

    void cache() {
        walk.clear();
        parts.clear();
        character.descendants(walk);
        for (Instance instance : walk) if (modify(instance) && !inTool(instance)) parts.add(instance);
    }

    static boolean modify(Instance instance) {
        for (String className : CLASSES) if (instance.isA(className)) return true;
        return false;
    }

    static boolean inTool(Instance instance) {
        for (Instance parent = instance.parent(); parent != null; parent = parent.parent()) if (parent.isA("Tool")) return true;
        return false;
    }

    void write(double transparency) {
        value = transparency;
        for (Instance instance : parts) {
            double next = (float) transparency;
            Object current = instance.gen.get("LocalTransparencyModifier");
            if (current instanceof Double d && d.doubleValue() == next) continue;
            instance.gen.put("LocalTransparencyModifier", next);
            instance.changed("LocalTransparencyModifier", false);
        }
    }

    void teardown() {
        if (!parts.isEmpty()) {
            value = 0;
            for (Instance instance : parts) {
                Object current = instance.gen.get("LocalTransparencyModifier");
                if (current instanceof Double d && d.doubleValue() == 0) continue;
                instance.gen.put("LocalTransparencyModifier", 0d);
                instance.changed("LocalTransparencyModifier", false);
            }
            parts.clear();
        }
        last = null;
        dirty = true;
        character = null;
    }
}
