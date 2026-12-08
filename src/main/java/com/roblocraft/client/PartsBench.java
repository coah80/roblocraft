package com.roblocraft.client;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.roblocraft.Roblocraft;
import com.sun.management.ThreadMXBean;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

public final class PartsBench {
    public static volatile boolean ACTIVE;
    private static final ThreadMXBean ALLOCATION = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final Map<String, long[]> NETWORK = new java.util.concurrent.ConcurrentHashMap<>();
    private static double[] frames = new double[1 << 16], ticks = new double[1 << 14];
    private static int frameCount, tickCount;
    private static long cpuStart, lastFrame, tickStart, partNanos, partCalls, allocatedStart, gcCountStart, gcNanosStart, startNanos, endNanos;
    private static String label = "";
    private static int pending;
    private static boolean installed;
    private static final int SAMPLED = 96;
    private static final int[] sampledIds = new int[SAMPLED];
    private static int sampledCount;
    private static final double[][] sampledPosition = new double[SAMPLED][3];
    private static final float[][] velocities = new float[SAMPLED][1 << 14];
    private static final int[] velocityCount = new int[SAMPLED];
    private static final org.joml.Vector3d sampleScratch = new org.joml.Vector3d();
    private static final org.joml.Quaternionf sampleRotation = new org.joml.Quaternionf();
    private static long lastSample, lastPick;

