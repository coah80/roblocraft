package com.roblocraft.luau.env;

import com.google.gson.JsonObject;
import com.roblocraft.roblox.RbxModel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

public final class ImportFiles {
    private ImportFiles() {}

    public static final String MANIFEST = ".roblocraft-import.json";
    public static final long COMBINED_COMPRESSED = 512L * 1024 * 1024;
    public static final long COMBINED_EXPANDED = 2L * 1024 * 1024 * 1024;
    public static final int COMBINED_NODES = 4_000_000;
    static final int COLLAPSE_NODES = 20_000;
    public static final String[] EXTENSIONS = {".rbxlx", ".rbxmx", ".rbxl", ".rbxm"};
    static final Set<String> PARTIAL = Set.of(".part", ".crdownload", ".tmp");
    static final Set<String> RESERVED = Set.of("CON", "PRN", "AUX", "NUL", "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9");
    public static final String README_IMPORT = "Drop .rbxl, .rbxlx, .rbxm or .rbxmx files here to import them into this world.\n"
        + "Each file unpacks into a readable folder of .luau scripts and .rbxmx models next to itself,\n"
        + "and reloads automatically when the file is added, replaced or removed.\n"
        + "Hand-made Rojo-style folders load too.\n";
    public static final String README_PLUGINS = "Drop .rbxl, .rbxlx, .rbxm or .rbxmx files here to import them into every world on this install.\n"
        + "Each file unpacks into a readable folder of .luau scripts and .rbxmx models next to itself,\n"
        + "and reloads automatically when the file is added, replaced or removed.\n"
        + "Hand-made Rojo-style folders load too.\n";

    public static final class Entry {
        public String name;
        public Path dir;
        public Path source;
        public boolean folder;
        public String state = "loaded";
        public int nodes;
        public long unpacked;
        public String error;
        public Path folderDir;
    }

    public static final class Scan {
        public final List<Path> roots = new ArrayList<>();
        public final List<Entry> entries = new ArrayList<>();
        public final List<String> warnings = new ArrayList<>();
        public long compressed;
        public long expanded;
        public int nodes;
        public Path importDir;
        public Path pluginsDir;
        public RbxEnv env;

        public Entry entryOf(Path dir) {
            for (Entry e : entries) if (e.dir != null && e.dir.equals(dir)) return e;
            return null;
        }
    }

    public static boolean supported(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        for (String ext : EXTENSIONS) if (lower.endsWith(ext)) return true;
        return false;
    }

    public static String baseName(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        for (String ext : EXTENSIONS) if (lower.endsWith(ext)) return fileName.substring(0, fileName.length() - ext.length());
        return fileName;
    }

    public static boolean ignored(String fileName) {
        if (fileName.startsWith(".") || fileName.equalsIgnoreCase("README.txt")) return true;
        int dot = fileName.lastIndexOf('.');
        return dot >= 0 && PARTIAL.contains(fileName.substring(dot).toLowerCase(Locale.ROOT));
    }

