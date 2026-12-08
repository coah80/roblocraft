package com.roblocraft.luau.env;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxContent;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.env.types.RbxNumberRange;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.Userdata;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

public final class AudioGraph {
    static final int WIRE_CAP = 1024;
    static final int PLAYER_CAP = 64;
    static final int PATH_CAP = 8;
    static final Set<String> PASS = Set.of("AudioChannelMixer", "AudioChannelSplitter", "AudioAnalyzer");
    static final Set<String> STRUCTURAL = Set.of("Name", "Parent", "ClassName", "Archivable", "UniqueId", "Sandboxed", "Capabilities");

    private AudioGraph() {}

    public static final class Vm {
        final IdentityHashMap<Instance, Slot> slots = new IdentityHashMap<>();
        final IdentityHashMap<FxInstance, Boolean> clocks = new IdentityHashMap<>();
        final IdentityHashMap<FxInstance, JsonArray> effects = new IdentityHashMap<>();
        final IdentityHashMap<FxInstance, float[]> listeners = new IdentityHashMap<>();
        final IdentityHashMap<FxInstance, double[][]> distance = new IdentityHashMap<>();
        final IdentityHashMap<FxInstance, double[][]> listenerDistance = new IdentityHashMap<>();
        boolean wireWarned;
        boolean pathWarned;
        boolean playerWarned;
    }

    static final class Slot {
        final ArrayList<Live> lives = new ArrayList<>();
    }

    static final class Live {
        final String key;
        final FxInstance sound;
        Live(String key, FxInstance sound) { this.key = key; this.sound = sound; }
    }

    static final class Path {
        final ArrayList<Instance> effects = new ArrayList<>();
        Instance sink;
        boolean spatial;
    }

    static final class Hear {
        float[] ear;
        Instance listener;
        final ArrayList<Instance> effects = new ArrayList<>();
    }

    static final double[][] EMPTY_CURVE = new double[][] { new double[0], new double[0] };
    static final int CURVE_CAP = 400;

    public static void install(RbxEnv env) {
        ClassDesc player = env.cls("AudioPlayer");
        if (player == null) return;
        player.method("Play", (e, s, a) -> {
            if (a.has(1)) s.gen.put("TimePosition", a.number(1));
            s.gen.put("IsPlaying", Boolean.TRUE);
            s.changed("IsPlaying");
            s.changed("TimePosition");
            return 0;
        });
        player.method("Stop", (e, s, a) -> {
            s.gen.put("IsPlaying", Boolean.FALSE);
            s.gen.put("TimePosition", a.has(1) ? a.number(1) : 0.0);
            s.changed("IsPlaying");
            s.changed("TimePosition");
            return 0;
        });
        player.method("Pause", (e, s, a) -> {
            s.gen.put("IsPlaying", Boolean.FALSE);
            s.changed("IsPlaying");
            return 0;
        });
        for (String name : new String[] {"AudioEmitter", "AudioListener"}) {
            ClassDesc node = env.cls(name);
            if (node == null) continue;
            node.method("SetDistanceAttenuation", AudioGraph::setDistance);
            node.method("GetDistanceAttenuation", AudioGraph::getDistance);
        }
        String[] nodes = {"AudioPlayer", "AudioEmitter", "AudioListener", "AudioDeviceOutput", "AudioDeviceInput", "AudioReverb", "AudioEqualizer", "AudioFader", "AudioPitchShifter", "AudioCompressor", "AudioDistortion", "AudioEcho", "AudioFilter", "AudioFlanger", "AudioChorus", "AudioTremolo", "AudioLimiter", "AudioGate", "AudioChannelMixer", "AudioChannelSplitter", "AudioAnalyzer", "Wire"};
        for (String name : nodes) {
            ClassDesc c = env.cls(name);
            if (c != null) c.method("GetConnectedWires", (e, s, a) -> Classes.pushList(e, a, wires(e, s, a.string(1))));
        }
        ClassDesc wire = env.cls("Wire");
        if (wire != null && wire.member("Connected") instanceof ClassDesc.Property p) {
            wire.members.put("Connected", new ClassDesc.Property("Connected", p.type, (e, s) -> linked(s), null, null, true, true));
        }
    }

