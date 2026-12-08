package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.*;
import java.util.*;

public final class Interactions {
    final RbxEnv env;
    final LinkedHashSet<Instance> shown = new LinkedHashSet<>();
    final IdentityHashMap<Instance, Hold> holds = new IdentityHashMap<>();
    final IdentityHashMap<Player, IdentityHashMap<Instance, Hold>> remoteHolds = new IdentityHashMap<>();
    final IdentityHashMap<Instance, PromptUi> ui = new IdentityHashMap<>();
    final LinkedHashSet<Instance> prompts = new LinkedHashSet<>();
    final LinkedHashSet<Instance> clickDetectors = new LinkedHashSet<>();
    final LinkedHashSet<Instance> dragDetectors = new LinkedHashSet<>();
    final LinkedHashSet<Instance> worldDialogs = new LinkedHashSet<>();
    final LinkedHashSet<Instance> adornmentInstances = new LinkedHashSet<>();
    final LinkedHashSet<Instance> steppingAdornments = new LinkedHashSet<>();
    final LinkedHashSet<Instance> wireframes = new LinkedHashSet<>();
    final IdentityHashMap<Instance, Boolean> sightResults = new IdentityHashMap<>();
    long sightFrame = -1;
    final ClickInteractions clicks;
    final DragInteractions drags;
    final DialogInteractions dialogs;
    public final Adornments adornments;
    String inputType = "Keyboard";
    Instance pointerPrompt;
    static final int HOLD_BEGIN = 0, HOLD_END = 1, TRIGGER = 2, TRIGGER_END = 3;

    static final class Hold {
        final double start;
        boolean triggered;
        final String source;
        Hold(double start, String source) { this.start = start; this.source = source; }
    }

    Interactions(RbxEnv env) { this.env = env; clicks = new ClickInteractions(this); drags = new DragInteractions(this); dialogs = new DialogInteractions(this); adornments = new Adornments(env); }

    void worldMembershipChanged(Instance instance, boolean inWorld) {
        if (instance.isA("ProximityPrompt")) membership(prompts, instance, inWorld);
        if (instance.isA("ClickDetector")) {
            membership(clickDetectors, instance, inWorld);
            clicks.membershipChanged(instance, inWorld);
        }
        if (instance.isA("DragDetector")) membership(dragDetectors, instance, inWorld);
        if (instance.isA("Dialog")) membership(worldDialogs, instance, inWorld);
    }

    static void membership(Set<Instance> registry, Instance instance, boolean present) {
        if (present) registry.add(instance);
        else registry.remove(instance);
    }

    void ancestryChanged(Instance instance) {
        if (clickDetectors.contains(instance)) clicks.membershipChanged(instance, instance.inWorld());
        if (!instance.isA("GuiBase3d") && !instance.isA("Highlight")) return;
        boolean present = false, gui = false;
        for (Instance p = instance; p != null; p = p.parent) {
            if (p instanceof Workspace) { present = true; break; }
            if (p.isA("PlayerGui") || p.isA("CoreGui")) gui = true;
            if (p == env.game) { present = gui; break; }
        }
        membership(adornmentInstances, instance, present);
        if (instance.isA("HandleAdornment") || instance.isA("HandlesBase")) membership(steppingAdornments, instance, present);
        if (instance.isA("WireframeHandleAdornment")) membership(wireframes, instance, present);
    }

    static void register(RbxEnv e) {
        DragInteractions.register(e);
        DialogInteractions.register(e);
        Adornments.register(e);
        e.cls("ProximityPrompt").method("InputHoldBegin", (env, s, a) -> {
            if (env.client) env.interactions.begin(s, "Script");
            return 0;
        }).method("InputHoldEnd", (env, s, a) -> {
            if (env.client) env.interactions.end(s);
            return 0;
        });
        e.addFrameHook(e.interactions::step);
    }

