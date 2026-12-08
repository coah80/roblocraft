package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.RobloxServer;
import com.roblocraft.client.camera.RobloxCamera;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

public class RoblocraftClient implements ClientModInitializer {
    public static KeyMapping flyDown, emoteWheel, selfView, uiStyle;
    /** Whether the emote wheel binding opens the wheel right now (it is a shift-less key, and the wheel only exists while Roblox mode is on; a dead player can open it, playing then shows the error banner). */
    public static boolean emoteWheelAvailable(net.minecraft.client.Minecraft mc) {
        long window = mc.getWindow().getWindow();
        return mc.screen == null && mc.player != null && com.roblocraft.client.ui.CoreGui.emotes
            && GLFW.glfwGetKey(window, GLFW.GLFW_KEY_LEFT_SHIFT) != GLFW.GLFW_PRESS && GLFW.glfwGetKey(window, GLFW.GLFW_KEY_RIGHT_SHIFT) != GLFW.GLFW_PRESS;
    }
    /** The Roblox default for the wheel is the period key, the same key the 2016 camera snaps with; the wheel wins it (see RobloxCamera.key). */
    public static boolean emoteWheelConsumes(net.minecraft.client.Minecraft mc, int key, int scan) {
        return emoteWheel != null && emoteWheel.matches(key, scan) && emoteWheelAvailable(mc);
    }
    @Override public void onInitializeClient() {
        if (Boolean.getBoolean("roblocraft.autotest") && "ui".equals(System.getProperty("roblocraft.autotest.scenario"))) System.setProperty("java.awt.headless", "false");
        com.roblocraft.parts.PhysicsPartEntity.clientGroups = com.roblocraft.luau.client.ClientHost::groupAllows;
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
            if (!Boolean.getBoolean("roblocraft.autotest")) return;
            mc.options.pauseOnLostFocus = false;
            mc.options.onboardAccessibility = false;
            mc.options.enableVsync().set(false);
            mc.getWindow().updateVsync(false);
            long window = mc.getWindow().getWindow();
            GLFW.glfwSwapInterval(0);
            GLFW.glfwShowWindow(window);
            GLFW.glfwFocusWindow(window);
        });
        flyDown = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.roblocraft.fly_down", GLFW.GLFW_KEY_LEFT_CONTROL, "key.categories.roblocraft"));
        ClientPlayNetworking.registerGlobalReceiver(com.roblocraft.admin.FlyGrantPayload.TYPE, (p,c) -> RobloxPlayerState.INSTANCE.resetFly());
        ClientPlayNetworking.registerGlobalReceiver(com.roblocraft.EntityEffectsPayload.TYPE, (p, c) -> { var level = c.client().level; var entity = level == null ? null : level.getEntity(p.entity()); if (entity != null) com.roblocraft.EntitySync.apply(entity, p); });
        com.roblocraft.client.roblox.SettingsEntry.initialize();
        SmoothAutotest.initialize();
        PhysicsPartRenderer.initialize();
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.roblocraft.tnt.RobloxTnt.TYPE,net.minecraft.client.renderer.entity.TntRenderer::new);
        com.roblocraft.client.netown.ClientPartSim.initialize();
        F3xClient.initialize();
        com.roblocraft.client.ui.ExactTextType.initialize();
        com.roblocraft.client.ui.CoreGui.initialize();
        com.roblocraft.client.ui.GuiWorldRender.initialize();
        LuauClient.initialize();
        com.roblocraft.client.loading.LoadingScreens.initialize();
        com.roblocraft.client.ui.BubbleChat.initialize();
        com.roblocraft.client.mob.MobBreakup.initialize();
        com.roblocraft.client.gear.GearClient.initialize();
        com.roblocraft.client.fx.FxSystem.initialize();
        com.roblocraft.client.avatar.AvatarClient.initialize();
        MpControl.initialize();
        com.roblocraft.client.roblox.UsernameClient.initialize();
        var toggle = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.roblocraft.toggle", GLFW.GLFW_KEY_F8, "key.categories.roblocraft"));
        var zoomIn = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.roblocraft.zoom_in", GLFW.GLFW_KEY_I, "key.categories.roblocraft"));
        var zoomOut = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.roblocraft.zoom_out", GLFW.GLFW_KEY_O, "key.categories.roblocraft"));
        emoteWheel = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.roblocraft.emote_wheel", GLFW.GLFW_KEY_PERIOD, "key.categories.roblocraft"));
        selfView = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.roblocraft.self_view", GLFW.GLFW_KEY_V, "key.categories.roblocraft"));
        uiStyle = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.roblocraft.ui_style", GLFW.GLFW_KEY_F7, "key.categories.roblocraft"));
        ClientPlayNetworking.registerGlobalReceiver(com.roblocraft.parts.PhysicsLimitPayload.TYPE, (p, c) -> com.roblocraft.parts.PhysicsLimit.applyRemote(p.limit()));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> RobloxPlayerState.INSTANCE.joined());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { RobloxServer.clientServerFeatures = true; RobloxServer.clearRemote(); });
        ClientPlayNetworking.registerGlobalReceiver(com.roblocraft.ModeSyncPayload.TYPE, (p, c) -> RobloxPlayerState.INSTANCE.synced(p.player(), p.roblox()));
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            RobloxPlayerState.INSTANCE.reconcile();
            while (toggle.consumeClick()) RobloxPlayerState.INSTANCE.toggle();
            while (uiStyle.consumeClick()) com.roblocraft.client.ui.UiStyle.toggle();
            while (selfView.consumeClick()) if (mc.screen == null && com.roblocraft.client.ui.CoreGui.active()) com.roblocraft.client.ui.SelfView.toggle();
            while (emoteWheel.consumeClick()) if (emoteWheelAvailable(mc)) mc.setScreen(new com.roblocraft.client.ui.EmoteWheelScreen());
            if (RobloxCamera.INSTANCE.active() && mc.screen == null) {
                while (zoomIn.consumeClick()) RobloxCamera.INSTANCE.zoomBy(-com.roblocraft.humanoid.RobloxConstants.CAMERA_KEY_ZOOM);
                while (zoomOut.consumeClick()) RobloxCamera.INSTANCE.zoomBy(com.roblocraft.humanoid.RobloxConstants.CAMERA_KEY_ZOOM);
            }
            if (RobloxPlayerState.INSTANCE.isEnabled() && mc.options.tutorialStep != net.minecraft.client.tutorial.TutorialSteps.NONE)
                mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            com.roblocraft.client.ui.GuiInput.tick(mc);
            com.roblocraft.client.camera.MacInput.install();
            com.roblocraft.client.camera.MacInput.tick();
            com.roblocraft.client.camera.RightClickInput.tick();
            RobloxCamera.INSTANCE.tick();
            if (mc.player != null) com.roblocraft.RobloxServer.applyStep(mc.player, RobloxPlayerState.INSTANCE.active());
            RobloxAutotest.tick(mc);
        });
        Roblocraft.LOGGER.info("Roblocraft client loaded");
    }
}
