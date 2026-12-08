package com.roblocraft.roblox.relay;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/**
 * The server's avatar bundles: one current bundle per (Roblox user, rig), stored by content hash under the world folder with an index, plus a memory cache in front of the files.
 * Both are size-capped and evict the least recently used first. Only the server thread touches the maps; {@link #write} is the one call that may run on a worker.
 */
public final class RelayStore {
    public static final int CLIP = 2;
    public record Key(long userId, int rig) {
        public static Key clip(long assetId) { return new Key(assetId, CLIP); }
        public boolean isClip() { return rig == CLIP; }
    }
    public static final class Entry {
        public final Key key;
        public final String hash;
        public final int size, score, tier;
        public final UUID uploader;
        /** True when the uploader plays as this Roblox user itself; false when a keyed client built it for someone else. */
        public final boolean self;
        public final long time;
        long access;
        Entry(Key key, String hash, int size, int score, int tier, UUID uploader, boolean self, long time) { this.key = key; this.hash = hash; this.size = size; this.score = score; this.tier = tier; this.uploader = uploader; this.self = self; this.time = time; access = time; }
    }

    private static final Pattern HASH = Pattern.compile("[a-f0-9]{64}");
    private final Path dir;
    private final long maxDisk, maxMemory;
    private final Map<Key, Entry> entries = new HashMap<>();
    private final Map<String, Key> byHash = new HashMap<>();
    private final LinkedHashMap<String, byte[]> memory = new LinkedHashMap<>(16, .75f, true);
    private long diskBytes, memoryBytes;
    private boolean dirty;

    public RelayStore(Path dir, long maxDiskBytes, long maxMemoryBytes) throws IOException {
        this.dir = dir;
        maxDisk = maxDiskBytes;
        maxMemory = maxMemoryBytes;
        Files.createDirectories(dir);
        load();
    }

    private Path file(String hash) { return dir.resolve(hash + ".rab"); }

    private void load() {
        Path index = dir.resolve("index.json");
        try {
            if (Files.isRegularFile(index) && Files.size(index) < 4 * 1024 * 1024) {
                for (var element : JsonParser.parseString(Files.readString(index)).getAsJsonArray()) {
                    var o = element.getAsJsonObject();
                    String hash = o.get("hash").getAsString();
                    int rig = o.get("rig").getAsInt(), size = o.get("size").getAsInt();
                    if (!HASH.matcher(hash).matches() || rig < 0 || rig > CLIP || size < RelayLimits.MIN_WIRE || size > (rig == CLIP ? RelayLimits.CLIP_MAX_WIRE : RelayLimits.MAX_WIRE) || o.get("user").getAsLong() <= 0) continue;
                    if (!Files.isRegularFile(file(hash)) || Files.size(file(hash)) != size) continue;
                    var entry = new Entry(new Key(o.get("user").getAsLong(), rig), hash, size, o.get("score").getAsInt(), o.get("tier").getAsInt(), UUID.fromString(o.get("uploader").getAsString()), o.get("self").getAsBoolean(), o.get("time").getAsLong());
                    entries.put(entry.key, entry);
                    byHash.put(hash, entry.key);
                    diskBytes += size;
                }
            }
        } catch (IOException | RuntimeException e) {
            entries.clear();
            byHash.clear();
            diskBytes = 0;
        }
        // files nobody references (an upload that was refused after it was written, or an index that was lost) are removed
        try (var stream = Files.list(dir)) {
            for (Path path : stream.toList()) {
                String name = path.getFileName().toString();
                if (name.endsWith(".rab") && !byHash.containsKey(name.substring(0, name.length() - 4))) Files.deleteIfExists(path);
            }
        } catch (IOException ignored) { }
        evictDisk(null);
        evictClips(null);
    }

    public Entry get(Key key) { return entries.get(key); }
    public Entry byHash(String hash) { var key = byHash.get(hash); return key == null ? null : entries.get(key); }
    public Collection<Entry> all() { return entries.values(); }
    public int count() { return entries.size(); }
    public long diskBytes() { return diskBytes; }
    public long memoryBytes() { return memoryBytes; }

