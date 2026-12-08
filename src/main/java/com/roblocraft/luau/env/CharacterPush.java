package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.LuaVector;

public final class CharacterPush {
    private CharacterPush() {}

    public static LuaVector take(BasePart part) {
        LuaVector impulse = part.pendingImpulse;
        part.pendingImpulse = null;
        part.pendingImpulseAt = null;
        part.pendingAngularImpulse = null;
        double mass = impulse == null ? 0 : PartClasses.assemblyMass(part.env, part);
        if (!(mass > 0) || Double.isInfinite(mass)) return null;
        return new LuaVector((float) (impulse.x / mass), (float) (impulse.y / mass), (float) (impulse.z / mass));
    }

    public static boolean local(BasePart part) {
        Player player = part.env.localPlayer;
        return player != null && player.character != null && part.isDescendantOf(player.character);
    }

    public static double gravity(RbxEnv env) {
        return env.game.workspace.gravity;
    }

    static void fall(RbxEnv env, double dt) {
        float drop = (float) (gravity(env) * dt);
        for (Player player : env.players().players()) {
            Humanoid humanoid = player.humanoid();
            if (humanoid == null || player.character == null || !humanoid.state.equals("Freefall") && !humanoid.state.equals("Jumping")) continue;
            for (BasePart limb : ModelMethods.parts(player.character)) {
                if (limb.characterOwner == player) limb.velocity = new LuaVector(limb.velocity.x, limb.velocity.y - drop, limb.velocity.z);
            }
        }
    }

    public static void server(BasePart part, String property) {
        Player owner = part.characterOwner;
        if (owner == null || owner.host == null) return;
        if (property.equals("ApplyImpulse")) {
            LuaVector change = take(part);
            if (change == null) return;
            owner.host.pushCharacter(false, change.x, change.y, change.z);
            if (owner.character == null) return;
            for (BasePart limb : ModelMethods.parts(owner.character)) {
                if (limb.characterOwner == owner) limb.velocity = new LuaVector(limb.velocity.x + change.x, limb.velocity.y + change.y, limb.velocity.z + change.z);
            }
        } else if (property.equals("AssemblyLinearVelocity") && !part.env.applying) {
            owner.host.pushCharacter(true, part.velocity.x, part.velocity.y, part.velocity.z);
        }
    }
}
