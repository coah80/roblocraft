package com.roblocraft.client.lighting;

import com.roblocraft.luau.env.BasePart;
import com.roblocraft.luau.env.FxInstance;
import com.roblocraft.luau.env.Visuals;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxColor3;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

public final class RbxLights {
    public static final int MAX = 32, TEXELS = 5, TILE = 64, STRIDE = 20;
    private static final float LAMP = 1.056f, POWER = 2.2f;
    private static final Vector3f AXIS = new Vector3f();
    private static final Vector4f U = new Vector4f(), V = new Vector4f();
    private static final Vector4f CLIP = new Vector4f(), RAY = new Vector4f();
    private static final Matrix4f VIEW = new Matrix4f(), INVERSE = new Matrix4f(), VP = new Matrix4f(), LAST_VIEW = new Matrix4f(), LAST_PROJ = new Matrix4f();
    private static final org.joml.FrustumIntersection FRUSTUM = new org.joml.FrustumIntersection();
    private static final float[] POINT = new float[3];
    private static float[] lights = new float[0];
    private static Object[] owners = new Object[0];
    private static int[] picks = new int[0];
    private static int pickCount;
    private static int lightCount;
    private static float[] scores = new float[0];
    private static int[] picked = new int[0];
    private static int[] counts = new int[0];
    private static float[] texels = new float[0];
    private static float[] rays = new float[0];
    private static java.nio.FloatBuffer uploadBuffer;
    private static int texture, texHeight, tilesX, tilesY, raysW, raysH;
    private static float tilePixels = TILE;
    private static boolean any, raysValid, uploadValid, anyTileFull;
    private static long lastPoseHash, lastColorHash;
    private static int lastFound;

    private RbxLights() {}

    public static boolean active() { return any; }

    public static String debug() {
        StringBuilder out = new StringBuilder("lights " + lightCount + " tiles " + tilesX + "x" + tilesY + " on=" + any);
        for (int i = 0; i < lightCount; i++) {
            int at = i * STRIDE;
            out.append(String.format(java.util.Locale.ROOT, " [%.1f,%.1f,%.1f range %.1f colour %.3f,%.3f,%.3f cos %.3f half %.2f,%.2f tile %.0f]", lights[at] / .36f, lights[at + 1] / .36f, lights[at + 2] / .36f, lights[at + 3] / .36f, lights[at + 4], lights[at + 5], lights[at + 6], lights[at + 11], lights[at + 15] / .36f, lights[at + 19] / .36f, lights[at + 7]));
        }
        return out.toString();
    }

    public static int texture() { return texture; }

    public static void upload() {
        RenderSystem.setShaderTexture(3, texture);
        RenderSystem.setShaderTexture(4, com.roblocraft.client.LightShadows.texture());
    }

    public static void uniforms(net.minecraft.client.renderer.ShaderInstance shader) {
        shader.safeGetUniform("RbxLightTiles").set((float) tilesX, (float) tilesY);
        shader.safeGetUniform("RbxLightTile").set(tilePixels);
        shader.safeGetUniform("RbxLightOn").set(any ? 1f : 0f);
    }

