package com.roblocraft.luau.env;

import com.google.gson.*;
import com.roblocraft.luau.vm.LuaTable;
import java.util.*;
import java.util.regex.*;

final class Localization {
    private Localization() {}
    static void register(RbxEnv env) {
        ClassDesc service = env.cls("LocalizationService"), table = env.cls("LocalizationTable"), translator = env.cls("Translator");
        service.yielding("GetTranslatorForPlayerAsync", (e, s, a) -> { a.instance(1); return translator(e, a, null, "en-us"); })
            .yielding("GetTranslatorForLocaleAsync", (e, s, a) -> translator(e, a, null, locale(a.string(1))));
        table.method("GetTranslator", (e, s, a) -> translator(e, a, s, locale(a.string(1))))
            .method("SetEntries", (e, s, a) -> {
                if (!(a.required(1) instanceof LuaTable)) throw a.fail("Unable to cast to Array");
                String json = MemoryStores.encode(a, a.get(1));
                JsonElement entries = JsonParser.parseString(json);
                if (!entries.isJsonArray() || entries.getAsJsonArray().size() > 1024) throw a.fail("Invalid localization entries");
                for (JsonElement entry : entries.getAsJsonArray()) if (!entry.isJsonObject()) throw a.fail("Invalid localization entry");
                s.gen.put("_LocalizationEntries", json); s.changed("Contents"); return 0;
            }).method("GetEntries", (e, s, a) -> a.push(MemoryStores.decode(a, rows(s).toString())))
            .method("GetContents", (e, s, a) -> a.push(contents(s)))
            .method("GetString", (e, s, a) -> {
                a.need(2);
                String locale = locale(a.string(1)), key = a.string(2);
                for (JsonElement row : rows(s)) {
                    JsonObject o = row.getAsJsonObject();
                    if (!key.equals(string(o, "Key"))) continue;
                    JsonObject values = values(o);
                    if (values.has(locale)) return a.push(values.get(locale).getAsString());
                }
                a.L.lua_pushnil();
                return 1;
            })
            .method("SetEntry", (e, s, a) -> {
                a.need(4);
                JsonArray rows = rows(s);
                JsonObject row = rowFor(rows, a.string(1), a.string(2), a.string(3));
                JsonElement values = a.get(4) instanceof LuaTable ? JsonParser.parseString(MemoryStores.encode(a, a.get(4))) : new JsonObject();
                row.add("Values", values.isJsonObject() ? values : new JsonObject());
                return save(s, rows);
            })
            .method("SetEntryValue", (e, s, a) -> {
                a.need(5);
                JsonArray rows = rows(s);
                values(rowFor(rows, a.string(1), a.string(2), a.string(3))).addProperty(locale(a.string(4)), a.string(5));
                return save(s, rows);
            })
            .method("RemoveEntry", (e, s, a) -> {
                a.need(3);
                JsonArray rows = rows(s);
                JsonObject row = rowFor(rows, a.string(1), a.string(2), a.string(3));
                rows.remove(row);
                return save(s, rows);
            })
            .method("RemoveEntryValue", (e, s, a) -> {
                a.need(4);
                JsonArray rows = rows(s);
                values(rowFor(rows, a.string(1), a.string(2), a.string(3))).remove(locale(a.string(4)));
                return save(s, rows);
            })
            .method("RemoveKey", (e, s, a) -> {
                a.need(1);
                JsonArray rows = rows(s), kept = new JsonArray();
                for (JsonElement row : rows) if (!a.string(1).equals(string(row.getAsJsonObject(), "Key"))) kept.add(row);
                return save(s, kept);
            })
            .method("RemoveTargetLocale", (e, s, a) -> {
                a.need(1);
                JsonArray rows = rows(s);
                for (JsonElement row : rows) values(row.getAsJsonObject()).remove(locale(a.string(1)));
                return save(s, rows);
            })
            .method("SetEntryKey", (e, s, a) -> field(s, a, "Key"))
            .method("SetEntrySource", (e, s, a) -> field(s, a, "Source"))
            .method("SetEntryContext", (e, s, a) -> field(s, a, "Context"))
            .method("SetEntryExample", (e, s, a) -> field(s, a, "Example"))
            .method("SetContents", (e, s, a) -> {
                String json = a.string(1);
                if (json.length() > 32768) throw a.fail("LocalizationTable exceeds size limit");
                try { if (!JsonParser.parseString(json).isJsonArray()) throw new IllegalArgumentException(); }
                catch (RuntimeException ex) { throw a.fail("Invalid localization contents"); }
                JsonArray rows = new JsonArray();
                for (JsonElement row : JsonParser.parseString(json).getAsJsonArray()) if (row.isJsonObject()) rows.add(capitalized(row.getAsJsonObject()));
                return save(s, rows);
            });
        translator.readonly("LocaleId", "string", (e, s) -> s.gen.getOrDefault("LocaleId", "en-us"))
            .method("FormatByKey", (e, s, a) -> {
                String key = a.string(1), text = find(e, s, null, key, true);
                if (text == null) throw a.fail("Key %s not found for locale %s", key, s.gen.getOrDefault("LocaleId", "en-us"));
                return a.push(format(text, a.get(2)));
            }).method("Translate", (e, s, a) -> {
                if (a.get(2) == null) throw a.fail("Argument 2 missing or nil");
                if (a.get(1) == null) throw a.fail("Context must be an Instance.");
                Instance context = Instance.from(a.get(1));
                if (context == null) throw a.fail("Unable to cast value to Object");
                String source = a.string(2), translated = find(e, s, context, source, false);
                return a.push(translated == null ? source : translated);
            });
    }
    private static final String[] FIELDS = {"Key", "Source", "Context", "Example", "Values"};
    private static JsonObject capitalized(JsonObject in) {
        JsonObject out = new JsonObject();
        for (String field : FIELDS) {
            JsonElement value = in.has(field) ? in.get(field) : in.get(field.toLowerCase(Locale.ROOT));
            out.add(field, value != null ? value : field.equals("Values") ? new JsonObject() : new com.google.gson.JsonPrimitive(""));
        }
        return out;
    }
    private static JsonArray rows(Instance table) {
        JsonArray out = new JsonArray();
        try {
            for (JsonElement row : JsonParser.parseString(entries(table)).getAsJsonArray()) if (row.isJsonObject()) out.add(capitalized(row.getAsJsonObject()));
        } catch (RuntimeException ignored) {}
        return out;
    }
    private static JsonObject values(JsonObject row) {
        if (!row.has("Values") || !row.get("Values").isJsonObject()) row.add("Values", new JsonObject());
        return row.getAsJsonObject("Values");
    }
    private static JsonObject rowFor(JsonArray rows, String key, String source, String context) {
        for (JsonElement element : rows) {
            JsonObject row = element.getAsJsonObject();
            if (key.equals(string(row, "Key")) && source.equals(string(row, "Source")) && context.equals(string(row, "Context"))) return row;
        }
        JsonObject made = new JsonObject();
        made.addProperty("Key", key);
        made.addProperty("Source", source);
        made.addProperty("Context", context);
        made.addProperty("Example", "");
        made.add("Values", new JsonObject());
        rows.add(made);
        return made;
    }
    private static int save(Instance table, JsonArray rows) {
        table.gen.put("_LocalizationEntries", rows.toString());
        table.changed("Contents");
        return 0;
    }
    private static int field(Instance table, Args a, String name) {
        a.need(4);
        JsonArray rows = rows(table);
        rowFor(rows, a.string(1), a.string(2), a.string(3)).addProperty(name, a.string(4));
        return save(table, rows);
    }
    private static String contents(Instance table) {
        JsonArray out = new JsonArray();
        for (JsonElement element : rows(table)) {
            JsonObject row = element.getAsJsonObject(), made = new JsonObject();
            for (String field : FIELDS) {
                boolean blank = !field.equals("Values") && string(row, field).isEmpty();
                if (!blank || field.equals("Source")) made.add(field.toLowerCase(Locale.ROOT), row.get(field));
            }
            out.add(made);
        }
        return out.toString();
    }
    static String locale(String value) { return value.toLowerCase(Locale.ROOT).replace('_', '-'); }
    static String entries(Instance table) { return (String)table.gen.getOrDefault("_LocalizationEntries", "[]"); }
    static int translator(RbxEnv env, Args a, Instance table, String locale) {
        Instance translator = env.create("Translator");
        translator.gen.put("LocaleId", locale);
        if (table != null) translator.gen.put("_LocalizationTable", table);
        return a.pushInstance(translator);
    }
    static String find(RbxEnv env, Instance translator, Instance context, String value, boolean byKey) {
        ArrayList<Instance> tables = new ArrayList<>();
        Object specific = translator.gen.get("_LocalizationTable");
        if (specific instanceof Instance table) tables.add(table);
        else {
            for (Instance p = context; p != null; p = p.parent) {
                Instance table = Instance.from(TextChatServices.read(env, p, "RootLocalizationTable"));
                if (table != null && !tables.contains(table)) tables.add(table);
            }
            ArrayList<Instance> all = new ArrayList<>(); env.game.descendants(all);
            for (Instance table : all) if (table.isA("LocalizationTable") && !tables.contains(table)) tables.add(table);
        }
        String locale = (String)translator.gen.getOrDefault("LocaleId", "en-us");
        String fallback = null;
        for (Instance table : tables) {
            JsonArray entries;
            entries = rows(table);
            String best = null; int score = -1;
            for (JsonElement element : entries) {
                if (!element.isJsonObject()) continue;
                JsonObject row = element.getAsJsonObject();
                if (!value.equals(string(row, byKey ? "Key" : "Source"))) continue;
                String path = string(row, "Context");
                int rank = !byKey && !path.isEmpty() && context != null && (context.fullName().equals(path) || context.fullName().startsWith(path + ".")) ? path.length() : 0;
                if (!byKey && rank < score) continue;
                JsonObject values = row.has("Values") && row.get("Values").isJsonObject() ? row.getAsJsonObject("Values") : new JsonObject();
                String translated = values.has(locale) ? values.get(locale).getAsString() : null;
                if (translated == null && locale.contains("-")) { JsonElement language = values.get(locale.substring(0, locale.indexOf('-'))); if (language != null) translated = language.getAsString(); }
                String source = string(row, "Source");
                if (translated != null) { best = translated; score = rank; }
                if (fallback == null) fallback = source;
            }
            if (best != null) return best;
        }
        return fallback;
    }
    static String string(JsonObject object, String key) { JsonElement value = object.get(key); return value == null || value.isJsonNull() ? "" : value.getAsString(); }
    static String format(String text, Object args) {
        if (!(args instanceof LuaTable values)) return text;
        Matcher matcher = Pattern.compile("\\{([^{}:]+)(?::([^{}]+))?\\}").matcher(text);
        StringBuilder output = new StringBuilder();
        while (matcher.find()) {
            Object value = values.getstr(matcher.group(1));
            if (value == null) try { value = values.getnum(Integer.parseInt(matcher.group(1))); } catch (NumberFormatException ignored) {}
            String replacement = matcher.group();
            if (value != null) {
                replacement = value instanceof Double d ? com.roblocraft.luau.vm.LObject.num2str(d) : String.valueOf(value);
                if (value instanceof Double d && "int".equals(matcher.group(2))) replacement = Long.toString(d.longValue());
            }
            matcher.appendReplacement(output, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(output); return output.toString();
    }
}
