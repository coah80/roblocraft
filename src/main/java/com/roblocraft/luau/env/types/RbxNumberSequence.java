package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import java.util.Arrays;
import java.util.List;

public final class RbxNumberSequence {
    private final RbxNumberSequenceKeypoint[] keypoints;

    static final Meta.Type<RbxNumberSequence> TYPE = new Meta.Type<>("NumberSequence", RbxTypes.TAG_NUMBERSEQUENCE, RbxNumberSequence.class);

    public RbxNumberSequence(RbxNumberSequenceKeypoint... keypoints) {
        this.keypoints = keypoints.clone();
    }

    public RbxNumberSequence(float value) {
        this(new RbxNumberSequenceKeypoint(0f, value, 0f), new RbxNumberSequenceKeypoint(1f, value, 0f));
    }

    public List<RbxNumberSequenceKeypoint> keypoints() {
        return List.of(keypoints);
    }

    public float evaluate(float t) {
        if (t <= keypoints[0].time) return keypoints[0].value;
        for (int i = 1; i < keypoints.length; i++) {
            RbxNumberSequenceKeypoint a = keypoints[i - 1], b = keypoints[i];
            if (t <= b.time) {
                float span = b.time - a.time;
                float f = span <= 0f ? 0f : (t - a.time) / span;
                return a.value + (b.value - a.value) * f;
            }
        }
        return keypoints[keypoints.length - 1].value;
    }

    public static RbxNumberSequence from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxNumberSequence check(LuaState L, int idx) {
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
        return o instanceof RbxNumberSequence s && Arrays.equals(s.keypoints, keypoints);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(keypoints);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        for (RbxNumberSequenceKeypoint k : keypoints) sb.append(k);
        return sb.toString();
    }

    static void validate(LuaState L, String type, float[] times) {
        if (times.length < 2) L.luaL_errorPlain("%s: requires at least 2 keypoints", type);
        if (times.length > 20) L.luaL_errorPlain("%s: table is too long.", type);
        for (int i = 1; i < times.length; i++) {
            if (times[i] < times[i - 1]) L.luaL_errorPlain("%s: all keypoints must be ordered by time", type);
        }
        if (times[0] != 0f) L.luaL_errorPlain("%s must start at time=0.0", type);
        if (times[times.length - 1] != 1f) L.luaL_errorPlain("%s must end at time=1.0", type);
    }

    static {
        TYPE.props("Keypoints");
        TYPE.tostring(RbxNumberSequence::toString);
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
                RbxNumberSequenceKeypoint[] ks = new RbxNumberSequenceKeypoint[n];
                float[] times = new float[n];
                for (int i = 1; i <= n; i++) {
                    l.lua_rawgeti(1, i);
                    RbxNumberSequenceKeypoint k = RbxNumberSequenceKeypoint.TYPE.to(l, -1);
                    l.lua_pop(1);
                    if (k == null) l.luaL_errorPlain("NumberSequence.new(): expected 'NumberSequenceKeypoint' at index %d", i);
                    ks[i - 1] = k;
                    times[i - 1] = k.time;
                }
                validate(l, "NumberSequence", times);
                new RbxNumberSequence(ks).push(l);
                return 1;
            }
            if (l.lua_type(1) != Lua.LUA_TNUMBER) l.luaL_errorPlain("NumberSequence.new(): table of NumberSequenceKeypoints expected.");
            float a = (float) l.lua_tonumber(1);
            float b = Meta.optNum(l, 2, a);
            new RbxNumberSequence(new RbxNumberSequenceKeypoint(0f, a, 0f), new RbxNumberSequenceKeypoint(1f, b, 0f)).push(l);
            return 1;
        });
        Meta.global(L, "NumberSequence");
    }
}
