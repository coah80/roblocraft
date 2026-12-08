package com.roblocraft.client.roblox;

import com.roblocraft.Roblocraft;
import com.roblocraft.RobloxServer;
import com.roblocraft.roblox.BuiltAvatar;
import com.roblocraft.roblox.relay.BundleCodec;
import com.roblocraft.roblox.relay.RelayLimits;
import com.roblocraft.roblox.relay.RelayPayloads.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import java.util.*;
import java.util.concurrent.*;

/**
 * Client side of the avatar relay. After this client builds an avatar with an Open Cloud key that is richer than what the server holds, it uploads the built avatar (never the key);
 * when the server offers a richer bundle than this client could build itself, it downloads it, checks it with the same limits the server applied, and shows that avatar instead.
 * Nothing is sent or requested unless the server announced the relay channels (so a vanilla server sees no traffic). All state lives on the client thread; encoding and decoding run on workers.
 */
public final class RelayClient {
    private RelayClient() {}

    public record Key(long userId, boolean r15) {}
    private record Listing(Key key, String hash, int size, int score) {}
    private record Relayed(String hash, int score, BuiltAvatar built) {}
    private static final class Download {
        final Listing offer; final byte[] buffer; final int count; boolean complete; int next, offset, attempts; long activity = System.nanoTime();
        Download(Listing offer) { this.offer = offer; buffer = new byte[offer.size]; count = RelayLimits.chunks(offer.size); }
    }
    private static final class Pending {
        final Key key; final byte[] bytes; final String hash; final int score; final long clip, owner; int attempts; long retryAt;
        /** Dev probe only: what Begin announces when it should differ from the real bytes. */
        String announcedHash; int announcedSize = -1, announcedChunks = -1; boolean burst;
        Pending(Key key, byte[] bytes, int score) { this.key = key; this.bytes = bytes; this.score = score; clip = 0; owner = 0; hash = BundleCodec.sha256(bytes); }
        Pending(long clip, long owner, byte[] bytes) { this.key = null; this.bytes = bytes; this.score = 0; this.clip = clip; this.owner = owner; hash = BundleCodec.sha256(bytes); }
    }

