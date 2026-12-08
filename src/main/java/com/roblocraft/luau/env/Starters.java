package com.roblocraft.luau.env;

import java.util.ArrayList;

final class Starters {
    private Starters() {}

    static void ensure(RbxEnv env) {
        Instance starter = env.game.findService("StarterPlayer");
        if (starter == null) return;
        child(env, starter, "StarterPlayerScripts");
        child(env, starter, "StarterCharacterScripts");
    }

    static Instance child(RbxEnv env, Instance parent, String className) {
        Instance found = parent.findFirstChild(className, false);
        if (found != null) return found;
        Instance made = env.create(className);
        if (made == null) return null;
        made.name = className;
        made.setParent(parent);
        return made;
    }

    static void containers(Player player) {
        child(player.env, player, "PlayerScripts");
        child(player.env, player, "PlayerGui");
        child(player.env, player, "Backpack");
        child(player.env, player, "StarterGear");
        if (player.env.game.findService("StarterPlayer") instanceof StarterPlayer starter) {
            player.zoomMin = starter.zoomMin;
            player.zoomMax = starter.zoomMax;
            for(String name:new String[]{"CameraMode","DevCameraOcclusionMode","DevComputerCameraMode","DevTouchCameraMode","DevComputerMovementMode","DevTouchMovementMode","AutoJumpEnabled","HealthDisplayDistance","NameDisplayDistance"}){
                String source=name.equals("DevComputerCameraMode")?"DevComputerCameraMovementMode":name.equals("DevTouchCameraMode")?"DevTouchCameraMovementMode":name;
                Object value=TextChatServices.read(player.env,starter,source);
                if(value!=null)HumanoidDescriptions.setProp(player.env,player,name,value);
            }
            HumanoidDescriptions.setProp(player.env,player,"DevEnableMouseLock",TextChatServices.read(player.env,starter,"EnableMouseLockOption"));
        }
    }

    static void scripts(Player player) {
        Instance starter = player.env.game.findService("StarterPlayer");
        if (starter == null || player.scriptsSeeded) return;
        Instance from = starter.findFirstChild("StarterPlayerScripts", false);
        Instance to = player.findFirstChild("PlayerScripts", false);
        if (from == null || to == null) return;
        player.scriptsSeeded = true;
        copy(from, to);
        DefaultPlayerModule.seed(player.env, to);
        DefaultInputContexts.local(player, to);
        if (player.env.characterScripts) CharacterDefaults.sounds(player.env, to);
    }

    static void character(Player player) {
        if (player.character == null || !player.env.characterScripts) return;
        Instance starterPlayer = player.env.game.findService("StarterPlayer");
        Instance characterScripts = starterPlayer == null ? null : starterPlayer.findFirstChild("StarterCharacterScripts", false);
        if (characterScripts != null) copy(characterScripts, player.character);
        CharacterDefaults.insert(player.env, player.character, PlaceCharacters.rig(player));
    }

    static void spawned(Player player) {
        Instance gui = player.env.game.findService("StarterGui");
        Instance pack = player.env.game.findService("StarterPack");
        Instance playerGui = player.findFirstChild("PlayerGui", false);
        boolean reset = gui == null || !Boolean.FALSE.equals(TextChatServices.read(player.env, gui, "ResetPlayerGuiOnSpawn"));
        if (playerGui != null && (!player.guiSeeded || reset)) {
            for (Instance child : new ArrayList<>(playerGui.children)) {
                if (!(child instanceof GuiClasses.GuiInstance g && g.isA("LayerCollector") && !g.bool("ResetOnSpawn"))) child.destroy();
            }
            if (gui != null) for (Instance child : new ArrayList<>(gui.children)) {
                boolean persistent = child instanceof GuiClasses.GuiInstance g && g.isA("LayerCollector") && !g.bool("ResetOnSpawn");
                if (persistent && !player.persistentGuis.add(child)) continue;
                if (persistent) player.env.L.global.charge(64);
                Instance clone = child.cloneInstance();
                if (clone != null) clone.setParent(playerGui);
            }
            player.guiSeeded = true;
        }
        Instance backpack = player.findFirstChild("Backpack", false);
        if (backpack != null) {
            backpack.clearAllChildren();
            if (pack != null) copy(pack, backpack);
        }
    }

    static void apply(Player player) {
        if (!(player.env.game.findService("StarterPlayer") instanceof StarterPlayer starter)) return;
        Humanoid humanoid = player.humanoid();
        if (humanoid != null) {
            humanoid.walkSpeed = starter.walk;
            humanoid.jumpPower = starter.jump;
            for (String name : new String[]{"JumpHeight","UseJumpPower","MaxSlopeAngle","BreakJointsOnDeath"}) {
                Object value=TextChatServices.read(player.env,starter,"Character"+name);
                HumanoidDescriptions.setProp(player.env,humanoid,name,value);
            }
            Object autoJump=TextChatServices.read(player.env,player,"AutoJumpEnabled");
            if(autoJump!=null)HumanoidDescriptions.setProp(player.env,humanoid,"AutoJumpEnabled",autoJump);
            humanoid.changed("WalkSpeed");
            humanoid.changed("JumpPower");
        }
        if (player.host != null) {
            player.host.setWalkSpeed(starter.walk);
            if(humanoid!=null){HumanoidClasses.applyJump(player.env,humanoid);humanoid.controls();}
        }
    }

    static void copy(Instance from, Instance to) {
        for (Instance child : new ArrayList<>(from.children)) {
            Instance clone = child.cloneInstance();
            if (clone != null) clone.setParent(to);
        }
    }
}

final class StarterPlayer extends ServiceInstance {
    double zoomMax = 400;
    double zoomMin = 0.5;
    double walk = 16;
    double jump = 50;

    StarterPlayer(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }

    @Override
    protected void copyPropertiesTo(Instance copy) {
        StarterPlayer s = (StarterPlayer) copy;
        s.zoomMax = zoomMax;
        s.zoomMin = zoomMin;
        s.walk = walk;
        s.jump = jump;
    }
}

final class Bag extends Instance {
    java.util.LinkedHashSet<BackpackItem> items = new java.util.LinkedHashSet<>();
    int peakItems;
    Bag(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }

    @Override
    protected int memorySize() {
        return 256 + peakItems * 64;
    }

    @Override protected void addedChild(Instance child) {
        if (!(child instanceof BackpackItem b) || !items.add(b)) return;
        if (items.size() > peakItems) { env.L.global.charge((items.size()-peakItems)*64L); peakItems = items.size(); }
        if (ud != null) ud.len = memorySize();
    }

    @Override protected void removedChild(Instance child) {
        if (!(child instanceof BackpackItem b) || !items.remove(b)) return;
        if (items.isEmpty()) { items = new java.util.LinkedHashSet<>(); peakItems = 0; }
        if (ud != null) ud.len = memorySize();
    }
}