    public static void prepare(WorldRenderContext c) {
        any = false;
        var mc = Minecraft.getInstance();
        var env = com.roblocraft.luau.client.ClientHost.env();
        if (env == null || mc.level == null || c.camera() == null) return;
        var mode = RbxRender.refresh();
        if (mode != RbxRender.Mode.INLINE && mode != RbxRender.Mode.DEFERRED) return;
        if (com.roblocraft.luau.client.VisualLighting.lighting() == null) return;
        var main = mc.getMainRenderTarget();
        int width = main.width, height = main.height;
        if (width <= 0 || height <= 0) return;
        tilesX = (width + TILE - 1) / TILE;
        tilesY = (height + TILE - 1) / TILE;
        int tiles = tilesX * tilesY;
        if (counts.length < tiles) {
            counts = new int[tiles];
            scores = new float[tiles * MAX];
            picked = new int[tiles * MAX];
            texels = new float[tiles * MAX * TEXELS * 4];
            rays = new float[tiles * 3];
            raysValid = false;
            uploadValid = false;
        }
        VP.set(c.projectionMatrix()).mul(c.positionMatrix());
        FRUSTUM.set(VP);
        collect(env, c);
        if (lightCount == 0) { uploadValid = false; return; }
        if (com.roblocraft.luau.client.VisualLighting.placeMaterials() && pickCount > 0) com.roblocraft.client.LightShadows.update(c.camera().getPosition(), lights, owners, picks, pickCount);
        long poseHash = poseHash(width, height);
        long colorHash = colorHash();
        if (uploadValid && texHeight == tiles && poseHash == lastPoseHash && (!anyTileFull || colorHash == lastColorHash)) {
            if (colorHash == lastColorHash) { any = lastFound > 0; return; }
            if (lastFound == 0) { lastColorHash = colorHash; return; }
            for (int t = 0; t < tiles; t++) {
                int count = counts[t];
                for (int i = 0; i < count; i++) write(t * MAX + i, picked[t * MAX + i]);
                if (count < MAX) texels[(t * MAX + count) * TEXELS * 4 + 3] = 0f;
            }
            uploadTexture(tiles);
            lastColorHash = colorHash;
            any = true;
            return;
        }
        java.util.Arrays.fill(counts, 0, tiles, 0);
        distribute(c, width, height);
        int found = 0;
        boolean full = false;
        for (int t = 0; t < tiles; t++) {
            int ct = counts[t];
            found += ct;
            if (ct >= MAX) full = true;
        }
        lastPoseHash = poseHash;
        lastColorHash = colorHash;
        lastFound = found;
        anyTileFull = full;
        if (found == 0) { uploadValid = true; return; }
        for (int t = 0; t < tiles; t++) {
            int count = counts[t];
            for (int i = 0; i < count; i++) write(t * MAX + i, picked[t * MAX + i]);
            if (count < MAX) texels[(t * MAX + count) * TEXELS * 4 + 3] = 0f;
        }
        uploadTexture(tiles);
        uploadValid = true;
        any = true;
    }

    private static long poseHash(int width, int height) {
        long h = width * 31L + height;
        h = h * 31L + lightCount;
        h = h * 31L + Float.floatToRawIntBits(VP.m00());
        h = h * 31L + Float.floatToRawIntBits(VP.m01());
        h = h * 31L + Float.floatToRawIntBits(VP.m02());
        h = h * 31L + Float.floatToRawIntBits(VP.m10());
        h = h * 31L + Float.floatToRawIntBits(VP.m11());
        h = h * 31L + Float.floatToRawIntBits(VP.m12());
        h = h * 31L + Float.floatToRawIntBits(VP.m20());
        h = h * 31L + Float.floatToRawIntBits(VP.m21());
        h = h * 31L + Float.floatToRawIntBits(VP.m22());
        h = h * 31L + Float.floatToRawIntBits(VP.m30());
        h = h * 31L + Float.floatToRawIntBits(VP.m31());
        h = h * 31L + Float.floatToRawIntBits(VP.m32());
        for (int l = 0; l < lightCount; l++) {
            int at = l * STRIDE;
            h = h * 31L + Float.floatToRawIntBits(lights[at]);
            h = h * 31L + Float.floatToRawIntBits(lights[at + 1]);
            h = h * 31L + Float.floatToRawIntBits(lights[at + 2]);
            h = h * 31L + Float.floatToRawIntBits(lights[at + 3]);
            for (int k = 7; k < STRIDE; k++) h = h * 31L + Float.floatToRawIntBits(lights[at + k]);
        }
        return h;
    }

    private static long colorHash() {
        long h = lightCount;
        for (int l = 0; l < lightCount; l++) {
            int at = l * STRIDE;
            h = h * 31L + Float.floatToRawIntBits(lights[at + 4]);
            h = h * 31L + Float.floatToRawIntBits(lights[at + 5]);
            h = h * 31L + Float.floatToRawIntBits(lights[at + 6]);
        }
        return h;
    }

