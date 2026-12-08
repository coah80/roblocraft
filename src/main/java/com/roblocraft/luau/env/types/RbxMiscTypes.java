package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaGC;
import com.roblocraft.luau.vm.LuaState;
import java.util.function.Consumer;

final class RbxMiscTypes {
    private RbxMiscTypes() {}

    static final class ValueCurveKey implements LuaGC.Traceable {
        final float time;
        final Object value;
        final RbxEnumItem interpolation;

        ValueCurveKey(float time, Object value, RbxEnumItem interpolation) {
            this.time = time;
            this.value = value;
            this.interpolation = interpolation;
        }

        public void luaTrace(Consumer<Object> marker) {
            if (value != null) marker.accept(value);
        }
    }

    record DockInfo(String state, boolean enabled, boolean override, int x, int y, int minWidth, int minHeight) {}

    static final Meta.Type<ValueCurveKey> VALUE_KEY = new Meta.Type<>("ValueCurveKey", 61, ValueCurveKey.class);
    static final Meta.Type<DockInfo> DOCK = new Meta.Type<>("DockWidgetPluginGuiInfo", 62, DockInfo.class);

    static void open(LuaState L) {
        VALUE_KEY.props("Time", "Value", "Interpolation").tostring(k -> "").getter((l, k, key) -> {
            switch (key) {
                case "Time" -> l.lua_pushnumber(k.time);
                case "Value" -> l.pushvalueRaw(k.value);
                case "Interpolation" -> k.interpolation.push(l);
                default -> {
                    return false;
                }
            }
            return true;
        });
        VALUE_KEY.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            int n = l.lua_gettop();
            if (n < 2 || n > 3) l.luaL_errorPlain("ValueCurveKey.new expects 2 or 3 input arguments");
            RbxEnumItem mode = RbxEnumItem.to(l, 3);
            if (mode == null || !mode.isA("KeyInterpolationMode")) mode = RbxEnumItem.get("KeyInterpolationMode", "Linear");
            l.pushvalueRaw(VALUE_KEY.wrap(new ValueCurveKey((float) l.lua_tonumber(1), l.luaA_toobject(2), mode)));
            return 1;
        });
        Meta.global(L, "ValueCurveKey");

        DOCK.tostring(d -> "InitialDockState:" + d.state + " InitialEnabled:" + (d.enabled ? 1 : 0) + " InitialEnabledShouldOverrideRestore:" + (d.override ? 1 : 0)
            + " FloatingXSize:" + d.x + " FloatingYSize:" + d.y + " MinWidth:" + d.minWidth + " MinHeight:" + d.minHeight);
        DOCK.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            RbxEnumItem state = RbxEnumItem.to(l, 1);
            String name = state != null && state.isA("InitialDockState") ? state.name : "Right";
            l.pushvalueRaw(DOCK.wrap(new DockInfo(name, l.lua_toboolean(2), l.lua_toboolean(3), (int) l.lua_tonumber(4), (int) l.lua_tonumber(5), (int) l.lua_tonumber(6), (int) l.lua_tonumber(7))));
            return 1;
        });
        Meta.global(L, "DockWidgetPluginGuiInfo");
    }
}
