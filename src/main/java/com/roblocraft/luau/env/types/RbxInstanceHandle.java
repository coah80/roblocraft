package com.roblocraft.luau.env.types;

import com.roblocraft.luau.env.HandleWaits;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.RbxEnv;
import com.roblocraft.luau.vm.LuaState;
import java.lang.ref.WeakReference;

public final class RbxInstanceHandle {
    private final WeakReference<Instance> target;
    private final RbxEnv env;
    public final int net;
    public final String name;

    static final Meta.Type<RbxInstanceHandle> TYPE = new Meta.Type<>("InstanceHandle", RbxTypes.TAG_INSTANCEHANDLE, RbxInstanceHandle.class);

    private RbxInstanceHandle(Instance target, RbxEnv env, int net, String name) {
        this.target = target == null ? null : new WeakReference<>(target);
        this.env = env;
        this.net = net;
        this.name = name;
    }

    public static RbxInstanceHandle of(Instance target) {
        return target == null ? new RbxInstanceHandle(null, null, 0, "") : new RbxInstanceHandle(target, target.env, target.netId, target.name());
    }

    public static RbxInstanceHandle remote(RbxEnv env, int net, String name) {
        return new RbxInstanceHandle(net == 0 ? null : env.byNet.get(net), env, net, name);
    }

    public static RbxInstanceHandle from(Object luaValue) {
        return TYPE.from(luaValue);
    }

    public Instance instance() {
        Instance found = target == null ? null : target.get();
        if (found == null && net != 0 && env != null) found = env.byNet.get(net);
        return found == null || found.destroyed() ? null : found;
    }

    public boolean pending() {
        return net != 0 && env != null && env.client;
    }

    public RbxEnv env() {
        return env;
    }

    public Object toLua() {
        return TYPE.wrap(this);
    }

    private boolean empty() {
        return target == null && net == 0 && name.isEmpty();
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof RbxInstanceHandle h)) return false;
        if (net != 0 && net == h.net) return true;
        Instance a = target == null ? null : target.get(), b = h.target == null ? null : h.target.get();
        if (a != null || b != null) return a == b;
        return empty() && h.empty();
    }

    @Override
    public int hashCode() {
        return 31;
    }

    @Override
    public String toString() {
        Instance found = instance();
        return found != null ? found.name() : name.isEmpty() ? "nil" : name;
    }

    static {
        TYPE.tostring(RbxInstanceHandle::toString);
        TYPE.meta("__eq", Meta.eqFn(TYPE));
        TYPE.method((l, h) -> {
            Instance found = h.instance();
            if (found == null) l.lua_pushnil();
            else l.pushvalueRaw(found.userdata(found.env));
            return 1;
        }, "Get");
        TYPE.method(HandleWaits::await, "Wait");
    }

    static void open(LuaState L) {
        TYPE.install(L);
        L.lua_createtable(0, 1);
        Meta.reg(L, "new", l -> {
            if (l.lua_isnoneornil(1)) {
                l.pushvalueRaw(of(null).toLua());
                return 1;
            }
            Instance given = Instance.from(l.luaA_toobject(1));
            if (given == null) l.luaL_errorPlain("Unable to cast %s to Instance", Meta.castType(l, 1));
            l.pushvalueRaw(of(given).toLua());
            return 1;
        });
        Meta.global(L, "InstanceHandle");
    }
}
