package com.roblocraft.netown;

import com.roblocraft.parts.PhysicsParts;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class NetOwnServer {
    private NetOwnServer() {}

    public static final class Info {

        public volatile boolean relay;

        public volatile boolean simulate;

        public double radius = NetOwn.MIN_RADIUS;

        public boolean overloaded;
        long windowStart;
        int packets, items;
        public long dropped, accepted, rejected;
    }

    private static final Map<UUID, Info> INFO = new ConcurrentHashMap<>();

    public static Info info(ServerPlayer player) { return INFO.get(player.getUUID()); }
    public static Info infoOrNew(ServerPlayer player) { return INFO.computeIfAbsent(player.getUUID(), id -> new Info()); }

    public static void initialize() {
        PayloadTypeRegistry.playC2S().register(NetOwnPayloads.Hello.TYPE, NetOwnPayloads.Hello.CODEC);
        PayloadTypeRegistry.playC2S().register(NetOwnPayloads.ClockPing.TYPE, NetOwnPayloads.ClockPing.CODEC);
        PayloadTypeRegistry.playC2S().register(NetOwnPayloads.SimRadius.TYPE, NetOwnPayloads.SimRadius.CODEC);
        PayloadTypeRegistry.playC2S().register(PartStatePayload.TYPE, PartStatePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(NetOwnPayloads.ClockPong.TYPE, NetOwnPayloads.ClockPong.CODEC);
        PayloadTypeRegistry.playS2C().register(PartStatePayload.TYPE, PartStatePayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(NetOwnPayloads.Hello.TYPE, (payload, context) -> context.server().execute(() -> {
            if (payload.protocol() != NetOwn.PROTOCOL) return;
            var player = context.player();
            var info = infoOrNew(player);
            info.relay = true;
            info.simulate = payload.simulate() && !(context.server().isSingleplayer() && context.server().isSingleplayerOwner(player.getGameProfile()));
            info.radius = NetOwn.MIN_RADIUS;
        }));
        ServerPlayNetworking.registerGlobalReceiver(NetOwnPayloads.ClockPing.TYPE, (payload, context) -> {
            double client = payload.client();
            context.server().execute(() -> {
                if (context.player().connection != null) ServerPlayNetworking.send(context.player(), new NetOwnPayloads.ClockPong(client, NetClock.server()));
            });
        });
        ServerPlayNetworking.registerGlobalReceiver(NetOwnPayloads.SimRadius.TYPE, (payload, context) -> context.server().execute(() -> {
            var info = info(context.player());
            if (info == null || !Float.isFinite(payload.radius())) return;
            double radius = Math.max(NetOwn.MIN_RADIUS, Math.min(NetOwn.MAX_RADIUS, payload.radius()));
            if (radius < info.radius) info.overloaded = true;
            info.radius = radius;
        }));
        ServerPlayNetworking.registerGlobalReceiver(PartStatePayload.TYPE, (payload, context) -> context.server().execute(() -> {
            var player = context.player();
            var info = info(player);
            if (info == null || !info.simulate || player.isRemoved()) return;
            PhysicsParts.manager(player.serverLevel()).ownership().accept(player, info, payload);
        }));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            var player = handler.player;
            INFO.remove(player.getUUID());
            server.execute(() -> PhysicsParts.forEachManager(manager -> manager.ownership().dropPlayer(player)));
        });
    }
}
