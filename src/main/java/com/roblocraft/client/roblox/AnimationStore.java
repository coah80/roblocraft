package com.roblocraft.client.roblox;

import com.roblocraft.client.avatar.AnimationSets;
import com.roblocraft.client.avatar.R15Rig;
import com.roblocraft.client.avatar.RigClip;
import com.roblocraft.roblox.AvatarHttp;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** Loads R15 animation assets off the render thread (cached on disk like every avatar asset) and hands parsed clips to animators. */
public final class AnimationStore implements AnimationSets.ClipSource {
    public static final AnimationStore INSTANCE = new AnimationStore();
    private static final long RETRY_NANOS = 30_000_000_000L;
    private record Load(CompletableFuture<RigClip> future, long started, boolean permanent) {}
    private final Map<Long, Load> loads = new ConcurrentHashMap<>();

    private Load load(long id) {
        Load load = loads.get(id);
        if (load == null) {
            var future = new CompletableFuture<RigClip>();
            load = new Load(future, System.nanoTime(), false);
            if (loads.putIfAbsent(id, load) != null) return load(id);
            start(id, future);
        }
        return load;
    }

    @Override public RigClip clip(long id) {
        Load load = load(id);
        if (!load.future.isDone()) return null;
        if (load.future.isCompletedExceptionally()) {
            RigClip relayed = ClipRelay.fallback(id);
            if (relayed != null) return relayed;
            if (!permanent(load) && System.nanoTime() - load.started > RETRY_NANOS) loads.remove(id, load);
            return null;
        }
        return load.future.getNow(null);
    }

    public RigClip own(long id) {
        Load load = load(id);
        return load.future.isDone() && !load.future.isCompletedExceptionally() ? load.future.getNow(null) : null;
    }

    public RigClip peek(long id) {
        Load load = loads.get(id);
        return load != null && load.future.isDone() && !load.future.isCompletedExceptionally() ? load.future.getNow(null) : null;
    }

    @Override public boolean failed(long id) {
        Load load = loads.get(id);
        return load != null && load.future.isCompletedExceptionally() && permanent(load) && !ClipRelay.pending(id);
    }

    private static boolean relayable(Throwable error) {
        if (error == null) return false;
        Throwable cause = error instanceof java.util.concurrent.CompletionException && error.getCause() != null ? error.getCause() : error;
        return cause instanceof AvatarHttp.HttpError http && (http.status == 401 || http.status == 403);
    }

    private static boolean permanent(Load load) {
        try { load.future.getNow(null); return false; }
        catch (java.util.concurrent.CompletionException | java.util.concurrent.CancellationException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            if (cause instanceof AvatarHttp.HttpError http) return http.status == 400 || http.status == 401 || http.status == 403 || http.status == 404;
            return cause instanceof IOException io && io.getMessage() != null && (io.getMessage().startsWith("Not an R15") || io.getMessage().startsWith("Not an animation") || io.getMessage().startsWith("KeyframeSequence") || io.getMessage().startsWith("CurveAnimation") || io.getMessage().startsWith("Invalid") || io.getMessage().startsWith("Model"));
        }
    }

    private static final boolean DENY_CUSTOM = Boolean.getBoolean("roblocraft.clips.denycustom") && net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment();

    private void start(long id, CompletableFuture<RigClip> future) {
        future.whenComplete((clip, error) -> {
            if (relayable(error)) Minecraft.getInstance().execute(() -> ClipRelay.fallback(id));
        });
        if (DENY_CUSTOM && !ClipRelay.isDefault(id)) {
            future.completeExceptionally(new AvatarHttp.HttpError(403));
            return;
        }
        String scenario = System.getProperty("roblocraft.autotest.scenario", "");
        if (Boolean.getBoolean("roblocraft.autotest") && !scenario.equals("robloxuser") && !scenario.equals("r15capture") && !scenario.equals("fixcapture") && !scenario.equals("avatarsweep")) {
            future.completeExceptionally(new IOException("Offline autotest"));
            return;
        }
        try {
            UsernameClient.animationExecutor().execute(() -> {
                try {
                    RigClip clip = UsernameClient.pipeline().animation(id);
                    boolean r15 = false;
                    for (String part : clip.parts()) if (R15Rig.index(part) >= 0) r15 = true;
                    if (!r15 && !clip.hasFace() && !clip.isEmpty()) throw new IOException("Not an R15 animation");
                    future.complete(clip);
                    Minecraft.getInstance().execute(() -> ClipRelay.fetched(id, clip));
                } catch (IOException | RuntimeException e) { com.roblocraft.Roblocraft.LOGGER.warn("[Roblocraft] animation {} failed: {}", id, e.toString()); future.completeExceptionally(e); }
            });
        } catch (RuntimeException e) { future.completeExceptionally(new IOException("Animation queue is full")); }
    }
}
