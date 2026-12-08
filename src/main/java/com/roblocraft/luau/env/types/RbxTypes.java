package com.roblocraft.luau.env.types;

import com.roblocraft.luau.vm.Closure;
import com.roblocraft.luau.vm.LightUserdata;
import com.roblocraft.luau.vm.LuaBuffer;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.luau.vm.Userdata;
import java.util.function.Predicate;

public final class RbxTypes {
    private RbxTypes() {}

    public static final int TAG_VECTOR2 = 20;
    public static final int TAG_CFRAME = 21;
    public static final int TAG_COLOR3 = 22;
    public static final int TAG_BRICKCOLOR = 23;
    public static final int TAG_UDIM = 24;
    public static final int TAG_UDIM2 = 25;
    public static final int TAG_RAY = 26;
    public static final int TAG_RANDOM = 27;
    public static final int TAG_NUMBERRANGE = 28;
    public static final int TAG_NUMBERSEQUENCE = 29;
    public static final int TAG_NUMBERSEQUENCEKEYPOINT = 30;
    public static final int TAG_COLORSEQUENCE = 31;
    public static final int TAG_COLORSEQUENCEKEYPOINT = 32;
    public static final int TAG_TWEENINFO = 33;
    public static final int TAG_RAYCASTPARAMS = 34;
    public static final int TAG_OVERLAPPARAMS = 35;
    public static final int TAG_PHYSICALPROPERTIES = 36;
    public static final int TAG_ENUMS = 37;
    public static final int TAG_ENUM = 38;
    public static final int TAG_ENUMITEM = 39;
    public static final int TAG_RECT = 40;
    public static final int TAG_FONT = 41;
    public static final int TAG_CONTENT = 42;
    public static final int TAG_FLOATCURVEKEY = 43;
    public static final int TAG_ROTATIONCURVEKEY = 44;
    public static final int TAG_AXES = 45;
    public static final int TAG_SECURITYCAPABILITIES = 46;
    public static final int TAG_INSTANCEHANDLE = 47;

    private static volatile Predicate<Object> instancePredicate = o -> "Instance".equals(typeName(o));

    public static void setInstancePredicate(Predicate<Object> p) {
        instancePredicate = p;
    }

    public static boolean isInstance(Object luaValue) {
        return luaValue != null && instancePredicate.test(luaValue);
    }

    public static void open(LuaState L) {
        RbxEnum.resetLuaCache();
        RbxDateTime.open(L);
        RbxVector3.open(L);
        RbxVector2.open(L);
        RbxCFrame.open(L);
        RbxColor3.open(L);
        RbxBrickColor.open(L);
        RbxUDim.open(L);
        RbxUDim2.open(L);
        RbxRect.open(L);
        RbxRay.open(L);
        RbxRandom.open(L);
        RbxNumberRange.open(L);
        RbxNumberSequenceKeypoint.open(L);
        RbxNumberSequence.open(L);
        RbxColorSequenceKeypoint.open(L);
        RbxColorSequence.open(L);
        RbxTweenInfo.open(L);
        RbxRaycastParams.open(L);
        RbxCatalogSearchParams.open(L);
        RbxOverlapParams.open(L);
        RbxPhysicalProperties.open(L);
        RbxEnum.open(L);
        RbxFont.install(L);
        RbxContent.open(L);
        RbxFloatCurveKey.open(L);
        RbxRotationCurveKey.open(L);
        RbxRegion3.open(L);
        RbxRaycastResult.open(L);
        RbxGridTypes.open(L);
        RbxSecurityCapabilities.open(L);
        RbxInstanceHandle.open(L);
        RbxPathWaypoint.open(L);
        RbxMiscTypes.open(L);
    }

    public static String typeName(Object v) {
        if (v == null) return "nil";
        if (v instanceof Boolean) return "boolean";
        if (v instanceof Double) return "number";
        if (v instanceof String) return "string";
        if (v instanceof LuaVector) return "Vector3";
        if (v instanceof LuaTable) return "table";
        if (v instanceof Closure) return "function";
        if (v instanceof LuaState) return "thread";
        if (v instanceof LuaBuffer) return "buffer";
        if (v instanceof Userdata u) {
            if (u.metatable != null && u.metatable.getstr("__type") instanceof String s) return s;
            return "userdata";
        }
        if (v instanceof LightUserdata) return "userdata";
        return "userdata";
    }

