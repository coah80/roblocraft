package com.roblocraft.luau.mc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.roblocraft.luau.env.FxInstance;
import com.roblocraft.luau.env.Humanoid;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.Player;
import com.roblocraft.luau.env.RbxEnv;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.roblox.ContentIds;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

public final class ScriptTracks {
    public static final int MAX_TRACKS = 64;
    public static final int MAX_BYTES = 131072;
    static final int MAX_MESSAGES_PER_SECOND = 32;
    static final double MAX_TIME = 86400, MAX_SPEED = 8;
    static final long STALE_NANOS = 5_000_000_000L;
    static final class Entry {
        final FxInstance track;
        final Humanoid owner;
        long updated;
        Entry(FxInstance track, Humanoid owner) {
            this.track = track;
            this.owner = owner;
        }
    }
    static final class Rate {
        long window;
        int count;
    }
    static final Map<UUID, Map<Integer, Entry>> OWNED = new HashMap<>();
    static final Map<UUID, Rate> RATES = new HashMap<>();

    private ScriptTracks() {}

    public static JsonObject track(int key, String name, String content, boolean playing, double time, double weight, double speed, boolean looped, int priority) {
        JsonObject out = new JsonObject();
        out.addProperty("i", key);
        out.addProperty("n", name);
        out.addProperty("u", content);
        out.addProperty("p", playing);
        out.addProperty("x", time);
        out.addProperty("w", weight);
        out.addProperty("s", speed);
        out.addProperty("l", looped);
        out.addProperty("r", priority);
        return out;
    }

    public static void accept(ServerPlayer sp, byte[] body) {
        RbxEnv env = LuauServer.env;
        if (env == null || body.length == 0 || body.length > MAX_BYTES) return;
        Player player = LuauServer.players.get(sp.getUUID());
        if (player == null || !admit(sp)) return;
        JsonObject message;
        try {
            message = JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException e) {
            return;
        }
        Humanoid humanoid = player.humanoid();
        if (humanoid == null || humanoid.destroyed() || humanoid.parent() == null) return;
        FxInstance animator = animator(humanoid);
        if (animator == null) return;
        Map<Integer, Entry> live = OWNED.computeIfAbsent(sp.getUUID(), k -> new HashMap<>());
        long now = System.nanoTime();
        if (message.has("r") && message.get("r").isJsonArray()) for (JsonElement value : message.getAsJsonArray("r")) {
            int key = (int) number(value, 0);
            Entry removed = live.remove(key);
            if (removed != null) removed.track.destroy();
        }
        if (!message.has("t") || !message.get("t").isJsonArray()) {
            dropForeign(live, humanoid);
            return;
        }
        JsonArray tracks = message.getAsJsonArray("t");
        for (int index = 0; index < tracks.size() && index < MAX_TRACKS; index++) {
            JsonElement value = tracks.get(index);
            if (!value.isJsonObject()) continue;
            JsonObject o = value.getAsJsonObject();
            int key = (int) number(o.get("i"), 0);
            if (key <= 0) continue;
            String content = text(o.get("u"));
            if (content.length() > 1024 || ContentIds.id(content) <= 0) continue;
            String name = text(o.get("n"));
            if (name.isEmpty() || name.length() > 64) name = "Animation";
            boolean play = bool(o.get("p"));
            boolean looped = bool(o.get("l"));
            double time = Math.clamp(number(o.get("x"), 0), 0, MAX_TIME);
            double weight = Math.clamp(number(o.get("w"), 0), 0, 16);
            double speed = Math.clamp(number(o.get("s"), 1), -MAX_SPEED, MAX_SPEED);
            int priority = (int) Math.clamp(number(o.get("r"), 1000), 0, 1000);
            Entry entry = live.get(key);
            if (entry == null || entry.owner != humanoid || entry.track.destroyed()) {
                if (entry != null) {
                    entry.track.destroy();
                    live.remove(key);
                }
                if (live.size() >= MAX_TRACKS) continue;
                entry = create(env, animator, humanoid, name, content);
                if (entry == null) continue;
                live.put(key, entry);
            }
            apply(entry.track, play, looped, priority, time, weight, speed);
            entry.updated = now;
        }
        dropForeign(live, humanoid);
    }

    static void dropForeign(Map<Integer, Entry> live, Humanoid humanoid) {
        for (Iterator<Entry> it = live.values().iterator(); it.hasNext(); ) {
            Entry entry = it.next();
            if (entry.owner == humanoid && !entry.track.destroyed()) continue;
            entry.track.destroy();
            it.remove();
        }
    }

