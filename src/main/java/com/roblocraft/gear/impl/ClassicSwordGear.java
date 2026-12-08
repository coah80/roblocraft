package com.roblocraft.gear.impl;

import com.roblocraft.Roblocraft;
import com.roblocraft.gear.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public abstract class ClassicSwordGear extends GearBehavior {
    public static final ArrayDeque<String> TRACE = new ArrayDeque<>();
    public final double baseDamage, slashDamage, lungeDamage;
    public final int lungeWindow;
    public final float gripStuds;
    public final double bladeX, bladeY, bladeZ;
    public final double hopVelocity, hopMaxForce, handleMass;
    public final int hopTicks;
    private final Map<UUID, Swing> swings = new HashMap<>();

    protected static UUID instanceId(ServerPlayer player, int slot) {
        return GearInstanceIds.id(player.getInventory().getItem(slot));
    }

    protected ClassicSwordGear(GearKind kind, double baseDamage, double slashDamage, double lungeDamage, int lungeWindow, float gripStuds, double bladeX, double bladeY, double bladeZ, double hopVelocity, double hopMaxForce, int hopTicks, double handleMass) {
        super(kind);
        this.baseDamage = baseDamage;
        this.slashDamage = slashDamage;
        this.lungeDamage = lungeDamage;
        this.lungeWindow = lungeWindow;
        this.gripStuds = gripStuds;
        this.bladeX = bladeX;
        this.bladeY = bladeY;
        this.bladeZ = bladeZ;
        this.hopVelocity = hopVelocity;
        this.hopMaxForce = hopMaxForce;
        this.hopTicks = hopTicks;
        this.handleMass = handleMass;
    }

    public static boolean family(GearKind kind) {
        return kind == GearKind.DARKHEART || kind == GearKind.ILLUMINA || kind == GearKind.VENOMSHANK;
    }

    public static void trace(String line) {
        Roblocraft.LOGGER.info("[GearCapture] {}", line);
        synchronized (TRACE) {
            TRACE.add(line);
            while (TRACE.size() > 80) TRACE.removeFirst();
        }
    }

    protected Swing swing(ServerPlayer player) {
        return swings.computeIfAbsent(instanceId(player, player.getInventory().selected), id -> {
            Swing sw = new Swing(baseDamage);
            sw.owner = player.getUUID();
            return sw;
        });
    }
    protected double lungePower(ServerPlayer player) { return lungeDamage; }
    protected void hop(ServerPlayer player) {
        var velocity = player.getDeltaMovement();
        player.setDeltaMovement(velocity.x * .5, hopVelocity * GearMath.STUD / 20, velocity.z * .5);
        player.hurtMarked = true;
    }
    protected void onHit(ServerPlayer owner, LivingEntity target, double roblox) {}
    protected void onKill(ServerPlayer owner, LivingEntity target) {}

    @Override public Matrix4f grip(boolean alt) {
        return alt ? grip(0, -1, 0, -1, 0, 0, 0, 0, -1) : grip(0, 1, 0, 0, 0, 1, 1, 0, 0);
    }

    private Matrix4f grip(float rx, float ry, float rz, float ux, float uy, float uz, float fx, float fy, float fz) {
        return new Matrix4f(rx, ry, rz, 0, ux, uy, uz, 0, fx, fy, fz, 0, 0, 0, gripStuds, 1);
    }

    @Override public boolean activate(ServerPlayer player, GearServer.State state, GearActivatePayload payload, Vec3 target, Vec3 direction) {
        if (!player.isAlive()) return false;
        Swing sw = swing(player);
        long now = player.serverLevel().getGameTime();
        boolean lunge = sw.lastAttack >= 0 && now - sw.lastAttack < lungeWindow;
        sw.lastAttack = now;
        state.animator.playToolAnim(lunge ? "Lunge" : "Slash");
        state.swing = lunge ? 2 : 1;
        GearServer.sound(player.serverLevel(), player.position(), kind.id + (lunge ? "_12222208" : "_12222216"), lunge ? .6f : .7f, 1);
        if (lunge) {
            sw.lunge = now;
            sw.damage = lungePower(player);
            sw.lockUntil = now + 20;
            state.lunge = now;
            state.ready[kind.ordinal()] = sw.lockUntil;
            trace(kind.id + " lunge roblox=" + sw.damage + " window=" + lungeWindow + " hopVelocity=" + hopVelocity + " hopMaxForce=" + hopMaxForce + " hopTicks=" + hopTicks);
        } else {
            sw.damage = baseDamage;
            trace(kind.id + " slash assigned=" + slashDamage + " touch=" + baseDamage);
        }
        return true;
    }

    @Override public void equipped(ServerPlayer player, GearServer.State state) {
        Swing sw = swing(player);
        sw.damage = baseDamage;
        GearServer.sound(player.serverLevel(), player.position(), kind.id + "_12222225", 1, 1);
    }

    @Override public void unequipped(ServerPlayer player, GearServer.State state) {
        for (Swing sw : swings.values()) {
            if (!sw.owner.equals(player.getUUID())) continue;
            sw.previous = null;
            sw.touches.clear();
        }
    }

    @Override public void reset(ServerPlayer player, GearServer.State state) {
        swings.entrySet().removeIf(e -> e.getValue().owner.equals(player.getUUID()));
    }

    @Override public void prepareActivate(ServerPlayer player, GearServer.State state, long now) {
        holdReady(player, state, now);
    }

    private void holdReady(ServerPlayer player, GearServer.State state, long now) {
        Swing sw = swings.get(instanceId(player, player.getInventory().selected));
        state.ready[kind.ordinal()] = sw != null && sw.lockUntil > now ? sw.lockUntil : now;
    }

    @Override public void tick(ServerPlayer player, GearServer.State state, boolean held) {
        if (held) holdReady(player, state, player.serverLevel().getGameTime());
        Swing sw = swings.get(instanceId(player, player.getInventory().selected));
        if (sw == null) return;
        var level = player.serverLevel();
        long now = level.getGameTime();
        if (!held || !player.isAlive() || player.isSpectator()) {
            sw.previous = null;
            sw.touches.clear();
            if (!player.isAlive()) { sw.lastAttack = -100; sw.lunge = -100; sw.damage = baseDamage; }
            return;
        }
        if (now >= sw.lunge + 20) sw.damage = baseDamage;
        if (now < sw.lunge + hopTicks && !com.roblocraft.RobloxServer.enabled(player)) hop(player);
        boolean out = now >= sw.lunge + 5 && now < sw.lunge + 20;
        Matrix4f blade = GearServer.swordTransform(player, kind, out);
        Set<Integer> touches = new HashSet<>();
        boolean continuous = sw.previous != null && sw.bladeLevel == level.dimension() && sw.bladeTick + 1 == now;
        Matrix4f[] sweep = GearServer.swordSweep(continuous ? sw.previous : blade, blade);
        Vector3f from = sweep[0].getTranslation(new Vector3f()), to = blade.getTranslation(new Vector3f());
        AABB search = new AABB(from.x, from.y, from.z, to.x, to.y, to.z).inflate(5);
        for (Entity entity : level.getEntities(player, search, GearRules::collision)) {
            if (entity == player || !entity.isAlive()) continue;
            boolean touched = false;
            for (int i = 0; i < 5 && !touched; i++) {
                AABB box = entity.getBoundingBox();
                touched = GearServer.bladeTouchesBody(sweep[i], entity, box, bladeX, bladeY, bladeZ);
                if (!touched && continuous) touched = GearServer.bladeTouchesBody(sweep[i], entity, box.move((entity.xo - entity.getX()) * (1 - i / 4.0), (entity.yo - entity.getY()) * (1 - i / 4.0), (entity.zo - entity.getZ()) * (1 - i / 4.0)), bladeX, bladeY, bladeZ);
            }
            if (!touched) continue;
            touches.add(entity.getId());
            if (!sw.touches.contains(entity.getId())) struck(player, entity, sw.damage);
        }
        sw.touches.clear();
        sw.touches.addAll(touches);
        sw.previous = blade;
        sw.bladeTick = now;
        sw.bladeLevel = level.dimension();
    }

    private void struck(ServerPlayer owner, Entity entity, double roblox) {
        if (!(entity instanceof LivingEntity target) || !GearRules.humanoid(target)) return;
        if (target instanceof Player victim && (victim == owner || teammate(owner, victim))) return;
        float before = target.getHealth();
        onHit(owner, target, roblox);
        GearServer.damage(target, roblox, owner);
        trace(kind.id + " hit roblox=" + roblox + " before=" + before + " after=" + (target.isAlive() ? target.getHealth() : 0));
        if (!target.isAlive()) onKill(owner, target);
    }

    protected static boolean teammate(ServerPlayer owner, Player victim) {
        return owner.getTeam() != null && owner.getTeam() == victim.getTeam();
    }

    protected static final class Swing {
        long lastAttack = -100, lunge = -100, lockUntil, bladeTick = Long.MIN_VALUE;
        double damage;
        UUID owner;
        final Set<Integer> touches = new HashSet<>();
        Matrix4f previous;
        net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> bladeLevel;
        Swing(double damage) { this.damage = damage; }
    }
}
