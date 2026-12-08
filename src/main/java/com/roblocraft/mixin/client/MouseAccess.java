package com.roblocraft.mixin.client;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MouseHandler.class)
public interface MouseAccess {
    @org.spongepowered.asm.mixin.gen.Invoker("onPress") void robloxPress(long window,int button,int action,int mods);
    @org.spongepowered.asm.mixin.gen.Invoker("onMove") void robloxMove(long window,double x,double y);
    @org.spongepowered.asm.mixin.gen.Invoker("onScroll") void robloxScroll(long window,double x,double y);
    @Accessor("mouseGrabbed") void robloxGrabbed(boolean value);
    @Accessor("accumulatedDX") void robloxDeltaX(double value);
    @Accessor("accumulatedDY") void robloxDeltaY(double value);
    @Accessor("ignoreFirstMove") void robloxIgnoreMove(boolean value);
    @Accessor("xpos") void robloxCursorX(double x);
    @Accessor("ypos") void robloxCursorY(double y);
}
