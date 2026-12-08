package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxBrickColor;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxColor3;
import com.roblocraft.luau.env.types.RbxColorSequence;
import com.roblocraft.luau.env.types.RbxColorSequenceKeypoint;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.env.types.RbxNumberRange;
import com.roblocraft.luau.env.types.RbxRect;
import com.roblocraft.luau.env.types.RbxNumberSequence;
import com.roblocraft.luau.env.types.RbxNumberSequenceKeypoint;
import com.roblocraft.luau.env.types.RbxPhysicalProperties;
import com.roblocraft.luau.env.types.RbxUDim;
import com.roblocraft.luau.env.types.RbxUDim2;
import com.roblocraft.luau.env.types.RbxVector2;
import com.roblocraft.luau.vm.Closure;
import com.roblocraft.luau.vm.LObject;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.luau.vm.Userdata;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.IdentityHashMap;

public final class Wire {
    public static final int MAX_DEPTH = 32;
    public static final int MAX_ENTRIES = 4096;
    static final int NIL = 0, BOOL = 1, NUM = 2, STR = 3, V3 = 4, V2 = 5, CF = 6, COL = 7, BRICK = 8, UDIM = 9, UDIM2 = 10, ENUM = 11, RANGE = 12,
        NSEQ = 13, CSEQ = 14, PHYS = 15, INST = 16, ARR = 17, MAP = 18, RECT = 19, FONT = 20, CONTENT = 21, FLAGS = 22, SCCAP = 23, HANDLE = 24;

    private Wire() {}

    public static final class Buf {
        final ByteArrayOutputStream raw = new ByteArrayOutputStream();
        final DataOutputStream out = new DataOutputStream(raw);
        public int limit = 262144;

        void room(int extra) {
            if (extra < 0 || raw.size() > limit - extra) throw new IllegalArgumentException("value too large");
        }

