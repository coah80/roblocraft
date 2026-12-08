package com.roblocraft.luau.dev;

import com.roblocraft.luau.dev.conformance.Cases;
import com.roblocraft.luau.dev.conformance.Ctx;
import com.roblocraft.luau.dev.conformance.Harness;
import com.roblocraft.luau.dev.conformance.MissingApi;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class ConformanceRunner {
    private ConformanceRunner() {}

    static final long TIMEOUT_MS = 60_000;
    static final long STACK_SIZE = 512L << 20;

    static String stackHead(Throwable t, int lines) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        String[] all = sw.toString().split("\\R");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(lines, all.length); i++) {
            if (i > 0) sb.append('\n');
            sb.append(all[i]);
        }
        return sb.toString();
    }

    static boolean matches(Cases.Case c, List<String> names) {
        if (names.isEmpty()) return true;
        for (String n : names) {
            if (n.equals(c.name())) return true;
            for (String f : c.files()) if (n.equals(f)) return true;
        }
        return false;
    }

    static String runCase(Cases.Case c) {
        if (c.skip() != null) return "SKIP " + c.name() + ": " + c.skip();

        List<String> missing = MissingApi.missingOf(c.needs());
        if (!missing.isEmpty()) return "FAIL " + c.name() + ": missing VM API " + String.join(", ", missing);

        Ctx ctx = new Ctx(c.name());
        Throwable[] thrown = {null};

        Thread t = new Thread(null, () -> {
            ctx.bind();
            try {
                c.body().run();
            } catch (Ctx.RequireFailed e) {
            } catch (Throwable e) {
                thrown[0] = e;
            }
        }, "case-" + c.name(), STACK_SIZE);
        t.setDaemon(true);
        t.start();
        try {
            t.join(TIMEOUT_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        if (t.isAlive()) {
            t.interrupt();
            return "FAIL " + c.name() + ": timeout (" + TIMEOUT_MS / 1000 + " s)";
        }

        List<String> parts = new ArrayList<>();
        synchronized (ctx) {
            parts.addAll(ctx.failures);
        }
        if (thrown[0] != null) parts.add("Java exception: " + stackHead(thrown[0], 15));

        if (parts.isEmpty()) return "PASS " + c.name();
        return "FAIL " + c.name() + ": " + String.join("\n    ", parts);
    }

    public static void main(String[] args) {
        List<String> names = new ArrayList<>();
        Path dir = null;
        for (String a : args) {
            if (a.equals("-v")) Harness.verbose = true;
            else if (a.equals("-limitedstack")) Harness.limitedstack = true;
            else if (a.startsWith("-O")) Harness.optimizationLevel = Integer.parseInt(a.substring(2));
            else if (dir == null) dir = Path.of(a);
            else names.add(a);
        }
        if (dir == null) {
            System.err.println("usage: ConformanceRunner <conformance-dir> [-O0|-O1|-O2] [-v] [-limitedstack] [case-or-file ...]");
            System.exit(2);
        }
        Harness.conformanceDir = dir;

        for (String n : names) {
            boolean found = false;
            for (Cases.Case c : Cases.ALL) if (matches(c, List.of(n))) found = true;
            if (!found) System.err.println("no case or file named " + n);
        }

        int pass = 0;
        int fail = 0;
        int skipped = 0;
        for (Cases.Case c : Cases.ALL) {
            if (!matches(c, names)) continue;
            String line = runCase(c);
            System.out.println(line);
            System.out.flush();
            if (line.startsWith("PASS ")) pass++;
            else if (line.startsWith("SKIP ")) skipped++;
            else fail++;
        }

        System.out.println("conformance O" + Harness.optimizationLevel + ": " + pass + " passed, " + fail + " failed, " + skipped + " skipped");
        System.out.flush();
        System.exit(fail == 0 ? 0 : 1);
    }
}
