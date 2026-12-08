package com.roblocraft.client.netown;

import com.roblocraft.netown.NetClock;
import com.roblocraft.parts.PhysicsPartEntity;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import java.util.function.Consumer;

public final class NetOwnProbe {
    private NetOwnProbe() {}

    private static Consumer<String> sink = line -> { };
    private static int watched = -1;
    private static boolean contactMode, armed, contacted;
    private static double restX, restY, restZ;
    private static long markNanos;
    private static double epsilon = .02;

    private static int traceId = -1, traceLeft;

    public static void initialize() {
        WorldRenderEvents.START.register(context -> frame(Minecraft.getInstance()));
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (traceLeft <= 0 || mc.level == null) return;
            traceLeft--;
            var p = part(mc, traceId);
            if (p == null) return;
            var b = p.body;
            sink.accept(String.format("trace t=%d id=%d pos=%.3f,%.3f,%.3f drawn=%b body=%s", mc.level.getGameTime(), traceId, p.getX(), p.getY(), p.getZ(), p.netown.owned,
                b == null ? "none" : String.format("v=%.2f,%.2f,%.2f sleep=%b frozen=%b anch=%b p=%.3f,%.3f,%.3f", b.linearVelocity.x, b.linearVelocity.y, b.linearVelocity.z, b.sleeping, b.frozen, b.anchored, b.position.x, b.position.y, b.position.z)));
        });
    }

    private static PhysicsPartEntity part(Minecraft mc, int id) {
        return mc.level != null && mc.level.getEntity(id) instanceof PhysicsPartEntity p ? p : null;
    }

    public static boolean run(Minecraft mc, String command, String rest, Consumer<String> out) {
        sink = out;
        String[] a = rest.isBlank() ? new String[0] : rest.split("\\s+");
        switch (command) {
            case "net" -> out.accept("net " + ClientPartSim.get().describe());
            case "parts" -> {
                double radius = a.length > 0 ? Double.parseDouble(a[0]) : 16;
                if (mc.level == null || mc.player == null) return true;
                for (var p : mc.level.getEntitiesOfClass(PhysicsPartEntity.class, mc.player.getBoundingBox().inflate(radius)))
                    out.accept(String.format("part id=%d uuid=%s pos=%.3f,%.3f,%.3f owner=%d owned=%b streamed=%b sleeping=%b anchored=%b", p.getId(), p.getUUID(), p.getX(), p.getY(), p.getZ(), p.owner(), p.netown.owned, p.netown.streamed, p.sleeping(), p.anchored));
            }
            case "dump" -> {
                for (String id : a) {
                    var p = part(mc, Integer.parseInt(id));
                    if (p == null) out.accept("dump " + id + " missing");
                    else out.accept(String.format("dump id=%d uuid=%s pos=%.4f,%.4f,%.4f sleeping=%b owner=%d", p.getId(), p.getUUID(), p.getX(), p.getY(), p.getZ(), p.sleeping(), p.owner()));
                }
            }
            case "trace" -> { traceId = Integer.parseInt(a[0]); traceLeft = Integer.parseInt(a[1]); }
            case "clock" -> out.accept(String.format("clock server=%.1f local=%.1f rtt=%.1f synced=%b", NetClock.server(), NetClock.local(), NetClock.rtt(), NetClock.synced()));
            case "cursorat" -> {
                var p = com.roblocraft.client.ui.WorldProjection.project(new net.minecraft.world.phys.Vec3(Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2])));
                if (p == null) { out.accept("cursorat offscreen"); return true; }
                double x = p.x() * com.roblocraft.client.ui.UiConfig.scale() * mc.getWindow().getScreenWidth() / mc.getWindow().getWidth(), y = p.y() * com.roblocraft.client.ui.UiConfig.scale() * mc.getWindow().getScreenHeight() / mc.getWindow().getHeight();
                var mouse = (com.roblocraft.mixin.client.MouseAccess) mc.mouseHandler;
                mouse.robloxCursorX(x); mouse.robloxCursorY(y);
                out.accept(String.format("cursorat %.1f,%.1f", x, y));
            }
            case "lat" -> {
                switch (a[0]) {
                    case "watch" -> {
                        watched = Integer.parseInt(a[1]);
                        contactMode = a[2].equals("contact");
                        boolean any = a[2].equals("any");
                        if (a.length > 3) epsilon = Double.parseDouble(a[3]);
                        var p = part(mc, watched);
                        if (p == null) { out.accept("lat missing " + watched); watched = -1; return true; }
                        var rest0 = p.interpolatedPosition(partial(mc));
                        restX = rest0.x; restY = rest0.y; restZ = rest0.z;
                        armed = true;
                        contacted = any;
                        markNanos = System.nanoTime();
                        out.accept(String.format("lat watching %d mode=%s rest=%.3f,%.3f,%.3f", watched, a[2], restX, restY, restZ));
                    }
                    case "mark" -> {
                        markNanos = System.nanoTime();
                        var p = part(mc, watched);
                        if (p != null) { var pos = p.interpolatedPosition(partial(mc)); restX = pos.x; restY = pos.y; restZ = pos.z; }
                        armed = true;
                        contacted = true;
                    }
                    case "stop" -> { watched = -1; armed = false; }
                    default -> { return false; }
                }
            }
            default -> { return false; }
        }
        return true;
    }

    private static float partial(Minecraft mc) { return mc.getTimer().getGameTimeDeltaPartialTick(false); }

    private static void frame(Minecraft mc) {
        if (watched < 0 || !armed || mc.player == null) return;
        var p = part(mc, watched);
        if (p == null) return;
        long now = System.nanoTime();
        if (contactMode && !contacted) {
            AABB box = p.getBoundingBox().inflate(.04, 0, .04);
            double speed = Math.hypot(mc.player.getX() - mc.player.xo, mc.player.getZ() - mc.player.zo);
            if (box.intersects(mc.player.getBoundingBox()) && speed > .02) {
                contacted = true;
                markNanos = now;
                sink.accept(String.format("lat contact id=%d tick=%d epoch=%d", watched, mc.level.getGameTime(), System.currentTimeMillis()));
            }
        }
        if (!contacted) return;
        var pos = p.interpolatedPosition(partial(mc));
        double d = Math.sqrt((pos.x - restX) * (pos.x - restX) + (pos.y - restY) * (pos.y - restY) + (pos.z - restZ) * (pos.z - restZ));
        if (d > epsilon) {
            armed = false;
            sink.accept(String.format("lat moved id=%d ms=%.1f dist=%.3f tick=%d epoch=%d", watched, (now - markNanos) / 1e6, d, mc.level.getGameTime(), System.currentTimeMillis()));
        }
    }
}
