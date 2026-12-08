package com.roblocraft.luau.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.ClientParts;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.ui.CoreGui;
import com.roblocraft.client.ui.UiConfig;
import com.roblocraft.luau.env.BasePart;
import com.roblocraft.luau.env.Camera;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.LiveView;
import com.roblocraft.luau.env.Mouse;
import com.roblocraft.luau.env.Output;
import com.roblocraft.luau.env.Player;
import com.roblocraft.luau.env.RbxEnv;
import com.roblocraft.luau.env.Remote;
import com.roblocraft.luau.env.Remotes;
import com.roblocraft.luau.env.Script;
import com.roblocraft.luau.env.TextChatServices;
import com.roblocraft.luau.env.Wire;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxRay;
import com.roblocraft.luau.env.types.RbxVector2;
import com.roblocraft.luau.mc.LuauNetPayload;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.humanoid.RobloxConstants;
import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.parts.PhysicsParts;
import com.roblocraft.physics.Material;
import com.roblocraft.physics.PhysicsWorld;
import com.roblocraft.client.mob.ClientVoxels;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

public final class ClientHost implements RbxEnv.Host, LiveView, RbxEnv.Net {
    private final com.roblocraft.luau.mc.FxAssets animationAssets = new com.roblocraft.luau.mc.FxAssets(Minecraft.getInstance().gameDirectory.toPath());
    private final java.util.Set<String> loadingSounds=new java.util.HashSet<>();
    private final IdentityHashMap<Player,Motion> motions=new IdentityHashMap<>();
    private static final class Motion {boolean grounded;double vy;}
    @Override public void loadSound(com.roblocraft.luau.env.FxInstance sound){
        String id=sound.text("SoundId"),key=sound.fxId+":"+id;
        if(sound.netId!=0||id.isEmpty()||!loadingSounds.add(key))return;
        try{com.roblocraft.client.LuauSounds.preload(id).whenComplete((length,error)->sound.env.post(()->{
            loadingSounds.remove(key);
            if(sound.env.closed||sound.destroyed()||!sound.text("SoundId").equals(id))return;
            if(error==null)sound.soundLoaded(id,length);
            else{sound.playing=false;sound.env.output.warn(com.roblocraft.roblox.AssetFailures.message("sound",id,error),null);}
        }));}catch(java.util.concurrent.RejectedExecutionException ex){loadingSounds.remove(key);sound.env.output.warn("Sound asset queue is full",null);}
    }

    public static java.util.List<com.google.gson.JsonObject> localSounds(){
        if(env==null)return java.util.List.of();
        var states=new ArrayList<com.google.gson.JsonObject>();
        for(var sound:new ArrayList<>(env.fx.sounds)){
            if(sound.netId!=0||sound.destroyed()||!sound.isA("Sound")||!sound.playing||!sound.loaded)continue;
            var state=new com.google.gson.JsonObject();var props=new com.google.gson.JsonObject();
            state.addProperty("id",Integer.MIN_VALUE+sound.fxId);state.addProperty("kind","Sound");state.addProperty("revision",sound.revision);state.addProperty("playSerial",sound.playSerial);state.addProperty("entity",-1);state.addProperty("positional",sound.part()!=null);
            var position=new com.google.gson.JsonArray();var frame=sound.worldFrame();position.add(frame.x*STUD);position.add(frame.y*STUD);position.add(frame.z*STUD);state.add("position",position);
            var rotation=new com.google.gson.JsonArray();for(float v:frame.quaternion())rotation.add(v);state.add("rotation",rotation);
            props.addProperty("SoundId",sound.text("SoundId"));props.addProperty("Playing",true);props.addProperty("Looped",sound.bool("Looped"));props.addProperty("TimePosition",sound.time);props.addProperty("TimeLength",sound.length);
            for(String name:new String[]{"Volume","PlaybackSpeed","RollOffMinDistance","RollOffMaxDistance"})props.addProperty(name,sound.number(name));
            Object roll=sound.value("RollOffMode");props.addProperty("RollOffMode",roll instanceof com.roblocraft.luau.env.types.RbxEnumItem item?item.value:0);
            if(sound.value("SoundGroup") instanceof com.roblocraft.luau.env.FxInstance group)props.addProperty("GroupVolume",group.number("Volume"));
            com.roblocraft.luau.env.AudioGraph.decorate(sound,props);state.add("props",props);states.add(state);
        }
        return states;
    }

    private void characterMotion(Minecraft mc){
        if(mc.level==null)return;
        motions.keySet().removeIf(p->p.destroyed()||p.character()==null);
        for(Player owner:env.players().players())for(var nativePlayer:mc.level.players()){
            if(!owner.name().equals(nativePlayer.getGameProfile().getName()))continue;
            var h=owner.humanoid();if(h==null)continue;
            h.player=owner;
            Motion motion=motions.computeIfAbsent(owner,p->new Motion());
            var sample=com.roblocraft.client.avatar.AvatarClient.motion(nativePlayer);
            var velocity=nativePlayer.getDeltaMovement().scale(20/STUD);
            if(nativePlayer==mc.player&&com.roblocraft.client.RobloxPlayerState.INSTANCE.controls(mc.player)){
                var value=com.roblocraft.client.RobloxPlayerState.INSTANCE.getController().getVelocity();velocity=new Vec3(value.x(),value.y(),value.z());
            }else{
                float[] value=new float[3];if(com.roblocraft.client.avatar.AvatarClient.velocity(nativePlayer,value))velocity=new Vec3(value[0],value[1],value[2]);
            }
            double speed=velocity.horizontalDistance();
            h.moveDirection=speed>.1?new LuaVector((float)(velocity.x/speed),0,(float)(velocity.z/speed)):new LuaVector(0,0,0);
            String state=sample.state().name();boolean grounded=state.equals("Running")||state.equals("Landed");
            if(grounded&&!motion.grounded)state="Landed";
            if(state.equals("Landed")&&h.rootPart()!=null)h.rootPart().velocity=new LuaVector((float)velocity.x,(float)motion.vy,(float)velocity.z);
            h.npcSetState(state);h.npcRunning(sample.speed());motion.grounded=grounded;motion.vy=velocity.y;
        }
    }
    public static boolean scriptedSounds() {
        if (env == null || !env.placeWorld || env.localPlayer == null) return false;
        if (!characterSounds) {
            Instance scripts = env.localPlayer.findFirstChild("PlayerScripts", false);
            characterSounds = scripts != null && scripts.findFirstChild("RbxCharacterSounds", false) != null;
        }
        return characterSounds;
    }
    public static boolean scriptedCharacter() {
        if (env == null || env.localPlayer == null) return false;
        Instance character = env.localPlayer.character;
        if (character == null) return false;
        Instance animate = character.findFirstChild("Animate", false);
        return animate instanceof Script script && animate.isA("LocalScript") && script.running();
    }

    static final class SentTrack {
        final String shape;
        final double time, speed;
        final long at;
        SentTrack(String shape, double time, double speed, long at) {
            this.shape = shape;
            this.time = time;
            this.speed = speed;
            this.at = at;
        }
    }
    static final java.util.Map<Integer, SentTrack> sentTracks = new java.util.LinkedHashMap<>();
    static int trackFrame;

    static void sendTracks() {
        if (env == null || env.localPlayer == null || !ClientPlayNetworking.canSend(LuauNetPayload.TYPE)) return;
        var local = env.localPlayer;
        boolean resync = ++trackFrame % 5 == 0;
        long now = System.nanoTime();
        java.util.Set<Integer> live = new java.util.HashSet<>();
        com.google.gson.JsonArray tracks = new com.google.gson.JsonArray();
        for (var track : new java.util.ArrayList<>(env.fx.tracks)) {
            if (track.destroyed() || !track.isA("AnimationTrack") || track.animator == null) continue;
            if (!(track.animator.parent() instanceof com.roblocraft.luau.env.Humanoid humanoid) || humanoid.player != local) continue;
            if (!track.playing && !track.stopping) continue;
            if (track.animation == null) continue;
            String content = track.animation.text("AnimationId");
            if (content.length() > 1024 || com.roblocraft.roblox.ContentIds.id(content) <= 0) continue;
            if (live.size() >= com.roblocraft.luau.mc.ScriptTracks.MAX_TRACKS) break;
            int key = track.fxId;
            live.add(key);
            double speed = track.number("Speed"), time = track.time, weight = track.weight;
            boolean looped = track.bool("Looped");
            Object priorityValue = track.value("Priority");
            int priority = priorityValue instanceof com.roblocraft.luau.env.types.RbxEnumItem item ? item.value : 1000;
            String shape = content + "|" + track.playing + "|" + looped + "|" + priority + "|" + (float) speed + "|" + (float) weight;
            SentTrack sent = sentTracks.get(key);
            boolean send = resync || sent == null || !shape.equals(sent.shape);
            if (!send) send = Math.abs(time - (sent.time + (now - sent.at) * 1e-9 * sent.speed)) > .2;
            if (!send) continue;
            sentTracks.put(key, new SentTrack(shape, time, speed, now));
            tracks.add(com.roblocraft.luau.mc.ScriptTracks.track(key, track.animation.name(), content, track.playing, time, weight, speed, looped, priority));
        }
        com.google.gson.JsonArray removed = new com.google.gson.JsonArray();
        for (int key : new java.util.ArrayList<>(sentTracks.keySet())) if (!live.contains(key)) {
            removed.add(key);
            sentTracks.remove(key);
        }
        if (tracks.isEmpty() && removed.isEmpty()) return;
        var body = new com.google.gson.JsonObject();
        if (!tracks.isEmpty()) body.add("t", tracks);
        if (!removed.isEmpty()) body.add("r", removed);
        byte[] bytes = body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (bytes.length > com.roblocraft.luau.mc.ScriptTracks.MAX_BYTES) return;
        ClientPlayNetworking.send(new LuauNetPayload(LuauNetPayload.TRACKS, bytes));
    }

