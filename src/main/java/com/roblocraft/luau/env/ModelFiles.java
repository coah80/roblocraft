package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxBrickColor;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxColor3;
import com.roblocraft.luau.env.types.RbxEnum;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.roblox.RbxModel;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public final class ModelFiles {
    private ModelFiles() {}

    public static final class Job {
        final boolean place;
        final boolean xml;
        final Instance fallback;
        List<RbxModel.Node> roots;
        final Map<String, Instance> byRef = new LinkedHashMap<>();
        final ArrayDeque<Pending> pending = new ArrayDeque<>();
        final ArrayList<Instance> made = new ArrayList<>();
        final ArrayList<Later> later = new ArrayList<>();
        final List<HandleLater> handles = new ArrayList<>();
        final LinkedHashMap<String, Integer> unknown = new LinkedHashMap<>();
        boolean armed;
        boolean attached;
        public boolean wrap;
        public String singleName;
        int refAt;
        int rootAt;
        public Runnable done;
        public java.util.function.Consumer<String> failure;
        public Instance container;
        public com.google.gson.JsonObject meta;
        final ArrayList<Script> scripts = new ArrayList<>();
        int scriptAt;

        public Job(boolean place, boolean xml, Instance fallback, List<RbxModel.Node> roots) {
            this.place = place;
            this.xml = xml;
            this.fallback = fallback;
            this.roots = roots;
        }
    }

    static final class Plan {
        String name;
        String scriptClass;
        String source;
        List<RbxModel.Node> roots;
        boolean xml;
        com.google.gson.JsonObject meta;
        final List<Plan> children = new ArrayList<>();
    }

    record ServicePlan(String service, List<Plan> children, com.google.gson.JsonObject meta) {}

    record Work(Plan plan, ServicePlan service, Instance parent) {}

    record Pending(RbxModel.Node node, Instance parent) {}

    record Later(Instance inst, ClassDesc.Property property, Object raw) {}

    record SavedHandle(int ref) {}

    record HandleLater(Instance inst, String key, Object raw) {}

    static final String ATTRIBUTE_HANDLE = "RBXAttributeHandle:";

    static final class Boot {
        final Path root;
        final List<Job> jobs = new ArrayList<>();
        final List<ServicePlan> services = new ArrayList<>();
        final ArrayDeque<Work> folders = new ArrayDeque<>();
        CompletableFuture<String> parse = CompletableFuture.completedFuture(null);
        int job;
        Job live;
        boolean foldersQueued;
        boolean prepared;
        String error;
        long bytes;
        int nodes;
        long importCompressed;
        long importExpanded;
        int importNodes;
        ImportFiles.Scan scan;
        final Map<String,Instance> importRefs = new LinkedHashMap<>();
        final List<Later> importLater = new ArrayList<>();
        final List<HandleLater> importHandles = new ArrayList<>();
        final java.util.HashSet<String> serviceMeta = new java.util.HashSet<>();

        Boot(Path root) {
            this.root = root;
        }

        boolean done() {
            return prepared && parse.isDone() && error == null && job >= jobs.size() && jobs.stream().allMatch(ModelFiles::idle);
        }
    }

    static boolean idle(Job job) {
        return job.armed && job.pending.isEmpty() && job.attached;
    }

    public static List<Instance> buildTree(RbxEnv env, List<RbxModel.Node> roots, Instance parent) {
        Job job = new Job(false, false, parent, roots);
        job.armed = true;
        for (RbxModel.Node root : roots) job.pending.add(new Pending(root, parent));
        while (!job.pending.isEmpty()) {
            Pending p = job.pending.removeFirst();
            Instance made = realize(env, job, p.node, p.parent);
            if (made != null) for (RbxModel.Node child : p.node.children) job.pending.add(new Pending(child, made));
        }
        while (job.refAt < job.later.size()) assignRef(env, job, job.later.get(job.refAt++));
        assignHandles(env, job);
        return job.made;
    }

    static void prepare(RbxEnv env, Path root) {
        Boot boot = new Boot(root);
        env.modelBoot = boot;
        env.suppressScriptStart = true;
        env.deferPartLimitWarning = true;
        boot.parse = CompletableFuture.supplyAsync(() -> {
            try {
                readAll(env, boot);
                return null;
            } catch (Exception e) {
                return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
        });
    }

    static void readAll(RbxEnv env, Boot boot) throws IOException {
        if (env.importScan != null) {
            try {
                ImportFiles.Scan scan = env.importScan.get();
                if (scan != null) {
                    boot.scan = scan;
                    for (String w : scan.warnings) {
                        String warn = w;
                        env.post(() -> env.output.warn(warn, null));
                    }
                    for (Path root : scan.roots) readRoot(env, boot, root, true, scan.entryOf(root));
                }
            } catch (RuntimeException e) {
                env.post(() -> env.output.warn("Import scan failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), null));
            }
        }
        readRoot(env, boot, boot.root, false, null);
        boot.prepared = true;
    }

    static void readRoot(RbxEnv env, Boot boot, Path root, boolean imported, ImportFiles.Entry entry) throws IOException {
        if (!Files.isDirectory(root)) return;
        int nodesBefore = boot.importNodes;
        Path place = null;
        if (Files.isRegularFile(root.resolve("place.rbxl"))) place = root.resolve("place.rbxl");
        else if (Files.isRegularFile(root.resolve("place.rbxlx"))) place = root.resolve("place.rbxlx");
        if (place != null) {
            long size = Files.size(place);
            if (size > RbxModel.Limits.LARGE.fileBytes) throw new IOException(place + " exceeds the place file size limit");
            env.characterScripts = true;
            Job job = job(place, true, null, RbxModel.Limits.LARGE);
            boot.jobs.add(job);
        }
        for (Path dir : ScriptLoader.list(root)) {
            if (!Files.isDirectory(dir) || dir.getFileName().toString().startsWith(".")) continue;
            ArrayList<Plan> children = new ArrayList<>();
            for (Path child : ScriptLoader.list(dir)) {
                Plan plan = readPlan(boot, child, 0, imported);
                if (plan != null) children.add(plan);
            }
            boot.services.add(new ServicePlan(ImportFiles.decodeName(dir.getFileName().toString()), children, MetaFile.read(dir.resolve("init.meta.json"))));
        }
        if (entry != null && imported && entry.folder) entry.nodes += boot.importNodes - nodesBefore;
    }

    static void reserveFile(Boot boot, Path path, boolean imported) throws IOException {
        long size = Files.size(path);
        if (imported) {
            if (size > RbxModel.Limits.LARGE.fileBytes) throw new IOException(path + " exceeds the import file size limit");
            String fileName = path.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            if (fileName.endsWith(".rbxmx") || fileName.endsWith(".rbxlx")) return;
            if (boot.importCompressed + size > ImportFiles.COMBINED_COMPRESSED) throw new IOException(path + " pushed imports over the combined size limit");
            boot.importCompressed += size;
            return;
        }
        if (size > 8L * 1024 * 1024 || boot.bytes + size > 32L * 1024 * 1024) throw new IOException("Script files exceed the load size limit");
        boot.bytes += size;
    }

    static Plan readPlan(Boot boot, Path path, int depth, boolean imported) throws IOException {
        if (depth > 128) throw new IOException("Script files exceed the instance limit");
        if (imported) {
            if (++boot.importNodes > ImportFiles.COMBINED_NODES) throw new IOException(path + " pushed imports over the combined node limit");
        } else if (++boot.nodes > 100_000) throw new IOException("Script files exceed the instance limit");
        String fileName = path.getFileName().toString();
        if (Files.isDirectory(path)) {
            Plan node = new Plan();
            node.name = ImportFiles.decodeName(fileName);
            node.meta = MetaFile.read(path.resolve("init.meta.json"));
            if (node.meta != null) {
                String named = MetaFile.text(node.meta.get("name"));
                if (named != null) node.name = named;
            }
            for (Path child : ScriptLoader.list(path)) {
                String cn = child.getFileName().toString();
                if (!Files.isRegularFile(child) || !cn.startsWith("init.")) continue;
                String[] k = ScriptLoader.classify(cn);
                if (k != null && k[0].equals("init")) {
                    reserveFile(boot, child, imported);
                    node.scriptClass = k[1];
                    node.source = ScriptLoader.readSource(child);
                    break;
                }
            }
            for (Path child : ScriptLoader.list(path)) {
                String cn = child.getFileName().toString();
                if (Files.isRegularFile(child) && cn.startsWith("init.")) continue;
                Plan c = readPlan(boot, child, depth + 1, imported);
                if (c != null) node.children.add(c);
            }
            return node;
        }
        if (fileName.endsWith(".rbxm") || fileName.endsWith(".rbxmx") || fileName.endsWith(".rbxl") || fileName.endsWith(".rbxlx")) {
            reserveFile(boot, path, imported);
            byte[] data = Files.readAllBytes(path);
            Plan node = new Plan();
            int dot = fileName.lastIndexOf('.');
            String stem = dot < 0 ? fileName : fileName.substring(0, dot);
            node.name = ImportFiles.decodeName(stem);
            node.meta = MetaFile.read(path.resolveSibling(stem + ".meta.json"));
            if (node.meta != null) {
                String named = MetaFile.text(node.meta.get("name"));
                if (named != null) node.name = named;
            }
            node.xml = xmlFile(data);
            RbxModel.Parsed parsed = RbxModel.parseStats(data, imported ? RbxModel.Limits.LARGE : RbxModel.Limits.COMPACT);
            node.roots = parsed.roots;
            if (imported) {
                boot.importExpanded += parsed.expanded;
                boot.importNodes += RbxModel.all(node.roots).size();
                if (boot.importExpanded > ImportFiles.COMBINED_EXPANDED || boot.importNodes > ImportFiles.COMBINED_NODES)
                    throw new IOException(path + " pushed imports over the combined size limit");
            } else {
                boot.nodes += RbxModel.all(node.roots).size();
                if (boot.nodes > 100_000) throw new IOException("Script files exceed the instance limit");
            }
            return node;
        }
        String[] k = ScriptLoader.classify(fileName);
        if (k == null) return null;
        reserveFile(boot, path, imported);
        Plan node = new Plan();
        node.name = ImportFiles.decodeName(k[0]);
        node.meta = MetaFile.read(path.resolveSibling(k[0] + ".meta.json"));
        if (node.meta != null) {
            String named = MetaFile.text(node.meta.get("name"));
            if (named != null) node.name = named;
        }
        node.scriptClass = k[1];
        node.source = ScriptLoader.readSource(path);
        return node;
    }

    public static boolean xmlFile(byte[] data) {
        return data.length < 8 || !new String(data, 0, Math.min(8, data.length), StandardCharsets.US_ASCII).equals("<roblox!");
    }

    static Job job(Path file, boolean place, Instance fallback) throws IOException {
        return job(file, place, fallback, RbxModel.Limits.COMPACT);
    }

    static Job job(Path file, boolean place, Instance fallback, RbxModel.Limits limits) throws IOException {
        byte[] data = Files.readAllBytes(file);
        boolean xml = xmlFile(data);
        List<RbxModel.Node> roots = RbxModel.parseStats(data, limits).roots;
        Job job = new Job(place, xml, fallback, roots);
        if (!place && roots.size() == 1) {
            String fileName = file.getFileName().toString();
            int dot = fileName.lastIndexOf('.');
            job.roots.get(0).properties.put("Name", dot < 0 ? fileName : fileName.substring(0, dot));
        }
        return job;
    }

    static boolean pump(RbxEnv env, long nanos) {
        Boot boot = env.modelBoot;
        if (boot == null) return true;
        if (!boot.parse.isDone()) return false;
        if (boot.error == null && boot.parse.join() != null) {
            boot.error = boot.parse.join();
            env.output.warn("Model load failed: " + boot.error, null);
            finishBoot(env);
            return true;
        }
        long start = System.nanoTime();
        try {
        while (System.nanoTime() - start < nanos) {
            if (boot.job < boot.jobs.size()) {
                Job job = boot.jobs.get(boot.job);
                if (!job.armed) arm(env, job);
                try {
                    step(env, job);
                } catch (RuntimeException e) {
                    if (e.getMessage() != null && e.getMessage().startsWith("Instance limit")) throw e;
                    job.unknown.merge("load errors", 1, Integer::sum);
                    if (job.unknown.get("load errors") <= 5) env.output.warn("Skipped instance during load: " + e.getMessage(), null);
                }
                if (idle(job)) boot.job++;
                continue;
            }
            if (stepFolders(env, boot)) {
                finishBoot(env);
                return true;
            }
        }
        } catch (RuntimeException e) {
            env.output.warn("Model load failed: " + e.getMessage(), null);
            finishBoot(env);
            return true;
        }
        return false;
    }

    static boolean stepFolders(RbxEnv env, Boot boot) {
        if (!boot.foldersQueued) {
            for (ServicePlan sp : boot.services) {
                for (Plan plan : sp.children) boot.folders.add(new Work(plan, sp, null));
                if (sp.meta() != null && boot.serviceMeta.add(sp.service())) {
                    Instance parent = env.game.service(sp.service());
                    if (parent != null) applyServiceMeta(env, parent, sp.meta());
                }
            }
            boot.foldersQueued = true;
        }
        if (boot.live != null) {
            if (!boot.live.armed) arm(env, boot.live);
            try {
                step(env, boot.live);
            } catch (RuntimeException e) {
                if (e.getMessage() != null && e.getMessage().startsWith("Instance limit")) throw e;
                boot.live.unknown.merge("load errors", 1, Integer::sum);
                if (boot.live.unknown.get("load errors") <= 5) env.output.warn("Skipped instance during load: " + e.getMessage(), null);
            }
            if (idle(boot.live)) {
                if (boot.live.meta != null) for (Instance root : boot.live.made)
                    MetaFile.apply(env, root, boot.live.meta, boot.live.made.size() == 1);
                boot.live = null;
            }
            return false;
        }
        if (boot.folders.isEmpty()) return true;
        Work w = boot.folders.removeFirst();
        Instance parent = w.parent;
        if (parent == null) {
            parent = env.game.service(w.service.service());
            if (parent == null) {
                env.output.warn("Skipping scripts folder '" + w.service.service() + "': not a service name", null);
                String skipped = w.service.service();
                boot.folders.removeIf(x -> x.service != null && skipped.equals(x.service.service()) && x.parent == null);
                return false;
            }
            if (w.service.meta() != null && boot.serviceMeta.add(w.service.service()))
                applyServiceMeta(env, parent, w.service.meta());
        }
        Plan plan = w.plan;
        if (plan.roots != null) {
            Job job = new Job(false, plan.xml, parent, plan.roots);
            job.meta = plan.meta;
            if (plan.roots.size() == 1) job.singleName = plan.name;
            plan.roots = null;
            boot.live = job;
            return false;
        }
        boolean mute = env.muteSignals;
        env.muteSignals = true;
        try {
            Instance node;
            if (plan.scriptClass != null) {
                Script s = (Script) env.create(plan.scriptClass);
                s.name = plan.name;
                s.source = plan.source;
                node = s;
            } else {
                String cls = "Folder";
                if (plan.meta != null) {
                    String cn = MetaFile.text(plan.meta.get("className"));
                    if (cn != null) {
                        ClassDesc c = env.cls(cn);
                        if (c != null && c.creatable) cls = cn;
                    }
                }
                node = env.create(cls);
                node.name = plan.name;
            }
            if (plan.meta != null) MetaFile.apply(env, node, plan.meta, true);
            Instance target = ScriptLoader.place(parent, node);
            for (Plan child : plan.children) boot.folders.add(new Work(child, null, target));
        } finally {
            env.muteSignals = mute;
        }
        return false;
    }

    static void applyServiceMeta(RbxEnv env, Instance service, com.google.gson.JsonObject metadata) {
        com.google.gson.JsonObject meta = metadata.deepCopy();
        if (service.isA("TextChatService") && meta.has("properties")) {
            var props = meta.getAsJsonObject("properties");
            for (String name : new String[] {"ChatVersion", "CreateDefaultCommands", "CreateDefaultTextChannels"}) {
                if (!props.has(name)) continue;
                Object raw = MetaFile.rawValue(name, props.remove(name));
                TextChatServices.importProperty(service, name, raw);
            }
        }
        MetaFile.apply(env, service, meta, true);
    }

    static void finishBoot(RbxEnv env) {
        Boot boot=env.modelBoot;
        if(boot!=null){
            boolean mute=env.muteSignals;
            env.muteSignals=true;
            try{for(Later later:boot.importLater){Instance target=boot.importRefs.get(String.valueOf(later.raw));if(target!=null)assign(env,later.inst,later.property,target.userdata(env));}
                for(HandleLater later:boot.importHandles){Instance target=boot.importRefs.get(String.valueOf(later.raw));later.inst.attributes.put(later.key,com.roblocraft.luau.env.types.RbxInstanceHandle.of(target).toLua());}}
            finally{env.muteSignals=mute;}
        }
        env.modelBoot = null;
        finishPartWarnings(env);
        LegacyChat.install(env);
        TextChatServices.ensure(env);
    }

    static void finishPartWarnings(RbxEnv env) {
        if (env.modelBoot != null || !env.modelJobs.isEmpty()) return;
        Terrain.queue(env);
        env.deferPartLimitWarning = false;
        if (env.skippedScriptParts > 0 && !env.partLimitAnnounced) {
            env.partLimitAnnounced = true;
            env.output.warn("Script part limit (" + RbxEnv.MAX_SCRIPT_PARTS + ") reached; " + env.skippedScriptParts + " parts were skipped", null);
        }
    }

    static void arm(RbxEnv env, Job job) {
        job.armed = true;
        if (job.wrap) job.container = env.create("Model");
        for (RbxModel.Node root : job.roots) job.pending.add(new Pending(root, null));
        job.roots = List.of();
    }

    static void step(RbxEnv env, Job job) {
        if (!job.pending.isEmpty()) {
            Pending p = job.pending.removeFirst();
            Instance parent = realize(env, job, p.node, p.parent);
            if (parent != null) for (RbxModel.Node child : p.node.children) job.pending.add(new Pending(child, parent));
            return;
        }
        if (job.refAt < job.later.size()) {
            boolean mute = env.muteSignals;
            env.muteSignals = true;
            try {
                assignRef(env, job, job.later.get(job.refAt++));
            } finally {
                env.muteSignals = mute;
            }
            return;
        }
        assignHandles(env, job);
        if (!env.suppressScriptStart && job.scriptAt < job.scripts.size()) {
            job.scripts.get(job.scriptAt++).considerStart();
            return;
        }
        if (!job.attached) {
            if (!job.unknown.isEmpty()) {
                StringBuilder sb = new StringBuilder("Unknown classes in model:");
                for (var en : job.unknown.entrySet()) sb.append(' ').append(en.getKey()).append(" x").append(en.getValue());
                env.output.warn(sb.toString(), null);
            }
            job.attached = true;
        }
    }

    static Instance starterContainer(Instance parent, RbxModel.Node node) {
        if (parent == null || !parent.className().equals("StarterPlayer")) return null;
        String className = node.className;
        if (!className.equals("StarterPlayerScripts") && !className.equals("StarterCharacterScripts")) return null;
        Instance existing = parent.findFirstChild(className, false);
        if (existing == null || !existing.className().equals(className)) return null;
        return existing;
    }

    static void fidelity(RbxEnv env, Instance inst) {
        if (!(inst instanceof BasePart part)) return;
        if (!inst.isA("TriangleMeshPart") && !(inst instanceof NpcClasses.MeshPart)) return;
        String data = Visuals.text(part, "PhysicalConfigData");
        if (data.isEmpty()) data = Visuals.text(part, "PhysicsData");
        if (data.isEmpty() || !data.startsWith("CSGPHS")) return;
        String name = com.roblocraft.roblox.RbxCsg.collisionFidelity(data.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        if (name == null) return;
        Object member = inst.cls.member("CollisionFidelity");
        if (member instanceof ClassDesc.Property property) MetaFile.assign(env, inst, property, com.roblocraft.luau.env.types.RbxEnumItem.get("CollisionFidelity", name).toLua());
    }

    static Instance realize(RbxEnv env, Job job, RbxModel.Node node, Instance parent) {
        boolean mute = env.muteSignals;
        boolean suppress = env.suppressScriptStart;
        env.muteSignals = true;
        env.suppressScriptStart = true;
        try {
            if (node.className.equals("Terrain")) { terrain(env, job, node); env.game.workspace.terrain.loadParent(env.workspace()); return env.game.workspace.terrain; }
            Instance inst;
            env.checkInstanceRoom(env.L);
            ClassDesc known = env.cls(node.className);
            boolean service = known != null && known.service && job.place && parent == null;
            Instance targetParent = parent == null && !job.place && !job.wrap ? job.fallback : parent;
            if (service) {
                inst = env.game.service(node.className);
                if (inst == null) return null;
            } else if (node.className.equals("Camera") && (targetParent instanceof Workspace || job.place && parent == null)) {
                inst = env.currentCamera();
                if (inst == null) inst = env.create("Camera");
                env.game.workspace.current = (Camera) inst;
                env.game.workspace.changed("CurrentCamera");
            } else if ((inst = starterContainer(targetParent, node)) == null) {
                if (known != null && known.factory != null) {
                    inst = known.factory.apply(env);
                } else {
                    inst = env.create("Folder");
                    inst.attributes.put("RobloxClass", node.className);
                    job.unknown.merge(node.className, 1, Integer::sum);
                }
            }
            if (node.ref >= 0) job.byRef.put(Integer.toString(node.ref), inst);
            if (node.referentId != null && !node.referentId.isEmpty()) job.byRef.put(node.referentId, inst);
            if(env.modelBoot!=null&&node.referentId!=null&&node.referentId.startsWith("RBXIMPORT_"))env.modelBoot.importRefs.put(node.referentId,inst);
            boolean colored = false;
            for (var en : node.properties.entrySet()) {
                String n = en.getKey();
                if (n.equals("Color") || n.equals("Color3") || n.equals("Color3uint8")) {
                    apply(env, job, inst, n, en.getValue(), node.byteStrings.contains(n), node.byteColors.contains(n));
                    colored = true;
                }
            }
            for (var en : node.properties.entrySet()) {
                String n = en.getKey();
                if (n.equals("Color") || n.equals("Color3") || n.equals("Color3uint8")) continue;
                if (colored && (n.equals("BrickColor") || n.equals("brickColor"))) continue;
                if (n.endsWith("Color") && node.properties.containsKey(n + "3")) continue;
                apply(env, job, inst, n, en.getValue(), node.byteStrings.contains(n), node.byteColors.contains(n));
            }
            if (node.properties.get("Health_XML") instanceof Number health && health.doubleValue() > 0) apply(env, job, inst, "Health", health, false, false);
            if (parent == null && job.singleName != null && !service) inst.setName(job.singleName);
            if (!node.properties.containsKey("CollisionFidelity")) fidelity(env, inst);
            if (inst instanceof Script script) job.scripts.add(script);
            if (parent != null && !service) inst.loadParent(parent);
            else if (!service) {
                job.made.add(inst);
                Instance dest = job.wrap ? job.container : job.place ? env.game.workspace : job.fallback;
                if (dest != null) inst.loadParent(dest);
            }
            return inst;
        } finally {
            env.muteSignals = mute;
            env.suppressScriptStart = suppress;
        }
    }

    private static final java.util.Map<String, String> FILE_NAMES = java.util.Map.of("shape", "Shape", "style", "Style", "heat_xml", "Heat", "size_xml", "Size", "opacity_xml", "Opacity", "riseVelocity_xml", "RiseVelocity", "MaxFrictionTorqueXml", "MaxFrictionTorque", "SignalBehavior2", "SignalBehavior", "Use2022MaterialsXml", "Use2022Materials");
    private static final java.util.Set<String> TERRAIN_PROPS = java.util.Set.of(
        "Decoration", "GrassLength", "WaterColor", "WaterReflectance", "WaterTransparency", "WaterWaveSize", "WaterWaveSpeed");

    private static void terrain(RbxEnv env, Job job, RbxModel.Node node) {
        Terrain t = env.game.workspace.terrain;
        for (var en : node.properties.entrySet()) {
            if (!TERRAIN_PROPS.contains(en.getKey())) continue;
            apply(env, job, t, en.getKey(), en.getValue(), node.byteStrings.contains(en.getKey()), node.byteColors.contains(en.getKey()));
        }
        Object colors = node.properties.get("MaterialColors");
        if (colors instanceof String s) {
            int[] rgb = com.roblocraft.roblox.SmoothGrid.materialColors(s.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
            if (rgb != null) t.setMaterialColors(rgb);
        }
        if (env.placeWorld) env.terrainNodes.add(node);
    }

    static String fileName(String name) { return FILE_NAMES.getOrDefault(name, name); }

    static boolean fileOnly(RbxEnv env, Instance inst, String name, Object raw) {
        if (inst.isA("Workspace") && (name.equals("CollisionGroupData") || name.equals("CollisionGroups") || name.equals("TouchesUseCollisionGroups") || name.equals("TouchEventsUseCollisionGroups"))) {
            CollisionGroups.file(env, inst, name, raw);
            return true;
        }
        if (inst.isA("MaterialService") && name.length() > 4 && name.endsWith("Name") && raw instanceof String variant) { Visuals.fileOverride(inst, name.substring(0, name.length() - 4), variant); return true; }
        if (name.equals("HSRAssetId") && raw instanceof String content && (inst.isA("WrapTarget") || inst.isA("WrapLayer"))) { inst.gen.put(name, content); return true; }
        return false;
    }

    static void apply(RbxEnv env, Job job, Instance inst, String name, Object raw, boolean byteString, boolean byteColor) {
        if (name == null || raw == null) return;
        if (name.equals("FormFactor") || name.equals("formFactor")) return;
        if ((name.equals("AttributesSerialize") || name.equals("attributesSerialize")) && raw instanceof String s) {
            attributes(job, inst, s);
            return;
        }
        if (name.startsWith(ATTRIBUTE_HANDLE) && raw instanceof String id) {
            job.handles.add(new HandleLater(inst, name.substring(ATTRIBUTE_HANDLE.length()), id));
            return;
        }
        if (name.equals("Tags") && raw instanceof String s) {
            tags(env, inst, s);
            return;
        }
        if (name.equals("Source") && inst instanceof Script script) {
            script.source = byteString ? String.valueOf(raw) : vmBytes(String.valueOf(raw));
            if (script.source.startsWith("\u00ef\u00bb\u00bf")) script.source = script.source.substring(3);
            return;
        }
        if (fileOnly(env, inst, name, raw)) return;
        if (name.equals("size")) name = "Size";
        if (name.equals("MaterialVariantSerialized")) name = "MaterialVariant";
        name = FILE_NAMES.getOrDefault(name, name);
        if ((name.equals("Color3") || name.equals("Color3uint8")) && inst.cls.member("Color3") == null && inst.cls.member("Color") != null) name = "Color";
        if (inst.isA("TextChatService") && TextChatServices.importProperty(inst, name, raw)) return;
        Object member = inst.cls.member(name);
        if (!(member instanceof ClassDesc.Property property)) { MetaFile.unknown(name); return; }
        if (property.setter == null && inst instanceof Camera) {
            com.roblocraft.Roblocraft.LOGGER.debug("Imported camera property {} cannot be applied", name);
            return;
        }
        if (referent(env, property)) {
            job.later.add(new Later(inst, property, raw));
            return;
        }
        if (byteColor && raw instanceof double[] color && color.length >= 3) raw = new double[] {color[0] / 255, color[1] / 255, color[2] / 255};
        Object lua = byteString && raw instanceof String && property.type.equals("string") ? raw : luaValue(property, raw);
        if (lua == null && !(raw instanceof Boolean)) return;
        MetaFile.assign(env, inst, property, lua);
    }

    static void assign(RbxEnv env, Instance inst, ClassDesc.Property property, Object lua) {
        env.enterCall(env.L);
        int top = env.L.top;
        try {
            Object v = property.converter == null ? lua : property.converter.convert(env, property.name, lua);
            if (inst instanceof Constraints.Cn constraint) constraint.write(env, property, v);
            else property.setter.set(env, inst, v);
        } catch (RuntimeException ignored) {
            if (inst instanceof Camera) com.roblocraft.Roblocraft.LOGGER.debug("Imported camera property {} could not be converted", property.name);
            env.L.lua_pop(env.L.top - top);
        } finally {
            env.leaveCall();
        }
    }

    static String vmBytes(String unicode) {
        return new String(unicode.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
    }

    static Object luaValue(ClassDesc.Property property, Object raw) {
        if (RbxEnum.get(property.type) != null && !(raw instanceof String[])) {
            if (raw instanceof Number n) return (double) n.intValue();
            if (raw instanceof String s) return s;
            return null;
        }
        return switch (property.type) {
            case "string" -> raw instanceof String s ? vmBytes(s) : null;
            case "bool" -> raw instanceof Boolean b ? b : null;
            case "float", "double", "int", "int64" -> raw instanceof Number n ? n.doubleValue() : null;
            case "Vector3" -> raw instanceof double[] v && v.length >= 3 ? new LuaVector((float) v[0], (float) v[1], (float) v[2]) : null;
            case "Vector2" -> raw instanceof double[] v && v.length >= 2 ? new com.roblocraft.luau.env.types.RbxVector2((float) v[0], (float) v[1]).toLua() : null;
            case "Color3" -> colorLua(raw);
            case "CFrame" -> raw instanceof double[] v && v.length >= 12
                ? new RbxCFrame((float) v[0], (float) v[1], (float) v[2], (float) v[3], (float) v[4], (float) v[5], (float) v[6], (float) v[7], (float) v[8],
                    (float) v[9], (float) v[10], (float) v[11]).toLua()
                : null;
            case "BrickColor" -> brickLua(raw);
            case "UDim" -> raw instanceof double[] v && v.length >= 2 ? new com.roblocraft.luau.env.types.RbxUDim((float) v[0], (int) v[1]).toLua() : null;
            case "UDim2" -> raw instanceof double[] v && v.length >= 4
                ? new com.roblocraft.luau.env.types.RbxUDim2((float) v[0], (int) v[1], (float) v[2], (int) v[3]).toLua() : null;
            case "Ray" -> raw instanceof double[] v && v.length >= 6
                ? new com.roblocraft.luau.env.types.RbxRay(new LuaVector((float) v[0], (float) v[1], (float) v[2]), new LuaVector((float) v[3], (float) v[4], (float) v[5])).toLua()
                : null;
            case "NumberRange" -> raw instanceof double[] v && v.length >= 2 ? new com.roblocraft.luau.env.types.RbxNumberRange((float) v[0], (float) v[1]).toLua() : null;
            case "Rect" -> raw instanceof double[] v && v.length >= 4 ? new com.roblocraft.luau.env.types.RbxRect((float) v[0], (float) v[1], (float) v[2], (float) v[3]).toLua() : null;
            case "Font" -> raw instanceof String[] v && v.length >= 3 ? new com.roblocraft.luau.env.types.RbxFont(vmBytes(v[0]), Integer.parseInt(v[1]), v[2].equals("Italic") ? 1 : v[2].equals("Normal") ? 0 : Integer.parseInt(v[2])).toLua() : null;
            case "PhysicalProperties" -> raw instanceof double[] v && v.length >= 5
                ? new com.roblocraft.luau.env.types.RbxPhysicalProperties((float) v[0], (float) v[1], (float) v[2], (float) v[3], (float) v[4],
                    v.length > 5 ? (float) v[5] : 1f).toLua()
                : null;
            case "NumberSequence" -> raw instanceof double[] v && v.length >= 6 && v.length % 3 == 0 ? numSeq(v) : null;
            case "ColorSequence" -> raw instanceof double[] v && v.length >= 10 && v.length % 5 == 0 ? colorSeq(v) : null;
            case "Faces" -> raw instanceof Number n ? com.roblocraft.luau.env.types.RbxTypes.facesValue(n.intValue()) : null;
            case "Axes" -> raw instanceof Number n ? com.roblocraft.luau.env.types.RbxTypes.axesValue(n.intValue()) : null;
            case "Vector2int16" -> raw instanceof double[] v && v.length >= 2
                ? new com.roblocraft.luau.env.types.RbxVector2((float) v[0], (float) v[1]).toLua() : null;
            case "Vector3int16" -> raw instanceof double[] v && v.length >= 3 ? com.roblocraft.luau.env.types.RbxTypes.vector16Value(v[0], v[1], v[2]) : null;
            case "Region3" -> raw instanceof double[] v && v.length >= 6
                ? new com.roblocraft.luau.env.types.RbxRegion3(new LuaVector((float) v[0], (float) v[1], (float) v[2]),
                    new LuaVector((float) v[3], (float) v[4], (float) v[5])).toLua() : null;
            case "Region3int16" -> raw instanceof double[] v && v.length >= 6 ? com.roblocraft.luau.env.types.RbxTypes.region16Value(v[0], v[1], v[2], v[3], v[4], v[5]) : null;
            case "OptionalCFrame", "OptionalCoordinateFrame" -> raw instanceof double[] v && v.length >= 12
                ? new RbxCFrame((float) v[0], (float) v[1], (float) v[2], (float) v[3], (float) v[4], (float) v[5], (float) v[6], (float) v[7], (float) v[8],
                    (float) v[9], (float) v[10], (float) v[11]).toLua()
                : null;
            case "ContentId" -> raw instanceof String s ? vmBytes(s) : null;
            case "Content" -> raw instanceof String s
                ? new com.roblocraft.luau.env.types.RbxContent(
                    com.roblocraft.luau.env.types.RbxEnumItem.get("ContentSourceType", s.isEmpty() ? "None" : "Uri"), s.isEmpty() ? null : s, null).toLua()
                : null;
            case "UniqueId" -> raw instanceof String s ? s : null;
            default -> null;
        };
    }

    static Object numSeq(double[] v) {
        var keys = new com.roblocraft.luau.env.types.RbxNumberSequenceKeypoint[v.length / 3];
        for (int i = 0; i < keys.length; i++)
            keys[i] = new com.roblocraft.luau.env.types.RbxNumberSequenceKeypoint((float) v[i * 3], (float) v[i * 3 + 1], (float) v[i * 3 + 2]);
        return new com.roblocraft.luau.env.types.RbxNumberSequence(keys).toLua();
    }

    static Object colorSeq(double[] v) {
        var keys = new com.roblocraft.luau.env.types.RbxColorSequenceKeypoint[v.length / 5];
        for (int i = 0; i < keys.length; i++)
            keys[i] = new com.roblocraft.luau.env.types.RbxColorSequenceKeypoint((float) v[i * 5],
                new RbxColor3((float) v[i * 5 + 1], (float) v[i * 5 + 2], (float) v[i * 5 + 3]));
        return new com.roblocraft.luau.env.types.RbxColorSequence(keys).toLua();
    }

    static Object colorLua(Object raw) {
        if (!(raw instanceof double[] v) || v.length < 3) return null;
        RbxColor3 c = v[0] > 1 || v[1] > 1 || v[2] > 1 ? RbxColor3.fromRGB((float) v[0], (float) v[1], (float) v[2]) : new RbxColor3((float) v[0], (float) v[1], (float) v[2]);
        return c.toLua();
    }

    static Object brickLua(Object raw) {
        RbxBrickColor c = raw instanceof Number n ? RbxBrickColor.byNumber(n.intValue()) : raw instanceof String s ? RbxBrickColor.byName(s) : null;
        return c == null ? null : c.toLua();
    }

    static boolean referent(RbxEnv env, ClassDesc.Property property) {
        if (property.type.equals("Object")) return true;
        ClassDesc c = env.cls(property.type);
        return c != null && c.isA("Instance");
    }

    static void assignRef(RbxEnv env, Job job, Later later) {
        Instance target = null;
        if (later.raw instanceof Number n && n.intValue() >= 0) target = job.byRef.get(Integer.toString(n.intValue()));
        else if (later.raw instanceof String s && !s.isEmpty() && !s.equalsIgnoreCase("null")) target = job.byRef.get(s);
        if(target==null&&env.modelBoot!=null&&later.raw instanceof String id&&id.startsWith("RBXIMPORT_")){
            target=env.modelBoot.importRefs.get(id);
            if(target==null){env.modelBoot.importLater.add(later);return;}
        }
        if (target == null) return;
        assign(env, later.inst, later.property, target.userdata(env));
    }

    static void assignHandles(RbxEnv env, Job job) {
        for (HandleLater later : job.handles) {
            Instance target = job.byRef.get(later.raw instanceof Number n ? Integer.toString(n.intValue()) : String.valueOf(later.raw));
            if (target == null && env.modelBoot != null && later.raw instanceof String id && id.startsWith("RBXIMPORT_")) {
                target = env.modelBoot.importRefs.get(id);
                if (target == null) {
                    env.modelBoot.importHandles.add(later);
                    continue;
                }
            }
            if (target != null) later.inst.attributes.put(later.key, com.roblocraft.luau.env.types.RbxInstanceHandle.of(target).toLua());
            else later.inst.attributes.putIfAbsent(later.key, com.roblocraft.luau.env.types.RbxInstanceHandle.of(null).toLua());
        }
        job.handles.clear();
    }

    static void attributes(Job job, Instance inst, String blob) {
        ByteBuffer b = ByteBuffer.wrap(blob.getBytes(StandardCharsets.ISO_8859_1)).order(ByteOrder.LITTLE_ENDIAN);
        try {
            if (b.remaining() < 4) return;
            int count = b.getInt();
            if (count < 0 || count > 1024) return;
            for (int n = 0; n < count; n++) {
                String key = attributeString(b);
                Object value = attributeValue(b, b.get() & 255);
                if (value instanceof SavedHandle saved) job.handles.add(new HandleLater(inst, key, saved.ref()));
                else if (value != null) inst.attributes.put(key, value);
            }
        } catch (RuntimeException ignored) {
        }
    }

    static String attributeString(ByteBuffer b) {
        int size = b.getInt();
        if (size < 0 || size > b.remaining()) throw new IllegalArgumentException();
        byte[] bytes = new byte[size];
        b.get(bytes);
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }

    static Object attributeValue(ByteBuffer b, int type) {
        return switch (type) {
            case 2 -> attributeString(b);
            case 3 -> b.get() != 0;
            case 4 -> (double) b.getInt();
            case 5 -> (double) b.getFloat();
            case 6 -> b.getDouble();
            case 9 -> new com.roblocraft.luau.env.types.RbxUDim(b.getFloat(), b.getInt()).toLua();
            case 10 -> new com.roblocraft.luau.env.types.RbxUDim2(b.getFloat(), b.getInt(), b.getFloat(), b.getInt()).toLua();
            case 14 -> RbxBrickColor.byNumber(b.getInt()).toLua();
            case 15 -> new RbxColor3(b.getFloat(), b.getFloat(), b.getFloat()).toLua();
            case 16 -> new com.roblocraft.luau.env.types.RbxVector2(b.getFloat(), b.getFloat()).toLua();
            case 17 -> new LuaVector(b.getFloat(), b.getFloat(), b.getFloat());
            case 20 -> {
                float x = b.getFloat(), y = b.getFloat(), z = b.getFloat();
                int id = b.get() & 255;
                float[] m = new float[9];
                if (id == 0) for (int i = 0; i < 9; i++) m[i] = b.getFloat();
                else {
                    int[][] axes = {{1,0,0},{0,1,0},{0,0,1},{-1,0,0},{0,-1,0},{0,0,-1}};
                    if (id < 1 || id > 36) throw new IllegalArgumentException();
                    int[] a = axes[(id - 1) / 6], c = axes[(id - 1) % 6];
                    int[] d = {a[1]*c[2]-a[2]*c[1],a[2]*c[0]-a[0]*c[2],a[0]*c[1]-a[1]*c[0]};
                    for (int i = 0; i < 3; i++) { m[i*3] = a[i]; m[i*3+1] = c[i]; m[i*3+2] = d[i]; }
                }
                yield new RbxCFrame(x,y,z,m[0],m[1],m[2],m[3],m[4],m[5],m[6],m[7],m[8]).toLua();
            }
            case 21 -> {
                String name = attributeString(b);
                RbxEnumItem item = RbxEnumItem.byValue(name, b.getInt());
                yield item == null ? null : item.toLua();
            }
            case 23 -> {
                int count = b.getInt();
                if (count < 2 || count > 1024) throw new IllegalArgumentException();
                com.roblocraft.luau.env.types.RbxNumberSequenceKeypoint[] points = new com.roblocraft.luau.env.types.RbxNumberSequenceKeypoint[count];
                for (int i = 0; i < count; i++) {
                    float envelope = b.getFloat(), time = b.getFloat(), value = b.getFloat();
                    points[i] = new com.roblocraft.luau.env.types.RbxNumberSequenceKeypoint(time, value, envelope);
                }
                yield new com.roblocraft.luau.env.types.RbxNumberSequence(points).toLua();
            }
            case 25 -> {
                int count = b.getInt();
                if (count < 2 || count > 1024) throw new IllegalArgumentException();
                com.roblocraft.luau.env.types.RbxColorSequenceKeypoint[] points = new com.roblocraft.luau.env.types.RbxColorSequenceKeypoint[count];
                for (int i = 0; i < count; i++) {
                    b.getFloat();
                    float time = b.getFloat();
                    points[i] = new com.roblocraft.luau.env.types.RbxColorSequenceKeypoint(time, new RbxColor3(b.getFloat(), b.getFloat(), b.getFloat()));
                }
                yield new com.roblocraft.luau.env.types.RbxColorSequence(points).toLua();
            }
            case 27 -> new com.roblocraft.luau.env.types.RbxNumberRange(b.getFloat(), b.getFloat()).toLua();
            case 28 -> new com.roblocraft.luau.env.types.RbxRect(b.getFloat(), b.getFloat(), b.getFloat(), b.getFloat()).toLua();
            case 33 -> {
                int weight = b.getShort() & 65535, style = b.get() & 255;
                String family = attributeString(b);
                attributeString(b);
                yield new com.roblocraft.luau.env.types.RbxFont(family, weight, style).toLua();
            }
            case 37 -> new SavedHandle(b.getInt());
            default -> throw new IllegalArgumentException();
        };
    }

    static int u32(byte[] b, int i) {
        if (i + 4 > b.length) return -1;
        return (b[i] & 255) | (b[i + 1] & 255) << 8 | (b[i + 2] & 255) << 16 | (b[i + 3] & 255) << 24;
    }

    static void tags(RbxEnv env, Instance inst, String blob) {
        String[] parts = blob.split("\u0000", -1);
        for (String tag : parts) {
            if (tag.isEmpty()) continue;
            if (inst.tags.add(tag)) env.tagged.computeIfAbsent(tag, k -> new java.util.LinkedHashSet<>()).add(inst);
        }
    }

    static final int MAX_RUNTIME = 8;

    static void collectRoots(RbxEnv env, Job job, java.util.Collection<Object> out) {
        if (job.container != null) out.add(job.container.userdata(env));
        for (Instance root : job.made) out.add(root.userdata(env));
    }

    public static boolean queue(RbxEnv env, Job job) {
        if (env.closed || env.modelJobs.size() >= MAX_RUNTIME) return false;
        env.modelJobs.add(job);
        env.deferPartLimitWarning = true;
        return true;
    }

    static void pumpRuntime(RbxEnv env, long nanos) {
        long start = System.nanoTime();
        while (!env.modelJobs.isEmpty() && System.nanoTime() - start < nanos) {
            Job job = env.modelJobs.peek();
            if (!job.armed) arm(env, job);
            try {
                step(env, job);
            } catch (RuntimeException e) {
                env.modelJobs.poll();
                if (job.failure != null) job.failure.accept("Instance limit reached");
                else env.output.warn("Model load failed: Instance limit reached", null);
                continue;
            }
            if (!idle(job)) continue;
            env.modelJobs.poll();
            if (job.done != null) job.done.run();
        }
        finishPartWarnings(env);
    }

}