    public static void initialize() {
        if (installed) return;
        installed = true;
        ALLOCATION.setThreadAllocatedMemoryEnabled(true);
        WorldRenderEvents.START.register(context -> {
            if (!ACTIVE) return;
            long now = System.nanoTime();
            if (lastFrame != 0 && frameCount < frames.length) frames[frameCount++] = (now - lastFrame) / 1e6;
            lastFrame = now;
            sample(Minecraft.getInstance(), now);
            if (now >= endNanos) finish(Minecraft.getInstance());
        });
        ClientTickEvents.START_CLIENT_TICK.register(mc -> { if (ACTIVE) tickStart = System.nanoTime(); });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> { if (ACTIVE && tickStart != 0 && tickCount < ticks.length) ticks[tickCount++] = (System.nanoTime() - tickStart) / 1e6; });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> install(handler.getConnection()));
    }

    private static void pick(Minecraft mc) {
        sampledCount = 0;
        if (mc.level == null) return;
        for (var part : ClientEntities.parts()) {
            if (part.sleeping() || !part.clientMoving()) continue;
            if (mc.player.distanceToSqr(part) > 50 * 50) continue;
            sampledIds[sampledCount] = part.getId();
            velocityCount[sampledCount] = 0;
            sampledPosition[sampledCount][0] = Double.NaN;
            if (++sampledCount == SAMPLED) break;
        }
    }

    private static void sample(Minecraft mc, long now) {
        if (mc.level == null) return;
        if (sampledCount == 0) { if (now - lastPick > 500_000_000L) { lastPick = now; pick(mc); } lastSample = now; return; }
        double dt = (now - lastSample) / 1e9;
        lastSample = now;
        for (int i = 0; i < sampledCount; i++) {
            if (!(mc.level.getEntity(sampledIds[i]) instanceof com.roblocraft.parts.PhysicsPartEntity part)) continue;
            part.interpolate(0, now, sampleScratch, sampleRotation);
            var last = sampledPosition[i];
            if (!Double.isNaN(last[0]) && dt > 0 && velocityCount[i] < velocities[i].length) {
                double dx = sampleScratch.x - last[0], dy = sampleScratch.y - last[1], dz = sampleScratch.z - last[2];
                velocities[i][velocityCount[i]++] = (float) (Math.sqrt(dx * dx + dy * dy + dz * dz) / dt);
            }
            last[0] = sampleScratch.x;
            last[1] = sampleScratch.y;
            last[2] = sampleScratch.z;
        }
    }

    public static long renderBegin() { return ACTIVE ? System.nanoTime() : 0; }

    public static void renderEnd(long start) {
        renderEnd(start,1);
    }

    public static void renderEnd(long start,int count) {
        if (start == 0) return;
        partNanos += System.nanoTime() - start;
        partCalls+=count;
    }

    public static void setup(Minecraft mc) {
        mc.options.pauseOnLostFocus = false;
        mc.options.onboardAccessibility = false;
        mc.options.enableVsync().set(false);
        mc.options.framerateLimit().set(260);
        mc.options.hideGui = true;
        mc.getWindow().updateVsync(false);
        org.lwjgl.glfw.GLFW.glfwSwapInterval(0);
    }

    public static void run(Minecraft mc, String name, double seconds) {
        label = name;
        frameCount = tickCount = 0;
        lastFrame = tickStart = 0;
        partNanos = partCalls = 0;
        NETWORK.clear();
        cpuStart = ALLOCATION.getCurrentThreadCpuTime();
        allocatedStart = ALLOCATION.getThreadAllocatedBytes(Thread.currentThread().threadId());
        gcCountStart = gcCount();
        gcNanosStart = gcMillis();
        startNanos = System.nanoTime();
        endNanos = startNanos + (long) (seconds * 1e9);
        sampledCount = 0;
        ACTIVE = true;
    }

    private static long gcCount() { long n = 0; for (var bean : ManagementFactory.getGarbageCollectorMXBeans()) n += Math.max(0, bean.getCollectionCount()); return n; }
    private static long gcMillis() { long n = 0; for (var bean : ManagementFactory.getGarbageCollectorMXBeans()) n += Math.max(0, bean.getCollectionTime()); return n; }

    private static void finish(Minecraft mc) {
        ACTIVE = false;
        double seconds = (System.nanoTime() - startNanos) / 1e9;
        double[] sorted = Arrays.copyOf(frames, frameCount);
        Arrays.sort(sorted);
        double sum = 0;
        for (double value : sorted) sum += value;
        int n = sorted.length;
        double mean = n == 0 ? 0 : sum / n, p99 = n == 0 ? 0 : sorted[Math.min(n - 1, (int) Math.ceil(n * .99) - 1)], p999 = n == 0 ? 0 : sorted[Math.min(n - 1, (int) Math.ceil(n * .999) - 1)];
        int worst = Math.max(1, n / 100);
        double worstSum = 0;
        for (int i = n - worst; i < n; i++) worstSum += sorted[i];
        double[] tickSorted = Arrays.copyOf(ticks, tickCount);
        Arrays.sort(tickSorted);
        double tickSum = 0;
        for (double value : tickSorted) tickSum += value;
        var o = new JsonObject();
        o.addProperty("label", label);
        o.addProperty("seconds", round(seconds));
        o.addProperty("frames", n);
        o.addProperty("meanFps", round(n == 0 ? 0 : 1000 / mean));
        o.addProperty("meanFrameMs", round(mean));
        o.addProperty("p99FrameMs", round(p99));
        o.addProperty("onePercentLowFps", round(p99 == 0 ? 0 : 1000 / p99));
        o.addProperty("worstOnePercentAvgFps", round(worstSum == 0 ? 0 : 1000 / (worstSum / worst)));
        o.addProperty("p999FrameMs", round(p999));
        o.addProperty("maxFrameMs", round(n == 0 ? 0 : sorted[n - 1]));
        o.addProperty("mainThreadCpuMsPerFrame", round(n == 0 ? 0 : (ALLOCATION.getCurrentThreadCpuTime() - cpuStart) / 1e6 / n));
        o.addProperty("partRenderMsPerFrame", round(n == 0 ? 0 : partNanos / 1e6 / n));
        o.addProperty("staticPartsDrawn", StaticParts.partsDrawn());
        o.addProperty("partsDrawnPerFrame", round(n == 0 ? 0 : partCalls / (double) n));
        o.addProperty("clientTicks", tickSorted.length);
        o.addProperty("clientTickMeanMs", round(tickSorted.length == 0 ? 0 : tickSum / tickSorted.length));
        o.addProperty("clientTickMaxMs", round(tickSorted.length == 0 ? 0 : tickSorted[tickSorted.length - 1]));
        o.addProperty("gcCount", gcCount() - gcCountStart);
        o.addProperty("gcPauseMs", gcMillis() - gcNanosStart);
        o.addProperty("renderThreadAllocMBps", round((ALLOCATION.getThreadAllocatedBytes(Thread.currentThread().threadId()) - allocatedStart) / 1048576.0 / seconds));
        if (sampledCount > 0) {
            double cvSum = 0, stallSum = 0;
            int used = 0;
            for (int i = 0; i < sampledCount; i++) {
                int count = velocityCount[i];
                if (count < 20) continue;
                float[] v = Arrays.copyOf(velocities[i], count);
                double average = 0;
                for (float value : v) average += value;
                average /= count;
                double variance = 0;
                int stalls = 0;
                for (float value : v) { variance += (value - average) * (value - average); if (value < average * .25) stalls++; }
                cvSum += average > 0 ? Math.sqrt(variance / count) / average : 0;
                stallSum += stalls / (double) count;
                used++;
            }
            if (used > 0) {
                o.addProperty("interpSampledParts", used);
                o.addProperty("interpVelocityCv", round(cvSum / used));
                o.addProperty("interpStallFraction", round(stallSum / used));
            }
        }
        long totalBytes = 0, totalPackets = 0;
        var network = new JsonObject();
        for (var entry : new TreeMap<>(NETWORK).entrySet()) {
            totalBytes += entry.getValue()[0];
            totalPackets += entry.getValue()[1];
            var e = new JsonObject();
            e.addProperty("bytesPerSec", round(entry.getValue()[0] / seconds));
            e.addProperty("packetsPerSec", round(entry.getValue()[1] / seconds));
            network.add(entry.getKey(), e);
        }
        o.addProperty("netBytesPerSec", round(totalBytes / seconds));
        o.addProperty("netPacketsPerSec", round(totalPackets / seconds));
        o.add("net", network);
        var json = new GsonBuilder().setPrettyPrinting().create().toJson(o);
        try {
            var dir = mc.gameDirectory.toPath().resolve("partbench");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(label + ".json"), json);
        } catch (Exception e) { Roblocraft.LOGGER.warn("partbench write failed", e); }
        MpControl.out("partbench done " + label + " " + o.toString());
    }

    private static double round(double value) { return Math.round(value * 100) / 100.0; }

    private static void record(String key, int bytes) {
        long[] entry = NETWORK.computeIfAbsent(key, k -> new long[2]);
        entry[0] += bytes;
        entry[1]++;
    }

    private static void install(net.minecraft.network.Connection connection) {
        Channel channel = null;
        try {
            for (var field : net.minecraft.network.Connection.class.getDeclaredFields())
                if (Channel.class.isAssignableFrom(field.getType())) { field.setAccessible(true); channel = (Channel) field.get(connection); break; }
        } catch (ReflectiveOperationException e) { return; }
        if (channel == null) return;
        var pipeline = channel.pipeline();
        if (pipeline.get("splitter") == null || pipeline.get("decoder") == null) return;
        var sizes = new ArrayDeque<Integer>();
        if (pipeline.get("partbench_wire") != null) pipeline.remove("partbench_wire");
        if (pipeline.get("partbench_packet") != null) pipeline.remove("partbench_packet");
        pipeline.addAfter("splitter", "partbench_wire", new ChannelInboundHandlerAdapter() {
            @Override public void channelRead(ChannelHandlerContext ctx, Object msg) {
                if (ACTIVE && msg instanceof io.netty.buffer.ByteBuf buf) { int length = buf.readableBytes(); synchronized (sizes) { sizes.add(length + (length < 128 ? 1 : length < 16384 ? 2 : 3)); } }
                ctx.fireChannelRead(msg);
            }
        });
        pipeline.addAfter("decoder", "partbench_packet", new ChannelInboundHandlerAdapter() {
            @Override public void channelRead(ChannelHandlerContext ctx, Object msg) {
                if (ACTIVE) {
                    Integer size;
                    synchronized (sizes) { size = sizes.poll(); }
                    if (size != null) {
                        String key;
                        if (msg instanceof ClientboundCustomPayloadPacket custom) key = "payload:" + custom.payload().type().id();
                        else key = msg.getClass().getSimpleName();
                        record(key, size);
                    }
                } else synchronized (sizes) { sizes.clear(); }
                ctx.fireChannelRead(msg);
            }
        });
    }
}
