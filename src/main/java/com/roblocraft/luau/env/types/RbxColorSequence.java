package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import java.util.Arrays;
import java.util.List;

public final class RbxColorSequence {
    private final RbxColorSequenceKeypoint[] keypoints;

    static final Meta.Type<RbxColorSequence> TYPE = new Meta.Type<>("ColorSequence", RbxTypes.TAG_COLORSEQUENCE, RbxColorSequence.class);

    public RbxColorSequence(RbxColorSequenceKeypoint... keypoints) {
        this.keypoints = keypoints.clone();
    }

    public RbxColorSequence(RbxColor3 color) {
        this(new RbxColorSequenceKeypoint(0f, color), new RbxColorSequenceKeypoint(1f, color));
    }

    public List<RbxColorSequenceKeypoint> keypoints() {
        return List.of(keypoints);
    }

    public RbxColor3 evaluate(float t) {
        if (t <= keypoints[0].time) return keypoints[0].value;
        for (int i = 1; i < keypoints.length; i++) {
            RbxColorSequenceKeypoint a = keypoints[i - 1], b = keypoints[i];
            if (t <= b.time) {
                float span = b.time - a.time;
                float f = span <= 0f ? 0f : (t - a.time) / span;
                return a.value.lerp(b.value, f);
            }
        }
        return keypoints[keypoints.length - 1].value;
    }

    public static RbxColorSequence from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxColorSequence check(LuaState L, int idx) {
        return TYPE.check(L, idx);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    public void push(LuaState L) {
        TYPE.push(L, this);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxColorSequence s && Arrays.equals(s.keypoints, keypoints);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(keypoints);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        for (RbxColorSequenceKeypoint k : keypoints) sb.append(k);
        return sb.toString();
    }

    static {
        TYPE.props("Keypoints");
        TYPE.tostring(RbxColorSequence::toString);
        TYPE.getter((L, s, key) -> {
            if (!key.equals("Keypoints")) return false;
            L.lua_createtable(s.keypoints.length, 0);
            for (int i = 0; i < s.keypoints.length; i++) {
                s.keypoints[i].push(L);
                L.lua_rawseti(-2, i + 1);
            }
            return true;
        });
        TYPE.meta("__eq", Meta.eqFn(TYPE));
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            if (l.lua_type(1) == Lua.LUA_TTABLE) {
                int n = l.lua_objlen(1);
                RbxColorSequenceKeypoint[] ks = new RbxColorSequenceKeypoint[n];
                float[] times = new float[n];
                for (int i = 1; i <= n; i++) {
                    l.lua_rawgeti(1, i);
                    RbxColorSequenceKeypoint k = RbxColorSequenceKeypoint.TYPE.to(l, -1);
                    l.lua_pop(1);
                    if (k == null) l.luaL_errorPlain("ColorSequence.new(): expected 'ColorSequenceKeypoint' at index %d.", i);
                    ks[i - 1] = k;
                    times[i - 1] = k.time;
                }
                RbxNumberSequence.validate(l, "ColorSequence", times);
                new RbxColorSequence(ks).push(l);
                return 1;
            }
            RbxColor3 a = RbxColor3.to(l, 1);
            if (a == null) l.luaL_errorPlain("ColorSequence.new(): table expected.");
            RbxColor3 b = RbxColor3.to(l, 2);
            if (b == null) b = a;
            new RbxColorSequence(new RbxColorSequenceKeypoint(0f, a), new RbxColorSequenceKeypoint(1f, b)).push(l);
            return 1;
        });
        Meta.global(L, "ColorSequence");
    }
}
