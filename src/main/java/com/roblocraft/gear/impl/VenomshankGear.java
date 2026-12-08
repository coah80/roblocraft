package com.roblocraft.gear.impl;

import com.roblocraft.gear.GearEffects;
import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.GearServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

public final class VenomshankGear extends ClassicSwordGear {
    private static final int GREEN = 0xa4bd47;
    private final List<Dose> doses = new ArrayList<>();

    public VenomshankGear() { super(GearKind.VENOMSHANK, 5, 10, 20, 40, -2f, 1.5, 1.4, 5, 10, 4000, 10, 4.8); }

    @Override protected void onHit(ServerPlayer owner, LivingEntity target, double roblox) {
        if (GearEffects.protectedByForceField(target)) return;
        for (Dose dose : doses) if (dose.entityId == target.getId()) return;
        ((GearEffects) target).roblocraft$tint(GREEN);
        doses.add(new Dose(target.getId(), owner.getUUID(), owner.serverLevel()));
        trace("venomshank poison start tint=a4bd47 cycles=5 dose=max/8");
    }

    @Override public void levelTick(ServerLevel level) {
        for (Iterator<Dose> it = doses.iterator(); it.hasNext(); ) {
            Dose dose = it.next();
            if (dose.level != level) continue;
            if (!(level.getEntity(dose.entityId) instanceof LivingEntity target) || !target.isAlive()) {
                it.remove();
                continue;
            }
            dose.ticks++;
            if (dose.ticks == 210) {
                ((GearEffects) target).roblocraft$tint(0xffffff);
                it.remove();
                continue;
            }
            if (dose.ticks > 20 && dose.ticks < 210 && (dose.ticks - 42) % 42 == 0) ((GearEffects) target).roblocraft$tint(GREEN);
            if (dose.ticks <= 188 && (dose.ticks - 20) % 42 == 0) {
                ((GearEffects) target).roblocraft$tint(0xffffff);
                if (!ally(level, dose.owner, target)) bite(level, dose.owner, target, (dose.ticks - 20) / 42 + 1);
            }
        }
    }

    private static boolean ally(ServerLevel level, UUID ownerId, LivingEntity target) {
        if (!(target instanceof ServerPlayer victim)) return false;
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerId);
        return owner != null && teammate(owner, victim);
    }

    private static void bite(ServerLevel level, UUID ownerId, LivingEntity target, int n) {
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerId);
        if (target instanceof ServerPlayer victim && (victim.isCreative() || victim.isSpectator())) return;
        float amount = target.getMaxHealth() / 8f;
        float before = target.getHealth();
        float next = before - amount;
        target.invulnerableTime = 0;
        if (next <= 0) {
            target.setHealth(0);
            if (owner != null) target.die(GearServer.source(level, "gear", owner));
            else target.kill();
        } else target.setHealth(next);
        trace("venomshank poison n=" + n + " mc=" + amount + " before=" + before + " after=" + (target.isAlive() ? target.getHealth() : 0));
    }

    private static final class Dose {
        final int entityId;
        final UUID owner;
        final ServerLevel level;
        int ticks;
        Dose(int entityId, UUID owner, ServerLevel level) { this.entityId = entityId; this.owner = owner; this.level = level; }
    }
}