    public static void step(RbxEnv env) {
        if (env.closed) return;
        List<Instance> all = env.instancesOf("Wire","AudioPlayer");
        ArrayList<Instance> wires = new ArrayList<>();
        ArrayList<Instance> players = new ArrayList<>(), idle = new ArrayList<>();
        for (Instance s : all) {
            if (s.destroyed()) continue;
            if (s.isA("Wire")) wires.add(s);
            if (s.isA("AudioPlayer")) (flag(s, "IsPlaying") ? players : idle).add(s);
        }
        players.addAll(idle);
        List<Instance> used = wires.size() > WIRE_CAP ? wires.subList(0, WIRE_CAP) : wires;
        if (wires.size() > WIRE_CAP && !env.audio.wireWarned) {
            env.audio.wireWarned = true;
            env.output.warn("Too many wires", null);
        }
        for (Instance w : used) refresh(w);
        IdentityHashMap<Instance, Boolean> live = new IdentityHashMap<>();
        int n = 0;
        for (Instance p : players) {
            if (n >= PLAYER_CAP) {
                if (!env.audio.playerWarned && flag(p, "IsPlaying")) {
                    env.audio.playerWarned = true;
                    env.output.warn("Too many audio players", null);
                }
                break;
            }
            n++;
            live.put(p, Boolean.TRUE);
            tickPlayer(env, p, used);
        }
        ArrayList<Instance> gone = new ArrayList<>();
        for (Instance p : env.audio.slots.keySet()) if (p.destroyed() || !live.containsKey(p)) gone.add(p);
        for (Instance p : gone) dropSlot(env, env.audio.slots.remove(p));
    }

    public static void close(RbxEnv env) {
        for (Slot slot : new ArrayList<>(env.audio.slots.values())) dropSlot(env, slot);
        env.audio.slots.clear();
        env.audio.effects.clear();
        env.audio.listeners.clear();
        env.audio.distance.clear();
        env.audio.listenerDistance.clear();
        env.audio.clocks.clear();
    }

    public static void roots(RbxEnv env, Collection<Object> out) {
        for (Slot slot : env.audio.slots.values()) {
            for (Live live : slot.lives) if (live.sound != null && !live.sound.destroyed()) out.add(live.sound.userdata(env));
        }
    }

    public static boolean ownsClock(FxInstance sound) {
        return sound.env.audio.clocks.containsKey(sound);
    }

    public static void decorate(FxInstance sound, JsonObject props) {
        JsonArray extra = sound.env.audio.effects.get(sound);
        JsonArray legacy = legacy(sound);
        if (extra != null) for (var e : extra) legacy.add(e);
        if (!legacy.isEmpty()) props.add("Effects", legacy);
        double[][] curve = sound.env.audio.distance.get(sound);
        if (curve != null) props.add("DistanceCurve", packCurve(curve));
        double[][] listenerCurve = sound.env.audio.listenerDistance.get(sound);
        if (listenerCurve != null) props.add("ListenerCurve", packCurve(listenerCurve));
        float[] ear = sound.env.audio.listeners.get(sound);
        if (ear != null) {
            JsonArray a = new JsonArray();
            a.add(ear[0]);
            a.add(ear[1]);
            a.add(ear[2]);
            props.add("Listener", a);
        }
    }