    private static final Map<Key, Listing> OFFERS = new HashMap<>();
    private static final Map<Key, Integer> LOCAL = new HashMap<>();
    private static final Set<Key> FAILED = new HashSet<>();
    private static final Map<Key, Relayed> RELAYED = new HashMap<>();
    private static final Set<String> BAD = new HashSet<>();
    private static final Map<String, Download> DOWNLOADS = new LinkedHashMap<>();
    private static final Map<Key, String> UPLOADED = new HashMap<>();
    /** Per user and rig, the richest score this client already tried to share this session, so one avatar is not re-encoded for every player that wears it. */
    private static final Map<Key, Long> SEEN = new HashMap<>();
    private static final Map<Key, Integer> ATTEMPTED = new HashMap<>();
    private static final Set<Key> ENCODING = new HashSet<>();
    private static final Deque<Pending> QUEUE = new ArrayDeque<>();
    private static final Deque<String> LOG = new ArrayDeque<>();
    /** Dev only: a client started with -Droblocraft.relay.disable=true neither uploads nor downloads, to capture what the relay improves on. */
    private static final boolean DISABLED = Boolean.getBoolean("roblocraft.relay.disable") && net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment();
    private static Pending active;
    private static boolean acked;
    private static int sentChunks, ticks;
    private static long lastActivity, lastBegin = System.nanoTime() - 2_000_000_000L;
    private static boolean pollSoon;
    private static int session;
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(32), r -> { var t = new Thread(r, "Roblocraft-relay-client"); t.setDaemon(true); return t; }, new ThreadPoolExecutor.AbortPolicy());

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(Offer.TYPE, (payload, context) -> offered(payload));
        ClientPlayNetworking.registerGlobalReceiver(UploadAck.TYPE, (payload, context) -> acknowledged(payload));
        ClientPlayNetworking.registerGlobalReceiver(Chunk.TYPE, (payload, context) -> { if (!ClipRelay.chunk(payload)) received(payload); });
        ClientPlayNetworking.registerGlobalReceiver(ClipOffer.TYPE, (payload, context) -> ClipRelay.offered(payload));
        ClientPlayNetworking.registerGlobalReceiver(ClipWanted.TYPE, (payload, context) -> ClipRelay.wanted(payload));
        // DISCONNECT fires on the network thread when the connection drops; everything here belongs to the client thread.
        // A queued reset must never run after the next connection's first offers arrived, so JOIN resets at once and cancels it.
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { resetPending = true; client.execute(() -> { if (resetPending) reset(); }); });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> reset());
        ClientTickEvents.END_CLIENT_TICK.register(RelayClient::tick);
    }

    private static boolean resetPending;
    private static void reset() {
        resetPending = false;
        session++;
        ClipRelay.reset();
        OFFERS.clear(); SEEN.clear(); ATTEMPTED.clear(); LOCAL.clear(); FAILED.clear(); RELAYED.clear(); BAD.clear(); DOWNLOADS.clear(); UPLOADED.clear(); ENCODING.clear(); QUEUE.clear();
        active = null; acked = false; sentChunks = 0;
    }

    static void log(String line) {
        Roblocraft.LOGGER.info("[Relay] {}", line);
        if (LOG.size() >= 40) LOG.pollFirst();
        LOG.addLast(line);
    }

    /** The relay can be used: the server announced its channels, and it is not a one-player integrated server (nobody to share with). */
    public static boolean available() {
        var mc = Minecraft.getInstance();
        if (DISABLED || mc.player == null || mc.level == null || !RobloxServer.serverPresent() || !ClientPlayNetworking.canSend(UploadBegin.TYPE)) return false;
        var local = mc.getSingleplayerServer();
        return local == null || local.getPlayerCount() > 1;
    }

    // ---- hooks from the avatar loader ----

    /**
     * This client finished building (or reading from its own cache) an avatar. Records how rich it is, queues an upload when it is richer than the server's bundle and was built with a key,
     * and returns what to show: the relayed bundle when the server's is richer than this build, otherwise {@code built}.
     */
    public static BuiltAvatar local(long userId, boolean r15, BuiltAvatar built, boolean keyed, boolean inWorld) {
        var key = new Key(userId, r15);
        int score = BundleCodec.score(built);
        LOCAL.put(key, score);
        FAILED.remove(key);
        var relayed = RELAYED.get(key);
        var offer = OFFERS.get(key);
        if (keyed && inWorld && available() && score > (offer == null ? -1 : offer.score) && !ENCODING.contains(key) && ATTEMPTED.getOrDefault(key, -1) < score) enqueue(key, built, score);
        pollSoon = true;
        if (inWorld) ClipRelay.references(userId, built.r15());
        return relayed != null && relayed.score > score ? relayed.built : built;
    }

    /** This client could not build the avatar (no network, no such user): the relayed one, if any, is all there is. */
    public static void failed(long userId, boolean r15) {
        FAILED.add(new Key(userId, r15));
        pollSoon = true;
    }

    /** The relayed avatar to show for a user whose own build is {@code localScore} rich, or null. */
    public static BuiltAvatar relayed(long userId, boolean r15) {
        var relayed = RELAYED.get(new Key(userId, r15));
        return relayed == null ? null : relayed.built;
    }

    private static void enqueue(Key key, BuiltAvatar built, int score) {
        ATTEMPTED.put(key, score);
        ENCODING.add(key);
        int connection = session;
        try {
            WORKER.execute(() -> {
                byte[] bytes;
                try { bytes = BundleCodec.encode(built); }
                catch (Exception e) {
                    Minecraft.getInstance().execute(() -> { ENCODING.remove(key); if (connection == session) log("not sharing " + describe(key) + ": " + e.getMessage()); });
                    return;
                }
                Minecraft.getInstance().execute(() -> {
                    ENCODING.remove(key);
                    if (connection != session) return;
                    var pending = new Pending(key, bytes, score);
                    if (pending.hash.equals(UPLOADED.get(key))) return;
                    QUEUE.addLast(pending);
                });
            });
        } catch (RejectedExecutionException e) { ENCODING.remove(key); }
    }

    private static String describe(Key key) { return key.userId + (key.r15 ? " R15" : " R6"); }

    static boolean async(Runnable task) {
        try { WORKER.execute(task); return true; }
        catch (RejectedExecutionException e) { return false; }
    }

    static void queueClip(long asset, long owner, byte[] bytes) {
        QUEUE.addLast(new Pending(asset, owner, bytes));
    }

    static void devUploadClip(long asset, long owner, byte[] bytes, String announcedHash, int announcedSize, int announcedChunks, boolean burst) {
        var pending = new Pending(asset, owner, bytes);
        pending.burst = burst;
        pending.announcedHash = announcedHash;
        pending.announcedSize = announcedSize;
        pending.announcedChunks = announcedChunks;
        QUEUE.addLast(pending);
    }

    /** Dev probe: sends arbitrary bytes through the real upload path, announcing them as this user's avatar. */
    public static void devUpload(long userId, boolean r15, byte[] bytes, String announcedHash, int announcedSize, int announcedChunks, boolean burst) {
        var pending = new Pending(new Key(userId, r15), bytes, Integer.MAX_VALUE / 2);
        pending.burst = burst;
        pending.announcedHash = announcedHash;
        pending.announcedSize = announcedSize;
        pending.announcedChunks = announcedChunks;
        QUEUE.addLast(pending);
    }

    // ---- packets ----

    private static void offered(Offer payload) {
        if (payload.userId() <= 0 || (payload.rig() != 0 && payload.rig() != 1) || payload.size() < RelayLimits.MIN_WIRE || payload.size() > RelayLimits.MAX_WIRE || payload.score() < 0) return;
        var key = new Key(payload.userId(), payload.rig() == 1);
        String hash = HexFormat.of().formatHex(payload.hash());
        var offer = new Listing(key, hash, payload.size(), payload.score());
        var old = OFFERS.put(key, offer);
        if (old == null || !old.hash.equals(hash)) log("server offers " + describe(key) + " score " + offer.score + " size " + offer.size / 1024 + "KB");
        pollSoon = true;
    }

    private static void acknowledged(UploadAck payload) {
        String hash = HexFormat.of().formatHex(payload.hash());
        if (active == null || !(active.announcedHash == null ? active.hash : active.announcedHash).equals(hash)) return;
        int reason = payload.reason();
        if (reason == Reason.OK) { acked = true; sentChunks = 0; lastActivity = System.nanoTime(); return; }
        var done = active;
        active = null;
        acked = false;
        if (done.clip > 0) {
            boolean retry = retryable(reason) && ++done.attempts <= 3;
            ClipRelay.uploaded(done.clip, done.hash, reason, retry);
            if (retry) { done.retryAt = System.nanoTime() + retryDelay(reason); QUEUE.addFirst(done); }
            return;
        }
        if (reason == Reason.DONE) { UPLOADED.put(done.key, done.hash); log("shared " + describe(done.key) + " with the server"); return; }
        log("server did not take " + describe(done.key) + ": " + Reason.name(reason));
        if (retryable(reason) && ++done.attempts <= 3) { done.retryAt = System.nanoTime() + retryDelay(reason); QUEUE.addFirst(done); return; }
        UPLOADED.put(done.key, done.hash);
    }

    private static boolean retryable(int reason) { return reason == Reason.RATE || reason == Reason.BUSY || reason == Reason.UNAUTHORIZED; }
    private static long retryDelay(int reason) { return reason == Reason.UNAUTHORIZED ? 11_000_000_000L : 5_000_000_000L; }

    private static void received(Chunk payload) {
        String hash = HexFormat.of().formatHex(payload.hash());
        var download = DOWNLOADS.get(hash);
        if (download == null) return;
        int expected = download.next < download.count - 1 ? RelayLimits.CHUNK : download.offer.size - (download.count - 1) * RelayLimits.CHUNK;
        if (payload.index() != download.next || payload.count() != download.count || payload.data().length != expected) { drop(download, "chunk " + payload.index() + " out of order or the wrong size"); return; }
        System.arraycopy(payload.data(), 0, download.buffer, download.offset, expected);
        download.offset += expected;
        download.next++;
        download.activity = System.nanoTime();
        if (download.next < download.count) return;
        download.complete = true;
        int connection = session;
        var offer = download.offer;
        try {
            WORKER.execute(() -> {
                BuiltAvatar built = null;
                String error = null;
                int score = offer.score;
                try {
                    if (!BundleCodec.sha256(download.buffer).equals(offer.hash)) throw new IllegalStateException("hash mismatch");
                    var parsed = BundleCodec.parse(download.buffer);
                    var info = parsed.info();
                    if (info.userId() != offer.key.userId || (info.rig() == 1) != offer.key.r15) throw new IllegalStateException("bundle is for a different avatar");
                    score = info.score();
                    built = BundleCodec.build(parsed);
                } catch (Throwable t) { error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage(); }
                var result = built;
                String failure = error;
                int finalScore = score;
                Minecraft.getInstance().execute(() -> arrived(connection, offer, result, finalScore, failure));
            });
        } catch (RejectedExecutionException e) { DOWNLOADS.remove(offer.hash); BAD.add(offer.hash); }
    }

    private static void arrived(int connection, Listing offer, BuiltAvatar built, int score, String error) {
        DOWNLOADS.remove(offer.hash);
        if (connection != session) return;
        if (error != null || built == null) { BAD.add(offer.hash); log("refused the bundle for " + describe(offer.key) + ": " + error); return; }
        RELAYED.put(offer.key, new Relayed(offer.hash, score, built));
        ClipRelay.references(offer.key.userId, built.r15());
        log("received " + describe(offer.key) + " score " + score + " (" + offer.size / 1024 + "KB)");
        UsernameClient.relayed(offer.key.userId, offer.key.r15, built);
        com.roblocraft.luau.client.DescriptionAvatars.relayed(offer.key.userId, offer.key.r15, built);
    }

    private static void drop(Download download, String why) {
        DOWNLOADS.remove(download.offer.hash);
        if (++download.attempts >= 3) BAD.add(download.offer.hash);
        log("dropped a download for " + describe(download.offer.key) + ": " + why);
    }

    // ---- tick ----

    private static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        long now = System.nanoTime();
        for (var it = DOWNLOADS.values().iterator(); it.hasNext(); ) {
            var d = it.next();
            if (!d.complete && now - d.activity > 30_000_000_000L) { it.remove(); if (++d.attempts >= 3) BAD.add(d.offer.hash); log("download for " + describe(d.offer.key) + " stalled"); }
        }
        if (++ticks % 10 == 0 || pollSoon) { pollSoon = false; poll(); }
        ClipRelay.tick(now);
        upload(now);
    }

    private static void poll() {
        var visible = UsernameClient.visibleKeys();
        // a relayed avatar is large; keep it only while somebody wearing it is around
        long now = System.nanoTime();
        for (var key : visible) SEEN.put(key, now);
        RELAYED.keySet().removeIf(key -> now - SEEN.getOrDefault(key, now) > 60_000_000_000L);
        if (OFFERS.isEmpty() || !available()) return;
        for (var key : visible) {
            var offer = OFFERS.get(key);
            if (offer == null || BAD.contains(offer.hash) || DOWNLOADS.containsKey(offer.hash)) continue;
            var relayed = RELAYED.get(key);
            if (relayed != null && relayed.hash.equals(offer.hash)) continue;
            Integer local = LOCAL.get(key);
            if (local != null && offer.score <= local) continue;
            // a client with a key builds the same avatar itself; it only needs the relay when that build fails
            if (local == null && !UsernameClient.key().isEmpty() && !FAILED.contains(key)) continue;
            if (DOWNLOADS.size() >= 2) return;
            var download = new Download(offer);
            DOWNLOADS.put(offer.hash, download);
            ClientPlayNetworking.send(new Request(HexFormat.of().parseHex(offer.hash)));
            log("requesting " + describe(key) + " score " + offer.score + (local == null ? "" : " (own build " + local + ")"));
        }
    }

    private static void upload(long now) {
        if (active == null) {
            if (QUEUE.isEmpty() || !available()) return;
            var next = QUEUE.peekFirst();
            if (next.retryAt > now || now - lastBegin < RelayLimits.UPLOAD_GAP_NANOS + 100_000_000L) return;
            QUEUE.pollFirst();
            lastBegin = now;
            active = next;
            acked = false;
            sentChunks = 0;
            lastActivity = now;
            byte[] hash = HexFormat.of().parseHex(next.announcedHash == null ? next.hash : next.announcedHash);
            if (next.clip > 0) { ClientPlayNetworking.send(new ClipUploadBegin(next.clip, next.owner, hash, next.announcedSize >= 0 ? next.announcedSize : next.bytes.length, next.announcedChunks >= 0 ? next.announcedChunks : RelayLimits.chunks(next.bytes.length))); return; }
            ClientPlayNetworking.send(new UploadBegin(next.key.userId, next.key.r15 ? 1 : 0, hash, next.announcedSize >= 0 ? next.announcedSize : next.bytes.length, next.announcedChunks >= 0 ? next.announcedChunks : RelayLimits.chunks(next.bytes.length), next.score));
            return;
        }
        int total = RelayLimits.chunks(active.bytes.length);
        if (!acked) {
            if (now - lastActivity > 15_000_000_000L) {
                if (active.clip > 0) ClipRelay.uploaded(active.clip, active.hash, Reason.TIMEOUT, false);
                else { log("no answer from the server for " + describe(active.key)); UPLOADED.put(active.key, active.hash); }
                active = null;
            }
        } else if (sentChunks < total) {
            for (int i = 0; (active.burst || i < RelayLimits.UPLOAD_CHUNKS_PER_TICK) && sentChunks < total; i++) {
                int from = sentChunks * RelayLimits.CHUNK, to = Math.min(active.bytes.length, from + RelayLimits.CHUNK);
                ClientPlayNetworking.send(new UploadChunk(sentChunks++, Arrays.copyOfRange(active.bytes, from, to)));
            }
            lastActivity = now;
        } else if (now - lastActivity > 30_000_000_000L) {
            if (active.clip > 0) ClipRelay.uploaded(active.clip, active.hash, Reason.TIMEOUT, false);
            else UPLOADED.put(active.key, active.hash);
            active = null;
        }
    }

    // ---- probe ----

    public static String debug() {
        var sb = new StringBuilder("relay available=" + available() + " offers=" + OFFERS.size() + " local=" + LOCAL.size() + " relayed=" + RELAYED.size() + " downloads=" + DOWNLOADS.size() + " queued=" + QUEUE.size() + " uploading=" + (active != null) + " bad=" + BAD.size());
        sb.append(" | ").append(ClipRelay.debug());
        for (var e : OFFERS.entrySet()) sb.append(" | offer ").append(describe(e.getKey())).append(" score=").append(e.getValue().score).append(" local=").append(LOCAL.get(e.getKey())).append(" relayed=").append(RELAYED.containsKey(e.getKey()));
        return sb.toString();
    }
    public static List<String> recent() { return List.copyOf(LOG); }
}
