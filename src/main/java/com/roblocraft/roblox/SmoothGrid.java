package com.roblocraft.roblox;

import java.io.IOException;

public final class SmoothGrid {
    private SmoothGrid() {}

    public static final String[] MATERIALS = {
        "Air", "Water", "Grass", "Slate", "Concrete", "Brick", "Sand", "WoodPlanks", "Rock", "Glacier", "Snow", "Sandstone",
        "Mud", "Basalt", "Ground", "CrackedLava", "Asphalt", "Cobblestone", "Ice", "LeafyGrass", "Salt", "Limestone", "Pavement"
    };

    public static final String[] COLOR_ORDER = {
        "Grass", "Slate", "Concrete", "Brick", "Sand", "WoodPlanks", "Rock", "Glacier", "Snow", "Sandstone", "Mud", "Basalt",
        "Ground", "CrackedLava", "Asphalt", "Cobblestone", "Ice", "LeafyGrass", "Salt", "Limestone", "Pavement"
    };

    public static final int[] DEFAULT_RGB = {
        0x6F7E3E, 0x585956, 0x989898, 0x8A6149, 0xCFCBA7, 0xAC946C, 0x636466, 0xDDE4E5, 0xEBFDFF, 0x947C5F,
        0x797062, 0x4B4A4A, 0x8C8268, 0xFF1843, 0x505454, 0x868676, 0xCCD2DF, 0x6A8640, 0xFFFFFE, 0xFFF3C0, 0x8F9087
    };

    public static final class Voxel {
        public int x, y, z;
        public int material;
        public int occupancy;
        public int water;
    }

    public static int[] materialColors(byte[] blob) {
        if (blob == null || blob.length != 69) return null;
        int[] out = new int[COLOR_ORDER.length];
        for (int i = 0; i < COLOR_ORDER.length; i++)
            out[i] = (blob[6 + i * 3] & 255) << 16 | (blob[7 + i * 3] & 255) << 8 | (blob[8 + i * 3] & 255);
        return out;
    }

    public static final class Reader {
        private final byte[] blob;
        private final int side;
        private final long chunkVoxels;
        private int pos = 2, cx, cy, cz, material, occupancy, water;
        private long filled, run;
        private boolean open;

        public Reader(byte[] blob) throws IOException {
            if (blob.length < 2) throw new IOException("Terrain grid is empty");
            int version = blob[0] & 255, chunkLog = blob[1] & 255;
            if (version != 1) throw new IOException("Unsupported terrain grid version " + version);
            if (chunkLog > 8) throw new IOException("Unsupported terrain chunk size " + chunkLog);
            this.blob = blob;
            side = 1 << chunkLog;
            chunkVoxels = (long) side * side * side;
            if (chunkVoxels > 1 << 24) throw new IOException("Terrain chunk too large");
        }

        public boolean next(Voxel v) throws IOException {
            while (run == 0) {
                if (!nextRun()) return false;
                if ((material == 0 || occupancy == 0) && water == 0) {
                    filled += run;
                    run = 0;
                }
            }
            long cell = filled++;
            run--;
            v.x = cx * side + (int) (cell % side);
            v.z = cz * side + (int) (cell / side % side);
            v.y = cy * side + (int) (cell / ((long) side * side));
            v.material = material;
            v.occupancy = occupancy;
            v.water = water;
            return true;
        }

        public long count() throws IOException {
            long voxels = 0;
            while (nextRun()) {
                if ((material != 0 && occupancy != 0) || water != 0) voxels += run;
                filled += run;
                run = 0;
            }
            return voxels;
        }

        private boolean nextRun() throws IOException {
            if (open && filled >= chunkVoxels) open = false;
            if (!open) {
                if (pos >= blob.length) return false;
                if (pos + 12 > blob.length) throw new IOException("Truncated terrain chunk header");
                cx += i32(blob, pos);
                cy += i32(blob, pos + 1);
                cz += i32(blob, pos + 2);
                pos += 12;
                if (Math.abs(cx) > 262144 || Math.abs(cy) > 262144 || Math.abs(cz) > 262144) throw new IOException("Terrain chunk out of range");
                filled = 0;
                open = true;
            }
            if (pos >= blob.length) throw new IOException("Truncated terrain voxels");
            int flag = blob[pos++] & 255;
            material = flag & 63;
            occupancy = (flag & 64) != 0 ? take(blob, pos++) & 255 : 255;
            water = 0;
            run = 1;
            if ((flag & 128) != 0) {
                int length = take(blob, pos++) & 255;
                if (length == 0) water = take(blob, pos++) & 255;
                else run = length + 1;
            }
            if (run > chunkVoxels - filled) throw new IOException("Terrain voxel run overruns chunk");
            return true;
        }
    }

    private static int take(byte[] blob, int pos) throws IOException {
        if (pos >= blob.length) throw new IOException("Truncated terrain voxel");
        return blob[pos] & 255;
    }

    private static int i32(byte[] blob, int column) {
        return (blob[column] & 255) << 24 | (blob[column + 3] & 255) << 16 | (blob[column + 6] & 255) << 8 | (blob[column + 9] & 255);
    }
}
