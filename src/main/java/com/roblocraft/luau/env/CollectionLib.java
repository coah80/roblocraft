package com.roblocraft.luau.env;

import java.util.ArrayList;
import java.util.LinkedHashSet;

final class CollectionLib {
    private CollectionLib() {}

    static void tagUsage(RbxEnv env, String tag, Instance item, boolean added) {
        Instance svc = env.game == null ? null : env.game.findService("CollectionService");
        if (svc == null) return;
        RbxSignal t = svc.eventIfExists(added ? "TagAdded" : "TagRemoved");
        if (t != null) t.fire(tag);
        RbxSignal i = svc.eventIfExists(added ? "ItemAdded" : "ItemRemoved");
        if (i != null) i.fire(item);
    }

    static void register(RbxEnv env, ClassDesc c) {
        c.event("TagAdded", s -> s.event("TagAdded")).event("TagRemoved", s -> s.event("TagRemoved"))
            .event("ItemAdded", s -> s.event("ItemAdded")).event("ItemRemoved", s -> s.event("ItemRemoved"));
        c.method("AddTag", (e, s, a) -> {
            if (Instance.from(a.get(1)) == null) {
                s.addTag(a.string(1));
                return 0;
            }
            Instance i = a.instance(1);
            String tag = a.string(2);
            i.addTag(tag);
            return 0;
        }).method("RemoveTag", (e, s, a) -> {
            Instance i = a.instance(1);
            String tag = a.string(2);
            i.removeTag(tag);
            return 0;
        }).method("HasTag", (e, s, a) -> {
            a.L.lua_pushboolean(a.instance(1).tags.contains(a.string(2)));
            return 1;
        }).method("GetTags", (e, s, a) -> {
            Instance i = a.instance(1);
            a.L.lua_createtable(i.tags.size(), 0);
            int n = 1;
            for (String t : i.tags) {
                a.L.lua_pushstring(t);
                a.L.lua_rawseti(-2, n++);
            }
            return 1;
        }).method("GetTagged", (e, s, a) -> {
            LinkedHashSet<Instance> set = e.tagged.get(a.string(1));
            ArrayList<Instance> list = new ArrayList<>();
            if (set != null) for (Instance i : set) if (i.inDataModel()) list.add(i);
            return Classes.pushList(e, a, list);
        }).method("GetInstanceAddedSignal", (e, s, a) -> {
            a.L.pushvalueRaw(e.tagAdded.computeIfAbsent(a.string(1), k -> new RbxSignal(e, "GetInstanceAddedSignal")).userdata());
            return 1;
        }).method("GetInstanceRemovedSignal", (e, s, a) -> {
            a.L.pushvalueRaw(e.tagRemoved.computeIfAbsent(a.string(1), k -> new RbxSignal(e, "GetInstanceRemovedSignal")).userdata());
            return 1;
        }).method("GetAllTags", (e, s, a) -> {
            a.L.lua_createtable(e.tagged.size(), 0);
            int n = 1;
            for (String t : e.tagged.keySet()) {
                a.L.lua_pushstring(t);
                a.L.lua_rawseti(-2, n++);
            }
            return 1;
        });
    }
}
