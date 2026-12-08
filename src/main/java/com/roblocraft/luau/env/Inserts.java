package com.roblocraft.luau.env;

import com.google.gson.JsonParser;
import com.roblocraft.roblox.AvatarCache;
import com.roblocraft.roblox.AvatarHttp;
import com.roblocraft.roblox.RbxModel;
import com.roblocraft.luau.vm.LuaState;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;

final class Inserts {
    private Inserts() {}

    static final int MAX_INFLIGHT = 4;
    static final int MAX_ASSETS = 64;
    static final long MAX_CACHE = 32L * 1024 * 1024;

    static final class State {
        final LinkedHashMap<Long, Loaded> parsed = new LinkedHashMap<>();
        final LinkedHashMap<Long, String> failures = new LinkedHashMap<>();
        int inflight;
        long cacheBytes;

        void clear() {
            parsed.clear();
            failures.clear();
            cacheBytes = 0;
        }
    }

    record Loaded(List<RbxModel.Node> nodes, boolean xml, long bytes, String error) {}

    static String reason(RbxEnv env,long id){return env.inserts.failures.getOrDefault(id,"Unable to load asset");}

    static void register(RbxEnv env) {
        ClassDesc c = env.register(new ClassDesc("InsertService", env.cls("Instance"), false, true, e -> new ServiceInstance(e, e.cls("InsertService"))));
        c.yielding("LoadAsset", Inserts::loadAsset);
        c.yielding("LoadAssetVersion", (e, s, a) -> {
            PlatformServices.int64(a, 1);
            if (e.client) throw a.fail("InsertService cannot be used to load assets from the client");
            throw a.fail("Get Assets by AssetVersionId is deprecated. Please use Get Assets by Asset VersionNumber.");
        });
        c.yielding("GetLatestAssetVersionAsync", (e, s, a) -> {
            long id = PlatformServices.int64(a, 1);
            return PlatformServices.remoteTable(e, a, "https://economy.roblox.com/v2/assets/" + id + "/details", json -> 1.0, () -> 1.0, code -> "InsertService getLatestAssetVersion : Request Failed because HTTP " + code);
        });
    }

    static int loadAsset(RbxEnv env, Instance self, Args a) {
        double value = PlatformServices.int64(a, 1);
        if (env.client) throw a.fail("InsertService cannot be used to load assets from the client");
        long id = (long) value;
        if (!Double.isFinite(value) || id <= 0 || value != id) throw a.fail("Unable to load asset");
        LuaState thread = a.L;
        if (thread.lua_isyieldable() == 0) throw a.fail("attempt to yield across metamethod/C-call boundary");
        if (!request(env, id, loaded -> {
            if (loaded == null) env.scheduler.resumeError(thread, "Asset does not exist".equals(reason(env,id)) ? "Request asset was not found" : "InsertService cannot load the asset: "+reason(env,id));
            else realize(env, thread, loaded);
        })) env.post(() -> env.scheduler.resumeError(thread, "InsertService cannot load the asset"));
        return thread.lua_yield(0);
    }

    static boolean request(RbxEnv env, long id, java.util.function.Consumer<Loaded> done) {
        State state = env.inserts;
        if (state.inflight >= MAX_INFLIGHT || env.modelJobs.size() >= ModelFiles.MAX_RUNTIME) {
            return false;
        }
        state.inflight++;
        Loaded have = state.parsed.get(id);
        if (have != null) {
            env.post(() -> done.accept(have));
            return true;
        }
        CompletableFuture.supplyAsync(() -> loadParsed(env, id)).whenComplete((loaded, err) -> env.post(() -> {
            if (err != null || loaded == null || loaded.error != null) {
                if(state.failures.size()>=MAX_ASSETS)state.failures.remove(state.failures.keySet().iterator().next());
                state.failures.put(id,loaded!=null&&loaded.error!=null?loaded.error:com.roblocraft.roblox.AssetFailures.reason("model",err));
                state.inflight--;
                done.accept(null);
                return;
            }
            if (!state.parsed.containsKey(id) && state.parsed.size() < MAX_ASSETS && state.cacheBytes + loaded.bytes <= MAX_CACHE) {
                state.parsed.put(id, loaded);
                state.cacheBytes += loaded.bytes;
            }
            done.accept(loaded);
        }));
        return true;
    }

    static Loaded loadParsed(RbxEnv env, long id) {
        try {
            byte[] data = fetch(env, id);
            List<RbxModel.Node> nodes = RbxModel.parse(data);
            long size = data.length;
            for (RbxModel.Node node : RbxModel.all(nodes)) {
                size += 512L;
                for (Object v : node.properties.values()) {
                    if (v instanceof String s) size += 2L * s.length();
                    else if (v instanceof double[] a) size += 8L * a.length;
                }
                if (size > MAX_CACHE) return null;
            }
            return new Loaded(nodes, ModelFiles.xmlFile(data), size, null);
        } catch (Exception e) {
            return new Loaded(List.of(),false,0,com.roblocraft.roblox.AssetFailures.reason("model",e));
        }
    }

    static void realize(RbxEnv env, LuaState thread, Loaded loaded) {
        if (!env.scheduler.threads.containsKey(thread)) {
            env.inserts.inflight--;
            return;
        }
        realize(env, loaded,
            job -> env.scheduler.resumeWith(thread, new Object[] {job.container.userdata(env)}),
            reason -> env.scheduler.resumeError(thread, "InsertService cannot load the asset"));
    }

    static void realize(RbxEnv env, Loaded loaded, java.util.function.Consumer<ModelFiles.Job> done, java.util.function.Consumer<String> failure) {
        ModelFiles.Job job = new ModelFiles.Job(false, loaded.xml, null, loaded.nodes);
        job.wrap = true;
        job.failure = reason -> {
            env.inserts.inflight--;
            if (job.container != null) job.container.destroy();
            failure.accept(reason);
        };
        job.done = () -> {
            env.inserts.inflight--;
            done.accept(job);
        };
        if (!ModelFiles.queue(env, job)) {
            env.inserts.inflight--;
            failure.accept("InsertService cannot load the asset");
        }
    }

    static byte[] fetch(RbxEnv env, long id) throws Exception {
        AvatarCache cache = new AvatarCache(env.assetGameDirectory);
        Path path = cache.asset(id, 0);
        if (Files.isRegularFile(path) && Files.size(path) > 0 && Files.size(path) <= AvatarHttp.MAX_BYTES) return Files.readAllBytes(path);
        String key = key(env);
        URI url = URI.create(key.isEmpty() ? "https://assetdelivery.roblox.com/v1/asset/?id=" + id
            : "https://apis.roblox.com/asset-delivery-api/v1/assetId/" + id);
        byte[] data = new AvatarHttp().request(url, "GET", null, key);
        if (data.length == 0 || data.length > AvatarHttp.MAX_BYTES) throw new java.io.IOException("Unable to load asset");
        cache.write(path, data);
        return data;
    }

    static String key(RbxEnv env) {
        try {
            if (env.assetConfigDirectory == null) return "";
            Path file = env.assetConfigDirectory.resolve("roblocraft-secrets.json");
            if (!Files.isRegularFile(file) || Files.size(file) > 16384) return "";
            var o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            return o.has("openCloudApiKey") ? o.get("openCloudApiKey").getAsString() : "";
        } catch (Exception e) {
            return "";
        }
    }
}
