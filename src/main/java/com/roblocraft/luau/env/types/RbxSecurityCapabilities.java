package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;
import java.util.List;

public final class RbxSecurityCapabilities {
    private final List<String> names;

    static final Meta.Type<RbxSecurityCapabilities> TYPE = new Meta.Type<>("SecurityCapabilities", RbxTypes.TAG_SECURITYCAPABILITIES,
        RbxSecurityCapabilities.class);

    public RbxSecurityCapabilities(List<String> names) {
        java.util.ArrayList<String> sorted = new java.util.ArrayList<>();
        RbxEnum all = RbxEnum.get("SecurityCapability");
        if (all != null) for (RbxEnumItem item : all.items()) if (names.contains(item.name)) sorted.add(item.name);
        for (String name : names) if (!sorted.contains(name)) sorted.add(name);
        this.names = List.copyOf(sorted);
    }

    private static List<String> args(LuaState L) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        int n = L.lua_gettop();
        for (int i = 1; i <= n; i++) {
            RbxSecurityCapabilities set = TYPE.to(L, i);
            if (set != null) out.addAll(set.names);
            else out.add(RbxEnumItem.strict(L, i, "SecurityCapability").name);
        }
        return out;
    }

    public static final RbxSecurityCapabilities NONE = new RbxSecurityCapabilities(List.of());

    public List<String> names() {
        return names;
    }

    public static RbxSecurityCapabilities from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public static RbxSecurityCapabilities check(LuaState L, int idx) {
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
        return o instanceof RbxSecurityCapabilities c && c.names.equals(names);
    }

    @Override
    public int hashCode() {
        return names.hashCode();
    }

    @Override
    public String toString() {
        return String.join(" | ", names);
    }

    static {
        TYPE.tostring(RbxSecurityCapabilities::toString);
        TYPE.meta("__eq", Meta.eqFn(TYPE));
        TYPE.method((L, s) -> {
            L.lua_pushboolean(s.names.containsAll(args(L)));
            return 1;
        }, "Contains");
        TYPE.method((L, s) -> {
            java.util.ArrayList<String> out = new java.util.ArrayList<>(s.names);
            for (String name : args(L)) if (!out.contains(name)) out.add(name);
            new RbxSecurityCapabilities(out).push(L);
            return 1;
        }, "Add");
        TYPE.method((L, s) -> {
            java.util.ArrayList<String> out = new java.util.ArrayList<>(s.names);
            out.removeAll(args(L));
            new RbxSecurityCapabilities(out).push(L);
            return 1;
        }, "Remove");
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 2);
        Meta.reg(L, "new", l -> {
            new RbxSecurityCapabilities(args(l)).push(l);
            return 1;
        });
        Meta.reg(L, "fromCurrent", l -> {
            java.util.ArrayList<String> out = new java.util.ArrayList<>();
            for (RbxEnumItem item : RbxEnum.get("SecurityCapability").items()) out.add(item.name);
            new RbxSecurityCapabilities(out).push(l);
            return 1;
        });
        Meta.global(L, "SecurityCapabilities");
    }
}
