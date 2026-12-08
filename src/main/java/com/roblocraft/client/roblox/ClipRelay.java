package com.roblocraft.client.roblox;

import com.roblocraft.client.avatar.AnimationSets;
import com.roblocraft.client.avatar.RigClip;
import com.roblocraft.roblox.R15Data;
import com.roblocraft.roblox.relay.BundleCodec;
import com.roblocraft.roblox.relay.ClipCodec;
import com.roblocraft.roblox.relay.RelayLimits;
import com.roblocraft.roblox.relay.RelayPayloads.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import java.util.*;

public final class ClipRelay {
    private ClipRelay() {}

    private record Ref(long userId, boolean emote) {}
    private record Offer(String hash, int size) {}
    private record Held(String hash, RigClip clip) {}
    private static final class Download {
        final long asset; final Offer offer; final byte[] buffer; final int count; boolean complete; int next, offset; long activity = System.nanoTime();
        Download(long asset, Offer offer) { this.asset = asset; this.offer = offer; buffer = new byte[offer.size]; count = RelayLimits.chunks(offer.size); }
    }

    private static final Set<Long> DEFAULT_IDS = defaultIds();
    private static final int MAX_REFS = 4096;
    private static final Map<Long, Ref> REFS = new HashMap<>();
    private static final Map<Long, Long> WANTS = new HashMap<>();
    private static final Map<Long, Offer> OFFERS = new HashMap<>();
    private static final Map<String, Download> DOWNLOADS = new HashMap<>();
    private static final Map<String, Integer> ATTEMPTS = new HashMap<>();
    private static final Set<String> BAD = new HashSet<>();
    private static final Set<Long> SHARE = new HashSet<>();
    private static final Map<Long, String> SHARED = new HashMap<>();
    private static final Set<Long> ENCODING = new HashSet<>();
    private static final LinkedHashMap<Long, Held> CLIPS = new LinkedHashMap<>(16, .75f, true);
    private static int session, ticks;
    private static boolean pollSoon;

    private static Set<Long> defaultIds() {
        var ids = new HashSet<Long>();
        for (var list : AnimationSets.DEFAULTS.values()) for (var entry : list) ids.add(entry.id());
        return Set.copyOf(ids);
    }

    static boolean isDefault(long asset) { return DEFAULT_IDS.contains(asset); }

    public static void reset() {
        session++;
        REFS.clear(); WANTS.clear(); OFFERS.clear(); DOWNLOADS.clear(); ATTEMPTS.clear(); BAD.clear(); SHARE.clear(); SHARED.clear(); ENCODING.clear(); CLIPS.clear();
        pollSoon = false;
    }

    public static void references(long userId, R15Data data) {
        if (data == null) return;
        for (var list : data.animations().values()) for (var entry : list) reference(entry.id(), userId, false);
        for (var emote : data.emotes()) reference(emote.assetId(), userId, true);
        if (data.mood() > 0) reference(data.mood(), userId, false);
    }

    private static void reference(long asset, long userId, boolean emote) {
        if (asset <= 0 || DEFAULT_IDS.contains(asset)) return;
        var old = REFS.get(asset);
        if (old == null && REFS.size() >= MAX_REFS) return;
        if (old == null || (emote && !old.emote)) REFS.put(asset, new Ref(userId, emote));
        if (emote && UsernameClient.keyed()) {
            var clip = AnimationStore.INSTANCE.peek(asset);
            if (clip != null) share(asset, clip);
        }
    }

    public static RigClip fallback(long asset) {
        if (!RelayClient.available()) return null;
        var held = CLIPS.get(asset);
        if (held != null) return held.clip;
        want(asset);
        return null;
    }

    public static boolean pending(long asset) {
        if (!RelayClient.available()) return false;
        if (CLIPS.containsKey(asset)) return true;
        want(asset);
        Long at = WANTS.get(asset);
        if (at == null) return false;
        var offer = OFFERS.get(asset);
        if (offer != null && !BAD.contains(offer.hash)) return true;
        return System.nanoTime() - at < RelayLimits.CLIP_WAIT_NANOS;
    }

    private static void want(long asset) {
        long now = System.nanoTime();
        Long at = WANTS.get(asset);
        if (at != null && now - at < RelayLimits.CLIP_RETRY_NANOS) return;
        if (at == null && WANTS.size() >= RelayLimits.MAX_CLIENT_WANTS) return;
        WANTS.put(asset, now);
        ClientPlayNetworking.send(new ClipWant(asset));
        RelayClient.log("asking the server for animation clip " + asset);
    }

    public static void wanted(ClipWanted payload) {
        long asset = payload.assetId();
        if (!RelayClient.available() || !UsernameClient.keyed() || asset <= 0 || !REFS.containsKey(asset) || SHARED.containsKey(asset)) return;
        var clip = AnimationStore.INSTANCE.own(asset);
        if (clip != null) { share(asset, clip); return; }
        if (SHARE.size() < RelayLimits.MAX_CLIENT_WANTS) SHARE.add(asset);
    }

    static void fetched(long asset, RigClip clip) {
        boolean asked = SHARE.remove(asset);
        var ref = REFS.get(asset);
        if (ref != null && (ref.emote || asked)) share(asset, clip);
    }

