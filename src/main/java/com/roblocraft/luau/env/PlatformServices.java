package com.roblocraft.luau.env;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.roblocraft.luau.env.types.RbxContent;
import com.roblocraft.luau.env.types.RbxEnum;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.Closure;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Semaphore;

public final class PlatformServices {
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    static final Semaphore HTTP_LIMIT = new Semaphore(8);
    static final WeakHashMap<RbxEnv, State> STATES = new WeakHashMap<>();
    static final String[] IMAGE_PROPS = {"Image", "HoverImage", "PressedImage", "Texture", "TextureId", "TextureID", "SkyboxBk", "SkyboxDn", "SkyboxFt", "SkyboxLf", "SkyboxRt", "SkyboxUp", "SunTextureId", "MoonTextureId"};

    static final class State {
        int pending;
        final java.util.concurrent.atomic.AtomicInteger queue = new java.util.concurrent.atomic.AtomicInteger();
        final Map<String, List<RbxSignal.Connection>> subs = new HashMap<>();
        final ArrayDeque<Long> publishes = new ArrayDeque<>();
        final ArrayDeque<Long> subscribeRequests = new ArrayDeque<>();
        CompletableFuture<Set<String>> badges;
        final Map<String, LuaTable> products = new LinkedHashMap<>();
        final Map<String, String> fetch = new HashMap<>();
        Instance settings;
        Instance translator;
    }

    private PlatformServices() {}

    static State state(RbxEnv env) {
        return STATES.computeIfAbsent(env, k -> new State());
    }

    public static boolean pending(RbxEnv env) {
        State st = STATES.get(env);
        return st != null && (st.pending > 0 || st.queue.get() > 0);
    }

    public static void shutdown(RbxEnv env) {
        State st = STATES.get(env);
        if (st != null && st.badges != null) try { st.badges.join(); } catch (RuntimeException ex) { env.output.warn("Badge persistence failed: " + ex.getMessage(), null); }
        STATES.remove(env);
        MemoryStores.close(env);
    }

    static void roots(RbxEnv env, java.util.Collection<Object> roots) {
        State st = STATES.get(env);
        if (st == null) return;
        for (var list : st.subs.values()) for (var connection : list) if (connection.connected()) roots.add(connection.userdata());
        roots.addAll(st.products.values());
        if (st.translator != null) roots.add(st.translator.userdata(env));
        if (st.settings != null) roots.add(st.settings.userdata(env));
    }

    public static Instance userSettings(RbxEnv env) {
        State st = state(env);
        if (st.settings == null) {
            st.settings = env.create("UserSettings");
            if (st.settings != null) st.settings.setName("GlobalBasicSettings");
        }
        return st.settings;
    }

    static void statsTree(RbxEnv env, Instance stats) {
        String[][] tree = {
            {"PerformanceStats", "Memory", "MaxMemory", "CPU", "MaxCPU", "GPU", "MaxGPU", "Ping", "MaxPing", "NetworkReceived", "MaxNetworkReceived", "NetworkSent", "MaxNetworkSent"},
            {"RenderBreakdown"}, {"Workspace", "FPS", "Heartbeat", "Environment Speed %", "World", "Contacts", "Kernel", "File Operations"},
            {"Sound"}, {"Luau"}, {"ChangeHistory"}, {"Network", "Packets Thread", "ServerStatsItem"}};
        for (String[] row : tree) {
            Instance top = statsItem(env, stats, row[0]);
            for (int i = 1; i < row.length; i++) statsItem(env, top, row[i]);
        }
    }

    static Instance statsItem(RbxEnv env, Instance parent, String name) {
        Instance item = env.create("StatsItem");
        if (item == null) return parent;
        item.setName(name);
        item.setParent(parent);
        return item;
    }

