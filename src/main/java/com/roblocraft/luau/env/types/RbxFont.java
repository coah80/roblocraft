package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.LuaGC;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.Userdata;
import java.util.function.Consumer;

public final class RbxFont implements LuaGC.Traceable {
    public final String family;
    public final RbxEnumItem weight;
    public final RbxEnumItem style;
    static final Meta.Type<RbxFont> TYPE = new Meta.Type<>("Font", RbxTypes.TAG_FONT, RbxFont.class);

    public RbxFont(String family, int weight, int style) {
        this.family = family;
        RbxEnumItem w = RbxEnumItem.byValue("FontWeight", weight);
        RbxEnumItem s = RbxEnumItem.byValue("FontStyle", style);
        this.weight = w == null ? RbxEnumItem.get("FontWeight", "Regular") : w;
        this.style = s == null ? RbxEnumItem.get("FontStyle", "Normal") : s;
    }

    public Object toLua() {
        Userdata value = TYPE.wrap(this);
        value.len = 256 + family.length() * 2;
        return value;
    }

    public static RbxFont from(Object value) {
        return TYPE.from(value);
    }

    public void luaTrace(Consumer<Object> marker) {
        marker.accept(family);
    }

    public boolean equals(Object value) {
        return value instanceof RbxFont f && family.equals(f.family) && weight == f.weight && style == f.style;
    }

    public int hashCode() {
        return family.hashCode() * 31 + weight.value * 3 + style.value;
    }

    static void install(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0,4);
        Meta.reg(L,"new",l->{
            String family=l.luaL_checkstring(1);
            int weight=l.lua_isnone(2)?400:RbxEnumItem.strict(l,2,"FontWeight").value;
            int style=l.lua_isnone(3)?0:RbxEnumItem.strict(l,3,"FontStyle").value;
            l.pushvalueRaw(new RbxFont(family,weight,style).toLua());
            return 1;
        });
        Meta.reg(L,"fromName",l->{
            String name=l.luaL_checkstring(1);
            l.pushvalueRaw(new RbxFont("rbxasset://fonts/families/"+name+".json",weightOf(l,2,400),styleOf(l,3,0)).toLua());
            return 1;
        });
        Meta.reg(L,"fromEnum",l->{
            RbxEnumItem item=RbxEnumItem.strict(l,1,"Font");
            if(item.name.equals("Unknown"))l.luaL_errorPlain("Enum.Font.Unknown can't be passed to Font.fromEnum");
            l.pushvalueRaw(com.roblocraft.luau.env.GuiFonts.enumFont(item.name).toLua());
            return 1;
        });
        Meta.reg(L,"fromId",l->{
            long id=(long)l.luaL_checknumber(1);
            if(id<=0)l.luaL_errorPlain("ID passed to Font.fromId must be greater than zero.");
            l.pushvalueRaw(new RbxFont("rbxassetid://"+id,weightOf(l,2,400),styleOf(l,3,0)).toLua());
            return 1;
        });
        Meta.global(L,"Font");
    }

    static int weightFor(String enumName){
        return com.roblocraft.luau.env.GuiFonts.weightOf(enumName);
    }

    static int styleFor(String enumName){
        return com.roblocraft.luau.env.GuiFonts.styleOf(enumName);
    }

    static int weightOf(LuaState l,int idx,int def){
        if(l.lua_isnoneornil(idx))return def;
        RbxEnumItem item=RbxEnumItem.from(l.luaA_toobject(idx));
        if(item!=null&&"FontWeight".equals(item.enumName))return item.value;
        Object o=l.luaA_toobject(idx);
        if(o instanceof String s){
            RbxEnumItem named=RbxEnumItem.get("FontWeight",s);
            if(named!=null)return named.value;
        }
        return (int)l.luaL_checknumber(idx);
    }

    static int styleOf(LuaState l,int idx,int def){
        if(l.lua_isnoneornil(idx))return def;
        RbxEnumItem item=RbxEnumItem.from(l.luaA_toobject(idx));
        if(item!=null&&"FontStyle".equals(item.enumName))return item.value;
        Object o=l.luaA_toobject(idx);
        if(o instanceof String s){
            RbxEnumItem named=RbxEnumItem.get("FontStyle",s);
            if(named!=null)return named.value;
        }
        return (int)l.luaL_checknumber(idx);
    }

    static {
        TYPE.props("Family", "Weight", "Style", "Bold");
        TYPE.tostring(f -> "Font { Family = " + f.family + ", Weight = " + f.weight.name + ", Style = " + f.style.name + " }");
        TYPE.getter((L, f, key) -> {
            switch (key) {
                case "Family" -> L.lua_pushstring(f.family);
                case "Weight" -> L.pushvalueRaw(f.weight.toLua());
                case "Style" -> L.pushvalueRaw(f.style.toLua());
                case "Bold" -> L.lua_pushboolean(f.weight.value >= 700);
                default -> { return false; }
            }
            return true;
        });
        TYPE.setter((L, f, key) -> {
            Userdata u = (Userdata) L.index2addr(1);
            switch (key) {
                case "Family" -> {
                    String family = L.lua_tolstring(3);
                    if (family == null) L.luaL_error("invalid argument #3 (string expected, got %s)", L.luaL_typename(3));
                    u.data = new RbxFont(family, f.weight.value, f.style.value);
                }
                case "Weight" -> u.data = new RbxFont(f.family, RbxEnumItem.strict(L, 3, "FontWeight").value, f.style.value);
                case "Style" -> u.data = new RbxFont(f.family, f.weight.value, RbxEnumItem.strict(L, 3, "FontStyle").value);
                case "Bold" -> u.data = new RbxFont(f.family, L.lua_toboolean(3) ? 700 : 400, f.style.value);
                default -> { return false; }
            }
            return true;
        });
        TYPE.meta("__eq", Meta.eqFn(TYPE));
    }
}