    static boolean admit(ServerPlayer sp) {
        long now = System.nanoTime();
        Rate rate = RATES.computeIfAbsent(sp.getUUID(), k -> new Rate());
        if (now - rate.window >= 1_000_000_000L) {
            rate.window = now;
            rate.count = 0;
        }
        if (rate.count >= MAX_MESSAGES_PER_SECOND) return false;
        rate.count++;
        return true;
    }

    static FxInstance animator(Humanoid humanoid) {
        for (Instance child : humanoid.children()) if (child instanceof FxInstance f && f.isA("Animator")) return f;
        Instance made = humanoid.env.create("Animator");
        if (made == null) return null;
        made.setParent(humanoid);
        return made instanceof FxInstance f ? f : null;
    }

    static Entry create(RbxEnv env, FxInstance animator, Humanoid owner, String name, String content) {
        try {
            Instance made = env.create("Animation");
            if (made == null) return null;
            FxInstance animation = (FxInstance) made;
            animation.setName(name);
            animation.set("AnimationId", content);
            Instance instance = env.create("AnimationTrack");
            if (instance == null) {
                animation.destroy();
                return null;
            }
            FxInstance track = (FxInstance) instance;
            track.animation = animation;
            track.animator = animator;
            track.mirrored = true;
            animator.tracks.add(track);
            env.host.loadAnimation(track);
            return new Entry(track, owner);
        } catch (RuntimeException e) {
            return null;
        }
    }

    static void apply(FxInstance track, boolean play, boolean looped, int priority, double time, double weight, double speed) {
        if (track.bool("Looped") != looped) track.set("Looped", looped);
        Object current = track.value("Priority");
        int value = current instanceof RbxEnumItem item ? item.value : 1000;
        if (value != priority) track.set("Priority", RbxEnumItem.byValue("AnimationPriority", priority));
        track.values.put("Speed", speed);
        if (Math.abs(track.time - time) > 1e-4) {
            track.time = time;
            track.revision++;
            track.changed("TimePosition");
        }
        if (play && !track.playing) {
            track.playing = true;
            track.stopping = false;
            track.playSerial++;
            track.weight = weight;
            track.targetWeight = weight;
            track.fadeRate = 0;
            track.changed("IsPlaying");
            if (track.animator != null) track.animator.event("AnimationPlayed").fire(track);
            return;
        }
        if (!play && track.playing) {
            track.playing = false;
            track.stopping = weight > 0;
            track.targetWeight = 0;
            track.fadeRate = weight > 0 ? weight / .1 : 0;
            track.changed("IsPlaying");
            track.event("Stopped").fire();
            return;
        }
        track.weight = weight;
        track.targetWeight = play ? weight : 0;
        if (play) track.fadeRate = 0;
    }

    public static void step() {
        if (OWNED.isEmpty()) return;
        if (LuauServer.env == null) {
            clear();
            return;
        }
        long now = System.nanoTime();
        for (Iterator<Map.Entry<UUID, Map<Integer, Entry>>> players = OWNED.entrySet().iterator(); players.hasNext(); ) {
            Map.Entry<UUID, Map<Integer, Entry>> owned = players.next();
            Player player = LuauServer.players.get(owned.getKey());
            Humanoid humanoid = player == null ? null : player.humanoid();
            Map<Integer, Entry> live = owned.getValue();
            for (Iterator<Entry> it = live.values().iterator(); it.hasNext(); ) {
                Entry entry = it.next();
                boolean keep = humanoid != null && !humanoid.destroyed() && entry.owner == humanoid && !entry.track.destroyed() && now - entry.updated <= STALE_NANOS;
                if (keep) continue;
                entry.track.destroy();
                it.remove();
            }
            if (live.isEmpty()) players.remove();
        }
    }

    public static void forget(UUID player) {
        Map<Integer, Entry> live = OWNED.remove(player);
        RATES.remove(player);
        if (live == null) return;
        for (Entry entry : new ArrayList<>(live.values())) entry.track.destroy();
    }

    public static void clear() {
        for (Map<Integer, Entry> live : new ArrayList<>(OWNED.values())) for (Entry entry : new ArrayList<>(live.values())) entry.track.destroy();
        OWNED.clear();
        RATES.clear();
    }

    static double number(JsonElement value, double fallback) {
        try {
            return value == null || value.isJsonNull() ? fallback : value.getAsDouble();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    static boolean bool(JsonElement value) {
        try {
            return value != null && !value.isJsonNull() && value.getAsBoolean();
        } catch (RuntimeException e) {
            return false;
        }
    }

    static String text(JsonElement value) {
        try {
            return value == null || value.isJsonNull() ? "" : value.getAsString();
        } catch (RuntimeException e) {
            return "";
        }
    }
}