    static void register(RbxEnv env) {
        put(env.cls("StatsItem"), "GetValue", (e, s, a) -> a.push(0.0), false);
        put(env.cls("StatsItem"), "GetValueString", (e, s, a) -> a.push(""), false);
        put(env.cls("MessagingService"), "PublishAsync", PlatformServices::publish, true);
        put(env.cls("MessagingService"), "SubscribeAsync", PlatformServices::subscribe, true);
        MemoryStores.register(env);
        putBoth(env.cls("BadgeService"), "AwardBadgeAsync", "AwardBadge", PlatformServices::award, true);
        put(env.cls("BadgeService"), "UserHasBadgeAsync", PlatformServices::hasBadge, true);
        put(env.cls("BadgeService"), "UserHasBadge", PlatformServices::hasBadge, false);
        put(env.cls("BadgeService"), "GetBadgeInfoAsync", PlatformServices::badgeInfo, true);
        put(env.cls("BadgeService"), "CheckUserBadgesAsync", PlatformServices::checkBadges, true);
        putBoth(env.cls("MarketplaceService"), "GetProductInfoAsync", "GetProductInfo", PlatformServices::productInfo, true);
        put(env.cls("MarketplaceService"), "UserOwnsGamePassAsync", PlatformServices::ownsPass, true);
        put(env.cls("MarketplaceService"), "PlayerOwnsAssetAsync", PlatformServices::ownsAsset, true);
        put(env.cls("MarketplaceService"), "PlayerOwnsAsset", PlatformServices::ownsAsset, false);
        putBoth(env.cls("MarketplaceService"), "PlayerOwnsBundleAsync", "PlayerOwnsBundle", PlatformServices::ownsAsset, true);
        put(env.cls("MarketplaceService"), "GetDeveloperProductsAsync", (e, s, a) -> { throw a.fail("HTTP 404 (Not Found)"); }, true);
        put(env.cls("MarketplaceService"), "GetSubscriptionProductInfoAsync", (e, s, a) -> {
            if (!e.client) throw a.fail("Can only call GetSubscriptionProductInfoAsync from Script with RunContext = Client");
            return a.push(table(a.L));
        }, true);
        put(env.cls("MarketplaceService"), "PromptGamePassPurchase", PlatformServices::promptPass, false);
        put(env.cls("MarketplaceService"), "PromptProductPurchase", PlatformServices::promptProduct, false);
        put(env.cls("MarketplaceService"), "PromptPurchase", PlatformServices::promptAsset, false);
        put(env.cls("GamePassService"), "PlayerHasPass", PlatformServices::playerHasPass, false);
        put(env.cls("PolicyService"), "GetPolicyInfoForPlayerAsync", PlatformServices::policy, true);
        put(env.cls("LocalizationService"), "GetTranslatorForPlayerAsync", PlatformServices::translatorFor, true);
        put(env.cls("LocalizationService"), "GetTranslatorForLocaleAsync", PlatformServices::translatorFor, true);
        put(env.cls("LocalizationService"), "GetCountryRegionForPlayerAsync", (e, s, a) -> { objectArg(a, 1); return a.push("US"); }, true);
        put(env.cls("Translator"), "Translate", PlatformServices::translate, false);
        put(env.cls("Translator"), "FormatByKey", PlatformServices::formatKey, false);
        put(env.cls("GroupService"), "GetGroupInfoAsync", PlatformServices::groupInfo, true);
        put(env.cls("GroupService"), "GetGroupsAsync", PlatformServices::groups, true);
        put(env.cls("SocialService"), "PromptGameInvite", PlatformServices::invite, false);
        put(env.cls("SocialService"), "CanSendGameInviteAsync", (e, s, a) -> {
            if (!e.client) throw a.fail("SocialService:CanSendGameInviteAsync Must be called from a local script.");
            a.L.lua_pushboolean(false);
            return 1;
        }, true);
        put(env.cls("TeleportService"), "Teleport", PlatformServices::teleport, false);
        put(env.cls("TeleportService"), "TeleportAsync", PlatformServices::teleportAsync, true);
        put(env.cls("TeleportService"), "TeleportPartyAsync", PlatformServices::teleportAsync, true);
        put(env.cls("TeleportService"), "TeleportToPlaceInstance", PlatformServices::teleportQuiet, false);
        put(env.cls("TeleportService"), "TeleportToPrivateServer", PlatformServices::teleportQuiet, false);
        put(env.cls("TeleportService"), "TeleportToSpawnByName", PlatformServices::teleportQuiet, false);
        put(env.cls("TeleportService"), "GetLocalPlayerTeleportData", PlatformServices::pushNil, false);
        put(env.cls("TeleportService"), "GetArrivingTeleportGui", PlatformServices::pushNil, false);
        put(env.cls("TeleportService"), "SetTeleportGui", (e, s, a) -> 0, false);
        put(env.cls("TeleportService"), "GetTeleportSetting", (e, s, a) -> a.push(s.gen.get("setting:" + a.string(1))), false);
        put(env.cls("TeleportService"), "SetTeleportSetting", (e, s, a) -> { s.gen.put("setting:" + a.string(1), a.get(2)); return 0; }, false);
        put(env.cls("TeleportService"), "GetPlayerPlaceInstanceAsync", (e, s, a) -> {
            a.need(1);
            if (e.client) throw a.fail("TeleportService::GetPlayerPlaceInstanceAsync can only be called from the server.");
            throw a.fail("HTTP 403 (Forbidden)");
        }, true);
        putBoth(env.cls("TeleportService"), "ReserveServerAsync", "ReserveServer", (e, s, a) -> {
            a.need(1);
            if (e.client) throw a.fail("TeleportService:ReserveServer can only be called by the server.");
            throw a.fail("HTTP 403 (Forbidden)");
        }, true);
        put(env.cls("AssetService"), "GetBundleDetailsAsync", PlatformServices::bundleDetails, true);
        putBoth(env.cls("AssetService"), "GetAssetIdsForPackageAsync", "GetAssetIdsForPackage", (e, s, a) -> { int64(a, 1); throw a.fail("HTTP 404"); }, true);
        put(env.cls("TextService"), "GetFamilyInfoAsync", PlatformServices::familyInfo, true);
        put(env.cls("DataModel"), "SavePlace", (e, s, a) -> { throw a.fail("Game:SavePlace placeID is not valid!"); }, true);
        ClassDesc log = env.cls("LogService");
        if (log != null) {
            putBoth(log, "GetLogHistoryAsync", "GetLogHistory", PlatformServices::logHistory, false);
            put(log, "ClearOutput", (e, s, a) -> 0, false);
        }
        registerTestService(env.cls("TestService"));
        put(env.cls("AssetService"), "GetGamePlacesAsync", (e, s, a) -> a.pushInstance(new DataStores.PageInst(e, e.cls("StandardPages"), List.of(), 0, 100, (args, item) -> args.push(item))), true);
        ClassDesc players = env.cls("Players");
        put(players, "GetNameFromUserIdAsync", PlatformServices::nameFromId, true);
        put(players, "GetUserIdFromNameAsync", PlatformServices::idFromName, true);
        put(players, "GetUserThumbnailAsync", PlatformServices::thumbnail, true);
        put(players, "BanAsync", PlatformServices::ban, true);
        put(players, "UnbanAsync", PlatformServices::unban, true);
        put(players, "GetBanHistoryAsync", (e, s, a) -> {
            if (e.client) throw a.fail("GetBanHistoryAsync() can only be called on the server");
            throw a.fail("HTTP 403 (Forbidden)");
        }, true);
        ClassDesc content = env.cls("ContentProvider");
        if (content != null) {
            content.members.put("PreloadAsync", new ClassDesc.Method("PreloadAsync", (e, s, a) -> {
                Object list = a.required(1);
                if (!(list instanceof LuaTable)) throw a.fail("Unable to cast %s to Array", RbxEnv.typeName(a.L, list));
                return preload(e, s, a);
            }, true));
            content.members.put("Preload", new ClassDesc.Method("Preload", PlatformServices::preload, true));
            put(content, "GetAssetFetchStatus", PlatformServices::fetchStatus, false);
            content.members.put("BaseUrl", new ClassDesc.Property("BaseUrl", "string", (e, s) -> "https://www.roblox.com/", null, null, true, true));
            content.members.put("RequestQueueSize", new ClassDesc.Property("RequestQueueSize", "int", (e, s) -> (double) state(e).queue.get(), null, null, true, true));
        }
        ClassDesc locale = env.cls("LocalizationService");
        if (locale != null) {
            locale.members.put("RobloxLocaleId", new ClassDesc.Property("RobloxLocaleId", "string", (e, s) -> localeId(s, "RobloxLocaleId"), (e, s, v) -> { s.gen.put("RobloxLocaleId", v); s.changed("RobloxLocaleId"); }, Conv.STRING, true, true));
            locale.members.put("SystemLocaleId", new ClassDesc.Property("SystemLocaleId", "string", (e, s) -> localeId(s, "SystemLocaleId"), (e, s, v) -> { s.gen.put("SystemLocaleId", v); s.changed("SystemLocaleId"); }, Conv.STRING, true, true));
        }
        ClassDesc settings = env.cls("UserGameSettings");
        if (settings != null) {
            settings.property("MasterVolume", "float", (e, s) -> e.host.masterVolume(), (e, s, v) -> e.host.masterVolume(v instanceof Double d ? d : 1), Conv.NUMBER);
            settings.members.put("MouseSensitivity", new ClassDesc.Property("MouseSensitivity", "float", (e, s) -> e.host.mouseSensitivity(), (e, s, v) -> e.host.mouseSensitivity(v instanceof Double d ? d : 0.2), Conv.NUMBER, true, true));
            putEnum(settings, "RotationType", "RotationType", e -> e.host.rotationType(), (e, name) -> e.host.rotationType(name));
            putEnum(settings, "SavedQualityLevel", "SavedQualitySetting", e -> e.host.savedQualityLevel(), (e, name) -> e.host.savedQualityLevel(name));
        }
        ClassDesc user = env.cls("UserSettings");
        if (user != null) user.method("GetService", (e, s, a) -> {
            String name = a.string(1);
            if (!"UserGameSettings".equals(name)) throw a.fail("'%s' is not a valid Service name", name);
            return a.pushInstance(e.game.service("UserGameSettings"));
        });
        if (user != null) user.readonly("GameSettings", "Instance", (e, s) -> Classes.ud(e, e.game.service("UserGameSettings")));
        ClassDesc stats = env.cls("Stats");
        if (stats != null) {
            stats.members.put("InstanceCount", new ClassDesc.Property("InstanceCount", "int", (e, s) -> (double) count(e.game, 0), null, null, true, true));
            stats.members.put("FrameTime", new ClassDesc.Property("FrameTime", "float", (e, s) -> 0.0, null, null, true, true));
            put(stats, "GetTotalMemoryUsageMb", (e, s, a) -> a.push(e.memoryBytes() / 1048576.0), false);
        }
        Localization.register(env);
        ClassDesc translator = env.cls("Translator");
        if (translator != null) translator.members.put("LocaleId", new ClassDesc.Property("LocaleId", "string", (e, s) -> {
            Object v = s.gen.get("LocaleId");
            return v instanceof String text && !text.isEmpty() ? text : "en-us";
        }, null, null, true, true));
    }