    private static void share(long asset, RigClip clip) {
        var ref = REFS.get(asset);
        if (ref == null || SHARED.containsKey(asset) || ENCODING.contains(asset) || !UsernameClient.keyed() || !RelayClient.available()) return;
        long owner = ref.userId;
        int connection = session;
        ENCODING.add(asset);
        boolean queued = RelayClient.async(() -> {
            byte[] bytes = null;
            String error = null;
            try { bytes = ClipCodec.encode(clip); }
            catch (Exception e) { error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); }
            var result = bytes;
            String failure = error;
            Minecraft.getInstance().execute(() -> {
                if (connection != session) return;
                ENCODING.remove(asset);
                if (failure != null) { SHARED.put(asset, ""); RelayClient.log("not sharing animation clip " + asset + ": " + failure); return; }
                SHARED.put(asset, BundleCodec.sha256(result));
                RelayClient.queueClip(asset, owner, result);
            });
        });
        if (!queued) ENCODING.remove(asset);
    }

    static void uploaded(long asset, String hash, int reason, boolean retry) {
        if (retry) return;
        RelayClient.log((reason == Reason.DONE || reason == Reason.HAVE ? "shared animation clip " + asset + " with the server (" + Reason.name(reason) + ")" : "server did not take animation clip " + asset + ": " + Reason.name(reason)));
        if (reason == Reason.TIMEOUT || reason == Reason.BUSY || reason == Reason.RATE) SHARED.remove(asset);
    }

    public static void offered(ClipOffer payload) {
        if (payload.assetId() <= 0 || payload.size() < RelayLimits.MIN_WIRE || payload.size() > RelayLimits.CLIP_MAX_WIRE) return;
        String hash = HexFormat.of().formatHex(payload.hash());
        var old = OFFERS.put(payload.assetId(), new Offer(hash, payload.size()));
        if (old == null || !old.hash.equals(hash)) RelayClient.log("server offers animation clip " + payload.assetId() + " (" + payload.size() / 1024 + "KB)");
        pollSoon = true;
    }

    public static boolean chunk(Chunk payload) {
        String hash = HexFormat.of().formatHex(payload.hash());
        var download = DOWNLOADS.get(hash);
        if (download == null) return false;
        int expected = download.next < download.count - 1 ? RelayLimits.CHUNK : download.offer.size - (download.count - 1) * RelayLimits.CHUNK;
        if (payload.index() != download.next || payload.count() != download.count || payload.data().length != expected) { drop(download, "chunk " + payload.index() + " out of order or the wrong size"); return true; }
        System.arraycopy(payload.data(), 0, download.buffer, download.offset, expected);
        download.offset += expected;
        download.next++;
        download.activity = System.nanoTime();
        if (download.next < download.count) return true;
        download.complete = true;
        int connection = session;
        boolean queued = RelayClient.async(() -> {
            RigClip clip = null;
            String error = null;
            try {
                if (!BundleCodec.sha256(download.buffer).equals(download.offer.hash)) throw new IllegalStateException("hash mismatch");
                clip = ClipCodec.parse(download.buffer);
            } catch (Throwable t) { error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage(); }
            var result = clip;
            String failure = error;
            Minecraft.getInstance().execute(() -> arrived(connection, download, result, failure));
        });
        if (!queued) { DOWNLOADS.remove(hash); BAD.add(hash); }
        return true;
    }

    private static void arrived(int connection, Download download, RigClip clip, String error) {
        DOWNLOADS.remove(download.offer.hash);
        if (connection != session) return;
        if (error != null || clip == null) { BAD.add(download.offer.hash); RelayClient.log("refused the animation clip " + download.asset + ": " + error); return; }
        CLIPS.put(download.asset, new Held(download.offer.hash, clip));
        while (CLIPS.size() > RelayLimits.MAX_HELD_CLIPS) { var it = CLIPS.keySet().iterator(); it.next(); it.remove(); }
        RelayClient.log("received animation clip " + download.asset + " (" + download.offer.size / 1024 + "KB, " + clip.parts().size() + " joints, " + clip.faceControls().size() + " face controls)");
    }

    private static void drop(Download download, String why) {
        DOWNLOADS.remove(download.offer.hash);
        if (ATTEMPTS.merge(download.offer.hash, 1, Integer::sum) >= 3) BAD.add(download.offer.hash);
        RelayClient.log("dropped a download for animation clip " + download.asset + ": " + why);
    }

    static void tick(long now) {
        for (var it = DOWNLOADS.values().iterator(); it.hasNext(); ) {
            var d = it.next();
            if (!d.complete && now - d.activity > 30_000_000_000L) {
                it.remove();
                if (ATTEMPTS.merge(d.offer.hash, 1, Integer::sum) >= 3) BAD.add(d.offer.hash);
                RelayClient.log("download for animation clip " + d.asset + " stalled");
            }
        }
        if (!pollSoon && ++ticks % 10 != 0) return;
        pollSoon = false;
        if (OFFERS.isEmpty() || WANTS.isEmpty() || !RelayClient.available()) return;
        for (var e : OFFERS.entrySet()) {
            long asset = e.getKey();
            var offer = e.getValue();
            if (!WANTS.containsKey(asset) || BAD.contains(offer.hash) || DOWNLOADS.containsKey(offer.hash)) continue;
            var held = CLIPS.get(asset);
            if (held != null && held.hash.equals(offer.hash)) continue;
            if (AnimationStore.INSTANCE.peek(asset) != null) continue;
            if (DOWNLOADS.size() >= 2) return;
            DOWNLOADS.put(offer.hash, new Download(asset, offer));
            ClientPlayNetworking.send(new Request(HexFormat.of().parseHex(offer.hash)));
            RelayClient.log("requesting animation clip " + asset);
        }
    }

    static String debug() {
        return "clips held=" + CLIPS.size() + " wants=" + WANTS.size() + " offers=" + OFFERS.size() + " downloads=" + DOWNLOADS.size() + " shared=" + SHARED.size() + " refs=" + REFS.size() + " bad=" + BAD.size();
    }
}
