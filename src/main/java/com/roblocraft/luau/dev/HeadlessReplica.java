package com.roblocraft.luau.dev;

import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.Player;
import com.roblocraft.luau.env.RbxEnv;
import com.roblocraft.luau.env.Remote;
import com.roblocraft.luau.env.Remotes;
import com.roblocraft.luau.env.Snap;
import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;

final class HeadlessReplica implements RbxEnv.Replica {
    final RbxEnv server, client;
    final Player viewer;
    final HashSet<Integer> known = new HashSet<>();
    final LinkedHashSet<Instance> dirty = new LinkedHashSet<>();
    final IdentityHashMap<Instance, LinkedHashSet<String>> props = new IdentityHashMap<>();
    final LinkedHashSet<Instance> attrs = new LinkedHashSet<>(), parents = new LinkedHashSet<>();
    final IdentityHashMap<Instance, java.util.LinkedHashMap<String, Boolean>> tags = new IdentityHashMap<>();
    final ArrayDeque<Runnable> remotes = new ArrayDeque<>();
    int remoteBytes;

    HeadlessReplica(RbxEnv server, RbxEnv client, Player viewer) {
        this.server = server; this.client = client; this.viewer = viewer;
        server.replica = this;
        server.net = new Endpoint(false);
        client.net = new Endpoint(true);
        client.localName = viewer.name();
    }

    void snapshot() {
        ArrayList<Instance> all = new ArrayList<>();
        server.descendants(all);
        for (Instance i : all) if (Snap.visible(i, viewer)) { Snap.assign(server, i); dirty.add(i); }
        flush(true);
    }

    @Override public void parented(Instance instance) {
        ArrayList<Instance> all = new ArrayList<>();
        all.add(instance); instance.descendants(all);
        for (Instance i : all) {
            if (Snap.rooted(i)) Snap.assign(server, i);
            dirty.add(i);
        }
        parents.add(instance);
    }

    @Override public void changed(Instance i, String property) {
        if (!Snap.rooted(i)) return;
        Snap.assign(server, i); dirty.add(i);
        props.computeIfAbsent(i, k -> new LinkedHashSet<>()).add(property);
        if (property.equals("RunContext")) props.get(i).add("Source");
    }

    @Override public void attribute(Instance i, String key) { if (Snap.rooted(i)) { Snap.assign(server, i); dirty.add(i); attrs.add(i); } }
    @Override public void tagged(Instance i, String tag, boolean added) { if (Snap.rooted(i)) { Snap.assign(server, i); dirty.add(i); tags.computeIfAbsent(i, k -> new java.util.LinkedHashMap<>()).put(tag, added); } }
    @Override public void destroyed(Instance i) { dirty.add(i); }

    void flush(boolean snapshot) {
        ArrayList<Instance> ordered = new ArrayList<>(dirty);
        ordered.sort(Comparator.comparingInt(Snap::depth));
        ArrayList<byte[]> records = new ArrayList<>();
        for (Instance i : ordered) {
            if (i.destroyed() || !Snap.visible(i, viewer)) {
                if (known.remove(i.netId)) records.add(Snap.destroy(i.netId));
            } else if (!known.contains(i.netId)) {
                if (known.size() >= 262144) throw new IllegalStateException("Replication instance limit reached");
                Snap.addCreate(server, i, records);
                known.add(i.netId);
            } else {
                if (props.containsKey(i)) for (String name : props.get(i)) {
                    byte[] rec = Snap.prop(server, i, name);
                    if (rec != null) records.add(rec);
                }
                if (attrs.contains(i)) Snap.addAttrs(server, i, records);
                if (tags.containsKey(i)) for (var tag : tags.get(i).entrySet()) records.add(Snap.tag(i, tag.getKey(), tag.getValue()));
                if (parents.contains(i)) records.add(Snap.parent(i));
            }
        }
        dirty.clear(); props.clear(); attrs.clear(); tags.clear(); parents.clear();
        if (!records.isEmpty()) {
            records.add(0, new byte[] {(byte) Snap.BEGIN});
            records.add(new byte[] {(byte) Snap.END});
            ByteArrayOutputStream packet = new ByteArrayOutputStream();
            for (int n = 0; n < records.size(); n++) {
                byte[] rec = records.get(n);
                if (packet.size() > 0 && packet.size() + rec.length > Snap.CHUNK) {
                    Snap.apply(client, packet.toByteArray(), false); packet.reset();
                }
                packet.writeBytes(rec);
            }
            Snap.apply(client, packet.toByteArray(), snapshot);
        }
        int count = remotes.size();
        for (int n = 0; n < count; n++) remotes.remove().run();
    }

    final class Endpoint implements RbxEnv.Net {
        final boolean fromClient;
        Endpoint(boolean fromClient) { this.fromClient = fromClient; }
        void send(Remote remote, Player player, boolean all, int mode, int id, boolean error, byte[] body) {
            if (!fromClient && !all && player != viewer) return;
            if (remotes.size() >= 512 || remoteBytes + body.length > 4_000_000) throw new IllegalStateException("Remote event queue limit reached");
            remoteBytes += body.length;
            remotes.add(() -> {
                remoteBytes -= body.length;
                Remotes.deliver(fromClient ? server : client, fromClient ? viewer : null, remote.netId, mode, id, error, body);
            });
        }
        @Override public void fire(Remote remote, Player player, boolean all, byte[] body, boolean unreliable) { send(remote, player, all, unreliable ? 1 : 0, 0, false, body); }
        @Override public void invoke(Remote remote, Player player, int id, byte[] body) { send(remote, player, false, 2, id, false, body); }
        @Override public void result(Remote remote, Player player, int id, boolean error, byte[] body) { send(remote, player, false, 3, id, error, body); }
    }
}
