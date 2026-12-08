package com.roblocraft.roblox.relay;

import static com.roblocraft.roblox.relay.RelayPayloads.Reason;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.roblocraft.Roblocraft;
import com.roblocraft.roblox.UsernameState;
import com.roblocraft.roblox.relay.RelayPayloads.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Relays built avatars between clients. See RELAY.md for the whole design; in short: a client that built an avatar richer than what the server holds uploads it in chunks,
 * a worker validates it with {@link BundleCodec#parse} (nothing is trusted: hash, structure, limits), the server stores it by hash and offers it to everyone, and clients that
 * want it request it and receive it in paced chunks. Everything here runs on the server thread except the validation worker.
 */
public final class AvatarRelayServer {
    private AvatarRelayServer() {}

    private record Config(boolean enabled, boolean thirdParty, long maxDisk, long maxMemory) {}
    private static final long MB = 1024 * 1024;

    private static final class Upload {
        final long userId; final int rig; final String hash; final int size, chunks; final byte[] buffer; final boolean self; final int claimedScore; final long clipAsset;
        int next, offset, tickChunks; long activity = System.nanoTime(); boolean validating;
        Upload(long userId, int rig, String hash, int size, int chunks, boolean self, int claimedScore, long clipAsset) { this.userId = userId; this.rig = rig; this.hash = hash; this.size = size; this.chunks = chunks; this.buffer = new byte[size]; this.self = self; this.claimedScore = claimedScore; this.clipAsset = clipAsset; }
    }
    private static final class Transfer {
        final RelayStore.Entry entry; byte[] data; int next, count;
        Transfer(RelayStore.Entry entry) { this.entry = entry; }
    }
    private static final class Quota {
        long window = System.nanoTime(), uploaded, downloaded, lastBegin, bannedUntil; int strikes, clipUploads, wants, wantTick, wantsThisTick;
        final Set<RelayStore.Key> thirdParty = new HashSet<>();
        void roll(long now) { if (now - window > 3_600_000_000_000L) { window = now; uploaded = 0; downloaded = 0; clipUploads = 0; wants = 0; } }
    }

    private static Config config = new Config(true, true, 512 * MB, 64 * MB);
    private static RelayStore store;
    private static MinecraftServer current;
    private static ExecutorService validator;
    private static final Map<UUID, Upload> UPLOADS = new HashMap<>();
    private static final Map<UUID, Quota> QUOTAS = new HashMap<>();
    private static final Map<UUID, List<Transfer>> TRANSFERS = new HashMap<>();
    private static final Map<UUID, Set<Long>> WANTS = new HashMap<>();
    private static final Map<Long, Long> WANT_BROADCASTS = new HashMap<>();
    private static int validating, flushTick;

    public static void initialize() {
        PayloadTypeRegistry.playS2C().register(Offer.TYPE, Offer.CODEC);
        PayloadTypeRegistry.playS2C().register(UploadAck.TYPE, UploadAck.CODEC);
        PayloadTypeRegistry.playS2C().register(Chunk.TYPE, Chunk.CODEC);
        PayloadTypeRegistry.playS2C().register(ClipOffer.TYPE, ClipOffer.CODEC);
        PayloadTypeRegistry.playS2C().register(ClipWanted.TYPE, ClipWanted.CODEC);
        PayloadTypeRegistry.playC2S().register(ClipUploadBegin.TYPE, ClipUploadBegin.CODEC);
        PayloadTypeRegistry.playC2S().register(ClipWant.TYPE, ClipWant.CODEC);
        PayloadTypeRegistry.playC2S().register(UploadBegin.TYPE, UploadBegin.CODEC);
        PayloadTypeRegistry.playC2S().register(UploadChunk.TYPE, UploadChunk.CODEC);
        PayloadTypeRegistry.playC2S().register(Request.TYPE, Request.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(UploadBegin.TYPE, (payload, context) -> begin(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(UploadChunk.TYPE, (payload, context) -> chunk(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (payload, context) -> request(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(ClipUploadBegin.TYPE, (payload, context) -> beginClip(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(ClipWant.TYPE, (payload, context) -> want(context.player(), payload));
        ServerLifecycleEvents.SERVER_STARTED.register(AvatarRelayServer::start);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> stop());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (store == null) return;
            var ids = onlineIds(server);
            for (var entry : store.all()) if (!entry.key.isClip() && ids.contains(entry.key.userId())) send(handler.player, offer(entry));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.player.getUUID();
            UPLOADS.remove(id);
            TRANSFERS.remove(id);
            WANTS.remove(id);
        });
        ServerTickEvents.END_SERVER_TICK.register(AvatarRelayServer::tick);
    }

    // ---- lifecycle ----

    private static void start(MinecraftServer server) {
        config = loadConfig();
        current = server;
        UPLOADS.clear(); QUOTAS.clear(); TRANSFERS.clear(); WANTS.clear(); WANT_BROADCASTS.clear(); validating = 0;
        if (!config.enabled) { store = null; Roblocraft.LOGGER.info("[Relay] avatar relay disabled by config"); return; }
        try {
            store = new RelayStore(server.getWorldPath(LevelResource.ROOT).resolve("roblocraft").resolve("avatar-relay"), config.maxDisk, config.maxMemory);
            validator = Executors.newSingleThreadExecutor(r -> { var t = new Thread(r, "Roblocraft-relay-validate"); t.setDaemon(true); return t; });
            Roblocraft.LOGGER.info("[Relay] avatar relay ready: {} stored bundles, {} MB on disk, caps {} MB disk / {} MB memory, third-party uploads {}", store.count(), store.diskBytes() / MB, config.maxDisk / MB, config.maxMemory / MB, config.thirdParty ? "on" : "off");
        } catch (IOException e) {
            store = null;
            Roblocraft.LOGGER.warn("[Relay] avatar relay unavailable: could not open its store: {}", e.toString());
        }
    }

    private static void stop() {
        if (store != null) store.flush();
        if (validator != null) validator.shutdownNow();
        store = null; validator = null; current = null;
        UPLOADS.clear(); QUOTAS.clear(); TRANSFERS.clear(); WANTS.clear(); WANT_BROADCASTS.clear(); validating = 0;
    }

    /** config/roblocraft-relay.json: {"enabled":true,"thirdParty":true,"maxDiskMb":512,"maxMemoryMb":64}; absent keys keep their defaults. */
    private static Config loadConfig() {
        var path = FabricLoader.getInstance().getConfigDir().resolve("roblocraft-relay.json");
        boolean enabled = true, thirdParty = true;
        long disk = 512, memory = 64;
        try {
            if (Files.isRegularFile(path) && Files.size(path) < 4096) {
                JsonObject o = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                if (o.has("enabled")) enabled = o.get("enabled").getAsBoolean();
                if (o.has("thirdParty")) thirdParty = o.get("thirdParty").getAsBoolean();
                if (o.has("maxDiskMb")) disk = Math.clamp(o.get("maxDiskMb").getAsLong(), 32, 65536);
                if (o.has("maxMemoryMb")) memory = Math.clamp(o.get("maxMemoryMb").getAsLong(), 16, 4096);
            }
        } catch (IOException | RuntimeException e) {
            Roblocraft.LOGGER.warn("[Relay] could not read roblocraft-relay.json, using defaults: {}", e.toString());
        }
        return new Config(enabled, thirdParty, disk * MB, memory * MB);
    }

    // ---- helpers ----

    private static Quota quota(ServerPlayer player) { return QUOTAS.computeIfAbsent(player.getUUID(), id -> new Quota()); }
    private static long declared(ServerPlayer player) { return ((UsernameState) player).robloxUserId(); }
    private static Set<Long> onlineIds(MinecraftServer server) {
        var ids = new HashSet<Long>();
        for (var player : server.getPlayerList().getPlayers()) { long id = declared(player); if (id > 0) ids.add(id); }
        return ids;
    }
    private static Offer offer(RelayStore.Entry e) { return new Offer(e.key.userId(), e.key.rig(), HexFormat.of().parseHex(e.hash), e.size, e.score); }
    private static void send(ServerPlayer player, net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        if (ServerPlayNetworking.canSend(player, payload.type())) ServerPlayNetworking.send(player, payload);
    }
    private static void broadcast(MinecraftServer server, RelayStore.Entry entry) {
        var offer = offer(entry);
        for (var player : server.getPlayerList().getPlayers()) send(player, offer);
    }
    private static void ack(ServerPlayer player, byte[] hash, int reason) { send(player, new UploadAck(hash, reason)); }

    /** Called when a player's Roblox identity changes: everyone gets the stored bundles of the account now in use. */
    public static void identityChanged(ServerPlayer player) {
        if (store == null || player.getServer() == null) return;
        long id = declared(player);
        if (id <= 0) return;
        for (int rig = 0; rig < 2; rig++) {
            var entry = store.get(new RelayStore.Key(id, rig));
            if (entry != null) broadcast(player.getServer(), entry);
        }
    }

    private static void strike(ServerPlayer player, String why) {
        var quota = quota(player);
        Roblocraft.LOGGER.warn("[Relay] {} sent a bad upload: {}", player.getGameProfile().getName(), why);
        if (++quota.strikes >= RelayLimits.STRIKES) {
            quota.strikes = 0;
            quota.bannedUntil = System.nanoTime() + RelayLimits.STRIKE_BAN_NANOS;
            Roblocraft.LOGGER.warn("[Relay] uploads from {} paused for 10 minutes", player.getGameProfile().getName());
        }
    }

    // ---- upload ----

    private static Quota gate(ServerPlayer player, byte[] hashBytes, int size) {
        long now = System.nanoTime();
        var quota = quota(player);
        quota.roll(now);
        if (now < quota.bannedUntil) { ack(player, hashBytes, Reason.BANNED); return null; }
        if (now - quota.lastBegin < RelayLimits.UPLOAD_GAP_NANOS) { ack(player, hashBytes, Reason.RATE); return null; }
        quota.lastBegin = now;
        if (UPLOADS.containsKey(player.getUUID()) || UPLOADS.size() >= RelayLimits.MAX_ACTIVE_UPLOADS) { ack(player, hashBytes, Reason.BUSY); return null; }
        if (quota.uploaded + size > RelayLimits.UPLOAD_BYTES_PER_HOUR) { ack(player, hashBytes, Reason.QUOTA); return null; }
        return quota;
    }

    private static void begin(ServerPlayer player, UploadBegin p) {
        byte[] hashBytes = p.hash();
        if (store == null) { ack(player, hashBytes, Reason.DISABLED); return; }
        String hash = HexFormat.of().formatHex(hashBytes);
        if (p.userId() <= 0 || (p.rig() != 0 && p.rig() != 1) || p.size() < RelayLimits.MIN_WIRE || p.size() > RelayLimits.MAX_WIRE || p.chunks() != RelayLimits.chunks(p.size())) { ack(player, hashBytes, Reason.BAD_REQUEST); return; }
        var quota = gate(player, hashBytes, p.size());
        if (quota == null) return;
        long own = declared(player);
        boolean self = own == p.userId();
        var key = new RelayStore.Key(p.userId(), p.rig());
        if (!self) {
            if (!config.thirdParty) { ack(player, hashBytes, Reason.THIRD_PARTY_OFF); return; }
            if (!onlineIds(player.getServer()).contains(p.userId())) { ack(player, hashBytes, Reason.UNAUTHORIZED); return; }
            if (quota.thirdParty.size() >= RelayLimits.THIRD_PARTY_KEYS_PER_PLAYER && !quota.thirdParty.contains(key)) { ack(player, hashBytes, Reason.QUOTA); return; }
        }
        int verdict = wanted(store.get(key), hash, p.score(), self, player.getUUID());
        if (verdict != Reason.OK) { ack(player, hashBytes, verdict); return; }
        quota.uploaded += p.size();
        UPLOADS.put(player.getUUID(), new Upload(p.userId(), p.rig(), hash, p.size(), p.chunks(), self, p.score(), 0));
        ack(player, hashBytes, Reason.OK);
    }

    private static void beginClip(ServerPlayer player, ClipUploadBegin p) {
        byte[] hashBytes = p.hash();
        if (store == null) { ack(player, hashBytes, Reason.DISABLED); return; }
        String hash = HexFormat.of().formatHex(hashBytes);
        if (p.assetId() <= 0 || p.ownerId() <= 0 || p.size() < RelayLimits.MIN_WIRE || p.size() > RelayLimits.CLIP_MAX_WIRE || p.chunks() != RelayLimits.chunks(p.size())) { ack(player, hashBytes, Reason.BAD_REQUEST); return; }
        var quota = gate(player, hashBytes, p.size());
        if (quota == null) return;
        var existing = store.get(RelayStore.Key.clip(p.assetId()));
        if (existing != null && existing.hash.equals(hash)) { ack(player, hashBytes, Reason.HAVE); return; }
        boolean self = declared(player) == p.ownerId();
        if (!self) {
            if (!config.thirdParty) { ack(player, hashBytes, Reason.THIRD_PARTY_OFF); return; }
            if (!onlineIds(player.getServer()).contains(p.ownerId())) { ack(player, hashBytes, Reason.UNAUTHORIZED); return; }
        }
        if (quota.clipUploads >= RelayLimits.CLIP_UPLOADS_PER_HOUR) { ack(player, hashBytes, Reason.QUOTA); return; }
        int verdict = wantedClip(existing, hash, self);
        if (verdict != Reason.OK) { ack(player, hashBytes, verdict); return; }
        quota.uploaded += p.size();
        quota.clipUploads++;
        UPLOADS.put(player.getUUID(), new Upload(p.ownerId(), RelayStore.CLIP, hash, p.size(), p.chunks(), self, 0, p.assetId()));
        ack(player, hashBytes, Reason.OK);
    }

    private static int wantedClip(RelayStore.Entry existing, String hash, boolean self) {
        if (existing == null) return Reason.OK;
        if (existing.hash.equals(hash)) return Reason.HAVE;
        if (System.currentTimeMillis() - existing.time > RelayLimits.REPLACE_AFTER_MILLIS) return Reason.OK;
        return self && !existing.self ? Reason.OK : Reason.NOT_BETTER;
    }

    /**
     * Whether a bundle of this score may replace what the server holds for its key. The owner's own upload outranks anything built for them by others;
     * an owner or a keyed helper replaces their own older bundle or a poorer one; stored bundles older than {@link RelayLimits#REPLACE_AFTER_MILLIS} are replaceable by any valid upload.
     */
    private static int wanted(RelayStore.Entry existing, String hash, int score, boolean self, UUID uploader) {
        if (existing == null) return Reason.OK;
        if (existing.hash.equals(hash)) return Reason.HAVE;
        if (System.currentTimeMillis() - existing.time > RelayLimits.REPLACE_AFTER_MILLIS) return Reason.OK;
        if (self) return !existing.self || existing.uploader.equals(uploader) || score > existing.score ? Reason.OK : Reason.NOT_BETTER;
        return !existing.self && score > existing.score ? Reason.OK : Reason.NOT_BETTER;
    }

    private static void chunk(ServerPlayer player, UploadChunk p) {
        var upload = UPLOADS.get(player.getUUID());
        if (upload == null || upload.validating) return;
        byte[] hashBytes = HexFormat.of().parseHex(upload.hash);
        int expected = upload.next < upload.chunks - 1 ? RelayLimits.CHUNK : upload.size - (upload.chunks - 1) * RelayLimits.CHUNK;
        if (++upload.tickChunks > RelayLimits.MAX_UPLOAD_CHUNKS_PER_TICK) { abort(player, upload, Reason.RATE, "too many chunks per tick"); return; }
        if (p.index() != upload.next || p.data().length != expected) { abort(player, upload, Reason.BAD_REQUEST, "chunk " + p.index() + " out of order or of the wrong size"); return; }
        System.arraycopy(p.data(), 0, upload.buffer, upload.offset, expected);
        upload.offset += expected;
        upload.next++;
        upload.activity = System.nanoTime();
        if (upload.next < upload.chunks) return;
        upload.validating = true;
        validating++;
        var server = player.getServer();
        UUID uploader = player.getUUID();
        String name = player.getGameProfile().getName();
        var worker = validator;
        if (worker == null) { abort(player, upload, Reason.DISABLED, "relay stopped"); return; }
        worker.execute(() -> {
            BundleCodec.Parsed parsed = null;
            ClipCodec.Info clipInfo = null;
            String error = null;
            try {
                if (!BundleCodec.sha256(upload.buffer).equals(upload.hash)) throw new BundleException("Hash does not match the bundle");
                if (upload.clipAsset > 0) clipInfo = ClipCodec.validate(upload.buffer);
                else {
                    parsed = BundleCodec.parse(upload.buffer);
                    var info = parsed.info();
                    if (info.userId() != upload.userId || info.rig() != upload.rig) throw new BundleException("Bundle is for a different avatar than announced");
                }
                store.write(upload.hash, upload.buffer);
            } catch (BundleException e) {
                error = e.getMessage();
            } catch (Throwable t) {
                error = "validation failed: " + t.getClass().getSimpleName();
            }
            var result = parsed;
            var clipResult = clipInfo;
            String failure = error;
            server.execute(() -> finish(server, uploader, name, upload, result, clipResult, failure, hashBytes));
        });
    }

    private static void finish(MinecraftServer server, UUID uploader, String name, Upload upload, BundleCodec.Parsed parsed, ClipCodec.Info clip, String error, byte[] hashBytes) {
        validating = Math.max(0, validating - 1);
        UPLOADS.remove(uploader, upload);
        var player = server.getPlayerList().getPlayer(uploader);
        if (store == null) return;
        if (error != null) {
            Roblocraft.LOGGER.warn("[Relay] rejected {} from {} for {} {}: {}", upload.clipAsset > 0 ? "animation clip" : "avatar bundle", name, upload.clipAsset > 0 ? "asset" : "user", upload.clipAsset > 0 ? upload.clipAsset : upload.userId, error);
            if (player != null) { strike(player, error); ack(player, hashBytes, Reason.INVALID); }
            return;
        }
        if (upload.clipAsset > 0) { finishClip(server, uploader, name, upload, clip, player, hashBytes); return; }
        var key = new RelayStore.Key(upload.userId, upload.rig);
        var info = parsed.info();
        int verdict = wanted(store.get(key), upload.hash, info.score(), upload.self, uploader);
        if (verdict != Reason.OK) {
            if (store.byHash(upload.hash) == null) store.delete(upload.hash);
            if (player != null) ack(player, hashBytes, verdict);
            return;
        }
        var entry = store.add(key, upload.hash, upload.buffer, info.score(), info.tier(), uploader, upload.self, System.currentTimeMillis());
        if (!upload.self && player != null) quota(player).thirdParty.add(key);
        Roblocraft.LOGGER.info("[Relay] stored avatar bundle user={} rig={} score={} size={}KB from {} ({})", upload.userId, upload.rig == 1 ? "R15" : "R6", info.score(), upload.size / 1024, name, upload.self ? "own avatar" : "built for another player");
        if (onlineIds(server).contains(upload.userId)) broadcast(server, entry);
        if (player != null) ack(player, hashBytes, Reason.DONE);
    }

    private static void finishClip(MinecraftServer server, UUID uploader, String name, Upload upload, ClipCodec.Info info, ServerPlayer player, byte[] hashBytes) {
        var key = RelayStore.Key.clip(upload.clipAsset);
        int verdict = wantedClip(store.get(key), upload.hash, upload.self);
        if (verdict != Reason.OK) {
            if (store.byHash(upload.hash) == null) store.delete(upload.hash);
            if (player != null) ack(player, hashBytes, verdict);
            return;
        }
        var entry = store.add(key, upload.hash, upload.buffer, 0, 0, uploader, upload.self, System.currentTimeMillis());
        Roblocraft.LOGGER.info("[Relay] stored animation clip asset={} keys={} joints={} faces={} length={}s size={}KB from {} ({})", upload.clipAsset, info.keys(), info.joints(), info.faces(), info.length(), upload.size / 1024, name, upload.self ? "own avatar" : "built for another player");
        var offer = new ClipOffer(upload.clipAsset, HexFormat.of().parseHex(entry.hash), entry.size);
        for (var it = WANTS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (!e.getValue().remove(upload.clipAsset)) continue;
            var wanter = server.getPlayerList().getPlayer(e.getKey());
            if (wanter != null) send(wanter, offer);
            if (e.getValue().isEmpty()) it.remove();
        }
        if (player != null) ack(player, hashBytes, Reason.DONE);
    }

    private static void want(ServerPlayer player, ClipWant p) {
        if (store == null || p.assetId() <= 0) return;
        long now = System.nanoTime();
        var quota = quota(player);
        quota.roll(now);
        int tick = player.getServer().getTickCount();
        if (quota.wantTick != tick) { quota.wantTick = tick; quota.wantsThisTick = 0; }
        if (++quota.wantsThisTick > RelayLimits.WANTS_PER_TICK || ++quota.wants > RelayLimits.WANTS_PER_HOUR) return;
        var entry = store.get(RelayStore.Key.clip(p.assetId()));
        if (entry != null) { send(player, new ClipOffer(p.assetId(), HexFormat.of().parseHex(entry.hash), entry.size)); return; }
        var wanted = WANTS.computeIfAbsent(player.getUUID(), id -> new HashSet<>());
        if (wanted.size() >= RelayLimits.MAX_PENDING_WANTS && !wanted.contains(p.assetId())) return;
        wanted.add(p.assetId());
        Long last = WANT_BROADCASTS.get(p.assetId());
        if (last != null && now - last < RelayLimits.WANT_BROADCAST_NANOS) return;
        if (WANT_BROADCASTS.size() >= RelayLimits.MAX_WANT_COOLDOWNS) WANT_BROADCASTS.values().removeIf(t -> now - t > RelayLimits.WANT_BROADCAST_NANOS);
        if (WANT_BROADCASTS.size() >= RelayLimits.MAX_WANT_COOLDOWNS) return;
        WANT_BROADCASTS.put(p.assetId(), now);
        var message = new ClipWanted(p.assetId());
        for (var other : player.getServer().getPlayerList().getPlayers()) if (other != player) send(other, message);
    }

    private static void abort(ServerPlayer player, Upload upload, int reason, String why) {
        UPLOADS.remove(player.getUUID(), upload);
        ack(player, HexFormat.of().parseHex(upload.hash), reason);
        if (reason != Reason.TIMEOUT && reason != Reason.DISABLED) strike(player, why);
    }

    // ---- download ----

    private static void request(ServerPlayer player, Request p) {
        if (store == null) return;
        var entry = store.byHash(HexFormat.of().formatHex(p.hash()));
        if (entry == null || (!entry.key.isClip() && !onlineIds(player.getServer()).contains(entry.key.userId()))) return;
        var list = TRANSFERS.computeIfAbsent(player.getUUID(), id -> new ArrayList<>());
        if (list.size() >= RelayLimits.MAX_DOWNLOADS_PER_PLAYER) return;
        for (var t : list) if (t.entry == entry) return;
        var quota = quota(player);
        quota.roll(System.nanoTime());
        if (quota.downloaded + entry.size > RelayLimits.DOWNLOAD_BYTES_PER_HOUR) return;
        quota.downloaded += entry.size;
        list.add(new Transfer(entry));
    }

    private static void tick(MinecraftServer server) {
        if (store == null) return;
        long now = System.nanoTime();
        for (var it = UPLOADS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            var upload = e.getValue();
            upload.tickChunks = 0;
            if (!upload.validating && now - upload.activity > RelayLimits.UPLOAD_STALL_NANOS) {
                it.remove();
                var player = server.getPlayerList().getPlayer(e.getKey());
                if (player != null) ack(player, HexFormat.of().parseHex(upload.hash), Reason.TIMEOUT);
            }
        }
        for (var it = TRANSFERS.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            var player = server.getPlayerList().getPlayer(e.getKey());
            var list = e.getValue();
            if (player == null || list.isEmpty()) { it.remove(); continue; }
            var transfer = list.get(0);
            if (transfer.data == null) {
                transfer.data = store.read(transfer.entry, System.currentTimeMillis());
                if (transfer.data == null) { list.remove(0); continue; }
                transfer.count = RelayLimits.chunks(transfer.data.length);
            }
            byte[] hash = HexFormat.of().parseHex(transfer.entry.hash);
            for (int i = 0; i < RelayLimits.DOWNLOAD_CHUNKS_PER_TICK && transfer.next < transfer.count; i++) {
                int from = transfer.next * RelayLimits.CHUNK, to = Math.min(transfer.data.length, from + RelayLimits.CHUNK);
                send(player, new Chunk(hash, transfer.next++, transfer.count, Arrays.copyOfRange(transfer.data, from, to)));
            }
            if (transfer.next >= transfer.count) list.remove(0);
        }
        if (++flushTick >= 600) {
            flushTick = 0;
            store.flush();
            QUOTAS.values().removeIf(q -> now - q.window > 7_200_000_000_000L && now > q.bannedUntil);
            WANT_BROADCASTS.values().removeIf(t -> now - t > RelayLimits.WANT_BROADCAST_NANOS);
        }
    }

    /** Status for the dev probe and logs. */
    public static String status() {
        return store == null ? "relay off" : "bundles=" + store.count() + " disk=" + store.diskBytes() / 1024 + "KB memory=" + store.memoryBytes() / 1024 + "KB uploads=" + UPLOADS.size() + " validating=" + validating;
    }
}
