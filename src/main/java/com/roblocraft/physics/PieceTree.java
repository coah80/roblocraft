package com.roblocraft.physics;

final class PieceTree {
    private static final int LEAF = 4;
    private double[] box = new double[0], bounds;
    private int[] kid = new int[0], order = new int[0], stack = new int[0];
    private int nodes;
    int[] hits = new int[0];
    boolean valid;

    void build(double[] pieceBounds, int count) {
        bounds = pieceBounds;
        if (order.length < count) {
            order = new int[count];
            hits = new int[count];
            box = new double[count * 12];
            kid = new int[count * 4];
            stack = new int[count * 2 + 2];
        }
        for (int i = 0; i < count; i++) order[i] = i;
        nodes = 0;
        split(0, count);
        valid = true;
    }

    private int split(int from, int to) {
        int node = nodes++, o = node * 6;
        double l0 = Double.POSITIVE_INFINITY, l1 = l0, l2 = l0, h0 = Double.NEGATIVE_INFINITY, h1 = h0, h2 = h0;
        for (int k = from; k < to; k++) {
            int p = order[k] * 6;
            if (bounds[p] < l0) l0 = bounds[p];
            if (bounds[p + 1] < l1) l1 = bounds[p + 1];
            if (bounds[p + 2] < l2) l2 = bounds[p + 2];
            if (bounds[p + 3] > h0) h0 = bounds[p + 3];
            if (bounds[p + 4] > h1) h1 = bounds[p + 4];
            if (bounds[p + 5] > h2) h2 = bounds[p + 5];
        }
        box[o] = l0; box[o + 1] = l1; box[o + 2] = l2; box[o + 3] = h0; box[o + 4] = h1; box[o + 5] = h2;
        if (to - from <= LEAF) { kid[node * 2] = -from - 1; kid[node * 2 + 1] = to - from; return node; }
        int axis = h0 - l0 >= h1 - l1 && h0 - l0 >= h2 - l2 ? 0 : h1 - l1 >= h2 - l2 ? 1 : 2;
        double middle = axis == 0 ? l0 + h0 : axis == 1 ? l1 + h1 : l2 + h2;
        int i = from, j = to - 1;
        while (i <= j) {
            int p = order[i] * 6 + axis;
            if (bounds[p] + bounds[p + 3] < middle) i++;
            else { int t = order[i]; order[i] = order[j]; order[j] = t; j--; }
        }
        if (i == from || i == to) i = (from + to) >>> 1;
        int left = split(from, i), right = split(i, to);
        kid[node * 2] = left;
        kid[node * 2 + 1] = right;
        return node;
    }

    boolean touches(double[] q, int at) {
        int top = 0;
        stack[top++] = 0;
        while (top > 0) {
            int node = stack[--top];
            if (!PhysicsWorld.near(q, at, box, node * 6)) continue;
            int k = kid[node * 2];
            if (k >= 0) { stack[top++] = kid[node * 2 + 1]; stack[top++] = k; continue; }
            for (int i = -k - 1, end = i + kid[node * 2 + 1]; i < end; i++) if (PhysicsWorld.near(q, at, bounds, order[i] * 6)) return true;
        }
        return false;
    }

    int reach(double[] q, int at, double pad) {
        int n = 0, top = 0;
        stack[top++] = 0;
        while (top > 0) {
            int node = stack[--top];
            if (PhysicsWorld.gap(q, at, box, node * 6) >= pad) continue;
            int k = kid[node * 2];
            if (k >= 0) { stack[top++] = kid[node * 2 + 1]; stack[top++] = k; continue; }
            for (int i = -k - 1, end = i + kid[node * 2 + 1]; i < end; i++) {
                int p = order[i];
                if (PhysicsWorld.gap(q, at, bounds, p * 6) < pad) hits[n++] = p;
            }
        }
        return n;
    }

    int query(double[] q, int at) {
        int n = 0, top = 0;
        stack[top++] = 0;
        while (top > 0) {
            int node = stack[--top];
            if (!PhysicsWorld.near(q, at, box, node * 6)) continue;
            int k = kid[node * 2];
            if (k >= 0) { stack[top++] = kid[node * 2 + 1]; stack[top++] = k; continue; }
            for (int i = -k - 1, end = i + kid[node * 2 + 1]; i < end; i++) {
                int p = order[i];
                if (PhysicsWorld.near(q, at, bounds, p * 6)) hits[n++] = p;
            }
        }
        if (n > 1) java.util.Arrays.sort(hits, 0, n);
        return n;
    }
}
