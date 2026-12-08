package com.roblocraft.admin;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.roblocraft.gear.GearServer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;

public final class KohlsAdmin {
    public static final String GRANT = "kohls_fly";
    public static void initialize() {
        PayloadTypeRegistry.playS2C().register(FlyGrantPayload.TYPE, FlyGrantPayload.CODEC);
        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message,player,params) -> !chat(player,message.signedContent()));
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment) -> {
            var root = Commands.literal("roblocraft");
            for (String command : List.of("fly","unfly","btools","btools2")) root.then(Commands.literal(command)
                .executes(c -> execute(c.getSource().getPlayerOrException(),command, ""))
                .then(Commands.argument("targets",StringArgumentType.greedyString()).executes(c -> execute(c.getSource().getPlayerOrException(),command,StringArgumentType.getString(c,"targets")))));
            dispatcher.register(root);
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity,source) -> { if (entity instanceof ServerPlayer p) unfly(p); });
        ServerPlayerEvents.COPY_FROM.register((old,p,alive) -> { if (alive && old.getTags().contains(GRANT)) { p.addTag(GRANT); p.getAbilities().mayfly = true; } });
        ServerPlayerEvents.AFTER_RESPAWN.register((old,p,alive) -> { if (!alive) unfly(p); else if (p.getTags().contains(GRANT)) { p.getAbilities().mayfly = true; p.onUpdateAbilities(); } });
        ServerPlayConnectionEvents.JOIN.register((handler,sender,server) -> { if (handler.player.getTags().contains(GRANT)) { handler.player.getAbilities().mayfly = true; handler.player.onUpdateAbilities(); } });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (var p : server.getPlayerList().getPlayers()) if (p.isAlive() && p.getTags().contains(GRANT) && !p.getAbilities().mayfly) {
                p.getAbilities().mayfly = true; p.onUpdateAbilities();
            }
        });
    }
    public static boolean chat(ServerPlayer issuer, String message) {
        if (!message.startsWith(":")) return false;
        String[] parts = message.substring(1).trim().split("\\s+",2);
        String command = parts[0].toLowerCase(Locale.ROOT);
        if (!List.of("fly","unfly","btools","btools2").contains(command)) return false;
        execute(issuer,command,parts.length > 1 ? parts[1] : "");
        return true;
    }
    public static int power(ServerPlayer p) {
        for (int level = 4; level > 0; level--) if (p.createCommandSourceStack().hasPermission(level)) return level;
        return 0;
    }
    private static AdminTargets.Target target(ServerPlayer p) { return new AdminTargets.Target(p.getUUID(),p.getGameProfile().getName(),p.getDisplayName().getString(),power(p)); }
    public static int execute(ServerPlayer issuer,String command,String text) {
        var from = target(issuer);
        if (!AdminTargets.allowed(command,from,from)) { issuer.sendSystemMessage(Component.literal("You don't have permission")); return 0; }
        var players = issuer.server.getPlayerList().getPlayers();
        var targets = AdminTargets.parse(text,from,players.stream().map(KohlsAdmin::target).toList(),new Random(issuer.getRandom().nextLong()));
        int count = 0;
        for (var subject : targets) {
            if (!AdminTargets.allowed(command,from,subject)) { issuer.sendSystemMessage(Component.literal("You don't have permission")); continue; }
            var p = issuer.server.getPlayerList().getPlayer(subject.id());
            if (p == null) continue;
            switch (command) {
                case "fly" -> { p.addTag(GRANT); p.getAbilities().mayfly = true; p.getAbilities().flying = true; p.onUpdateAbilities(); reset(p,true); }
                case "unfly" -> unfly(p);
                case "btools" -> GearServer.giveBtools(p);
                case "btools2" -> com.roblocraft.f3x.F3xServer.give(p);
            }
            count++;
        }
        if (count == 0) {
            if (targets.isEmpty()) issuer.sendSystemMessage(Component.literal("No players matched"));
            return 0;
        }
        issuer.sendSystemMessage(Component.literal(command + ": " + count + (count == 1 ? " player" : " players")));
        return count;
    }
    public static void unfly(ServerPlayer p) {
        p.removeTag(GRANT);
        p.getAbilities().flying = false;
        p.getAbilities().mayfly = p.isCreative() || p.isSpectator();
        p.onUpdateAbilities(); reset(p,false);
    }
    private static void reset(ServerPlayer p,boolean granted) { if (ServerPlayNetworking.canSend(p,FlyGrantPayload.TYPE)) ServerPlayNetworking.send(p,new FlyGrantPayload(granted)); }
}