    static void put(ClassDesc c, String name, ClassDesc.MethodBody body, boolean yields) {
        if (c == null) return;
        c.members.put(name, new ClassDesc.Method(name, body, yields));
    }

    static void putBoth(ClassDesc c, String name, String alias, ClassDesc.MethodBody body, boolean yields) {
        if (c == null) return;
        ClassDesc.Method method = new ClassDesc.Method(name, body, yields);
        c.members.put(name, method);
        c.members.put(alias, method);
    }

    static void putEnum(ClassDesc c, String name, String enumName, java.util.function.Function<RbxEnv, String> get, java.util.function.BiConsumer<RbxEnv, String> set) {
        c.members.put(name, new ClassDesc.Property(name, enumName, (e, s) -> {
            RbxEnumItem item = RbxEnumItem.get(enumName, get.apply(e));
            return item == null ? null : item.toLua();
        }, (e, s, v) -> {
            if (v instanceof RbxEnumItem item) set.accept(e, item.name);
        }, (e, p, v) -> {
            RbxEnum en = RbxEnum.get(enumName);
            RbxEnumItem item = en == null ? null : RbxEnumItem.resolve(en, v);
            if (item == null) throw Conv.bad(e, p, enumName, v);
            return item;
        }, true, true));
    }

    static long int64(Args a, int n) {
        a.need(n);
        Object v = a.get(n);
        if (v instanceof Double d) return d.longValue();
        if (v instanceof String s) {
            try { return (long) Double.parseDouble(s.trim()); } catch (NumberFormatException ignored) { }
        }
        throw a.fail("Unable to cast %s to int64", RbxEnv.typeName(a.L, v));
    }

    static Instance objectArg(Args a, int n) {
        a.need(n);
        Instance i = Instance.from(a.get(n));
        if (i == null) throw a.fail("Unable to cast value to Object");
        return i;
    }

    static long localId(RbxEnv env) {
        return env.localPlayer == null ? 0 : TextChatServices.userId(env.localPlayer);
    }

    static int pushNil(RbxEnv env, Instance self, Args a) {
        a.L.lua_pushnil();
        return 1;
    }

    static int publish(RbxEnv env, Instance self, Args a) {
        if (env.client) throw a.fail("MessagingService can only be executed by game server");
        String topic = a.string(1);
        Object data = a.get(2);
        StringBuilder sb = new StringBuilder();
        HttpLib.encode(a, data, sb, new java.util.IdentityHashMap<>());
        if (sb.toString().getBytes(StandardCharsets.UTF_8).length > 1024) throw a.fail("MessagingService:PublishAsync(): Cannot publish, data exceeded 1kb");
        State st = state(env);
        long now = System.nanoTime();
        while (!st.publishes.isEmpty() && now - st.publishes.peek() > 60_000_000_000L) st.publishes.poll();
        int players = env.players() == null ? 0 : env.players().players().size();
        if (st.publishes.size() >= 600 + 240L * players) throw a.fail("MessagingService:PublishAsync(): Too many publish requests, please retry later.");
        st.publishes.add(now);
        LuaTable envelope = table(a.L);
        envelope.setstr(a.L, "Data", data);
        envelope.setstr(a.L, "Sent", (double) (System.currentTimeMillis() / 1000L));
        List<RbxSignal.Connection> list = st.subs.get(topic);
        if (list != null) for (RbxSignal.Connection c : new ArrayList<>(list)) {
            if (!c.connected()) continue;
            env.scheduler.spawnCall(c.fn, new Object[] {envelope});
        }
        return 0;
    }

    static int subscribe(RbxEnv env, Instance self, Args a) {
        if (env.client) throw a.fail("MessagingService can only be executed by game server");
        String topic = a.string(1);
        Object fn = a.required(2);
        if (!(fn instanceof Closure)) throw a.fail("Unable to cast %s to function", RbxEnv.typeName(a.L, fn));
        State st = state(env);
        long now = System.nanoTime();
        while (!st.subscribeRequests.isEmpty() && now - st.subscribeRequests.peek() > 60_000_000_000L) st.subscribeRequests.poll();
        if (st.subscribeRequests.size() >= 240) throw a.fail("MessagingService:SubscribeAsync(): Too many subscribe requests, please retry later.");
        int players = env.players() == null ? 0 : env.players().players().size();
        int count = 0;
        for (List<RbxSignal.Connection> list : st.subs.values()) for (RbxSignal.Connection c : list) if (c.connected()) count++;
        if (count >= 20 + 8 * players) throw a.fail("MessagingService:SubscribeAsync(): Too many subscriptions based on the current players.");
        st.subscribeRequests.add(now);
        RbxSignal signal = new RbxSignal(env, "MessageReceived");
        RbxSignal.Connection connection = signal.connect(fn, false);
        st.subs.computeIfAbsent(topic, k -> new ArrayList<>()).add(connection);
        a.L.pushvalueRaw(connection.userdata());
        return 1;
    }

