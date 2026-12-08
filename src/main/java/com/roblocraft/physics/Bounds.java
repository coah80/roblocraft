package com.roblocraft.physics;

public record Bounds(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
    public boolean intersects(Bounds b) {
        return maxX >= b.minX
                && minX <= b.maxX
                && maxY >= b.minY
                && minY <= b.maxY
                && maxZ >= b.minZ
                && minZ <= b.maxZ;
    }

    public Bounds expand(double r) {
        return new Bounds(minX - r, minY - r, minZ - r, maxX + r, maxY + r, maxZ + r);
    }
}
