package com.roblocraft.client.gear;

import com.roblocraft.RobloxServer;
import com.roblocraft.client.RobloxPlayerState;
import com.roblocraft.client.RoblocraftClient;
import com.roblocraft.client.gear.impl.GrappleHookClientGear;
import com.roblocraft.client.gear.impl.HyperlaserGunClientGear;
import com.roblocraft.gear.GearKind;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

public final class McGearMotion {
    private static final ResourceLocation SPEED = ResourceLocation.fromNamespaceAndPath("roblocraft", "mc_gear_speed");
    private static final ResourceLocation JUMP = ResourceLocation.fromNamespaceAndPath("roblocraft", "mc_gear_jump");
    private static final double VANILLA_GRAVITY = .08;
    private static final double COIL_GRAVITY = .25;

    private McGearMotion() {}

    public static boolean applies() { return !RobloxPlayerState.INSTANCE.isEnabled() && RobloxServer.clientServerFeatures; }

    public static void tick(Minecraft mc, GearKind held) {
        var player = mc.player;
        if (player == null) return;
        boolean on = applies() && player.isAlive() && !player.isSpectator() && !player.isPassenger();
        double speed = 1, jump = 1, gravity = 1;
        boolean freeze = false;
        if (on) {
            if (com.roblocraft.gear.GearHands.held(player, GearKind.SPEED_COIL)) speed = 2;
            if (com.roblocraft.gear.GearHands.held(player, GearKind.GRAVITY_COIL)) gravity = COIL_GRAVITY;
            freeze = HyperlaserGunClientGear.mcFrozen();
        }
        if (on) { speed *= com.roblocraft.client.LuauClient.walkFactor(); jump *= com.roblocraft.client.LuauClient.jumpFactor(); }
        if (freeze) { speed = 0; jump = 0; }
        modify(player, Attributes.MOVEMENT_SPEED, SPEED, speed);
        modify(player, Attributes.JUMP_STRENGTH, JUMP, jump);
        if (!on) return;
        var v = player.getDeltaMovement();
        var scripted=com.roblocraft.client.LuauClient.scriptedMove();if(scripted!=null&&scripted.lengthSqr()>0)v=new Vec3(scripted.x*.2158*com.roblocraft.client.LuauClient.walkFactor(),v.y,scripted.z*.2158*com.roblocraft.client.LuauClient.walkFactor());
        if (com.roblocraft.client.LuauClient.consumeJump() && player.onGround()) player.jumpFromGround();
        var goal = com.roblocraft.client.LuauClient.moveTarget();
        if (goal != null && player.input.forwardImpulse == 0 && player.input.leftImpulse == 0) {
            var toward = new Vec3(goal.x - player.getX(), 0, goal.z - player.getZ());
            if (toward.horizontalDistance() > .5) {
                toward = toward.normalize().scale(.2158 * com.roblocraft.client.LuauClient.walkFactor());
                v = new Vec3(toward.x, v.y, toward.z);
            }
        }
        if(com.roblocraft.DoomspireRule.remote()&&GearClientState.hop(player.getId())){
            double y=v.y;
            double target=player.onClimbable()?.3:com.roblocraft.gear.DoomspireMotion.SWORD_SPEED;
            for(int step=0;step<12;step++)y+=Math.clamp(1250*((target-y)*20/.36),-5000,5000)/com.roblocraft.physics.HumanoidBody.MASS_TOTAL*.36/4800;
            v=new Vec3(v.x,y,v.z);
            player.resetFallDistance();
        }
        if (freeze) v = new Vec3(0, Math.min(v.y, 0), 0);
        if (gravity < 1 && !player.onGround() && !player.isInWater() && !player.isInLava() && !player.getAbilities().flying && !player.onClimbable()) {
            v = v.add(0, VANILLA_GRAVITY * (1 - gravity), 0);
            player.resetFallDistance();
        }
        if (com.roblocraft.gear.GearHands.held(player, GearKind.GRAPPLE_HOOK)) {
            var target = GrappleHookClientGear.mcPull(player.getId());
            if (target != null) {
                var offset = target.subtract(player.position().add(0, player.getBbHeight() / 2, 0));
                var pull = new Vec3(clamp(offset.x * .06 - v.x * .25), clamp(offset.y * .06 - v.y * .25 + VANILLA_GRAVITY), clamp(offset.z * .06 - v.z * .25));
                v = v.add(pull);
                player.resetFallDistance();
                if (mc.options.keyJump.isDown() && mc.screen == null && GearClientBehaviors.get(GearKind.GRAPPLE_HOOK) instanceof GrappleHookClientGear grapple) grapple.mcRelease();
            }
        }
        player.setDeltaMovement(v);
    }

    private static double clamp(double value) { return Math.max(-.12, Math.min(.12, value)); }

    private static void modify(LocalPlayer player, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, ResourceLocation id, double multiplier) {
        var instance = player.getAttribute(attribute);
        if (instance == null) return;
        var existing = instance.getModifier(id);
        double amount = multiplier - 1;
        if (Math.abs(amount) < 1e-9) { if (existing != null) instance.removeModifier(id); return; }
        if (existing != null && Math.abs(existing.amount() - amount) < 1e-9) return;
        instance.removeModifier(id);
        instance.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
}
