package com.roblocraft.client.gear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.roblocraft.gear.GearKind;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;

public abstract class GearClientBehavior {
    public final GearKind kind;
    protected GearClientBehavior(GearKind kind) { this.kind = kind; }
    public int[] keys() { return new int[0]; }
    public void initialize() {}
    public void tick(Minecraft mc, boolean held) {}
    public void render(WorldRenderContext context, boolean held) {}
    public boolean renderHeld(ItemStack item, int player, PoseStack stack, MultiBufferSource buffers, int light) { return false; }
    public GearClientState.CursorKind cursor() { return null; }
    public boolean altGrip(int playerId) { return false; }
    public void disconnect() {}
    public org.joml.Matrix4f heldGrip(net.minecraft.client.player.AbstractClientPlayer player, float partial) { return null; }
}