    static CompletableFuture<Set<String>> badges(RbxEnv env) {
        State st = state(env);
        if (st.badges == null) st.badges = CompletableFuture.supplyAsync(() -> readBadges(badgeFile(env)));
        return st.badges;
    }
    static int award(RbxEnv env, Instance self, Args a) {
        if (env.client) return a.push(false);
        long user = (long)a.number(1), id = (long)a.number(2);
        if (user == 0 || id <= 0) throw a.fail("Invalid badge or user id");
        if (env.players().players().stream().noneMatch(p -> (p.host == null ? p.userId : p.host.userId()) == user)) return a.push(false);
        State st = state(env);
        CompletableFuture<Set<String>> previous = badges(env);
        st.badges = previous.thenApplyAsync(set -> {
            Set<String> copy = new HashSet<>(set);
            if (copy.size() >= 100000 && !copy.contains(user + ":" + id)) throw new IllegalStateException("Badge storage limit exceeded");
            copy.add(user + ":" + id); saveBadges(badgeFile(env), copy); return copy;
        });
        return identityAwait(env, a, st.badges.thenApply(set -> new Object[]{true}), "BadgeService:AwardBadge failed: ");
    }
    static int checkBadges(RbxEnv env, Instance self, Args a) {
        a.need(2);
        long user = int64(a, 1);
        if (!(a.get(2) instanceof LuaTable ids)) throw a.fail("Unable to cast %s to Array", RbxEnv.typeName(a.L, a.get(2)));
        if (a.L.lua_isyieldable() == 0) throw a.fail("attempt to yield across metamethod/C-call boundary");
        State st = state(env);
        st.pending++;
        LuaState thread = a.L;
        badges(env).whenComplete((set, error) -> env.post(() -> {
            st.pending--;
            if (env.closed) return;
            LuaTable owned = table(thread);
            int at = 1;
            if (error == null) for (int i = 1; i <= ids.getn(); i++) {
                if (ids.getnum(i) instanceof Double id && set.contains(user + ":" + id.longValue())) owned.setnum(thread, at++, id);
            }
            env.scheduler.resumeWith(thread, new Object[] {owned});
        }));
        return thread.lua_yield(0);
    }
    static int hasBadge(RbxEnv env, Instance self, Args a) {
        if (env.client && (long)a.number(1) != localId(env)) throw a.fail("UserHasBadgeAsync: can only query local player");
        String key = (long)a.number(1) + ":" + (long)a.number(2);
        return identityAwait(env, a, badges(env).thenApply(set -> new Object[]{set.contains(key)}), "BadgeService:UserHasBadgeAsync failed: ");
    }
    static Path badgeFile(RbxEnv env) {
        Path dir = env.dataStores != null && env.dataStores.directory != null ? env.dataStores.directory : env.assetGameDirectory;
        return dir.resolve("badges.txt");
    }
    static Set<String> readBadges(Path file) {
        HashSet<String> out = new HashSet<>();
        if (!Files.isRegularFile(file)) return out;
        try {
            if (Files.size(file) > 4 * 1024 * 1024) throw new java.io.IOException("Badge storage limit exceeded");
            for (String line : Files.readAllLines(file)) if (!line.isBlank()) out.add(line.trim());
            return out;
        } catch (java.io.IOException ex) { throw new java.util.concurrent.CompletionException(ex); }
    }
    static void saveBadges(Path file, Set<String> badges) {
        try {
            Files.createDirectories(file.getParent());
            Path temp = Files.createTempFile(file.getParent(), "badges-", ".tmp");
            try {
                Files.writeString(temp, String.join("\n", badges));
                try { Files.move(temp, file, java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
                catch (java.nio.file.AtomicMoveNotSupportedException ex) { Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            } finally { Files.deleteIfExists(temp); }
        } catch (java.io.IOException ex) { throw new java.util.concurrent.CompletionException(ex); }
    }

    static int badgeInfo(RbxEnv env, Instance self, Args a) {
        long id = int64(a, 1);
        return remoteTable(env, a, "https://badges.roblox.com/v1/badges/" + id, json -> badgeTable(a.L, id, json), () -> badgeTable(a.L, id, null), code -> code.equals("404") ? "badgeId is invalid or does not exist." : null);
    }

    static LuaTable badgeTable(LuaState L, long id, String json) {
        LuaTable t = table(L);
        t.setstr(L, "Id", (double) id);
        t.setstr(L, "Name", "");
        t.setstr(L, "Description", "");
        t.setstr(L, "IconImageId", 0.0);
        t.setstr(L, "IsEnabled", false);
        if (json == null) return t;
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            if (o.has("name") && !o.get("name").isJsonNull()) t.setstr(L, "Name", o.get("name").getAsString());
            if (o.has("description") && !o.get("description").isJsonNull()) t.setstr(L, "Description", o.get("description").getAsString());
            if (o.has("iconImageId") && !o.get("iconImageId").isJsonNull()) t.setstr(L, "IconImageId", o.get("iconImageId").getAsDouble());
            if (o.has("enabled") && !o.get("enabled").isJsonNull()) t.setstr(L, "IsEnabled", o.get("enabled").getAsBoolean());
        } catch (RuntimeException ignored) {}
        return t;
    }

    static int productInfo(RbxEnv env, Instance self, Args a) {
        long id = int64(a, 1);
        String type = "Asset";
        Object info = a.get(2);
        if (RbxEnumItem.from(info) instanceof RbxEnumItem item) type = item.name;
        else if (info instanceof Double number && RbxEnum.get("InfoType").item(number.intValue()) instanceof RbxEnumItem item) type = item.name;
        if (type.equals("Product")) throw a.fail("MarketplaceService::getProductInfo - GetDeveloperProductInfo failed: Item not found in batch response.");
        State st = state(env);
        LuaTable cached = st.products.get(type + ":" + id);
        if (cached != null) return a.push(MemoryStores.decode(a, MemoryStores.encode(a, cached)));
        String url = switch (type) {
            case "GamePass" -> "https://economy.roblox.com/v1/game-pass/" + id + "/game-pass-product-info";
            case "Product" -> "https://apis.roblox.com/developer-products/v1/developer-products/" + id;
            default -> "https://economy.roblox.com/v2/assets/" + id + "/details";
        };
        String kind = type;
        return remoteTable(env, a, url, json -> remember(env, kind + ":" + id, productTable(a.L, id, kind, json)), () -> remember(env, kind + ":" + id, productTable(a.L, id, kind, null)), code -> kind.equals("Asset") && code.equals("404") ? "MarketplaceService:getProductInfo() failed because HTTP 404" : null);
    }

    static LuaTable remember(RbxEnv env, String id, LuaTable table) {
        State st = state(env);
        if (st.products.size() >= 256) return table;
        st.products.put(id, table);
        env.pins.add(table);
        return table;
    }

    static LuaTable productTable(LuaState L, long id, String type, String json) {
        LuaTable t = table(L);
        t.setstr(L, "Name", "");
        t.setstr(L, "Description", "");
        t.setstr(L, "PriceInRobux", 0.0);
        t.setstr(L, "ProductId", (double) id);
        t.setstr(L, "AssetId", (double) id);
        t.setstr(L, "AssetTypeId", 0.0);
        t.setstr(L, "IconImageAssetId", 0.0);
        t.setstr(L, "ProductType", type);
        t.setstr(L, "IsForSale", false);
        t.setstr(L, "IsPublicDomain", false);
        t.setstr(L, "Created", "");
        t.setstr(L, "Updated", "");
        LuaTable creator = table(L);
        creator.setstr(L, "Name", "");
        creator.setstr(L, "CreatorType", "User");
        creator.setstr(L, "CreatorTargetId", 0.0);
        t.setstr(L, "Creator", creator);
        t.setstr(L, "PriceDiscountDetails", table(L));
        t.setstr(L, "UserBasePriceInRobux", 0.0);
        if (json == null) return t;
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            for (var entry : o.entrySet()) {
                Object value = jsonValue(L, entry.getValue());
                if (value != null && !entry.getKey().isEmpty() && Character.isUpperCase(entry.getKey().charAt(0))) t.setstr(L, entry.getKey(), value);
            }
            copyString(t, L, o, "Name", "name", "Name");
            copyString(t, L, o, "Description", "description", "Description");
            copyNumber(t, L, o, "PriceInRobux", "PriceInRobux", "priceInRobux", "price", "Price");
            copyNumber(t, L, o, "ProductId", "ProductId", "productId");
            copyNumber(t, L, o, "AssetId", "AssetId", "assetId", "id");
            copyNumber(t, L, o, "IconImageAssetId", "IconImageAssetId", "iconImageAssetId");
            if (o.has("IsForSale")) t.setstr(L, "IsForSale", o.get("IsForSale").getAsBoolean());
            if (o.has("isForSale")) t.setstr(L, "IsForSale", o.get("isForSale").getAsBoolean());
            if (t.getstr("PriceInRobux") instanceof Double price) t.setstr(L, "UserBasePriceInRobux", price);
        } catch (RuntimeException ignored) {}
        return t;
    }

    static Object jsonValue(LuaState L, JsonElement v) {
        if (v == null || v.isJsonNull()) return null;
        if (v.isJsonPrimitive()) {
            var p = v.getAsJsonPrimitive();
            if (p.isBoolean()) return p.getAsBoolean();
            if (p.isNumber()) return p.getAsDouble();
            return luaText(p.getAsString());
        }
        LuaTable t = table(L);
        if (v.isJsonArray()) {
            int i = 1;
            for (JsonElement row : v.getAsJsonArray()) {
                Object item = jsonValue(L, row);
                if (item != null) t.setnum(L, i++, item);
            }
            return t;
        }
        for (var entry : v.getAsJsonObject().entrySet()) {
            Object item = jsonValue(L, entry.getValue());
            if (item != null) t.setstr(L, entry.getKey(), item);
        }
        return t;
    }

    static int bundleDetails(RbxEnv env, Instance self, Args a) {
        long id = int64(a, 1);
        return remoteTable(env, a, "https://catalog.roblox.com/v1/bundles/" + id + "/details", json -> bundleTable(a.L, id, json), () -> bundleTable(a.L, id, null));
    }

    static LuaTable bundleTable(LuaState L, long id, String json) {
        LuaTable t = table(L);
        t.setstr(L, "Id", (double) id);
        t.setstr(L, "Name", "");
        t.setstr(L, "Description", "");
        t.setstr(L, "BundleType", "");
        t.setstr(L, "Items", table(L));
        t.setstr(L, "PriceDiscountDetails", table(L));
        t.setstr(L, "UserBasePriceInRobux", 0.0);
        if (json == null) return t;
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            copyString(t, L, o, "Name", "name");
            copyString(t, L, o, "Description", "description");
            copyString(t, L, o, "BundleType", "bundleType");
            if (o.get("items") instanceof com.google.gson.JsonArray items) {
                LuaTable rows = table(L);
                int i = 1;
                for (JsonElement row : items) {
                    JsonObject r = row.getAsJsonObject();
                    LuaTable item = table(L);
                    item.setstr(L, "Id", r.get("id").getAsDouble());
                    item.setstr(L, "Name", luaText(r.get("name").getAsString()));
                    item.setstr(L, "Type", r.get("type").getAsString());
                    if (r.get("assetType") instanceof com.google.gson.JsonPrimitive kind && kind.isNumber()) {
                        RbxEnumItem named = RbxEnum.get("AssetType").item(kind.getAsInt());
                        item.setstr(L, "AssetType", named != null ? named.name : kind.getAsString());
                    }
                    rows.setnum(L, i++, item);
                }
                t.setstr(L, "Items", rows);
            }
            if (o.get("product") instanceof JsonObject product && product.get("priceInRobux") instanceof com.google.gson.JsonPrimitive price && price.isNumber()) t.setstr(L, "UserBasePriceInRobux", price.getAsDouble());
        } catch (RuntimeException ignored) {}
        return t;
    }