    static void tickPlayer(RbxEnv env, Instance player, List<Instance> wires) {
        Slot slot = env.audio.slots.computeIfAbsent(player, k -> new Slot());
        ArrayList<Path> paths = paths(player, wires);
        if (paths.size() > PATH_CAP) {
            if (!env.audio.pathWarned) {
                env.audio.pathWarned = true;
                env.output.warn("Too many audio paths", null);
            }
            paths.subList(PATH_CAP, paths.size()).clear();
        }
        String asset = asset(player);
        boolean playing = flag(player, "IsPlaying");
        double length = 0;
        boolean ready = false;
        HashSet<String> keep = new HashSet<>();
        if (paths.isEmpty()) {
            Live loader = ensure(env, slot, "loader");
            if (loader != null) {
                keep.add(loader.key);
                sync(env, loader, player, asset, null, false, false, null);
                if (loader.sound.loaded) { ready = true; length = loader.sound.length; }
            }
        }
        for (Path path : paths) {
            String key = pathKey(path);
            Live live = ensure(env, slot, key);
            if (live == null) continue;
            keep.add(key);
            Hear heard = path.spatial ? bestHear(path.sink, wires) : null;
            boolean audible = !path.spatial || heard != null;
            sync(env, live, player, asset, path, audible, path.spatial, heard);
            if (!ready && live.sound.loaded) { ready = true; length = live.sound.length; }
        }
        slot.lives.removeIf(live -> {
            if (!live.sound.destroyed() && keep.contains(live.key)) return false;
            dropSound(env, live.sound);
            return true;
        });
        Object wasReady = player.gen.get("IsReady");
        if (Boolean.TRUE.equals(wasReady) != ready) {
            player.gen.put("IsReady", ready);
            player.changed("IsReady");
        }
        if (ready) {
            Object len = player.gen.get("TimeLength");
            if (!(len instanceof Number n) || Math.abs(n.doubleValue() - length) > 1e-4) {
                player.gen.put("TimeLength", length);
                player.changed("TimeLength");
            }
        }
        double t = num(player, "TimePosition", 0);
        if (playing && ready) {
            t = advance(player, t, length);
            player.gen.put("TimePosition", t);
            player.changed("TimePosition");
            playing = flag(player, "IsPlaying");
        }
        for (Live live : slot.lives) {
            live.sound.time = t;
            boolean want = playing && !asset.isEmpty() && audible(env, live);
            if (want && !live.sound.playing) live.sound.playSound(t > 0);
            else if (!want && live.sound.playing) live.sound.stopSound(true);
            live.sound.time = t;
        }
    }

    static boolean audible(RbxEnv env, Live live) {
        return live.sound.name != null && env.audio.effects.containsKey(live.sound) && !"loader".equals(live.key);
    }

    static void sync(RbxEnv env, Live live, Instance player, String asset, Path path, boolean audible, boolean spatial, Hear heard) {
        FxInstance voice = live.sound;
        if (!asset.equals(voice.text("SoundId"))) voice.set("SoundId", asset);
        voice.set("PlaybackSpeed", Math.max(0, Math.min(20, num(player, "PlaybackSpeed", 1))));
        voice.set("Looped", flag(player, "Looping"));
        voice.set("Volume", Math.max(0, Math.min(10, num(player, "Volume", 1))));
        float[] ear = heard == null ? null : heard.ear;
        if (path != null && spatial && rollMode(path.sink) >= 0) {
            RbxNumberRange bounds = range(path.sink, "DistanceAttenuationBounds");
            double min = bounds == null ? 4 : bounds.min;
            double max = bounds == null ? 10000 : bounds.max;
            voice.set("RollOffMinDistance", min);
            voice.set("RollOffMaxDistance", max);
            RbxEnumItem mode = RbxEnumItem.byValue("RollOffMode", rollMode(path.sink));
            if (mode != null) voice.set("RollOffMode", mode);
        }
        Instance parent = spatial && path != null ? spatialParent(path.sink) : service(env);
        if (parent == null) parent = service(env);
        if (parent != null && voice.parent() != parent) voice.setParent(parent);
        if (path == null || !audible) {
            env.audio.effects.remove(voice);
            env.audio.listeners.remove(voice);
            env.audio.distance.remove(voice);
            env.audio.listenerDistance.remove(voice);
            return;
        }
        JsonArray fx = new JsonArray();
        for (Instance e : path.effects) {
            JsonObject o = effectOf(e);
            if (o != null) fx.add(o);
        }
        if (heard != null) for (Instance e : heard.effects) {
            JsonObject o = effectOf(e);
            if (o != null) fx.add(o);
        }
        env.audio.effects.put(voice, fx);
        if (spatial && ear != null) env.audio.listeners.put(voice, ear);
        else env.audio.listeners.remove(voice);
        if (spatial && path != null && rollMode(path.sink) < 0) {
            env.audio.distance.put(voice, curveOrEmpty(path.sink));
            double[][] listenerCurve = heard == null ? null : curve(heard.listener);
            if (listenerCurve != null) env.audio.listenerDistance.put(voice, listenerCurve);
            else env.audio.listenerDistance.remove(voice);
        } else {
            env.audio.distance.remove(voice);
            env.audio.listenerDistance.remove(voice);
        }
    }

