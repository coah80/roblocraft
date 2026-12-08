package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaVector;

public final class RbxPathWaypoint {
    public final LuaVector position;
    public final RbxEnumItem action;
    public final String label;

    static final Meta.Type<RbxPathWaypoint> TYPE = new Meta.Type<>("PathWaypoint", 60, RbxPathWaypoint.class);

    public RbxPathWaypoint(LuaVector position, RbxEnumItem action, String label) {
        this.position = position;
        this.action = action;
        this.label = label;
    }

    public static RbxPathWaypoint walk(LuaVector position, String label) {
        return new RbxPathWaypoint(position, RbxEnumItem.get("PathWaypointAction", "Walk"), label);
    }

    public static RbxPathWaypoint jump(LuaVector position, String label) {
        return new RbxPathWaypoint(position, RbxEnumItem.get("PathWaypointAction", "Jump"), label);
    }

    public static RbxPathWaypoint from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RbxPathWaypoint w && w.position.veceq(position) && w.action == action && w.label.equals(label);
    }

    @Override
    public int hashCode() {
        return Meta.hash(position.x, position.y, position.z) * 31 + action.value + label.hashCode();
    }

    @Override
    public String toString() {
        return "{" + RbxVector3.toString(position) + "}, " + action.name + ", " + label;
    }

    static {
        TYPE.props("Position", "Action", "Label");
        TYPE.tostring(RbxPathWaypoint::toString);
        TYPE.getter((L, w, key) -> {
            switch (key) {
                case "Position" -> RbxVector3.push(L, w.position);
                case "Action" -> w.action.push(L);
                case "Label" -> L.lua_pushstring(w.label);
                default -> {
                    return false;
                }
            }
            return true;
        });
        TYPE.meta("__eq", Meta.eqFn(TYPE));
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            LuaVector position = RbxVector3.opt(l, 1, RbxVector3.ZERO);
            RbxEnumItem action = RbxEnumItem.to(l, 2);
            if (action == null || !action.isA("PathWaypointAction")) action = RbxEnumItem.get("PathWaypointAction", "Walk");
            String label = l.lua_isnoneornil(3) ? "" : l.lua_tolstring(3);
            l.pushvalueRaw(new RbxPathWaypoint(position, action, label == null ? "" : label).toLua());
            return 1;
        });
        Meta.global(L, "PathWaypoint");
    }
}