    private static void collect(com.roblocraft.luau.env.RbxEnv env, WorldRenderContext c) {
        var camera = c.camera().getPosition();
        float cx = (float) camera.x, cy = (float) camera.y, cz = (float) camera.z;
        int n = 0;
        pickCount = 0;
        for (FxInstance f : env.fx.lights) {
            if (f.destroyed() || !f.inWorld()) continue;
            Lamp lamp = f.drawnRevision == f.revision && f.drawn instanceof Lamp known ? known : lamp(f);
            if (!lamp.lit) continue;
            com.roblocraft.luau.env.Instance parent = f.parent();
            BasePart host = parent instanceof BasePart part ? part : null;
            if (host != null && lamp.cachedHost == host && lamp.cachedFrame == host.cframe && lamp.hostSx == host.sx && lamp.hostSy == host.sy && lamp.hostSz == host.sz) {
            } else {
                RbxCFrame frame = host != null ? host.cframe : f.worldFrame();
                if (frame == null) continue;
                if (lamp.cachedFrame != frame || lamp.cachedHost != host || (host != null && (lamp.hostSx != host.sx || lamp.hostSy != host.sy || lamp.hostSz != host.sz))) {
                    updateLampPose(lamp, frame, host);
                }
            }
            float lx = lamp.wx - cx, ly = lamp.wy - cy, lz = lamp.wz - cz;
            if (!FRUSTUM.testSphere(lx, ly, lz, lamp.cullRadius)) continue;
            if (lights.length < (n + 1) * STRIDE) {
                float[] grown = new float[Math.max((n + 1) * STRIDE, lights.length * 2 + STRIDE * 256)];
                System.arraycopy(lights, 0, grown, 0, n * STRIDE);
                lights = grown;
                owners = java.util.Arrays.copyOf(owners, grown.length / STRIDE);
                picks = java.util.Arrays.copyOf(picks, grown.length / STRIDE);
            }
            int at = n * STRIDE;
            lights[at] = lx;
            lights[at + 1] = ly;
            lights[at + 2] = lz;
            lights[at + 3] = lamp.range;
            lights[at + 4] = lamp.r;
            lights[at + 5] = lamp.g;
            lights[at + 6] = lamp.b;
            lights[at + 7] = -1;
            lights[at + 8] = lamp.nx;
            lights[at + 9] = lamp.ny;
            lights[at + 10] = lamp.nz;
            lights[at + 11] = lamp.point ? 0 : lamp.cos;
            owners[n] = f;
            if (lamp.shadows) {
                int rank = Math.min((int) (Math.sqrt(lx * lx + ly * ly + lz * lz) * 4), 2047);
                picks[pickCount++] = rank << 20 | n;
            }
            lights[at + 12] = lamp.ux; lights[at + 13] = lamp.uy; lights[at + 14] = lamp.uz; lights[at + 15] = lamp.halfU;
            lights[at + 16] = lamp.vx; lights[at + 17] = lamp.vy; lights[at + 18] = lamp.vz; lights[at + 19] = lamp.halfV;
            n++;
        }
        lightCount = n;
    }

