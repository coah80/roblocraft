package com.roblocraft;

import com.roblocraft.humanoid.RobloxConstants;
import com.roblocraft.luau.mc.LuauServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/** Roblox 2016 health for the Roblox player: Humanoid.MaxHealth 100 is the real Minecraft max health, so getHealth() is Humanoid.Health. */
public final class RobloxHealth {
    public static final float MAX = 100;
    /** Vanilla damage, healing and totem health are written for 20 max health; they are multiplied by this to keep their share of the bar. */
    public static final float SCALE = MAX / 20;
    private static final double IN_WALL_WIDTH = .1;
    private static final ResourceLocation MODIFIER = ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "max_health");

    private static boolean roblox(LivingEntity entity) { return entity instanceof Player player && !player.level().isClientSide && RobloxServer.enabled(player); }
    private static boolean applied(Player player) { var attribute = player.getAttribute(Attributes.MAX_HEALTH); return attribute != null && attribute.hasModifier(MODIFIER); }
    public static float hudScale(Player player) { return applied(player) ? SCALE : 1; }
    /** Vanilla amounts to Roblox units: 1 outside Roblox mode, and for players that never got the 100 max health (autotest fake players). */
    public static float scale(LivingEntity entity) { return roblox(entity) && applied((Player)entity) ? SCALE : 1; }

    /** Adds or removes the 100 max health, keeping the fraction of the bar (a full bar stays full). */
    public static void apply(Player player, boolean enabled) {
        var attribute = player.getAttribute(Attributes.MAX_HEALTH);
        boolean wanted = enabled || scripted(player);
        if (attribute == null || attribute.hasModifier(MODIFIER) == wanted) return;
        float fraction = player.getHealth() / player.getMaxHealth();
        attribute.removeModifier(MODIFIER);
        if (wanted) attribute.addTransientModifier(new AttributeModifier(MODIFIER, MAX - attribute.getBaseValue(), AttributeModifier.Operation.ADD_VALUE));
        player.setHealth(fraction * player.getMaxHealth());
    }
    /** Joining spawns a fresh character: full health. */
    public static void join(Player player) { apply(player, RobloxServer.enabled(player)); if (RobloxServer.enabled(player) || scripted(player)) player.setHealth(player.getMaxHealth()); }

    public static boolean scripted(LivingEntity entity) {
        if (!(entity instanceof net.minecraft.server.level.ServerPlayer player)) return false;
        return com.roblocraft.luau.mc.LuauServer.placeHealth(player);
    }

    public static boolean regen(Player player) {
        if (scripted(player)) return false;
        float health = player.getHealth(), max = player.getMaxHealth();
        if (!player.isAlive() || health <= 0 || health >= max) return false;
        if (HungerRule.enabled(player) && player.getFoodData().getFoodLevel() <= 6) return false;
        health += (float)(RobloxConstants.REGEN_FRACTION * max);
        player.setHealth(health * 1.05f < max ? health : max);
        if (HungerRule.enabled(player)) player.causeFoodExhaustion(HungerRule.REGEN_EXHAUSTION);
        return true;
    }

    /** Roblox has no fall damage, and a ForceField stops anything another entity deals (Humanoid:TakeDamage); environmental hazards still pass, like a kill brick setting Health. */
    public static boolean immune(LivingEntity entity, DamageSource source) {
        if (!roblox(entity)) return false;
        return source.is(DamageTypeTags.IS_FALL) || source.getEntity() != null && com.roblocraft.gear.GearEffects.protectedByForceField(entity);
    }
    public static boolean inWall(LivingEntity entity) {
        if (!roblox(entity)) return entity.isInWall();
        if (entity.noPhysics) return false;
        var level = entity.level();
        var box = net.minecraft.world.phys.AABB.ofSize(entity.getEyePosition(), IN_WALL_WIDTH, 1.0E-6, IN_WALL_WIDTH);
        return net.minecraft.core.BlockPos.betweenClosedStream(box).anyMatch(pos -> {
            var state = level.getBlockState(pos);
            return !state.isAir() && state.isSuffocating(level, pos) && net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(state.getCollisionShape(level, pos).move(pos.getX(), pos.getY(), pos.getZ()), net.minecraft.world.phys.shapes.Shapes.create(box), net.minecraft.world.phys.shapes.BooleanOp.AND);
        });
    }
    /** Final damage after armor and enchantments, in Roblox units. Gear, explosion and reset damage is already in Roblox units; the void is harmless while the Luau runtime holds the place, where falling past FallenPartsDestroyHeight kills instead. */
    public static float damage(LivingEntity entity, DamageSource source, float amount) {
        if (!roblox(entity) || source.typeHolder().unwrapKey().filter(key -> key.location().getNamespace().equals(Roblocraft.MOD_ID)).isPresent() || source.is(DamageTypes.GENERIC_KILL)) return amount;
        if (source.is(DamageTypes.FELL_OUT_OF_WORLD) && LuauServer.env() != null
                && entity.level().dimension() == net.minecraft.world.level.Level.OVERWORLD) return 0;
        return Math.min(amount * scale(entity), Float.MAX_VALUE);
    }
}
