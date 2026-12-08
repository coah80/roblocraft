package com.roblocraft.client.capture;

import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.gear.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import com.mojang.authlib.GameProfile;
import com.roblocraft.RobloxServer;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import java.util.UUID;

final class SwordsCapture extends GearCapture {
    private static final GearKind[] KINDS = {GearKind.DARKHEART, GearKind.ILLUMINA, GearKind.VENOMSHANK};
    private int phase = 1, phaseTick, sword, zombieId = -1, fakeId = -1;
    private int copyKind, copySlot;
    private boolean r15, savedRig;

    @Override public void tick(Minecraft mc) {
        if (mc.player == null || mc.getSingleplayerServer() == null) return;
        if (ticks < 40) return;
        phaseTick++;
        GearKind kind = KINDS[Math.min(sword, KINDS.length - 1)];
        switch (phase) {
            case 1 -> { if (phaseTick == 1) { savedRig = com.roblocraft.client.avatar.AvatarConfig.r15; boot(mc); } if (phaseTick == 8) go(2); }
            case 2 -> { if (phaseTick == 1) { equip(mc, kind); view(mc, kind == GearKind.ILLUMINA && !r15 ? 18000 : 1000); } if (phaseTick == 30) { shot(mc, tag(kind, "hold")); shot(mc, tag(kind, "hotbar")); go(r15 ? 4 : 3); } }
            case 3 -> { if (phaseTick == 1) mc.setScreen(new InventoryScreen(mc.player)); if (phaseTick == 15) { shot(mc, tag(kind, "backpack")); mc.setScreen(null); go(4); } }
            case 4 -> { if (phaseTick == 1) { swing(mc, kind, false); plant(mc, kind, false, 20); } if (phaseTick == 8) { shot(mc, tag(kind, "slash")); if (kind == GearKind.VENOMSHANK) shot(mc, tag(kind, "poison")); } if (phaseTick == 12) { read(mc, kind, "slash"); go(5); } }
            case 5 -> { if (phaseTick == 1) swing(mc, kind, false); if (phaseTick == 2) { swing(mc, kind, true); plant(mc, kind, true, 20); } if (phaseTick == 14) { read(mc, kind, "lunge"); shot(mc, tag(kind, "lunge")); go(6); } }
            case 6 -> special(mc, kind);
            case 7 -> { if (phaseTick == 1) { UsernameClient.setRig(true); r15 = true; sword = 0; } if (phaseTick > 10 && AvatarClient.definition(mc.player).isR15()) go(2); if (phaseTick == 80) go(2); }
            case 8 -> { if (phaseTick == 1) { UsernameClient.setRig(savedRig); clear(mc); } if (finish(mc)) phase = 9; }
            case 10 -> multiplayer(mc);
            case 11 -> copies(mc);
            default -> {}
        }
    }

    private void special(Minecraft mc, GearKind kind) {
        if (kind == GearKind.DARKHEART) { if (phaseTick == 1) shot(mc, tag(kind, "lifesteal")); if (phaseTick == 4) next(mc); }
        else if (kind == GearKind.ILLUMINA) { if (phaseTick == 1) shot(mc, tag(kind, "light")); if (phaseTick == 6) next(mc); }
        else if (kind == GearKind.VENOMSHANK) {
            if (phaseTick == 8) shot(mc, tag(kind, "poison"));
            if (phaseTick == 25 || phaseTick == 67 || phaseTick == 109) read(mc, kind, "poison-" + phaseTick);
            if (phaseTick == 120) next(mc);
        }
    }

    private void next(Minecraft mc) {
        clearZombie(mc);
        sword++;
        if (!r15 && sword < KINDS.length) go(2);
        else if (!r15) go(7);
        else if (sword < KINDS.length) go(2);
        else { copyKind = 0; copySlot = 0; go(11); }
    }

    private void copies(Minecraft mc) {
        if (copyKind >= KINDS.length) { copyKind = 0; copySlot = 0; go(10); return; }
        GearKind kind = KINDS[copyKind];
        if (phaseTick == 1) {
            copySlot = 0;
            server(mc, p -> {
                clearMobs(p);
                p.setHealth(20);
                p.getInventory().clearContent();
                for (int i = 0; i < 3; i++) p.getInventory().setItem(i, new ItemStack(GearServer.ITEMS.get(kind)));
                p.getInventory().selected = 0;
            });
        }
        int t = 4 + copySlot * 6;
        if (phaseTick == t) {
            int slot = copySlot;
            server(mc, p -> {
                clearMobs(p);
                p.getInventory().selected = slot;
                if (p.getMainHandItem().getItem() instanceof GearItem item && item.kind == kind)
                    GearServer.activate(p, new GearActivatePayload(slot, new Vec3(.5, -59, 6), new Vec3(0, 0, 1)));
                var blade = GearServer.swordTransform(p, kind, false);
                Vector3f center = blade.transformPosition(new Vector3f(0, 0, .4f));
                var zombie = EntityType.ZOMBIE.create(p.serverLevel());
                zombie.moveTo(center.x, center.y - .8, center.z, 180, 0);
                zombie.setNoAi(true);
                zombie.setHealth(20);
                ((GearEffects) zombie).roblocraft$forceUntil(0);
                p.serverLevel().addFreshEntity(zombie);
                zombieId = zombie.getId();
            });
        }
        if (phaseTick == t + 4) {
            read(mc, kind, "copy-" + copySlot);
            copySlot++;
            if (copySlot > 2) {
                copySlot = 0;
                copyKind++;
                if (copyKind >= KINDS.length) shot(mc, "copies-done");
                go(copyKind >= KINDS.length ? 10 : 11);
            }
        }
    }