    private static void updateLampPose(Lamp lamp, RbxCFrame frame, BasePart host) {
        lamp.cachedFrame = frame;
        lamp.cachedHost = host;
        if (host != null) { lamp.hostSx = host.sx; lamp.hostSy = host.sy; lamp.hostSz = host.sz; }
        lamp.wx = frame.x * .36f;
        lamp.wy = frame.y * .36f;
        lamp.wz = frame.z * .36f;
        if (lamp.point) {
            lamp.nx = lamp.ny = lamp.nz = 0;
            lamp.ux = lamp.uy = lamp.uz = lamp.halfU = 0;
            lamp.vx = lamp.vy = lamp.vz = lamp.halfV = 0;
            lamp.cullRadius = lamp.range;
            return;
        }
        String face = lamp.face;
        faceNormal(frame, face);
        lamp.nx = AXIS.x; lamp.ny = AXIS.y; lamp.nz = AXIS.z;
        float halfU = 0, halfV = 0;
        if (lamp.surface && host != null) {
            faceBasis(frame, face, host);
            halfU = U.w;
            halfV = V.w;
            float depth = (face.equals("Right") || face.equals("Left") ? host.sx : face.equals("Top") || face.equals("Bottom") ? host.sy : host.sz) * .18f;
            lamp.wx += AXIS.x * depth;
            lamp.wy += AXIS.y * depth;
            lamp.wz += AXIS.z * depth;
        } else {
            float upX = Math.abs(AXIS.y) > .9f ? 1 : 0, upY = Math.abs(AXIS.y) > .9f ? 0 : 1;
            V.set(upX, upY, 0, 0);
        }
        float ux = AXIS.y * V.z - AXIS.z * V.y, uy = AXIS.z * V.x - AXIS.x * V.z, uz = AXIS.x * V.y - AXIS.y * V.x;
        float size = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
        if (size > 1e-5f) { ux /= size; uy /= size; uz /= size; }
        float vx = uy * AXIS.z - uz * AXIS.y, vy = uz * AXIS.x - ux * AXIS.z, vz = ux * AXIS.y - uy * AXIS.x;
        lamp.ux = ux; lamp.uy = uy; lamp.uz = uz; lamp.halfU = halfU;
        lamp.vx = vx; lamp.vy = vy; lamp.vz = vz; lamp.halfV = halfV;
        lamp.cullRadius = lamp.range + (float) Math.sqrt(halfU * halfU + halfV * halfV);
    }

    private static final class Lamp {
        boolean lit, point, surface, shadows;
        float range, r, g, b, cos;
        String face = "";
        RbxCFrame cachedFrame;
        BasePart cachedHost;
        float hostSx, hostSy, hostSz;
        float wx, wy, wz, nx, ny, nz, ux, uy, uz, halfU, vx, vy, vz, halfV, cullRadius;
    }

    private static Lamp lamp(FxInstance f) {
        Lamp lamp = new Lamp();
        f.drawn = lamp;
        f.drawnRevision = f.revision;
        String kind = f.className();
        lamp.point = kind.equals("PointLight");
        lamp.surface = kind.equals("SurfaceLight");
        if (!f.bool("Enabled") || !lamp.point && !lamp.surface && !kind.equals("SpotLight")) return lamp;
        double brightness = f.number("Brightness"), range = f.number("Range");
        if (!(brightness > 0) || !(range > 0)) return lamp;
        RbxColor3 color = Visuals.color(f, "Color", new RbxColor3(1f, 1f, 1f));
        lamp.lit = true;
        lamp.range = (float) Math.min(range, 60) * .36f;
        lamp.r = LAMP * (float) brightness * (float) Math.pow(color.r, POWER);
        lamp.g = LAMP * (float) brightness * (float) Math.pow(color.g, POWER);
        lamp.b = LAMP * (float) brightness * (float) Math.pow(color.b, POWER);
        lamp.shadows = f.bool("Shadows");
        if (lamp.point) return lamp;
        lamp.face = f.text("Face");
        lamp.cos = Math.min((float) Math.cos(Math.toRadians(Math.clamp(f.number("Angle"), 0, 180)) * .5), .9999f);
        if (lamp.cos == 0f) lamp.cos = 1e-6f;
        return lamp;
    }

    private static void faceNormal(RbxCFrame frame, String face) {
        float x = 0, y = 0, z = 0;
        switch (face) {
            case "Right" -> x = 1;
            case "Left" -> x = -1;
            case "Top" -> y = 1;
            case "Bottom" -> y = -1;
            case "Back" -> z = 1;
            default -> z = -1;
        }
        AXIS.set(frame.r00 * x + frame.r01 * y + frame.r02 * z, frame.r10 * x + frame.r11 * y + frame.r12 * z, frame.r20 * x + frame.r21 * y + frame.r22 * z);
        if (AXIS.lengthSquared() > 1e-9f) AXIS.normalize();
    }

