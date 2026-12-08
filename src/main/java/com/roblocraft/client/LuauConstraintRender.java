package com.roblocraft.client;

import com.roblocraft.luau.mc.LuauConstraintPayload;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

public final class LuauConstraintRender {
    private LuauConstraintRender() {}

    static volatile List<LuauConstraintPayload.Entry> entries = List.of();

    public static void receive(LuauConstraintPayload payload) {
        entries = payload.entries();
    }

    public static void clear() {
        entries = List.of();
    }

    static void line(com.mojang.blaze3d.vertex.PoseStack stack, com.mojang.blaze3d.vertex.VertexConsumer out, double x0, double y0, double z0, double x1, double y1,
        double z1, float r, float g, float b, float a) {
        Matrix4f pose = stack.last().pose();
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 1e-9 ? (float) (dx / len) : 0, ny = len > 1e-9 ? (float) (dy / len) : 1, nz = len > 1e-9 ? (float) (dz / len) : 0;
        out.addVertex(pose, (float) x0, (float) y0, (float) z0).setColor(r, g, b, a).setNormal(nx, ny, nz);
        out.addVertex(pose, (float) x1, (float) y1, (float) z1).setColor(r, g, b, a).setNormal(nx, ny, nz);
    }

    static void beam(com.mojang.blaze3d.vertex.PoseStack stack, com.mojang.blaze3d.vertex.VertexConsumer out, double x0, double y0, double z0, double x1, double y1,
        double z1, double thickness, float r, float g, float b, float a) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-9) return;
        double ux = dx / len, uy = dy / len, uz = dz / len;
        double px = -uz, py = 0, pz = ux;
        double plen = Math.sqrt(px * px + pz * pz);
        if (plen < 1e-6) { px = 1; py = 0; pz = 0; }
        else { px /= plen; pz /= plen; }
        double qx = uy * pz - uz * py, qy = uz * px - ux * pz, qz = ux * py - uy * px;
        double h = thickness / 2;
        for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2)
            line(stack, out, x0 + (px * sx + qx * sy) * h, y0 + (py * sx + qy * sy) * h, z0 + (pz * sx + qz * sy) * h,
                x1 + (px * sx + qx * sy) * h, y1 + (py * sx + qy * sy) * h, z1 + (pz * sx + qz * sy) * h, r, g, b, a);
    }

    static void coil(com.mojang.blaze3d.vertex.PoseStack stack, com.mojang.blaze3d.vertex.VertexConsumer out, double x0, double y0, double z0, double x1, double y1,
        double z1, double radius, int coils, float r, float g, float b, float a) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6) return;
        double ux = dx / len, uy = dy / len, uz = dz / len;
        double px = -uz, py = 0, pz = ux;
        double plen = Math.sqrt(px * px + pz * pz);
        if (plen < 1e-6) { px = 1; py = 0; pz = 0; }
        else { px /= plen; pz /= plen; }
        double qx = uy * pz - uz * py, qy = uz * px - ux * pz, qz = ux * py - uy * px;
        double end = Math.min(0.12 * len, Math.max(radius * 0.5, 0.05));
        int segs = Math.max(8, coils * 8);
        double lx = x0, ly = y0, lz = z0;
        for (int i = 1; i <= segs; i++) {
            double t = i / (double) segs;
            double cx = x0 + dx * t, cy = y0 + dy * t, cz = z0 + dz * t;
            if (t > end / len && t < 1 - end / len && coils > 0) {
                double ct = (t - end / len) / (1 - 2 * end / len);
                double ang = ct * coils * Math.PI * 2;
                double ca = Math.cos(ang) * radius, sa = Math.sin(ang) * radius;
                cx += px * ca + qx * sa;
                cy += py * ca + qy * sa;
                cz += pz * ca + qz * sa;
            }
            line(stack, out, lx, ly, lz, cx, cy, cz, r, g, b, a);
            lx = cx;
            ly = cy;
            lz = cz;
        }
    }

    static void gizmo(com.mojang.blaze3d.vertex.PoseStack stack, com.mojang.blaze3d.vertex.VertexConsumer out, double x, double y, double z, double size, float r,
        float g, float b, float a) {
        line(stack, out, x - size, y, z, x + size, y, z, r, g, b, a);
        line(stack, out, x, y - size, z, x, y + size, z, r, g, b, a);
        line(stack, out, x, y, z - size, x, y, z + size, r, g, b, a);
    }

    static void render(WorldRenderContext c) {
        var list = entries;
        if (list.isEmpty() || c.matrixStack() == null || c.consumers() == null || c.world() == null) return;
        var cam = c.camera().getPosition();
        var stack = c.matrixStack();
        stack.pushPose();
        stack.translate(-cam.x, -cam.y, -cam.z);
        var out = c.consumers().getBuffer(RenderType.lines());
        for (var e : list) {
            float r = ((e.color() >> 16) & 255) / 255f, g = ((e.color() >> 8) & 255) / 255f, b = (e.color() & 255) / 255f;
            switch (e.kind()) {
                case 0, 1 -> beam(stack, out, e.x0(), e.y0(), e.z0(), e.x1(), e.y1(), e.z1(), Math.max(e.thickness(), 0.04), r, g, b, 1);
                case 2 -> coil(stack, out, e.x0(), e.y0(), e.z0(), e.x1(), e.y1(), e.z1(), e.radius(), e.coils(), r, g, b, 1);
                case 3 -> {
                    beam(stack, out, e.x0(), e.y0(), e.z0(), e.x1(), e.y1(), e.z1(), Math.max(e.thickness(), 0.04), r, g, b, 1);
                    gizmo(stack, out, e.x0(), e.y0(), e.z0(), 0.15, r, g, b, 1);
                }
                default -> {
                    gizmo(stack, out, e.x0(), e.y0(), e.z0(), 0.12, r, g, b, 1);
                    gizmo(stack, out, e.x1(), e.y1(), e.z1(), 0.12, r, g, b, 1);
                }
            }
        }
        stack.popPose();
    }
}
