package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;

public final class RbxTweenInfo {
    public final float time;
    public final RbxEnumItem easingStyle;
    public final RbxEnumItem easingDirection;
    public final int repeatCount;
    public final boolean reverses;
    public final float delayTime;

    static final Meta.Type<RbxTweenInfo> TYPE = new Meta.Type<>("TweenInfo", RbxTypes.TAG_TWEENINFO, RbxTweenInfo.class);

    public RbxTweenInfo(float time, RbxEnumItem easingStyle, RbxEnumItem easingDirection, int repeatCount, boolean reverses, float delayTime) {
        this.time = time;
        this.easingStyle = easingStyle;
        this.easingDirection = easingDirection;
        this.repeatCount = repeatCount;
        this.reverses = reverses;
        this.delayTime = delayTime;
    }

    public static RbxTweenInfo defaults() {
        return new RbxTweenInfo(1f, RbxEnumItem.get("EasingStyle", "Quad"), RbxEnumItem.get("EasingDirection", "Out"), 0, false, 0f);
    }

    public static RbxTweenInfo from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxTweenInfo check(LuaState L, int idx) {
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
        return o instanceof RbxTweenInfo t && t.time == time && t.easingStyle == easingStyle && t.easingDirection == easingDirection
            && t.repeatCount == repeatCount && t.reverses == reverses && t.delayTime == delayTime;
    }

    @Override
    public int hashCode() {
        return Meta.hash(time, delayTime) * 31 + repeatCount;
    }

    @Override
    public String toString() {
        return "Time:" + Meta.f(time) + " DelayTime:" + Meta.f(delayTime) + " RepeatCount:" + repeatCount + " Reverses:"
            + (reverses ? "True" : "False") + " EasingDirection:" + easingDirection.name + " EasingStyle:" + easingStyle.name;
    }

    static {
        TYPE.props("Time", "EasingStyle", "EasingDirection", "RepeatCount", "Reverses", "DelayTime");
        TYPE.tostring(RbxTweenInfo::toString);
        TYPE.getter((L, t, key) -> {
            switch (key) {
                case "Time" -> L.lua_pushnumber(t.time);
                case "EasingStyle" -> t.easingStyle.push(L);
                case "EasingDirection" -> t.easingDirection.push(L);
                case "RepeatCount" -> L.lua_pushnumber(t.repeatCount);
                case "Reverses" -> L.lua_pushboolean(t.reverses);
                case "DelayTime" -> L.lua_pushnumber(t.delayTime);
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.meta("__eq", Meta.eqFn(TYPE));
    }

    private static RbxEnumItem enumOrNumber(LuaState l, int idx, String enumName) {
        RbxEnumItem item = RbxEnumItem.to(l, idx);
        if (item != null) return item.isA(enumName) ? item : null;
        return l.lua_type(idx) == com.roblocraft.luau.vm.Lua.LUA_TNUMBER ? RbxEnumItem.byValue(enumName, (int) l.lua_tonumber(idx)) : null;
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            int n = l.lua_gettop();
            int number = com.roblocraft.luau.vm.Lua.LUA_TNUMBER;
            if (n >= 1 && l.lua_type(1) != number) l.luaL_errorPlain("TweenInfo.new first argument expects a number for time.");
            float time = n >= 1 ? (float) l.lua_tonumber(1) : 1f;
            RbxEnumItem style = RbxEnumItem.get("EasingStyle", "Quad");
            if (n >= 2 && (style = enumOrNumber(l, 2, "EasingStyle")) == null) l.luaL_errorPlain("TweenInfo.new second argument expects Enum.EasingStyle input");
            RbxEnumItem dir = RbxEnumItem.get("EasingDirection", "Out");
            if (n >= 3 && (dir = enumOrNumber(l, 3, "EasingDirection")) == null) l.luaL_errorPlain("TweenInfo.new third argument expects Enum.EasingDirection input");
            if (n >= 4 && l.lua_type(4) != number) l.luaL_errorPlain("TweenInfo.new fourth arg should be a number for RepeatCount.");
            int repeat = n >= 4 ? (int) l.lua_tonumber(4) : 0;
            if (n >= 5 && l.lua_type(5) != com.roblocraft.luau.vm.Lua.LUA_TBOOLEAN) l.luaL_errorPlain("TweenInfo.new fifth arg should be a boolean for Reverses.");
            boolean reverses = n >= 5 && l.lua_toboolean(5);
            if (n >= 6 && l.lua_type(6) != number) l.luaL_errorPlain("TweenInfo.new sixth arg should be a number for DelayTime.");
            float delay = n >= 6 ? (float) l.lua_tonumber(6) : 0f;
            new RbxTweenInfo(time, style, dir, repeat, reverses, delay).push(l);
            return 1;
        });
        Meta.global(L, "TweenInfo");
    }
}