        public void u8(int v) {
            room(1);
            try {
                out.writeByte(v);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        public void i32(int v) {
            room(4);
            try {
                out.writeInt(v);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        public void f32(float v) {
            room(4);
            try {
                out.writeFloat(v);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        public void f64(double v) {
            room(8);
            try {
                out.writeDouble(v);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        public void varint(int v) {
            int n = v;
            while ((n & ~0x7f) != 0) {
                u8((n & 0x7f) | 0x80);
                n >>>= 7;
            }
            u8(n);
        }

        public void str(String s) {
            byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
            room(b.length + 5);
            varint(b.length);
            try {
                out.write(b);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        public byte[] bytes() {
            try {
                out.flush();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            return raw.toByteArray();
        }

        public int size() {
            return raw.size();
        }
    }

    public static final class In {
        final byte[] b;
        int p;

        public In(byte[] b) {
            this.b = b;
        }

        public int left() {
            return b.length - p;
        }

        public int u8() {
            if (p >= b.length) throw new IllegalArgumentException("short luau packet");
            return b[p++] & 0xff;
        }

        public int i32() {
            return (u8() << 24) | (u8() << 16) | (u8() << 8) | u8();
        }

        public float f32() {
            return Float.intBitsToFloat(i32());
        }

        public double f64() {
            return Double.longBitsToDouble(((long) i32() << 32) | (i32() & 0xffffffffL));
        }

        public int varint() {
            int n = 0, s = 0;
            while (true) {
                int c = u8();
                n |= (c & 0x7f) << s;
                if ((c & 0x80) == 0) return n;
                s += 7;
                if (s > 28) throw new IllegalArgumentException("bad varint");
            }
        }

        public String str() {
            int n = varint();
            if (n < 0 || p + n > b.length) throw new IllegalArgumentException("bad string");
            String s = new String(b, p, n, StandardCharsets.ISO_8859_1);
            p += n;
            return s;
        }
    }

    public static void write(Buf b, RbxEnv env, Object v) {
        write(b, env, v, new IdentityHashMap<>(), 0);
    }

    static Object unwrap(Object v) {
        if (v instanceof Userdata u) return u.data;
        return v;
    }

    static void write(Buf b, RbxEnv env, Object v, IdentityHashMap<Object, Boolean> seen, int depth) {
        v = unwrap(v);
        if (com.roblocraft.luau.env.types.RbxTypes.flagsFrom(v) != null) {
            b.u8(FLAGS); b.u8(com.roblocraft.luau.env.types.RbxTypes.flagFaces(v) ? 1 : 0); b.u8(com.roblocraft.luau.env.types.RbxTypes.flagBits(v)); return;
        }
        if (v == null || v instanceof Closure || v instanceof LuaState) {
            b.u8(NIL);
            return;
        }
        if (v instanceof Boolean bo) {
            b.u8(BOOL);
            b.u8(bo ? 1 : 0);
            return;
        }
        if (v instanceof Double d) {
            b.u8(NUM);
            b.f64(d);
            return;
        }
        if (v instanceof String s) {
            b.u8(STR);
            b.str(s);
            return;
        }
        if(v instanceof com.roblocraft.luau.env.types.RbxContent content){
            if(depth>=MAX_DEPTH)throw new IllegalArgumentException("Content nesting exceeds limit");
            b.u8(CONTENT);b.str(content.sourceType.name);b.str(content.uri==null?"":content.uri);write(b,env,content.object,seen,depth+1);return;
        }
        if (v instanceof LuaVector vec) {
            b.u8(V3);
            b.f32(vec.x);
            b.f32(vec.y);
            b.f32(vec.z);
            return;
        }
        if (v instanceof RbxVector2 vec) {
            b.u8(V2);
            b.f32(vec.x);
            b.f32(vec.y);
            return;
        }
        if (v instanceof RbxCFrame c) {
            b.u8(CF);
            b.f32(c.x);
            b.f32(c.y);
            b.f32(c.z);
            b.f32(c.r00);
            b.f32(c.r01);
            b.f32(c.r02);
            b.f32(c.r10);
            b.f32(c.r11);
            b.f32(c.r12);
            b.f32(c.r20);
            b.f32(c.r21);
            b.f32(c.r22);
            return;
        }
        if (v instanceof RbxColor3 c) {
            b.u8(COL);
            b.f32(c.r);
            b.f32(c.g);
            b.f32(c.b);
            return;
        }
        if (v instanceof RbxBrickColor c) {
            b.u8(BRICK);
            b.i32(c.number);
            return;
        }
        if (v instanceof RbxUDim u) {
            b.u8(UDIM);
            b.f32(u.scale);
            b.i32(u.offset);
            return;
        }
        if (v instanceof RbxUDim2 u) {
            b.u8(UDIM2);
            b.f32(u.x.scale);
            b.i32(u.x.offset);
            b.f32(u.y.scale);
            b.i32(u.y.offset);
            return;
        }
        if (v instanceof RbxEnumItem e) {
            b.u8(ENUM);
            b.str(e.enumName);
            b.str(e.name);
            return;
        }
        if (v instanceof RbxRect r) {
            b.u8(RECT);
            b.f32(r.min.x);
            b.f32(r.min.y);
            b.f32(r.max.x);
            b.f32(r.max.y);
            return;
        }
        if (v instanceof com.roblocraft.luau.env.types.RbxFont f) {
            b.u8(FONT);
            b.str(f.family);
            b.varint(f.weight == null ? 400 : f.weight.value);
            b.varint(f.style == null ? 0 : f.style.value);
            return;
        }
        if (v instanceof RbxNumberRange r) {
            b.u8(RANGE);
            b.f32(r.min);
            b.f32(r.max);
            return;
        }
        if (v instanceof RbxNumberSequence s) {
            var keys = s.keypoints();
            b.u8(NSEQ);
            b.varint(keys.size());
            for (var k : keys) {
                b.f32(k.time);
                b.f32(k.value);
                b.f32(k.envelope);
            }
            return;
        }
        if (v instanceof RbxColorSequence s) {
            var keys = s.keypoints();
            b.u8(CSEQ);
            b.varint(keys.size());
            for (var k : keys) {
                b.f32(k.time);
                b.f32(k.value.r);
                b.f32(k.value.g);
                b.f32(k.value.b);
            }
            return;
        }
        if (v instanceof RbxPhysicalProperties p) {
            b.u8(PHYS);
            b.f32(p.density);
            b.f32(p.friction);
            b.f32(p.elasticity);
            b.f32(p.frictionWeight);
            b.f32(p.elasticityWeight);
            b.f32(p.acousticAbsorption);
            return;
        }
        if (v instanceof com.roblocraft.luau.env.types.RbxSecurityCapabilities c) {
            b.u8(SCCAP);
            b.varint(c.names().size());
            for (String name : c.names()) b.str(name);
            return;
        }
        if (v instanceof com.roblocraft.luau.env.types.RbxInstanceHandle h) {
            Instance target = h.instance();
            boolean sent = target != null && Snap.replicates(target);
            if (sent && target.netId == 0 && !env.client) Snap.assign(env, target);
            b.u8(HANDLE);
            b.varint(target == null ? h.net : sent ? target.netId : 0);
            b.str(target == null ? h.name : target.name());
            return;
        }
        if (v instanceof Instance i) {
            if (i.netId == 0) {
                b.u8(NIL);
                return;
            }
            b.u8(INST);
            b.varint(i.netId);
            return;
        }
        if (v instanceof LuaTable t) {
            if (depth >= MAX_DEPTH) throw env.error("tables cannot be cyclic");
            if (seen.put(t, Boolean.TRUE) != null) throw env.error("tables cannot be cyclic");
            int n = 0;
            while (n < MAX_ENTRIES && t.getnum(n + 1) != null) n++;
            if (n > 0) {
                b.u8(ARR);
                b.varint(n);
                for (int i = 1; i <= n; i++) write(b, env, t.getnum(i), seen, depth + 1);
            } else {
                Object[] kv = new Object[2];
                int count = 0;
                for (int it = 0; (it = t.rawiter(it, kv)) >= 0; ) count++;
                if (count > MAX_ENTRIES) throw env.error("tables cannot be cyclic");
                b.u8(MAP);
                b.varint(count);
                int written = 0;
                for (int it = 0; (it = t.rawiter(it, kv)) >= 0; ) {
                    Object key = unwrap(kv[0]);
                    String name;
                    if (key instanceof String s) name = s;
                    else if (key instanceof Boolean bo) name = bo ? "true" : "false";
                    else if (key instanceof Double d) name = LObject.num2str(d);
                    else name = String.valueOf(key);
                    b.str(name);
                    Object val = unwrap(kv[1]);
                    if (val instanceof Closure || val instanceof LuaState) write(b, env, null, seen, depth + 1);
                    else write(b, env, kv[1], seen, depth + 1);
                    written++;
                    if (written > MAX_ENTRIES) break;
                }
            }
            seen.remove(t);
            return;
        }
        b.u8(NIL);
    }

    public static Object read(In in, RbxEnv env) {
        return read(in, env, 0);
    }

    static Object read(In in, RbxEnv env, int depth) {
        int k = in.u8();
        return switch (k) {
            case NIL -> null;
            case FLAGS -> in.u8() != 0 ? com.roblocraft.luau.env.types.RbxTypes.facesValue(in.u8()) : com.roblocraft.luau.env.types.RbxTypes.axesValue(in.u8());
            case BOOL -> in.u8() != 0;
            case NUM -> in.f64();
            case STR -> in.str();
            case V3 -> new LuaVector(in.f32(), in.f32(), in.f32());
            case V2 -> new RbxVector2(in.f32(), in.f32());
            case CF -> new RbxCFrame(in.f32(), in.f32(), in.f32(), in.f32(), in.f32(), in.f32(), in.f32(), in.f32(), in.f32(), in.f32(), in.f32(), in.f32());
            case COL -> new RbxColor3(in.f32(), in.f32(), in.f32());
            case BRICK -> brick(in.i32());
            case UDIM -> new RbxUDim(in.f32(), in.i32());
            case UDIM2 -> new RbxUDim2(in.f32(), in.i32(), in.f32(), in.i32());
            case ENUM -> enumItem(in.str(), in.str());
            case RANGE -> new RbxNumberRange(in.f32(), in.f32());
            case RECT -> new RbxRect(in.f32(), in.f32(), in.f32(), in.f32());
            case FONT -> new com.roblocraft.luau.env.types.RbxFont(in.str(), in.varint(), in.varint());
            case CONTENT -> content(in,env,depth);
            case NSEQ -> numberSeq(in);
            case CSEQ -> colorSeq(in);
            case PHYS -> new RbxPhysicalProperties(in.f32(), in.f32(), in.f32(), in.f32(), in.f32(), in.f32());
            case SCCAP -> secCaps(in);
            case HANDLE -> com.roblocraft.luau.env.types.RbxInstanceHandle.remote(env, in.varint(), in.str());
            case INST -> ref(in, env);
            case ARR -> array(in, env, depth);
            case MAP -> map(in, env, depth);
            default -> throw new IllegalArgumentException("bad luau value");
        };
    }

    static RbxBrickColor brick(int number) {
        RbxBrickColor c = RbxBrickColor.byNumber(number);
        return c == null ? RbxBrickColor.byNumber(RbxBrickColor.DEFAULT_NUMBER) : c;
    }
    static com.roblocraft.luau.env.types.RbxContent content(In in,RbxEnv env,int depth){
        RbxEnumItem type=RbxEnumItem.get("ContentSourceType",in.str());String uri=in.str();Object object=read(in,env,depth+1);
        if(type==null)throw new IllegalArgumentException("Invalid Content source type");
        return new com.roblocraft.luau.env.types.RbxContent(type,uri.isEmpty()?null:uri,object instanceof Instance i?i.userdata(env):object);
    }

    static RbxEnumItem enumItem(String type, String name) {
        RbxEnumItem i = RbxEnumItem.get(type, name);
        return i == null ? RbxEnumItem.get(type, "Unknown") : i;
    }

    static RbxNumberSequence numberSeq(In in) {
        int n = in.varint();
        if (n < 0 || n > MAX_ENTRIES) throw new IllegalArgumentException("bad sequence");
        RbxNumberSequenceKeypoint[] keys = new RbxNumberSequenceKeypoint[Math.max(1, n)];
        for (int i = 0; i < n; i++) keys[i] = new RbxNumberSequenceKeypoint(in.f32(), in.f32(), in.f32());
        if (n == 0) keys[0] = new RbxNumberSequenceKeypoint(0f, 0f, 0f);
        return new RbxNumberSequence(keys);
    }

    static RbxColorSequence colorSeq(In in) {
        int n = in.varint();
        if (n < 0 || n > MAX_ENTRIES) throw new IllegalArgumentException("bad sequence");
        RbxColorSequenceKeypoint[] keys = new RbxColorSequenceKeypoint[Math.max(1, n)];
        for (int i = 0; i < n; i++) keys[i] = new RbxColorSequenceKeypoint(in.f32(), new RbxColor3(in.f32(), in.f32(), in.f32()));
        if (n == 0) keys[0] = new RbxColorSequenceKeypoint(0f, new RbxColor3(0f, 0f, 0f));
        return new RbxColorSequence(keys);
    }

    static com.roblocraft.luau.env.types.RbxSecurityCapabilities secCaps(In in) {
        int n = in.varint();
        if (n < 0 || n > MAX_ENTRIES) throw new IllegalArgumentException("bad capabilities");
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) names.add(in.str());
        return new com.roblocraft.luau.env.types.RbxSecurityCapabilities(names);
    }

    static Object ref(In in, RbxEnv env) {
        int id = in.varint();
        if (id == 0) return null;
        Instance found = env.byNet.get(id);
        if (found != null) return found;
        return env.deferRefs ? new Snap.Ref(id) : null;
    }

    static LuaTable array(In in, RbxEnv env, int depth) {
        if (depth >= MAX_DEPTH) throw new IllegalArgumentException("deep table");
        int n = in.varint();
        if (n < 0 || n > MAX_ENTRIES) throw new IllegalArgumentException("big table");
        LuaTable t = new LuaTable(env.L, n, 0);
        env.pins.add(t);
        try {
            for (int i = 1; i <= n; i++) link(env, t, i, null, read(in, env, depth + 1));
            return t;
        } catch (RuntimeException ex) {
            env.pins.remove(t);
            throw ex;
        }
    }

    static LuaTable map(In in, RbxEnv env, int depth) {
        if (depth >= MAX_DEPTH) throw new IllegalArgumentException("deep table");
        int n = in.varint();
        if (n < 0 || n > MAX_ENTRIES) throw new IllegalArgumentException("big table");
        LuaTable t = new LuaTable(env.L, 0, n);
        env.pins.add(t);
        try {
            for (int i = 0; i < n; i++) link(env, t, 0, in.str(), read(in, env, depth + 1));
            return t;
        } catch (RuntimeException ex) {
            env.pins.remove(t);
            throw ex;
        }
    }

    static void link(RbxEnv env, LuaTable t, int index, String key, Object raw) {
        Object converted = lua(raw);
        boolean extra = converted != null && converted != raw;
        if (extra) env.pins.add(converted);
        try {
            if (key == null) t.setnum(env.L, index, converted);
            else t.set(env.L, key, converted);
        } finally {
            if (raw instanceof LuaTable) env.pins.remove(raw);
            if (extra) env.pins.remove(converted);
        }
    }

    public static Object lua(Object v) {
        if (v instanceof RbxCFrame c) return c.toLua();
        if (v instanceof RbxColor3 c) return c.toLua();
        if (v instanceof RbxBrickColor c) return c.toLua();
        if (v instanceof RbxVector2 c) return c.toLua();
        if (v instanceof RbxUDim c) return c.toLua();
        if (v instanceof RbxUDim2 c) return c.toLua();
        if (v instanceof RbxEnumItem c) return c.toLua();
        if (v instanceof RbxNumberRange c) return c.toLua();
        if (v instanceof RbxRect c) return c.toLua();
        if (v instanceof com.roblocraft.luau.env.types.RbxFont c) return c.toLua();
        if (v instanceof RbxNumberSequence c) return c.toLua();
        if (v instanceof RbxColorSequence c) return c.toLua();
        if (v instanceof com.roblocraft.luau.env.types.RbxContent c) return c.toLua();
        if (v instanceof RbxPhysicalProperties c) return c.toLua();
        if (v instanceof com.roblocraft.luau.env.types.RbxSecurityCapabilities c) return c.toLua();
        if (v instanceof com.roblocraft.luau.env.types.RbxInstanceHandle c) return c.toLua();
        if (v instanceof Instance i) return i.userdata(i.env);
        return v;
    }

    public static Object[] readArgs(In in, RbxEnv env) {
        int n = in.varint();
        if (n < 0 || n > 64) throw new IllegalArgumentException("bad args");
        Object[] args = new Object[n];
        try {
            for (int i = 0; i < n; i++) args[i] = read(in, env);
            return args;
        } catch (RuntimeException ex) {
            unpin(env, args);
            throw ex;
        }
    }

    public static void unpin(RbxEnv env, Object[] args) {
        if (args == null) return;
        for (Object a : args) if (a instanceof LuaTable) env.pins.remove(a);
    }

    public static void writeArgs(Buf b, RbxEnv env, Object[] args) {
        b.varint(args.length);
        for (Object a : args) write(b, env, a);
    }
}
