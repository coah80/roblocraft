package com.roblocraft.client.gear.impl;

import com.roblocraft.RobloxServer;
import com.roblocraft.client.fx.AvatarEffects;
import com.roblocraft.client.fx.EffectDefinitions;
import com.roblocraft.client.fx.FxSystem;
import com.roblocraft.client.fx.ParticleEmitter;
import com.roblocraft.gear.GearItem;
import com.roblocraft.gear.GearKind;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class IlluminaClientGear extends ClassicSwordClientGear {
    private static final int SPARK = 0xff55ff;
    private final Map<Integer, List<ParticleEmitter>> sword = new HashMap<>();

    public IlluminaClientGear() { super(GearKind.ILLUMINA, 1, 1, 1, 0xe5e400, 1, .7f, true); }

    public static int light(AbstractClientPlayer player, int packed) {
        if (!holds(player)) return packed;
        return LightTexture.pack(Math.max(LightTexture.block(packed), 15), LightTexture.sky(packed));
    }

    @Override public void render(WorldRenderContext context, boolean held) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !RobloxServer.serverPresent()) return;
        float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
        long now = System.nanoTime();
        var seen = new java.util.HashSet<Integer>();
        for (var player : mc.level.players()) {
            if (!(player instanceof AbstractClientPlayer avatar) || !holds(player)) continue;
            seen.add(player.getId());
            var pos = handle(avatar, kind, partial);
            AvatarEffects.pointGlow(context, pos.x, pos.y, pos.z, 144 / 255f, 25 / 255f, 1, 1.44f, .7f);
            place(sword.computeIfAbsent(player.getId(), id -> FxSystem.attach(EffectDefinitions.sparkles(SPARK), new Matrix4f())), pos);
        }
        sword.entrySet().removeIf(e -> { if (seen.contains(e.getKey())) return false; quiet(e.getValue()); return true; });
    }

    @Override public void disconnect() { super.disconnect(); sword.values().forEach(IlluminaClientGear::quiet); sword.clear(); }

    private static boolean holds(Player player) { return com.roblocraft.gear.GearHands.matches(player.getMainHandItem(), GearKind.ILLUMINA) || !RobloxServer.enabled(player) && com.roblocraft.gear.GearHands.matches(player.getOffhandItem(), GearKind.ILLUMINA); }
    private static void place(List<ParticleEmitter> emitters, Vector3f pos) {
        for (var e : emitters) e.frame.translation(pos.x, pos.y, pos.z).translate(e.settings.offset.x * .36f, e.settings.offset.y * .36f, e.settings.offset.z * .36f);
    }
    private static void quiet(List<ParticleEmitter> emitters) { for (var e : emitters) e.emitting = false; }
}
