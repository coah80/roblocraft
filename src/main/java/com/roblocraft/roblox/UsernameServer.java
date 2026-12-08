package com.roblocraft.roblox;

import com.roblocraft.Roblocraft;
import com.roblocraft.RobloxServer;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class UsernameServer {
    /** R6 avatars are five studs tall; an R15 avatar scales the hitbox and eye height by height/5. */
    public static final float R6_HEIGHT = 5;
    private static final ResourceLocation SCALE = ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "r15_scale");
    private static final Map<UUID, UsernameState.RateLimit> LIMITS = new HashMap<>();
    private static final Map<UUID, Long> RIG_CHANGES = new HashMap<>();

    public static void initialize() {
        PayloadTypeRegistry.playC2S().register(UsernamePayload.TYPE, UsernamePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(UsernamePayload.TYPE, UsernamePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(UsernamePayload.TYPE,
            (payload, context) -> request(context.player(), payload.username(), payload.userId(), payload.rig(), payload.height(), payload.outfit()));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) send(handler.player, payload(player));
            applyScale(handler.player);
            broadcast(handler.player);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            LIMITS.remove(handler.player.getUUID());
            RIG_CHANGES.remove(handler.player.getUUID());
            UsernamePayload removed = new UsernamePayload(handler.player.getUUID(), "", 0);
            for (ServerPlayer viewer : server.getPlayerList().getPlayers()) if (viewer != handler.player) send(viewer, removed);
        });
        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            UsernameState oldState = (UsernameState) oldPlayer;
            ((UsernameState) newPlayer).robloxUsername(oldState.robloxUsername(), oldState.robloxUserId());
            ((UsernameState) newPlayer).robloxRig(oldState.robloxRig(), oldState.robloxHeight());
            ((UsernameState) newPlayer).robloxOutfit(oldState.robloxOutfit(), oldState.robloxNextOutfit());
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            wearNext(newPlayer);
            applyScale(newPlayer);
            broadcast(newPlayer);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { LIMITS.clear(); RIG_CHANGES.clear(); });
    }

    public static boolean request(ServerPlayer player, String username, long userId) {
        UsernameState state = (UsernameState) player;
        return request(player, username, userId, state.robloxRig(), state.robloxHeight());
    }

    /** Applies a client's identity and rig choice; invalid or too-frequent changes get the authoritative state sent back instead. */
    public static boolean request(ServerPlayer player, String username, long userId, int rig, float height) {
        return request(player, username, userId, rig, height, ((UsernameState) player).robloxNextOutfit());
    }

    public static boolean request(ServerPlayer player, String username, long userId, int rig, float height, long next) {
        if (!UsernameState.valid(username)) {
            send(player, payload(player));
            return false;
        }
        UsernameState state = (UsernameState) player;
        long id = username.isEmpty() ? 0 : Math.max(0, userId);
        int newRig = rig == 1 ? 1 : 0;
        float newHeight = newRig == 1 && Float.isFinite(height) ? Math.clamp(height, 2.5f, 12f) : 0;
        boolean rigChanged = state.robloxRig() != newRig || Math.abs(state.robloxHeight() - newHeight) > 1e-3f;
        boolean sameName = state.robloxUsername().equals(username);
        boolean identityChanged = !sameName || state.robloxUserId() != id;
        long outfit = username.isEmpty() ? 0 : Math.max(0, next);
        if (sameName) state.robloxOutfit(state.robloxOutfit(), outfit);
        if (identityChanged && !(sameName && state.robloxUserId() == 0 && id > 0) && !allowChange(player)) {
            send(player, payload(player));
            return false;
        }
        if (rigChanged && !allowRig(player)) {
            send(player, payload(player));
            return false;
        }
        if (!identityChanged && !rigChanged) return true;
        if (!sameName) state.robloxOutfit(0, outfit);
        state.robloxUsername(username, id);
        state.robloxRig(newRig, newHeight);
        applyScale(player);
        broadcast(player);
        if (identityChanged) com.roblocraft.luau.mc.LuauServer.identityChanged(player);
        return true;
    }

    private static boolean allowChange(ServerPlayer player) {
        return LIMITS.computeIfAbsent(player.getUUID(), ignored -> new UsernameState.RateLimit()).accept(System.nanoTime());
    }

    /** Rig toggles are cheap but fan out to every viewer, so cap them at four per second. */
    private static boolean allowRig(ServerPlayer player) {
        long now = System.nanoTime();
        Long last = RIG_CHANGES.get(player.getUUID());
        if (last != null && now - last < 250_000_000L) return false;
        RIG_CHANGES.put(player.getUUID(), now);
        return true;
    }

    /** Sizes the player hitbox and eye height to the chosen R15 avatar through the vanilla scale attribute. */
    public static void applyScale(ServerPlayer player) {
        var attribute = player.getAttribute(Attributes.SCALE);
        if (attribute == null) return;
        UsernameState state = (UsernameState) player;
        var effective=payload(player);
        double amount = effective.rig() == 1 && effective.height() > 0 && RobloxServer.enabled(player) ? Math.clamp(effective.height() / R6_HEIGHT, .5, 2.4) - 1 : 0;
        var existing = attribute.getModifier(SCALE);
        if (Math.abs(amount) < 1e-4) {
            if (existing != null) attribute.removeModifier(SCALE);
            return;
        }
        if (existing != null && Math.abs(existing.amount() - amount) < 1e-6) return;
        attribute.removeModifier(SCALE);
        attribute.addTransientModifier(new AttributeModifier(SCALE, amount, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
    }

    public static void wearNext(ServerPlayer player) {
        UsernameState state = (UsernameState) player;
        state.robloxOutfit(state.robloxNextOutfit(), state.robloxNextOutfit());
    }

    public static UsernamePayload payload(ServerPlayer player) {
        UsernameState state = (UsernameState) player;
        var character=com.roblocraft.luau.mc.LuauServer.characterAvatar(player);
        if(character!=null)return character;
        return new UsernamePayload(player.getUUID(), state.robloxUsername(), state.robloxUserId(), state.robloxRig(), state.robloxHeight(), state.robloxOutfit());
    }

    public static void refreshCharacter(ServerPlayer player) {applyScale(player);broadcast(player);}

    private static void broadcast(ServerPlayer player) {
        if (player.getServer() == null) return;
        UsernamePayload payload = payload(player);
        for (ServerPlayer viewer : player.getServer().getPlayerList().getPlayers()) send(viewer, payload);
        com.roblocraft.roblox.relay.AvatarRelayServer.identityChanged(player);
    }

    private static void send(ServerPlayer player, UsernamePayload payload) {
        if (ServerPlayNetworking.canSend(player, UsernamePayload.TYPE)) ServerPlayNetworking.send(player, payload);
    }
}
