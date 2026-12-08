package com.roblocraft.client.gear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.avatar.R6Rig;
import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.GearServer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public final class SwordBoxDebug {
    private static boolean enabled;
    public static void initialize() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> dispatcher.register(literal("roblox")
            .then(literal("debug").then(literal("swordbox").executes(context -> {
                enabled = !enabled;
                context.getSource().sendFeedback(Component.literal("Sword hitbox " + (enabled ? "on" : "off")));
                return 1;
            })))));
        WorldRenderEvents.AFTER_ENTITIES.register(context -> {
            if (!enabled || context.matrixStack() == null || context.consumers() == null) return;
            var mc = Minecraft.getInstance();
            float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
            var camera = context.camera().getPosition();
            PoseStack stack = context.matrixStack();
            for (var entity : mc.level.players()) {
                if (!(entity instanceof AbstractClientPlayer player) || !player.isAlive() || !GearServer.holding(player)
                    || player.getMainHandItem().getItem() != GearServer.ITEMS.get(GearKind.SWORD)) continue;
                var position = player.getPosition(partial);
                Matrix4f blade = new Matrix4f().translation((float)(position.x-camera.x), (float)(position.y-camera.y), (float)(position.z-camera.z))
                    .rotateY((float)Math.toRadians(180-AvatarClient.bodyYaw(player,partial))).scale(.36f)
                    .mul(R6Rig.grip(AvatarClient.poses(player,partial)[2])).mul(AvatarClient.gearGrip(player,GearKind.SWORD,partial));
                stack.pushPose();
                stack.mulPose(blade);
                LevelRenderer.renderLineBox(stack, context.consumers().getBuffer(RenderType.lines()), -1.5,-1.4,-4,1.5,1.4,4,1,0,0,1);
                stack.popPose();
            }
        });
    }
}