    static Live ensure(RbxEnv env, Slot slot, String key) {
        for (Live live : slot.lives) if (live.key.equals(key) && !live.sound.destroyed()) return live;
        FxInstance sound = make(env);
        if (sound == null) return null;
        Live live = new Live(key, sound);
        slot.lives.add(live);
        return live;
    }

    static FxInstance make(RbxEnv env) {
        Instance created = env.create("Sound");
        if (!(created instanceof FxInstance f)) return null;
        Instance svc = service(env);
        if (svc != null) f.setParent(svc);
        f.name = "AudioPlayerVoice";
        env.audio.clocks.put(f, Boolean.TRUE);
        return f;
    }

    static Instance service(RbxEnv env) {
        return env.game.findFirstChild("SoundService", false);
    }

    static double advance(Instance player, double t, double length) {
        double speed = Math.max(0, num(player, "PlaybackSpeed", 1));
        RbxNumberRange play = range(player, "PlaybackRegion");
        RbxNumberRange loop = range(player, "LoopRegion");
        boolean looping = flag(player, "Looping");
        double start = 0;
        double end = length;
        if (play != null && play.max > play.min && play.max < 59999f) {
            start = Math.max(0, play.min);
            end = Math.min(length, play.max);
        }
        double loopStart = start;
        double loopEnd = end;
        if (looping && loop != null && loop.max > loop.min && loop.max < 59999f) {
            loopStart = Math.max(start, loop.min);
            loopEnd = Math.min(end, loop.max);
            if (loopEnd <= loopStart) { loopStart = start; loopEnd = end; }
        }
        if (end <= start) return t;
        if (t < start) t = start;
        t += Scheduler.FRAME * speed;
        if (t >= loopEnd) {
            if (looping && loopEnd > loopStart) {
                double span = loopEnd - loopStart;
                t = loopStart + ((t - loopEnd) % span);
                RbxSignal looped = player.eventIfExists("Looped");
                if (looped != null) looped.fire();
            } else {
                t = start;
                player.gen.put("IsPlaying", Boolean.FALSE);
                player.changed("IsPlaying");
                RbxSignal ended = player.eventIfExists("Ended");
                if (ended != null) ended.fire();
            }
        }
        return t;
    }

    static ArrayList<Path> paths(Instance player, List<Instance> wires) {
        ArrayList<Path> out = new ArrayList<>();
        collect(player, wires, new IdentityHashMap<>(), new ArrayList<>(), out, 0);
        return out;
    }

    static void collect(Instance node, List<Instance> wires, IdentityHashMap<Instance, Boolean> seen, ArrayList<Instance> chain, ArrayList<Path> out, int depth) {
        if (node == null || depth > 32 || out.size() > PATH_CAP || seen.containsKey(node)) return;
        seen.put(node, Boolean.TRUE);
        if (node.isA("AudioEmitter") || node.isA("AudioDeviceOutput")) {
            Path p = new Path();
            p.effects.addAll(chain);
            p.sink = node;
            p.spatial = node.isA("AudioEmitter");
            out.add(p);
            seen.remove(node);
            return;
        }
        boolean pushed = effectOf(node) != null;
        if (pushed) chain.add(node);
        for (Instance w : wires) {
            if (out.size() > PATH_CAP) break;
            if (!linked(w) || inst(w, "SourceInstance") != node) continue;
            if (!isOutput(node, str(w, "SourceName", "Output"))) continue;
            collect(inst(w, "TargetInstance"), wires, seen, chain, out, depth + 1);
        }
        if (pushed) chain.remove(chain.size() - 1);
        seen.remove(node);
    }

