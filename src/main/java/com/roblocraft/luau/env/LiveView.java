package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxVector2;

public interface LiveView {
    default String cameraUserMode() { return "Classic"; }
    default boolean firstPerson() { return false; }
    default void cameraMovement(String mode, boolean firstPerson) {}
    default boolean modernPrompts() { return true; }
    RbxVector2 viewport();

    default com.roblocraft.luau.env.types.RbxRect topbarInset(int inset) {
        return new com.roblocraft.luau.env.types.RbxRect(0,0,viewport().x,inset);
    }

    default boolean menuOpen() { return false; }
    default double preferredTransparency() { return 1; }

    void camera(Camera camera);

    void zoom(double min, double max);

    void cursor(String behavior, boolean icon);

    Mouse.Pick mouse();

    default Mouse.Pick mouseCursor() {
        return null;
    }

    default boolean gamepad() {
        return false;
    }

    default boolean cursorFree() {
        return true;
    }
}
