package com.roblocraft;

import com.roblocraft.humanoid.RobloxConstants;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

public final class RobloxServer {
    private static final Set<UUID> VANILLA = ConcurrentHashMap.newKeySet();
    private static final java.util.Map<UUID, Boolean> REMOTE = new ConcurrentHashMap<>();
    private static final java.util.Map<UUID, Long> LAST_SWITCH = new ConcurrentHashMap<>();
    private static final java.util.Map<UUID, float[]> HUNGER = new ConcurrentHashMap<>();
    private static final java.util.Map<UUID, Boolean> PENDING = new ConcurrentHashMap<>();
    private static final long SWITCH_INTERVAL_NANOS = 250_000_000L;
    private static ModeStore store;
    private static final ResourceLocation STEP = ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "step_height");
    private static final ResourceLocation BLOCK_REACH = ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "block_reach");
    private static final ResourceLocation ENTITY_REACH = ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "entity_reach");
    public static final double CURSOR_BLOCK_REACH = 10;
    /** The client's own Roblox-mode toggle (F8). */
    public static boolean clientEnabled = true;
    /** Whether the server this client is connected to runs Roblocraft (it registered our payload channels at join); false puts the client in offline-only mode, where nothing the server's rules would reject is done. */
    public static boolean clientServerFeatures = true;
    public static boolean serverPresent() { return clientServerFeatures; }
    public static boolean enabled(Player player) {
        if (!player.level().isClientSide) return !VANILLA.contains(player.getUUID());
        if (!clientServerFeatures) return false;
        return player.isLocalPlayer() ? clientEnabled : REMOTE.getOrDefault(player.getUUID(), true);
    }
    public static boolean visual(Player player) {
        if (!player.level().isClientSide) return enabled(player);
        if (player.isLocalPlayer()) return clientEnabled;
        return clientServerFeatures && REMOTE.getOrDefault(player.getUUID(), true);
    }
    public static java.util.function.Consumer<UUID> modeChanged;
    public static void remote(UUID id, boolean roblox) {
        Boolean old = REMOTE.put(id, roblox);
        if (modeChanged != null && (old == null || old != roblox)) modeChanged.accept(id);
    }
    public static Boolean remoteMode(UUID id) { return REMOTE.get(id); }
    public static void clearRemote() { REMOTE.clear(); }
    public static void setMode(Player player, boolean enabled) {
        boolean changed = enabled == VANILLA.contains(player.getUUID());
        if (enabled) VANILLA.remove(player.getUUID()); else VANILLA.add(player.getUUID());
        if (store != null) store.set(player.getUUID(), enabled);
        applyStep(player, enabled);
        RobloxHealth.apply(player, enabled);
        if (!enabled) { ((EquipState) player).robloxUnequipped(false); com.roblocraft.avatar.AvatarServer.forget(player.getUUID()); }
        if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
            com.roblocraft.gear.impl.FoodSpeed.apply(sp);
            com.roblocraft.roblox.UsernameServer.applyScale(sp);
            if (!enabled) VanillaModeHandoff.resolve(sp);
            if (changed) {
                swapHunger(sp, enabled);
                sp.resetFallDistance();
                broadcast(sp);
            }
        }
    }
    private static void swapHunger(net.minecraft.server.level.ServerPlayer player, boolean roblox) {
        var food = player.getFoodData();
        if (roblox) { HUNGER.put(player.getUUID(), new float[]{food.getFoodLevel(), food.getSaturationLevel(), food.getExhaustionLevel()}); return; }
        float[] saved = HUNGER.remove(player.getUUID());
        food.setFoodLevel(saved == null ? 20 : (int) saved[0]);
        food.setSaturation(saved == null ? Math.min(food.getSaturationLevel(), 5f) : saved[1]);
        food.setExhaustion(saved == null ? 0 : saved[2]);
    }
    private static void loadStore(net.minecraft.server.MinecraftServer server) {
        store = server.overworld().getDataStorage().computeIfAbsent(ModeStore.FACTORY, ModeStore.NAME);
        VANILLA.clear();
        VANILLA.addAll(store.minecraft());
    }
    private static boolean applyRequested(net.minecraft.server.level.ServerPlayer player, boolean roblox, long now) {
        Long last = LAST_SWITCH.get(player.getUUID());
        if (last != null && now - last < SWITCH_INTERVAL_NANOS) return false;
        LAST_SWITCH.put(player.getUUID(), now);
        setMode(player, roblox);
        return true;
    }
    private static void send(net.minecraft.server.level.ServerPlayer to, ModeSyncPayload payload) {
        if (to.connection != null && ServerPlayNetworking.canSend(to, ModeSyncPayload.TYPE)) ServerPlayNetworking.send(to, payload);
    }
    private static void broadcast(net.minecraft.server.level.ServerPlayer subject) {
        var server = subject.getServer();
        if (server == null) return;
        var payload = new ModeSyncPayload(subject.getUUID(), enabled(subject));
        for (var viewer : server.getPlayerList().getPlayers()) send(viewer, payload);
        if (!server.getPlayerList().getPlayers().contains(subject)) send(subject, payload);
    }
    public static void applyStep(Player player, boolean enabled) {
        if (player.level().isClientSide) enabled &= clientServerFeatures;
        var reach = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
        if (reach != null) {
            var modifier = reach.getModifier(BLOCK_REACH);
            double amount = CURSOR_BLOCK_REACH - (reach.getValue() - (modifier == null ? 0 : modifier.amount()));
            if (enabled && (modifier == null || modifier.amount() != amount)) {
                reach.removeModifier(BLOCK_REACH);
                reach.addTransientModifier(new AttributeModifier(BLOCK_REACH, amount, AttributeModifier.Operation.ADD_VALUE));
            } else if (!enabled && modifier != null) reach.removeModifier(BLOCK_REACH);
        }
        var entityReach = player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE);
        if (entityReach != null) {
            var modifier = entityReach.getModifier(ENTITY_REACH);
            double amount = CURSOR_BLOCK_REACH - (entityReach.getValue() - (modifier == null ? 0 : modifier.amount()));
            if (enabled && (modifier == null || modifier.amount() != amount)) {
                entityReach.removeModifier(ENTITY_REACH);
                entityReach.addTransientModifier(new AttributeModifier(ENTITY_REACH, amount, AttributeModifier.Operation.ADD_VALUE));
            } else if (!enabled && modifier != null) entityReach.removeModifier(ENTITY_REACH);
        }
        var attribute = player.getAttribute(Attributes.STEP_HEIGHT);
        if (attribute == null) return;
        var existing = attribute.getModifier(STEP);
        double amount = RobloxConstants.STEP_HEIGHT * RobloxConstants.STUD - attribute.getBaseValue();
        if (enabled && existing != null && Math.abs(existing.amount() - amount) < 1e-9 || !enabled && existing == null) return;
        attribute.removeModifier(STEP);
        if (enabled) attribute.addTransientModifier(new AttributeModifier(STEP, amount, AttributeModifier.Operation.ADD_VALUE));
    }
    public static void initialize() {
        PayloadTypeRegistry.playC2S().register(EquipStatePayload.TYPE, EquipStatePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(EquipStatePayload.TYPE, (payload, context) -> {
            var player = context.player();
            ((EquipState)player).robloxUnequipped(payload.unequipped() && enabled(player) && player.isAlive() && !player.isSpectator());
        });
        net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> ((EquipState)player).robloxUnequipped(false));
        PayloadTypeRegistry.playC2S().register(ModePayload.TYPE, ModePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(ModeSyncPayload.TYPE, ModeSyncPayload.CODEC);
        ServerLifecycleEvents.SERVER_STARTED.register(RobloxServer::loadStore);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { store = null; VANILLA.clear(); LAST_SWITCH.clear(); PENDING.clear(); HUNGER.clear(); });
        ServerPlayNetworking.registerGlobalReceiver(ModePayload.TYPE, (payload, context) -> context.server().execute(() -> {
            var player = context.player();
            if (enabled(player) == payload.enabled()) { PENDING.remove(player.getUUID()); return; }
            if (!applyRequested(player, payload.enabled(), System.nanoTime())) PENDING.put(player.getUUID(), payload.enabled());
            else PENDING.remove(player.getUUID());
        }));
        PayloadTypeRegistry.playS2C().register(HungerRulePayload.TYPE, HungerRulePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(DebrisRulePayload.TYPE, DebrisRulePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(DoomspireRulePayload.TYPE, DoomspireRulePayload.CODEC);
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(net.minecraft.commands.Commands.literal("roblocraft").then(net.minecraft.commands.Commands.literal("doomspire").requires(source -> source.hasPermission(2))
            .executes(c -> { boolean on=DoomspireRule.get(c.getSource().getServer()); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Doomspire tools is " + (on ? "on" : "off")), false); return on ? 1 : 0; })
            .then(net.minecraft.commands.Commands.literal("on").executes(c -> { DoomspireRule.set(c.getSource().getServer(), true); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Doomspire tools turned on"), true); return 1; }))
            .then(net.minecraft.commands.Commands.literal("off").executes(c -> { DoomspireRule.set(c.getSource().getServer(), false); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Doomspire tools turned off"), true); return 1; })))));
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(net.minecraft.commands.Commands.literal("roblocraft").then(net.minecraft.commands.Commands.literal("debris").requires(source -> source.hasPermission(2))
            .executes(c -> { boolean on=DebrisRule.get(c.getSource().getServer()); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Debris despawn is " + (on ? "on" : "off")), false); return on ? 1 : 0; })
            .then(net.minecraft.commands.Commands.literal("on").executes(c -> { DebrisRule.set(c.getSource().getServer(), true); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Debris despawn turned on"), true); return 1; }))
            .then(net.minecraft.commands.Commands.literal("off").executes(c -> { DebrisRule.set(c.getSource().getServer(), false); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Debris despawn turned off"), true); return 1; })))));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(server -> HungerRule.load());
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(net.minecraft.commands.Commands.literal("roblocraft").then(net.minecraft.commands.Commands.literal("hunger").requires(source -> source.hasPermission(2))
            .executes(c -> { c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Hunger is " + (HungerRule.get() ? "on" : "off")), false); return HungerRule.get() ? 1 : 0; })
            .then(net.minecraft.commands.Commands.literal("on").executes(c -> { HungerRule.set(c.getSource().getServer(), true); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Hunger turned on"), true); return 1; }))
            .then(net.minecraft.commands.Commands.literal("off").executes(c -> { HungerRule.set(c.getSource().getServer(), false); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal("Hunger turned off"), true); return 1; })))));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (store == null) loadStore(server);
            applyStep(handler.player, enabled(handler.player));
            RobloxHealth.join(handler.player);
            if (!enabled(handler.player)) VanillaModeHandoff.resolve(handler.player);
            for (var other : server.getPlayerList().getPlayers()) if (other != handler.player) send(handler.player, new ModeSyncPayload(other.getUUID(), enabled(other)));
            send(handler.player, new ModeSyncPayload(handler.player.getUUID(), enabled(handler.player)));
            broadcast(handler.player);
            HungerRule.send(handler.player);
            DebrisRule.send(handler.player);
            DoomspireRule.send(handler.player);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> { LAST_SWITCH.remove(handler.player.getUUID()); PENDING.remove(handler.player.getUUID()); });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            ((EquipState)newPlayer).robloxUnequipped(false);
            applyStep(newPlayer, enabled(newPlayer));
            RobloxHealth.apply(newPlayer, enabled(newPlayer));
            if (alive) newPlayer.setHealth(oldPlayer.getHealth());
            if (!enabled(newPlayer)) VanillaModeHandoff.resolve(newPlayer);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!PENDING.isEmpty()) for (var player : server.getPlayerList().getPlayers()) {
                Boolean wanted = PENDING.get(player.getUUID());
                if (wanted != null && (enabled(player) == wanted || applyRequested(player, wanted, System.nanoTime()))) PENDING.remove(player.getUUID());
            }
            for (var player : server.getPlayerList().getPlayers()) {
                applyStep(player, enabled(player) && !player.isSpectator() && !player.isFallFlying());
                RobloxHealth.apply(player, enabled(player));
                if (player.tickCount % 20 == 0 && enabled(player)) RobloxHealth.regen(player);
            }
        });
    }
}
