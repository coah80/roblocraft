package com.roblocraft.client.gear.impl;

import com.roblocraft.RobloxServer;
import com.roblocraft.client.RobloxPlayerState;
import com.roblocraft.client.fx.SelectionAdorn;
import com.roblocraft.client.mob.HyperlaserParts;
import com.roblocraft.client.gear.GearClientBehavior;
import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.HyperlaserHitPayload;
import com.roblocraft.humanoid.Humanoid;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public final class HyperlaserGunClientGear extends GearClientBehavior {
    private static final int FADE_STEPS = 7, BOX_FADE = 13, FIRST_BOX_DELAY = 4;
    private static final double LINE_HALF = .075 * .36;
    private static final Map<Integer, long[]> HITS = new HashMap<>();
    private static final Map<Integer, HyperlaserParts.Box> FALLBACKS = new HashMap<>();
    private static boolean receiver, frozen;
    private static final Humanoid.Mod FREEZE = new Humanoid.Mod() {
        @Override public void beforeStep(Humanoid humanoid) { humanoid.walkSpeed = 0; }
        @Override public void removed(Humanoid humanoid) { humanoid.walkSpeed = 16; humanoid.jumpPower = com.roblocraft.humanoid.RobloxConstants.JUMP_POWER; }
    };
    public static boolean mcFrozen() { return frozen; }
    public HyperlaserGunClientGear() { super(GearKind.HYPERLASER_GUN); }
    @Override public void initialize() {
        if (receiver) return;
        receiver = true;
        ClientPlayNetworking.registerGlobalReceiver(HyperlaserHitPayload.TYPE, (payload, context) -> context.client().execute(() -> {
            if (context.client().level != null) {
                HITS.put(payload.victim(), new long[]{context.client().level.getGameTime(), payload.ticks()});
                HyperlaserParts.forget(payload.victim());
                FALLBACKS.remove(payload.victim());
                if (context.client().level.getEntity(payload.victim()) instanceof LivingEntity living) remember(living);
            }
        }));
    }
    public static float fade(int entity, float partial) {
        long[] hit = HITS.get(entity);
        var level = Minecraft.getInstance().level;
        if (hit == null || level == null) return 1;
        float age = level.getGameTime() - hit[0] + partial;
        return Math.clamp(1 - (age - 1) / FADE_STEPS, 0, 1);
    }
    public static boolean dematerializing(int entity) { return HITS.containsKey(entity); }
    public static boolean dematerializing(LivingEntity entity) { return !(entity instanceof Player) && dematerializing(entity.getId()); }
    private static void remember(LivingEntity living) {
        var box = living.getBoundingBox();
        FALLBACKS.put(living.getId(), new HyperlaserParts.Box(new Matrix4f().translation((float) box.getCenter().x, (float) box.getCenter().y, (float) box.getCenter().z), new Vector3f((float) box.getXsize(), (float) box.getYsize(), (float) box.getZsize())));
    }
    @Override public void tick(Minecraft mc, boolean held) {
        var level = mc.level;
        if (level == null || mc.player == null) return;
        long now = level.getGameTime();
        HITS.entrySet().removeIf(entry -> { if (now <= entry.getValue()[0] + entry.getValue()[1] + FIRST_BOX_DELAY + BOX_FADE) return false; HyperlaserParts.forget(entry.getKey()); FALLBACKS.remove(entry.getKey()); return true; });
        var controller = RobloxPlayerState.INSTANCE.getController();
        if (controller == null) return;
        long[] mine = HITS.get(mc.player.getId());
        boolean freeze = mine != null && now < mine[0] + mine[1];
        if (freeze && !frozen) { controller.humanoid().setMod("hyperlaser", FREEZE); frozen = true; }
        if (!freeze && frozen) { controller.humanoid().removeMod("hyperlaser"); frozen = false; }
    }
    @Override public void render(WorldRenderContext context, boolean held) {
        if (!RobloxServer.serverPresent() || context.matrixStack() == null || context.consumers() == null || Minecraft.getInstance().level == null) return;
        var level = Minecraft.getInstance().level;
        float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
        for (Iterator<Map.Entry<Integer, long[]>> it = HITS.entrySet().iterator(); it.hasNext(); ) {
            var hit = it.next();
            var entity = level.getEntity(hit.getKey());
            if (entity instanceof LivingEntity living) remember(living);
            float age = level.getGameTime() - hit.getValue()[0] + partial;
            float alpha = age < hit.getValue()[1] ? 1 : 1 - Math.max(0, (age - hit.getValue()[1] - FIRST_BOX_DELAY)) / BOX_FADE;
            if (alpha <= .01f) continue;
            var parts = HyperlaserParts.boxes(hit.getKey());
            if (!parts.isEmpty()) for (var box : parts) SelectionAdorn.render(box.frame(), box.size(), 0, 1, 1, alpha, LINE_HALF, context);
            else {
                var box = FALLBACKS.get(hit.getKey());
                if (box != null) SelectionAdorn.render(box.frame(), box.size(), 0, 1, 1, alpha, LINE_HALF, context);
            }
        }
    }
    @Override public void disconnect() {
        HITS.clear();
        FALLBACKS.clear();
        HyperlaserParts.clear();
        var controller = RobloxPlayerState.INSTANCE.getController();
        if (frozen && controller != null) controller.humanoid().removeMod("hyperlaser");
        frozen = false;
    }
}
