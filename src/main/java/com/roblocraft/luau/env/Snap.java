package com.roblocraft.luau.env;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;

public final class Snap {
    public static final int CREATE = 1, PROP = 2, PARENT = 3, DESTROY = 4, ATTR = 5, TAG = 6, ENTITY = 7, ATTR_PART = 8,
        BEGIN = 9, END = 10, ATTR_KEYS = 11;
    public static final int CHUNK = 700_000;
    public static final int RECORD = 900_000;
    static final int SPLIT_AT = 80_000;
    static final String[] ROOTS = {"Workspace", "Players", "Lighting", "ReplicatedFirst", "ReplicatedStorage", "StarterGui", "StarterPack", "StarterPlayer", "Teams", "SoundService", "Chat", "MaterialService", "TextChatService", "JointsService"};

    static final String[] LIMBS = {"HumanoidRootPart", "Torso", "Head", "Right Arm", "Left Arm", "Right Leg", "Left Leg"};

    public static final class Ref {
        public final int id;

        public Ref(int id) {
            this.id = id;
        }
    }

    static final class Pend {
        final Instance inst;
        final String prop;
        final int id;

        Pend(Instance inst, String prop, int id) {
            this.inst = inst;
            this.prop = prop;
            this.id = id;
        }
    }

    private Snap() {}

    public static boolean rooted(Instance i) {
        for (Instance p = i; p != null; p = p.parent) {
            String n = p.className();
            for (String r : ROOTS) if (r.equals(n)) return true;
        }
        return false;
    }

    public static boolean visible(Instance i, Player viewer) {
        for (Instance p = i; p != null; p = p.parent) {
            String n = p.className();
            if (p instanceof Camera) return false;
            if (n.equals("ServerStorage") || n.equals("ServerScriptService") || n.equals("DataStoreService")) return false;
            if ((n.equals("PlayerScripts") || n.equals("PlayerGui")) && p.parent instanceof Player owner && owner != viewer) return false;
        }
        return rooted(i);
    }

    static boolean replicates(Instance i) {
        for (Instance p = i; p != null; p = p.parent) {
            String n = p.className();
            if (p instanceof Camera || n.equals("ServerStorage") || n.equals("ServerScriptService") || n.equals("DataStoreService")) return false;
        }
        return rooted(i);
    }

    public static boolean sendSource(Instance i) {
        if (!(i instanceof Script s)) return false;
        if (s.cls.isA("LocalScript") || s.module) return true;
        return "Client".equals(s.runContext);
    }

    public static void assign(RbxEnv env, Instance i) {
        if (i.netId != 0 || i.destroyed()) return;
        i.netId = env.nextNet++;
        if (i.netId == 0) i.netId = env.nextNet++;
        env.byNet.put(i.netId, i);
    }

    public static int depth(Instance i) {
        int n = 0;
        for (Instance p = i; p != null; p = p.parent) n++;
        return n;
    }

    public static byte[] create(RbxEnv env, Instance i) {
        return create(env, i, null);
    }

    public static void addCreate(RbxEnv env, Instance i, ArrayList<byte[]> out) {
        ArrayList<String> later = new ArrayList<>();
        byte[] rec = create(env, i, later);
        if (rec.length > RECORD) return;
        out.add(rec);
        for (String key : later) addAttrPart(env, i, key, out);
    }

    public static void addAttrs(RbxEnv env, Instance i, ArrayList<byte[]> out) {
        ArrayList<String> later = new ArrayList<>();
        for (var e : i.attributes.entrySet()) if (longString(e.getValue())) later.add(e.getKey());
        if (later.isEmpty()) {
            try {
                byte[] all = attrs(env, i);
                if (all.length <= RECORD) {
                    out.add(all);
                    return;
                }
            } catch (RuntimeException ignored) {}
        }
        Wire.Buf keys = new Wire.Buf();
        keys.limit = RECORD;
        keys.u8(ATTR_KEYS);
        keys.varint(i.netId);
        keys.varint(i.attributes.size());
        for (String key : i.attributes.keySet()) keys.str(key);
        out.add(keys.bytes());
        for (String key : i.attributes.keySet()) addAttrPart(env, i, key, out);
    }

