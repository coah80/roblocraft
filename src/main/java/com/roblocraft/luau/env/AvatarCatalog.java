package com.roblocraft.luau.env;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.roblocraft.luau.env.types.RbxCatalogSearchParams;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

final class AvatarCatalog {
    private static final String DETAILS = "https://catalog.roblox.com/v1/catalog/items/details", SEARCH = "https://catalog.roblox.com/v2/search/items/details?";
    private static final int[] LIMITS = {10, 28, 30, 50, 60, 100, 120};
    private static final Set<String> SKIP = Set.of("Taxonomy", "ItemCreatedUtc");
    private static final Map<String, String> ACCESSORIES = Map.ofEntries(
        Map.entry("Hat", "Hat"), Map.entry("HairAccessory", "Hair"), Map.entry("FaceAccessory", "Face"), Map.entry("NeckAccessory", "Neck"),
        Map.entry("ShoulderAccessory", "Shoulder"), Map.entry("FrontAccessory", "Front"), Map.entry("BackAccessory", "Back"), Map.entry("WaistAccessory", "Waist"),
        Map.entry("TShirtAccessory", "TShirt"), Map.entry("ShirtAccessory", "Shirt"), Map.entry("PantsAccessory", "Pants"), Map.entry("JacketAccessory", "Jacket"),
        Map.entry("SweaterAccessory", "Sweater"), Map.entry("ShortsAccessory", "Shorts"), Map.entry("LeftShoeAccessory", "LeftShoe"), Map.entry("RightShoeAccessory", "RightShoe"),
        Map.entry("DressSkirtAccessory", "DressSkirt"), Map.entry("EyebrowAccessory", "Eyebrow"), Map.entry("EyelashAccessory", "Eyelash"));
    private static final int MAX_ITEMS = 100, MAX_RETRIES = 9;
    private static final long QUEUE_MILLIS = 60;
    private static volatile String csrf = "0";
    private record Wanted(String type, long id, CompletableFuture<String> done) {}
    private static final java.util.ArrayList<Wanted> WANTED = new java.util.ArrayList<>();

    private AvatarCatalog() {}

    private static final class Pages extends Instance {
        final String query;
        JsonArray page;
        String next;

        Pages(RbxEnv env, ClassDesc cls, String query, JsonObject first) {
            super(env, cls);
            this.query = query;
            this.name = cls.name;
            take(first);
        }

        void take(JsonObject response) {
            page = response.has("data") && response.get("data").isJsonArray() ? response.getAsJsonArray("data") : new JsonArray();
            JsonElement cursor = response.get("nextPageCursor");
            next = cursor == null || cursor.isJsonNull() ? null : cursor.getAsString();
        }
    }

    static void register(RbxEnv env) {
        ClassDesc service = env.cls("AvatarEditorService"), pages = env.cls("CatalogPages");
        if (service == null || pages == null) return;
        HumanoidDescriptions.putBoth(service, "GetItemDetailsAsync", "GetItemDetails", AvatarCatalog::single);
        HumanoidDescriptions.putBoth(service, "GetBatchItemDetailsAsync", "GetBatchItemDetails", AvatarCatalog::batch);
        HumanoidDescriptions.putBoth(service, "SearchCatalogAsync", "SearchCatalog", AvatarCatalog::search);
        service.method("GetAccessoryType", (e, s, a) -> {
            RbxEnumItem type = RbxEnumItem.from(a.get(1));
            return a.push(RbxEnumItem.get("AccessoryType", type == null ? "Unknown" : ACCESSORIES.getOrDefault(type.name, "Unknown")).toLua());
        });
        pages.method("GetCurrentPage", (e, s, a) -> a.push(items(e, ((Pages) s).page)));
        pages.yielding("AdvanceToNextPageAsync", AvatarCatalog::advance);
        pages.readonly("IsFinished", "bool", (e, s) -> ((Pages) s).next == null);
    }

    private static CompletableFuture<String> queued(String type, long id) {
        CompletableFuture<String> done = new CompletableFuture<>();
        boolean first;
        synchronized (WANTED) {
            first = WANTED.isEmpty();
            WANTED.add(new Wanted(type, id, done));
        }
        if (first) flushLater();
        return done;
    }

