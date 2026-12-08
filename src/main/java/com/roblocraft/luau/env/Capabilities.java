package com.roblocraft.luau.env;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class Capabilities {
    private record Row(String kind, String cls, String name, String cap) {}

    private static final List<Row> ROWS = new ArrayList<>();
    private static final Map<String, String> CREATE = new HashMap<>();

    static {
        try (InputStream in = Capabilities.class.getResourceAsStream("/assets/roblocraft/luau/capabilities.txt")) {
            if (in == null) throw new IllegalStateException("missing capabilities.txt resource");
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                if (line.isEmpty()) continue;
                String[] f = line.split("\t", -1);
                if (f[0].equals("N")) CREATE.put(f[1], f[2]);
                else ROWS.add(new Row(f[0], f[1], f[2], f.length > 3 ? f[3] : null));
            }
        } catch (IOException e) {
            throw new IllegalStateException("capabilities.txt unreadable", e);
        }
    }

    private Capabilities() {}

    static String createError(String className) {
        return CREATE.get(className);
    }

    static void apply(RbxEnv env) {
        for (Row r : ROWS) {
            ClassDesc c = env.cls(r.cls);
            if (c == null) continue;
            Object m = find(c, r.name);
            switch (r.kind) {
                case "X" -> c.hide(r.name);
                case "R", "W" -> {
                    ClassDesc.Property p = m == null ? new ClassDesc.Property(r.name, "", (e, s) -> null, null, null, true, false) : m instanceof ClassDesc.Property own ? own.copy() : null;
                    if (p == null) continue;
                    if (r.kind.equals("R")) p.readCap = r.cap;
                    else p.writeCap = r.cap;
                    c.members.put(r.name, p);
                }
                case "M" -> {
                    ClassDesc.Method body = m == null ? new ClassDesc.Method(r.name, (e, s, a) -> 0, false) : m instanceof ClassDesc.Method own ? new ClassDesc.Method(own.name, own.body, own.yields) : null;
                    if (body == null) continue;
                    body.callCap = r.cap;
                    c.members.put(r.name, body);
                }
                case "G" -> {
                    if (m == null) c.members.put(r.name, new ClassDesc.Event(r.name, s -> s.event(r.name)));
                }
                case "E", "K" -> {
                    if (r.kind.equals("E") && !(m instanceof ClassDesc.Event)) {
                        ClassDesc.Event gated = new ClassDesc.Event(r.name, s -> s.event(r.name));
                        gated.cap = r.cap;
                        c.members.put(r.name, gated);
                        continue;
                    }
                    ClassDesc.Property p = m instanceof ClassDesc.Property own ? own.copy() : null;
                    if (p != null) {
                        p.readCap = r.cap;
                        p.writeCap = r.cap;
                        p.callbackGate = r.kind.equals("K");
                        c.members.put(r.name, p);
                    } else if (m == null) {
                        p = new ClassDesc.Property(r.name, "", (e, s) -> null, null, null, true, false);
                        p.readCap = r.cap;
                        p.writeCap = r.cap;
                        p.callbackGate = r.kind.equals("K");
                        c.members.put(r.name, p);
                    } else if (m instanceof ClassDesc.Event ev) {
                        ClassDesc.Event gated = new ClassDesc.Event(ev.name, ev.getter);
                        gated.cap = r.cap;
                        c.members.put(r.name, gated);
                    }
                }
                default -> {
                }
            }
        }
    }

    private static Object find(ClassDesc c, String name) {
        for (ClassDesc at = c; at != null; at = at.superclass) {
            Object m = at.members.get(name);
            if (m != null) return m;
        }
        return null;
    }
}
