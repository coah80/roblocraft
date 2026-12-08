package com.roblocraft.client.capture;

import com.roblocraft.Roblocraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.level.ServerPlayer;
import java.io.File;
import java.util.function.Consumer;

public abstract class GearCapture {
    protected int ticks, pending;
    public boolean forward() { return false; }
    public boolean jump() { return false; }
    public abstract void tick(Minecraft mc);
    protected String prefix() { return ""; }
    protected static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.execute(() -> { var p = server.getPlayerList().getPlayer(id); if (p != null) action.accept(p); });
    }
    protected void shot(Minecraft mc, String name) {
        pending++;
        var dir = new File(mc.gameDirectory, "screenshots-capture");
        new File(dir, "screenshots").mkdirs();
        Screenshot.grab(dir, prefix() + name + ".png", mc.getMainRenderTarget(), message -> mc.execute(() -> {
            pending--;
            Roblocraft.LOGGER.info("[GearCapture] screenshot={}{} {}", prefix(), name, message.getString());
        }));
    }
    protected static void log(String key, Object value) { Roblocraft.LOGGER.info("[GearCapture] {}={}", key, value); }
    protected boolean finish(Minecraft mc) {
        if (pending > 0) return false;
        Roblocraft.LOGGER.info("[GearCapture] done");
        mc.stop();
        return true;
    }
}