    static byte[] create(RbxEnv env, Instance i, ArrayList<String> deferred) {
        Wire.Buf b = new Wire.Buf();
        b.limit = RECORD;
        b.u8(CREATE);
        b.varint(i.netId);
        b.str(i.className());
        b.str(i.name == null ? "" : i.name);
        b.varint(i.parent == null || i.parent instanceof DataModel ? 0 : i.parent.netId);
        int entity = i instanceof BasePart part ? part.replicatedEntity : 0;
        b.varint(Math.max(0, entity));
        boolean source = sendSource(i);
        b.u8(source ? 1 : 0);
        if (source) b.str(((Script) i).source == null ? "" : ((Script) i).source);
        ArrayList<ClassDesc.Property> props = props(i);
        b.varint(props.size());
        for (ClassDesc.Property p : props) {
            b.str(p.name);
            Object value = null;
            try {
                value = p.getter.get(env, i);
            } catch (RuntimeException ignored) {}
            Wire.write(b, env, value);
        }
        int attrCount = 0;
        for (var e : i.attributes.entrySet()) if (deferred == null || !longString(e.getValue())) attrCount++;
        b.varint(attrCount);
        for (var e : i.attributes.entrySet()) {
            if (deferred != null && longString(e.getValue())) {
                deferred.add(e.getKey());
                continue;
            }
            b.str(e.getKey());
            Wire.write(b, env, e.getValue());
        }
        b.varint(i.tags.size());
        for (String t : i.tags) b.str(t);
        return b.bytes();
    }

    public static byte[] prop(RbxEnv env, Instance i, String name) {
        if ("Name".equals(name)) {
            Wire.Buf b = new Wire.Buf();
            b.u8(PROP); b.varint(i.netId); b.str(name); Wire.write(b, env, i.name());
            return b.bytes();
        }
        if ("Source".equals(name) && i instanceof Script s) {
            Wire.Buf b = new Wire.Buf();
            b.limit = RECORD;
            b.u8(PROP);
            b.varint(i.netId);
            b.str(name);
            Wire.write(b, env, sendSource(i) ? (s.source == null ? "" : s.source) : "");
            return b.bytes();
        }
        Object member = Adornments.WIRE_STATE.equals(name) && i.isA("WireframeHandleAdornment") ? Adornments.WIRE_PROPERTY : CollisionGroups.DATA.equals(name) && i.isA("Workspace") ? CollisionGroups.DATA_PROPERTY : Terrain.COLORS.equals(name) && i.isA("Terrain") ? Terrain.COLORS_PROPERTY : i.cls.member(name);
        if (!(member instanceof ClassDesc.Property p) || skip(p)) return null;
        Wire.Buf b = new Wire.Buf();
        b.limit = RECORD;
        b.u8(PROP);
        b.varint(i.netId);
        b.str(name);
        Object value = null;
        try {
            value = p.getter.get(env, i);
        } catch (RuntimeException ignored) {}
        Wire.write(b, env, value);
        return b.bytes();
    }

    public static byte[] parent(Instance i) {
        Wire.Buf b = new Wire.Buf();
        b.u8(PARENT);
        b.varint(i.netId);
        b.varint(i.parent == null || i.parent instanceof DataModel ? 0 : i.parent.netId);
        return b.bytes();
    }

    public static byte[] destroy(int id) {
        Wire.Buf b = new Wire.Buf();
        b.u8(DESTROY);
        b.varint(id);
        return b.bytes();
    }

    public static byte[] attrs(RbxEnv env, Instance i) {
        Wire.Buf b = new Wire.Buf();
        b.limit = RECORD;
        b.u8(ATTR);
        b.varint(i.netId);
        b.varint(i.attributes.size());
        for (var e : i.attributes.entrySet()) {
            b.str(e.getKey());
            Wire.write(b, env, e.getValue());
        }
        return b.bytes();
    }

    public static byte[] tag(Instance i, String tag, boolean added) {
        Wire.Buf b = new Wire.Buf();
        b.u8(TAG);
        b.varint(i.netId);
        b.str(tag);
        b.u8(added ? 1 : 0);
        return b.bytes();
    }