    private static void flushLater() {
        CompletableFuture.delayedExecutor(QUEUE_MILLIS, TimeUnit.MILLISECONDS).execute(AvatarCatalog::flush);
    }

    private static void flush() {
        java.util.ArrayList<Wanted> taken;
        boolean more;
        synchronized (WANTED) {
            int n = Math.min(WANTED.size(), MAX_ITEMS);
            taken = new java.util.ArrayList<>(WANTED.subList(0, n));
            WANTED.subList(0, n).clear();
            more = !WANTED.isEmpty();
        }
        if (more) flushLater();
        StringBuilder body = new StringBuilder("{\"items\":[");
        for (int i = 0; i < taken.size(); i++) body.append(i == 0 ? "" : ",").append("{\"itemType\":\"").append(taken.get(i).type).append("\",\"id\":").append(taken.get(i).id).append("}");
        details(body.append("]}").toString(), true, 0).whenComplete((text, error) -> {
            if (error != null) {
                for (Wanted w : taken) w.done.completeExceptionally(error);
                return;
            }
            try {
                JsonArray data = JsonParser.parseString(text).getAsJsonObject().getAsJsonArray("data");
                Map<String, String> found = new java.util.HashMap<>();
                if (data != null) for (JsonElement element : data) {
                    JsonObject object = element.getAsJsonObject();
                    found.put(object.get("itemType").getAsString() + ":" + object.get("id").getAsLong(), object.toString());
                }
                for (Wanted w : taken) w.done.complete(found.getOrDefault(w.type + ":" + w.id, "{}"));
            } catch (RuntimeException ex) {
                for (Wanted w : taken) w.done.completeExceptionally(ex);
            }
        });
    }

    private static CompletableFuture<Void> backoff(HttpResponse<String> response, int tries) {
        long seconds = 1L << tries;
        try {
            seconds = Long.parseLong(response.headers().firstValue("retry-after").orElse(Long.toString(seconds)));
        } catch (NumberFormatException ignored) {}
        return CompletableFuture.runAsync(() -> {}, CompletableFuture.delayedExecutor(Math.max(1, Math.min(seconds, 30)), TimeUnit.SECONDS));
    }

