package com.roblocraft;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Roblocraft implements ModInitializer {
    public static final String MOD_ID = "roblocraft";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        com.roblocraft.fire.Firecraft.initialize();
        com.roblocraft.stud.Studcraft.initialize();
        com.roblocraft.tnt.RobloxTnt.initialize();
        EntitySync.initialize();
        RobloxServer.initialize();
        com.roblocraft.roblox.UsernameServer.initialize();
        com.roblocraft.roblox.relay.AvatarRelayServer.initialize();
        com.roblocraft.ui.UiServer.initialize();
        com.roblocraft.parts.PhysicsParts.initialize();
        com.roblocraft.parts.MobPieceEntity.initialize();
        com.roblocraft.avatar.AvatarServer.initialize();
        com.roblocraft.gear.GearServer.initialize();
        com.roblocraft.admin.KohlsAdmin.initialize();
        com.roblocraft.f3x.F3xServer.initialize();
        com.roblocraft.luau.mc.LuauServer.initialize();
        LOGGER.info("Roblocraft loaded");
    }
}
