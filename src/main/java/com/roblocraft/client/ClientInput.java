package com.roblocraft.client;

import com.roblocraft.luau.client.ClientHost;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

public final class ClientInput {
    private ClientInput() {}

    public static boolean processed() {
        var mc = Minecraft.getInstance();
        return mc.screen != null || com.roblocraft.client.ui.ChatWindow.focused() || com.roblocraft.client.ui.AvatarContextMenu.open();
    }

    private static boolean overWindow() {
        var mouse = Minecraft.getInstance().mouseHandler;
        return com.roblocraft.client.ui.CoreGui.overHud(com.roblocraft.client.ui.CoreGui.uiX(mouse.xpos()), com.roblocraft.client.ui.CoreGui.uiY(mouse.ypos()));
    }

    static final java.util.HashSet<Integer> SUNK = new java.util.HashSet<>();

    public static boolean key(int key, int action) {
        try{
            if(com.roblocraft.client.ui.GuiTextBox.handleKey(key,action))return true;
            if (action == GLFW.GLFW_REPEAT) return SUNK.contains(key);
            String state = action == GLFW.GLFW_PRESS ? "Begin" : "End";
            boolean sink = ClientHost.input(keyName(key), "Keyboard", state, mouseX(), mouseY(), 0, 0, 0, processed());
            if (action == GLFW.GLFW_PRESS) {
                if (sink) SUNK.add(key);
                else SUNK.remove(key);
            } else sink = SUNK.remove(key) || sink;
            if(com.roblocraft.client.ui.GuiTextBox.focused()!=null)return true;
            return sink;
        }catch(RuntimeException ex){com.roblocraft.Roblocraft.LOGGER.warn("Gui key dispatch failed",ex);return false;}
    }

    public static boolean button(int button, int action) {
        String type = switch (button) {
            case GLFW.GLFW_MOUSE_BUTTON_LEFT -> "MouseButton1";
            case GLFW.GLFW_MOUSE_BUTTON_RIGHT -> "MouseButton2";
            case GLFW.GLFW_MOUSE_BUTTON_MIDDLE -> "MouseButton3";
            default -> null;
        };
        if (type == null || action == GLFW.GLFW_REPEAT) return false;
        try{
            String state = action == GLFW.GLFW_PRESS ? "Begin" : "End";
            boolean sink = ClientHost.input("Unknown", type, state, mouseX(), mouseY(), 0, 0, 0, processed() || overWindow());
            if(button==GLFW.GLFW_MOUSE_BUTTON_LEFT&&action==GLFW.GLFW_PRESS)com.roblocraft.client.ui.GuiTextBox.pressAt(mouseX(),mouseY());
            return sink;
        }catch(RuntimeException ex){com.roblocraft.Roblocraft.LOGGER.warn("Gui button dispatch failed",ex);return false;}
    }

    public static boolean move(double x, double y, double dx, double dy) {
        try{
            double f = factor();
            boolean sink = ClientHost.input("Unknown", "MouseMovement", "Change", x * f, y * f, 0, dx * f, dy * f, processed());
            com.roblocraft.client.ui.GuiTextBox.dragTo(x*f,y*f);
            return sink;
        }catch(RuntimeException ex){com.roblocraft.Roblocraft.LOGGER.warn("Gui move dispatch failed",ex);return false;}
    }

    public static boolean wheel(double y) {
        try{
            return ClientHost.input("Unknown", "MouseWheel", "Change", mouseX(), mouseY(), y, 0, 0, processed() || overWindow());
        }catch(RuntimeException ex){com.roblocraft.Roblocraft.LOGGER.warn("Gui wheel dispatch failed",ex);return false;}
    }

    public static void focus(boolean focused) {
        ClientHost.focus(focused);
    }

    static double factor() {
        var window = Minecraft.getInstance().getWindow();
        return window.getWidth() / window.getScreenWidth() / com.roblocraft.client.ui.UiConfig.scale();
    }

    static double mouseX() {
        return Minecraft.getInstance().mouseHandler.xpos() * factor();
    }

    static double mouseY() {
        return Minecraft.getInstance().mouseHandler.ypos() * factor();
    }