    private void multiplayer(Minecraft mc) {
        switch (phaseTick) {
            case 1 -> {
                UsernameClient.setRig(false);
                RobloxCamera.INSTANCE.setView(150, 12, 7);
                server(mc, p -> {
                    clearMobs(p);
                    p.setGameMode(GameType.SURVIVAL);
                    p.teleportTo(.5, -60, .5);
                    p.setYRot(0);
                    p.yBodyRot = 0;
                    p.setHealth(20);
                    p.getInventory().clearContent();
                    p.getInventory().setItem(0, new ItemStack(GearServer.ITEMS.get(GearKind.ILLUMINA)));
                    p.getInventory().selected = 0;
                    p.serverLevel().setDayTime(18000);
                });
            }
            case 60 -> {
                server(mc, p -> {
                    p.getInventory().clearContent();
                    var wielder = fake(p, "SwordFoe", new Vec3(3.2, -60, .5));
                    fakeId = wielder.getId();
                    wielder.setYRot(90);
                    wielder.yBodyRot = 90;
                    wielder.getInventory().setItem(0, new ItemStack(GearServer.ITEMS.get(GearKind.DARKHEART)));
                    wielder.getInventory().selected = 0;
                });
            }
            case 80, 81 -> server(mc, p -> {
                if (p.serverLevel().getEntity(fakeId) instanceof ServerPlayer wielder)
                    GearServer.activate(wielder, new GearActivatePayload(0, new Vec3(.5, -59, .5), new Vec3(-1, 0, 0)));
            });
            case 88 -> shot(mc, "mp-darkheart-remote-lunge");
            case 100 -> shot(mc, "mp-darkheart-remote-lunge-out");
            case 140 -> {
                server(mc, p -> {
                    var wielder = p.serverLevel().getEntity(fakeId);
                    if (wielder instanceof ServerPlayer wp) wp.getInventory().clearContent();
                    if (wielder != null) wielder.discard();
                    p.getInventory().clearContent();
                    p.getInventory().setItem(0, new ItemStack(GearServer.ITEMS.get(GearKind.DARKHEART)));
                    p.getInventory().selected = 0;
                    p.setHealth(20);
                    var victim = fake(p, "BlackFoe", new Vec3(.5, -60, 1.2));
                    fakeId = victim.getId();
                    victim.setHealth(1);
                });
                RobloxCamera.INSTANCE.setView(150, 12, 8);
            }
            case 170 -> server(mc, p -> {
                if (!(p.serverLevel().getEntity(fakeId) instanceof ServerPlayer victim)) return;
                var blade = GearServer.swordTransform(p, GearKind.DARKHEART, false);
                Vector3f center = blade.transformPosition(new Vector3f(0, 0, .4f));
                victim.teleportTo(center.x, center.y - .8, center.z);
                victim.setHealth(1);
                ((GearEffects) victim).roblocraft$forceUntil(0);
                log("darkheart-victim-player", victim.getHealth() + " roblox=" + RobloxServer.enabled(victim));
            });
            case 175 -> shot(mc, "darkheart-player-victim-alive");
            case 190 -> shot(mc, "darkheart-player-black-parts-anchored");
            case 200 -> shot(mc, "darkheart-player-black-parts-flung-1");
            case 215 -> {
                shot(mc, "darkheart-player-black-parts-flung-2");
                server(mc, p -> log("darkheart-victim-after", p.serverLevel().getEntity(fakeId) == null ? "gone" : "present"));
            }
            case 240 -> server(mc, p -> {
                clearMobs(p);
                for (var e : p.serverLevel().getEntitiesOfClass(ServerPlayer.class, p.getBoundingBox().inflate(40), o -> o != p)) e.discard();
                var blade = GearServer.swordTransform(p, GearKind.DARKHEART, false);
                Vector3f center = blade.transformPosition(new Vector3f(0, 0, .4f));
                var zombie = EntityType.ZOMBIE.create(p.serverLevel());
                zombie.moveTo(center.x, center.y - .8, center.z, 180, 0);
                zombie.setNoAi(true);
                zombie.setHealth(1);
                ((GearEffects) zombie).roblocraft$forceUntil(0);
                p.serverLevel().addFreshEntity(zombie);
            });
            case 255 -> shot(mc, "darkheart-zombie-black-parts-anchored");
            case 268 -> shot(mc, "darkheart-zombie-black-parts-flung");
            case 285 -> {
                server(mc, p -> {
                    clearMobs(p);
                    p.getInventory().clearContent();
                });
                go(8);
            }
            default -> {}
        }
    }

