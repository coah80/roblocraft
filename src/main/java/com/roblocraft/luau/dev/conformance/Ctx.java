package com.roblocraft.luau.dev.conformance;

import java.util.ArrayList;
import java.util.List;

public final class Ctx {
    public static final String CPP = "Conformance.test.cpp";

    private static final ThreadLocal<Ctx> CUR = new ThreadLocal<>();

    public static final class RequireFailed extends Error {
        public RequireFailed(String message) {
            super(message, null, false, false);
        }
    }

    public final String name;
    public final List<String> failures = new ArrayList<>();
    private String subcase = "";

    public Ctx(String name) {
        this.name = name;
    }

    public static Ctx cur() {
        return CUR.get();
    }

    public void bind() {
        CUR.set(this);
    }

    private String where(int line) {
        return (subcase.isEmpty() ? "" : "[" + subcase + "] ") + CPP + ":" + line + ": ";
    }

    public synchronized boolean check(boolean cond, String expr, int line) {
        if (!cond) failures.add(where(line) + "CHECK(" + expr + ") failed");
        return cond;
    }

    public synchronized boolean check(boolean cond, String expr, int line, Object detail) {
        if (!cond) failures.add(where(line) + "CHECK(" + expr + ") failed; got " + detail);
        return cond;
    }

    public synchronized void require(boolean cond, String expr, int line) {
        if (!cond) {
            String msg = where(line) + "REQUIRE(" + expr + ") failed";
            failures.add(msg);
            throw new RequireFailed(msg);
        }
    }

    public synchronized void require(boolean cond, String expr, int line, Object detail) {
        if (!cond) {
            String msg = where(line) + "REQUIRE(" + expr + ") failed; got " + detail;
            failures.add(msg);
            throw new RequireFailed(msg);
        }
    }

    public synchronized void fail(String message, int line) {
        String msg = where(line) + "FAIL: " + message;
        failures.add(msg);
        throw new RequireFailed(msg);
    }

    public synchronized void note(String message) {
        failures.add((subcase.isEmpty() ? "" : "[" + subcase + "] ") + message);
    }

    public interface Body {
        void run() throws Throwable;
    }

    public void subcase(String label, Body body) throws Throwable {
        String saved = subcase;
        subcase = saved.isEmpty() ? label : saved + "/" + label;
        try {
            body.run();
        } catch (RequireFailed e) {
        } finally {
            subcase = saved;
        }
    }

    public static boolean CHECK(boolean cond, String expr, int line) {
        return cur().check(cond, expr, line);
    }

    public static boolean CHECK(boolean cond, String expr, int line, Object detail) {
        return cur().check(cond, expr, line, detail);
    }

    public static void REQUIRE(boolean cond, String expr, int line) {
        cur().require(cond, expr, line);
    }

    public static void REQUIRE(boolean cond, String expr, int line, Object detail) {
        cur().require(cond, expr, line, detail);
    }

    public static void FAIL(String message, int line) {
        cur().fail(message, line);
    }

    static String peek(com.roblocraft.luau.vm.LuaState L) {
        if (L.top <= L.base) return "<empty>";
        Object o = L.stack[L.top - 1];
        return o instanceof Double d ? com.roblocraft.luau.vm.LObject.num2str(d) : String.valueOf(o);
    }
}
