package com.roblocraft.client.ui;

import com.roblocraft.luau.client.ClientHost;
import com.roblocraft.luau.env.GuiClasses;
import com.roblocraft.luau.env.GuiLayout;
import com.roblocraft.luau.env.RbxEnv;

public final class GuiInput {
    private GuiInput() {}

    public static boolean active(){
        RbxEnv env=ClientHost.env();
        return env!=null&&env.localPlayer!=null&&env.view!=null;
    }

    public static boolean consumesAt(double fx,double fy,boolean press){
        RbxEnv env=ClientHost.env();
        if(env==null||!active())return false;
        if(press)return GuiClasses.peekConsume(env,"MouseButton1","Begin",fx,fy);
        GuiLayout.sync(env);
        return GuiClasses.underAll(env,fx,fy).stream().anyMatch(g->g.isA("GuiButton"));
    }

    public static boolean mouseFree(){
        return com.roblocraft.client.camera.RobloxCamera.INSTANCE.freeCursor();
    }

    public static void tick(net.minecraft.client.Minecraft mc){
        if(com.roblocraft.client.camera.RobloxCamera.INSTANCE.active()||mc.player==null||mc.screen!=null||!mc.mouseHandler.isMouseGrabbed())return;
        RbxEnv env=ClientHost.env();
        if(env==null)return;
        if(env.input.hintIcon||env.input.hintBehavior)releaseMouse(mc);
    }

    public static void releaseMouse(net.minecraft.client.Minecraft mc){
        if(mc.mouseHandler.isMouseGrabbed())mc.mouseHandler.releaseMouse();
    }

    public static boolean consumesCurrentPress(){
        RbxEnv env=ClientHost.env();
        if(env==null||!active())return false;
        return GuiClasses.peekConsume(env,"MouseButton1","Begin",env.input.x,env.input.y);
    }

    public static boolean consumesCurrentRight(){
        RbxEnv env=ClientHost.env();
        if(env==null||!active())return false;
        return GuiClasses.peekConsume(env,"MouseButton2","Begin",env.input.x,env.input.y);
    }

    public static boolean hasFocus(){
        RbxEnv env=ClientHost.env();
        if(env==null)return false;
        return GuiClasses.focusedBox(env)!=null;
    }

    public static boolean hasModal(){
        RbxEnv env=ClientHost.env();
        if(env==null)return false;
        return GuiClasses.hasModal(env);
    }

    public static boolean hoverButton(){
        RbxEnv env=ClientHost.env();
        if(env==null||!active())return false;
        return GuiClasses.hoverHasButton(env);
    }

    public static void poll(){
        RbxEnv env=ClientHost.env();
        if(env==null)return;
        GuiClasses.pollHover(env);
    }
}