    static List<Path> topEntries(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> !ignored(p.getFileName().toString())).sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
        }
    }

    public static void ensureDir(Path dir, String readme) throws IOException {
        Files.createDirectories(dir);
        Path file = dir.resolve("README.txt");
        if (!Files.exists(file)) Files.writeString(file, readme, StandardCharsets.UTF_8);
    }

    public static synchronized Scan scan(Path importDir, Path pluginsDir, String version, RbxEnv env) {
        Scan scan = new Scan();
        scan.importDir = importDir;
        scan.pluginsDir = pluginsDir;
        scan.env = env;
        if (pluginsDir != null) collect(scan, pluginsDir, version, true);
        if (importDir != null) collect(scan, importDir, version, false);
        return scan;
    }

    static void collect(Scan scan, Path dir, String version, boolean plugin) {
        try {
            ensureDir(dir, plugin ? README_PLUGINS : README_IMPORT);
        } catch (IOException e) {
            scan.warnings.add("Could not create " + (plugin ? "plugins" : "import") + " folder " + dir + ": " + e.getMessage());
            return;
        }
        List<Path> top;
        try {
            top = topEntries(dir);
        } catch (IOException e) {
            scan.warnings.add("Could not list " + dir + ": " + e.getMessage());
            return;
        }
        Set<String> present = new HashSet<>();
        for (Path p : top) present.add(p.getFileName().toString());
        for (Path p : top) {
            String fileName = p.getFileName().toString();
            if (Files.isDirectory(p)) continue;
            if (!supported(fileName)) continue;
            String base = baseName(fileName);
            Path target = dir.resolve(base);
            JsonObject manifest = manifest(target);
            boolean collided = false;
            if (manifest == null && Files.isDirectory(target)) {
                Path alt = dir.resolve(base + ".unpacked");
                if (manifest(alt) != null || !Files.isDirectory(alt)) {
                    target = alt;
                    manifest = manifest(alt);
                    collided = true;
                }
            }
            Entry e = new Entry();
            e.name = target.getFileName().toString();
            e.dir = target;
            e.source = p;
            e.folderDir = dir;
            e.unpacked = manifestTime(manifest);
            scan.entries.add(e);
            String hash;
            try {
                hash = sha256(p);
            } catch (IOException x) {
                e.state = "failed";
                e.error = x.getMessage();
                scan.warnings.add("Import " + fileName + " could not be read: " + x.getMessage());
                continue;
            }
            boolean missingCamera = manifest != null && manifest.has("skipped") && manifest.get("skipped").isJsonArray()
                && manifest.getAsJsonArray("skipped").asList().stream().anyMatch(s -> s.isJsonPrimitive() && s.getAsString().equals("Camera"));
            if (manifest != null && !missingCamera && manifest.has("childOrderFormat") && manifest.get("childOrderFormat").getAsInt()==1 && manifest.has("referenceFormat") && manifest.get("referenceFormat").getAsInt()==1 && hash.equals(manifest.has("sha256") ? manifest.get("sha256").getAsString() : "")) {
                e.nodes = manifest.has("nodes") ? manifest.get("nodes").getAsInt() : 0;
                scan.roots.add(target);
                continue;
            }
            if (collided) scan.warnings.add("Import " + fileName + " shares a name with a hand-made folder; unpacking into " + target.getFileName());
            try {
                unpack(scan, p, target, version, e, fileName.endsWith(".rbxl") || fileName.endsWith(".rbxlx"), hash);
            } catch (IOException x) {
                e.state = "failed";
                e.error = x.getMessage();
                scan.warnings.add("Import " + fileName + " failed: " + x.getMessage());
            }
        }
        for (Path p : top) {
            if (!Files.isDirectory(p)) continue;
            JsonObject manifest = manifest(p);
            if (manifest == null) {
                Entry e = new Entry();
                e.name = p.getFileName().toString();
                e.dir = p;
                e.folder = true;
                e.folderDir = dir;
                scan.entries.add(e);
                scan.roots.add(p);
                continue;
            }
            String source = manifest.has("source") ? manifest.get("source").getAsString() : "";
            if (!source.isEmpty() && !present.contains(source)) {
                Entry e = new Entry();
                e.name = p.getFileName().toString();
                e.dir = p;
                e.state = "removed";
                e.folderDir = dir;
                scan.entries.add(e);
                try {
                    backup(p, dir.resolve(".backup"), scan);
                    scan.warnings.add("Source file " + source + " was removed; its unpacked folder was moved to .backup");
                } catch (IOException x) {
                    scan.warnings.add("Could not back up " + p.getFileName() + ": " + x.getMessage());
                }
            }
        }
    }

    public static JsonObject manifest(Path dir) {
        Path file = dir.resolve(MANIFEST);
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > 1024 * 1024) return null;
            var el = com.google.gson.JsonParser.parseString(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
            return el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (Exception e) {
            return null;
        }
    }

    static long manifestTime(JsonObject manifest) {
        if (manifest == null || !manifest.has("unpacked")) return 0;
        try {
            return Instant.parse(manifest.get("unpacked").getAsString()).toEpochMilli();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    public static String sha256(Path file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return hex(md.digest(Files.readAllBytes(file)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    static String sha256(byte[] data) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (java.security.GeneralSecurityException e) {
            return "";
        }
    }

    static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format("%02x", x & 255));
        return sb.toString();
    }

    public static String encodeName(String name) {
        if (name.isEmpty()) return "%00";
        StringBuilder sb = new StringBuilder(name.length());
        int i = 0;
        while (i < name.length()) {
            char c = name.charAt(i);
            boolean encode = c == '%' || c == '<' || c == '>' || c == ':' || c == '"' || c == '/' || c == '\\' || c == '|' || c == '?' || c == '*'
                || c < 0x20 || c == 0x7f;
            if (i == 0 && c == '.') encode = true;
            if (i == name.length() - 1 && (c == '.' || c == ' ')) encode = true;
            if (encode) {
                for (byte b : Character.toString(c).getBytes(StandardCharsets.UTF_8)) sb.append('%').append(String.format("%02X", b & 255).toUpperCase(Locale.ROOT));
            } else sb.append(c);
            i++;
        }
        String encoded = sb.toString();
        String stem = encoded.contains(".") ? encoded.substring(0, encoded.indexOf('.')) : encoded;
        if (RESERVED.contains(stem.toUpperCase(Locale.ROOT)) && encoded.length() > 0)
            return "%" + String.format("%02X", (int) encoded.charAt(0)) + encoded.substring(1);
        return encoded;
    }

    public static String decodeName(String encoded) {
        if (encoded.indexOf('%') < 0) return encoded;
        StringBuilder sb = new StringBuilder(encoded.length());
        byte[] bytes = new byte[encoded.length()];
        int n = 0;
        for (int i = 0; i < encoded.length(); i++) {
            char c = encoded.charAt(i);
            if (c == '%' && i + 2 < encoded.length()) {
                try {
                    bytes[n++] = (byte) Integer.parseInt(encoded.substring(i + 1, i + 3), 16);
                    i += 2;
                    continue;
                } catch (NumberFormatException ignored) {
                }
            }
            if (n > 0) {
                sb.append(new String(bytes, 0, n, StandardCharsets.UTF_8));
                n = 0;
            }
            sb.append(c);
        }
        if (n > 0) sb.append(new String(bytes, 0, n, StandardCharsets.UTF_8));
        return sb.toString();
    }

    static String serviceName(RbxEnv env, RbxModel.Node node) {
        ClassDesc c = env == null ? null : env.cls(node.className);
        if (c == null || !c.service) return null;
        String name = node.name();
        if (!name.equals("?") && env.cls(name) != null && env.cls(name).service) return name;
        return node.className;
    }

    static boolean scriptKind(RbxModel.Node node) {
        return node.className.equals("Script") || node.className.equals("LocalScript") || node.className.equals("ModuleScript");
    }

    static String scriptSuffix(RbxModel.Node node) {
        return switch (node.className) {
            case "Script" -> ".server.luau";
            case "LocalScript" -> ".client.luau";
            default -> ".luau";
        };
    }

    static String bucketFor(RbxModel.Node node) {
        return switch (node.className) {
            case "Script", "ModuleScript" -> "ServerScriptService";
            case "LocalScript" -> "StarterPlayer/StarterPlayerScripts";
            case "ScreenGui" -> "StarterGui";
            case "Tool", "HopperBin" -> "StarterPack";
            default -> "Workspace";
        };
    }

    public static void unpack(Scan scan, Path file, Path target, String version, Entry entry, boolean place, String hash) throws IOException {
        byte[] data = Files.readAllBytes(file);
        RbxModel.Parsed parsed = RbxModel.parseStats(data, RbxModel.Limits.LARGE);
        int nodes = RbxModel.all(parsed.roots).size();
        if (scan.nodes + nodes > COMBINED_NODES) throw new IOException(file.getFileName() + " pushed imports over the combined node limit");
        if (scan.compressed + data.length > COMBINED_COMPRESSED) throw new IOException(file.getFileName() + " pushed imports over the combined size limit");
        if (scan.expanded + parsed.expanded > COMBINED_EXPANDED) throw new IOException(file.getFileName() + " pushed imports over the combined expanded size limit");
        scan.nodes += nodes;
        scan.compressed += data.length;
        scan.expanded += parsed.expanded;
        Path tmp = Files.createTempDirectory(file.getParent(), ".unpack-");
        try {
            TreeMap<String, String> placements = new TreeMap<>();
            int[] dropped = {0};
            RbxXml.Context refs = new RbxXml.Context(parsed.roots, "RBXIMPORT_" + java.util.UUID.randomUUID().toString().replace("-", "") + "_");
            Set<String> skipped = new java.util.LinkedHashSet<>();
            Map<Path,List<String>> loose = new LinkedHashMap<>();
            for (RbxModel.Node root : parsed.roots) {
                String bucket = place ? serviceName(scan.env, root) : null;
                if (place && bucket != null) {
                    writeDir(tmp, encodeName(bucket), root, scan.env, dropped, skipped, false, refs);
                    placements.put(root.name(), bucket);
                } else {
                    String b = place ? "Workspace" : bucketFor(root);
                    Path dir = tmp.resolve(b);
                    Files.createDirectories(dir);
                    Path child=writeChild(dir, root, scan.env, dropped, skipped, refs);
                    loose.computeIfAbsent(dir,k->new ArrayList<>()).add(child.getFileName().toString());
                    placements.put(root.name(), b);
                }
            }
            for(var group:loose.entrySet()){
                List<String> order=new ArrayList<>();
                JsonObject previous=MetaFile.read(group.getKey().resolve(".child-order.json"));
                if(previous!=null&&previous.has("order"))for(var name:previous.getAsJsonArray("order"))order.add(name.getAsString());
                order.addAll(group.getValue());
                writeOrder(group.getKey(),order);
            }
            JsonObject manifest = new JsonObject();
            manifest.addProperty("referenceFormat", 1);
            manifest.addProperty("childOrderFormat", 1);
            manifest.addProperty("source", file.getFileName().toString());
            manifest.addProperty("size", data.length);
            manifest.addProperty("sha256", hash);
            manifest.addProperty("unpacked", Instant.now().toString());
            manifest.addProperty("mod", version);
            manifest.addProperty("nodes", nodes);
            JsonObject rootsJ = new JsonObject();
            for (var e : placements.entrySet()) rootsJ.addProperty(e.getKey(), e.getValue());
            manifest.add("roots", rootsJ);
            manifest.addProperty("droppedRefs", dropped[0]);
            if (!skipped.isEmpty()) {
                var arr = new com.google.gson.JsonArray();
                for (String s : skipped) arr.add(s);
                manifest.add("skipped", arr);
            }
            if (!skipped.isEmpty()) scan.warnings.add("Skipped " + String.join(", ", skipped) + " subtree(s) while unpacking " + file.getFileName());
            JsonObject filesJ = new JsonObject();
            for (Path f : walk(tmp)) {
                if (f.getFileName().toString().equals(MANIFEST)) continue;
                filesJ.addProperty(tmp.relativize(f).toString().replace('\\', '/'), sha256(Files.readAllBytes(f)));
            }
            manifest.add("files", filesJ);
            Files.writeString(tmp.resolve(MANIFEST), manifest.toString() + "\n", StandardCharsets.UTF_8);
            commit(tmp, target, scan, entry);
            entry.nodes = nodes;
            entry.unpacked = Instant.now().toEpochMilli();
            if (!scan.roots.contains(target)) scan.roots.add(target);
        } finally {
            deleteRecursive(tmp);
        }
    }

    static JsonObject referenceMeta(JsonObject meta, RbxModel.Node node, RbxXml.Context refs) {
        if(meta==null)meta=new JsonObject();
        meta.addProperty("referent",refs.ids.get(node));
        JsonObject properties=new JsonObject();
        for(var entry:node.properties.entrySet())if(entry.getValue()!=null&&RbxXml.tagOf(node,entry.getKey(),entry.getValue()).equals("Ref")){
            String id=refs.reference(entry.getValue());
            if(id!=null)properties.addProperty(entry.getKey(),id);
        }
        if(properties.size()>0)meta.add("references",properties);
        if(node.properties.get("AttributesSerialize") instanceof String blob){
            JsonObject handles=new JsonObject();
            for(var entry:MetaFile.handleRefs(blob).entrySet()){
                String id=refs.reference(entry.getValue());
                if(id!=null)handles.addProperty(entry.getKey(),id);
            }
            if(handles.size()>0)meta.add("attributeRefs",handles);
        }
        return meta;
    }

    static Path writeDir(Path parent, String name, RbxModel.Node node, RbxEnv env, int[] dropped, Set<String> skipped, boolean collapse, RbxXml.Context refs) throws IOException {
        if (collapse && childrenCollide(node) && RbxModel.all(List.of(node)).size() <= COLLAPSE_NODES) {
            return writeModelFile(parent, name, node, env, dropped, refs);
        }
        Path dir = unique(parent, name);
        Files.createDirectories(dir);
        boolean renamed = !dir.getFileName().toString().equals(name);
        JsonObject meta = env == null ? null : referenceMeta(MetaFile.forNode(env, node, name), node, refs);
        if (meta != null && (!collapse || renamed) && node.properties.get("Name") instanceof String original) meta.addProperty("name", original);
        if (meta != null) Files.writeString(dir.resolve("init.meta.json"), meta.toString() + "\n", StandardCharsets.UTF_8);
        writeChildren(dir,node.children,env,dropped,skipped,refs);
        return dir;
    }

    static void writeChildren(Path dir,List<RbxModel.Node> children,RbxEnv env,int[] dropped,Set<String> skipped,RbxXml.Context refs) throws IOException {
        List<String> order=new ArrayList<>();
        for(RbxModel.Node child:children)order.add(writeChild(dir,child,env,dropped,skipped,refs).getFileName().toString());
        writeOrder(dir,order);
    }

    static void writeOrder(Path dir, List<String> children) throws IOException {
        JsonObject meta = new JsonObject();
        com.google.gson.JsonArray order = new com.google.gson.JsonArray();
        for (String child : children) order.add(child);
        meta.add("order", order);
        Files.writeString(dir.resolve(".child-order.json"), meta.toString() + "\n", StandardCharsets.UTF_8);
    }

    static Path writeChild(Path dir, RbxModel.Node node, RbxEnv env, int[] dropped, Set<String> skipped, RbxXml.Context refs) throws IOException {
        String enc = encodeName(node.name().equals("?") ? node.className : node.name());
        if (scriptKind(node)) {
            return writeScript(dir, enc, node, env, dropped, skipped, refs);
        }
        if (node.className.equals("Folder")) {
            return writeDir(dir, enc, node, env, dropped, skipped, true, refs);
        }
        return writeModelFile(dir, enc, node, env, dropped, refs);
    }

    static Path writeScript(Path dir, String enc, RbxModel.Node node, RbxEnv env, int[] dropped, Set<String> skipped, RbxXml.Context refs) throws IOException {
        String suffix = scriptSuffix(node);
        String source = node.properties.get("Source") instanceof String s ? s : "";
        byte[] bytes = source.getBytes(node.byteStrings.contains("Source") ? StandardCharsets.ISO_8859_1 : StandardCharsets.UTF_8);
        if (!node.children.isEmpty() && !childrenCollide(node)) {
            Path d = dir.resolve(enc);
            Files.createDirectories(d);
            Files.write(d.resolve("init" + suffix), bytes);
            JsonObject meta = env == null ? null : referenceMeta(MetaFile.forScript(env, node, enc), node, refs);
            if (meta != null) Files.writeString(d.resolve("init.meta.json"), meta.toString() + "\n", StandardCharsets.UTF_8);
            writeChildren(d,node.children,env,dropped,skipped,refs);
            return d;
        }
        if (!node.children.isEmpty()) {
            return writeModelFile(dir, enc, node, env, dropped, refs);
        }
        Path f = unique(dir, enc + suffix);
        Files.write(f, bytes);
        String base = f.getFileName().toString();
        base = base.substring(0, base.length() - suffix.length());
        JsonObject meta = env == null ? null : referenceMeta(MetaFile.forScript(env, node, base), node, refs);
        if (meta != null) Files.writeString(dir.resolve(base + ".meta.json"), meta.toString() + "\n", StandardCharsets.UTF_8);
        return f;
    }

    static Path writeModelFile(Path dir, String enc, RbxModel.Node node, RbxEnv env, int[] dropped, RbxXml.Context refs) throws IOException {
        Path f = unique(dir, enc + ".rbxmx");
        RbxXml.Doc doc = RbxXml.write(List.of(node), refs);
        dropped[0] += doc.dropped;
        Files.writeString(f, doc.xml, StandardCharsets.UTF_8);
        String base = f.getFileName().toString();
        base = base.substring(0, base.length() - 6);
        if (!decodeName(base).equals(node.name())) {
            JsonObject meta = new JsonObject();
            meta.addProperty("name", node.name());
            Files.writeString(dir.resolve(base + ".meta.json"), meta.toString() + "\n", StandardCharsets.UTF_8);
        }
        return f;
    }

    static Path unique(Path dir, String fileName) throws IOException {
        Path f = dir.resolve(fileName);
        if (!Files.exists(f)) return f;
        int dot = fileName.lastIndexOf('.');
        String stem = dot < 0 ? fileName : fileName.substring(0, dot);
        String ext = dot < 0 ? "" : fileName.substring(dot);
        for (int i = 2; ; i++) {
            f = dir.resolve(stem + "-" + i + ext);
            if (!Files.exists(f)) return f;
        }
    }

    static boolean childrenCollide(RbxModel.Node node) {
        Set<String> names = new HashSet<>();
        for (RbxModel.Node child : node.children) {
            String enc = encodeName(child.name().equals("?") ? child.className : child.name());
            String file = scriptKind(child) ? enc + scriptSuffix(child) : child.className.equals("Folder") ? enc : enc + ".rbxmx";
            if (!names.add(file.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    static void commit(Path tmp, Path target, Scan scan, Entry entry) throws IOException {
        JsonObject old = manifest(target);
        if (Files.exists(target)) {
            if (old != null && dirty(target, old)) {
                backup(target, target.getParent().resolve(".backup"), scan);
                scan.warnings.add("Import " + target.getFileName() + " had local edits; moved to .backup");
            } else deleteRecursive(target);
        }
        try {
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(tmp, target);
        }
    }

    static boolean dirty(Path dir, JsonObject manifest) throws IOException {
        JsonObject recorded = manifest.has("files") && manifest.get("files").isJsonObject() ? manifest.getAsJsonObject("files") : null;
        if (recorded == null) return true;
        Set<String> seen = new HashSet<>();
        for (Path f : walk(dir)) {
            if (f.getFileName().toString().equals(MANIFEST)) continue;
            String rel = dir.relativize(f).toString().replace('\\', '/');
            seen.add(rel);
            String hash = recorded.has(rel) ? recorded.get(rel).getAsString() : null;
            if (hash == null || !hash.equals(sha256(Files.readAllBytes(f)))) return true;
        }
        for (String rel : recorded.keySet()) if (!seen.contains(rel)) return true;
        return false;
    }

    static void backup(Path dir, Path backupsDir, Scan scan) throws IOException {
        Files.createDirectories(backupsDir);
        String ts = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(LocalDateTime.now());
        Path dest = backupsDir.resolve(dir.getFileName() + "-" + ts);
        int i = 0;
        while (Files.exists(dest)) dest = backupsDir.resolve(dir.getFileName() + "-" + ts + "-" + ++i);
        try {
            Files.move(dir, dest, StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(dir, dest);
        }
        String prefix = dir.getFileName() + "-";
        try (Stream<Path> s = Files.list(backupsDir)) {
            List<Path> olds = s.filter(p -> p.getFileName().toString().startsWith(prefix)).sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
            for (int k = 0; k + 10 < olds.size(); k++) deleteRecursive(olds.get(k));
        }
    }

    static List<Path> walk(Path dir) throws IOException {
        List<Path> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) return out;
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                out.add(f);
                return FileVisitResult.CONTINUE;
            }
        });
        return out;
    }

    static void deleteRecursive(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        ArrayDeque<Path> order = new ArrayDeque<>();
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                Files.delete(f);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException {
                Files.delete(d);
                return FileVisitResult.CONTINUE;
            }
        });
        order.clear();
    }
}
