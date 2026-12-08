package com.roblocraft.client.gear.impl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.roblocraft.client.avatar.ObjMesh;
import com.roblocraft.client.avatar.VertexLighting;
import com.roblocraft.client.lighting.RbxRender;
import com.roblocraft.gear.DiscoBall;
import com.roblocraft.gear.GearServer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

public final class DiscoBallRenderer extends EntityRenderer<DiscoBall> {
    private static final ResourceLocation TEXTURE = GearServer.id("textures/gear/dance_potion_27831454.png");
    public DiscoBallRenderer(EntityRendererProvider.Context context) { super(context); shadowRadius = .4f; }
    @Override public ResourceLocation getTextureLocation(DiscoBall ball) { return TEXTURE; }
    @Override public void render(DiscoBall ball, float yaw, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        RbxRender.refresh();
        light = RbxRender.shade(light, ball.level(), ball.getX(), ball.getY(), ball.getZ());
        float radius = ball.sizeStuds() / 2f * .36f;
        stack.pushPose();
        stack.mulPose(Axis.YP.rotation((ball.tickCount + partial) * 50f));
        stack.scale(radius, radius, radius);
        VertexLighting.mesh(ObjMesh.get("gear/sphere").vertices(), TEXTURE, stack, buffers, light, 1, 1, 1, 1, 0);
        stack.popPose();
        super.render(ball, yaw, partial, stack, buffers, light);
    }
}