    private static void faceBasis(RbxCFrame frame, String face, BasePart part) {
        boolean x = face.equals("Right") || face.equals("Left");
        boolean y = face.equals("Top") || face.equals("Bottom");
        float ux0 = x ? 0 : y ? 0 : 1, uy0 = x ? 1 : 0, uz0 = y ? 1 : 0;
        float vx0 = y ? 1 : 0, vy0 = (!x && !y) ? 1 : 0, vz0 = x ? 1 : 0;
        U.set(frame.r00 * ux0 + frame.r01 * uy0 + frame.r02 * uz0, frame.r10 * ux0 + frame.r11 * uy0 + frame.r12 * uz0, frame.r20 * ux0 + frame.r21 * uy0 + frame.r22 * uz0, 0);
        V.set(frame.r00 * vx0 + frame.r01 * vy0 + frame.r02 * vz0, frame.r10 * vx0 + frame.r11 * vy0 + frame.r12 * vz0, frame.r20 * vx0 + frame.r21 * vy0 + frame.r22 * vz0, 0);
        if (U.lengthSquared() > 1e-9f) U.normalize();
        if (V.lengthSquared() > 1e-9f) V.normalize();
        U.w = (x ? part.sy : y ? part.sz : part.sx) * .18f;
        V.w = (x ? part.sz : y ? part.sx : part.sy) * .18f;
    }

    private static void distribute(WorldRenderContext c, int width, int height) {
        Matrix4f view = c.positionMatrix();
        Matrix4f proj = c.projectionMatrix();
        float scaleX = proj.m00() * width * .5f, scaleY = proj.m11() * height * .5f;
        float slope = TILE * .75f / Math.min(scaleX, scaleY);
        if (!raysValid || raysW != width || raysH != height || !LAST_VIEW.equals(view, 1e-6f) || !LAST_PROJ.equals(proj, 1e-6f)) {
            LAST_VIEW.set(view);
            LAST_PROJ.set(proj);
            raysW = width;
            raysH = height;
            raysValid = true;
            INVERSE.set(VP).invert();
            for (int ty = 0; ty < tilesY; ty++) for (int tx = 0; tx < tilesX; tx++) {
                RAY.set(((tx + .5f) * TILE) / width * 2f - 1f, ((ty + .5f) * TILE) / height * 2f - 1f, 1f, 1f).mul(INVERSE);
                float w = Math.abs(RAY.w) < 1e-9f ? 1 : RAY.w;
                float dx = RAY.x / w, dy = RAY.y / w, dz = RAY.z / w;
                float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                int at = (ty * tilesX + tx) * 3;
                if (length < 1e-9f) { rays[at] = rays[at + 1] = rays[at + 2] = 0; continue; }
                rays[at] = dx / length; rays[at + 1] = dy / length; rays[at + 2] = dz / length;
            }
        }
        for (int l = 0; l < lightCount; l++) {
            int at = l * STRIDE;
            float px = lights[at], py = lights[at + 1], pz = lights[at + 2];
            float range = lights[at + 3] + (float) Math.sqrt(lights[at + 15] * lights[at + 15] + lights[at + 19] * lights[at + 19]);
            float distance = (float) Math.sqrt(px * px + py * py + pz * pz);
            CLIP.set(px, py, pz, 1f).mul(view);
            float forward = -CLIP.z;
            if (forward < -range) continue;
            int x0 = 0, x1 = tilesX - 1, y0 = 0, y1 = tilesY - 1;
            if (forward > range * 1.05f) {
                CLIP.mul(c.projectionMatrix());
                float sx = (CLIP.x / CLIP.w * .5f + .5f) * width, sy = (CLIP.y / CLIP.w * .5f + .5f) * height;
                float radius = Math.max(scaleX, scaleY) * range / (float) Math.sqrt(forward * forward - range * range) + 2;
                x0 = Math.max(0, (int) Math.floor((sx - radius) / TILE));
                x1 = Math.min(tilesX - 1, (int) Math.floor((sx + radius) / TILE));
                y0 = Math.max(0, (int) Math.floor((sy - radius) / TILE));
                y1 = Math.min(tilesY - 1, (int) Math.floor((sy + radius) / TILE));
            }
            for (int ty = y0; ty <= y1; ty++) for (int tx = x0; tx <= x1; tx++) {
                int ray = (ty * tilesX + tx) * 3;
                float dx = rays[ray], dy = rays[ray + 1], dz = rays[ray + 2];
                if (dx == 0 && dy == 0 && dz == 0) continue;
                float along = px * dx + py * dy + pz * dz;
                if (along < -range || along < 0 && distance > range) continue;
                float lx = px - dx * along, ly = py - dy * along, lz = pz - dz * along;
                float miss = (float) Math.sqrt(lx * lx + ly * ly + lz * lz) - range;
                if (miss > slope * Math.max(along + range, 0)) continue;
                float reach = 1 + miss / range;
                float glow = Math.max(lights[at + 4], Math.max(lights[at + 5], lights[at + 6]));
                insert(ty * tilesX + tx, reach < 1 ? -glow * (1 - reach) * (1 - reach) : miss, l);
            }
        }
    }