    public static void apply(RbxEnv env, byte[] body, boolean finishSnapshot) {
        apply(env, new Wire.In(body), finishSnapshot);
    }

    public static void apply(RbxEnv env, Wire.In in, boolean finishSnapshot) {
        boolean was = env.applying;
        boolean defer = env.deferScripts;
        boolean loading = finishSnapshot && !env.snapshotReady;
        int mark = env.L.lua_gettop();
        env.applying = true;
        env.deferScripts = true;
        env.deferRefs = true;
        env.replicaSignals = true;
        env.running.push(env.L);
        try {
            while (in.left() > 0) record(env, in);
            env.deferRefs = false;
            if (!env.replicaBatch) settle(env, finishSnapshot);
        } finally {
            env.deferRefs = false;
            env.running.pop();
            env.deferScripts = defer;
            if (finishSnapshot) env.snapshotReady = true;
            try {
                if (!env.replicaBatch) {
                    env.replicaSignals = false;
                    env.applying = was;
                    env.flushReplication();
                    flushCharacters(env);
                    ScriptRuntime.flush(env);
                    if (loading) loaded(env);
                }
            } finally {
                env.applying = was;
                if (!env.replicaBatch) try { flushCharacters(env); } catch (RuntimeException ignored) {}
                try { if (env.L.lua_gettop() > mark) env.L.lua_settop(mark); } catch (RuntimeException ignored) {}
            }
        }
    }

    public static void loaded(RbxEnv env) {
        env.snapshotReady = true;
        RbxSignal signal = env.game.eventIfExists("Loaded");
        if (signal != null) signal.fire();
    }

    static void record(RbxEnv env, Wire.In in) {
        int op = in.u8();
        if (op == BEGIN) {
            if (env.replicaBatch) throw new IllegalArgumentException("nested replication batch");
            env.replicaBatch = true;
        } else if (op == END) {
            if (!env.replicaBatch) throw new IllegalArgumentException("missing replication batch");
            env.replicaBatch = false;
        } else if (op == CREATE) create(env, in);
        else if (op == PROP) prop(env, in);
        else if (op == PARENT) parent(env, in);
        else if (op == DESTROY) {
            int id = in.varint();
            Instance i = env.byNet.get(id);
            if (i != null && !i.destroyed()) dropMirror(env, i);
            else env.byNet.remove(id);
        } else if (op == ATTR) attrs(env, in);
        else if (op == ATTR_PART) attrPart(env, in);
        else if (op == ATTR_KEYS) attrKeys(env, in);
        else if (op == TAG) tag(env, in);
        else if (op == ENTITY) {
            int id = in.varint(), entity = in.varint();
            if (env.byNet.get(id) instanceof BasePart p) p.bindEntity(entity);
        }
        else throw new IllegalArgumentException("bad replication record");
    }

    static void create(RbxEnv env, Wire.In in) {
        int id = in.varint();
        String cls = in.str();
        String name = in.str();
        int parentId = in.varint();
        int entity = in.varint();
        boolean source = in.u8() != 0;
        String text = source ? in.str() : "";
        int nprops = in.varint();
        String[] names = new String[nprops];
        Object[] values = new Object[nprops];
        for (int i = 0; i < nprops; i++) {
            names[i] = in.str();
            values[i] = Wire.read(in, env);
        }
        int nattrs = in.varint();
        String[] keys = new String[nattrs];
        Object[] attrs = new Object[nattrs];
        for (int i = 0; i < nattrs; i++) {
            keys[i] = in.str();
            attrs[i] = Wire.read(in, env);
        }
        int ntags = in.varint();
        String[] tags = new String[ntags];
        for (int i = 0; i < ntags; i++) tags[i] = in.str();
        Instance inst = bind(env, id, cls, name, parentId);
        if (inst == null) return;
        env.byNet.put(id, inst);
        inst.netId = id;
        if (!name.equals(inst.name())) inst.setName(name);
        if (inst instanceof Script s) {
            s.source = text;
        }
        if (inst instanceof BasePart part) part.bindEntity(entity);
        for (int i = 0; i < nprops; i++) put(env, inst, names[i], values[i]);
        HashSet<String> keep = new HashSet<>(java.util.Arrays.asList(keys));
        for (String key : new ArrayList<>(inst.attributes.keySet())) if (!keep.contains(key)) inst.setAttribute(key, null);
        for (int i = 0; i < nattrs; i++) inst.setAttribute(keys[i], Wire.lua(attrs[i]));
        for (String t : new ArrayList<>(inst.tags)) inst.removeTag(t, false);
        for (String t : tags) inst.addTag(t);
        if (parentId == 0 && inst.parent instanceof DataModel) {
            recall(inst);
            return;
        }
        holdParent(env, inst, parentId);
        recall(inst);
    }

