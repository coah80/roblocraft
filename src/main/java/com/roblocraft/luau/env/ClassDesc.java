package com.roblocraft.luau.env;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

public final class ClassDesc {
    private static final java.util.concurrent.ConcurrentHashMap<String,Integer> TYPE_IDS=new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.atomic.AtomicInteger NEXT_TYPE=new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.concurrent.atomic.AtomicLong MEMBER_VERSION=new java.util.concurrent.atomic.AtomicLong();
    public interface Getter {
        Object get(RbxEnv env, Instance self);
    }

    public interface Setter {
        void set(RbxEnv env, Instance self, Object value);
    }

    public interface Converter {
        Object convert(RbxEnv env, String property, Object value);
    }

    public interface MethodBody {
        int call(RbxEnv env, Instance self, Args args);
    }

    public interface EventGetter {
        RbxSignal get(Instance self);
    }

    public static final class Property {
        public final String name;
        public final String type;
        public final Getter getter;
        public final Setter setter;
        public final Converter converter;
        public final boolean scriptable;
        public final boolean replicatesChanged;
        public String readCap;
        public String writeCap;
        public boolean callbackGate;

        Property copy() {
            Property p = new Property(name, type, getter, setter, converter, scriptable, replicatesChanged);
            p.readCap = readCap;
            p.writeCap = writeCap;
            p.callbackGate = callbackGate;
            return p;
        }

        Property(String name, String type, Getter getter, Setter setter, Converter converter, boolean scriptable, boolean replicatesChanged) {
            this.name = name;
            this.type = type;
            this.getter = getter;
            this.setter = setter;
            this.converter = converter;
            this.scriptable = scriptable;
            this.replicatesChanged = replicatesChanged;
        }
    }

    public static final class Method {
        public final String name;
        public final MethodBody body;
        public final boolean yields;
        public String callCap;

        Method(String name, MethodBody body, boolean yields) {
            this.name = name;
            this.body = body;
            this.yields = yields;
        }
    }

    public static final class Event {
        public final String name;
        public final EventGetter getter;
        public String cap;

        Event(String name, EventGetter getter) {
            this.name = name;
            this.getter = getter;
        }
    }

    public final String name;
    public final ClassDesc superclass;
    public final boolean creatable;
    public final boolean service;
    public final Function<RbxEnv, Instance> factory;
    private final java.util.BitSet ancestry;
    final Map<String, Object> members = new LinkedHashMap<>() {
        @Override public Object put(String key,Object value){Object old=super.put(key,value);MEMBER_VERSION.incrementAndGet();return old;}
        @Override public Object remove(Object key){Object old=super.remove(key);MEMBER_VERSION.incrementAndGet();return old;}
        @Override public void clear(){super.clear();MEMBER_VERSION.incrementAndGet();}
        @Override public void putAll(Map<? extends String,?> values){super.putAll(values);MEMBER_VERSION.incrementAndGet();}
    };
    private final java.util.Set<String> hidden = new java.util.HashSet<>();
    private volatile Map<String,Object> visible;
    private volatile Map<String,Object> resolved;
    private volatile long resolvedVersion=-1;

    public ClassDesc(String name, ClassDesc superclass, boolean creatable, boolean service, Function<RbxEnv, Instance> factory) {
        this.name = name;
        this.superclass = superclass;
        this.creatable = creatable;
        this.service = service;
        this.factory = factory;
        ancestry=superclass==null?new java.util.BitSet():(java.util.BitSet)superclass.ancestry.clone();
        ancestry.set(TYPE_IDS.computeIfAbsent(name,key->NEXT_TYPE.getAndIncrement()));
    }

    public java.util.Map<String, Object> ownMembers() {
        return java.util.Collections.unmodifiableMap(members);
    }

    public Object member(String key) {
        return resolve().get(key);
    }

    public Object scriptMember(String key) {
        resolve();
        return visible.get(key);
    }

    void hide(String name) {
        hidden.add(name);
        MEMBER_VERSION.incrementAndGet();
    }

    private Map<String,Object> resolve() {
        long version=MEMBER_VERSION.get();
        Map<String,Object> cache=resolved;
        if(cache==null||resolvedVersion!=version){
            java.util.ArrayDeque<ClassDesc> chain=new java.util.ArrayDeque<>();
            for(ClassDesc c=this;c!=null;c=c.superclass)chain.push(c);
            Map<String,Object> next=new java.util.HashMap<>();
            Map<String,Object> shown=new java.util.HashMap<>();
            while(!chain.isEmpty()){
                ClassDesc c=chain.pop();
                next.putAll(c.members);
                shown.putAll(c.members);
                shown.keySet().removeAll(c.hidden);
            }
            visible=shown;
            resolved=cache=next;
            resolvedVersion=version;
        }
        return cache;
    }

    void alsoIs(String className){ancestry.set(TYPE_IDS.computeIfAbsent(className,key->NEXT_TYPE.getAndIncrement()));}
    void notIs(String className){Integer type=TYPE_IDS.get(className);if(type!=null)ancestry.clear(type);}

    public boolean isA(String className) {
        if (className == null) return false;
        if (className == name || name.equals(className)) return true;
        if (superclass != null && className == superclass.name) return true;
        Integer type=TYPE_IDS.get(className);
        return type!=null&&ancestry.get(type);
    }

    public ClassDesc property(String name, String type, Getter getter, Setter setter, Converter converter) {
        members.put(name, new Property(name, type, getter, setter, converter, true, true));
        return this;
    }

    public ClassDesc derived(String name, String type, Getter getter, Setter setter, Converter converter) {
        members.put(name, new Property(name, type, getter, setter, converter, true, false));
        return this;
    }

    public ClassDesc readonly(String name, String type, Getter getter) {
        members.put(name, new Property(name, type, getter, null, null, true, true));
        return this;
    }

    public ClassDesc method(String name, MethodBody body) {
        members.put(name, new Method(name, body, false));
        return this;
    }

    public ClassDesc yielding(String name, MethodBody body) {
        members.put(name, new Method(name, body, true));
        return this;
    }

    public ClassDesc event(String name, EventGetter getter) {
        members.put(name, new Event(name, getter));
        return this;
    }

    public ClassDesc alias(String alias, String target) {
        Object m = member(target);
        if (m != null) members.put(alias, m);
        return this;
    }
}
