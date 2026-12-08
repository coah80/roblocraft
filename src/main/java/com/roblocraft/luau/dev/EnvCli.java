package com.roblocraft.luau.dev;

import com.roblocraft.luau.env.BasePart;
import com.roblocraft.luau.env.Player;
import com.roblocraft.luau.env.Players;
import com.roblocraft.luau.env.RbxEnv;
import com.roblocraft.luau.env.Script;
import com.roblocraft.luau.env.ScriptLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public final class EnvCli {
    private EnvCli() {}

    static final class FakeHost implements RbxEnv.Host {
        int parts;
        final java.util.HashMap<Long, String> terrain = new java.util.HashMap<>();

        static long key(int x, int y, int z) {
            return ((x & 0x3FFFFFFL) << 38) | ((z & 0x3FFFFFFL) << 12) | (y & 0xFFFL);
        }

        @Override
        public String terrainMaterial(int x, int y, int z) {
            return terrain.getOrDefault(key(x, y, z), "Air");
        }

        @Override
        public boolean terrainEdit(int x, int y, int z, String material) {
            if (material.equals("Air")) terrain.remove(key(x, y, z));
            else terrain.put(key(x, y, z), material);
            return true;
        }

        @Override
        public void collectRoots(Collection<Object> out) {}

        @Override
        public void shutdown(RbxEnv env) {}

        @Override
        public void partAdded(BasePart part) {
            parts++;
        }

        @Override
        public void partRemoved(BasePart part) {
            parts--;
        }

        @Override
        public void partChanged(BasePart part, String property) {}
    }

    static final class FakePlayer implements Players.PlayerHost {
        final String name;
        double x, y, z;
        double vx, vy, vz;
        double health = 100, max = 100;
        boolean alive = true;
        Runnable onRespawn;

        FakePlayer(String name) {
            this.name = name;
        }

        public String name() {
            return name;
        }

        public String displayName() {
            return name;
        }

        public long userId() {
            return 1;
        }

        public boolean alive() {
            return alive;
        }

        public double[] feetStuds() {
            return new double[] {x, y, z};
        }

        public double yaw() {
            return 0;
        }

        public double[] velocityStuds() {
            return new double[] {vx, vy, vz};
        }

        public double health() {
            return health;
        }

        public double maxHealth() {
            return max;
        }

        public void setHealth(double v) {
            health = v;
            if (v <= 0) alive = false;
        }

        public void setMaxHealth(double v) {
            max = v;
        }

        public void takeDamage(double amount) {
            setHealth(health - amount);
        }

        public void kick(String message) {
            System.out.println("[kick] " + message);
        }

        public void teleportStuds(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public void respawn() {
            health = max;
            alive = true;
            if (onRespawn != null) onRespawn.run();
        }

        public void setWalkSpeed(double value) {
            System.out.println("[host] WalkSpeed " + value);
        }

        public void setJumpPower(double value) {
            System.out.println("[host] JumpPower " + value);
        }

        public void moveTo(double x, double y, double z) {
            System.out.println("[host] MoveTo " + x + " " + y + " " + z);
        }

        public void jump() {}

        public void sit(boolean value) {}

        public void moveFinished() {}

        public void characterSpawned() {}
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0) throw new IllegalArgumentException("EnvCli <dir> [--client|--client-only] [frames] [chat] [move] [--input <file>] [--inset <px>]");
        if (args[0].equals("--api")) {
            RbxEnv env = new RbxEnv(new FakeHost());
            java.util.TreeMap<String, com.roblocraft.luau.env.ClassDesc> sorted = new java.util.TreeMap<>(env.classes);
            for (var c : sorted.values()) {
                StringBuilder props = new StringBuilder(), methods = new StringBuilder(), events = new StringBuilder();
                for (var e : c.ownMembers().entrySet()) {
                    Object m = e.getValue();
                    StringBuilder t = m instanceof com.roblocraft.luau.env.ClassDesc.Property ? props : m instanceof com.roblocraft.luau.env.ClassDesc.Method ? methods : events;
                    if (t.length() > 0) t.append(", ");
                    t.append(e.getKey());
                }
                System.out.println("| " + c.name + " | " + (c.superclass == null ? "" : c.superclass.name) + " | " + (c.creatable ? "yes" : "no") + " | " + props + " | " + methods + " | " + events + " |");
            }
            return;
        }
        Path root = Path.of(args[0]);
        boolean clientOnly = args.length > 1 && args[1].equals("--client-only");
        boolean clientMode = clientOnly || args.length > 1 && args[1].equals("--client");
        Path inputFile = null;
        int inset = 0;
        ArrayList<String> positional = new ArrayList<>();
        for (int i = 2; clientMode && i < args.length; i++) {
            switch (args[i]) {
                case "--input", "--inset" -> {
                    String option = args[i];
                    if (++i == args.length) throw new IllegalArgumentException("Missing value for " + option);
                    if (option.equals("--input")) inputFile = Path.of(args[i]);
                    else inset = Integer.parseInt(args[i]);
                }
                default -> {
                    if (args[i].startsWith("--")) throw new IllegalArgumentException("Unknown option: " + args[i]);
                    positional.add(args[i]);
                }
            }
        }
        if (positional.size() > 3) throw new IllegalArgumentException("Too many positional arguments");
        if (inset < 0) throw new IllegalArgumentException("Inset must be nonnegative");
        int frames;
        String chat, move;
        if (clientMode) {
            frames = positional.isEmpty() ? 100 : Integer.parseInt(positional.get(0));
            chat = positional.size() > 1 && !positional.get(1).isEmpty() ? positional.get(1) : null;
            move = positional.size() > 2 ? positional.get(2) : null;
        } else {
            frames = args.length > 2 ? Integer.parseInt(args[2]) : args.length > 1 ? Integer.parseInt(args[1]) : 100;
            chat = args.length > 3 && !args[3].isEmpty() ? args[3] : null;
            move = args.length > 4 ? args[4] : null;
        }
        ScriptedInput input = inputFile == null ? null : ScriptedInput.read(inputFile);
        FakeHost host = new FakeHost();
        RbxEnv env = new RbxEnv(host);
        env.assetGameDirectory = root.resolveSibling("asset-cache");
        if (java.nio.file.Files.exists(root.resolve("place.rbxl")) || java.nio.file.Files.exists(root.resolve("place.rbxlx"))) {
            env.placeWorld = true;
            env.characterScripts = true;
            env.terrainStore = root.resolveSibling("terrain-import.dat");
        }
        com.roblocraft.roblox.BuiltinContent.cacheRoot(root.resolveSibling("asset-cache"));
        com.roblocraft.roblox.BuiltinContent.warm();
        env.setDataDirectory(root.resolveSibling("datastores"));
        env.output.addSink((kind, text, source) -> System.out.println("[" + kind + (source == null ? "" : " " + source.fullName()) + "] " + text));
        FakePlayer fp = new FakePlayer("Builderman");
        Player p = null;
        RbxEnv clientEnv = clientMode && !clientOnly ? new RbxEnv(new FakeHost()) : env;
        if (clientEnv != env) {
            clientEnv.assetGameDirectory = env.assetGameDirectory;
            clientEnv.output.addSink((kind, text, source) -> System.out.println("[" + kind + (source == null ? "" : " " + source.fullName()) + "] " + text));
        }
        HeadlessClient client = clientMode ? new HeadlessClient(clientEnv, inset) : null;
        long loadStart = System.nanoTime();
        List<Script> scripts = ScriptLoader.load(env, root);
        long loadMs = (System.nanoTime() - loadStart) / 1_000_000;
        HeadlessReplica replica = null;
        if (client != null && clientOnly) p = client.spawn(fp);
        if (!clientOnly) ScriptLoader.runAll(env, scripts);
        if (client != null && !clientOnly) {
            p = env.players().addPlayer(fp);
            env.players().grantPlayerScripts(p);
            env.players().spawnCharacter(p);
            Player player = p;
            fp.onRespawn = () -> {
                env.players().removeCharacter(player);
                fp.health = fp.max; fp.alive = true;
                env.players().spawnCharacter(player);
            };
            replica = new HeadlessReplica(env, clientEnv, p);
        }
        if (replica != null) replica.snapshot();
        if (client != null) client.start();
        if (p == null) {
            p = env.players().addPlayer(fp);
            env.players().spawnCharacter(p);
        }
        for (int i = 0; i < frames; i++) {
            if (chat != null && i == frames / 2) {
                var s = p.eventIfExists("Chatted");
                if (s != null) s.fire(chat);
            }
            if (move != null) {
                String[] m = move.split("@");
                if (i == Integer.parseInt(m[1])) {
                    String[] c = m[0].split(",");
                    fp.teleportStuds(Double.parseDouble(c[0]), Double.parseDouble(c[1]), Double.parseDouble(c[2]));
                }
            }
            if (input != null) input.frame(clientEnv, i);
            env.tick();
            if (replica != null) { replica.flush(false); clientEnv.tick(); }
            if (client != null) client.frame();
            if (env.assetLoadsPending() || clientEnv.assetLoadsPending()) Thread.sleep(50);
        }
        for (int i = 0; i < 40 && (env.assetLoadsPending() || clientEnv.assetLoadsPending()); i++) {
            Thread.sleep(50);
            env.tick();
            if (replica != null) { replica.flush(false); clientEnv.tick(); }
        }
        long importStart = System.nanoTime();
        for (int i = 0; i < 60000 && env.terrainBusy; i++) {
            env.tick();
            if (replica != null) { replica.flush(false); clientEnv.tick(); }
        }
        long importMs = (System.nanoTime() - importStart) / 1_000_000;
        System.out.println("[done] frames=" + frames + " parts in world=" + host.parts + " terrain cells=" + host.terrain.size() + " loadMs=" + loadMs + " terrainMs=" + importMs + " health=" + fp.health);
        env.close();
        if (clientEnv != env) clientEnv.close();
    }
}