    @Override public void loadAnimation(com.roblocraft.luau.env.FxInstance track) {
        if(track.embeddedClip!=null)return;
        String id=track.animation.text("AnimationId");
        try { animationAssets.animation(id).whenComplete((data,error) -> track.env.post(() -> {
            if(track.env.closed||track.destroyed())return;
            if(error!=null){track.env.output.warn(com.roblocraft.roblox.AssetFailures.message("animation",id,error),null);return;}
            track.poseClip=data.clip();if(!track.timeline(data.clip().length,data.cues()))return;
            if(!track.values.containsKey("Looped"))track.set("Looped",data.clip().loop);
            if(!track.values.containsKey("Priority"))track.set("Priority",com.roblocraft.luau.env.types.RbxEnumItem.byValue("AnimationPriority",data.clip().priority<0?1000:data.clip().priority));
        })); } catch(java.util.concurrent.RejectedExecutionException ex){track.env.output.warn("Animation asset queue is full",null);}
    }
    static final double STUD = 0.36;
    static final int CAP = 4096;
    static RbxEnv env;
    static ClientHost host;
    static boolean warnedParts;
    static boolean focused = true;
    static long lastFrame;
    static Instance cameraCharacter;
    static long outWindow;
    static int outCalls;
    static int outBytes;
    static long outWarn;
    static long outputWindow;
    static int outputCount;
    static int outputDropped;
    static int nextLocal = -200000;
    static final int CONTROL_CAP = 8192;
    static final int CONTROL_BYTES = 64_000_000;
    static final int REMOTE_CAP = 512;
    static final int REMOTE_BYTES = 1_000_000 + 512 * 32;
    static final int DRAIN_BYTES = 262144;
    static final int RESNAP_MAX = 3;
    static final long RESNAP_WAIT = 2_000_000_000L;
    static final ConcurrentLinkedQueue<LuauNetPayload> inbox = new ConcurrentLinkedQueue<>();

    public static boolean controlsEnabled() {
        if (env == null) return true;
        if (!env.input.controlsEnabled) return false;
        Object mode = env.localPlayer == null ? null : TextChatServices.read(env, env.localPlayer, "DevComputerMovementMode");
        var item = com.roblocraft.luau.env.types.RbxEnumItem.from(mode);
        return item == null || !item.name.equals("Scriptable");
    }

    public static void controllerInput(double forward, double left, boolean jump) {
        if (env == null) return;
        double length = Math.max(1, Math.hypot(forward, left));
        env.input.controlMove = controlsEnabled() ? new LuaVector((float)(-left / length), 0, (float)(-forward / length)) : new LuaVector(0, 0, 0);
        env.input.controlJump = controlsEnabled() && jump;
    }

    public static boolean groupAllows(net.minecraft.world.entity.Entity mover, PhysicsPartEntity part) {
        RbxEnv e = env;
        if (e == null || e.localPlayer == null || mover != Minecraft.getInstance().player) return true;
        int self = com.roblocraft.luau.env.CollisionGroups.characterGroup(e, e.localPlayer.character);
        BasePart bp = e.byEntity.get(part.getId());
        if (bp == null && host != null) bp = host.localById.get(part.getId());
        int other = bp == null ? 0 : e.collisionGroups.id(bp.collisionGroup);
        return com.roblocraft.physics.PhysicsWorld.groups(e.collisionGroups.published, self, other);
    }

    public static RbxEnv env() {
        return env;
    }

    @Override public boolean modernPrompts() { return UiConfig.uiStyle == UiConfig.Style.ROBLOX_2026; }

    public static double guiFactor() {
        var window = Minecraft.getInstance().getWindow();
        return window.getWidth() / window.getScreenWidth() / UiConfig.scale();
    }
    static int controlCount;
    static int controlBytes;
    static int remoteCount;
    static int remoteBytes;
    static boolean missed;
    static boolean hole;
    static boolean snapBroken;
    static boolean openSnap;
    static boolean characterSounds;
    static int nextChunk;
    static int resnapTries;
    static long resnapAt;
    static boolean gaveUp;
    static boolean giveWarned;
    static ClientLevel heldLevel;
    static boolean pushing;
    final IdentityHashMap<BasePart, PhysicsPartEntity> locals = new IdentityHashMap<>();
    final java.util.HashMap<Integer, BasePart> localById = new java.util.HashMap<>();
    Mouse.Pick cachedPick;
    long cachedPickFrame = -1;
    double cachedPickX, cachedPickY;
    static long frameSeq;
    final int[] subjectIds = new int[RobloxCamera.POPPER_SKIP_CAP];
    PhysicsWorld world;
    ClientLevel simLevel;