    private ServerPlayer fake(ServerPlayer owner, String name, Vec3 at) {
        var profile = new GameProfile(UUID.randomUUID(), name);
        var level = owner.serverLevel();
        var other = new ServerPlayer(owner.server, level, profile, net.minecraft.server.level.ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(owner.server, new Connection(PacketFlow.SERVERBOUND), other, CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        other.setGameMode(GameType.SURVIVAL);
        RobloxServer.setMode(other, true);
        other.setPos(at.x, at.y, at.z);
        other.setYRot(90);
        other.yBodyRot = 90;
        owner.connection.send(new net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket(java.util.EnumSet.of(net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER), java.util.List.of(other)));
        level.addNewPlayer(other);
        ((GearEffects) other).roblocraft$forceUntil(0);
        return other;
    }

    private void go(int next) { phase = next; phaseTick = 0; }
    private String tag(GearKind kind, String what) { return kind.id + "-" + (r15 ? "r15" : "r6") + "-" + what; }

    private void boot(Minecraft mc) {
        RobloxCamera.INSTANCE.setView(150, 14, 6);
        server(mc, p -> {
            new java.io.File(mc.gameDirectory, "screenshots-capture/screenshots").mkdirs();
            p.setGameMode(GameType.SURVIVAL);
            p.server.setDifficulty(Difficulty.EASY, true);
            var rules = p.serverLevel().getGameRules();
            rules.getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, p.server);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, p.server);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, p.server);
            ((GearEffects) p).roblocraft$forceUntil(0);
            flat(p);
            p.teleportTo(.5, -60, .5);
            p.setYRot(0);
            p.yBodyRot = 0;
        });
    }

    private void view(Minecraft mc, int time) {
        RobloxCamera.INSTANCE.setView(r15 ? 210 : 150, 12, r15 ? 5.5 : 6);
        server(mc, p -> p.serverLevel().setDayTime(time));
    }

    private void equip(Minecraft mc, GearKind kind) {
        server(mc, p -> {
            clearMobs(p);
            p.setGameMode(GameType.SURVIVAL);
            ((GearEffects) p).roblocraft$forceUntil(0);
            p.teleportTo(.5, -60, .5);
            p.setYRot(0);
            p.yBodyRot = 0;
            p.setHealth(8);
            p.getInventory().clearContent();
            p.getInventory().setItem(0, new ItemStack(GearServer.ITEMS.get(kind)));
            p.getInventory().selected = 0;
        });
    }

    private void swing(Minecraft mc, GearKind kind, boolean second) {
        server(mc, p -> {
            if (p.getMainHandItem().getItem() instanceof GearItem item && item.kind == kind)
                GearServer.activate(p, new GearActivatePayload(0, new Vec3(.5, -59, 6), new Vec3(0, 0, 1)));
            log(kind.id + (second ? "-lunge-sent" : "-slash-sent"), GearServer.state(p).swing + ":" + GearServer.state(p).lunge);
        });
    }

    private void plant(Minecraft mc, GearKind kind, boolean lunging, float health) {
        server(mc, p -> {
            clearMobs(p);
            long now = p.serverLevel().getGameTime();
            boolean out = lunging && now >= GearServer.state(p).lunge + 5 && now < GearServer.state(p).lunge + 20;
            var blade = GearServer.swordTransform(p, kind, out);
            Vector3f center = blade.transformPosition(new Vector3f(0, 0, .4f));
            var zombie = EntityType.ZOMBIE.create(p.serverLevel());
            zombie.moveTo(center.x, center.y - .8, center.z, 180, 0);
            zombie.setNoAi(true);
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            zombie.setDropChance(EquipmentSlot.HEAD, 0);
            zombie.setHealth(health);
            ((GearEffects) zombie).roblocraft$forceUntil(0);
            p.serverLevel().addFreshEntity(zombie);
            zombieId = zombie.getId();
            log(kind.id + "-plant", center.x + "," + center.y + "," + center.z + " hp=" + health);
        });
    }

    private void read(Minecraft mc, GearKind kind, String label) {
        server(mc, p -> {
            var entity = p.serverLevel().getEntity(zombieId);
            log(kind.id + "-" + label + "-zombie", entity instanceof LivingEntity living ? living.getHealth() + " alive=" + living.isAlive() : "gone");
            log(kind.id + "-" + label + "-wielder", p.getHealth());
        });
    }

    private void clear(Minecraft mc) { server(mc, p -> { clearMobs(p); p.getInventory().clearContent(); }); }
    private void clearZombie(Minecraft mc) { server(mc, this::clearMobs); }

    private void clearMobs(ServerPlayer p) {
        for (var entity : p.serverLevel().getEntities(p, p.getBoundingBox().inflate(24), e -> e instanceof net.minecraft.world.entity.monster.Zombie || e instanceof com.roblocraft.parts.PhysicsPartEntity)) entity.discard();
        zombieId = -1;
    }

    private static void flat(ServerPlayer p) {
        var level = p.serverLevel();
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 10; z++) {
            for (int y = -63; y <= -61; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.STONE.defaultBlockState());
            for (int y = -60; y <= -50; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
        }
    }
}