    static Hear bestHear(Instance emitter, List<Instance> wires) {
        String group = group(emitter);
        float[] from = meters(emitter);
        Hear best = null;
        double bestG = -1;
        for (Instance s : emitter.env.instancesOf("AudioListener")) {
            if (s.destroyed() || !group.equals(group(s))) continue;
            ArrayList<Instance> chain = new ArrayList<>();
            if (!pathToDevice(s, wires, new IdentityHashMap<>(), chain, 0, new int[] { 0 })) continue;
            float[] at = meters(s);
            double g = 1;
            if (from != null && at != null) {
                double dx = from[0] - at[0], dy = from[1] - at[1], dz = from[2] - at[2];
                g = atten(emitter, Math.sqrt(dx * dx + dy * dy + dz * dz) / 0.36) * atten(s, Math.sqrt(dx * dx + dy * dy + dz * dz) / 0.36);
            }
            if (g > bestG) {
                bestG = g;
                best = new Hear();
                best.ear = at != null ? at : from;
                best.listener = s;
                best.effects.addAll(chain);
            }
        }
        return best;
    }

    static boolean pathToDevice(Instance node, List<Instance> wires, IdentityHashMap<Instance, Boolean> seen, ArrayList<Instance> chain, int depth, int[] visits) {
        if (node == null || depth > 32 || seen.containsKey(node) || ++visits[0] > WIRE_CAP) return false;
        seen.put(node, Boolean.TRUE);
        if (node.isA("AudioDeviceOutput")) return true;
        boolean pushed = effectOf(node) != null;
        if (pushed) chain.add(node);
        for (Instance w : wires) {
            if (!linked(w) || inst(w, "SourceInstance") != node) continue;
            if (pathToDevice(inst(w, "TargetInstance"), wires, seen, chain, depth + 1, visits)) return true;
        }
        if (pushed) chain.remove(chain.size() - 1);
        seen.remove(node);
        return false;
    }

    static double atten(Instance node, double studs) {
        if (node.isA("AudioListener")) {
            double[][] c = curve(node);
            return c == null ? 1 : interp(c[0], c[1], studs);
        }
        if (rollMode(node) < 0) {
            double[][] c = curve(node);
            return c == null ? inverseSquare(studs) : interp(c[0], c[1], studs);
        }
        RbxNumberRange bounds = range(node, "DistanceAttenuationBounds");
        double min = bounds == null ? 4 : bounds.min;
        double max = bounds == null ? 10000 : bounds.max;
        if (studs <= min) return 1;
        if (studs >= max || max <= min) return 0;
        double linear = 1 - (studs - min) / (max - min);
        double inverse = min / Math.max(min, studs);
        return switch (rollMode(node)) {
            case 1 -> linear;
            case 2 -> linear * linear;
            case 3 -> Math.min(inverse, linear * linear);
            default -> inverse;
        };
    }

    static double inverseSquare(double studs) {
        double d = Math.max(studs, 1);
        return 1.0 / (d * d);
    }

    static double interp(double[] d, double[] v, double x) {
        if (d.length == 0) return inverseSquare(x);
        if (x <= d[0]) return v[0];
        if (x >= d[d.length - 1]) return v[v.length - 1];
        int hi = 1;
        while (hi < d.length && d[hi] < x) hi++;
        int lo = hi - 1;
        double span = d[hi] - d[lo];
        if (span <= 0) return v[hi];
        double t = (x - d[lo]) / span;
        return v[lo] + (v[hi] - v[lo]) * t;
    }

    static int rollMode(Instance emitter) {
        return switch (enumName(emitter, "DistanceAttenuationMode", "Custom")) {
            case "Inverse" -> 0;
            case "Linear" -> 1;
            case "LinearSquared" -> 2;
            case "InverseTapered" -> 3;
            default -> -1;
        };
    }

