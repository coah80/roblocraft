package com.roblocraft.client.ui;

import org.lwjgl.glfw.GLFW;

public final class OsCursorSize {
    public static String describe(){return "native texture size";}

    public static double factor(long window,int screenWidth,int framebufferWidth){
        float[] x=new float[1],y=new float[1];
        GLFW.glfwGetWindowContentScale(window,x,y);
        return Math.clamp(x[0]>0?x[0]:1,1,4);
    }
}