    static String keyName(int key) {
        if (key >= GLFW.GLFW_KEY_A && key <= GLFW.GLFW_KEY_Z) return String.valueOf((char) ('A' + (key - GLFW.GLFW_KEY_A)));
        if (key >= GLFW.GLFW_KEY_F1 && key <= GLFW.GLFW_KEY_F25) return "F" + (key - GLFW.GLFW_KEY_F1 + 1);
        if (key >= GLFW.GLFW_KEY_KP_0 && key <= GLFW.GLFW_KEY_KP_9) return "Keypad" + new String[] {"Zero", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine"}[key - GLFW.GLFW_KEY_KP_0];
        return switch (key) {
            case GLFW.GLFW_KEY_SPACE -> "Space";
            case GLFW.GLFW_KEY_APOSTROPHE -> "Quote";
            case GLFW.GLFW_KEY_COMMA -> "Comma";
            case GLFW.GLFW_KEY_MINUS -> "Minus";
            case GLFW.GLFW_KEY_PERIOD -> "Period";
            case GLFW.GLFW_KEY_SLASH -> "Slash";
            case GLFW.GLFW_KEY_0 -> "Zero";
            case GLFW.GLFW_KEY_1 -> "One";
            case GLFW.GLFW_KEY_2 -> "Two";
            case GLFW.GLFW_KEY_3 -> "Three";
            case GLFW.GLFW_KEY_4 -> "Four";
            case GLFW.GLFW_KEY_5 -> "Five";
            case GLFW.GLFW_KEY_6 -> "Six";
            case GLFW.GLFW_KEY_7 -> "Seven";
            case GLFW.GLFW_KEY_8 -> "Eight";
            case GLFW.GLFW_KEY_9 -> "Nine";
            case GLFW.GLFW_KEY_SEMICOLON -> "Semicolon";
            case GLFW.GLFW_KEY_EQUAL -> "Equals";
            case GLFW.GLFW_KEY_LEFT_BRACKET -> "LeftBracket";
            case GLFW.GLFW_KEY_BACKSLASH -> "BackSlash";
            case GLFW.GLFW_KEY_RIGHT_BRACKET -> "RightBracket";
            case GLFW.GLFW_KEY_GRAVE_ACCENT -> "Backquote";
            case GLFW.GLFW_KEY_ESCAPE -> "Escape";
            case GLFW.GLFW_KEY_ENTER -> "Return";
            case GLFW.GLFW_KEY_TAB -> "Tab";
            case GLFW.GLFW_KEY_BACKSPACE -> "Backspace";
            case GLFW.GLFW_KEY_INSERT -> "Insert";
            case GLFW.GLFW_KEY_DELETE -> "Delete";
            case GLFW.GLFW_KEY_RIGHT -> "Right";
            case GLFW.GLFW_KEY_LEFT -> "Left";
            case GLFW.GLFW_KEY_DOWN -> "Down";
            case GLFW.GLFW_KEY_UP -> "Up";
            case GLFW.GLFW_KEY_PAGE_UP -> "PageUp";
            case GLFW.GLFW_KEY_PAGE_DOWN -> "PageDown";
            case GLFW.GLFW_KEY_HOME -> "Home";
            case GLFW.GLFW_KEY_END -> "End";
            case GLFW.GLFW_KEY_CAPS_LOCK -> "CapsLock";
            case GLFW.GLFW_KEY_SCROLL_LOCK -> "ScrollLock";
            case GLFW.GLFW_KEY_NUM_LOCK -> "NumLock";
            case GLFW.GLFW_KEY_PRINT_SCREEN -> "Print";
            case GLFW.GLFW_KEY_PAUSE -> "Pause";
            case GLFW.GLFW_KEY_LEFT_SHIFT -> "LeftShift";
            case GLFW.GLFW_KEY_LEFT_CONTROL -> "LeftControl";
            case GLFW.GLFW_KEY_LEFT_ALT -> "LeftAlt";
            case GLFW.GLFW_KEY_LEFT_SUPER -> "LeftMeta";
            case GLFW.GLFW_KEY_RIGHT_SHIFT -> "RightShift";
            case GLFW.GLFW_KEY_RIGHT_CONTROL -> "RightControl";
            case GLFW.GLFW_KEY_RIGHT_ALT -> "RightAlt";
            case GLFW.GLFW_KEY_RIGHT_SUPER -> "RightMeta";
            case GLFW.GLFW_KEY_KP_DECIMAL -> "KeypadPeriod";
            case GLFW.GLFW_KEY_KP_DIVIDE -> "KeypadDivide";
            case GLFW.GLFW_KEY_KP_MULTIPLY -> "KeypadMultiply";
            case GLFW.GLFW_KEY_KP_SUBTRACT -> "KeypadMinus";
            case GLFW.GLFW_KEY_KP_ADD -> "KeypadPlus";
            case GLFW.GLFW_KEY_KP_ENTER -> "KeypadEnter";
            case GLFW.GLFW_KEY_KP_EQUAL -> "KeypadEquals";
            default -> "Unknown";
        };
    }
}