    static double[][] curve(Instance node) {
        Object v = node.gen.get("distanceCurve");
        return v instanceof double[][] c ? c : null;
    }

    static double[][] curveOrEmpty(Instance node) {
        double[][] c = curve(node);
        return c == null ? EMPTY_CURVE : c;
    }

    static JsonArray packCurve(double[][] curve) {
        JsonArray out = new JsonArray();
        for (int i = 0; i < curve[0].length; i++) {
            JsonArray p = new JsonArray();
            p.add(curve[0][i]);
            p.add(curve[1][i]);
            out.add(p);
        }
        return out;
    }

    static int setDistance(RbxEnv env, Instance self, Args a) {
        if (!a.has(1)) {
            self.gen.remove("distanceCurve");
            return 0;
        }
        if (a.L.lua_type(a.first) != Lua.LUA_TTABLE) {
            a.L.luaL_error("invalid argument #1 to 'SetDistanceAttenuation' (table expected, got %s)", RbxEnv.typeName(a.L, a.get(1)));
            return 0;
        }
        LuaTable table = (LuaTable) a.get(1);
        ArrayList<double[]> pts = new ArrayList<>();
        a.L.pushvalueRaw(table);
        a.L.lua_pushnil();
        while (a.L.lua_next(-2) != 0) {
            if (!a.L.lua_isnumber(-2) || !a.L.lua_isnumber(-1)) {
                a.L.luaL_error("Distance attenuation keys and values must be numbers");
                return 0;
            }
            double dist = a.L.lua_tonumber(-2);
            double vol = a.L.lua_tonumber(-1);
            if (dist < 0 || Double.isNaN(dist) || Double.isInfinite(dist)) {
                a.L.luaL_error("Distance attenuation keys must be greater than or equal to 0");
                return 0;
            }
            if (vol < 0 || vol > 1 || Double.isNaN(vol)) {
                a.L.luaL_error("Distance attenuation values must be between 0 and 1");
                return 0;
            }
            pts.add(new double[] { dist, vol });
            a.L.lua_pop(1);
        }
        a.L.lua_pop(1);
        if (pts.size() > CURVE_CAP) {
            a.L.luaL_error("Distance attenuation curve exceeds %d points", CURVE_CAP);
            return 0;
        }
        pts.sort((x, y) -> Double.compare(x[0], y[0]));
        for (int i = 1; i < pts.size(); i++) {
            if (pts.get(i)[0] == pts.get(i - 1)[0]) {
                a.L.luaL_error("Distance attenuation keys must be unique");
                return 0;
            }
        }
        if (pts.isEmpty()) {
            self.gen.remove("distanceCurve");
            return 0;
        }
        double[] ds = new double[pts.size()];
        double[] vs = new double[pts.size()];
        for (int i = 0; i < pts.size(); i++) {
            ds[i] = pts.get(i)[0];
            vs[i] = pts.get(i)[1];
        }
        self.gen.put("distanceCurve", new double[][] { ds, vs });
        return 0;
    }

    static int getDistance(RbxEnv env, Instance self, Args a) {
        double[][] c = curve(self);
        a.L.lua_createtable(0, c == null ? 0 : c[0].length);
        if (c != null) {
            for (int i = 0; i < c[0].length; i++) {
                a.L.lua_pushnumber(c[0][i]);
                a.L.lua_pushnumber(c[1][i]);
                a.L.lua_rawset(-3);
            }
        }
        return 1;
    }

    static String pathKey(Path p) {
        StringBuilder b = new StringBuilder();
        for (Instance e : p.effects) b.append(System.identityHashCode(e)).append('/');
        b.append(p.spatial ? 's' : 'd').append(System.identityHashCode(p.sink));
        return b.toString();
    }

    static void refresh(Instance w) {
        boolean ok = linked(w);
        Object cur = w.gen.get("Connected");
        if (Boolean.TRUE.equals(cur) != ok) {
            w.gen.put("Connected", ok);
            w.changed("Connected");
        }
    }