    static int familyInfo(RbxEnv env, Instance self, Args a) {
        String url = a.string(1), prefix = "rbxasset://fonts/families/";
        if (!url.startsWith(prefix) || !url.endsWith(".json")) throw a.fail("Temp read failed.");
        String name = url.substring(prefix.length(), url.length() - 5);
        String[][] rows = {{"Regular", "Normal", "Regular"}, {"Italic", "Italic", "Regular"}, {"Medium", "Normal", "Medium"}, {"Medium Italic", "Italic", "Medium"}, {"Semi Bold", "Normal", "SemiBold"}, {"Semi Bold Italic", "Italic", "SemiBold"}, {"Bold", "Normal", "Bold"}, {"Bold Italic", "Italic", "Bold"}};
        LuaTable faces = table(a.L);
        int i = 1;
        for (String[] row : rows) {
            LuaTable face = table(a.L);
            face.setstr(a.L, "Name", row[0]);
            face.setstr(a.L, "Style", RbxEnumItem.get("FontStyle", row[1]).toLua());
            face.setstr(a.L, "Weight", RbxEnumItem.get("FontWeight", row[2]).toLua());
            faces.setnum(a.L, i++, face);
        }
        LuaTable t = table(a.L);
        t.setstr(a.L, "Name", name.equals("Arial") ? "Arimo" : name);
        t.setstr(a.L, "Faces", faces);
        return a.push(t);
    }

    static int logHistory(RbxEnv env, Instance self, Args a) {
        LuaTable rows = table(a.L);
        int i = 1;
        synchronized (env.output.history) {
            for (Object[] row : env.output.history) {
                LuaTable item = table(a.L);
                item.setstr(a.L, "message", row[0]);
                item.setstr(a.L, "messageType", RbxEnumItem.get("MessageType", (String) row[1]).toLua());
                item.setstr(a.L, "timestamp", row[2]);
                rows.setnum(a.L, i++, item);
            }
        }
        return a.push(rows);
    }

    static void testCount(Instance s, String name) {
        s.gen.put(name, (s.gen.get(name) instanceof Double d ? d : 0.0) + 1);
    }

    static void testLine(RbxEnv e, Output.Kind kind, String text) {
        e.output.emit(kind, "TestService: " + text, e.currentScript());
    }

    static boolean testOk(Args a) {
        Object v = a.get(1);
        return v != null && !Boolean.FALSE.equals(v);
    }

    static void registerTestService(ClassDesc test) {
        if (test == null) return;
        put(test, "Message", (e, s, a) -> { a.need(1); testLine(e, Output.Kind.INFO, a.string(1)); return 0; }, false);
        put(test, "Checkpoint", (e, s, a) -> { a.need(1); testLine(e, Output.Kind.INFO, "checkpoint " + a.string(1)); return 0; }, false);
        put(test, "Check", (e, s, a) -> {
            a.need(2);
            testCount(s, "TestCount");
            if (!testOk(a)) { testCount(s, "ErrorCount"); testLine(e, Output.Kind.ERROR, a.string(2)); }
            return 0;
        }, false);
        put(test, "Warn", (e, s, a) -> {
            a.need(2);
            testCount(s, "TestCount");
            if (!testOk(a)) { testCount(s, "WarnCount"); testLine(e, Output.Kind.WARNING, a.string(2)); }
            return 0;
        }, false);
        put(test, "Require", (e, s, a) -> {
            a.need(2);
            testCount(s, "TestCount");
            if (!testOk(a)) { testCount(s, "ErrorCount"); testLine(e, Output.Kind.ERROR, "fatal " + a.string(2)); }
            return 0;
        }, false);
        put(test, "Fail", (e, s, a) -> {
            a.need(1);
            testCount(s, "TestCount");
            testCount(s, "ErrorCount");
            testLine(e, Output.Kind.ERROR, "fatal " + a.string(1));
            return 0;
        }, false);
        put(test, "Error", (e, s, a) -> { a.need(1); testCount(s, "TestCount"); testCount(s, "ErrorCount"); testLine(e, Output.Kind.ERROR, a.string(1)); return 0; }, false);
        put(test, "Done", (e, s, a) -> 0, false);
    }

    static void configField(Args a, LuaTable config, String key, String type) {
        Object v = config.getstr(key);
        boolean ok = switch (type) {
            case "array" -> v instanceof LuaTable;
            case "number" -> v instanceof Double;
            case "boolean" -> v instanceof Boolean;
            default -> v instanceof String;
        };
        if (!ok) throw a.fail("Config must contain field %s with type %s", key, type);
    }