    public static void initialize() {
        com.roblocraft.client.InteractionRender.initialize();
        ToolClient.initialize();
        ClientPlayNetworking.registerGlobalReceiver(LuauNetPayload.TYPE, (payload, context) -> accept(payload));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(ClientHost::sendState));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> stop());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            try {
                tick(mc);
            } catch (RuntimeException e) {
                failure("client tick", e);
            }
        });
        WorldRenderEvents.START.register(context -> {
            try {
                frame(context.tickCounter().getGameTimeDeltaPartialTick(false));
            } catch (RuntimeException e) {
                failure("client render", e);
            }
        });
    }

    private static volatile byte[] ownedVelocities;

    public static boolean seatJumpAllowed() {
        if (env == null || env.localPlayer == null) return true;
        var humanoid = env.localPlayer.humanoid();
        if (humanoid != null && !humanoid.stateEnabled("Jumping")) return false;
        for (var bound : env.input.actions) if (bound.keys.contains("Space")) return false;
        return true;
    }

    @Override public void seatAction(int action) {
        if (ClientPlayNetworking.canSend(com.roblocraft.luau.mc.SeatInputPayload.TYPE)) ClientPlayNetworking.send(new com.roblocraft.luau.mc.SeatInputPayload(0, 0, action));
    }

    private static int pace(int fps, int subframes) {
        if (subframes >= 3) return fps < 46 ? 2 : 3;
        if (subframes == 2) return fps < 26 ? 1 : fps >= 56 ? 3 : 2;
        return fps >= 34 ? 2 : 1;
    }

    static void tick(Minecraft mc) {
        drain();
        focus(mc.isWindowActive());
        ClientLevel level = mc.level;
        if (env != null && heldLevel != null && level != heldLevel) {
            clearInbox();
            shutdown();
            if (ClientPlayNetworking.canSend(LuauNetPayload.TYPE))
                ClientPlayNetworking.send(new LuauNetPayload(LuauNetPayload.STATE, new byte[] {2}));
        }
        heldLevel = level;
        if (env != null && !env.replicaBatch) {
            if (host != null) host.stepParts();
            syncReplicas();
            byte[] velocities = ownedVelocities;
            if (velocities != null) {
                ownedVelocities = null;
                env.ownerWrites.receive(velocities);
            }
            if(host!=null)host.characterMotion(mc);
            place(1);
            ToolClient.tick();
            env.scheduler.subframes = pace(mc.getFps(), env.scheduler.subframes);
            try {
                env.tick();
            } catch (RuntimeException e) {
                Roblocraft.LOGGER.error("Luau client tick failed", e);
            }
            try {
                sendTracks();
            } catch (RuntimeException e) {
                Roblocraft.LOGGER.error("Luau client animation sync failed", e);
            }
            env.ownerWrites.camera();
            byte[] writes = env.ownerWrites.flush();
            if (writes != null && ClientPlayNetworking.canSend(LuauNetPayload.TYPE)) ClientPlayNetworking.send(new LuauNetPayload(LuauNetPayload.REMOTE, writes));
        }
    }

    static void failure(String where, RuntimeException e) {
        Roblocraft.LOGGER.error("Luau " + where + " failed; the frame was skipped", e);
        snapBroken = true;
        hole = true;
        askResnap();
    }

    public static void sendState() {
        if (!ClientPlayNetworking.canSend(LuauNetPayload.TYPE)) return;
        ClientPlayNetworking.send(new LuauNetPayload(LuauNetPayload.STATE, new byte[] {(byte) (UiConfig.runLocalScripts ? 1 : 0)}));
    }

    public static void setEnabled(boolean on) {
        if (UiConfig.runLocalScripts == on) return;
        UiConfig.runLocalScripts = on;
        UiConfig.save();
        if (!on) stop();
        sendState();
    }

    public static boolean input(String key, String type, String state, double x, double y, double z, double dx, double dy, boolean processed) {
        if (env == null) return false;
        return env.input.handle(env, key, type, state, x, y, z, dx, dy, processed);
    }

    public static void focus(boolean on) {
        if (env == null) {
            focused = on;
            return;
        }
        env.input.window(env, on);
        focused = on;
    }

    static void accept(LuauNetPayload payload) {
        if (payload.kind() == LuauNetPayload.VELOCITY) {
            ownedVelocities = payload.body();
            return;
        }
        synchronized (inbox) {
            int kind = payload.kind();
            int size = payload.body().length;
            if (kind == LuauNetPayload.REMOTE || kind == LuauNetPayload.CHAT) {
                if (remoteCount >= REMOTE_CAP || remoteBytes + size > REMOTE_BYTES) return;
                inbox.add(payload);
                remoteCount++;
                remoteBytes += size;
                return;
            }
            if (kind != LuauNetPayload.HELLO && kind != LuauNetPayload.RESET && kind != LuauNetPayload.SNAP && kind != LuauNetPayload.DELTA) return;
            if (kind == LuauNetPayload.HELLO || kind == LuauNetPayload.RESET) {
                inbox.clear();
                controlCount = 0;
                controlBytes = 0;
                remoteCount = 0;
                remoteBytes = 0;
                missed = false;
                inbox.add(payload);
                controlCount = 1;
                controlBytes = size;
                return;
            }
            if (controlCount >= CONTROL_CAP || controlBytes + size > CONTROL_BYTES) {
                missed = true;
                return;
            }
            inbox.add(payload);
            controlCount++;
            controlBytes += size;
        }
    }

    static void drain() {
        int budget;
        synchronized (inbox) {
            budget = Math.max(DRAIN_BYTES, controlBytes / 8);
        }
        int remoteBudget = DRAIN_BYTES;
        int n = 0;
        while (n < 64) {
            LuauNetPayload packet;
            synchronized (inbox) {
                packet = inbox.peek();
                if (packet == null) break;
                int kind = packet.kind();
                int size = packet.body().length;
                if (kind == LuauNetPayload.REMOTE || kind == LuauNetPayload.CHAT) {
                    if (remoteBudget <= 0) break;
                } else if (budget <= 0) break;
                inbox.poll();
                if (kind == LuauNetPayload.REMOTE || kind == LuauNetPayload.CHAT) {
                    remoteCount--;
                    remoteBytes -= size;
                    remoteBudget -= size;
                } else {
                    controlCount--;
                    controlBytes -= size;
                    budget -= size;
                }
            }
            n++;
            take(packet);
        }
        boolean ask;
        synchronized (inbox) {
            ask = missed || hole;
            missed = false;
        }
        if (ask) askResnap();
    }

    static void askResnap() {
        if (gaveUp) return;
        long now = System.nanoTime();
        if (now < resnapAt) return;
        if (resnapTries >= RESNAP_MAX) {
            gaveUp = true;
            if (!giveWarned) {
                giveWarned = true;
                Roblocraft.LOGGER.warn("Replication snapshot dropped; stopped asking");
            }
            return;
        }
        resnapTries++;
        resnapAt = now + RESNAP_WAIT;
        Roblocraft.LOGGER.warn("Replication snapshot dropped; asking for another");
        if (ClientPlayNetworking.canSend(LuauNetPayload.TYPE))
            ClientPlayNetworking.send(new LuauNetPayload(LuauNetPayload.STATE, new byte[] {2}));
    }

    static void take(LuauNetPayload packet) {
        if (packet.kind() == LuauNetPayload.CHAT) {
            if (env != null) TextChatServices.fromNetwork(env, packet.body());
            return;
        }
        if (!UiConfig.runLocalScripts) return;
        if (packet.kind() == LuauNetPayload.RESET) {
            shutdown();
            hole = false;
            return;
        }
        if (packet.kind() == LuauNetPayload.HELLO) {
            shutdown();
            boot();
            hole = false;
            if (env != null && packet.body().length > 0) {
                env.placeWorld = packet.body()[0] != 0;
                env.localName = new String(packet.body(), 1, packet.body().length - 1, java.nio.charset.StandardCharsets.ISO_8859_1);
            }
            return;
        }
        if (env == null || snapBroken) return;
        try {
            if (packet.kind() == LuauNetPayload.SNAP) {
                Wire.In in = new Wire.In(packet.body());
                int chunk = in.i32();
                boolean last = in.u8() != 0;
                if (!openSnap || chunk != nextChunk) {
                    snapBroken = true;
                    hole = true;
                    return;
                }
                com.roblocraft.luau.env.Snap.apply(env, in, last);
                if (last) {
                    openSnap = false;
                    nextChunk = 0;
                    resnapTries = 0;
                    resnapAt = 0;
                    gaveUp = false;
                    giveWarned = false;
                } else nextChunk = chunk + 1;
            } else if (packet.kind() == LuauNetPayload.DELTA) {
                if (openSnap) {
                    snapBroken = true;
                    hole = true;
                    return;
                }
                com.roblocraft.luau.env.Snap.apply(env, packet.body(), false);
            } else if (packet.kind() == LuauNetPayload.REMOTE) {
                Wire.In in = new Wire.In(packet.body());
                int mode = in.u8();
                int remote = in.varint();
                int invoke = in.varint();
                boolean error = in.u8() != 0;
                int left = in.left();
                byte[] args = new byte[left];
                System.arraycopy(packet.body(), packet.body().length - left, args, 0, left);
                if (mode == 4) env.interactions.receive(env.localPlayer, env.byNet.get(remote), invoke, Wire.readArgs(new Wire.In(args), env));
                else Remotes.deliver(env, env.localPlayer, remote, mode, invoke, error, args);
            }
        } catch (RuntimeException e) {
            Roblocraft.LOGGER.warn("Dropped a Luau client packet", e);
            if (packet.kind() == LuauNetPayload.SNAP || packet.kind() == LuauNetPayload.DELTA) {
                snapBroken = true;
                hole = true;
            }
        }
    }

    static void boot() {
        if (!UiConfig.runLocalScripts) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null) return;
        host = new ClientHost();
        env = new RbxEnv(host);
        env.assetGameDirectory = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir();
        env.assetConfigDirectory = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
        env.client = true;
        env.snapshotReady = false;
        openSnap = true;
        nextChunk = 0;
        snapBroken = false;
        characterSounds = false;
        env.view = host;
        env.net = host;
        env.localName = mc.player.getGameProfile().getName();
        sentTracks.clear();
        trackFrame = 0;
        env.output.addSink(ClientHost::output);
        TextChatServices.uplink = bytes -> {
            if (ClientPlayNetworking.canSend(LuauNetPayload.TYPE))
                ClientPlayNetworking.send(new LuauNetPayload(LuauNetPayload.CHAT, bytes));
        };
        TextChatServices.onShow = ClientHost::showChat;
    }

    public static TextChatServices.View chatView() {
        return env == null ? null : TextChatServices.view(env);
    }

    public static String routeChat(String text) {
        if (env == null) return null;
        return TextChatServices.submit(env, com.roblocraft.luau.mc.LuauServer.encode(text), com.roblocraft.client.ui.ChatInput.mode.name(), com.roblocraft.luau.mc.LuauServer.encode(com.roblocraft.client.ui.ChatInput.target));
    }

    @Override
    public void clearChat() {
        com.roblocraft.client.ui.ChatWindow.MESSAGES.clear();
        CoreGui.scroll = 0;
    }

    static void showChat(String name, String text, String kind, long userId, boolean bubble) {
        String prefix = name == null ? "" : com.roblocraft.luau.mc.LuauServer.decode(name);
        name = speaker(prefix);
        text = com.roblocraft.luau.mc.LuauServer.decode(text);
        CoreGui.Kind shown = "team".equals(kind) ? CoreGui.Kind.TEAM : "whisper".equals(kind) ? CoreGui.Kind.WHISPER_FROM : CoreGui.Kind.NORMAL;
        CoreGui.add(name, text, shown, false, prefix);
        if (!bubble) return;
        text = com.roblocraft.client.ui.modern.ChatRichText.plain(text);
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        java.util.UUID id = null;
        if (mc.player != null && env != null && env.localPlayer != null) {
            long local = env.localPlayer.host == null ? env.localPlayer.userId : env.localPlayer.host.userId();
            if (local == userId) id = mc.player.getUUID();
        }
        if (id == null && env != null) {
            for (Player candidate : env.players().players()) if ((candidate.host == null ? candidate.userId : candidate.host.userId()) == userId) {
                for (var player : mc.level.players()) if (player.getGameProfile().getName().equals(candidate.name())) { id = player.getUUID(); break; }
            }
        }
        if (id == null && name != null && !name.isEmpty()) {
            for (var player : mc.level.players()) {
                if (player.getGameProfile().getName().equalsIgnoreCase(name)) {
                    id = player.getUUID();
                    break;
                }
            }
        }
        if (id == null) return;
        if (com.roblocraft.client.ui.UiStyle.modern()) com.roblocraft.client.ui.modern.ModernBubbleChat.add(id, text);
        else com.roblocraft.client.ui.BubbleChat.add(id, text);
    }

    private static String speaker(String prefix) {
        String plain = com.roblocraft.client.ui.modern.ChatRichText.plain(prefix);
        if (plain.startsWith("[Team] ")) plain = plain.substring(7);
        if (plain.startsWith("[From ")) plain = plain.substring(6);
        if (plain.endsWith(":")) plain = plain.substring(0, plain.length() - 1);
        return plain.endsWith("]") ? plain.substring(0, plain.length() - 1) : plain;
    }

    static void clearInbox() {
        synchronized (inbox) {
            inbox.clear();
            controlCount = 0;
            controlBytes = 0;
            remoteCount = 0;
            remoteBytes = 0;
            missed = false;
        }
    }

    public static void stop() {
        ToolClient.clear();
        clearInbox();
        sentTracks.clear();
        trackFrame = 0;
        shutdown();
        hole = false;
        resnapTries = 0;
        resnapAt = 0;
        gaveUp = false;
        giveWarned = false;
    }

    static void shutdown() {
        openSnap = false;
        nextChunk = 0;
        snapBroken = false;
        hole = false;
        if (env != null) {
            try {
                env.close();
            } catch (RuntimeException e) {
                Roblocraft.LOGGER.error("Error while stopping the Luau client", e);
            }
        }
        env = null;
        host = null;
        DescriptionAvatars.clear();
        TextChatServices.uplink = null;
        TextChatServices.onShow = null;
        ClientParts.clear();
        RobloxCamera rb = RobloxCamera.INSTANCE;
        rb.moduleMovement = null;
        rb.moduleFirstPerson = false;
        rb.scriptable = false;
        rb.fixed = false;
        rb.fovSet = false;
        rb.subjectPoint = null;
        rb.cameraOffset = null;
        cameraCharacter = null;
        rb.setPopperSkip(null, 0);
        boolean customCursor = !"Default".equals(rb.cursorMode) || !rb.cursorShown;
        rb.cursorMode = "Default";
        rb.cursorShown = true;
        rb.zoomMin = RobloxConstants.CAMERA_MIN;
        rb.zoomMax = RobloxConstants.CAMERA_MAX;
        rb.scriptFov = RobloxConstants.CAMERA_FOV;
        if (customCursor && rb.active()) rb.applyCursor();
    }

    static void frame(float partial) {
        frameSeq++;
        if (env == null || host == null || env.replicaBatch) return;
        try{com.roblocraft.luau.env.GuiClasses.pollHover(env);}catch(RuntimeException ex){com.roblocraft.Roblocraft.LOGGER.warn("Gui hover poll failed",ex);}
        env.input.beginFrame(env);
        long now = System.nanoTime();
        double dt = lastFrame == 0 ? 0 : Math.min(0.1, (now - lastFrame) / 1e9);
        lastFrame = now;
        Instance character = env.localPlayer == null ? null : env.localPlayer.character;
        if (character != cameraCharacter) {
            cameraCharacter = character;
            if (character != null) RobloxCamera.INSTANCE.behindCharacter();
        }
        place(partial);
        Camera cam = env.currentCamera();
        if (cam != null) host.camera(cam);
        host.paint();
        ToolClient.frame(partial);
        env.pushZoom();
        for (RbxEnv.RenderStep step : new ArrayList<>(env.renderSteps)) {
            var thread = env.scheduler.newThread(step.owner);
            thread.pushvalueRaw(step.fn);
            thread.lua_pushnumber(dt);
            env.scheduler.resume(thread, 1);
        }
        Instance run = env.service("RunService");
        if (run != null) {
            var signal = run.eventIfExists("RenderStepped");
            if (signal != null) signal.fire(dt);
            var preRender = run.eventIfExists("PreRender");
            if (preRender != null) preRender.fire(dt);
        }
    }

    public static float bodyHeight(net.minecraft.world.entity.player.Player player) {
        if (env == null || !env.placeWorld) return -1;
        String name = player.getGameProfile().getName();
        for (Player owner : env.players().players()) if (owner.name().equals(name)) return com.roblocraft.luau.env.Players.customBody(owner.character()) ? com.roblocraft.luau.env.Players.rootHeight(owner) : -1;
        return -1;
    }

    private static final org.joml.Vector3d SYNC_POS = new org.joml.Vector3d();
    private static final Quaternionf SYNC_ROT = new Quaternionf();

    static void syncReplicas() {
        if(env==null)return;
        Instance ownBody=env.localPlayer==null?null:env.localPlayer.character;
        if(!com.roblocraft.luau.env.Players.customBody(ownBody))ownBody=null;
        var position=SYNC_POS;
        var rotation=SYNC_ROT;
        var parts=com.roblocraft.client.ClientEntities.dynamicParts();
        for(int i=0;i<parts.size();i++){
            var entity=parts.get(i);
            if(entity.clientStatic!=null||entity.anchored)continue;
            BasePart part=entity.clientPart;
            if(part==null||part.env!=env||part.replicatedEntity!=entity.getId()||part.destroyed()){part=env.byEntity.get(entity.getId());entity.clientPart=part;}
            if(part==null||part.destroyed()||part.anchored||part.characterOwner!=null||(part.localMask&1)!=0||ownBody!=null&&(part.parent()==ownBody||part.isDescendantOf(ownBody)))continue;
            entity.interpolatedPosition(1,position);
            entity.interpolatedRotation(1,rotation);
            float x=(float)(position.x/STUD),y=(float)(position.y/STUD),z=(float)(position.z/STUD);
            float[] s=part.syncPose;
            if(s!=null&&Math.abs(x-s[0])<1e-5f&&Math.abs(y-s[1])<1e-5f&&Math.abs(z-s[2])<1e-5f
                &&Math.abs(rotation.x-s[3])<1e-5f&&Math.abs(rotation.y-s[4])<1e-5f&&Math.abs(rotation.z-s[5])<1e-5f&&Math.abs(rotation.w-s[6])<1e-5f){
                if(part.velocityHeld>0)part.velocityHeld--;
                else{
                    if(part.velocity.x!=0||part.velocity.y!=0||part.velocity.z!=0)part.velocity=new LuaVector(0,0,0);
                    if(part.angularVelocity.x!=0||part.angularVelocity.y!=0||part.angularVelocity.z!=0)part.angularVelocity=new LuaVector(0,0,0);
                }
                continue;
            }
            part.setCFrameInternal(part.fromBody(RbxCFrame.fromQuaternion(x,y,z,rotation.x,rotation.y,rotation.z,rotation.w)),true);
            motion(part,x,y,z,rotation);
        }
    }

    private static void motion(BasePart part,float x,float y,float z,Quaternionf q){
        float[] s=part.syncPose;
        if(s==null){part.syncPose=new float[]{x,y,z,q.x,q.y,q.z,q.w};return;}
        if(part.velocityHeld>0)part.velocityHeld--;
        else{
            float vx=(x-s[0])*20,vy=(y-s[1])*20,vz=(z-s[2])*20;
            if(vx!=part.velocity.x||vy!=part.velocity.y||vz!=part.velocity.z)part.velocity=new LuaVector(vx,vy,vz);
            float rw=q.w*s[6]+q.x*s[3]+q.y*s[4]+q.z*s[5],rx=q.x*s[6]-q.w*s[3]-q.y*s[5]+q.z*s[4],ry=q.y*s[6]-q.w*s[4]-q.z*s[3]+q.x*s[5],rz=q.z*s[6]-q.w*s[5]-q.x*s[4]+q.y*s[3];
            if(rw<0){rw=-rw;rx=-rx;ry=-ry;rz=-rz;}
            float length=(float)Math.sqrt(rx*rx+ry*ry+rz*rz),rate=length>1e-6f?(float)(2*Math.atan2(length,rw)/length*20):40;
            float ax=rx*rate,ay=ry*rate,az=rz*rate;
            if(ax!=part.angularVelocity.x||ay!=part.angularVelocity.y||az!=part.angularVelocity.z)part.angularVelocity=new LuaVector(ax,ay,az);
        }
        s[0]=x;s[1]=y;s[2]=z;s[3]=q.x;s[4]=q.y;s[5]=q.z;s[6]=q.w;
    }

    private static boolean followCorpse(java.util.UUID owner, float partial) {
        var corpse = new ArrayList<com.roblocraft.luau.env.Players.CorpsePart>();
        var position = new org.joml.Vector3d();
        var rotation = new Quaternionf();
        var parts = com.roblocraft.client.ClientEntities.parts();
        for (int i = 0; i < parts.size(); i++) {
            var entity = parts.get(i);
            if (entity.avatarPart() < 0 || !owner.equals(entity.avatarOwner())) continue;
            entity.interpolatedPosition(partial, position);
            entity.interpolatedRotation(partial, rotation);
            corpse.add(new com.roblocraft.luau.env.Players.CorpsePart(com.roblocraft.luau.env.Players.corpsePartName(entity.avatarPart()), RbxCFrame.fromQuaternion((float)(position.x/STUD),(float)(position.y/STUD),(float)(position.z/STUD),rotation.x,rotation.y,rotation.z,rotation.w)));
        }
        return com.roblocraft.luau.env.Players.followCorpse(env.localPlayer.character, corpse);
    }

    static void place(float partial) {
        if (env == null || env.localPlayer == null || env.localPlayer.character == null) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null) return;
        boolean customBody = com.roblocraft.luau.env.Players.customBody(env.localPlayer.character);
        if (!mc.player.isAlive() && (customBody || followCorpse(mc.player.getUUID(), partial))) return;
        double x = net.minecraft.util.Mth.lerp(partial, mc.player.xo, mc.player.getX()) / STUD;
        double y = net.minecraft.util.Mth.lerp(partial, mc.player.yo, mc.player.getY()) / STUD;
        double z = net.minecraft.util.Mth.lerp(partial, mc.player.zo, mc.player.getZ()) / STUD;
        double yaw = Math.PI - Math.toRadians(com.roblocraft.client.RobloxPlayerState.INSTANCE.active() ? com.roblocraft.client.avatar.AvatarClient.bodyYaw(mc.player, partial) : mc.player.getYRot());
        var delta = mc.player.getDeltaMovement().scale(20/STUD);
        if(com.roblocraft.client.RobloxPlayerState.INSTANCE.controls(mc.player)){
            var velocity=com.roblocraft.client.RobloxPlayerState.INSTANCE.getController().getVelocity();delta=new Vec3(velocity.x(),velocity.y(),velocity.z());
        }
        var definition=com.roblocraft.client.avatar.AvatarClient.definition(mc.player);
        if(!customBody)com.roblocraft.luau.env.PlaceCharacters.syncLayout(env.localPlayer,definition.isR15()?definition.layout():null);
        env.players().placeCharacter(env.localPlayer, x, y, z, yaw, delta.x, delta.y, delta.z);
    }

    public static void runConsole(String code) {
        if (env == null) {
            com.roblocraft.client.ui.DeveloperConsole.localLine(Output.Kind.ERROR, "The client Luau runtime is not running");
            return;
        }
        Script cmd = env.consoleScript();
        env.runConsole(cmd, com.roblocraft.luau.mc.LuauServer.encode(code));
    }

    static void output(Output.Kind kind, String text, Script source) {
        long now = System.nanoTime();
        if (now - outputWindow > 1_000_000_000L) {
            if (outputDropped > 0) {
                Roblocraft.LOGGER.warn("[Client] " + outputDropped + " output lines dropped");
                com.roblocraft.client.ui.DeveloperConsole.localLine(Output.Kind.WARNING, "[Client] " + outputDropped + " output lines dropped");
            }
            outputWindow = now;
            outputCount = 0;
            outputDropped = 0;
        }
        if (outputCount >= 200) {
            outputDropped++;
            return;
        }
        outputCount++;
        String shown = com.roblocraft.luau.mc.LuauServer.decode(text);
        String prefix = source != null ? source.fullName() + " " : "[Client] ";
        String line = prefix + shown;
        if (kind == Output.Kind.ERROR) Roblocraft.LOGGER.error(line);
        else if (kind == Output.Kind.WARNING) Roblocraft.LOGGER.warn(line);
        else Roblocraft.LOGGER.info(line);
        com.roblocraft.client.ui.DeveloperConsole.localLine(kind, source != null && source.console ? shown : line);
        var mc = Minecraft.getInstance();
        if (mc.player == null || source == null || !source.console || !permitted(mc)) return;
        var color = switch (kind) {
            case ERROR -> net.minecraft.ChatFormatting.RED;
            case WARNING -> net.minecraft.ChatFormatting.GOLD;
            default -> net.minecraft.ChatFormatting.WHITE;
        };
        for (String row : shown.split("\n")) mc.player.displayClientMessage(Component.literal(prefix + row).withStyle(color), false);
    }

    static boolean permitted(Minecraft mc) {
        if (mc.player.hasPermissions(2)) return true;
        var server = mc.getSingleplayerServer();
        return server != null && server.isSingleplayerOwner(mc.player.getGameProfile());
    }

    void paint() {
        var it = env.paintedParts.iterator();
        while (it.hasNext()) {
            BasePart part = it.next();
            if (part.destroyed() || part.localMask == 0) {
                it.remove();
                if (part.replicatedEntity != 0) ClientParts.put(part.replicatedEntity, null);
                continue;
            }
            int id = part.replicatedEntity;
            if (id == 0) continue;
            ClientParts.Look look = ClientParts.of(id);
            boolean fresh = look == null;
            if (fresh) look = new ClientParts.Look();
            int painted = look.mask;
            look.mask = part.localMask;
            look.sx = (float) (part.sx * STUD);
            look.sy = (float) (part.sy * STUD);
            look.sz = (float) (part.sz * STUD);
            int rgb = part.color.toRgbInt();
            look.r = (rgb >> 16 & 255) / 255f;
            look.g = (rgb >> 8 & 255) / 255f;
            look.b = (rgb & 255) / 255f;
            look.transparency = part.transparency;
            look.fade = part.localFade;
            look.material = part.material;
            RbxCFrame lookAt = part.bodyFrame();
            look.x = lookAt.x * STUD;
            look.y = lookAt.y * STUD;
            look.z = lookAt.z * STUD;
            float[] q = part.cframe.quaternion();
            look.rotation.set(q[0], q[1], q[2], q[3]);
            if (fresh || painted != look.mask) ClientParts.put(id, look);
        }
    }

    @Override
    public boolean firstPerson() {
        return com.roblocraft.client.camera.RobloxCamera.INSTANCE.active() && com.roblocraft.client.camera.RobloxCamera.INSTANCE.firstPerson();
    }

    @Override
    public RbxVector2 viewport() {
        var window = Minecraft.getInstance().getWindow();
        float s = UiConfig.scale();
        return new RbxVector2(window.getWidth() / s, window.getHeight() / s);
    }

    @Override public com.roblocraft.luau.env.types.RbxRect topbarInset(int inset) { return inset==0?new com.roblocraft.luau.env.types.RbxRect(0,0,viewport().x,0):CoreGui.topbarInset(); }
    @Override public boolean menuOpen() { return CoreGui.menuOpen(Minecraft.getInstance().screen); }
    @Override public double preferredTransparency() { return com.roblocraft.client.ui.UiConfig.backgroundTransparency; }

    public static void beforeCamera() {
        if (host == null || env == null) {
            RobloxCamera.INSTANCE.setPopperSkip(null, 0);
            return;
        }
        Camera cam = env.currentCamera();
        if (cam == null) {
            RobloxCamera.INSTANCE.setPopperSkip(null, 0);
            return;
        }
        host.syncPopperSkip(cam);
    }

    void syncPopperSkip(Camera cam) {
        RobloxCamera rb = RobloxCamera.INSTANCE;
        if (cam == null || cam.subject == null) {
            rb.setPopperSkip(null, 0);
            return;
        }
        int n = cam.fillSubjectEntities(subjectIds);
        rb.setPopperSkip(subjectIds, n);
    }

    boolean ownSubject(Camera cam) {
        Instance subject = cam.subject;
        if (subject == null || env == null || env.localPlayer == null) return false;
        Instance character = env.localPlayer.character;
        if (character == null) return false;
        if (subject == character) return true;
        if (subject instanceof com.roblocraft.luau.env.Humanoid humanoid) return humanoid.parent() == character;
        return subject.isDescendantOf(character);
    }

    @Override
    public void camera(Camera cam) {
        if (pushing) return;
        pushing = true;
        try {
            RobloxCamera rb = RobloxCamera.INSTANCE;
            rb.scriptable = "Scriptable".equals(cam.cameraType);
            rb.fixed = "Fixed".equals(cam.cameraType);
            rb.fovSet = cam.fovSet;
            rb.scriptFov = cam.fov;
            double[] focus = cam.focusPoint();
            rb.subjectPoint = focus == null || ownSubject(cam) ? null : new Vec3(focus[0] * STUD, focus[1] * STUD, focus[2] * STUD);
            rb.cameraOffset = cam.subject instanceof com.roblocraft.luau.env.Humanoid subjectHumanoid && ownSubject(cam) ? subjectHumanoid.cameraOffset() : null;
            syncPopperSkip(cam);
            if (!cam.env.applying && focus != null && !rb.scriptable) {
                RbxCFrame next = new RbxCFrame((float) focus[0], (float) focus[1], (float) focus[2]);
                if (cam.focus.x != next.x || cam.focus.y != next.y || cam.focus.z != next.z) {
                    cam.focus = next;
                    cam.changed("Focus");
                }
            }
            if (rb.scriptable) {
                float lx = -cam.cframe.r02, ly = -cam.cframe.r12, lz = -cam.cframe.r22;
                rb.scriptPitch = (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, -ly))));
                rb.scriptYaw = (float) Math.toDegrees(Math.atan2(-lx, lz));
                rb.scriptPos = new Vec3(cam.cframe.x * STUD, cam.cframe.y * STUD, cam.cframe.z * STUD);
                rb.scriptRotation.setFromNormalized(new org.joml.Matrix3f(cam.cframe.r00, cam.cframe.r10, cam.cframe.r20, cam.cframe.r01, cam.cframe.r11, cam.cframe.r21, cam.cframe.r02, cam.cframe.r12, cam.cframe.r22));
                return;
            }
            if (cam.env.applying) return;
            var mc = Minecraft.getInstance();
            var live = mc.gameRenderer.getMainCamera();
            Vector3f look = live.getLookVector();
            float sx = (float) (live.getPosition().x / STUD);
            float sy = (float) (live.getPosition().y / STUD);
            float sz = (float) (live.getPosition().z / STUD);
            RbxCFrame cf = RbxCFrame.lookAt(new LuaVector(sx, sy, sz), new LuaVector(sx + look.x, sy + look.y, sz + look.z), new LuaVector(0f, 1f, 0f));
            if (!same(cam.cframe, cf)) {
                cam.cframe = cf;
                cam.changed("CFrame");
            }
            if (!cam.fovSet) {
                double fov = ((com.roblocraft.mixin.client.GameRendererAccess) mc.gameRenderer).robloxFov(live, 1, true);
                if (cam.fov != fov) {
                    cam.fov = fov;
                    cam.changed("FieldOfView");
                }
            }
        } finally {
            pushing = false;
        }
    }

    static boolean same(RbxCFrame a, RbxCFrame b) {
        return a.x == b.x && a.y == b.y && a.z == b.z && a.r00 == b.r00 && a.r01 == b.r01 && a.r02 == b.r02
            && a.r10 == b.r10 && a.r11 == b.r11 && a.r12 == b.r12 && a.r20 == b.r20 && a.r21 == b.r21 && a.r22 == b.r22;
    }

    @Override
    public boolean gamepad() {
        for (int i = GLFW.GLFW_JOYSTICK_1; i <= GLFW.GLFW_JOYSTICK_LAST; i++) if (GLFW.glfwJoystickPresent(i)) return true;
        return false;
    }

    @Override public void toolEquipped(com.roblocraft.luau.env.BackpackItem tool,Player player,boolean equipped){ToolClient.equipped(tool,player,equipped);}
    @Override public void toolAction(com.roblocraft.luau.env.BackpackItem tool,int action){ToolClient.send(tool,action);}
    @Override public void toolAnimation(com.roblocraft.luau.env.Tool tool,Player player,String name){ToolClient.animation(tool,player,name,true);}

    @Override
    public String cameraUserMode() {
        return com.roblocraft.client.ui.UiConfig.followCamera ? "Follow" : "Classic";
    }

    @Override
    public void cameraMovement(String mode, boolean firstPerson) {
        RobloxCamera rb = RobloxCamera.INSTANCE;
        rb.moduleMovement = mode;
        rb.moduleFirstPerson = firstPerson;
        if (env != null && env.localPlayer != null) zoom(env.localPlayer.zoomMin, env.localPlayer.zoomMax);
    }

    @Override
    public void zoom(double min, double max) {
        RobloxCamera rb = RobloxCamera.INSTANCE;
        if (rb.moduleFirstPerson) { min = 0.5; max = 0.5; }
        rb.zoomMin = min;
        rb.zoomMax = max;
        if (rb.getZoom() < min || rb.getZoom() > max) rb.clampZoom();
    }

    @Override
    public void cursor(String behavior, boolean icon) {
        RobloxCamera.INSTANCE.cursorMode = behavior == null ? "Default" : behavior;
        RobloxCamera.INSTANCE.cursorShown = icon;
        RobloxCamera.INSTANCE.applyCursor();
    }

    @Override
    public boolean cursorFree() {
        if (RobloxCamera.INSTANCE.freeCursor()) return true;
        var mc = Minecraft.getInstance();
        return mc.screen != null || !mc.mouseHandler.isMouseGrabbed();
    }

    @Override
    public void coreGuiEnabled(String type, boolean enabled) {
        switch (type) {
            case "Backpack" -> CoreGui.backpack = enabled;
            case "Chat" -> { CoreGui.chatEnabled = enabled; CoreGui.chat = enabled; }
            case "EmotesMenu" -> CoreGui.emotes = enabled;
            case "Health" -> CoreGui.health = enabled;
            case "PlayerList" -> { CoreGui.playerListEnabled = enabled; CoreGui.players = enabled; }
            case "All" -> {
                CoreGui.backpack = enabled;
                CoreGui.chatEnabled = enabled;
                CoreGui.chat = enabled;
                CoreGui.emotes = enabled;
                CoreGui.health = enabled;
                CoreGui.playerListEnabled = enabled;
                CoreGui.players = enabled;
            }
            default -> {}
        }
    }

    @Override
    public boolean coreGuiEnabled(String type) {
        return switch (type) {
            case "Backpack" -> CoreGui.backpack;
            case "Chat" -> CoreGui.chatEnabled;
            case "EmotesMenu" -> CoreGui.emotes;
            case "Health" -> CoreGui.health;
            case "PlayerList" -> CoreGui.playerListEnabled;
            default -> true;
        };
    }

    @Override
    public void setCore(String name, Object value) {
        switch (name) {
            case "TopbarEnabled" -> CoreGui.setTopbarEnabled(!Boolean.FALSE.equals(value));
            case "SendNotification" -> CoreGui.sendNotification(value);
            case "ChatMakeSystemMessage" -> {
                if (value instanceof com.roblocraft.luau.vm.LuaTable t) {
                    Object text = t.get("Text");
                    String line = text == null ? "" : text.toString();
                    if (com.roblocraft.luau.env.LegacyChat.clientActive(env)) com.roblocraft.luau.env.LegacyChat.system(env, line);
                    else CoreGui.system(line);
                }
            }
            case "ChatActive" -> { boolean open = !Boolean.FALSE.equals(value); if (com.roblocraft.luau.env.LegacyChat.clientActive(env)) { if (open) com.roblocraft.luau.env.LegacyChat.toggle(env); } else if (CoreGui.chat != open) CoreGui.toggleChat(); }
            case "AvatarContextMenuEnabled" -> CoreGui.avatarContextMenu = !Boolean.FALSE.equals(value);
            default -> {}
        }
    }

    public static boolean resetDisabled() {
        RbxEnv env = ClientHost.env();
        return env != null && Boolean.FALSE.equals(env.coreValues.get("ResetButtonCallback"));
    }

    public static String resetAction() {
        RbxEnv env = ClientHost.env();
        if (env == null) return null;
        Object v = env.coreValues.get("ResetButtonCallback");
        if (v instanceof Boolean b) return b ? null : "disabled";
        Instance callback = Instance.from(v);
        if (callback != null && callback.isA("BindableEvent")) {
            callback.event("Event").fire();
            return "callback";
        }
        return null;
    }

    @Override
    public Mouse.Pick mouse() {
        var mc = Minecraft.getInstance();
        if (cachedPick != null && cachedPickFrame == frameSeq && cachedPickX == mc.mouseHandler.xpos() && cachedPickY == mc.mouseHandler.ypos()) return cachedPick;
        Mouse.Pick pick = new Mouse.Pick();
        RbxVector2 vp = viewport();
        pick.viewX = vp.x;
        pick.viewY = vp.y;
        double rawX = mc.mouseHandler.xpos(), rawY = mc.mouseHandler.ypos();
        pick.x = rawX * guiFactor();
        pick.y = rawY * guiFactor();
        Vec3 start;
        Vec3 dir;
        if (mc.player != null && mc.level != null) {
            if (RobloxCamera.INSTANCE.active() || RobloxCamera.INSTANCE.scriptable) {
                Vec3[] ray = RobloxCamera.INSTANCE.ray(1, rawX, rawY);
                start = ray[0];
                dir = ray[1];
            } else {
                var live = mc.gameRenderer.getMainCamera();
                start = live.getPosition();
                Vector3f look = live.getLookVector();
                dir = new Vec3(look.x, look.y, look.z);
            }
        } else {
            start = Vec3.ZERO;
            dir = new Vec3(0, 0, -1);
        }
        float ox = (float) (start.x / STUD), oy = (float) (start.y / STUD), oz = (float) (start.z / STUD);
        float dx = (float) dir.x, dy = (float) dir.y, dz = (float) dir.z;
        pick.origin = RbxCFrame.lookAt(new LuaVector(ox, oy, oz), new LuaVector(ox + dx, oy + dy, oz + dz), new LuaVector(0f, 1f, 0f));
        pick.unit = new RbxRay(new LuaVector(ox, oy, oz), new LuaVector(dx, dy, dz));
        double best = 1000;
        Vec3 end = start.add(dir.scale(best * STUD));
        pick.hit = RbxCFrame.lookAt(new LuaVector(ox + dx * 1000, oy + dy * 1000, oz + dz * 1000), new LuaVector(ox + dx * 1001, oy + dy * 1001, oz + dz * 1001), new LuaVector(0f, 1f, 0f));
        if (mc.level != null && mc.player != null) {
            var block = mc.level.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
            if (block.getType() != HitResult.Type.MISS) {
                best = start.distanceTo(block.getLocation()) / STUD;
                float hx = (float) (block.getLocation().x / STUD), hy = (float) (block.getLocation().y / STUD), hz = (float) (block.getLocation().z / STUD);
                pick.hit = RbxCFrame.lookAt(new LuaVector(hx, hy, hz), new LuaVector(hx + dx, hy + dy, hz + dz), new LuaVector(0f, 1f, 0f));
                pick.surface = switch (block.getDirection()) {
                    case DOWN -> "Bottom";
                    case NORTH -> "Front";
                    case SOUTH -> "Back";
                    case WEST -> "Left";
                    case EAST -> "Right";
                    default -> "Top";
                };
                Instance terrain = env.service("Workspace") == null ? null : env.service("Workspace").findFirstChild("Terrain", false);
                pick.target = terrain;
            }
            Instance filter = env.localPlayer != null && env.localPlayer.mouse != null ? env.localPlayer.mouse.targetFilter : null;
            LuaVector a = new LuaVector(ox, oy, oz);
            Instance own = env.localPlayer == null ? null : env.localPlayer.character;
            for (var entity : com.roblocraft.client.ClientEntities.parts()) {
                BasePart part = partFor(entity);
                if (part == null || !part.canQuery) continue;
                LuaVector point = new LuaVector(ox + dx * (float) best, oy + dy * (float) best, oz + dz * (float) best);
                float fraction=Camera.hitFraction(part,a,point);
                if(Float.isNaN(fraction)||fraction<=0)continue;
                double dist=fraction*best;
                if (dist >= best || ignored(part, filter) || own != null && part.isDescendantOf(own)) continue;
                best = dist;
                float hx = ox + dx * (float) dist, hy = oy + dy * (float) dist, hz = oz + dz * (float) dist;
                pick.hit = RbxCFrame.lookAt(new LuaVector(hx, hy, hz), new LuaVector(hx + dx, hy + dy, hz + dz), new LuaVector(0f, 1f, 0f));
                pick.target = part;
                pick.surface = Camera.face(part, hx, hy, hz);
            }
        }
        cachedPick = pick;
        cachedPickFrame = frameSeq;
        cachedPickX = pick.x;
        cachedPickY = pick.y;
        return pick;
    }

    @Override
    public Mouse.Pick mouseCursor() {
        Mouse.Pick pick = new Mouse.Pick();
        var mc = Minecraft.getInstance();
        RbxVector2 vp = viewport();
        pick.viewX = vp.x;
        pick.viewY = vp.y;
        pick.x = mc.mouseHandler.xpos() * guiFactor();
        pick.y = mc.mouseHandler.ypos() * guiFactor();
        return pick;
    }

    public static String partPath(PhysicsPartEntity entity) {
        if (host == null) return null;
        BasePart part = host.partFor(entity);
        if (part == null) return null;
        String path = part.name();
        for (Instance a = part.parent(); a != null; a = a.parent()) path = a.name() + "." + path;
        return path;
    }

    public static String[] partAppearance(PhysicsPartEntity entity) {
        if (host == null) return null;
        BasePart part = host.partFor(entity);
        if (part == null) return null;
        return new String[]{part.material == null ? "" : part.material, com.roblocraft.luau.env.Visuals.text(part, "MaterialVariant")};
    }

    @Override public boolean clientSide(){return true;}
    @Override public com.roblocraft.luau.env.types.RbxRaycastResult castTerrain(com.roblocraft.luau.env.QueryGeometry.Shape shape,com.roblocraft.luau.vm.LuaVector direction,boolean ignoreWater){
        var collision=com.roblocraft.terrain.TerrainCollision.CLIENT;
        return env!=null&&env.placeWorld&&collision.active()?com.roblocraft.luau.env.TerrainCast.cast(collision,shape,direction,ignoreWater,env):null;
    }

    public static Instance materialService() {
        return env == null ? null : env.service("MaterialService");
    }

    BasePart partFor(PhysicsPartEntity entity) {
        int id = entity.getId();
        BasePart cached = entity.clientPart;
        if (cached != null) {
            if (!cached.destroyed() && (cached.replicatedEntity == id || locals.get(cached) == entity)) return cached;
            entity.clientPart = null;
        }
        if (!localById.isEmpty()) {
            BasePart local = localById.get(id);
            if (local != null) {
                if (!local.destroyed() && locals.get(local) == entity) { entity.clientPart = local; return local; }
                localById.remove(id);
            }
        }
        if (env == null) return null;
        BasePart part = env.byEntity.get(id);
        if (part == null) return null;
        if (part.destroyed() || part.replicatedEntity != id) {
            if (env.byEntity.get(id) == part) env.byEntity.remove(id);
            return null;
        }
        entity.clientPart = part;
        return part;
    }

    static boolean ignored(Instance i, Instance filter) {
        return filter != null && (i == filter || i.isDescendantOf(filter));
    }

    @Override
    public void collectRoots(java.util.Collection<Object> out) {}

    @Override
    public void shapeGui(com.roblocraft.luau.env.GuiClasses.GuiInstance self) {
        com.roblocraft.client.ui.GuiText.shape(self);
    }

    @Override
    public boolean guiImageCached(String content) {
        return com.roblocraft.client.ui.GuiImages.cached(content);
    }

    @Override
    public void preloadGuiImage(String content, java.util.function.Consumer<Boolean> done) {
        com.roblocraft.client.ui.GuiImages.prefetch(content, done);
    }

    @Override
    public void chatTarget(String mode, String recipient) { com.roblocraft.client.ui.ChatInput.setMode(com.roblocraft.client.ui.ChatInput.Mode.valueOf(mode), com.roblocraft.luau.mc.LuauServer.decode(recipient)); }

    @Override
    public void playEmote(String name) { com.roblocraft.client.avatar.AvatarClient.emoteCommand("e " + name); }

    @Override
    public void openDeveloperConsole() {
        Minecraft.getInstance().execute(com.roblocraft.client.ui.DeveloperConsole::open);
    }

    @Override
    public double masterVolume() {
        return Minecraft.getInstance().options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).get();
    }

    @Override
    public void masterVolume(double value) {
        Minecraft.getInstance().options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(Math.clamp(value, 0, 1));
    }

    @Override
    public double mouseSensitivity() {
        return com.roblocraft.client.ui.GameSettings.engineSensitivity(com.roblocraft.client.ui.GameSettings.step(com.roblocraft.client.ui.GameSettings.SENSITIVITY));
    }

    @Override
    public void mouseSensitivity(double value) {
        int best = 1;
        for (int i = 1; i <= 10; i++) if (Math.abs(com.roblocraft.client.ui.GameSettings.engineSensitivity(i) - value) < Math.abs(com.roblocraft.client.ui.GameSettings.engineSensitivity(best) - value)) best = i;
        com.roblocraft.client.ui.GameSettings.setStep(com.roblocraft.client.ui.GameSettings.SENSITIVITY, best);
    }

    @Override
    public String rotationType() {
        return com.roblocraft.client.ui.UiConfig.cameraMode == 1 ? "CameraRelative" : "MovementRelative";
    }

    @Override
    public void rotationType(String name) {
        boolean camera = "CameraRelative".equals(name);
        com.roblocraft.client.ui.UiConfig.cameraMode = camera ? 1 : 0;
        com.roblocraft.client.ui.UiConfig.followCamera = camera;
        com.roblocraft.client.ui.UiConfig.save();
    }

    @Override
    public String savedQualityLevel() {
        if (com.roblocraft.client.ui.UiConfig.graphicsAutomatic) return "Automatic";
        return "QualityLevel" + Math.clamp(com.roblocraft.client.ui.UiConfig.graphicsQuality, 1, 10);
    }

    @Override
    public void savedQualityLevel(String name) {
        if ("Automatic".equals(name)) {
            com.roblocraft.client.ui.UiConfig.graphicsAutomatic = true;
            com.roblocraft.client.ui.GameSettings.applyGraphics();
            com.roblocraft.client.ui.UiConfig.save();
            return;
        }
        if (name != null && name.startsWith("QualityLevel")) {
            try {
                int level = Integer.parseInt(name.substring("QualityLevel".length()));
                com.roblocraft.client.ui.UiConfig.graphicsAutomatic = false;
                com.roblocraft.client.ui.UiConfig.graphicsQuality = Math.clamp(level, 1, 10);
                com.roblocraft.client.ui.GameSettings.applyGraphics();
                com.roblocraft.client.ui.UiConfig.save();
            } catch (NumberFormatException ignored) {}
        }
    }

    static com.roblocraft.luau.mc.FxAssets contentAssets;

    @Override
    public void preloadContent(String kind, String id, java.util.function.Consumer<Boolean> done) {
        if (id == null || id.isEmpty()) { done.accept(false); return; }
        if ("image".equals(kind) || kind == null) { preloadGuiImage(id, done); return; }
        var assets = contentAssets == null ? (contentAssets = new com.roblocraft.luau.mc.FxAssets(Minecraft.getInstance().gameDirectory.toPath())) : contentAssets;
        java.util.concurrent.CompletableFuture<?> job = switch (kind) {
            case "sound" -> assets.sound(id);
            case "animation" -> assets.animation(id);
            case "mesh" -> assets.mesh(id);
            default -> null;
        };
        if (job == null) { done.accept(false); return; }
        job.whenComplete((value, error) -> done.accept(error == null));
    }

    @Override
    public void shutdown(RbxEnv env) {
        for (PhysicsPartEntity e : locals.values()) {
            if (e.body != null && world != null) world.remove(e.body);
            e.body = null;
            if (!e.isRemoved()) e.discard();
        }
        locals.clear();
        world = null;
        simLevel = null;
    }

    @Override
    public void partAdded(BasePart part) {
        if (part.netId != 0 || part.characterOwner != null || locals.containsKey(part)) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (locals.size() >= CAP) {
            if (!warnedParts) {
                warnedParts = true;
                env.output.warn("Script part limit (" + CAP + ") reached; extra parts exist for scripts but are not shown in the world", null);
            }
            return;
        }
        PhysicsPartEntity e = new PhysicsPartEntity(PhysicsParts.TYPE, mc.level);
        e.scriptOwned = true;
        e.anchored = part.anchored;
        e.setId(nextLocal--);
        shape(e, part);
        pose(e, part);
        mc.level.addEntity(e);
        locals.put(part, e);
        localById.put(e.getId(), part);
        part.hostHandle = e;
        if (!part.anchored) rebody(e, part);
    }

    PhysicsPartEntity ownedPart(BasePart part) {
        var level = Minecraft.getInstance().level;
        if (level == null || part.replicatedEntity == 0) return null;
        return level.getEntity(part.replicatedEntity) instanceof PhysicsPartEntity e && e.netown.owned ? e : null;
    }

    @Override public PhysicsWorld moverWorld(BasePart part) {
        return com.roblocraft.client.netown.ClientPartSim.get().moverWorld(ownedPart(part));
    }

    @Override public com.roblocraft.physics.RigidBox moverBody(BasePart part) {
        PhysicsPartEntity e = ownedPart(part);
        return e == null ? null : e.body;
    }

    @Override
    public void collisionGroupsChanged() {
        if (world == null || env == null) return;
        world.groupMasks = env.collisionGroups.published;
        for (var en : locals.entrySet()) {
            PhysicsPartEntity e = en.getValue();
            if (e.body == null) continue;
            e.body.collisionGroup = env.collisionGroups.id(en.getKey().collisionGroup);
            world.wake(e.body);
        }
    }

    @Override
    public void partRemoved(BasePart part) {
        PhysicsPartEntity e = locals.remove(part);
        if (e != null && localById.get(e.getId()) == part) localById.remove(e.getId());
        part.hostHandle = null;
        if (e == null) return;
        if (e.body != null && world != null) world.remove(e.body);
        e.body = null;
        if (!e.isRemoved()) e.discard();
    }

    @Override
    public void partChanged(BasePart part, String property) {
        if (part.replicatedEntity != 0 && !"CFrame".equals(property)) com.roblocraft.client.MeshInstances.changed(part.replicatedEntity, property);
        PhysicsPartEntity e = locals.get(part);
        if (e == null || e.isRemoved()) {
            if (com.roblocraft.luau.env.CharacterPush.local(part)) {
                if ("ApplyImpulse".equals(property)) {
                    LuaVector change = com.roblocraft.luau.env.CharacterPush.take(part);
                    if (change != null) com.roblocraft.client.LuauClient.push(false, change.x, change.y, change.z);
                } else if ("AssemblyLinearVelocity".equals(property) && !part.env.applying) {
                    com.roblocraft.client.LuauClient.push(true, part.velocity.x, part.velocity.y, part.velocity.z);
                }
                return;
            }
            if ("ApplyImpulse".equals(property)) part.env.ownerWrites.impulse(part);
            return;
        }
        pose(e, part);
        shape(e, part);
        if ("Anchored".equals(property) || "Size".equals(property)) rebody(e, part);
        else if (e.body != null && world != null) {
            if ("CFrame".equals(property)) {
                float[] q = part.cframe.quaternion();
                RbxCFrame at = part.bodyFrame();
                e.body.position.set(at.x * STUD, at.y * STUD, at.z * STUD);
                e.body.orientation.set(q[0], q[1], q[2], q[3]);
                e.body.refresh();
                world.wake(e.body);
            }
            if ("CanCollide".equals(property)) e.body.canCollide = part.canCollide;
            if ("CollisionGroup".equals(property)) {
                e.body.collisionGroup = part.env.collisionGroups.id(part.collisionGroup);
                world.wake(e.body);
            }
            if ("AssemblyLinearVelocity".equals(property))
                e.body.linearVelocity.set(part.velocity.x * STUD, part.velocity.y * STUD, part.velocity.z * STUD);
            if ("AssemblyAngularVelocity".equals(property))
                e.body.angularVelocity.set(part.angularVelocity.x, part.angularVelocity.y, part.angularVelocity.z);
            world.wake(e.body);
        }
    }

    void ensureWorld() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        if (world != null && simLevel == level) return;
        if (world != null) {
            for (PhysicsPartEntity e : locals.values()) e.body = null;
        }
        simLevel = level;
        world = new PhysicsWorld(new ClientVoxels(level));
    }

    void rebody(PhysicsPartEntity e, BasePart part) {
        if (e.body != null && world != null) world.remove(e.body);
        e.body = null;
        e.anchored = part.anchored;
        if (part.anchored) return;
        ensureWorld();
        if (world == null) return;
        e.attach();
        if (e.body == null) return;
        e.body.anchored = false;
        e.body.canCollide = part.canCollide;
        e.body.collisionGroup = part.env.collisionGroups.id(part.collisionGroup);
        world.groupMasks = part.env.collisionGroups.published;
        e.body.linearVelocity.set(part.velocity.x * STUD, part.velocity.y * STUD, part.velocity.z * STUD);
        e.body.angularVelocity.set(part.angularVelocity.x, part.angularVelocity.y, part.angularVelocity.z);
        world.add(e.body);
        world.wake(e.body);
    }

    void stepParts() {
        if (world == null) return;
        world.advance(0.05, 1);
        for (var en : locals.entrySet()) {
            BasePart part = en.getKey();
            PhysicsPartEntity e = en.getValue();
            if (part.anchored || e.body == null) continue;
            var p = e.body.position;
            var q = e.body.orientation;
            part.setCFrameInternal(part.fromBody(RbxCFrame.fromQuaternion((float) (p.x / STUD), (float) (p.y / STUD), (float) (p.z / STUD), (float) q.x, (float) q.y, (float) q.z, (float) q.w)), true);
            float vx = (float) (e.body.linearVelocity.x / STUD);
            float vy = (float) (e.body.linearVelocity.y / STUD);
            float vz = (float) (e.body.linearVelocity.z / STUD);
            if (part.velocity.x != vx || part.velocity.y != vy || part.velocity.z != vz) {
                part.velocity = new LuaVector(vx, vy, vz);
                part.simulatedChange("AssemblyLinearVelocity", true);
            }
            float ax = (float) e.body.angularVelocity.x;
            float ay = (float) e.body.angularVelocity.y;
            float az = (float) e.body.angularVelocity.z;
            if (part.angularVelocity.x != ax || part.angularVelocity.y != ay || part.angularVelocity.z != az) {
                part.angularVelocity = new LuaVector(ax, ay, az);
                part.simulatedChange("AssemblyAngularVelocity", true);
            }
            e.applyPose(p.x, p.y, p.z, (float) q.x, (float) q.y, (float) q.z, (float) q.w, e.body.sleeping, -1);
        }
    }

    void pose(PhysicsPartEntity e, BasePart part) {
        RbxCFrame c = part.bodyFrame();
        float[] q = c.quaternion();
        Vector3f size = new Vector3f((float) (part.sx * STUD), (float) (part.sy * STUD), (float) (part.sz * STUD));
        e.setPos(c.x * STUD, c.y * STUD, c.z * STUD);
        e.configure(size, new Quaternionf(q[0], q[1], q[2], q[3]), material(part.material), part.color.toRgbInt(), null, -1, true);
        e.setTransparency(Math.max(0, Math.min(1, part.transparency)));
        e.setForceField(part.material.equals("ForceField"));
        e.setCanCollide(part.canCollide);
    }

    static void shape(PhysicsPartEntity e, BasePart part) {
        String building = switch (part.shape) {
            case "Ball" -> "Ball";
            case "Cylinder" -> "Cylinder";
            case "Wedge" -> "RbxWedge";
            case "CornerWedge" -> "RbxCorner";
            default -> "Normal";
        };
        if (part.className().equals("TrussPart")) building = "RbxTruss";
        var tag = e.building();
        if (building.equals("Normal")) tag.remove("Shape");
        else tag.putString("Shape", building);
        tag.putInt("Faces", part.surfaceBits());
        if (building.equals("RbxTruss")) tag.putInt("TrussStyle", com.roblocraft.f3x.F3xProperties.trussStyle(com.roblocraft.luau.env.Visuals.text(part, "Style")));
        e.setBuilding(tag);
    }

    static Material material(String name) {
        try {
            return Material.valueOf(name);
        } catch (IllegalArgumentException e) {
            return Material.Plastic;
        }
    }

    boolean admit(int size) {
        long now = System.nanoTime();
        if (now - outWindow > 1_000_000_000L) {
            outWindow = now;
            outCalls = 0;
            outBytes = 0;
        }
        if (outCalls >= 4000 || outBytes + size > 2_000_000) {
            if (now - outWarn > 60_000_000_000L) {
                outWarn = now;
                env.output.warn("Remote call dropped: rate limit exceeded", null);
            }
            return false;
        }
        outCalls++;
        outBytes += size;
        return true;
    }

    void send(int mode, Remote remote, int id, boolean error, byte[] body) {
        if (env == null || remote.netId == 0 || !admit(body.length)) return;
        Wire.Buf b = new Wire.Buf();
        b.limit = 32;
        b.u8(mode);
        b.varint(remote.netId);
        b.varint(Math.max(0, id));
        b.u8(error ? 1 : 0);
        byte[] head = b.bytes();
        byte[] out = new byte[head.length + body.length];
        System.arraycopy(head, 0, out, 0, head.length);
        System.arraycopy(body, 0, out, head.length, body.length);
        if (ClientPlayNetworking.canSend(LuauNetPayload.TYPE)) ClientPlayNetworking.send(new LuauNetPayload(LuauNetPayload.REMOTE, out));
    }

    @Override
    public void fire(Remote remote, Player player, boolean all, byte[] body, boolean unreliable) {
        send(unreliable ? 1 : 0, remote, 0, false, body);
    }

    @Override public void interaction(Instance target, int action, Object[] args) {
        byte[] body = Remotes.pack(env, args, 4096);
        if (target.netId <= 0 || !admit(body.length)) return;
        Wire.Buf b = new Wire.Buf();
        b.u8(4); b.varint(target.netId); b.varint(action); b.u8(0);
        Wire.writeArgs(b, env, args);
        if (ClientPlayNetworking.canSend(LuauNetPayload.TYPE)) ClientPlayNetworking.send(new LuauNetPayload(LuauNetPayload.REMOTE, b.bytes()));
    }

    @Override
    public void invoke(Remote remote, Player player, int id, byte[] body) {
        send(2, remote, id, false, body);
    }

    @Override
    public void result(Remote remote, Player player, int id, boolean error, byte[] body) {
        send(3, remote, id, error, body);
    }
}