    static Instance bind(RbxEnv env, int id, String cls, String name, int parentId) {
        Instance known = env.byNet.get(id);
        if (known != null && !known.destroyed()) return known;
        if (known != null) env.byNet.remove(id);
        if (parentId == 0) {
            Instance svc = env.game.findService(cls);
            if (svc != null && svc.netId == 0) return svc;
        }
        Instance parent = parentId == 0 ? env.game : env.byNet.get(parentId);
        if (parent != null && parent.destroyed()) {
            env.byNet.remove(parentId);
            parent = null;
        }
        if (parent != null) {
            Instance child = parent.findFirstChild(name, false);
            if (child != null && !child.destroyed() && child.className().equals(cls) && child.netId == 0) return child;
        }
        return env.create(cls);
    }

    static void prop(RbxEnv env, Wire.In in) {
        Instance i = env.byNet.get(in.varint());
        String name = in.str();
        Object value = Wire.read(in, env);
        if (i != null && !i.destroyed()) put(env, i, name, value);
        else if (i != null) env.byNet.remove(i.netId);
    }

    static void parent(RbxEnv env, Wire.In in) {
        Instance i = env.byNet.get(in.varint());
        int parentId = in.varint();
        if (i == null || i.destroyed()) return;
        holdParent(env, i, parentId);
        recall(i);
    }

    static void holdParent(RbxEnv env, Instance i, int parentId) {
        if (env.deferRefs) {
            env.pends.add(new Pend(i, null, parentId));
            return;
        }
        if (parentId == 0) {
            if (!(i.parent instanceof DataModel)) i.setParent(null);
            return;
        }
        Instance parent = env.byNet.get(parentId);
        if (parent == null || parent.destroyed()) {
            if (parent != null) env.byNet.remove(parentId);
            env.pends.add(new Pend(i, null, parentId));
            return;
        }
        if (i.parent != parent) i.setParent(parent);
    }

    static void attrPart(RbxEnv env, Wire.In in) {
        Instance i = env.byNet.get(in.varint());
        String key = in.str();
        Object value = Wire.lua(Wire.read(in, env));
        if (i != null && !i.destroyed()) i.setAttribute(key, value);
    }

    static void addAttrPart(RbxEnv env, Instance i, String key, ArrayList<byte[]> out) {
        Object value = i.getAttribute(key);
        try {
            Wire.Buf b = new Wire.Buf();
            b.limit = RECORD;
            b.u8(ATTR_PART);
            b.varint(i.netId);
            b.str(key);
            Wire.write(b, env, value);
            byte[] rec = b.bytes();
            if (rec.length <= RECORD) out.add(rec);
        } catch (RuntimeException ignored) {}
    }

    static boolean longString(Object value) {
        return value instanceof String s && s.length() > SPLIT_AT;
    }

    static void attrs(RbxEnv env, Wire.In in) {
        Instance i = env.byNet.get(in.varint());
        int n = in.varint();
        String[] keys = new String[n];
        Object[] values = new Object[n];
        for (int k = 0; k < n; k++) {
            keys[k] = in.str();
            values[k] = Wire.lua(Wire.read(in, env));
        }
        if (i == null) return;
        HashSet<String> keep = new HashSet<>();
        for (int k = 0; k < n; k++) {
            keep.add(keys[k]);
            i.setAttribute(keys[k], values[k]);
        }
        for (String key : new ArrayList<>(i.attributes.keySet())) if (!keep.contains(key)) i.setAttribute(key, null);
    }

