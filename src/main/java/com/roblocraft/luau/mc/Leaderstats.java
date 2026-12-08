package com.roblocraft.luau.mc;

import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.Player;
import com.roblocraft.luau.env.RbxEnv;
import com.roblocraft.luau.env.ValueInstance;
import com.roblocraft.luau.vm.LObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

final class Leaderstats {
    private Leaderstats() {}

    static final int MAX_LEADERSTATS = 4;
    static LeaderstatsPayload last;

    record Stat(String name, String display, Double number, boolean primary, double priority, int order) {}

    static List<Stat> stats(Player p) {
        ArrayList<Stat> out = new ArrayList<>();
        Instance folder = null;
        for (Instance c : p.children()) if (c.name().equals("leaderstats")) {
            folder = c;
            break;
        }
        if (folder == null) return out;
        int order = 0;
        for (Instance c : folder.children()) {
            if (!(c instanceof ValueInstance v)) continue;
            String cls = v.className();
            Object value = v.value();
            String display;
            Double number = null;
            switch (cls) {
                case "IntValue", "NumberValue", "DoubleConstrainedValue", "IntConstrainedValue" -> {
                    double d = value instanceof Double x ? x : 0;
                    number = d;
                    display = format(d);
                }
                case "BoolValue" -> {
                    boolean b = Boolean.TRUE.equals(value);
                    number = b ? 1.0 : 0.0;
                    display = b ? "1" : "0";
                }
                case "StringValue" -> display = LuauServer.decode(value instanceof String s ? s : "");
                default -> {
                    continue;
                }
            }
            boolean primary = false;
            double priority = 0;
            for (Instance m : c.children()) {
                if (m.name().equals("IsPrimary") && m instanceof ValueInstance mv && Boolean.TRUE.equals(mv.value())) primary = true;
                if (m.name().equals("Priority") && m instanceof ValueInstance mv && mv.value() instanceof Double d) priority = d;
            }
            out.add(new Stat(c.name(), display, number, primary, priority, order++));
        }
        out.sort(Comparator.comparing((Stat s) -> !s.primary).thenComparing(s -> -s.priority).thenComparingInt(s -> s.order));
        return out;
    }

    static String format(double d) {
        if (d == Math.rint(d) && Math.abs(d) < 1e15) return String.format(java.util.Locale.ROOT, "%,d", (long) d);
        String t = LObject.num2str(d);
        int dot = t.indexOf('.');
        if (dot < 0 || t.contains("e")) return t;
        String ip = t.substring(0, dot);
        boolean neg = ip.startsWith("-");
        if (neg) ip = ip.substring(1);
        String grouped = ip.isEmpty() ? "0" : String.format(java.util.Locale.ROOT, "%,d", Long.parseLong(ip));
        return (neg ? "-" : "") + grouped + t.substring(dot);
    }

    static void broadcast(MinecraftServer server, RbxEnv env, Map<UUID, Player> players) {
        LinkedHashSet<String> columns = new LinkedHashSet<>();
        ArrayList<Object[]> rows = new ArrayList<>();
        for (Map.Entry<UUID, Player> e : players.entrySet()) {
            List<Stat> s = stats(e.getValue());
            for (Stat st : s) columns.add(LuauServer.decode(st.name()));
            rows.add(new Object[] {e.getKey(), s});
        }
        List<String> cols = new ArrayList<>(columns).subList(0, Math.min(MAX_LEADERSTATS, columns.size()));
        ArrayList<LeaderstatsPayload.Row> out = new ArrayList<>();
        if (!cols.isEmpty()) {
            for (Object[] r : rows) {
                @SuppressWarnings("unchecked") List<Stat> s = (List<Stat>) r[1];
                ArrayList<String> values = new ArrayList<>();
                ArrayList<Double> numbers = new ArrayList<>();
                for (String col : cols) {
                    Stat found = null;
                    for (Stat st : s) if (LuauServer.decode(st.name()).equals(col)) {
                        found = st;
                        break;
                    }
                    values.add(found == null ? "" : found.display());
                    numbers.add(found == null ? null : found.number());
                }
                out.add(new LeaderstatsPayload.Row((UUID) r[0], values, numbers));
            }
        }
        LeaderstatsPayload payload = new LeaderstatsPayload(new ArrayList<>(cols), out);
        if (payload.equals(last) && server.getTickCount() % 100 != 0) return;
        last = payload;
        for (ServerPlayer viewer : server.getPlayerList().getPlayers())
            if (ServerPlayNetworking.canSend(viewer, LeaderstatsPayload.TYPE)) ServerPlayNetworking.send(viewer, payload);
    }
}