    public static Object toLua(Object value) {
        if (value == null || value instanceof Boolean || value instanceof Double || value instanceof String || value instanceof LuaVector) {
            return value;
        }
        if (value instanceof Number n) return n.doubleValue();
        if (value instanceof RbxDateTime d) return d.toLua();
        if (value instanceof RbxCFrame c) return c.toLua();
        if (value instanceof RbxColor3 c) return c.toLua();
        if (value instanceof RbxBrickColor c) return c.toLua();
        if (value instanceof RbxVector2 c) return c.toLua();
        if (value instanceof RbxUDim c) return c.toLua();
        if (value instanceof RbxUDim2 c) return c.toLua();
        if (value instanceof RbxRect c) return c.toLua();
        if (value instanceof RbxRay c) return c.toLua();
        if (value instanceof RbxEnumItem c) return c.toLua();
        if (value instanceof RbxEnum c) return c.toLua();
        if (value instanceof RbxNumberRange c) return c.toLua();
        if (value instanceof RbxNumberSequence c) return c.toLua();
        if (value instanceof RbxNumberSequenceKeypoint c) return c.toLua();
        if (value instanceof RbxColorSequence c) return c.toLua();
        if (value instanceof RbxColorSequenceKeypoint c) return c.toLua();
        if (value instanceof RbxPhysicalProperties c) return c.toLua();
        if (value instanceof RbxTweenInfo c) return c.toLua();
        if (value instanceof RbxRaycastParams c) return c.toLua();
        if (value instanceof RbxOverlapParams c) return c.toLua();
        if (value instanceof RbxRandom c) return c.toLua();
        if (value instanceof RbxRect c) return c.toLua();
        if (value instanceof RbxFont c) return c.toLua();
        if (value instanceof RbxContent c) return c.toLua();
        if (value instanceof RbxFloatCurveKey c) return c.toLua();
        if (value instanceof RbxRotationCurveKey c) return c.toLua();
        if (value instanceof RbxRegion3 c) return c.toLua();
        if (value instanceof RbxGridTypes.Vector c) return RbxGridTypes.VECTOR.wrap(c);        if (value instanceof RbxGridTypes.Region c) return RbxGridTypes.REGION.wrap(c);
        if (value instanceof RbxGridTypes.Flags c) return (c.faces() ? RbxGridTypes.FACES : RbxGridTypes.AXES).wrap(c);
        if (value instanceof RbxSecurityCapabilities c) return c.toLua();
        throw new IllegalArgumentException("Not a Roblox datatype: " + value.getClass().getName());
    }

    public static void push(LuaState L, Object value) {
        L.pushvalueRaw(toLua(value));
    }

    public static Object fromLua(Object luaValue) {
        if (luaValue instanceof Userdata u && u.tag >= TAG_VECTOR2 && u.tag <= 46) return u.data;
        return luaValue;
    }

    public static <T> T from(Object luaValue, Class<T> cls) {
        Object v = fromLua(luaValue);
        return cls.isInstance(v) ? cls.cast(v) : null;
    }

    public static boolean isGrid(Object v) {
        return v instanceof RbxGridTypes.Vector || v instanceof RbxGridTypes.Region || v instanceof RbxGridTypes.Flags;
    }

    public static Object facesValue(int bits) {
        return RbxGridTypes.FACES.wrap(new RbxGridTypes.Flags(bits, true));
    }

    public static Object axesValue(int bits) {
        return RbxGridTypes.AXES.wrap(new RbxGridTypes.Flags(bits, false));
    }

    public static Object flagsFrom(Object luaValue) {
        Object v = fromLua(luaValue);
        return v instanceof RbxGridTypes.Flags ? v : null;
    }

    public static int flagBits(Object value) {
        Object v = fromLua(value);
        return v instanceof RbxGridTypes.Flags f ? f.bits() : 0;
    }
    public static boolean flagFaces(Object value) {
        Object v = fromLua(value);
        return v instanceof RbxGridTypes.Flags f && f.faces();
    }

    public static Object vector2int16Value(double x, double y) {
        return RbxGridTypes.VECTOR2.wrap(new RbxGridTypes.Vector2((short) x, (short) y));
    }

    public static Object vector16Value(double x, double y, double z) {
        return RbxGridTypes.VECTOR.wrap(new RbxGridTypes.Vector((short) x, (short) y, (short) z));
    }

    public static Object vector16From(Object luaValue) {
        Object v = fromLua(luaValue);
        return v instanceof RbxGridTypes.Vector ? v : null;
    }

    public static Object region16Value(double x1, double y1, double z1, double x2, double y2, double z2) {
        return RbxGridTypes.REGION.wrap(new RbxGridTypes.Region(new RbxGridTypes.Vector((short) x1, (short) y1, (short) z1),
            new RbxGridTypes.Vector((short) x2, (short) y2, (short) z2)));
    }

    public static Object region16From(Object luaValue) {
        Object v = fromLua(luaValue);
        return v instanceof RbxGridTypes.Region ? v : null;
    }

    public static short[] region16Parts(Object region) {
        RbxGridTypes.Region r = (RbxGridTypes.Region) region;
        return new short[]{r.min().x(), r.min().y(), r.min().z(), r.max().x(), r.max().y(), r.max().z()};
    }

    public static short[] vector16Parts(Object vector) {
        RbxGridTypes.Vector v = (RbxGridTypes.Vector) vector;
        return new short[]{v.x(), v.y(), v.z()};
    }

    public static RbxRegion3 regionFrom(Object luaValue) {
        Object v = fromLua(luaValue);
        return v instanceof RbxRegion3 ? (RbxRegion3) v : null;
    }
}
