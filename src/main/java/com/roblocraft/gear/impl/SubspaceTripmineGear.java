package com.roblocraft.gear.impl;

import com.roblocraft.gear.*;
import com.roblocraft.parts.PhysicsPartEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class SubspaceTripmineGear extends GearBehavior {
    private static final List<Spark> SPARKS = new ArrayList<>();
    private record Spark(ServerLevel level, int id, long until) {}
    public SubspaceTripmineGear() { super(GearKind.SUBSPACE_TRIPMINE); }
    @Override public boolean perInstanceCooldown() { return true; }
    @Override public void register() { var ignored = SubspaceMineEntity.TYPE; }
    public static void spark(ServerLevel level, PhysicsPartEntity part, long until) { SPARKS.add(new Spark(level, part.getId(), until)); }
    @Override public Matrix4f grip(boolean alt) {
        return new Matrix4f(0, 0, 1, 0, 0, 1, 0, 0, -1, 0, 0, 0, -.5f, 0, 0, 1);
    }
    @Override public boolean activate(ServerPlayer player, GearServer.State state, GearActivatePayload payload, Vec3 target, Vec3 direction) {
        if (!player.isAlive()) return false;
        var level = player.serverLevel();
        Vec3 at = GearHandles.point(GearHandles.hand(player, kind), 0, 0, 0);
        if (!level.hasChunkAt(net.minecraft.core.BlockPos.containing(at)) || !level.isPositionEntityTicking(net.minecraft.core.BlockPos.containing(at))) return false;
        var mine = new SubspaceMineEntity(SubspaceMineEntity.TYPE, level);
        mine.setPos(at);
        mine.plant(player);
        level.addFreshEntity(mine);
        return true;
    }
    @Override public void levelTick(ServerLevel level) {
        long now = level.getGameTime();
        for (Iterator<Spark> it = SPARKS.iterator(); it.hasNext(); ) {
            Spark spark = it.next();
            if (spark.level != level || now < spark.until) continue;
            if (level.getEntity(spark.id) instanceof PhysicsPartEntity part) {
                var effects = part.effects();
                effects.remove("Sparkles");
                part.setEffects(effects);
            }
            it.remove();
        }
    }
}