    static LuaTable configArg(Args a) {
        Object raw = a.required(1);
        if (raw instanceof LuaTable config) return config;
        throw a.fail("Unable to cast %s to Dictionary", RbxEnv.typeName(a.L, raw));
    }

    static int ban(RbxEnv env, Instance self, Args a) {
        if (env.client) throw a.fail("BanAsync() can only be called on the server");
        LuaTable config = configArg(a);
        configField(a, config, "UserIds", "array");
        configField(a, config, "Duration", "number");
        configField(a, config, "DisplayReason", "string");
        configField(a, config, "PrivateReason", "string");
        return 0;
    }

    static int unban(RbxEnv env, Instance self, Args a) {
        if (env.client) throw a.fail("UnbanAsync() can only be called on the server");
        LuaTable config = configArg(a);
        configField(a, config, "UserIds", "array");
        configField(a, config, "ApplyToUniverse", "boolean");
        return 0;
    }

    static void copyString(LuaTable t, LuaState L, JsonObject o, String dest, String... keys) {
        for (String key : keys) if (o.has(key) && !o.get(key).isJsonNull() && o.get(key).isJsonPrimitive()) { t.setstr(L, dest, luaText(o.get(key).getAsString())); return; }
    }

    static void copyNumber(LuaTable t, LuaState L, JsonObject o, String dest, String... keys) {
        for (String key : keys) if (o.has(key) && !o.get(key).isJsonNull() && o.get(key).isJsonPrimitive()) { t.setstr(L, dest, o.get(key).getAsDouble()); return; }
    }

    static int ownsPass(RbxEnv env, Instance self, Args a) {
        a.need(2);
        long user = int64(a, 1);
        int64(a, 2);
        if (env.client && user != localId(env)) throw a.fail("MarketPlace:UserOwnsGamePassAsync() can only query local player");
        a.L.lua_pushboolean(false);
        return 1;
    }

    static int ownsAsset(RbxEnv env, Instance self, Args a) {
        a.need(2);
        objectArg(a, 1);
        int64(a, 2);
        a.L.lua_pushboolean(false);
        return 1;
    }

    static int playerHasPass(RbxEnv env, Instance self, Args a) {
        a.L.lua_pushboolean(false);
        return 1;
    }

    static int promptPass(RbxEnv env, Instance self, Args a) {
        Instance player = a.optInstance(1);
        double id = a.number(2);
        self.event("PromptGamePassPurchaseFinished").fire(player, id, false);
        return 0;
    }

    static int promptProduct(RbxEnv env, Instance self, Args a) {
        Instance player = a.optInstance(1);
        double id = a.number(2);
        long user = 0;
        if (player instanceof Player p) user = p.host == null ? p.userId : p.host.userId();
        self.event("PromptProductPurchaseFinished").fire((double) user, id, false);
        return 0;
    }

    static int promptAsset(RbxEnv env, Instance self, Args a) {
        a.need(2);
        Instance player = objectArg(a, 1);
        double id = a.number(2);
        self.event("PromptPurchaseFinished").fire(player, id, false);
        return 0;
    }

    static int policy(RbxEnv env, Instance self, Args a) {
        objectArg(a, 1);
        LuaTable t = table(a.L);
        t.setstr(a.L, "AreAdsAllowed", true);
        t.setstr(a.L, "ArePaidRandomItemsRestricted", false);
        t.setstr(a.L, "IsEligibleToPurchaseCommerceProduct", true);
        t.setstr(a.L, "IsEligibleToPurchaseSubscription", true);
        t.setstr(a.L, "IsPaidItemTradingAllowed", true);
        t.setstr(a.L, "IsSubjectToChinaPolicies", false);
        t.setstr(a.L, "IsContentSharingAllowed", true);
        t.setstr(a.L, "AllowedExternalLinkReferences", table(a.L));
        return a.push(t);
    }

    static int translatorFor(RbxEnv env, Instance self, Args a) {
        State st = state(env);
        if (st.translator == null) {
            st.translator = env.create("Translator");
            if (st.translator != null) {
                st.translator.setName("Translator");
                st.translator.gen.put("LocaleId", "en-us");
            }
        }
        return a.pushInstance(st.translator);
    }

    static int translate(RbxEnv env, Instance self, Args a) {
        a.get(1);
        return a.push(a.optString(2, ""));
    }

    static int formatKey(RbxEnv env, Instance self, Args a) {
        return a.push(a.optString(1, ""));
    }

    static int groupInfo(RbxEnv env, Instance self, Args a) {
        long id = int64(a, 1);
        if (a.L.lua_isyieldable() == 0) return a.push(groupTable(a.L, id, null, null));
        State st = state(env);
        st.pending++;
        LuaState thread = a.L;
        CompletableFuture<String> info = httpGet("https://groups.roblox.com/v1/groups/" + id);
        CompletableFuture<String> roles = httpGet("https://groups.roblox.com/v1/groups/" + id + "/roles").exceptionally(t -> null);
        info.thenCombine(roles, (i, r) -> new String[] {i, r}).whenComplete((pair, error) -> env.post(() -> {
            st.pending--;
            if (env.closed) return;
            env.scheduler.resumeWith(thread, new Object[] {error == null ? groupTable(thread, id, pair[0], pair[1]) : groupTable(thread, id, null, null)});
        }));
        return thread.lua_yield(0);
    }

    static String emblemUrl(long group) {
        return "rbxthumb://type=GroupIcon&id=" + group + "&w=150&h=150";
    }

