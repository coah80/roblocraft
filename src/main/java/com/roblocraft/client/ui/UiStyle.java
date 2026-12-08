package com.roblocraft.client.ui;

import com.roblocraft.EquipState;
import com.roblocraft.client.EquipClient;
import com.roblocraft.client.RobloxPlayerState;
import com.roblocraft.client.ui.UiConfig.Style;
import com.roblocraft.client.ui.modern.ModernAssets;
import com.roblocraft.client.ui.modern.ModernChatScreen;
import com.roblocraft.client.ui.modern.ModernMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;

public final class UiStyle {
    private UiStyle(){}
    private static String sessionWorld;
    private static Style sessionBase=Style.ROBLOX_2016;
    public static boolean roblox(){return UiConfig.robloxUi;}
    public static boolean modern(){return UiConfig.uiStyle==Style.ROBLOX_2026;}
    public static Style style(){return UiConfig.uiStyle;}
    public static String label(boolean roblox){return roblox?"Roblox UI":"Minecraft UI";}
    public static String label(Style style){return switch(style){case MINECRAFT->"Minecraft UI";case ROBLOX_2016->"Roblox 2016";case ROBLOX_2026->"Roblox 2026";};}
    public static String sessionWorld(){return sessionWorld;}
    public static Style sessionBase(){return sessionBase;}
    public static void toggle(){set(switch(UiConfig.uiStyle){case ROBLOX_2016->Style.ROBLOX_2026;case ROBLOX_2026->Style.MINECRAFT;case MINECRAFT->Style.ROBLOX_2016;});}
    public static void set(boolean roblox){set(roblox?Style.ROBLOX_2016:Style.MINECRAFT);}
    public static void set(Style style){
        if(UiConfig.uiStyle==style)return;
        UiConfig.setStyle(style);
        if(sessionWorld!=null)UiConfig.setWorldStyle(sessionWorld,style);else UiConfig.save();
        apply(style);
        CoreGui.insetChanged();
    }
    public static void enterWorld(String world,Style preferred){
        if(world==null||preferred==null)return;
        sessionWorld=world;sessionBase=UiConfig.uiStyle;
        Style override=UiConfig.worldStyle(world);Style target=override!=null?override:preferred;
        if(UiConfig.uiStyle!=target){UiConfig.setStyle(target);apply(target);CoreGui.insetChanged();}
    }
    public static void leaveWorld(){
        if(sessionWorld==null)return;
        sessionWorld=null;
        if(UiConfig.uiStyle!=sessionBase){UiConfig.setStyle(sessionBase);apply(sessionBase);CoreGui.insetChanged();}
    }
    private static void apply(Style style){
        var mc=Minecraft.getInstance();
        AvatarContextMenu.dismiss();
        RobloxNotifications.clear();
        if(style==Style.ROBLOX_2026)ModernAssets.ensure();
        if(mc.level==null||mc.player==null){RobloxCursors.update();return;}
        var screen=mc.screen;boolean roblox=style!=Style.MINECRAFT;
        if(roblox){
            if(RobloxPlayerState.INSTANCE.isEnabled()){
                if(screen instanceof PauseScreen||screen instanceof RobloxMenu||screen instanceof ModernMenu)mc.setScreen(style==Style.ROBLOX_2026?new ModernMenu():new RobloxMenu());
                else if(screen instanceof RobloxChatScreen||screen instanceof ModernChatScreen)mc.setScreen(null);
            }
        }else{
            if(screen instanceof RobloxMenu||screen instanceof ModernMenu)mc.setScreen(new PauseScreen(true));
            else if(screen instanceof RobloxScreen&&!(screen instanceof com.roblocraft.client.roblox.RoblocraftSettingsScreen))mc.setScreen(null);
            if(RobloxPlayerState.INSTANCE.isEnabled()&&EquipState.unequipped(mc.player))EquipClient.set(false);
        }
        RobloxCursors.update();
        if(mc.screen==null){
            if(roblox)RobloxNotifications.message(label(style),2);
            else mc.gui.setOverlayMessage(Component.literal(label(false)),false);
        }
    }
}
