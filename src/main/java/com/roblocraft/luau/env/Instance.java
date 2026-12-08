package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.LuaGC;
import com.roblocraft.luau.vm.Userdata;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public class Instance implements LuaGC.Traceable {
    public final RbxEnv env;
    public final ClassDesc cls;
    String name;
    Instance parent;
    final ArrayList<Instance> children = new ArrayList<>();
    int scriptDesc;
    boolean parentLocked;
    boolean destroyed;
    private boolean parenting;
    public boolean archivable = true;
    public int netId;
    public int propsVersion;
    Object callback;
    Userdata ud;
    final LinkedHashMap<String, Object> attributes = new LinkedHashMap<>();
    final LinkedHashMap<String, Object> gen = new LinkedHashMap<>();
    final ArrayList<Classes.ChildWait> childWaits = new ArrayList<>();
    final java.util.LinkedHashSet<String> tags = new java.util.LinkedHashSet<>();
    private HashMap<String, RbxSignal> events;
    private HashMap<String, RbxSignal> propertySignals;
    private HashMap<String, RbxSignal> attributeSignals;

    protected Instance(RbxEnv env, ClassDesc cls) {
        this.env = env;
        this.cls = cls;
        this.name = Classes.defaultName(cls.name);
        env.L.global.charge(memorySize());
    }

    public static Instance from(Object o) {
        return o instanceof Userdata u && u.tag == RbxEnv.TAG_INSTANCE && u.data instanceof Instance i ? i : null;
    }

    public Userdata userdata(RbxEnv env) {
        if (ud == null) {
            ud = new Userdata();
            ud.data = this;
            ud.tag = RbxEnv.TAG_INSTANCE;
            ud.len = memorySize();
            ud.metatable = env.instanceMeta;
        }
        return ud;
    }

    protected int memorySize() {
        return 384 + gen.size() * 48;
    }

    public String className() {
        return cls.name;
    }

    public String name() {
        return name;
    }

    public Instance parent() {
        return parent;
    }

    public List<Instance> children() {
        return children;
    }

    public boolean isA(String className) {
        return cls.isA(className);
    }

    public boolean destroyed() {
        return destroyed;
    }

    public RbxSignal event(String name) {
        if (events == null) events = new HashMap<>();
        if (this instanceof FxInstance f && f.attachmentKind && "Changed".equals(name)) env.fx.watchAttachment(f);
        return events.computeIfAbsent(name, n -> new RbxSignal(env, n));
    }

    public RbxSignal eventIfExists(String name) {
        return events == null ? null : events.get(name);
    }

    public RbxSignal propertyChangedSignal(String property) {
        if (propertySignals == null) propertySignals = new HashMap<>();
        if (this instanceof FxInstance f && f.attachmentKind && property != null && property.startsWith("World")) env.fx.watchAttachment(f);
        return propertySignals.computeIfAbsent(property, n -> new RbxSignal(env, n + "Changed"));
    }

    public RbxSignal propertySignalIfExists(String property) {
        return propertySignals == null ? null : propertySignals.get(property);
    }

    public RbxSignal attributeChangedSignal(String attribute) {
        if (attributeSignals == null) attributeSignals = new HashMap<>();
        return attributeSignals.computeIfAbsent(attribute, n -> new RbxSignal(env, n + "AttributeChanged"));
    }

    public void changed(String property) { changed(property, true); }
    public void changed(String property, boolean replicate) {
        propsVersion++;
        if (env.muteSignals) return;
        RbxSignal c = eventIfExists("Changed");
        if (c != null) c.fire(changedArgument(property));
        if (propertySignals != null) {
            RbxSignal s = propertySignals.get(property);
            if (s != null) s.fire();
        }
        spreadChange(property, replicate);
    }

    public void simulatedChange(String property, boolean replicate) {
        if (env.muteSignals) return;
        spreadChange(property, replicate);
    }

    private void spreadChange(String property, boolean replicate) {
        if (replicate && env.replica != null && !env.applying && !"Parent".equals(property)) env.replica.changed(this, property);
        if (env.client && replicate) {
            if (env.applying) env.ownerWrites.forget(this, property);
            else env.ownerWrites.note(this, property);
        }
        if (env.client && (replicate || env.applying) && this instanceof BasePart part) {
            int bit = switch (property) {
                case "CFrame", "Position", "Orientation", "Rotation" -> 1;
                case "Size" -> 2;
                case "Color", "BrickColor" -> 4;
                case "Transparency" -> 8;
                case "Material" -> 16;
                case "MaterialVariant" -> 16;
                default -> 0;
            };
            if (bit != 0) {
                part.localMask = env.applying ? part.localMask & ~bit : part.localMask | bit;
                if (part.localMask != 0) env.paintedParts.add(part);
                else env.paintedParts.remove(part);
            }
        }
        if (env.client && this instanceof BasePart part && "LocalTransparencyModifier".equals(property)) {
            part.localFade = gen.get("LocalTransparencyModifier") instanceof Number fade ? (float) Math.clamp(fade.doubleValue(), 0, 1) : 0;
            part.localMask = part.localFade > 0 ? part.localMask | 32 : part.localMask & ~32;
            if (part.localMask != 0) env.paintedParts.add(part);
            else env.paintedParts.remove(part);
        }
    }

    protected Object changedArgument(String property) {
        return property;
    }

    public void setName(String value) {
        if (value.equals(name)) return;
        name = value;
        changed("Name");
        if (parent != null) parent.notifyChildWaits(this);
    }

    void notifyChildWaits(Instance child) {
        if (childWaits.isEmpty()) return;
        for (Classes.ChildWait w : new ArrayList<>(childWaits)) {
            if (w.done || !w.name.equals(child.name)) continue;
            w.done = true;
            childWaits.remove(w);
            env.afterReplication(() -> env.scheduler.resumeWith(w.thread, new Object[] {child.userdata(env)}));
        }
    }

    public String fullName() {
        StringBuilder sb = new StringBuilder(name);
        for (Instance p = parent; p != null && !(p instanceof DataModel); p = p.parent) sb.insert(0, p.name + ".");
        return sb.toString();
    }

    public boolean isDescendantOf(Instance ancestor) {
        for (Instance p = parent; p != null; p = p.parent)
            if (p == ancestor) return true;
        return false;
    }

    public Instance findFirstChild(String childName, boolean recursive) {
        for (Instance c : children)
            if (c.name.equals(childName)) return c;
        if (recursive) {
            for (Instance c : children) {
                Instance r = c.findFirstChild(childName, true);
                if (r != null) return r;
            }
        }
        return null;
    }

    public void descendants(List<Instance> out) {
        for (Instance c : children) {
            out.add(c);
            c.descendants(out);
        }
    }

    int descendantCount() {
        int n = children.size();
        for (Instance c : children) n += c.descendantCount();
        return n;
    }

    public void setParent(Instance newParent) {
        if (newParent == parent) return;
        if (parenting) {
            env.output.warn("Something unexpectedly tried to set the parent of " + name + " to " + (newParent == null ? "NULL" : newParent.name) + " while trying to set the parent of " + name + ". Current parent is " + (parent == null ? "NULL" : parent.name) + ".", env.currentScript());
            return;
        }
        if (parentLocked) {
            env.error("The Parent property of %s is locked, current parent: %s, new parent %s", name, parent == null ? "NULL" : parent.name,
                newParent == null ? "NULL" : newParent.name);
        }
        if (newParent == this) env.error("Attempt to set %s as its own parent", fullName());
        if (newParent != null && newParent.isDescendantOf(this))
            env.error("Attempt to set parent of %s to %s would result in circular reference", fullName(), newParent.fullName());
        if (newParent != null && !newParent.acceptsChild(this)) return;
        parenting = true;
        try {
            moveTo(newParent);
        } finally {
            parenting = false;
        }
    }

    private void moveTo(Instance newParent) {
        Instance old = parent;
        boolean wasInGame = old != null && old.inDataModel();
        boolean inGame = newParent != null && newParent.inDataModel();
        if (wasInGame && !inGame) fireTagSignals(env.tagRemoved);
        if (old != null) for (Instance a = old; a != null; a = a.parent) fireDescendantRemoving(a, this);
        if (old != null) {
            old.children.remove(this);
            if (scriptDesc != 0) for (Instance a = old; a != null; a = a.parent) a.scriptDesc -= scriptDesc;
            old.removedChild(this);
        }
        parent = newParent;
        if (newParent != null) {
            newParent.children.add(this);
            if (scriptDesc != 0) for (Instance a = newParent; a != null; a = a.parent) a.scriptDesc += scriptDesc;
        }
        env.treeChanged(this);
        boolean wasInWorld = old != null && old.inWorld();
        boolean inWorld = newParent != null && newParent.inWorld();
        if (old != null) {
            for (Instance a = old; a != null; a = a.parent) {
                if (a instanceof Model m && m.primaryPart != null && !m.primaryPart.isDescendantOf(m)) {
                    m.primaryPart = null;
                    m.changed("PrimaryPart");
                }
            }
            RbxSignal s = old.eventIfExists("ChildRemoved");
            if (s != null) s.fire(this);
        }
        if (newParent != null) {
            newParent.notifyChildWaits(this);
            newParent.addedChild(this);
            for (Instance a = newParent; a != null; a = a.parent) fireDescendantAdded(a, this);
            RbxSignal s = newParent.eventIfExists("ChildAdded");
            if (s != null) s.fire(this);
        }
        if (inGame && !wasInGame) fireTagSignals(env.tagAdded);
        fireAncestryChanged(this, this, newParent);
        changed("Parent");
        if (wasInWorld != inWorld) worldMembershipChanged(inWorld);
        Script.considerTree(this);
        if (env.replica != null && !env.applying) env.replica.parented(this);
        if (env.client) ScriptRuntime.parented(this);
        if (isA("Actor")) ParallelLuau.retarget(this);
    }

    public boolean inDataModel() {
        for (Instance p = this; p != null; p = p.parent)
            if (p instanceof DataModel) return true;
        return false;
    }

    private void fireTagSignals(Map<String, RbxSignal> signals) {
        if (signals.isEmpty()) return;
        fireOwnTags(signals);
        ArrayList<Instance> list = new ArrayList<>();
        descendants(list);
        for (Instance d : list) d.fireOwnTags(signals);
    }

    private void fireOwnTags(Map<String, RbxSignal> signals) {
        for (String tag : tags) {
            RbxSignal s = signals.get(tag);
            if (s != null) s.fire(this);
        }
    }

    void loadParent(Instance value) {
        if(parent!=null&&parent==value){
            parent.children.remove(this);
            parent.children.add(this);
            env.treeChanged(this);
        }else setParent(value);
    }

    private static void fireDescendantAdded(Instance ancestor, Instance root) {
        RbxSignal s = ancestor.eventIfExists("DescendantAdded");
        if (s == null) return;
        s.fire(root);
        ArrayList<Instance> list = new ArrayList<>();
        root.descendants(list);
        for (Instance d : list) s.fire(d);
    }

    private static void fireDescendantRemoving(Instance ancestor, Instance root) {
        RbxSignal s = ancestor.eventIfExists("DescendantRemoving");
        if (s == null) return;
        s.fire(root);
        ArrayList<Instance> list = new ArrayList<>();
        root.descendants(list);
        for (Instance d : list) s.fire(d);
    }

    private static void fireAncestryChanged(Instance node, Instance child, Instance newParent) {
        for (Instance c : new ArrayList<>(node.children)) fireAncestryChanged(c, child, newParent);
        node.env.interactions.ancestryChanged(node);
        RbxSignal s = node.eventIfExists("AncestryChanged");
        if (s != null) s.fire(child, newParent);
    }

    boolean inWorldFlag;

    void worldMembershipChanged(boolean inWorld) {
        inWorldFlag = inWorld || this instanceof Workspace;
        env.interactions.worldMembershipChanged(this, inWorld);
        onWorldChanged(inWorld);
        for (Instance c : new ArrayList<>(children)) c.worldMembershipChanged(inWorld);
    }

    protected void onWorldChanged(boolean inWorld) {}

    protected boolean acceptsChild(Instance child) {
        return true;
    }

    protected void addedChild(Instance child) {}

    protected void removedChild(Instance child) {}

    public boolean inWorld() {
        return inWorldFlag;
    }

    public void destroy() {
        if (destroyed) return;
        RbxSignal d = eventIfExists("Destroying");
        if (d != null) d.fire();
        if (!parentLocked) setParent(null);
        parentLocked = true;
        destroyed = true;
        if (isA("Actor")) ParallelLuau.destroyed(this);
        for (String tag : new ArrayList<>(tags)) removeTag(tag, false);
        Calls.drop(env, this);
        if (env.replica != null && !env.applying) env.replica.destroyed(this);
        for (Instance c : new ArrayList<>(children)) c.destroy();
        onDestroyed();
        if (events != null) for (RbxSignal s : events.values()) s.disconnectAll();
        if (propertySignals != null) for (RbxSignal s : propertySignals.values()) s.disconnectAll();
        if (attributeSignals != null) for (RbxSignal s : attributeSignals.values()) s.disconnectAll();
    }

    protected void onDestroyed() {}

    public void clearAllChildren() {
        ArrayList<Instance> list = new ArrayList<>(children);
        for (int i = list.size() - 1; i >= 0; i--) list.get(i).destroy();
    }

    public Instance cloneInstance() {
        java.util.IdentityHashMap<Instance, Instance> map = new java.util.IdentityHashMap<>();
        Instance root = cloneInto(map);
        if (root == null) return null;
        for (java.util.Map.Entry<Instance, Instance> e : map.entrySet()) {
            e.getValue().remapReferences(map);
            for (java.util.Map.Entry<String, Object> en : e.getValue().gen.entrySet())
                if (en.getValue() instanceof Instance ref && map.containsKey(ref)) en.setValue(map.get(ref));
        }
        return root;
    }

    public Instance shallowCopy() {
        Instance copy = cloneCopy();
        if (copy == null) return null;
        copy.name = name;
        copyPropertiesTo(copy);
        copy.attributes.putAll(attributes);
        copy.gen.putAll(gen);
        copy.gen.entrySet().removeIf(e -> e.getKey().startsWith("m5:"));
        for (String tag : tags) copy.addTag(tag);
        return copy;
    }

    private Instance cloneInto(java.util.IdentityHashMap<Instance, Instance> map) {
        if (!archivable) return null;
        Instance copy = cloneCopy();
        if (copy == null) return null;
        copy.name = name;
        copyPropertiesTo(copy);
        copy.attributes.putAll(attributes);
        copy.gen.putAll(gen);
        copy.gen.entrySet().removeIf(e -> e.getKey().startsWith("m5:"));
        for (String tag : tags) copy.addTag(tag);
        map.put(this, copy);
        for (Instance c : children) {
            Instance cc = c.cloneInto(map);
            if (cc != null) cc.setParent(copy);
        }
        return copy;
    }

    protected void copyPropertiesTo(Instance copy) {}

    protected Instance cloneCopy() {
        return cls.factory == null ? null : cls.factory.apply(env);
    }

    protected void remapReferences(java.util.Map<Instance, Instance> map) {}

    public boolean addTag(String tag) {
        if (tag == null || tag.isEmpty() || !tags.add(tag)) return false;
        java.util.LinkedHashSet<Instance> set = env.tagged.computeIfAbsent(tag, k -> new java.util.LinkedHashSet<>());
        boolean first = set.isEmpty();
        set.add(this);
        RbxSignal sig = env.tagAdded.get(tag);
        if (sig != null && inDataModel()) sig.fire(this);
        if (first) CollectionLib.tagUsage(env, tag, this, true);
        if (env.replica != null && !env.applying) env.replica.tagged(this, tag, true);
        return true;
    }

    public boolean removeTag(String tag) {
        return removeTag(tag, true);
    }

    boolean removeTag(String tag, boolean replicate) {
        if (!tags.remove(tag)) return false;
        java.util.LinkedHashSet<Instance> set = env.tagged.get(tag);
        boolean last = false;
        if (set != null) {
            set.remove(this);
            if (set.isEmpty()) {
                env.tagged.remove(tag);
                last = true;
            }
        }
        RbxSignal sig = env.tagRemoved.get(tag);
        if (sig != null && inDataModel()) sig.fire(this);
        if (last) CollectionLib.tagUsage(env, tag, this, false);
        if (replicate && env.replica != null && !env.applying) env.replica.tagged(this, tag, false);
        return true;
    }

    public Object getAttribute(String key) {
        return attributes.get(key);
    }

    public void setAttribute(String key, Object value) {
        Object old = attributes.get(key);
        if (value == null) attributes.remove(key);
        else attributes.put(key, value);
        if (old == value || InstanceLib.sameValue(old, value)) return;
        RbxSignal c = eventIfExists("AttributeChanged");
        if (c != null) c.fire(key);
        if (attributeSignals != null) {
            RbxSignal s = attributeSignals.get(key);
            if (s != null) s.fire();
        }
        if (env.replica != null && !env.applying) env.replica.attribute(this, key);
    }

    public Map<String, Object> attributes() {
        return attributes;
    }

    @Override
    public void luaTrace(Consumer<Object> marker) {
        if (parent != null) marker.accept(parent.userdata(env));
        for (Instance c : children) marker.accept(c.userdata(env));
        for (Object v : attributes.values()) marker.accept(v);
        for (Object v : gen.values()) marker.accept(v instanceof Instance i ? i.userdata(env) : v);
        if (callback != null) marker.accept(callback);
        for (Classes.ChildWait w : childWaits) marker.accept(w.thread);
        if (events != null) for (RbxSignal s : events.values()) s.trace(marker);
        if (propertySignals != null) for (RbxSignal s : propertySignals.values()) s.trace(marker);
        if (attributeSignals != null) for (RbxSignal s : attributeSignals.values()) s.trace(marker);
        traceExtra(marker);
    }

    protected void traceExtra(Consumer<Object> marker) {}

    @Override
    public String toString() {
        return name;
    }
}
