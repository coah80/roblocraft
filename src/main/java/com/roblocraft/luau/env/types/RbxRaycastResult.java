package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaVector;

public record RbxRaycastResult(Object instance, LuaVector position, LuaVector normal, String material, double distance) {
    static final Meta.Type<RbxRaycastResult> TYPE = new Meta.Type<>("RaycastResult", 41, RbxRaycastResult.class);
    public Object toLua() { return TYPE.wrap(this); }
    static void open(LuaState l) {
        TYPE.props("Instance", "Position", "Normal", "Material", "Distance").getter((a, r, k) -> {
            switch (k) {
                case "Instance" -> a.pushvalueRaw(r.instance);
                case "Position" -> a.pushvalueRaw(r.position);
                case "Normal" -> a.pushvalueRaw(r.normal);
                case "Material" -> a.pushvalueRaw(RbxEnumItem.get("Material", r.material).toLua());
                case "Distance" -> a.lua_pushnumber(r.distance);
                default -> { return false; }
            }
            return true;
        }).tostring(r -> "RaycastResult{" + (com.roblocraft.luau.vm.Userdata.class.isInstance(r.instance) && ((com.roblocraft.luau.vm.Userdata) r.instance).data != null ? ((com.roblocraft.luau.vm.Userdata) r.instance).data.toString() : "nil") + " @ " + Meta.gsig(r.position.x, 9) + ", " + Meta.gsig(r.position.y, 9) + ", " + Meta.gsig(r.position.z, 9) + "; normal = " + Meta.gsig(r.normal.x, 9) + ", " + Meta.gsig(r.normal.y, 9) + ", " + Meta.gsig(r.normal.z, 9) + "; material = " + r.material + "}");
        TYPE.install(l);
    }
}
