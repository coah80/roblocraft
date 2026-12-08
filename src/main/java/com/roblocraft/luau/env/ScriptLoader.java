package com.roblocraft.luau.env;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.HashMap;
import java.util.stream.Stream;

public final class ScriptLoader {
    private ScriptLoader() {}

    public static String readSource(Path p) throws IOException {
        byte[] b = Files.readAllBytes(p);
        int start = b.length >= 3 && (b[0] & 0xff) == 0xEF && (b[1] & 0xff) == 0xBB && (b[2] & 0xff) == 0xBF ? 3 : 0;
        return new String(b, start, b.length - start, StandardCharsets.ISO_8859_1);
    }

    static String[] classify(String fileName) {
        for (String ext : new String[] {".luau", ".lua"}) {
            if (!fileName.endsWith(ext)) continue;
            String base = fileName.substring(0, fileName.length() - ext.length());
            if (base.endsWith(".server")) return new String[] {base.substring(0, base.length() - 7), "Script"};
            if (base.endsWith(".client")) return new String[] {base.substring(0, base.length() - 7), "LocalScript"};
            return new String[] {base, "ModuleScript"};
        }
        return null;
    }

    static List<Path> list(Path dir) throws IOException {
        HashMap<String,Integer> order = new HashMap<>();
        var meta = MetaFile.read(dir.resolve(".child-order.json"));
        if (meta != null && meta.has("order") && meta.get("order").isJsonArray())
            for (var value : meta.getAsJsonArray("order")) {
                String name = MetaFile.text(value);
                if (name != null) order.putIfAbsent(name, order.size());
            }
        try (Stream<Path> s = Files.list(dir)) {
            return s.sorted(Comparator.<Path>comparingInt(p -> order.getOrDefault(p.getFileName().toString(), Integer.MAX_VALUE))
                .thenComparing(p -> p.getFileName().toString())).toList();
        }
    }

    public static List<Script> collect(RbxEnv env) {
        DefaultInputContexts.template(env);
        ArrayList<Script> scripts = new ArrayList<>();
        for (String svcName : new String[] {"Workspace", "ServerScriptService"}) {
            Instance svc = env.game.findService(svcName);
            if (svc != null) scripts.addAll(Script.collect(svc));
        }
        for (String rootName : Snap.ROOTS) {
            Instance service = env.game.findService(rootName);
            if (service == null) continue;
            for (Script s : Script.collect(service)) if ("Server".equals(s.runContext) && !scripts.contains(s)) scripts.add(s);
        }
        return scripts;
    }

    static Instance place(Instance parent, Instance built) {
        if (built == null || parent == null) return built;
        Instance existing = parent.findFirstChild(built.name, false);
        if (existing != null && existing != built && mergeable(existing, built)) {
            existing.loadParent(parent);
            if (existing instanceof Script dest && built instanceof Script src && (dest.source == null || dest.source.isEmpty())) {
                dest.source = src.source;
                dest.disabled = src.disabled;
                dest.runContext = src.runContext;
                for (Instance child : new ArrayList<>(built.children)) child.setParent(existing);
                return existing;
            }
            if (built instanceof Script && !(existing instanceof Script)) {
                built.setParent(existing);
                return built;
            }
            for (Instance child : new ArrayList<>(built.children)) child.setParent(existing);
            return existing;
        }
        built.setParent(parent);
        return built;
    }

    static boolean mergeable(Instance existing, Instance built) {
        if (existing.className().equals(built.className())) return true;
        return existing.className().equals(existing.name) && ("Folder".equals(built.className()) || built instanceof Script);
    }

    public static List<Script> load(RbxEnv env, Path root) throws IOException {
        env.suppressScriptStart = true;
        ModelFiles.prepare(env, root);
        if (env.syncModelLoad) {
            while (!ModelFiles.pump(env, 50_000_000L) || (env.dataStores != null && !env.dataStores.ready())) {
                if (env.modelBoot != null && !env.modelBoot.parse.isDone()) env.modelBoot.parse.join();
                else if (env.dataStores != null && !env.dataStores.ready()) {
                    try {
                        Thread.sleep(5);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
        return collect(env);
    }

    public static void runAll(RbxEnv env, List<Script> scripts) {
        env.suppressScriptStart = false;
        for (Script s : scripts) {
            if (s.disabled || s.destroyed() || s.started || "Client".equals(s.runContext)) continue;
            s.started = true;
            env.runScript(s, s.source);
        }
    }
}
