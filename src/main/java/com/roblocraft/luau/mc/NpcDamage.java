package com.roblocraft.luau.mc;

import com.roblocraft.luau.env.Humanoid;
import com.roblocraft.parts.PhysicsPartEntity;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;

public final class NpcDamage {
    private NpcDamage() {}
    static final WeakHashMap<PhysicsPartEntity, Humanoid> BY_PART = new WeakHashMap<>();
    static final WeakHashMap<PhysicsPartEntity, String> NAMES = new WeakHashMap<>();

    static void clear() {
        BY_PART.clear();
        NAMES.clear();
    }

    public static void explode(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 center, double cutBlocks) {
        var cut = new net.minecraft.world.phys.AABB(center.x - cutBlocks, center.y - cutBlocks, center.z - cutBlocks, center.x + cutBlocks, center.y + cutBlocks, center.z + cutBlocks);
        for (var entry : new java.util.ArrayList<>(BY_PART.entrySet())) {
            PhysicsPartEntity part = entry.getKey();
            if (part == null || part.level() != level || part.isRemoved()) continue;
            String name = NAMES.getOrDefault(part, "");
            if (!name.equals("Head") && !name.equals("Torso") && !name.equals("UpperTorso") && !name.equals("LowerTorso")) continue;
            if (!part.getBoundingBox().intersects(cut)) continue;
            Humanoid h = entry.getValue();
            if (h != null && !h.dead) h.takeDamage(100000);
        }
    }

    public static Humanoid humanoid(PhysicsPartEntity part) {
        return part == null ? null : BY_PART.get(part);
    }

    public static boolean damage(PhysicsPartEntity part, double amount, ServerPlayer owner) {
        Humanoid h = humanoid(part);
        if (h == null || h.dead || amount <= 0) return false;
        if (com.roblocraft.luau.env.WorldEffects.protectedCharacter(h.parent())) return false;
        if (owner != null && com.roblocraft.DoomspireRule.enabled((net.minecraft.server.level.ServerLevel) part.level())
            && com.roblocraft.DoomspireRule.protectedFromGear(owner)) return false;
        h.takeDamage(amount);
        return true;
    }

    public static boolean melee(PhysicsPartEntity part, net.minecraft.world.entity.LivingEntity attacker) {
        if (attacker == null) return false;
        double amount = 1;
        if (attacker instanceof ServerPlayer player) {
            var attr = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
            amount = attr == null ? 1 : attr.getValue();
        } else {
            var attr = attacker.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
            if (attr != null) amount = attr.getValue();
        }
        Humanoid h = humanoid(part);
        if (h == null || h.dead) return false;
        if (com.roblocraft.luau.env.WorldEffects.protectedCharacter(h.parent())) return false;
        h.takeDamage(amount * 5);
        return true;
    }
}
