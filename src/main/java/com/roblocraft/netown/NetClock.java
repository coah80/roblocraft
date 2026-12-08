package com.roblocraft.netown;

public final class NetClock {
    private NetClock() {}
    private static final long BASE = System.nanoTime();
    private static double offset;
    private static double rtt = 100, minRtt = Double.MAX_VALUE;
    private static int samples;
    private static boolean synced;

    public static double local() { return (System.nanoTime() - BASE) / 1e6; }

    public static double server() { return local() + offset; }
    public static double rtt() { return rtt; }
    public static boolean synced() { return synced; }

    public static void pong(double sent, double serverClock) {
        double now = local(), round = now - sent;
        if (round < 0 || round > 5000) return;
        double sample = serverClock + round / 2 - now;
        minRtt = Math.min(minRtt, round);
        if (!synced) { offset = sample; rtt = round; synced = true; samples = 1; return; }
        if (round > minRtt * 1.5 + 5) return;
        offset += .2 * (sample - offset);
        rtt += .2 * (round - rtt);
        samples++;
    }

    public static void reset() { offset = 0; rtt = 100; minRtt = Double.MAX_VALUE; samples = 0; synced = false; }
}
