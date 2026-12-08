package com.roblocraft.client.gear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.roblocraft.client.avatar.ObjMesh;
import com.roblocraft.client.avatar.VertexLighting;
import com.roblocraft.gear.*;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class RangedGearRenderer {
    private static final ResourceLocation WHITE = GearServer.id("textures/avatar/white.png");
    private RangedGearRenderer() {}
    public static void initialize() {
        EntityRendererRegistry.register(SubspaceMineEntity.TYPE, MineRenderer::new);
        EntityRendererRegistry.register(HyperlaserShotEntity.TYPE, LaserRenderer::new);
        EntityRendererRegistry.register(GrappleHookEntity.TYPE, HookRenderer::new);
    }
    private static void mesh(PoseStack stack, MultiBufferSource buffers, int light, String name, ResourceLocation texture, float r, float g, float b, float alpha) {
        VertexLighting.mesh(ObjMesh.get(name).vertices(), texture, stack, buffers, light, r, g, b, alpha);
    }
    private static void aim(PoseStack stack, Entity entity) {
        var v = entity.getDeltaMovement();
        if (v.lengthSqr() > 1e-8) stack.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 0, 1), v.normalize().toVector3f()));
    }
    private static final class MineRenderer extends EntityRenderer<SubspaceMineEntity> {
        MineRenderer(EntityRendererProvider.Context context) { super(context); shadowRadius = .2f; }
        @Override public ResourceLocation getTextureLocation(SubspaceMineEntity entity) { return WHITE; }
        @Override public void render(SubspaceMineEntity entity, float yaw, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
            float alpha = 1 - entity.transparency();
            shadowRadius = alpha <= .02f ? 0 : .2f;
            shadowStrength = alpha;
            if (alpha <= .02f || alpha < 1 && VertexLighting.shadowPass()) return;
            stack.pushPose();
            stack.scale(.36f * .7f, .36f * .7f, .36f * .7f);
            mesh(stack, buffers, light, "gear/subspace_tripmine_handle", GearServer.id("textures/gear/subspace_tripmine_handle.png"), 1, 1, 1, alpha);
            stack.popPose();
        }
    }
    private static final class LaserRenderer extends EntityRenderer<HyperlaserShotEntity> {
        LaserRenderer(EntityRendererProvider.Context context) { super(context); shadowRadius = 0; }
        @Override public ResourceLocation getTextureLocation(HyperlaserShotEntity entity) { return WHITE; }
        @Override public void render(HyperlaserShotEntity entity, float yaw, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
            stack.pushPose();
            aim(stack, entity);
            float hx = .036f, hy = .036f, hz = .54f;
            LevelRenderer.renderLineBox(stack, buffers.getBuffer(RenderType.lines()), -hx, -hy, -hz, hx, hy, hz, 0, 1, 1, 1);
            stack.scale(hx * 2, hy * 2, hz * 2);
            mesh(stack, buffers, 15728880, "gear/cube", WHITE, 0, 1, 1, 1);
            stack.popPose();
        }
    }
    private static final class HookRenderer extends EntityRenderer<GrappleHookEntity> {
        HookRenderer(EntityRendererProvider.Context context) { super(context); shadowRadius = .05f; }
        @Override public ResourceLocation getTextureLocation(GrappleHookEntity entity) { return WHITE; }
        @Override public void render(GrappleHookEntity entity, float yaw, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
            stack.pushPose();
            aim(stack, entity);
            stack.scale(.36f * .4f, .36f * .4f, .36f * .4f);
            mesh(stack, buffers, light, "gear/grapple_hook_30307623", GearServer.id("textures/gear/grapple_hook_handle.png"), 1, 1, 1, 1);
            stack.popPose();
        }
    }
}
