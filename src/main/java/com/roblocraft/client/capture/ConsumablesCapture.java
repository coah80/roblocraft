package com.roblocraft.client.capture;

import com.mojang.authlib.GameProfile;
import com.roblocraft.client.RobloxPlayerState;
import com.roblocraft.client.avatar.AvatarConfig;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.ui.BackpackScreen;
import com.roblocraft.gear.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.*;
import net.minecraft.network.protocol.*;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import java.util.UUID;

final class ConsumablesCapture extends GearCapture {
    private int phase, phaseTicks;
    private boolean savedRig;

    @Override public void tick(Minecraft mc) {
        phaseTicks++;
        if (mc.player == null) return;
        mc.getToasts().clear();
        switch (phase) {
            case 0 -> world(mc);
            case 1 -> icons(mc);
            case 2 -> drink(mc, 0, GearKind.BLOXY_COLA, "cola", 60);
            case 3 -> drink(mc, 1, GearKind.PIZZA, "pizza", 16);
            case 4 -> brew(mc, false);
            case 5 -> brew(mc, true);
            case 6 -> otherDrinks(mc);
            case 7 -> {
                AvatarConfig.rig(savedRig);
                if (finish(mc)) phase = 8;
            }
            default -> {}
        }
    }

    private void world(Minecraft mc) {
        if (phaseTicks == 1) {
            savedRig = AvatarConfig.r15;
            mc.options.fov().set(70);
            mc.options.hideGui = false;
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1280, 720);
            if (!RobloxPlayerState.INSTANCE.isEnabled()) RobloxPlayerState.INSTANCE.toggle();
            AvatarConfig.rig(false);
            server(mc, p -> {
                var level = p.serverLevel();
                p.setGameMode(GameType.CREATIVE);
                level.setDayTime(6000);
                level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, p.server);
                p.server.setDifficulty(Difficulty.PEACEFUL, true);
                for (var e : new java.util.ArrayList<>(java.util.stream.StreamSupport.stream(level.getAllEntities().spliterator(), false).toList()))
                    if (e != p && e.getType() != EntityType.PLAYER) e.discard();
                for (int x = -8; x <= 12; x++) for (int z = -8; z <= 12; z++) {
                    level.setBlockAndUpdate(new BlockPos(x, -61, z), Blocks.GRASS_BLOCK.defaultBlockState());
                    for (int y = -60; y <= -48; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                }
                p.teleportTo(.5, -60, .5);
                p.setYRot(0);
                p.setXRot(0);
                p.setYBodyRot(0);
                ((GearEffects) p).roblocraft$forceUntil(0);
                p.getInventory().clearContent();
                GearKind[] gears = {GearKind.BLOXY_COLA, GearKind.PIZZA, GearKind.WITCHES_BREW};
                for (int i = 0; i < gears.length; i++) {
                    p.getInventory().setItem(i, new ItemStack(GearServer.ITEMS.get(gears[i])));
                    p.getInventory().setItem(9 + i, new ItemStack(GearServer.ITEMS.get(gears[i])));
                }
                p.getInventory().selected = 0;
                p.setHealth(p.getMaxHealth() * .4f);
            });
            mc.player.getInventory().selected = 0;
        }
        if (phaseTicks < 25) return;
        log("max_health", mc.player.getMaxHealth());
        log("health_before", mc.player.getHealth());
        RobloxCamera.INSTANCE.setView(150, 18, 7);
        next();
    }

    private void icons(Minecraft mc) {
        if (phaseTicks == 4) shot(mc, "hotbar");
        if (phaseTicks == 8) mc.setScreen(new BackpackScreen());
        if (phaseTicks == 16) shot(mc, "backpack");
        if (phaseTicks == 20) { mc.setScreen(null); mc.options.hideGui = true; next(); }
    }

    private void drink(Minecraft mc, int slot, GearKind kind, String name, int drinkTicks) {
        if (phaseTicks == 1) {
            mc.options.hideGui = true;
            RobloxCamera.INSTANCE.setView(150, 18, 6);
            mc.player.getInventory().selected = slot;
            server(mc, p -> {
                p.getInventory().selected = slot;
                p.setYRot(0);
                p.setYBodyRot(0);
                p.setHealth(p.getMaxHealth() * .4f);
                logHealth(name + "_set", p);
            });
        }
        if (phaseTicks == 12) shot(mc, "r6-" + name + "-hold");
        if (phaseTicks == 14) server(mc, p -> {
            p.getInventory().selected = slot;
            Vec3 aim = p.getEyePosition().add(p.getLookAngle());
            GearServer.activate(p, new GearActivatePayload(slot, aim, p.getLookAngle()));
        });
        if (phaseTicks == 20) shot(mc, "r6-" + name + "-drink-start");
        if (phaseTicks == 14 + drinkTicks / 2) shot(mc, "r6-" + name + "-drink-mid");
        if (phaseTicks == 14 + drinkTicks + 8) {
            shot(mc, "r6-" + name + "-idle");
            log(name + "_client_health", mc.player.getHealth());
            log(name + "_client_max", mc.player.getMaxHealth());
            next();
        }
    }

    private void brew(Minecraft mc, boolean r15) {
        String rig = r15 ? "r15" : "r6";
        if (phaseTicks == 1) {
            AvatarConfig.rig(r15);
            mc.options.hideGui = true;
            RobloxCamera.INSTANCE.setView(170, 8, 5);
            mc.player.getInventory().selected = 2;
            server(mc, p -> {
                p.getInventory().selected = 2;
                p.setYRot(0);
                p.setYBodyRot(0);
                ((GearEffects) p).roblocraft$forceUntil(0);
            });
        }
        if (phaseTicks == 20) shot(mc, rig + "-brew-before");
        if (phaseTicks == 22) server(mc, p -> {
            p.getInventory().selected = 2;
            Vec3 aim = p.getEyePosition().add(p.getLookAngle());
            GearServer.activate(p, new GearActivatePayload(2, aim, p.getLookAngle()));
        });
        if (phaseTicks == 40) shot(mc, rig + "-brew-drink");
        if (phaseTicks == 22 + 60 + 2) shot(mc, rig + "-brew-grow1");
        if (phaseTicks == 22 + 60 + 8) shot(mc, rig + "-brew-grow5");
        if (phaseTicks == 22 + 60 + 18) shot(mc, rig + "-brew-full");
        if (phaseTicks == 22 + 60 + 80) shot(mc, rig + "-brew-grown");
        if (phaseTicks == 22 + 60 + 290) { shot(mc, rig + "-brew-restored"); next(); }
    }

    private void otherDrinks(Minecraft mc) {
        if (phaseTicks == 1) {
            AvatarConfig.rig(false);
            RobloxCamera.INSTANCE.setView(160, 16, 8);
            server(mc, p -> {
                p.teleportTo(-1.5, -60, .5);
                p.setYRot(0);
                p.setYBodyRot(0);
                var target = fake(p, "DrinkTarget", new Vec3(1.6, -60, .5));
                target.setYRot(200);
                target.setYBodyRot(200);
                target.getInventory().setItem(0, new ItemStack(GearServer.ITEMS.get(GearKind.BLOXY_COLA)));
                target.getInventory().selected = 0;
                Vec3 aim = target.getEyePosition().add(0, 0, 1);
                GearServer.activate(target, new GearActivatePayload(0, aim, new Vec3(0, 0, 1)));
            });
        }
        if (phaseTicks == 20) { shot(mc, "other-cola-drink"); next(); }
    }

    private void next() { phase++; phaseTicks = 0; }

    private static void logHealth(String name, ServerPlayer player) {
        log(name, player.getHealth());
        log(name + "_max", player.getMaxHealth());
    }

    private static ServerPlayer fake(ServerPlayer player, String name, Vec3 pos) {
        var profile = new GameProfile(UUID.randomUUID(), name);
        var p = new ServerPlayer(player.server, player.serverLevel(), profile, ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(player.server, new Connection(PacketFlow.SERVERBOUND), p, CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        p.setGameMode(GameType.SURVIVAL);
        p.setPos(pos);
        p.setNoGravity(true);
        player.serverLevel().addNewPlayer(p);
        ((GearEffects) p).roblocraft$forceUntil(0);
        return p;
    }
}