    private static void insert(int tile, float score, int light) {
        int base = tile * MAX, count = counts[tile];
        if (count < MAX) {
            int at = count;
            while (at > 0 && scores[base + at - 1] < score) {
                scores[base + at] = scores[base + at - 1];
                picked[base + at] = picked[base + at - 1];
                at--;
            }
            scores[base + at] = score;
            picked[base + at] = light;
            counts[tile] = count + 1;
            return;
        }
        if (score >= scores[base]) return;
        scores[base] = score;
        picked[base] = light;
        for (int i = 0; i < MAX - 1 && scores[base + i] < scores[base + i + 1]; i++) {
            float s = scores[base + i];
            scores[base + i] = scores[base + i + 1];
            scores[base + i + 1] = s;
            int p = picked[base + i];
            picked[base + i] = picked[base + i + 1];
            picked[base + i + 1] = p;
        }
    }

    private static void write(int slot, int light) {
        int at = light * STRIDE, out = slot * TEXELS * 4;
        texels[out] = lights[at];
        texels[out + 1] = lights[at + 1];
        texels[out + 2] = lights[at + 2];
        texels[out + 3] = lights[at + 3];
        texels[out + 4] = lights[at + 4];
        texels[out + 5] = lights[at + 5];
        texels[out + 6] = lights[at + 6];
        texels[out + 7] = lights[at + 7];
        texels[out + 8] = lights[at + 8];
        texels[out + 9] = lights[at + 9];
        texels[out + 10] = lights[at + 10];
        texels[out + 11] = lights[at + 11];
        texels[out + 12] = lights[at + 12];
        texels[out + 13] = lights[at + 13];
        texels[out + 14] = lights[at + 14];
        texels[out + 15] = lights[at + 15];
        texels[out + 16] = lights[at + 16];
        texels[out + 17] = lights[at + 17];
        texels[out + 18] = lights[at + 18];
        texels[out + 19] = lights[at + 19];
    }

    private static void uploadTexture(int tiles) {
        if (texture == 0) {
            texture = GL11.glGenTextures();
            texHeight = 0;
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        if (texHeight != tiles) {
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, MAX * TEXELS, tiles, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (java.nio.FloatBuffer) null);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            texHeight = tiles;
        }
        int needed = tiles * MAX * TEXELS * 4;
        if (uploadBuffer == null || uploadBuffer.capacity() < needed) {
            if (uploadBuffer != null) org.lwjgl.system.MemoryUtil.memFree(uploadBuffer);
            uploadBuffer = org.lwjgl.system.MemoryUtil.memAllocFloat(needed);
        }
        uploadBuffer.clear();
        uploadBuffer.put(texels, 0, needed).flip();
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, MAX * TEXELS, tiles, GL11.GL_RGBA, GL11.GL_FLOAT, uploadBuffer);
    }
}
