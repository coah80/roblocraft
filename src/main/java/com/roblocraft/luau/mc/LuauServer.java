package com.roblocraft.luau.mc;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.roblocraft.PlaceWorlds;
import com.roblocraft.Roblocraft;
import com.roblocraft.RobloxServer;
import com.roblocraft.luau.env.Output;
import com.roblocraft.luau.env.Player;
import com.roblocraft.luau.env.RbxEnv;
import com.roblocraft.luau.env.Script;
import com.roblocraft.luau.env.ScriptLoader;
import com.roblocraft.luau.env.TextChatServices;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

public final class LuauServer {
    public static com.roblocraft.roblox.UsernamePayload characterAvatar(ServerPlayer player){
        Player owner=env==null||!env.placeWorld?null:players.get(player.getUUID());
        com.roblocraft.luau.env.Instance character=owner==null?null:owner.character();
        if(character==null||!(character.getAttribute("_HumanoidRig") instanceof String rig))return null;
        var state=(com.roblocraft.roblox.UsernameState)player;
        Object height=character.getAttribute("_CharacterHeight");
        return new com.roblocraft.roblox.UsernamePayload(player.getUUID(),state.robloxUsername(),state.robloxUserId(),rig.equals("R15")?1:0,height instanceof Number n?n.floatValue():0,state.robloxOutfit());
    }
    public static void identityChanged(ServerPlayer player){
        Player owner=env==null||!env.placeWorld?null:players.get(player.getUUID());
        if(owner!=null)env.post(()->com.roblocraft.luau.env.PlaceCharacters.identityChanged(owner));
    }
    private LuauServer() {}

    static RbxEnv env;
    static McHost host;
    static MinecraftServer server;
    static boolean scriptsActive;
    static final Map<UUID,Long> diedAt=new HashMap<>();
    public static boolean preventDeath(net.minecraft.world.entity.LivingEntity entity,float damage){if(!(entity instanceof ServerPlayer sp)||!lifecycleActive())return false;var host=hosts.get(sp.getUUID());if(host!=null&&host.waiting)return true;var p=players.get(sp.getUUID());if(p!=null&&p.humanoid()!=null&&!p.humanoid().stateEnabled("Dead")&&damage>=sp.getHealth()){host.setHealth(0);return true;}return false;}
    public static boolean platformStand(ServerPlayer player){var p=players.get(player.getUUID());return p!=null&&p.humanoid()!=null&&p.humanoid().platformStand();}
    public static boolean lifecycleActive(){return env!=null&&scriptsActive;}
    public static boolean placeHealth(ServerPlayer player){
        return env!=null&&env.characterScripts&&players.containsKey(player.getUUID());
    }
    public static boolean scriptedSounds(ServerPlayer sp){Player p=players.get(sp.getUUID());com.roblocraft.luau.env.Instance scripts=p==null?null:p.findFirstChild("PlayerScripts",false);return env!=null&&env.characterScripts&&scripts!=null&&scripts.findFirstChild("RbxCharacterSounds",false)!=null;}
    public static boolean breakJoints(ServerPlayer sp){Player p=players.get(sp.getUUID());return p==null||p.humanoid()==null||p.humanoid().breakJointsOnDeath();}
    public static boolean canAutoRespawn(ServerPlayer sp){
        if(!lifecycleActive())return true;
        if(!env.players().characterAutoLoads())return false;
        McPlayerHost h=hosts.get(sp.getUUID());Long died=diedAt.get(sp.getUUID());
        return h==null||!h.inOverworld()||died!=null&&server.getTickCount()-died>=env.players().respawnTime()*20;
    }
    static final Map<UUID, Player> players = new HashMap<>();
    public static boolean seated(net.minecraft.world.entity.Entity entity) {
        McPlayerHost host = hosts.get(entity.getUUID());
        return host != null && host.sit;
    }
    static final Map<UUID, McPlayerHost> hosts = new HashMap<>();
    static final IdentityHashMap<Script, UUID> consoleOwners = new IdentityHashMap<>();
    static final HashMap<UUID, Script> consoleScripts = new HashMap<>();
    static final Set<UUID> printListeners = new HashSet<>();
    static final int STATS_WINDOW = 100;
    static final long[] tickNanos = new long[STATS_WINDOW];
    static final long[] serverNanos = new long[STATS_WINDOW];
    static long serverTickStart;
    static int tickIndex;
    static int tickSamples;
    static boolean scriptsStarted;
    static boolean playersHeld;
    static TeamsPayload lastTeams;
    static java.util.concurrent.CompletableFuture<Void> closing;

