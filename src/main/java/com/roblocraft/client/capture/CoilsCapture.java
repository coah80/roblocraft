package com.roblocraft.client.capture;

import com.roblocraft.client.RobloxPlayerState;
import com.roblocraft.client.avatar.AvatarConfig;
import com.roblocraft.client.avatar.R15Rig;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.gear.GearClient;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.client.ui.BackpackScreen;
import com.roblocraft.gear.*;
import com.roblocraft.roblox.UsernameState;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

final class CoilsCapture extends GearCapture {
    private boolean hop, run, finishing, savedRig, rigNoted;
    private double baseStart = Double.NaN, baseMax = Double.NaN, coilStart = Double.NaN, coilMax = Double.NaN;
    private double r15BaseStart = Double.NaN, r15BaseMax = Double.NaN, r15CoilStart = Double.NaN, r15CoilMax = Double.NaN;
    private double speedSum, baseSum, r15SpeedSum, r15BaseSum;
    private int speedN, baseN, r15SpeedN, r15BaseN, fuseLast = Integer.MIN_VALUE, r15FuseLast = Integer.MIN_VALUE;
    private final StringBuilder fuseColors = new StringBuilder(), r15FuseColors = new StringBuilder();
    @Override public boolean forward() { return run; }
    @Override public boolean jump() { return hop; }
    @Override public void tick(Minecraft mc) {
        if (finishing) { finish(mc); return; }
        if (mc.player == null || mc.level == null) return;
        hop = ticks == 160 || ticks == 290 || ticks == 1300 || ticks == 1460;
        run = ticks >= 405 && ticks < 455 || ticks >= 495 && ticks < 575 || ticks >= 1568 && ticks < 1618 || ticks >= 1655 && ticks < 1720;
        if (!rigNoted) { rigNoted = true; savedRig = AvatarConfig.r15; if (savedRig) UsernameClient.setRig(false); }
        if (ticks == 1) server(mc, CoilsCapture::platform);
        if (ticks == 40) { face(mc, 0); view(140, 18, 12); select(mc, 0); }
        if (ticks == 55) shot(mc, "hotbar");
        if (ticks == 70) mc.setScreen(new BackpackScreen());
        if (ticks == 85) shot(mc, "backpack");
        if (ticks == 95) { mc.setScreen(null); select(mc, 0); face(mc, 0); view(140, 12, 8); }
        if (ticks == 120) shot(mc, "r6-gravity-hold");
        if (ticks == 140) select(mc, 8);
        if (ticks == 160) { baseStart = body(); baseMax = baseStart; }
        if (ticks > 160 && ticks <= 250) baseMax = higher(baseMax, body());
        if (ticks == 250) { log("r6_jump_studs", baseMax - baseStart); log("r6_feet", mc.player.getY()); }
        if (ticks == 260) { select(mc, 0); face(mc, 0); view(140, 18, 16); }
        if (ticks == 290) { coilStart = body(); coilMax = coilStart; }
        if (ticks > 290 && ticks <= 400) coilMax = higher(coilMax, body());
        if (ticks == 315) shot(mc, "r6-gravity-apex");
        if (ticks == 400) { log("r6_coil_jump_studs", coilMax - coilStart); log("r6_jump_ratio", (coilMax - coilStart) / (baseMax - baseStart)); }
        if (ticks == 402) { face(mc, 0); view(0, 12, 10); }
        if (ticks > 425 && ticks <= 455) { double s = speed(); if (!Double.isNaN(s)) { baseSum += s; baseN++; } }
        if (ticks == 458) log("r6_base_studs", baseN == 0 ? Double.NaN : baseSum / baseN);
        if (ticks == 465) { select(mc, 1); face(mc, 0); view(140, 12, 8); }
        if (ticks == 485) shot(mc, "r6-speed-hold");
        if (ticks == 490) { face(mc, 0); view(0, 12, 10); }
        if (ticks > 515 && ticks <= 575) { double s = speed(); if (!Double.isNaN(s)) { speedSum += s; speedN++; } }
        if (ticks == 545) log("r6_smoke_particles", com.roblocraft.client.fx.FxSystem.counts());
        if (ticks == 548) view(0, 12, 10);
        if (ticks == 555) shot(mc, "r6-speed-run");
        if (ticks == 560) { mc.options.hideGui = true; view(90, 8, 9); }
        if (ticks == 568) { shot(mc, "r6-speed-smoke"); log("r6_smoke_after", com.roblocraft.client.fx.FxSystem.counts()); }
        if (ticks == 572) mc.options.hideGui = false;
        if (ticks == 576) log("r6_run_studs", speedN == 0 ? Double.NaN : speedSum / speedN);
        if (ticks == 590) server(mc, p -> { p.teleportTo(0.5, -60, 0.5); p.setDeltaMovement(Vec3.ZERO); });
        if (ticks == 610) { select(mc, 2); face(mc, 0); view(0, 14, 9); }
        if (ticks == 630) { GearClient.pick(1); GearClient.click(); }
        if (ticks == 650) server(mc, p -> plantView(p, "fuse-victim"));
        if (ticks == 655) { face(mc, 0); view(0, 14, 9); }
        if (ticks >= 630 && ticks <= 770) noteFuse(mc, false);
        if (ticks == 690) { shot(mc, "r6-fuse"); logFuse(mc, "r6_fuse_rest"); }
        if (ticks == 745) { shot(mc, "r6-fuse-boom"); logFuse(mc, "r6_fuse_boom"); }
        if (ticks == 770) { log("r6_fuse_colors", fuseColors); server(mc, p -> logVictim(p, "r6_victim")); }
        if (ticks == 790) server(mc, p -> { p.teleportTo(0.5, -60, 30.5); p.setDeltaMovement(Vec3.ZERO); });
        if (ticks == 810) { select(mc, 3); face(mc, 0); view(150, 3, 40); }
        if (ticks == 830) { GearClient.pick(1); GearClient.click(); }
        if (ticks == 870) { shot(mc, "r6-dance"); log("r6_disco", balls(mc)); }
        if (ticks == 1140) log("r6_disco_timeout", balls(mc));
        if (ticks == 1160) { GearClient.pick(1); GearClient.click(); }
        if (ticks == 1200) { shot(mc, "r6-dance-again"); log("r6_disco_again", balls(mc)); }
        if (ticks == 1220) select(mc, 8);
        if (ticks == 1245) { shot(mc, "r6-dance-off"); log("r6_disco_off", balls(mc)); }
        if (ticks == 1260) {
            UsernameClient.setRig(true);
            server(mc, p -> { if (p instanceof UsernameState named) named.robloxRig(1, R15Rig.DEFAULT.height); });
            face(mc, 0); view(140, 18, 16);
        }
        if (ticks == 1280) select(mc, 8);
        if (ticks == 1300) { r15BaseStart = body(); r15BaseMax = r15BaseStart; }
        if (ticks > 1300 && ticks <= 1400) r15BaseMax = higher(r15BaseMax, body());
        if (ticks == 1400) log("r15_jump_studs", r15BaseMax - r15BaseStart);
        if (ticks == 1420) { select(mc, 0); face(mc, 0); view(140, 18, 16); }
        if (ticks == 1460) { r15CoilStart = body(); r15CoilMax = r15CoilStart; }
        if (ticks > 1460 && ticks <= 1560) r15CoilMax = higher(r15CoilMax, body());
        if (ticks == 1485) shot(mc, "r15-gravity-apex");
        if (ticks == 1560) { log("r15_coil_jump_studs", r15CoilMax - r15CoilStart); log("r15_jump_ratio", (r15CoilMax - r15CoilStart) / (r15BaseMax - r15BaseStart)); }
        if (ticks == 1562) { face(mc, 0); view(0, 12, 10); }
        if (ticks > 1588 && ticks <= 1618) { double s = speed(); if (!Double.isNaN(s)) { r15BaseSum += s; r15BaseN++; } }
        if (ticks == 1622) log("r15_base_studs", r15BaseN == 0 ? Double.NaN : r15BaseSum / r15BaseN);
        if (ticks == 1630) { select(mc, 1); face(mc, 0); view(0, 12, 10); }
        if (ticks > 1675 && ticks <= 1720) { double s = speed(); if (!Double.isNaN(s)) { r15SpeedSum += s; r15SpeedN++; } }
        if (ticks == 1690) log("r15_smoke_particles", com.roblocraft.client.fx.FxSystem.counts());
        if (ticks == 1694) view(0, 12, 10);
        if (ticks == 1698) shot(mc, "r15-speed-run");
        if (ticks == 1702) { mc.options.hideGui = true; view(90, 8, 9); }
        if (ticks == 1710) { shot(mc, "r15-speed-smoke"); log("r15_smoke_after", com.roblocraft.client.fx.FxSystem.counts()); }
        if (ticks == 1714) mc.options.hideGui = false;
        if (ticks == 1722) log("r15_run_studs", r15SpeedN == 0 ? Double.NaN : r15SpeedSum / r15SpeedN);
        if (ticks == 1730) server(mc, p -> { p.teleportTo(0.5, -60, 100.5); p.setDeltaMovement(Vec3.ZERO); });
        if (ticks == 1760) { select(mc, 2); face(mc, 0); view(0, 14, 9); }
        if (ticks == 1780) { GearClient.pick(1); GearClient.click(); }
        if (ticks == 1800) server(mc, p -> plantView(p, "fuse-victim-r15"));
        if (ticks == 1805) { face(mc, 0); view(0, 14, 9); }
        if (ticks >= 1780 && ticks <= 1920) noteFuse(mc, true);
        if (ticks == 1840) { shot(mc, "r15-fuse"); logFuse(mc, "r15_fuse_rest"); }
        if (ticks == 1895) { shot(mc, "r15-fuse-boom"); logFuse(mc, "r15_fuse_boom"); }
        if (ticks == 1920) { log("r15_fuse_colors", r15FuseColors); server(mc, p -> logVictim(p, "r15_victim")); }
        if (ticks == 1940) server(mc, p -> { p.teleportTo(0.5, -60, 125.5); p.setDeltaMovement(Vec3.ZERO); });
        if (ticks == 1960) { select(mc, 3); face(mc, 0); view(150, 3, 40); }
        if (ticks == 1980) { GearClient.pick(1); GearClient.click(); }
        if (ticks == 2020) { shot(mc, "r15-dance"); log("r15_disco", balls(mc)); }
        if (ticks == 2060) select(mc, 8);
        if (ticks == 2075) log("r15_disco_off", balls(mc));
        if (ticks == 2080) {
            UsernameClient.setRig(savedRig);
            server(mc, p -> { if (p instanceof UsernameState named) named.robloxRig(savedRig ? 1 : 0, savedRig ? R15Rig.DEFAULT.height : 0); });
        }
        if (ticks == 2100) { finishing = true; finish(mc); }
    }
    private void noteFuse(Minecraft mc, boolean r15) {
        var bombs = mc.level.getEntities(GearServer.PROJECTILE, mc.player.getBoundingBox().inflate(64), e -> e.kind() == GearKind.FUSE_BOMB && !e.isRemoved());
        if (bombs.isEmpty()) return;
        int color = bombs.get(bombs.size() - 1).color();
        if (r15) { if (color == r15FuseLast) return; r15FuseLast = color; if (!r15FuseColors.isEmpty()) r15FuseColors.append(','); r15FuseColors.append(Integer.toHexString(color)); }
        else { if (color == fuseLast) return; fuseLast = color; if (!fuseColors.isEmpty()) fuseColors.append(','); fuseColors.append(Integer.toHexString(color)); }
    }
    private static void platform(ServerPlayer player) {
        var level = player.serverLevel();
        var pos = new BlockPos.MutableBlockPos();
        for (int x = -12; x <= 12; x++) for (int z = -16; z <= 140; z++) {
            pos.set(x, -61, z); level.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
            for (int y = -60; y <= -36; y++) { pos.set(x, y, z); level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()); }
        }
        level.setDayTime(6000);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        give(player, 0, GearKind.GRAVITY_COIL); give(player, 1, GearKind.SPEED_COIL); give(player, 2, GearKind.FUSE_BOMB); give(player, 3, GearKind.DANCE_POTION);
        give(player, 9, GearKind.GRAVITY_COIL); give(player, 10, GearKind.SPEED_COIL); give(player, 11, GearKind.FUSE_BOMB); give(player, 12, GearKind.DANCE_POTION);
        player.getInventory().selected = 0;
        player.teleportTo(0.5, -60, 0.5);
        player.setDeltaMovement(Vec3.ZERO);
        player.setYRot(0); player.setXRot(0);
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        if (player instanceof UsernameState named) named.robloxRig(0, 0);
    }
    private static void give(ServerPlayer player, int slot, GearKind kind) { player.getInventory().setItem(slot, new ItemStack(GearServer.ITEMS.get(kind))); }
    private static void plantView(ServerPlayer player, String name) {
        var bombs = player.serverLevel().getEntitiesOfClass(GearProjectile.class, player.getBoundingBox().inflate(32), e -> e.kind() == GearKind.FUSE_BOMB && !e.isRemoved());
        if (bombs.isEmpty()) { log(name, "missing"); return; }
        var bomb = bombs.get(bombs.size() - 1);
        var pig = new Pig(EntityType.PIG, player.serverLevel());
        pig.moveTo(bomb.getX(), -60, bomb.getZ(), 0, 0);
        pig.setCustomName(net.minecraft.network.chat.Component.literal(name));
        pig.setCustomNameVisible(true);
        pig.setNoAi(true);
        player.serverLevel().addFreshEntity(pig);
        player.teleportTo(bomb.getX(), -60, bomb.getZ() - 6);
        player.setDeltaMovement(Vec3.ZERO);
        player.setYRot(0); player.setXRot(0);
    }
    private static void logVictim(ServerPlayer player, String key) {
        int alive = 0, dead = 0;
        for (var pig : player.serverLevel().getEntitiesOfClass(Pig.class, player.getBoundingBox().inflate(64), e -> e.hasCustomName())) {
            if (pig.isAlive() && pig.getHealth() > 0) alive++; else dead++;
        }
        log(key, "alive=" + alive + " dead=" + dead);
    }
    private static void logFuse(Minecraft mc, String key) {
        var bombs = mc.level.getEntities(GearServer.PROJECTILE, mc.player.getBoundingBox().inflate(64), e -> e.kind() == GearKind.FUSE_BOMB && !e.isRemoved());
        if (bombs.isEmpty()) { log(key, "missing"); return; }
        var bomb = bombs.get(bombs.size() - 1);
        var v = bomb.getDeltaMovement();
        log(key, "speed=" + (Math.hypot(v.x, v.z) * 20 / GearMath.STUD) + " y=" + bomb.getY() + " hidden=" + bomb.hidden());
    }
    private static String balls(Minecraft mc) {
        var list = mc.level.getEntities(DiscoBall.TYPE, mc.player.getBoundingBox().inflate(32), e -> !e.isRemoved());
        if (list.isEmpty()) return "0";
        var ball = list.get(list.size() - 1);
        return list.size() + " heightStuds=" + ((ball.getY() - mc.player.getY()) / GearMath.STUD);
    }
    private static double body() {
        var mc = Minecraft.getInstance();
        if (mc.player == null || !RobloxPlayerState.INSTANCE.controls(mc.player)) return Double.NaN;
        return RobloxPlayerState.INSTANCE.getController().humanoid().body.y();
    }
    private static double speed() {
        var mc = Minecraft.getInstance();
        if (mc.player == null || !RobloxPlayerState.INSTANCE.controls(mc.player)) return Double.NaN;
        return RobloxPlayerState.INSTANCE.getController().getSpeed();
    }
    private static double higher(double max, double sample) { return Double.isNaN(sample) ? max : Double.isNaN(max) ? sample : Math.max(max, sample); }
    private void select(Minecraft mc, int slot) {
        mc.player.getInventory().selected = slot;
        mc.player.connection.send(new ServerboundSetCarriedItemPacket(slot));
        server(mc, p -> p.getInventory().selected = slot);
    }
    private static void face(Minecraft mc, float yaw) { mc.player.setYRot(yaw); mc.player.setXRot(0); mc.player.yBodyRot = yaw; mc.player.yHeadRot = yaw; }
    private static void view(float yaw, float pitch, double distance) { RobloxCamera.INSTANCE.setView(yaw, pitch, distance); }
}