    static LuaTable groupTable(LuaState L, long id, String json, String rolesJson) {
        LuaTable t = table(L);
        t.setstr(L, "Id", (double) id);
        t.setstr(L, "Name", "");
        t.setstr(L, "Description", "");
        LuaTable owner = table(L);
        t.setstr(L, "Owner", owner);
        t.setstr(L, "EmblemUrl", emblemUrl(id));
        LuaTable roleRows = table(L);
        t.setstr(L, "Roles", roleRows);
        if (json == null) return t;
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            copyString(t, L, o, "Name", "name");
            copyString(t, L, o, "Description", "description");
            if (o.get("owner") instanceof JsonObject who) {
                if (who.get("userId") instanceof com.google.gson.JsonPrimitive userId) owner.setstr(L, "Id", userId.getAsDouble());
                copyString(owner, L, who, "Name", "username");
            }
            if (rolesJson != null && JsonParser.parseString(rolesJson).getAsJsonObject().get("roles") instanceof com.google.gson.JsonArray rows) {
                int i = 1;
                for (JsonElement row : rows) {
                    JsonObject r = row.getAsJsonObject();
                    double rank = r.get("rank").getAsDouble();
                    if (rank <= 0) continue;
                    LuaTable item = table(L);
                    copyString(item, L, r, "Name", "name");
                    item.setstr(L, "Rank", rank);
                    roleRows.setnum(L, i++, item);
                }
            }
        } catch (RuntimeException ignored) {}
        return t;
    }

    static int groups(RbxEnv env, Instance self, Args a) {
        long user = (long) a.number(1);
        return remoteTable(env, a, "https://groups.roblox.com/v2/users/" + user + "/groups/roles", json -> {
            LuaTable rows = table(a.L);
            try {
                JsonElement data = JsonParser.parseString(json).getAsJsonObject().get("data");
                if (data != null && data.isJsonArray()) {
                    int i = 1;
                    for (JsonElement row : data.getAsJsonArray()) {
                        JsonObject o = row.getAsJsonObject();
                        JsonObject group = o.getAsJsonObject("group");
                        JsonObject role = o.getAsJsonObject("role");
                        LuaTable item = table(a.L);
                        item.setstr(a.L, "Id", group.get("id").getAsDouble());
                        item.setstr(a.L, "Name", group.get("name").getAsString());
                        item.setstr(a.L, "Rank", role.get("rank").getAsDouble());
                        item.setstr(a.L, "Role", role.get("name").getAsString());
                        item.setstr(a.L, "EmblemId", 0.0);
                        item.setstr(a.L, "EmblemUrl", emblemUrl(group.get("id").getAsLong()));
                        item.setstr(a.L, "IsInClan", false);
                        item.setstr(a.L, "IsPrimary", o.has("isPrimaryGroup") && o.get("isPrimaryGroup").getAsBoolean());
                        rows.setnum(a.L, i++, item);
                    }
                }
            } catch (RuntimeException ignored) {}
            return rows;
        }, () -> table(a.L));
    }

    static int invite(RbxEnv env, Instance self, Args a) {
        Instance player = a.optInstance(1);
        self.event("GameInvitePromptClosed").fire(player);
        return 0;
    }

    static int teleport(RbxEnv env, Instance self, Args a) {
        double place = a.number(1);
        Instance who = a.optInstance(2);
        if (place != 0) {
            if (!env.client) return 0;
            self.event("TeleportInitFailed").fire(who, RbxEnumItem.get("TeleportResult", "Failure").toLua(), "Cannot Teleport in the Roblox Studio.");
            throw a.fail("Cannot Teleport in the Roblox Studio.");
        }
        if (who instanceof Player player) env.players().spawnCharacter(player);
        else if (env.localPlayer != null) env.players().spawnCharacter(env.localPlayer);
        return 0;
    }

    static int teleportAsync(RbxEnv env, Instance self, Args a) {
        a.need(2);
        a.number(1);
        if (!(a.get(2) instanceof LuaTable list) || list.getn() == 0) throw a.fail("Invalid list of players for teleport.");
        if (env.client) throw a.fail("Cannot Teleport in the Roblox Studio.");
        throw a.fail("All players in teleport request are already in progress or throttled.");
    }

    static int teleportQuiet(RbxEnv env, Instance self, Args a) {
        a.number(1);
        if (env.client) throw a.fail("Cannot Teleport in the Roblox Studio.");
        return 0;
    }

    static int nameFromId(RbxEnv env, Instance self, Args a) {
        long id = (long)a.number(1);
        String error = "Players:GetNameFromUserIdAsync() failed: ";
        if (id <= 0) throw a.fail("%sUnknown user", error);
        for (Player p : env.players().players()) if ((p.host == null ? p.userId : p.host.userId()) == id) return a.push(p.name);
        return identityAwait(env, a, PlayerIdentity.get("https://users.roblox.com/v1/users/" + id).thenApply(json -> new Object[]{luaText(json.get("name").getAsString())}), error);
    }

    static int idFromName(RbxEnv env, Instance self, Args a) {
        String name = a.string(1), error = "Players:GetUserIdFromNameAsync() failed: ";
        if (name.isBlank() || name.length() > 20) throw a.fail("%sUnknown user", error);
        for (Player p : env.players().players()) if (p.name.equalsIgnoreCase(name)) return a.push((double)(p.host == null ? p.userId : p.host.userId()));
        JsonObject body = new JsonObject();
        com.google.gson.JsonArray names = new com.google.gson.JsonArray(); names.add(name); body.add("usernames", names); body.addProperty("excludeBannedUsers", false);
        return identityAwait(env, a, PlayerIdentity.post("https://users.roblox.com/v1/usernames/users", body.toString()).thenApply(json -> {
            var data = json.getAsJsonArray("data");
            if (data == null || data.isEmpty()) throw new IllegalStateException("Unknown user");
            return new Object[]{data.get(0).getAsJsonObject().get("id").getAsDouble()};
        }), error);
    }

    static int thumbnail(RbxEnv env, Instance self, Args a) {
        long id = (long)a.number(1);
        RbxEnumItem type = RbxEnumItem.from(a.get(2)), size = RbxEnumItem.from(a.get(3));
        if (id <= 0 || type == null || !type.enumType.name.equals("ThumbnailType") || size == null || !size.enumType.name.equals("ThumbnailSize")) throw a.fail("Invalid thumbnail arguments");
        String kind = switch (type.name) { case "HeadShot" -> "AvatarHeadShot"; case "AvatarBust" -> "AvatarBust"; default -> "Avatar"; };
        String dimensions = size.name.startsWith("Size") ? size.name.substring(4) : "150x150";
        int cross = dimensions.indexOf('x');
        a.push("rbxthumb://type=" + kind + "&id=" + id + "&w=" + dimensions.substring(0, cross) + "&h=" + dimensions.substring(cross + 1));
        a.push(true);
        a.push(false);
        return 3;
    }

    static String luaText(String value) {
        return new String(value.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
    }

    static int identityAwait(RbxEnv env, Args a, CompletableFuture<Object[]> future, String prefix) {
        if (a.L.lua_isyieldable() == 0) throw a.fail("attempt to yield across metamethod/C-call boundary");
        State st = state(env);
        if (st.pending >= 64) throw a.fail("Too many pending Roblox player requests");
        st.pending++;
        future.whenComplete((value, error) -> env.post(() -> {
            st.pending--;
            if (env.closed) return;
            if (error == null) env.scheduler.resumeWith(a.L, value);
            else {
                Throwable cause = error; while (cause.getCause() != null) cause = cause.getCause();
                env.scheduler.resumeError(a.L, prefix + (cause.getMessage() == null ? "Unable to retrieve Roblox player information" : cause.getMessage()));
            }
        }));
        return a.L.lua_yield(0);
    }

    static int preload(RbxEnv env, Instance self, Args a) {
        Object raw = a.required(1);
        LinkedHashMap<String, String> ids = new LinkedHashMap<>();
        if (raw instanceof LuaTable t) {
            Object[] kv = new Object[2];
            for (int it = 0; (it = t.rawiter(it, kv)) >= 0; ) {
                if (kv[1] instanceof String s) {
                    if (s.equals("rbxassetid://0")) ids.put(s, "image");
                    else addId(ids, s, "image");
                } else {
                    Instance inst = Instance.from(kv[1]);
                    if (inst != null) walk(env, inst, ids);
                }
            }
        } else if (raw instanceof String s) addId(ids, s, "image");
        else {
            Instance inst = Instance.from(raw);
            if (inst != null) walk(env, inst, ids);
        }
        Object cb = a.get(2);
        if (cb != null && !(cb instanceof Closure)) throw a.fail("Unable to cast %s to function", RbxEnv.typeName(a.L, cb));
        if (ids.isEmpty()) return 0;
        if (a.L.lua_isyieldable() == 0) throw a.fail("attempt to yield across metamethod/C-call boundary");
        State st = state(env);
        if (ids.size() > 1024 || st.queue.get() + ids.size() > 4096) throw a.fail("ContentProvider request queue is full");
        LinkedHashMap<String, Boolean> results = new LinkedHashMap<>();
        if (cb != null) env.pins.add(cb);
        st.queue.addAndGet(ids.size());
        for (Map.Entry<String, String> entry : ids.entrySet()) {
            String id = entry.getKey();
            java.util.function.Consumer<Boolean> done = ok -> env.post(() -> {
                if (env.closed || results.containsKey(id)) return;
                results.put(id, Boolean.TRUE.equals(ok));
                if (st.fetch.size() >= 4096) st.fetch.remove(st.fetch.keySet().iterator().next());
                String status = Boolean.TRUE.equals(ok) ? "Success" : "Failure";
                st.fetch.put(id, status); st.queue.decrementAndGet();
                if (cb instanceof Closure fn) env.scheduler.spawnCall(fn, new Object[]{id, RbxEnumItem.get("AssetFetchStatus", status).toLua()});
                if (results.size() == ids.size()) { env.pins.remove(cb); env.scheduler.resumeWith(a.L, new Object[0]); }
            });
            if (id.equals("rbxassetid://0")) { done.accept(false); continue; }
            try { env.host.preloadContent(entry.getValue(), id, done); }
            catch (RuntimeException ex) { done.accept(false); }
        }
        return a.L.lua_yield(0);
    }
    static void walk(RbxEnv env, Instance inst, Map<String, String> ids) {
        ArrayDeque<Instance> todo = new ArrayDeque<>(); todo.add(inst); int count = 0;
        while (!todo.isEmpty()) {
            Instance next = todo.removeLast();
            if (++count > 20000) throw new IllegalArgumentException("ContentProvider instance limit exceeded");
            grab(env, next, ids, IMAGE_PROPS, "image");
            grab(env, next, ids, new String[]{"SoundId"}, "sound");
            grab(env, next, ids, new String[]{"AnimationId"}, "animation");
            grab(env, next, ids, new String[]{"MeshId"}, "mesh");
            todo.addAll(next.children);
        }
    }
    static void grab(RbxEnv env, Instance inst, Map<String, String> ids, String[] names, String kind) {
        for (String name : names) if (inst.cls.member(name) != null) addId(ids, contentId(TextChatServices.read(env, inst, name)), kind);
    }
    static void addId(Map<String, String> ids, String id, String kind) {
        if (id == null || id.isEmpty() || id.equals("0") || id.equals("rbxassetid://0")) return;
        if (ids.size() >= 1024 && !ids.containsKey(id)) throw new IllegalArgumentException("ContentProvider request queue is full");
        if (!ids.containsKey(id) || !kind.equals("image")) ids.put(id, kind);
    }

    static String contentId(Object value) {
        if (value instanceof String s) return s;
        RbxContent content = RbxContent.from(value);
        return content == null ? null : content.uri;
    }

    static int fetchStatus(RbxEnv env, Instance self, Args a) {
        String id = a.string(1);
        String name = state(env).fetch.getOrDefault(id, "None");
        return a.push(RbxEnumItem.get("AssetFetchStatus", name).toLua());
    }

    static String localeId(Instance s, String name) {
        Object v = s.gen.get(name);
        return v instanceof String text && !text.isEmpty() ? text : "en-us";
    }

    static int count(Instance root, int n) {
        if (root == null || n >= 100000) return n;
        n++;
        for (Instance child : root.children) n = count(child, n);
        return n;
    }

    static int remoteTable(RbxEnv env, Args a, String url, java.util.function.Function<String, Object> ok, java.util.function.Supplier<Object> fallback) {
        if (a.L.lua_isyieldable() == 0) return a.push(fallback.get());
        State st = state(env);
        st.pending++;
        LuaState thread = a.L;
        httpGet(url).whenComplete((body, error) -> env.post(() -> {
            st.pending--;
            if (env.closed) return;
            Object value = error == null ? ok.apply(body) : fallback.get();
            env.scheduler.resumeWith(thread, new Object[] {value});
        }));
        return thread.lua_yield(0);
    }

    static int remoteTable(RbxEnv env, Args a, String url, java.util.function.Function<String, Object> ok, java.util.function.Supplier<Object> fallback, java.util.function.Function<String, String> failText) {
        if (a.L.lua_isyieldable() == 0) return a.push(fallback.get());
        State st = state(env);
        st.pending++;
        LuaState thread = a.L;
        httpGet(url).whenComplete((body, error) -> env.post(() -> {
            st.pending--;
            if (env.closed) return;
            if (error == null) { env.scheduler.resumeWith(thread, new Object[] {ok.apply(body)}); return; }
            Throwable cause = error;
            while (cause.getCause() != null) cause = cause.getCause();
            String message = cause.getMessage();
            String text = message != null && message.startsWith("status ") ? failText.apply(message.substring(7)) : null;
            if (text != null) env.scheduler.resumeError(thread, text);
            else env.scheduler.resumeWith(thread, new Object[] {fallback.get()});
        }));
        return thread.lua_yield(0);
    }

    static int remotePost(RbxEnv env, Args a, String url, String body, java.util.function.Function<String, Object> ok, java.util.function.Supplier<Object> fallback) {
        if (a.L.lua_isyieldable() == 0) return a.push(fallback.get());
        State st = state(env);
        st.pending++;
        LuaState thread = a.L;
        httpPost(url, body).whenComplete((text, error) -> env.post(() -> {
            st.pending--;
            if (env.closed) return;
            Object value = error == null ? ok.apply(text) : fallback.get();
            env.scheduler.resumeWith(thread, new Object[] {value});
        }));
        return thread.lua_yield(0);
    }

    static CompletableFuture<String> httpGet(String url) {
        if (!HTTP_LIMIT.tryAcquire()) return CompletableFuture.failedFuture(new IllegalStateException("busy"));
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(12)).header("Accept", "application/json").GET().build();
        return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((r, t) -> HTTP_LIMIT.release()).thenApply(r -> {
            if (r.statusCode() != 200) throw new IllegalStateException("status " + r.statusCode());
            return r.body();
        });
    }

    static CompletableFuture<String> httpPost(String url, String body) {
        if (!HTTP_LIMIT.tryAcquire()) return CompletableFuture.failedFuture(new IllegalStateException("busy"));
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(12)).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((r, t) -> HTTP_LIMIT.release()).thenApply(r -> {
            if (r.statusCode() != 200) throw new IllegalStateException("status " + r.statusCode());
            return r.body();
        });
    }

    static LuaTable table(LuaState L) {
        return new LuaTable(L, 0, 4);
    }

    static Object[] call(RbxEnv env, Object fn, Object[] args) {
        Object[] box = new Object[1];
        LuaState worker = env.scheduler.newThread(env.currentScript());
        worker.pushvalueRaw(fn);
        for (Object arg : args) worker.pushvalueRaw(arg);
        env.scheduler.onComplete(worker, (thread, status) -> {
            if (status != com.roblocraft.luau.vm.Lua.LUA_OK) return;
            int n = thread.lua_gettop();
            Object[] out = new Object[n];
            for (int i = 0; i < n; i++) out[i] = thread.luaA_toobject(i + 1);
            box[0] = out;
        });
        env.scheduler.resume(worker, args.length);
        return box[0] instanceof Object[] out ? out : new Object[0];
    }
}