    public static RbxEnv env() {
        return env;
    }

    public static boolean groupAllows(net.minecraft.world.entity.Entity mover, com.roblocraft.parts.PhysicsPartEntity part) {
        if (env == null || !(mover instanceof ServerPlayer sp)) return true;
        Player p = players.get(sp.getUUID());
        if (p == null) return true;
        int self = com.roblocraft.luau.env.CollisionGroups.characterGroup(env, p.character);
        return com.roblocraft.physics.PhysicsWorld.groups(env.collisionGroups.published, self, part.collisionGroup);
    }

    public static String decode(String latin1) {
        return new String(latin1.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
    }

    public static String encode(String text) {
        return new String(text.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
    }

    public static Path scriptRoot(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("roblocraft").resolve("scripts").toAbsolutePath().normalize();
    }

    public static void initialize() {
        ToolBridge.initialize();
        LuauWorldConfig.load();
        PayloadTypeRegistry.playS2C().register(LuauControlPayload.TYPE,LuauControlPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(LuauMoverPayload.TYPE,LuauMoverPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(LuauPushPayload.TYPE,LuauPushPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(LuauConstraintPayload.TYPE,LuauConstraintPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SeatInputPayload.TYPE,SeatInputPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(SeatInputPayload.TYPE,(p,c)->{Player player=players.get(c.player().getUUID());if(player!=null)com.roblocraft.luau.env.Seats.input(player.humanoid(),p.throttle(),p.steer(),p.action());});
        PayloadTypeRegistry.playS2C().register(LuauHumanoidPayload.TYPE, LuauHumanoidPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(LeaderstatsPayload.TYPE, LeaderstatsPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(TeamsPayload.TYPE, TeamsPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(FxStatePayload.TYPE, FxStatePayload.CODEC);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents.CHUNK_LOAD.register((level,chunk)->FxLights.get(level).cleanChunk(level,chunk));
        PayloadTypeRegistry.playS2C().register(LuauNetPayload.TYPE, LuauNetPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(LuauPushAckPayload.TYPE, LuauPushAckPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(LuauPushAckPayload.TYPE, (payload, context) -> {
            Player player = players.get(context.player().getUUID());
            if (player != null && player.host instanceof McPlayerHost host) host.ackPush(payload.seq());
        });
        PayloadTypeRegistry.playC2S().register(LuauNetPayload.TYPE, LuauNetPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(LuauNetPayload.TYPE, (payload, context) -> ReplicaBus.ingress(context.player(), payload));
        PayloadTypeRegistry.playS2C().register(LuauConsolePayload.TYPE, LuauConsolePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(PlaceImportPayload.TYPE, PlaceImportPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(TerrainPayload.TYPE, TerrainPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(LuauConsoleRequestPayload.TYPE, LuauConsoleRequestPayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(LuauConsoleRequestPayload.TYPE, (payload, context) -> LuauConsole.request(context.player(), payload));
        ServerLifecycleEvents.SERVER_STARTED.register(s -> {
            server = s;
            LuauImports.start(s);
            start();
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
            LuauImports.stop();
            if (env != null) {
                try {
                    env.runCloseCallbacks();
                } catch (RuntimeException e) {
                    Roblocraft.LOGGER.error("Error in BindToClose callbacks", e);
                }
            }
            stop();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> { if (server == s) server = null; });
        ServerTickEvents.START_SERVER_TICK.register(s -> serverTickStart = System.nanoTime());
        ServerTickEvents.END_SERVER_TICK.register(s -> tick());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> { if (host != null && host.level == level && entity instanceof com.roblocraft.parts.PhysicsPartEntity part && part.scriptOwned) host.left(part); });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> s.execute(() -> join(handler.player)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, s) -> s.execute(() -> leave(handler.player)));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> respawned(newPlayer));
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> chatted(sender, message.signedContent()));
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(Commands.literal("lua")
            .requires(LuauServer::allowed)
            .then(Commands.literal("reload").executes(c -> {
                reload();
                c.getSource().sendSuccess(() -> Component.literal("Reloading Luau scripts from " + scriptRoot(c.getSource().getServer())), true);
                return 1;
            }))
            .then(Commands.literal("stats").executes(c -> {
                c.getSource().sendSuccess(() -> Component.literal(stats()), false);
                return 1;
            }))
            .then(Commands.literal("load").then(Commands.argument("file", StringArgumentType.greedyString()).executes(c -> {
                loadFile(c.getSource(), StringArgumentType.getString(c, "file"));
                return 1;
            })))
            .then(Commands.literal("output").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                boolean on = printListeners.add(p.getUUID());
                if (!on) printListeners.remove(p.getUUID());
                c.getSource().sendSuccess(() -> Component.literal("Script output in chat: " + (on ? "on" : "off")), false);
                return 1;
            }))
            .then(Commands.argument("code", StringArgumentType.greedyString()).executes(c -> {
                console(c.getSource(), StringArgumentType.getString(c, "code"));
                return 1;
            }))));
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(Commands.literal("luau")
            .requires(LuauServer::allowed)
            .then(Commands.literal("reload").executes(c -> {
                reload();
                c.getSource().sendSuccess(() -> Component.literal("Reloading Luau scripts from " + scriptRoot(c.getSource().getServer())), true);
                return 1;
            }))
            .then(Commands.literal("imports").executes(c -> {
                LuauImports.list(c.getSource());
                return 1;
            }))
            .then(Commands.literal("unpack").then(Commands.argument("file", StringArgumentType.greedyString()).executes(c -> {
                LuauImports.unpackCmd(c.getSource(), StringArgumentType.getString(c, "file"));
                return 1;
            })))));
    }

    static boolean allowed(CommandSourceStack src) {
        if (src.hasPermission(2)) return true;
        ServerPlayer p = src.getPlayer();
        return p != null && src.getServer().isSingleplayerOwner(p.getGameProfile());
    }

    static boolean allowed(ServerPlayer p) {
        return p.hasPermissions(2) || server != null && server.isSingleplayerOwner(p.getGameProfile());
    }

    static void start() {
        if (server == null) return;
        Path worldDir = server.getWorldPath(LevelResource.ROOT);
        host = new McHost(server.overworld());
        env = new RbxEnv(host);
        env.assetRequireEnabled = LuauWorldConfig.assetRequire;
        env.assetGameDirectory = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir();
        env.assetConfigDirectory = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
        host.env = env;
        if (PlaceWorlds.isPlace(worldDir)) {
            env.placeWorld = true;
            env.characterScripts = true;
            if (server.isDedicatedServer() && server.getDefaultGameType() == net.minecraft.world.level.GameType.SURVIVAL) server.setDefaultGameType(net.minecraft.world.level.GameType.ADVENTURE);
            env.terrainStore = worldDir.resolve("roblocraft").resolve("terrain-import.dat");
            host.anchoredCap = PlaceWorlds.anchoredPartCap(worldDir);
            com.roblocraft.parts.PhysicsParts.manager(server.overworld()).scriptAnchoredCap = host.anchoredCap;
        }
        com.roblocraft.roblox.BuiltinContent.cacheRoot(server.getServerDirectory());
        com.roblocraft.roblox.BuiltinContent.warm();
        com.roblocraft.roblox.ServerCoreScripts.cacheRoot(server.getServerDirectory());
        if (env.characterScripts) {
            com.roblocraft.roblox.CharacterSoundScripts.cacheRoot(server.getServerDirectory());
            com.roblocraft.roblox.CharacterSoundScripts.warm();
        }
        host.lightingTime(14);
        env.syncModelLoad = false;
        env.setDataDirectory(server.getWorldPath(LevelResource.ROOT).resolve("roblocraft-luau").resolve("datastores"));
        env.importScan = () -> LuauImports.bootScan(env);
        com.roblocraft.luau.env.LegacyChat.sink = new com.roblocraft.luau.env.LegacyChat.Sink() {
            public void message(String speaker, String text, String channel) { legacyMessage(speaker, text); }
            public boolean command(String speaker, String command) { return legacyCommand(speaker, command); }
        };
        ReplicaBus.attach(env);
        env.addFrameHook(LuauServer::frame);
        env.output.addSink(LuauServer::output);
        scriptsStarted = false;
        playersHeld = false;
        lastTeams = null;
        lastPlaceProgress = -2;
        try {
            ScriptLoader.load(env, scriptRoot(server));
        } catch (Exception e) {
            Roblocraft.LOGGER.error("Failed to load Luau scripts", e);
            env.output.error("Failed to load scripts: " + e, null);
        }
        if (env.modelsReady(25_000_000L)) beginScripts();
        else playersHeld = true;
        if (scriptsStarted) for (ServerPlayer p : server.getPlayerList().getPlayers()) join(p);
    }

    static void beginScripts() {
        scriptsStarted = true;
        env.joints.step();
        for(var entity:host.entities.values())if(entity.body!=null)entity.body.importPending=false;
        updateSpawnPoint();
        try {
            var scripts = ScriptLoader.collect(env);
            scriptsActive=!scripts.isEmpty();
            ScriptLoader.runAll(env, scripts);
        } catch (RuntimeException e) {
            Roblocraft.LOGGER.error("Failed to start Luau scripts", e);
        }
    }

    static void updateSpawnPoint() {
        if (server == null || env == null) return;
        if (!PlaceWorlds.isPlace(server.getWorldPath(LevelResource.ROOT))) return;
        double[] spawn = env.players().defaultSpawn();
        server.overworld().setDefaultSpawnPos(BlockPos.containing(spawn[0] * McHost.STUD, spawn[1] * McHost.STUD, spawn[2] * McHost.STUD), 0f);
    }

    record FileModel(Path root, Path file, boolean xml, java.util.List<com.roblocraft.roblox.RbxModel.Node> nodes) {}

    static void loadFile(CommandSourceStack src, String raw) {
        RbxEnv target = env;
        if (target == null) {
            src.sendFailure(Component.literal("Luau runtime is not running"));
            return;
        }
        Path root = scriptRoot(src.getServer());
        Path requested = root.resolve(raw).normalize();
        String lower = requested.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        if (!requested.startsWith(root) || !(lower.endsWith(".rbxm") || lower.endsWith(".rbxmx") || lower.endsWith(".rbxl") || lower.endsWith(".rbxlx"))) {
            src.sendFailure(Component.literal("That file has to stay inside the scripts folder"));
            return;
        }
        if (target.pendingModelReads >= 4) {
            src.sendFailure(Component.literal("Model load queue is full"));
            return;
        }
        target.pendingModelReads++;
        java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                Path realRoot = root.toRealPath();
                Path file = requested.toRealPath();
                if (!file.startsWith(realRoot) || !Files.isRegularFile(file) || Files.size(file) > 8L * 1024 * 1024) return null;
                byte[] data = Files.readAllBytes(file);
                return new FileModel(realRoot, file, com.roblocraft.luau.env.ModelFiles.xmlFile(data), com.roblocraft.roblox.RbxModel.parse(data));
            } catch (Exception e) {
                return null;
            }
        }).whenComplete((loaded, err) -> target.post(() -> {
            target.pendingModelReads--;
            if (err != null || loaded == null) {
                src.sendFailure(Component.literal("Could not load model"));
                return;
            }
            com.roblocraft.luau.env.ModelFiles.Job job = new com.roblocraft.luau.env.ModelFiles.Job(false, loaded.xml, target.workspace(), loaded.nodes);
            job.done = () -> src.sendSuccess(() -> Component.literal("Loaded " + loaded.root.relativize(loaded.file)), false);
            job.failure = reason -> src.sendFailure(Component.literal("Could not load model: " + reason));
            if (!com.roblocraft.luau.env.ModelFiles.queue(target, job)) src.sendFailure(Component.literal("Model load queue is full"));
        }));
    }

    static void stop() {
        if (closing != null) {
            closing.join();
            closing = null;
        }
        com.roblocraft.luau.env.LegacyChat.sink = null;
        if (env == null) return;
        try {
            env.close();
        } catch (RuntimeException e) {
            Roblocraft.LOGGER.error("Error while stopping Luau scripts", e);
        }
        env = null;
        host = null;
        scriptsStarted = false;
        playersHeld = false;
        lastTeams = null;
        for(var h:hosts.values()){h.waiting(false);h.forceField(false,true);WorldGravity.player(h.player,196.2);}
        diedAt.clear();scriptsActive=false;
        players.clear();
        hosts.clear();
        consoleOwners.clear();
        consoleScripts.clear();
        ReplicaBus.clear();
        ScriptTracks.clear();
        ToolBridge.clear();
        LuauConsole.reset();
        NpcDamage.clear();
    }

    public static void reload() {
        ToolBridge.clear();
        ReplicaBus.resetAll();
        ScriptTracks.clear();
        RbxEnv old = env;
        MinecraftServer target = server;
        if (old == null || target == null) {
            if (target != null && closing == null) start();
            return;
        }
        for(var h:hosts.values())h.forceField(false,true);
        scriptsActive=false;diedAt.clear();
        for(var h:hosts.values()){h.waiting(false);WorldGravity.player(h.player,196.2);}
        var closed = old.closeAsync();
        closing = closed;
        env = null;
        host = null;
        scriptsStarted = false;
        playersHeld = false;
        lastTeams = null;
        players.clear();
        hosts.clear();
        consoleOwners.clear();
        consoleScripts.clear();
        closed.whenComplete((result, error) -> target.execute(() -> {
            old.reportCloseErrors();
            if (closing == closed) closing = null;
            if (server != target || !target.isRunning() || env != null) return;
            start();
        }));
    }

    static String stats() {
        if (env == null) return "Luau runtime is not running";
        long sum = 0, max = 0, serverSum = 0, serverMax = 0;
        for (int i = 0; i < tickSamples; i++) {
            sum += tickNanos[i];
            max = Math.max(max, tickNanos[i]);
            serverSum += serverNanos[i];
            serverMax = Math.max(serverMax, serverNanos[i]);
        }
        double n = Math.max(1, tickSamples) * 1e6;
        return String.format("Luau: %.2f ms/tick average, %.2f ms worst; whole server tick: %.2f ms average, %.2f ms worst (over the last %d ticks); %d script parts in the world, %d live threads",
            sum / n, max / 1e6, serverSum / n, serverMax / 1e6, tickSamples, host.entities.size(), env.threadCount());
    }

    static void tick() {
        LuauImports.tick(server);
        if (env == null) return;
        if (!scriptsStarted && env.modelsReady(25_000_000L)) {
            beginScripts();
            if (playersHeld) {
                playersHeld = false;
                for (ServerPlayer p : server.getPlayerList().getPlayers()) join(p);
            }
        }
        long started = System.nanoTime();
        ToolBridge.sync();
        for (McPlayerHost h : new ArrayList<>(hosts.values())) {
            h.sample();
            Player p=players.get(h.player.getUUID());if(p==null)continue;
            if(!h.inOverworld()){if(p.character()!=null)env.players().removeCharacter(p);continue;}
            if(!h.overworld){h.overworld=true;if(h.player.isAlive()&&env.players().characterAutoLoads())env.players().spawnCharacter(p,false);}
            if(RobloxServer.enabled(h.player)&&h.player.getY()<env.fallenPartsDestroyHeight()*McHost.STUD)h.setHealth(0);
            if(lifecycleActive()&&!h.player.isAlive()){
                long time=diedAt.computeIfAbsent(h.player.getUUID(),id->(long)server.getTickCount());
                if(env.players().characterAutoLoads()&&server.getTickCount()-time>=env.players().respawnTime()*20){h.respawn();diedAt.remove(h.player.getUUID());}
                else if(!env.players().characterAutoLoads()){if(p.character()!=null)env.players().removeCharacter(p);h.waiting(true);}
            }
        }
        ReplicaBus.drainChat();
        try {
            env.tick();
            ScriptTracks.step();
            host.stepNpcs();
            host.fx.step();
        } catch (RuntimeException e) {
            Roblocraft.LOGGER.error("Luau tick failed", e);
        } catch (OutOfMemoryError | StackOverflowError e) {
            Roblocraft.LOGGER.error("Luau stopped: " + e.getClass().getSimpleName());
            stop();
            return;
        }
        long finished = System.nanoTime();
        tickNanos[tickIndex] = finished - started;
        serverNanos[tickIndex] = serverTickStart == 0 ? finished - started : finished - serverTickStart;
        tickIndex = (tickIndex + 1) % STATS_WINDOW;
        if (tickSamples < STATS_WINDOW) tickSamples++;
        long replicationStart = System.nanoTime();
        ReplicaBus.afterTick();
        long replicationNanos = System.nanoTime() - replicationStart;
        ToolBridge.flush();
        LuauConsole.tick(finished - started, serverTickStart == 0 ? finished - started : finished - serverTickStart, replicationNanos);
        if (server.getTickCount() % 10 == 0) {
            Leaderstats.broadcast(server, env, players);
            broadcastTeams();
        }
        if (server.getTickCount() % 4 == 0) { broadcastConstraints(); broadcastPlaceProgress(); }
    }

    static int lastPlaceProgress = -2;

    static void broadcastPlaceProgress() {
        if (env == null || server == null || !env.placeWorld) return;
        boolean active = env.terrainBusy;
        int percent = active ? Math.max(0, env.terrainImportPercent()) : -1;
        if (!active && lastPlaceProgress < 0) return;
        if (active && percent == lastPlaceProgress) return;
        lastPlaceProgress = active ? percent : -1;
        placeProgress(null, active, percent);
    }

    static void terrainChunks(ServerPlayer only, java.util.List<byte[]> messages) {
        if (server == null) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (only != null && p != only) continue;
            if (!ServerPlayNetworking.canSend(p, TerrainPayload.TYPE)) continue;
            for (byte[] message : messages) ServerPlayNetworking.send(p, new TerrainPayload(message));
        }
    }

    static void placeProgress(ServerPlayer only, boolean active, int percent) {
        String name = server.getWorldData().getLevelName();
        var payload = new PlaceImportPayload(active, percent, name == null ? "" : name);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (only != null && p != only) continue;
            if (ServerPlayNetworking.canSend(p, PlaceImportPayload.TYPE)) ServerPlayNetworking.send(p, payload);
        }
    }

    static void broadcastConstraints() {
        if (env == null || server == null || host == null) return;
        java.util.ArrayList<LuauConstraintPayload.Entry> entries = new java.util.ArrayList<>();
        env.joints.collectRender(entries);
        if (entries.isEmpty() && !sentConstraints) return;
        sentConstraints = !entries.isEmpty();
        var payload = new LuauConstraintPayload(java.util.List.copyOf(entries));
        for (ServerPlayer viewer : server.getPlayerList().getPlayers())
            if (ServerPlayNetworking.canSend(viewer, LuauConstraintPayload.TYPE)) ServerPlayNetworking.send(viewer, payload);
    }

    static boolean sentConstraints;

    static void broadcastTeams() {
        if (env == null || server == null) return;
        java.util.ArrayList<TeamsPayload.Team> teams = new java.util.ArrayList<>();
        var svc = env.service("Teams");
        if (svc != null) for (var c : svc.children()) if (c instanceof com.roblocraft.luau.env.Team t)
            if (teams.size() < 128) teams.add(new TeamsPayload.Team(t.teamId, decode(t.name()), t.teamColor.name, t.teamColor.rgb));
        java.util.ArrayList<TeamsPayload.Member> members = new java.util.ArrayList<>();
        if (!teams.isEmpty()) for (var e : players.entrySet()) {
            if (members.size() >= 1024) break;
            Player p = e.getValue();
            members.add(new TeamsPayload.Member(e.getKey(), p.neutral, p.teamColor.name, p.teamColor.rgb));
        }
        TeamsPayload payload = new TeamsPayload(teams, members);
        if (payload.equals(lastTeams) && server.getTickCount() % 100 != 0) return;
        lastTeams = payload;
        for (ServerPlayer viewer : server.getPlayerList().getPlayers())
            if (ServerPlayNetworking.canSend(viewer, TeamsPayload.TYPE)) ServerPlayNetworking.send(viewer, payload);
    }

    static void frame() {
        host.syncFromWorld();
    }

    static void join(ServerPlayer sp) {
        if (env == null || players.containsKey(sp.getUUID())) return;
        if (env.characterScripts) com.roblocraft.RobloxHealth.apply(sp, true);
        if (env.placeWorld && sp.server.isDedicatedServer() && !sp.hasPermissions(2) && sp.gameMode.getGameModeForPlayer() == net.minecraft.world.level.GameType.SURVIVAL) sp.setGameMode(net.minecraft.world.level.GameType.ADVENTURE);
        McPlayerHost h = hosts.get(sp.getUUID());
        if (h == null) h = new McPlayerHost(sp);
        hosts.put(sp.getUUID(), h);
        if (!scriptsStarted) {
            playersHeld = true;
            h.waiting(true);
            return;
        }
        if (lifecycleActive()) h.waiting(true);
        Player p;
        try {
            p = env.players().addPlayer(h, added -> players.put(sp.getUUID(), added));
        } catch (RuntimeException ex) {
            Roblocraft.LOGGER.error("Luau could not add player {}", sp.getName().getString(), ex);
            env.output.warn("Could not add player " + sp.getName().getString() + ": " + ex.getMessage(), null);
            p = players.get(sp.getUUID());
            if (p == null) return;
        }
        if (p.character() == null && sp.isAlive() && h.inOverworld() && env.players().characterAutoLoads()) env.players().spawnCharacter(p);
        host.fx.join(sp);
        ReplicaBus.joined(sp, p);
        if (lastTeams != null && ServerPlayNetworking.canSend(sp, TeamsPayload.TYPE)) ServerPlayNetworking.send(sp, lastTeams);
        if (env.placeWorld && env.terrainBusy) placeProgress(sp, true, Math.max(0, env.terrainImportPercent()));
        if (env.placeWorld && env.service("Workspace") != null && env.service("Workspace").findFirstChild("Terrain", false) instanceof com.roblocraft.luau.env.Terrain terrain && terrain.grid.any()) terrainChunks(sp, terrain.grid.encodeAll());
    }

    static void leave(ServerPlayer sp) {
        if (env == null) return;
        Player p = players.remove(sp.getUUID());
        hosts.remove(sp.getUUID());
        printListeners.remove(sp.getUUID());
        LuauConsole.leave(sp.getUUID());
        ScriptTracks.forget(sp.getUUID());
        ReplicaBus.left(sp.getUUID(), p);
        if (p != null) env.players().removePlayer(p);
    }

    static void respawned(ServerPlayer sp) {
        if (env == null) return;
        diedAt.remove(sp.getUUID());
        McPlayerHost h = hosts.get(sp.getUUID());
        Player p = players.get(sp.getUUID());
        if (h == null || p == null) return;
        sp.connection.player = sp;
        sp.connection.resetPosition();
        h.player = sp;
        h.sampled = false;
        ScriptTracks.forget(sp.getUUID());
        ReplicaBus.respawned(sp);
        env.players().spawnCharacter(p, sp.getRespawnPosition() == null || !sp.isRespawnForced());
    }

    static void characterRespawned(ServerPlayer sp) {
        respawned(sp);
    }

    static void chatted(ServerPlayer sp, String message) {
        if (env == null) return;
        Player p = players.get(sp.getUUID());
        if (p == null) return;
        var s = p.eventIfExists("Chatted");
        if (s != null) s.fire(encode(message));
        if (message != null && !message.startsWith("/") && com.roblocraft.luau.env.LegacyChat.installed(env) && !RobloxServer.enabled(sp))
            com.roblocraft.luau.env.LegacyChat.say(env, sp.getGameProfile().getName(), message, "All");
    }

    static ServerPlayer legacyPlayer(String name) {
        if (server == null || name == null || name.isEmpty()) return null;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.getGameProfile().getName().equalsIgnoreCase(name)) return p;
        }
        return null;
    }

    static void legacyMessage(String speaker, String text) {
        if (server == null || text == null || text.isBlank()) return;
        ServerPlayer from = legacyPlayer(speaker);
        if (from != null && !RobloxServer.enabled(from)) return;
        String line = (speaker == null || speaker.isEmpty() ? "" : speaker + ": ") + text;
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (!RobloxServer.enabled(p)) p.sendSystemMessage(Component.literal(line));
    }

    static boolean legacyCommand(String speaker, String command) {
        if (server == null || command == null || command.length() < 2 || command.charAt(0) != '/') return false;
        ServerPlayer from = legacyPlayer(speaker);
        if (from == null) return false;
        String line = command.substring(1).strip();
        if (line.isEmpty()) return true;
        CommandSourceStack source = from.createCommandSourceStack();
        server.execute(() -> server.getCommands().performPrefixedCommand(source, line));
        return true;
    }

    public static boolean customBody(java.util.UUID id) {
        Player player = players.get(id);
        return player != null && com.roblocraft.luau.env.Players.customBody(player.character());
    }

    static void console(CommandSourceStack src, String code) {
        if (env == null) {
            src.sendFailure(Component.literal("Luau runtime is not running"));
            return;
        }
        ServerPlayer issuer = src.getPlayer();
        UUID issuerId = issuer == null ? null : issuer.getUUID();
        Script cmd = consoleScripts.get(issuerId);
        if (cmd == null || cmd.destroyed() || cmd.env != env) {
            cmd = env.consoleScript();
            consoleScripts.put(issuerId, cmd);
        }
        scriptsActive=true;
        consoleOwners.put(cmd, issuerId);
        String source = encode(code);
        env.runConsole(cmd, source);
    }

    static final int MAX_OUTPUT_PER_SECOND = 200;
    static long outputWindowStart;
    static int outputInWindow;
    static int outputDropped;

    static boolean admitOutput() {
        long now = System.nanoTime();
        if (now - outputWindowStart > 1_000_000_000L) {
            if (outputDropped > 0) {
                String msg = outputDropped + " output lines dropped, scripts printed more than " + MAX_OUTPUT_PER_SECOND + " lines in a second";
                Roblocraft.LOGGER.warn("[Luau] " + msg);
                LuauConsole.line(com.roblocraft.luau.env.Output.Kind.WARNING, msg);
            }
            outputWindowStart = now;
            outputInWindow = 0;
            outputDropped = 0;
        }
        if (outputInWindow >= MAX_OUTPUT_PER_SECOND) {
            outputDropped++;
            return false;
        }
        outputInWindow++;
        return true;
    }

    static void output(Output.Kind kind, String text, Script source) {
        if (!admitOutput()) return;
        String shown = decode(text);
        String prefix = switch (kind) {
            case ERROR -> "[Luau error] ";
            case WARNING -> "[Luau warning] ";
            default -> "[Luau] ";
        };
        if (kind == Output.Kind.ERROR) Roblocraft.LOGGER.error(prefix + shown);
        else if (kind == Output.Kind.WARNING) Roblocraft.LOGGER.warn(prefix + shown);
        else Roblocraft.LOGGER.info(prefix + shown);
        LuauConsole.line(kind, shown);
        if (server == null) return;
        ChatFormatting color = switch (kind) {
            case ERROR -> ChatFormatting.RED;
            case WARNING -> ChatFormatting.GOLD;
            case INFO -> ChatFormatting.AQUA;
            default -> ChatFormatting.WHITE;
        };
        UUID consoleOwner = source != null && consoleOwners.containsKey(source) ? consoleOwners.get(source) : null;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean op = p.hasPermissions(2) || server.isSingleplayerOwner(p.getGameProfile());
            if (!op) continue;
            boolean show = p.getUUID().equals(consoleOwner) || printListeners.contains(p.getUUID());
            if (!show) continue;
            for (String line : shown.split("\n")) p.sendSystemMessage(Component.literal(line).withStyle(color));
        }
    }
}