    private static CompletableFuture<String> details(String body, boolean retry, int tries) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(DETAILS)).timeout(Duration.ofSeconds(12)).header("Content-Type", "application/json").header("x-csrf-token", csrf).POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return PlatformServices.HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenCompose(r -> {
            if (r.statusCode() == 403 && retry) {
                csrf = r.headers().firstValue("x-csrf-token").orElse(csrf);
                return details(body, false, tries);
            }
            if (r.statusCode() == 429 && tries < MAX_RETRIES) return backoff(r, tries).thenCompose(v -> details(body, retry, tries + 1));
            if (r.statusCode() != 200) return CompletableFuture.failedFuture(new IllegalStateException(String.valueOf(r.statusCode())));
            return CompletableFuture.completedFuture(r.body());
        });
    }

    private static int await(RbxEnv env, Args a, CompletableFuture<String> request, String failure, Consumer<JsonObject> done) {
        if (a.L.lua_isyieldable() == 0) throw a.fail("attempt to yield across metamethod/C-call boundary");
        LuaState thread = a.L;
        PlatformServices.State state = PlatformServices.state(env);
        state.pending++;
        request.whenComplete((body, error) -> env.post(() -> {
            state.pending--;
            if (env.closed) return;
            if (error != null) {
                Throwable cause = error.getCause() == null ? error : error.getCause();
                env.scheduler.resumeError(thread, failure + cause.getMessage());
                return;
            }
            try {
                done.accept(JsonParser.parseString(body).getAsJsonObject());
            } catch (RuntimeException ex) {
                env.scheduler.resumeError(thread, failure + ex.getMessage());
            }
        }));
        return thread.lua_yield(0);
    }

    private static String itemType(Args a, int n) {
        RbxEnumItem type = RbxEnumItem.from(a.get(n));
        if (type == null || !type.isA("AvatarItemType")) throw a.fail("Unable to cast to AvatarItemType");
        return type.name;
    }

    private static int single(RbxEnv env, Instance self, Args a) {
        long id = (long) a.number(1);
        String type = itemType(a, 2), failure = "AvatarEditorService::getItemDetails failed: HTTP request failed with status code: ";
        LuaState thread = a.L;
        return await(env, a, queued(type, id), failure, object -> {
            if (!object.has("id")) {
                env.scheduler.resumeError(thread, failure + "400");
                return;
            }
            LuaTable item = item(env, object);
            boolean offSale = object.has("isOffSale") && object.get("isOffSale").getAsBoolean(), resold = object.has("hasResellers") && object.get("hasResellers").getAsBoolean();
            item.setstr(env.L, "Owned", false);
            item.setstr(env.L, "IsPurchasable", !offSale || resold);
            if (object.has("creatorTargetId")) item.setstr(env.L, "ExpectedSellerId", object.get("creatorTargetId").getAsDouble());
            env.scheduler.resumeWith(thread, new Object[] {item});
        });
    }

    private static int batch(RbxEnv env, Instance self, Args a) {
        if (!(a.required(1) instanceof LuaTable ids)) throw a.fail("Unable to cast value to Array");
        String type = itemType(a, 2);
        StringBuilder body = new StringBuilder("{\"items\":[");
        for (int i = 1; i <= ids.getn(); i++) {
            if (ids.getnum(i) instanceof Double id) body.append(i == 1 ? "" : ",").append("{\"itemType\":\"").append(type).append("\",\"id\":").append(id.longValue()).append("}");
        }
        LuaState thread = a.L;
        return await(env, a, details(body.append("]}").toString(), true, 0), "AvatarEditorService::getBatchItemDetails failed: HTTP request failed with status code: ", response -> {
            JsonArray data = response.getAsJsonArray("data");
            env.scheduler.resumeWith(thread, new Object[] {items(env, data == null ? new JsonArray() : data)});
        });
    }

    private static CompletableFuture<String> get(String url) {
        return get(url, 0);
    }

    private static CompletableFuture<String> get(String url, int tries) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(12)).header("Accept", "application/json").GET().build();
        return PlatformServices.HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenCompose(r -> {
            if (r.statusCode() == 429 && tries < MAX_RETRIES) return backoff(r, tries).thenCompose(v -> get(url, tries + 1));
            return r.statusCode() == 200 ? CompletableFuture.completedFuture(r.body()) : CompletableFuture.failedFuture(new IllegalStateException(String.valueOf(r.statusCode())));
        });
    }

    private static int search(RbxEnv env, Instance self, Args a) {
        RbxCatalogSearchParams params = RbxCatalogSearchParams.from(a.get(1));
        if (params == null) throw a.fail("Unable to cast to CatalogSearchParams");
        String query = query(params);
        LuaState thread = a.L;
        return await(env, a, get(SEARCH + query), "AvatarEditorService::searchCatalog failed: HTTP request failed with status code: ", response -> {
            Pages pages = new Pages(env, env.cls("CatalogPages"), query, response);
            env.scheduler.resumeWith(thread, new Object[] {pages.userdata(env)});
        });
    }

    private static int advance(RbxEnv env, Instance self, Args a) {
        Pages pages = (Pages) self;
        if (pages.next == null) throw a.fail("Pages.IsFinished is true so AdvanceToNextPageAsync cannot be called");
        LuaState thread = a.L;
        return await(env, a, get(SEARCH + pages.query + "&cursor=" + encode(pages.next)), "AvatarEditorService::searchCatalog failed: HTTP request failed with status code: ", response -> {
            boolean was = pages.next == null;
            pages.take(response);
            if (was != (pages.next == null)) pages.changed("IsFinished");
            env.scheduler.resumeWith(thread, new Object[0]);
        });
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    private static String query(RbxCatalogSearchParams p) {
        int limit = LIMITS[LIMITS.length - 1];
        for (int allowed : LIMITS) {
            if (allowed < p.limit) continue;
            limit = allowed;
            break;
        }
        StringBuilder q = new StringBuilder("limit=").append(limit);
        if (!p.searchKeyword.isEmpty()) q.append("&keyword=").append(encode(p.searchKeyword));
        if (!p.creatorName.isEmpty()) q.append("&creatorName=").append(encode(p.creatorName));
        if (p.creatorId != 0) q.append("&creatorTargetId=").append(p.creatorId);
        if (!"All".equals(p.creatorType.name)) q.append("&creatorType=").append(p.creatorType.name);
        for (RbxEnumItem type : p.assetTypes) q.append("&assetTypeIds=").append(type.value);
        for (RbxEnumItem type : p.bundleTypes) q.append("&bundleTypeIds=").append(type.value);
        if (p.minPrice != 0) q.append("&minPrice=").append(p.minPrice);
        if (p.maxPrice != Integer.MAX_VALUE) q.append("&maxPrice=").append(p.maxPrice);
        if (p.includeOffSale) q.append("&includeNotForSale=true");
        if (!"None".equals(p.categoryFilter.name)) q.append("&category=").append(p.categoryFilter.name);
        if (!"All".equals(p.salesTypeFilter.name)) q.append("&salesTypeFilter=").append(p.salesTypeFilter.value);
        int sort = switch (p.sortType.name) {
            case "MostFavorited" -> 1;
            case "Bestselling" -> 2;
            case "RecentlyCreated" -> 3;
            case "PriceLowToHigh" -> 4;
            case "PriceHighToLow" -> 5;
            default -> 0;
        };
        if (sort != 0) q.append("&sortType=").append(sort);
        if (sort == 1 || sort == 2) q.append("&sortAggregation=").append(switch (p.sortAggregation.name) {
            case "PastDay" -> 1;
            case "PastWeek" -> 3;
            case "PastMonth" -> 4;
            default -> 5;
        });
        return q.toString();
    }

    private static LuaTable items(RbxEnv env, JsonArray rows) {
        LuaTable out = new LuaTable(env.L, rows.size(), 0);
        int i = 0;
        for (JsonElement row : rows) if (row.isJsonObject()) out.setnum(env.L, ++i, item(env, row.getAsJsonObject()));
        return out;
    }

    private static String upper(String key) {
        return key.isEmpty() ? key : Character.toUpperCase(key.charAt(0)) + key.substring(1);
    }

    private static LuaTable item(RbxEnv env, JsonObject object) {
        LuaTable out = new LuaTable(env.L, 0, object.size());
        boolean bundle = object.has("itemType") && "Bundle".equals(object.get("itemType").getAsString());
        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            String key = upper(entry.getKey());
            JsonElement value = entry.getValue();
            if (SKIP.contains(key) || value.isJsonNull()) continue;
            if (key.equals("AssetType") && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) out.setstr(env.L, key, enumName("AssetType", value.getAsInt()));
            else if (key.equals("BundleType") && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) out.setstr(env.L, key, enumName("BundleType", value.getAsInt()));
            else if (key.equals("BundledItems")) {
                if (!bundle) continue;
                LuaTable items = new LuaTable(env.L, value.getAsJsonArray().size(), 0);
                int i = 0;
                for (JsonElement row : value.getAsJsonArray()) {
                    LuaTable member = item(env, row.getAsJsonObject());
                    member.setstr(env.L, "Owned", false);
                    items.setnum(env.L, ++i, member);
                }
                out.setstr(env.L, key, items);
            } else out.setstr(env.L, key, value(env, value));
        }
        return out;
    }

    private static String enumName(String enumName, int value) {
        RbxEnumItem item = RbxEnumItem.byValue(enumName, value);
        return item == null ? String.valueOf(value) : item.name;
    }

    private static Object value(RbxEnv env, JsonElement value) {
        if (value.isJsonNull()) return null;
        if (value.isJsonObject()) return item(env, value.getAsJsonObject());
        if (value.isJsonArray()) {
            LuaTable out = new LuaTable(env.L, value.getAsJsonArray().size(), 0);
            int i = 0;
            for (JsonElement row : value.getAsJsonArray()) out.setnum(env.L, ++i, value(env, row));
            return out;
        }
        var primitive = value.getAsJsonPrimitive();
        if (primitive.isBoolean()) return primitive.getAsBoolean();
        return primitive.isNumber() ? (Object) primitive.getAsDouble() : primitive.getAsString();
    }
}