    static boolean linked(Instance w) {
        Instance src = inst(w, "SourceInstance");
        Instance dst = inst(w, "TargetInstance");
        if (src == null || dst == null || src == dst) return false;
        return isOutput(src, str(w, "SourceName", "Output")) && isInput(dst, str(w, "TargetName", "Input"));
    }

    static boolean isOutput(Instance n, String pin) {
        String c = n.className();
        if (c.equals("AudioEmitter") || c.equals("AudioDeviceOutput") || c.equals("Wire")) return false;
        if (c.equals("AudioChannelSplitter")) return pin.equals("Output") || side(pin);
        return c.startsWith("Audio") && pin.equals("Output");
    }

    static boolean isInput(Instance n, String pin) {
        String c = n.className();
        if (c.equals("AudioPlayer") || c.equals("AudioDeviceInput") || c.equals("AudioListener") || c.equals("Wire")) return false;
        if (c.equals("AudioChannelMixer")) return pin.equals("Input") || side(pin);
        return c.startsWith("Audio") && pin.equals("Input");
    }

    static boolean side(String pin) {
        return switch (pin) {
            case "Left", "Right", "Center", "LFE", "BackLeft", "BackRight", "SideLeft", "SideRight" -> true;
            default -> false;
        };
    }

    static List<Instance> wires(RbxEnv env, Instance self, String pin) {
        ArrayList<Instance> out = new ArrayList<>();
        for (Instance w : env.instancesOf("Wire")) {
            if (!linked(w)) continue;
            boolean src = inst(w, "SourceInstance") == self && str(w, "SourceName", "Output").equals(pin);
            boolean dst = inst(w, "TargetInstance") == self && str(w, "TargetName", "Input").equals(pin);
            if (src || dst) out.add(w);
        }
        return out;
    }

    static JsonObject effectOf(Instance s) {
        String c = s.className();
        if (PASS.contains(c) || c.equals("AudioEmitter") || c.equals("AudioListener") || c.equals("AudioDeviceOutput") || c.equals("AudioDeviceInput") || c.equals("Wire") || c.equals("AudioPlayer")) return null;
        if (!c.startsWith("Audio") && !c.endsWith("SoundEffect")) return null;
        JsonObject o = new JsonObject();
        o.addProperty("class", c);
        for (ClassDesc d = s.cls; d != null && !d.name.equals("Instance") && !d.name.equals("Object"); d = d.superclass) {
            for (var en : d.ownMembers().entrySet()) {
                if (!(en.getValue() instanceof ClassDesc.Property p) || o.has(p.name) || STRUCTURAL.contains(p.name)) continue;
                if (p.name.equals("Enabled") && c.endsWith("SoundEffect") && !s.gen.containsKey("Enabled")) {
                    o.addProperty("Enabled", true);
                    continue;
                }
                Object v = p.getter.get(s.env, s);
                if (v instanceof Userdata u) v = u.data;
                if (v instanceof Instance) continue;
                if (v instanceof RbxEnumItem i) o.addProperty(p.name, i.name);
                else if (v instanceof Number n) o.addProperty(p.name, n);
                else if (v instanceof Boolean b) o.addProperty(p.name, b);
                else if (v instanceof String str) o.addProperty(p.name, str);
                else if (v instanceof RbxNumberRange r) {
                    JsonArray a = new JsonArray();
                    a.add(r.min);
                    a.add(r.max);
                    o.add(p.name, a);
                }
            }
        }
        return o;
    }

    static JsonArray legacy(FxInstance sound) {
        JsonArray out = new JsonArray();
        ArrayList<Instance> kids = new ArrayList<>();
        if (sound.children() != null) kids.addAll(sound.children());
        Object group = sound.value("SoundGroup");
        if (group instanceof Instance g && g.children() != null) kids.addAll(g.children());
        kids.sort((a, b) -> Double.compare(num(a, "Priority", 0), num(b, "Priority", 0)));
        for (Instance k : kids) {
            if (!k.className().endsWith("SoundEffect")) continue;
            if (k.gen.containsKey("Enabled") && Boolean.FALSE.equals(k.gen.get("Enabled"))) continue;
            JsonObject o = effectOf(k);
            if (o != null) out.add(o);
        }
        return out;
    }