    static void attrKeys(RbxEnv env, Wire.In in) {
        Instance i = env.byNet.get(in.varint());
        int n = in.varint();
        HashSet<String> keep = new HashSet<>();
        for (int k = 0; k < n; k++) keep.add(in.str());
        if (i != null) for (String key : new ArrayList<>(i.attributes.keySet())) if (!keep.contains(key)) i.setAttribute(key, null);
    }

    static void tag(RbxEnv env, Wire.In in) {
        Instance i = env.byNet.get(in.varint());
        String tag = in.str();
        boolean add = in.u8() != 0;
        if (i == null) return;
        if (add) i.addTag(tag);
        else i.removeTag(tag, false);
    }

    static void put(RbxEnv env, Instance i, String name, Object raw) {
        if ("Name".equals(name) && raw instanceof String text) { i.setName(text); return; }
        if (Adornments.WIRE_STATE.equals(name) && i.isA("WireframeHandleAdornment")) { i.gen.put(name, Wire.lua(raw)); return; }
        if (CollisionGroups.DATA.equals(name) && i.isA("Workspace")) { if (raw instanceof String text) env.collisionGroups.fromWire(env, text); return; }
        if (Terrain.COLORS.equals(name) && i instanceof Terrain terrain) { if (raw instanceof String text) terrain.colorsFromWire(text); return; }
        if (raw instanceof Ref ref) {
            env.pends.add(new Pend(i, name, ref.id));
            return;
        }
        if ("Source".equals(name) && i instanceof Script s && raw instanceof String text) {
            if (text.equals(s.source)) return;
            s.source = text;
            s.changed("Source");
            ScriptRuntime.sourceChanged(s);
            return;
        }
        if (mirrorRef(i, name, raw)) return;
        if (i.isA("TextSource") && name.equals("UserId") && raw instanceof Double) { i.gen.put(name, raw); i.changed(name); return; }
        if (i.isA("TextChatService") && name.equals("ChatVersion")) { i.gen.put(name, com.roblocraft.luau.env.types.RbxEnumItem.from(Wire.lua(raw))); i.changed(name); return; }
        if (i instanceof Player player && "UserId".equals(name)) {
            if (raw instanceof Double d && player.userId != d.longValue()) { player.userId = d.longValue(); player.changed("UserId"); }
            return;
        }
        if (!(i.cls.member(name) instanceof ClassDesc.Property p) || p.setter == null) {
            if (i instanceof Player player) {
                if ("DisplayName".equals(name) && raw instanceof String s) player.displayName = s;
            }
            return;
        }
        Model previous = "Character".equals(name) && i instanceof Player pl ? pl.character : null;
        com.roblocraft.luau.vm.LuaState thread = env.currentThread();
        int mark = thread == null ? 0 : thread.lua_gettop();
        try {
            Object lua = Wire.lua(raw);
            Object converted = p.converter == null ? lua : p.converter.convert(env, name, lua);
            if (i instanceof Player player && putTeamField(player, name, converted)) return;
            p.setter.set(env, i, converted);
            if ("Character".equals(name) && i instanceof Player player) {
                if (player.character != null) linkCharacter(player, player.character);
                noteCharacter(player, previous, player.character);
                if (previous != player.character) PlaceCharacters.replicatedCharacter(player);
            }
        } catch (RuntimeException ex) {
            if (thread != null) try { if (thread.lua_gettop() > mark) thread.lua_settop(mark); } catch (RuntimeException ignored) {}
            putWarning(i, name);
        }
    }

    static boolean putTeamField(Player player, String name, Object value) {
        if ("Neutral".equals(name) && value instanceof Boolean next) {
            if (player.neutral != next) { player.neutral = next; player.changed("Neutral"); }
            return true;
        }
        if ("TeamColor".equals(name) && value instanceof com.roblocraft.luau.env.types.RbxBrickColor next) {
            if (!Player.sameColor(player.teamColor, next)) { player.teamColor = next; player.changed("TeamColor"); }
            return true;
        }
        return false;
    }

    static final java.util.HashSet<String> putWarnings = new java.util.HashSet<>();