    public static Object value(Instance i, String name) {
        if (i == null) return null;
        Object m = i.cls.member(name);
        if (!(m instanceof ClassDesc.Property p)) return null;
        return Wire.unwrap(p.getter.get(i.env, i));
    }
    public static double number(Instance i, String name) { Object v = value(i, name); return v instanceof Number n ? n.doubleValue() : 0; }
    public static boolean bool(Instance i, String name) { return Boolean.TRUE.equals(value(i, name)); }
    public static String text(Instance i, String name) { Object v = value(i, name); return v instanceof RbxEnumItem en ? en.name : v instanceof String s ? s : ""; }
    public static Instance ref(Instance i, String name) { Object v = value(i, name); return v instanceof Instance inst ? inst : null; }
    static void set(Instance i, String name, Object value) {
        Object m = i.cls.member(name);
        if (m instanceof ClassDesc.Property p && p.setter != null) p.setter.set(i.env, i, p.converter == null ? value : p.converter.convert(i.env, name, value));
    }
    static void fire(Instance i, String name, Object... args) {
        if (i == null) return;
        RbxSignal s = i.eventIfExists(name);
        if (s != null) s.fire(args);
    }
    static BasePart part(Instance i) {
        if (i instanceof BasePart p) return p;
        if (i instanceof FxInstance f && f.isA("Attachment")) return f.part();
        if (i instanceof Model m && m.primaryPart instanceof BasePart p) return p;
        return null;
    }
    static LuaVector position(Instance i) {
        if (i instanceof FxInstance f && f.isA("Attachment")) return f.worldFrame().position();
        BasePart p = part(i);
        return p == null ? null : p.cframe.position();
    }
    static LuaVector playerPosition(Player p) {
        if (p == null || p.character == null) return null;
        Instance root = p.character.findFirstChild("HumanoidRootPart", false);
        return root instanceof BasePart b ? b.cframe.position() : null;
    }
    static double distance(LuaVector a, LuaVector b) { return a == null || b == null ? Double.POSITIVE_INFINITY : Math.sqrt((a.x-b.x)*(a.x-b.x)+(a.y-b.y)*(a.y-b.y)+(a.z-b.z)*(a.z-b.z)); }
    boolean valid(Instance prompt, Player player, boolean sight) {
        Instance service = env.service("ProximityPromptService");
        if (prompt.destroyed() || !prompt.isDescendantOf(env.workspace()) || !bool(prompt, "Enabled") || !bool(service, "Enabled")) return false;
        LuaVector target = position(prompt.parent), origin = playerPosition(player);
        if (distance(origin, target) > number(prompt, "MaxActivationDistance")) return false;
        if (sight && bool(prompt, "RequiresLineOfSight")) {
            Camera camera = env.currentCamera();
            if (camera != null) {
                if (sightFrame != env.scheduler.frame) { sightFrame = env.scheduler.frame; sightResults.clear(); }
                Boolean visible = sightResults.get(prompt);
                if (visible == null) { visible = lineOfSight(camera.cframe.position(), target, prompt.parent, player); sightResults.put(prompt, visible); }
                if (!visible) return false;
            }
        }
        return true;
    }
    boolean lineOfSight(LuaVector origin, LuaVector target, Instance targetInstance, Player player) {
        if (target == null) return false;
        if (targetInstance instanceof FxInstance f && f.isA("Attachment") && f.part() != null) targetInstance = f.part();
        Object character = player == null || player.character == null ? null : player.character.userdata(env);
        RbxRaycastParams params = new RbxRaycastParams(new Object[] {targetInstance.userdata(env), character});
        LuaVector direction = new LuaVector(target.x-origin.x, target.y-origin.y, target.z-origin.z);
        return env.queries.cast(QueryGeometry.point(origin), direction, params, null, 15000) == null;
    }
    void promptEvent(Instance prompt, int action, Player player) {
        String event = switch (action) { case HOLD_BEGIN -> "PromptButtonHoldBegan"; case HOLD_END -> "PromptButtonHoldEnded"; case TRIGGER -> "Triggered"; default -> "TriggerEnded"; };
        fire(prompt, event, player);
        String serviceEvent = action == TRIGGER ? "PromptTriggered" : action == TRIGGER_END ? "PromptTriggerEnded" : event;
        fire(env.service("ProximityPromptService"), serviceEvent, prompt, player);
    }
    void emit(Instance target, int action, Object... args) {
        if (env.client) {
            if (action <= TRIGGER_END) promptEvent(target, action, env.localPlayer);
            if (env.net != null && target.netId > 0) env.net.interaction(target, action, args);
        }
    }
    void begin(Instance prompt, String source) {
        if (!shown.contains(prompt) || holds.containsKey(prompt) || !valid(prompt, env.localPlayer, true)) return;
        Hold hold = new Hold(env.scheduler.gameTime(), source);
        holds.put(prompt, hold);
        if (number(prompt, "HoldDuration") > 0) emit(prompt, HOLD_BEGIN);
        else {
            hold.triggered = true;
            emit(prompt, TRIGGER);
        }
    }
    void end(Instance prompt) {
        Hold hold = holds.remove(prompt);
        if (hold == null) return;
        if (number(prompt, "HoldDuration") > 0) emit(prompt, HOLD_END);
        if (hold.triggered) emit(prompt, TRIGGER_END);
        if (pointerPrompt == prompt) pointerPrompt = null;
    }
    public void cancel() { for (Instance prompt : new ArrayList<>(holds.keySet())) end(prompt); drags.cancel(); adornments.cancel(); }
    void visibility(Instance prompt, boolean visible) {
        if (visible) {
            shown.add(prompt);
            if (!"Custom".equals(text(prompt, "Style"))) ui.put(prompt, new PromptUi(this, prompt));
            Object kind = RbxEnumItem.get("ProximityPromptInputType", inputType).toLua();
            fire(prompt, "PromptShown", kind);
            fire(env.service("ProximityPromptService"), "PromptShown", prompt, kind);
        } else {
            shown.remove(prompt);
            end(prompt);
            PromptUi view = ui.remove(prompt);
            if (view != null) view.destroy();
            fire(prompt, "PromptHidden");
            fire(env.service("ProximityPromptService"), "PromptHidden", prompt);
        }
    }
    public void step() {
        if (!env.client || env.localPlayer == null || env.view == null) {
            drags.step();
            dialogs.step();
            remoteHolds.entrySet().removeIf(en -> en.getKey().destroyed() || en.getKey().character == null);
            for (var en : remoteHolds.entrySet()) for (Instance p : new ArrayList<>(en.getValue().keySet())) if (!valid(p, en.getKey(), false)) {
                Hold h = en.getValue().remove(p);
                if (number(p, "HoldDuration") > 0) promptEvent(p, HOLD_END, en.getKey());
                if (h.triggered) promptEvent(p, TRIGGER_END, en.getKey());
            }
            return;
        }
        ArrayList<Instance> candidates = new ArrayList<>();
        for (Instance p : prompts) if (valid(p, env.localPlayer, true)) {
            LuaVector pos = position(p.parent);
            Camera cam = env.currentCamera();
            if (cam != null && cam.project(pos)[3] != 0) candidates.add(p);
        }
        candidates.sort(Comparator.comparingDouble(p -> distance(playerPosition(env.localPlayer), position(p.parent))));
        LinkedHashSet<Instance> next = new LinkedHashSet<>();
        HashSet<String> keys = new HashSet<>();
        int max = Math.clamp((int)number(env.service("ProximityPromptService"), "MaxPromptsVisible"), 0, 256);
        boolean exclusive = false;
        for (Instance p : candidates) {
            if (next.size() >= max) break;
            String rule = text(p, "Exclusivity"), key = text(p, "Gamepad".equals(inputType) ? "GamepadKeyCode" : "KeyboardKeyCode");
            if ("OneGlobally".equals(rule)) { if (exclusive) continue; exclusive = true; }
            if ("OnePerButton".equals(rule) && !keys.add(key)) continue;
            next.add(p);
        }
        for (Instance p : new ArrayList<>(shown)) if (!next.contains(p)) visibility(p, false);
        for (Instance p : next) if (!shown.contains(p)) visibility(p, true);
        for (Instance p : new ArrayList<>(shown)) {
            Hold h = holds.get(p);
            if (h != null && !h.triggered && env.scheduler.gameTime()-h.start+1e-8 >= number(p, "HoldDuration")) { h.triggered = true; emit(p, TRIGGER); }
            boolean custom = "Custom".equals(text(p, "Style"));
            PromptUi v = ui.get(p);
            if (custom && v != null) { v.destroy(); ui.remove(p); }
            else if (!custom) {
                if (v == null) { v = new PromptUi(this, p); ui.put(p, v); }
                v.update(h == null ? 0 : Math.min(1, (env.scheduler.gameTime()-h.start)/Math.max(.001,number(p,"HoldDuration"))));
            }
        }
        clicks.step();
        drags.step();
        dialogs.step();
        adornments.step();
    }
    public boolean input(InputObject input, boolean processed) {
        if (!env.client) return false;
        if (dialogs.input(input)) return true;
        if (adornments.input(input, processed)) return true;
        if (drags.input(input, processed)) return true;
        boolean begin = "Begin".equals(input.state), end = "End".equals(input.state) || "Cancel".equals(input.state);
        boolean keyboard = "Keyboard".equals(input.kind), gamepad = input.kind.startsWith("Gamepad");
        if (keyboard || gamepad) {
            inputType = gamepad ? "Gamepad" : "Keyboard";
            boolean used = false;
            for (Instance p : new ArrayList<>(shown)) {
                String key = text(p, gamepad ? "GamepadKeyCode" : "KeyboardKeyCode");
                if (!key.equals(input.key)) continue;
                if (begin && !processed) { begin(p, input.kind); used = true; }
                if (end && holds.containsKey(p) && input.kind.equals(holds.get(p).source)) { end(p); used = true; }
            }
            return used;
        }
        if ("MouseButton1".equals(input.kind)) {
            if (end && pointerPrompt != null) { end(pointerPrompt); return true; }
            if (begin) {
                ArrayList<GuiClasses.GuiInstance> under = GuiClasses.underAll(env, input.position.x, input.position.y);
                GuiClasses.GuiInstance top = null;
                for (var g : under) if (g.isA("GuiButton")) { top = g; break; }
                for (var en : ui.entrySet()) if (en.getValue().button == top && bool(en.getKey(), "ClickablePrompt")) {
                    pointerPrompt = en.getKey(); begin(pointerPrompt, "MouseButton1"); return true;
                }
            }
        }
        return clicks.input(input, processed);
    }
    public String cursor() { String drag=drags.cursor(); return drag!=null?drag:adornments.hover!=null?"rbxasset://textures/GrabRotateCursor.png":clicks.cursor(); }
    public void receive(Player player, Instance target, int action, Object[] args) {
        if (target == null || target.destroyed() || player == null) return;
        Object[] raw = args;
        try {
        args = Remotes.luaArgs(raw);
        if (env.client) {
            if (args.length == 0) return;
            Player sender = Instance.from(args[0]) instanceof Player p ? p : args[0] instanceof Player p ? p : null;
            if (sender == null || sender == env.localPlayer) return;
            if (action <= TRIGGER_END) promptEvent(target, action, sender);
            else if (action <= ClickInteractions.LEAVE) clicks.event(target, action, sender);
            else if (action <= DragInteractions.END) drags.event(target, action, sender, java.util.Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        if (action >= ClickInteractions.CLICK && action <= ClickInteractions.LEAVE) {
            if (clicks.receive(player, target, action) && env.net != null) env.net.interaction(target, action, new Object[]{player});
            return;
        }
        if (action >= DragInteractions.START && action <= DragInteractions.END) {
            if (drags.receive(player, target, action, args) && env.net != null) {
                Object[] out = new Object[args.length + 1]; out[0] = player; System.arraycopy(args, 0, out, 1, args.length);
                env.net.interaction(target, action, out);
            }
            return;
        }
        if (action >= DialogInteractions.OPEN && action <= DialogInteractions.CLOSE) {
            dialogs.receive(player, target, action, args);
            return;
        }
        if (!target.isA("ProximityPrompt") || action > TRIGGER_END || action < 0) return;
        IdentityHashMap<Instance, Hold> active = remoteHolds.computeIfAbsent(player, p -> new IdentityHashMap<>());
        Hold hold = active.get(target);
        boolean valid = valid(target, player, false);
        if (action == HOLD_BEGIN) {
            if (!valid || hold != null || active.size() >= 64 || number(target,"HoldDuration") <= 0) return;
            active.put(target, new Hold(env.scheduler.gameTime(), "Remote"));
        } else if (action == TRIGGER) {
            if (!valid || hold != null && hold.triggered) return;
            if (number(target,"HoldDuration") > 0 && (hold == null || env.scheduler.gameTime()-hold.start+.06 < number(target,"HoldDuration"))) return;
            if (hold == null) { hold = new Hold(env.scheduler.gameTime(), "Remote"); active.put(target, hold); }
            hold.triggered = true;
        } else if (action == HOLD_END) {
            if (hold == null) return;
            if (!hold.triggered) active.remove(target);
        } else {
            if (hold == null || !hold.triggered) return;
            active.remove(target);
        }
        promptEvent(target, action, player);
        if (env.net != null) env.net.interaction(target, action, new Object[]{player});
        } finally { Wire.unpin(env, raw); }
    }
}
