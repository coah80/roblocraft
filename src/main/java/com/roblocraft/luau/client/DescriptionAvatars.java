package com.roblocraft.luau.client;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.roblocraft.client.avatar.*;
import com.roblocraft.client.roblox.AvatarResources;
import com.roblocraft.client.roblox.RelayClient;
import com.roblocraft.luau.env.*;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.roblox.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;

public final class DescriptionAvatars {
    private static final Map<Instance, Entry> ENTRIES = new IdentityHashMap<>();
    private static final int RETAINED = 4;
    private static final Map<String, AvatarResources> RETIRED = new LinkedHashMap<>();
    private static final class Entry {
        String signature;
        AvatarResources resources;
        boolean loading, r15;
        long owner;
    }
    private DescriptionAvatars() {}
    static Entry get(Instance model) {
        if (model == null) return null;
        Object raw = model.getAttribute("_HumanoidAvatar");
        if (!(raw instanceof String metadata)) return null;
        boolean r15 = "R15".equals(model.getAttribute("_HumanoidRig"));
        String signature = r15 + metadata;
        ENTRIES.entrySet().removeIf(e -> {
            if (!e.getKey().destroyed() && !e.getKey().env.closed) return false;
            retire(e.getValue(), e.getKey().env.closed); return true;
        });
        Entry entry = ENTRIES.get(model);
        if (entry != null && signature.equals(entry.signature)) return entry;
        if (entry == null) {
            if (ENTRIES.size() >= 64) return null;
            entry = new Entry(); ENTRIES.put(model, entry);
        }
        AvatarResources kept = RETIRED.remove(signature);
        if (kept != null) {
            if (entry.resources != null) entry.resources.close();
            entry.signature = signature; entry.loading = false; entry.resources = kept;
            return entry;
        }
        entry.signature = signature; entry.loading = true; entry.r15 = r15; entry.owner = owner(metadata);
        Entry target = entry;
        long owner = entry.owner;
        String key = com.roblocraft.client.roblox.UsernameClient.key();
        try {
            CompletableFuture.supplyAsync(() -> {
                try {
                    var pipeline = new AvatarPipeline(new AvatarHttp(), new AvatarCache(Minecraft.getInstance().gameDirectory.toPath()), key);
                    return pipeline.buildDescription(owner, JsonParser.parseString(metadata).getAsJsonObject(), r15);
                } catch (Exception ex) { throw new java.util.concurrent.CompletionException(ex); }
            }, com.roblocraft.luau.mc.FxAssets.EXECUTOR).whenComplete((avatar, error) -> Minecraft.getInstance().execute(() -> {
                if (ENTRIES.get(model) != target || !signature.equals(target.signature) || model.destroyed() || model.env.closed) return;
                target.loading = false;
                BuiltAvatar shown = avatar;
                if (owner > 0) {
                    if (error != null) { RelayClient.failed(owner, r15); shown = RelayClient.relayed(owner, r15); }
                    else shown = RelayClient.local(owner, r15, avatar, !key.isEmpty(), true);
                }
                if (shown == null) return;
                AvatarResources previous = target.resources;
                try { target.resources = new AvatarResources(shown); } finally { if (previous != null) previous.close(); }
                bumpModelParts(model);
            }));
        } catch (java.util.concurrent.RejectedExecutionException ex) { entry.loading = false; }
        return entry;
    }
    private static long owner(String metadata) {
        try {
            var json = JsonParser.parseString(metadata).getAsJsonObject();
            return json.has("owner") ? json.get("owner").getAsLong() : 0;
        } catch (RuntimeException ex) { return 0; }
    }
    public static void relayKeys(Set<RelayClient.Key> keys) {
        for (var e : ENTRIES.entrySet()) if (e.getValue().owner > 0 && !e.getKey().destroyed() && !e.getKey().env.closed) keys.add(new RelayClient.Key(e.getValue().owner, e.getValue().r15));
    }
    public static void relayed(long owner, boolean r15, BuiltAvatar built) {
        for (var e : ENTRIES.entrySet()) {
            Entry entry = e.getValue();
            if (entry.owner != owner || entry.r15 != r15 || e.getKey().destroyed() || e.getKey().env.closed) continue;
            AvatarResources previous = entry.resources;
            try { entry.resources = new AvatarResources(built); } finally { if (previous != null) previous.close(); }
            bumpModelParts(e.getKey());
        }
    }
    private static void bumpModelParts(Instance model) {
        var level = Minecraft.getInstance().level;
        if (level == null || model == null) return;
        for (Instance c : model.children()) {
            if (c instanceof BasePart bp && bp.replicatedEntity != 0 && level.getEntity(bp.replicatedEntity) instanceof com.roblocraft.parts.PhysicsPartEntity pe) pe.dataVersion++;
        }
    }
    private static void retire(Entry entry, boolean closed) {
        if (entry.resources == null) return;
        if (closed || entry.signature == null) { entry.resources.close(); return; }
        AvatarResources older = RETIRED.put(entry.signature, entry.resources);
        if (older != null) older.close();
        var oldest = RETIRED.entrySet().iterator();
        while (RETIRED.size() > RETAINED && oldest.hasNext()) { oldest.next().getValue().close(); oldest.remove(); }
    }
    private static Entry entry(UUID player) {
        var connection = Minecraft.getInstance().getConnection();
        if (ClientHost.env == null || connection == null) return null;
        var info = connection.getPlayerInfo(player);
        if (info == null) return null;
        String name = info.getProfile().getName();
        for (Player candidate : ClientHost.env.players().players()) if (candidate.name().equals(name)) return get(candidate.character());
        return null;
    }
    public static AvatarDefinition definition(UUID player) {
        Entry entry = entry(player);
        return entry == null || entry.resources == null ? null : entry.resources.definition;
    }
    public static boolean described(UUID player) { return entry(player) != null; }
    public static boolean loading(BasePart part) { Entry entry = get(part.parent()); return entry != null && entry.loading; }
    private static final String[] R6_NAMES = {"Head", "Torso", "Right Arm", "Left Arm", "Right Leg", "Left Leg"};
    public static boolean overrides(BasePart part) {
        Entry entry = get(part.parent());
        if (entry == null) return false;
        if (entry.loading) return true;
        if (entry.resources == null) return false;
        AvatarDefinition definition = entry.resources.definition;
        int index = definition.isR15() ? R15Rig.index(part.name()) : -1;
        if (!definition.isR15()) for (int i = 0; i < R6_NAMES.length; i++) if (R6_NAMES[i].equals(part.name())) { index = i; break; }
        return index >= 0 && index != R15Rig.ROOT;
    }
    static Matrix4f matrix(RbxCFrame frame) {
        return R15Rig.cframe(new float[]{frame.x,frame.y,frame.z,frame.r00,frame.r01,frame.r02,frame.r10,frame.r11,frame.r12,frame.r20,frame.r21,frame.r22});
    }
    public static boolean render(BasePart part, PoseStack poses, MultiBufferSource buffers, int light) {
        Entry entry = get(part.parent());
        if (entry == null || entry.resources == null) return false;
        AvatarDefinition definition = entry.resources.definition;
        int index = definition.isR15() ? R15Rig.index(part.name()) : -1;
        String[] r6 = {"Head", "Torso", "Right Arm", "Left Arm", "Right Leg", "Left Leg"};
        if (!definition.isR15()) for (int i = 0; i < r6.length; i++) if (r6[i].equals(part.name())) index = i;
        if (index < 0 || index == R15Rig.ROOT) return false;
        float alpha = (float)(1 - part.transparency);
        poses.pushPose(); poses.scale(.36f, .36f, .36f);
        AvatarRenderer.renderPart(definition, index, poses, buffers, light, alpha);
        if (definition.isR15() && index == R15Rig.UPPER_TORSO) {
            BasePart root = NpcRig.part(part.parent(), "HumanoidRootPart");
            if (root != null) {
                Matrix4f[] posed = definition.layout().pose(Map.of(), 0);
                for (int i = 0; i < 15; i++) {
                    BasePart limb = NpcRig.part(part.parent(), R15Rig.NAMES[i]);
                    if (limb != null) posed[i] = matrix(root.cframe.inverse().mul(limb.cframe));
                }
                poses.pushPose(); poses.mulPose(matrix(part.cframe.inverse().mul(root.cframe)));
                AvatarResources.renderSkinned(definition, posed, poses, buffers, light, alpha, 0xffffff);
                poses.popPose();
            }
        }
        poses.popPose(); return true;
    }
    public static void clear() {
        for (Entry entry : ENTRIES.values()) if (entry.resources != null) entry.resources.close();
        ENTRIES.clear();
        for (AvatarResources kept : RETIRED.values()) kept.close();
        RETIRED.clear();
    }
}