    static void putWarning(Instance i, String name) {
        String key = i.className() + "." + name;
        boolean log;
        synchronized (putWarnings) { log = putWarnings.size() < 64 && putWarnings.add(key); }
        if (log) i.env.output.warn("Replication could not set " + key + " on the client; the property was left unchanged", null);
    }

    static boolean mirrorRef(Instance i, String name, Object raw) {
        if ("Occupant".equals(name) && i instanceof Seat seat) {
            Instance found = raw instanceof Instance inst ? inst : Instance.from(raw);
            if (raw != null && !(found instanceof Humanoid)) return true;
            Humanoid next = (Humanoid) found;
            if (seat.occupant == next) return true;
            seat.occupant = next;
            seat.changed("Occupant");
            return true;
        }
        if ("SeatPart".equals(name) && i instanceof Humanoid humanoid) {
            Instance found = raw instanceof Instance inst ? inst : Instance.from(raw);
            if (raw != null && !(found instanceof BasePart)) return true;
            BasePart next = (BasePart) found;
            if (humanoid.seatPart == next) return true;
            humanoid.seatPart = next;
            humanoid.changed("SeatPart");
            return true;
        }
        return false;
    }

    static final class CharacterNote {
        final Player player;
        final String signal;
        Model model;

        CharacterNote(Player player, String signal, Model model) {
            this.player = player;
            this.signal = signal;
            this.model = model;
        }
    }

    static void noteCharacter(Player player, Model old, Model next) {
        if (!player.env.client || old == next) return;
        if (player.env.deferScripts || !player.env.snapshotReady) {
            if (old != null) {
                boolean skip = false;
                for (int i = 0; i < player.env.characterNotes.size(); i++) {
                    CharacterNote n = player.env.characterNotes.get(i);
                    if (n.player == player && "CharacterAdded".equals(n.signal) && n.model == old) { player.env.characterNotes.remove(i); skip = true; break; }
                }
                if (!skip) player.env.characterNotes.add(new CharacterNote(player, "CharacterRemoving", old));
            }
            if (next != null) {
                boolean merged = false;
                for (CharacterNote n : player.env.characterNotes) if (n.player == player && "CharacterAdded".equals(n.signal)) { n.model = next; merged = true; break; }
                if (!merged) player.env.characterNotes.add(new CharacterNote(player, "CharacterAdded", next));
            }
            return;
        }
        fireCharacter(player, old, next);
    }

    static void fireCharacter(Player player, Model old, Model next) {
        if (old != null) {
            RbxSignal removing = player.eventIfExists("CharacterRemoving");
            if (removing != null) removing.fire(old);
        }
        if (next != null) {
            RbxSignal added = player.eventIfExists("CharacterAdded");
            if (added != null) added.fire(next);
        }
    }

    static void flushCharacters(RbxEnv env) {
        if (env.deferScripts || !env.snapshotReady || env.characterNotes.isEmpty()) return;
        ArrayList<CharacterNote> notes = new ArrayList<>(env.characterNotes);
        env.characterNotes.clear();
        for (CharacterNote note : notes) {
            if (note.player.destroyed() || note.model.destroyed()) continue;
            RbxSignal signal = note.player.eventIfExists(note.signal);
            if (signal != null) signal.fire(note.model);
        }
    }

    static void settle(RbxEnv env, boolean finish) {
        ArrayList<Pend> left = new ArrayList<>();
        for (Pend pend : new ArrayList<>(env.pends)) {
            if (pend.inst == null || pend.inst.destroyed()) continue;
            if (pend.prop == null && pend.id == 0) {
                if (!(pend.inst.parent instanceof DataModel)) pend.inst.setParent(null);
                continue;
            }
            Instance target = env.byNet.get(pend.id);
            if (target != null && target.destroyed()) {
                env.byNet.remove(pend.id);
                target = null;
            }
            if (target == null) {
                if (finish || env.snapshotReady) {
                    if (pend.prop == null) {
                        if (!(pend.inst.parent instanceof DataModel)) pend.inst.setParent(null);
                    } else put(env, pend.inst, pend.prop, null);
                } else left.add(pend);
                continue;
            }
            if (pend.prop == null) {
                if (pend.inst.parent != target) pend.inst.setParent(target);
                recall(pend.inst);
            } else put(env, pend.inst, pend.prop, target);
        }
        env.pends.clear();
        env.pends.addAll(left);
    }

