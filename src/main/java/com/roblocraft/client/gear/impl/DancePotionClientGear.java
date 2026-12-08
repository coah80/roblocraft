package com.roblocraft.client.gear.impl;

import com.roblocraft.RobloxServer;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.fx.EffectDefinitions;
import com.roblocraft.client.fx.FxSystem;
import com.roblocraft.client.fx.ParticleEmitter;
import com.roblocraft.client.gear.GearClientBehavior;
import com.roblocraft.gear.DancePayload;
import com.roblocraft.gear.DiscoBall;
import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.GearServer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.*;

public final class DancePotionClientGear extends GearClientBehavior {
    public static final String CLIP = "gear_dance_potion_27789359";
    private static final Map<Integer, Integer> starts = new HashMap<>();
    private record Sparks(int id, List<ParticleEmitter> emitters) {}
    private final Map<Integer, Song> songs = new HashMap<>();
    private final Map<Integer, Integer> missing = new HashMap<>();
    private final Set<Integer> stopped = new HashSet<>();
    private final Map<Integer, Sparks> sparks = new HashMap<>();
    public DancePotionClientGear() { super(GearKind.DANCE_POTION); }
    public static boolean dancing(int entityId) { return starts.containsKey(entityId); }
    public static int danceStart(int entityId) { return starts.getOrDefault(entityId, -1); }
    public static float danceTime(AbstractClientPlayer player, float partial) {
        Integer start = starts.get(player.getId());
        return start == null ? 0 : Math.max(0, player.tickCount - start + partial) * .05f;
    }
    @Override public void initialize() {
        EntityRendererRegistry.register(DiscoBall.TYPE, DiscoBallRenderer::new);
        ClientPlayNetworking.registerGlobalReceiver(DancePayload.TYPE, (payload, context) -> context.client().execute(() -> apply(payload)));
    }
    @Override public void tick(Minecraft mc, boolean held) {
        if (mc.level == null || mc.player == null) return;
        if (!RobloxServer.serverPresent()) { disconnect(); return; }
        var seen = new HashSet<Integer>();
        var dancing = new HashSet<Integer>();
        for (var ball : com.roblocraft.client.ClientEntities.nearby(DiscoBall.TYPE, mc.player.getBoundingBox().inflate(128), e -> !e.isRemoved())) {
            seen.add(ball.getId());
            if (ball.ownerId() >= 0) dancing.add(ball.ownerId());
            if (sparks.containsKey(ball.getId())) continue;
            sparks.put(ball.getId(), new Sparks(ball.getId(), FxSystem.attach(EffectDefinitions.sparkles(0x9019ff), frame(ball, 1))));
        }
        sparks.keySet().removeIf(id -> {
            if (seen.contains(id)) return false;
            FxSystem.stop(sparks.get(id).emitters);
            return true;
        });
        for (int owner : dancing) if (!stopped.contains(owner) && mc.level.getEntity(owner) instanceof AbstractClientPlayer player) play(player, true);
        for (int owner : new ArrayList<>(starts.keySet())) {
            if (dancing.contains(owner)) { missing.remove(owner); continue; }
            int waits = missing.getOrDefault(owner, 0) + 1;
            if (waits > 20) { if (mc.level.getEntity(owner) instanceof AbstractClientPlayer player) play(player, false); else drop(owner); }
            else missing.put(owner, waits);
        }
        stopped.removeIf(id -> !dancing.contains(id));
    }
    @Override public void render(WorldRenderContext context, boolean held) {
        if (context.world() == null) return;
        float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
        for (var spark : sparks.values()) {
            if (!(context.world().getEntity(spark.id) instanceof DiscoBall ball)) continue;
            var frame = frame(ball, partial);
            for (var emitter : spark.emitters) { emitter.frame.set(frame).translate(new Vector3f(emitter.settings.offset).mul(ParticleEmitter.STUD)); emitter.linear.set((float) ball.getDeltaMovement().x * 20, (float) ball.getDeltaMovement().y * 20, (float) ball.getDeltaMovement().z * 20); }
        }
    }
    @Override public void disconnect() {
        for (var song : songs.values()) song.finish();
        songs.clear();
        starts.clear();
        missing.clear();
        stopped.clear();
        for (var spark : sparks.values()) FxSystem.stop(spark.emitters);
        sparks.clear();
        var mc = Minecraft.getInstance();
        if (mc.level != null) for (var player : mc.level.players()) if (player instanceof AbstractClientPlayer p) AvatarClient.gearClip(p, "");
    }
    private void apply(DancePayload payload) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !RobloxServer.serverPresent()) return;
        if (!(mc.level.getEntity(payload.player()) instanceof AbstractClientPlayer player)) return;
        play(player, payload.on());
    }
    private void play(AbstractClientPlayer player, boolean on) {
        boolean avatar = RobloxServer.visual(player);
        if (!on) { drop(player.getId()); stopped.add(player.getId()); if (avatar) AvatarClient.gearClip(player, ""); return; }
        missing.remove(player.getId());
        stopped.remove(player.getId());
        starts.putIfAbsent(player.getId(), player.tickCount);
        if (avatar) AvatarClient.gearClip(player, CLIP);
        if (songs.containsKey(player.getId())) return;
        SoundEvent event = GearServer.SOUNDS.get("dance_potion_27808972");
        if (event == null) return;
        var next = new Song(player, event);
        songs.put(player.getId(), next);
        Minecraft.getInstance().getSoundManager().play(next);
    }
    private void drop(int owner) {
        starts.remove(owner);
        missing.remove(owner);
        var song = songs.remove(owner);
        if (song != null) song.finish();
    }
    private static Matrix4f frame(DiscoBall ball, float partial) {
        var pos = ball.getPosition(partial);
        return new Matrix4f().translation((float) pos.x, (float) pos.y, (float) pos.z);
    }
    private static final class Song extends AbstractTickableSoundInstance {
        private final AbstractClientPlayer player;
        Song(AbstractClientPlayer player, SoundEvent event) {
            super(event, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.player = player;
            volume = .5f;
            looping = true;
            x = player.getX();
            y = player.getY();
            z = player.getZ();
        }
        void finish() { stop(); Minecraft.getInstance().getSoundManager().stop(this); }
        @Override public boolean canStartSilent() { return true; }
        @Override public void tick() {
            if (player.isRemoved()) { stop(); return; }
            x = player.getX();
            y = player.getY();
            z = player.getZ();
        }
    }
}
