package com.roblocraft.gear.impl;

import com.roblocraft.client.avatar.R15Rig;
import com.roblocraft.gear.*;
import com.roblocraft.roblox.UsernameState;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.*;

public final class DancePotionGear extends GearBehavior {
    private static final class Session {
        int ticket, danceTicket;
        long enableAt, danceUntil;
        boolean enabled = true, dancing;
        DiscoBall ball;
    }
    private final Map<UUID, Session> sessions = new HashMap<>();
    public DancePotionGear() { super(GearKind.DANCE_POTION); }
    @Override public void register() {
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.playS2C().register(DancePayload.TYPE, DancePayload.CODEC);
        if (DiscoBall.TYPE == null) throw new IllegalStateException("disco ball");
    }
    @Override public Matrix4f grip(boolean alt) { return new Matrix4f(1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,.2f,1); }
    @Override public boolean activate(ServerPlayer player, GearServer.State state, GearActivatePayload payload, Vec3 target, Vec3 direction) {
        var session = session(player);
        if (!session.enabled || !player.isAlive()) return false;
        session.enabled = false;
        session.ticket++;
        session.danceTicket = session.ticket;
        long now = player.serverLevel().getGameTime();
        session.enableAt = now + 300;
        session.danceUntil = now + 300;
        session.dancing = true;
        session.ball = ball(player);
        tell(player, true);
        return true;
    }
    @Override public void equipped(ServerPlayer player, GearServer.State state) {
        var session = session(player);
        session.ticket++;
        session.enabled = true;
        GearServer.sound(player.serverLevel(), player.position(), "dance_potion_27809960", .5f, 1);
    }
    @Override public void unequipped(ServerPlayer player, GearServer.State state) { stop(player); }
    @Override public void tick(ServerPlayer player, GearServer.State state, boolean held) {
        var session = sessions.get(player.getUUID());
        if (session == null) return;
        long now = player.serverLevel().getGameTime();
        if (session.dancing && (!player.isAlive() || now >= session.danceUntil)) stop(player);
        if (!session.enabled && session.ticket == session.danceTicket && now >= session.enableAt) session.enabled = true;
    }
    @Override public void reset(ServerPlayer player, GearServer.State state) {
        stop(player);
        if (player.hasDisconnected()) sessions.remove(player.getUUID());
    }
    private Session session(ServerPlayer player) { return sessions.computeIfAbsent(player.getUUID(), id -> new Session()); }
    private void stop(ServerPlayer player) {
        var session = sessions.get(player.getUUID());
        if (session == null || !session.dancing) return;
        session.dancing = false;
        if (session.ball != null) { session.ball.discard(); session.ball = null; }
        tell(player, false);
    }
    private static void tell(ServerPlayer player, boolean on) {
        CustomPacketPayload payload = new DancePayload(player.getId(), on);
        if (ServerPlayNetworking.canSend(player, DancePayload.TYPE)) ServerPlayNetworking.send(player, payload);
        for (var viewer : PlayerLookup.tracking(player)) if (ServerPlayNetworking.canSend(viewer, DancePayload.TYPE)) ServerPlayNetworking.send(viewer, payload);
    }
    private static DiscoBall ball(ServerPlayer player) {
        float characterScale = 1, torso = 3, heightScale = 1;
        if (player instanceof UsernameState named && named.robloxRig() == 1) {
            heightScale = named.robloxHeight() > 0 ? named.robloxHeight() / 5f : 1f;
            characterScale = R15Rig.defaultSize(R15Rig.UPPER_TORSO)[1] * heightScale / 2f;
            torso = R15Rig.DEFAULT.pose(Map.of())[R15Rig.UPPER_TORSO].m31() * heightScale;
        }
        double x = player.getX(), z = player.getZ(), feet = player.getY();
        Vec3 start = new Vec3(x, feet + (torso + 5 * characterScale) * GearMath.STUD, z);
        Vec3 goal = new Vec3(x, feet + (torso + 15 * characterScale) * GearMath.STUD, z);
        if (!player.serverLevel().hasChunkAt(BlockPos.containing(start)) || !player.serverLevel().isPositionEntityTicking(BlockPos.containing(start))) return null;
        DiscoBall ball = new DiscoBall(DiscoBall.TYPE, player.serverLevel());
        ball.setPos(start);
        ball.launch(goal, 4 * characterScale, player.getId());
        player.serverLevel().addFreshEntity(ball);
        return ball;
    }
}