    /** Writes a validated bundle's file. Safe off the server thread; the entry only exists once {@link #add} runs. */
    public void write(String hash, byte[] bytes) throws IOException {
        Path temp = Files.createTempFile(dir, "upload-", ".tmp");
        try { Files.write(temp, bytes); Files.move(temp, file(hash), StandardCopyOption.REPLACE_EXISTING); }
        finally { Files.deleteIfExists(temp); }
    }

    /** Makes a written bundle the current one for its key, replacing and deleting the previous one, then evicts down to the caps. */
    public Entry add(Key key, String hash, byte[] bytes, int score, int tier, UUID uploader, boolean self, long now) {
        var old = entries.get(key);
        if (old != null && !old.hash.equals(hash)) remove(old);
        var entry = old != null && old.hash.equals(hash) ? old : new Entry(key, hash, bytes.length, score, tier, uploader, self, now);
        if (entry != old) { entries.put(key, entry); byHash.put(hash, key); diskBytes += entry.size; }
        entry.access = now;
        remember(hash, bytes);
        dirty = true;
        evictDisk(entry);
        evictClips(entry);
        return entry;
    }

    /** The bytes of a stored bundle, from memory or its file; null when it is gone or the file no longer matches its hash. */
    public byte[] read(Entry entry, long now) {
        entry.access = now;
        byte[] cached = memory.get(entry.hash);
        if (cached != null) return cached;
        try {
            byte[] bytes = Files.readAllBytes(file(entry.hash));
            if (bytes.length != entry.size || !BundleCodec.sha256(bytes).equals(entry.hash)) throw new IOException("Stored bundle does not match its hash");
            remember(entry.hash, bytes);
            return bytes;
        } catch (IOException e) {
            remove(entry);
            return null;
        }
    }

    private void remember(String hash, byte[] bytes) {
        var old = memory.put(hash, bytes);
        if (old != null) memoryBytes -= old.length;
        memoryBytes += bytes.length;
        var it = memory.entrySet().iterator();
        while (memoryBytes > maxMemory && it.hasNext()) {
            var eldest = it.next();
            if (eldest.getKey().equals(hash)) continue;
            memoryBytes -= eldest.getValue().length;
            it.remove();
        }
    }

    private void remove(Entry entry) {
        entries.remove(entry.key, entry);
        byHash.remove(entry.hash, entry.key);
        diskBytes -= entry.size;
        var cached = memory.remove(entry.hash);
        if (cached != null) memoryBytes -= cached.length;
        try { Files.deleteIfExists(file(entry.hash)); } catch (IOException ignored) { }
        dirty = true;
    }

    private void evictDisk(Entry keep) {
        while (diskBytes > maxDisk) {
            Entry eldest = null;
            for (var e : entries.values()) if (e != keep && (eldest == null || e.access < eldest.access)) eldest = e;
            if (eldest == null) return;
            remove(eldest);
        }
    }

    private void evictClips(Entry keep) {
        while (true) {
            int clips = 0;
            Entry eldest = null;
            for (var e : entries.values()) {
                if (!e.key.isClip()) continue;
                clips++;
                if (e != keep && (eldest == null || e.access < eldest.access)) eldest = e;
            }
            if (clips <= RelayLimits.MAX_STORED_CLIPS || eldest == null) return;
            remove(eldest);
        }
    }

    public void delete(String hash) { try { Files.deleteIfExists(file(hash)); } catch (IOException ignored) { } }

    public void clear() {
        for (var e : List.copyOf(entries.values())) remove(e);
    }

    /** Writes the index when something changed. */
    public void flush() {
        if (!dirty) return;
        var array = new JsonArray();
        for (var e : entries.values()) {
            var o = new JsonObject();
            o.addProperty("user", e.key.userId()); o.addProperty("rig", e.key.rig()); o.addProperty("hash", e.hash); o.addProperty("size", e.size); o.addProperty("score", e.score);
            o.addProperty("tier", e.tier); o.addProperty("uploader", e.uploader.toString()); o.addProperty("self", e.self); o.addProperty("time", e.time);
            array.add(o);
        }
        try {
            Path temp = Files.createTempFile(dir, "index-", ".tmp");
            try { Files.writeString(temp, array.toString(), StandardCharsets.UTF_8); Files.move(temp, dir.resolve("index.json"), StandardCopyOption.REPLACE_EXISTING); }
            finally { Files.deleteIfExists(temp); }
            dirty = false;
        } catch (IOException ignored) { }
    }
}