    static void recall(Instance inst) {
        if (inst instanceof Camera cam && inst.parent instanceof Workspace w) {
            w.current = cam;
            if (cam.cameraType.equals("Fixed")) cam.cameraType = "Custom";
        }
        if (inst.env.client && inst instanceof Player player && inst.env.localName != null && inst.env.localName.equals(player.name())) inst.env.localPlayer = player;
        if (inst instanceof Model model && model.characterPlayer != null) linkCharacter(model.characterPlayer, model);
        if (inst instanceof BasePart part && part.parent instanceof Model model && model.characterPlayer != null) limb(part, model.characterPlayer);
    }

    static void linkCharacter(Player player, Model model) {
        model.characterPlayer = player;
        player.character = model;
        for (Instance child : model.children) if (child instanceof BasePart part) limb(part, player);
        if (!(model.primaryPart instanceof BasePart)) {
            Instance root = model.findFirstChild("HumanoidRootPart", false);
            if (root != null) model.primaryPart = root;
        }
        if (player.env.client) ScriptRuntime.parented(model);
    }

    static void dropMirror(RbxEnv env, Instance root) {
        ArrayList<Instance> gone = new ArrayList<>();
        gone.add(root);
        root.descendants(gone);
        HashSet<Integer> ids = new HashSet<>();
        for (Instance d : gone) if (d.netId != 0) ids.add(d.netId);
        ArrayList<Pend> pending = new ArrayList<>(env.pends);
        env.pends.clear();
        for (Pend pend : pending) {
            if (pend.inst == null || pend.inst.destroyed() || gone.contains(pend.inst)) continue;
            if (ids.contains(pend.id)) {
                if (pend.prop == null) {
                    if (!pend.inst.parentLocked && !(pend.inst.parent instanceof DataModel)) pend.inst.setParent(null);
                } else put(env, pend.inst, pend.prop, null);
                continue;
            }
            env.pends.add(pend);
        }
        for (int id : ids) {
            Instance mapped = env.byNet.get(id);
            if (mapped != null && gone.contains(mapped)) env.byNet.remove(id);
        }
        if (!root.destroyed()) root.destroy();
    }

    static void limb(BasePart part, Player player) {
        if(Players.customBody(player.character))return;
        if(player.character!=null&&"R15".equals(player.character.getAttribute("_HumanoidRig"))){
            int index=com.roblocraft.client.avatar.R15Rig.index(part.name);
            if(index>=0){part.characterOwner=player;part.characterLimb=index;part.env.touches.refresh(part);return;}
        }
        for (int i = 0; i < LIMBS.length; i++) if (LIMBS[i].equals(part.name)) {
            part.characterOwner = player;
            part.env.touches.refresh(part);
            part.characterLimb = i;
            return;
        }
    }

    static ArrayList<ClassDesc.Property> props(Instance i) {
        ArrayList<ClassDesc.Property> out = new ArrayList<>();
        HashSet<String> names=new HashSet<>();
        if (i.isA("WireframeHandleAdornment")) out.add(Adornments.WIRE_PROPERTY);
        if (i.isA("Workspace")) out.add(CollisionGroups.DATA_PROPERTY);
        if (i.isA("Terrain")) out.add(Terrain.COLORS_PROPERTY);
        for (ClassDesc c = i.cls; c != null; c = c.superclass) {
            for (Object m : c.ownMembers().values()) {
                if (m instanceof ClassDesc.Property p && names.add(p.name) && !skip(p)) out.add(p);
            }
        }
        out.sort(Comparator.comparing(p -> p.name));
        return out;
    }

    static boolean skip(ClassDesc.Property p) {
        if (p.getter == null) return true;
        if (!p.replicatesChanged) return true;
        if ("Function".equals(p.type)) return true;
        return p.name.equals("Name") || p.name.equals("Parent") || p.name.equals("ClassName") || p.name.equals("Source");
    }
}
