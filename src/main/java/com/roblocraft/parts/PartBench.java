package com.roblocraft.parts;

import com.roblocraft.Roblocraft;
import com.roblocraft.physics.Material;
import com.sun.management.ThreadMXBean;
import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class PartBench {
    private static final int WARMUP = Integer.getInteger("roblocraft.partbench.warmup",60);
    private static final float SIZE = .96f;
    private static final ThreadMXBean THREADS = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final List<GarbageCollectorMXBean> COLLECTORS = ManagementFactory.getGarbageCollectorMXBeans();

    private final String scenario;
    private final int count;
    private final Random random = new Random(20261008L);
    private final List<String> labels = new ArrayList<>();
    private double[] mspt = new double[4096], manager = new double[4096], world = new double[4096], alloc = new double[4096], gc = new double[4096], cpu = new double[4096];
    private int[] parts = new int[4096], sleeping = new int[4096];
    private int samples, ticks, spawned, lastBlast;
    private long startNanos, startAlloc, startGc, startCpu;
    private String phase = "warmup";
    private BlockPos origin;
    private boolean done, finished, positioned;
    private final boolean keep = Boolean.getBoolean("roblocraft.partbench.keep");
    private final long limitNanos = Long.getLong("roblocraft.partbench.maxSeconds", 0L) * 1_000_000_000L;
    private long benchStart;

    private PartBench(String scenario, int count) {
        this.scenario = scenario;
        this.count = count;
    }

    static void initialize() {
        String spec = System.getProperty("roblocraft.partbench");
        if (spec == null || spec.isBlank()) return;
        String[] fields = spec.split(":");
        int count = fields.length > 1 ? Integer.parseInt(fields[1]) : 1000;
        PartBench bench = new PartBench(fields[0], count);
        ServerTickEvents.START_SERVER_TICK.register(bench::begin);
        ServerTickEvents.END_SERVER_TICK.register(bench::end);
    }

    private void begin(MinecraftServer server) {
        startNanos = System.nanoTime();
        startAlloc = THREADS.getThreadAllocatedBytes(Thread.currentThread().threadId());
        startGc = collectionMillis();
        startCpu = THREADS.getCurrentThreadCpuTime();
    }

    private static long collectionMillis() {
        long total = 0;
        for (GarbageCollectorMXBean collector : COLLECTORS) total += Math.max(0, collector.getCollectionTime());
        return total;
    }

    private void end(MinecraftServer server) {
        if (keep && !positioned && origin != null) position(server);
        if (done) return;
        long elapsed = System.nanoTime() - startNanos;
        ServerLevel level = server.overworld();
        if (ticks == 0) prepare(server, level);
        ticks++;
        if (benchStart == 0) benchStart = System.nanoTime();
        if (limitNanos > 0 && System.nanoTime() - benchStart > limitNanos) { Roblocraft.LOGGER.info("[PartBench] wall limit reached after {} ticks", ticks); done = true; }
        int t = ticks - WARMUP;
        if (keep && (t == 220 || t == 520)) mark("t" + t);
        if (t >= 0) {
            step(level, t);
            record(level, System.nanoTime()-startNanos, THREADS.getThreadAllocatedBytes(Thread.currentThread().threadId()) - startAlloc, collectionMillis() - startGc, (THREADS.getCurrentThreadCpuTime() - startCpu) / 1e6);
        }
        if (done && !finished) finish(server);
    }

    private void mark(String name) {
        try {
            Path dir = Path.of(System.getProperty("roblocraft.partbench.out", "."));
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("marker-" + name), "");
        } catch (IOException error) {
            Roblocraft.LOGGER.warn("[PartBench] could not write marker", error);
        }
    }

    private void position(MinecraftServer server) {
        for (net.minecraft.server.level.ServerPlayer player : server.getPlayerList().getPlayers()) {
            player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            player.getAbilities().mayfly = true;
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(server.overworld(), origin.getX() + 36, origin.getY() + 9, origin.getZ() + .5, 90f, 14f);
            positioned = true;
        }
    }

    private void prepare(MinecraftServer server, ServerLevel level) {
        server.setDifficulty(Difficulty.PEACEFUL, true);
        server.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        server.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        server.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        BlockPos spawn = level.getSharedSpawnPos();
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) level.setChunkForced((spawn.getX() >> 4) + x, (spawn.getZ() >> 4) + z, true);
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, spawn.getX(), spawn.getZ());
        origin = new BlockPos(spawn.getX(), ground, spawn.getZ());
        PhysicsLimit.set(server, Math.max(count, scenario.equals("rain") ? count : 0));
        Roblocraft.LOGGER.info("[PartBench] scenario={} count={} origin={} workers={}", scenario, count, origin, System.getProperty("roblocraft.physics.workers", "default"));
    }

    private int footprint() {
        return count >= 3000 ? 20 : count >= 800 ? 10 : 8;
    }

    private void spawn(ServerLevel level, int index, boolean flush, boolean asleep, int lifetime) {
        int width = footprint(), layer = index / (width * width), k = index % (width * width);
        double x = origin.getX() + .5 + (k % width - (width - 1) / 2.0) * (flush ? SIZE : 1.0);
        double z = origin.getZ() + .5 + (k / width - (width - 1) / 2.0) * (flush ? SIZE : 1.0);
        double y = origin.getY() + (flush ? SIZE / 2 + layer * SIZE + .001 : 2 + SIZE / 2 + layer * 1.0);
        Quaternionf rotation = flush ? new Quaternionf() : new Quaternionf().rotationXYZ((random.nextFloat() - .5f) * .6f, (random.nextFloat() - .5f) * .6f, (random.nextFloat() - .5f) * .6f);
        if (!flush) { x += (random.nextDouble() - .5) * .06; z += (random.nextDouble() - .5) * .06; }
        PhysicsParts.spawnBox(level, new Vec3(x, y, z), new Vector3f(SIZE), rotation, Vec3.ZERO, Vec3.ZERO, Material.Plastic, random.nextInt(0x1000000), lifetime, asleep);
    }

    private void blast(ServerLevel level, double radius, double heightFraction) {
        if(keep)mark("blast");
        int layers = (count + footprint() * footprint() - 1) / (footprint() * footprint());
        Vec3 center = new Vec3(origin.getX() + .5, origin.getY() + layers * SIZE * heightFraction, origin.getZ() + .5);
        com.roblocraft.gear.RobloxExplosion.blastParts(level, center, radius, 500000, 1);
    }

    private void step(ServerLevel level, int t) {
        switch (scenario) {
            case "empty" -> {phase=t<40?"rest-early":"rest";if(t>=400)done=true;}
            case "burst" -> {
                if(t==5&&keep)mark("burst-ready");
                if(t==10){phase="burst";PartSpawnBatch.begin(level,count);try{while(spawned<count)spawn(level,spawned++,true,true,-1);}finally{PartSpawnBatch.end(level);}lastBlast=t;}
                else phase=t<10?"pre":"rest";
                if(t>=210)done=true;
            }
            case "pile" -> {
                if (spawned < count) { phase = "spawn"; for (int i = 0; i < 250 && spawned < count; i++) spawn(level, spawned++, false, false, -1); if (spawned >= count) lastBlast = t; }
                else {
                    int since = t - lastBlast;
                    phase = since < 100 ? "fall" : since < 300 ? "settle1" : since < 600 ? "settle2" : "rest";
                    if (since >= 900) done = true;
                }
            }
            case "sleep" -> {
                if (spawned < count) { phase = "spawn"; for (int i = 0; i < 250 && spawned < count; i++) spawn(level, spawned++, true, true, -1); if (spawned >= count) lastBlast = t; }
                else { int since = t - lastBlast; phase = since < 40 ? "rest-early" : "rest"; if (since >= 400) done = true; }
            }
            case "blast" -> {
                if (spawned < count) { phase = "spawn"; for (int i = 0; i < 250 && spawned < count; i++) spawn(level, spawned++, true, true, -1); if (spawned >= count) lastBlast = t; }
                else {
                    int since = t - lastBlast;
                    if (since == 100) blast(level, 24, .35);
                    phase = since < 100 ? "pre" : since == 100 ? "blast-tick" : since < 120 ? "blast0" : since < 200 ? "blast1" : since < 400 ? "blast2" : since < 700 ? "blast3" : "rest";
                    if (since >= 900) done = true;
                }
            }
            case "repeat" -> {
                if (spawned < count) { phase = "spawn"; for (int i = 0; i < 250 && spawned < count; i++) spawn(level, spawned++, true, true, -1); if (spawned >= count) lastBlast = t; }
                else {
                    int since = t - lastBlast, cycle = (since - 40) / 100;
                    if (since >= 40 && (since - 40) % 100 == 0 && cycle < 6) blast(level, 14, .3);
                    phase = since < 40 ? "pre" : cycle < 6 ? "cycle" : "end";
                    if (since >= 700) done = true;
                }
            }
            case "rain" -> {
                int per = Math.max(1, count / 100);
                if (t < 500) {
                    phase = t < 120 ? "ramp" : "steady";
                    for (int i = 0; i < per; i++) {
                        double x = origin.getX() + .5 + (random.nextDouble() - .5) * 24, z = origin.getZ() + .5 + (random.nextDouble() - .5) * 24;
                        PhysicsParts.spawnBox(level, new Vec3(x, origin.getY() + 5 + random.nextDouble() * 8, z), new Vector3f(SIZE), new Quaternionf().rotationXYZ(random.nextFloat(), random.nextFloat(), random.nextFloat()), Vec3.ZERO, Vec3.ZERO, Material.Plastic, random.nextInt(0x1000000), 100, false);
                    }
                } else done = true;
            }
            default -> done = true;
        }
    }

    private void record(ServerLevel level, long elapsed, long allocated, long collected, double cpuMillis) {
        if (samples == mspt.length) {
            int n = samples * 2;
            mspt = Arrays.copyOf(mspt, n); manager = Arrays.copyOf(manager, n); world = Arrays.copyOf(world, n); alloc = Arrays.copyOf(alloc, n); gc = Arrays.copyOf(gc, n); cpu = Arrays.copyOf(cpu, n);
            parts = Arrays.copyOf(parts, n); sleeping = Arrays.copyOf(sleeping, n);
        }
        var m = PhysicsParts.manager(level);
        mspt[samples] = elapsed / 1e6;
        manager[samples] = m.milliseconds();
        world[samples] = m.world.milliseconds();
        alloc[samples] = allocated / 1024.0;
        gc[samples] = collected;
        cpu[samples] = cpuMillis;
        parts[samples] = m.parts().size();
        sleeping[samples] = (int) m.world.sleepingCount();
        labels.add(phase);
        samples++;
    }

    private static double percentile(double[] values, int n, double p) {
        double[] copy = Arrays.copyOf(values, n);
        Arrays.sort(copy);
        return copy[Math.min(n - 1, (int) Math.floor(p * n))];
    }

    private String summarize(String label) {
        int n = 0;
        double sum = 0, sumManager = 0, sumWorld = 0, sumAlloc = 0, sumGc = 0, sumCpu = 0, max = 0;
        int lastParts = 0, lastSleeping = 0;
        double[] selected = new double[samples];
        for (int i = 0; i < samples; i++) {
            if (label != null && !labels.get(i).equals(label)) continue;
            selected[n++] = mspt[i];
            sum += mspt[i]; sumManager += manager[i]; sumWorld += world[i]; sumAlloc += alloc[i]; sumGc += gc[i]; sumCpu += cpu[i];
            max = Math.max(max, mspt[i]);
            lastParts = parts[i]; lastSleeping = sleeping[i];
        }
        if (n == 0) return null;
        return String.format(Locale.ROOT, "%-11s ticks=%4d mspt mean=%7.2f p50=%7.2f p95=%7.2f max=%7.2f cpu=%7.2f | manager=%7.2f world=%7.2f | alloc=%8.0fKB/tick gc=%6.1fms/tick | parts=%d sleeping=%d awake=%d",
                label == null ? "ALL" : label, n, sum / n, percentile(selected, n, .5), percentile(selected, n, .95), max, sumCpu / n, sumManager / n, sumWorld / n, sumAlloc / n, sumGc / n, lastParts, lastSleeping, lastParts - lastSleeping);
    }

    private void finish(MinecraftServer server) {
        done = true;
        finished = true;
        StringBuilder out = new StringBuilder();
        out.append(String.format(Locale.ROOT, "scenario=%s count=%d workers=%s cpus=%d%n", scenario, count, System.getProperty("roblocraft.physics.workers", "default"), Runtime.getRuntime().availableProcessors()));
        List<String> order = new ArrayList<>();
        for (String label : labels) if (!order.contains(label)) order.add(label);
        for (String label : order) out.append(summarize(label)).append('\n');
        out.append(summarize(null)).append('\n');
        Roblocraft.LOGGER.info("[PartBench] results\n{}", out);
        try {
            Path dir = Path.of(System.getProperty("roblocraft.partbench.out", "."));
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("partbench-" + scenario + "-" + count + ".txt"), out.toString());
            StringBuilder csv = new StringBuilder("tick,phase,mspt,cpu,manager,world,allocKB,gcMs,parts,sleeping\n");
            for (int i = 0; i < samples; i++) csv.append(i).append(',').append(labels.get(i)).append(',').append(String.format(Locale.ROOT, "%.3f,%.3f,%.3f,%.3f,%.0f,%.0f,%d,%d%n", mspt[i], cpu[i], manager[i], world[i], alloc[i], gc[i], parts[i], sleeping[i]));
            Files.writeString(dir.resolve("partbench-" + scenario + "-" + count + ".csv"), csv.toString());
        } catch (IOException error) {
            Roblocraft.LOGGER.warn("[PartBench] could not write results", error);
        }
        if (keep) mark("done");
        else server.halt(false);
    }
}
