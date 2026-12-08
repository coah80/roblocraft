package com.roblocraft.luau.env;

import java.util.function.Consumer;

public final class ValueInstance extends Instance {
    Object value;

    ValueInstance(RbxEnv env, ClassDesc cls, Object initial) {
        super(env, cls);
        this.value = initial;
    }

    public Object value() {
        return value;
    }

    public void setValue(Object v) {
        if (v == value || (v != null && InstanceLib.sameValue(v, value) && !(v instanceof Double d && d.isNaN()))) return;
        value = v;
        changed("Value");
    }

    @Override
    public void changed(String property) {
        RbxSignal ps = propertySignalIfExists(property);
        if (ps != null) ps.fire();
        if (property.equals("Value")) {
            RbxSignal c = eventIfExists("Changed");
            if (c != null) c.fire(value instanceof Instance i ? i.userdata(env) : value);
        }
    }

    @Override
    protected void copyPropertiesTo(Instance copy) {
        ((ValueInstance) copy).value = value;
    }

    @Override
    protected void remapReferences(java.util.Map<Instance, Instance> map) {
        if (value instanceof Instance i && map.get(i) != null) value = map.get(i);
    }

    @Override
    protected void traceExtra(Consumer<Object> marker) {
        if (value instanceof Instance i) marker.accept(i.userdata(env));
        else marker.accept(value);
    }

    static void register(RbxEnv env, ClassDesc valueBase, String className, String type, ClassDesc.Converter conv, Object initial) {
        ClassDesc c = env.register(new ClassDesc(className, valueBase, true, false, e -> new ValueInstance(e, e.cls(className), initial)));
        c.property("Value", type, (e, self) -> {
            Object v = ((ValueInstance) self).value;
            return v instanceof Instance i ? i.userdata(e) : v;
        }, (e, self, v) -> ((ValueInstance) self).setValue(v), conv);
    }
}