    static String asset(Instance player) {
        Object v = read(player, "Asset");
        if (v instanceof Userdata u) v = u.data;
        if (v instanceof String s && !s.isEmpty()) return s;
        if (v instanceof RbxContent c && c.uri != null && !c.uri.isEmpty()) return c.uri;
        v = read(player, "AudioContent");
        if (v instanceof Userdata u) v = u.data;
        if (v instanceof String s) return s;
        if (v instanceof RbxContent c && c.uri != null) return c.uri;
        return "";
    }

    static Instance spatialParent(Instance node) {
        Instance anchor = anchor(node);
        if (anchor instanceof FxInstance || anchor instanceof BasePart) return anchor;
        return null;
    }

    static Instance anchor(Instance node) {
        if ("Instance".equals(enumName(node, "PositionType", "Parent"))) {
            Object v = read(node, "PositionInstance");
            if (v instanceof Userdata u) v = u.data;
            if (v instanceof Instance i) return i;
        }
        return node.parent();
    }

    static float[] meters(Instance node) {
        Instance anchor = anchor(node);
        if (anchor instanceof FxInstance f) {
            RbxCFrame w = f.worldFrame();
            return new float[] {w.x * 0.36f, w.y * 0.36f, w.z * 0.36f};
        }
        if (anchor instanceof BasePart p) return new float[] {p.cframe.x * 0.36f, p.cframe.y * 0.36f, p.cframe.z * 0.36f};
        return null;
    }

    static String group(Instance n) {
        Object v = read(n, "AudioInteractionGroup");
        if (v instanceof Userdata u) v = u.data;
        return v instanceof String s ? s : "";
    }

    static Object read(Instance s, String name) {
        Object m = s.cls.member(name);
        if (m instanceof ClassDesc.Property p) return p.getter.get(s.env, s);
        return s.gen.get(name);
    }

    static Instance inst(Instance s, String name) {
        Object v = s.gen.get(name);
        if (v instanceof Userdata u) v = u.data;
        return v instanceof Instance i ? i : null;
    }

    static String str(Instance s, String name, String def) {
        Object v = read(s, name);
        if (v instanceof Userdata u) v = u.data;
        return v instanceof String x && !x.isEmpty() ? x : def;
    }

    static double num(Instance s, String name, double def) {
        Object v = read(s, name);
        if (v instanceof Userdata u) v = u.data;
        return v instanceof Number n ? n.doubleValue() : def;
    }

    static boolean flag(Instance s, String name) {
        Object v = read(s, name);
        if (v instanceof Userdata u) v = u.data;
        return Boolean.TRUE.equals(v);
    }

    static String enumName(Instance s, String name, String def) {
        Object v = read(s, name);
        if (v instanceof Userdata u) v = u.data;
        if (v instanceof RbxEnumItem i) return i.name;
        if (v instanceof String str && !str.isEmpty()) return str;
        return def;
    }

    static RbxNumberRange range(Instance s, String name) {
        Object v = read(s, name);
        if (v instanceof Userdata u) v = u.data;
        return v instanceof RbxNumberRange r ? r : null;
    }

    static void dropSlot(RbxEnv env, Slot slot) {
        if (slot == null) return;
        for (Live live : slot.lives) dropSound(env, live.sound);
        slot.lives.clear();
    }

    static void dropSound(RbxEnv env, FxInstance f) {
        if (f == null) return;
        env.audio.clocks.remove(f);
        env.audio.effects.remove(f);
        env.audio.listeners.remove(f);
        env.audio.distance.remove(f);
        env.audio.listenerDistance.remove(f);
        if (!f.destroyed()) f.destroy();
    }
}
