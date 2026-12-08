package com.roblocraft.client.ui.modern;

import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.gui.GuiGraphics;

public final class ProximityPromptUi {
    private ProximityPromptUi(){}
    public static final int HEIGHT=72,INPUT=72,ROUND=48,KEY_TEXT=14,ACTION_TEXT=19,OBJECT_TEXT=14,TEXT_PAD_RIGHT=24,BACKGROUND=0x121212,ROUND_COLOR=0xA3A2A5;
    public static final double BACKGROUND_ALPHA=.8,ROUND_ALPHA=.5,TEXT_OVERLAP=.25;
    public static final int CONTENT=0xFFFFFF,SECONDARY=0xB3B3B3;
    public static int width(String action,String object){
        boolean hasObject=object!=null&&!object.isEmpty();int textW=Math.max(ModernDraw.width(action,ACTION_TEXT,ModernDraw.MEDIUM),hasObject?ModernDraw.width(object,OBJECT_TEXT,ModernDraw.MEDIUM):0);
        if(textW==0)return INPUT;
        int padRight=TEXT_PAD_RIGHT-(hasObject?9:0);
        return (int)Math.round(INPUT-INPUT*TEXT_OVERLAP+textW+padRight);
    }
    public static void draw(GuiGraphics g,float centerX,float centerY,String key,String action,String object,double holdProgress,double alpha,boolean holding){
        boolean hasObject=object!=null&&!object.isEmpty();int w=width(action,object),h=HEIGHT;float x=centerX-w/2f,y=centerY-h/2f;
        ModernDraw.roundRect(g,x,y,w,h,8,ModernDraw.alpha(BACKGROUND,(holding?0:BACKGROUND_ALPHA)*alpha));
        float ix=x,iy=y;
        ModernDraw.circle(g,ix+INPUT/2f,iy+INPUT/2f,ROUND/2f,ModernDraw.alpha(ROUND_COLOR,ROUND_ALPHA*alpha));
        if(holdProgress>0)arc(g,ix+INPUT/2f,iy+INPUT/2f,29,holdProgress,ModernDraw.alpha(CONTENT,alpha));
        ModernDraw.label(g,key,Math.round(ix),Math.round(iy)-1,INPUT,INPUT,KEY_TEXT,ModernDraw.MEDIUM,ModernDraw.alpha(CONTENT,alpha),XAlign.CENTER,YAlign.CENTER);
        if(holding)return;
        int tx=(int)Math.round(x+INPUT-INPUT*TEXT_OVERLAP);
        if(hasObject){
            ModernDraw.label(g,action,tx,Math.round(y)+9,w,h,ACTION_TEXT,ModernDraw.MEDIUM,ModernDraw.alpha(CONTENT,alpha),XAlign.LEFT,YAlign.CENTER);
            ModernDraw.label(g,object,tx,Math.round(y)-10,w,h,OBJECT_TEXT,ModernDraw.MEDIUM,ModernDraw.alpha(SECONDARY,alpha),XAlign.LEFT,YAlign.CENTER);
        }else ModernDraw.label(g,action,tx,Math.round(y),w,h,ACTION_TEXT,ModernDraw.MEDIUM,ModernDraw.alpha(CONTENT,alpha),XAlign.LEFT,YAlign.CENTER);
    }
    private static void arc(GuiGraphics g,float cx,float cy,float radius,double progress,int argb){
        g.flush();var m=g.pose().last().pose();int steps=Math.max(2,(int)(64*Math.clamp(progress,0,1)));
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);com.mojang.blaze3d.systems.RenderSystem.enableBlend();com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();com.mojang.blaze3d.systems.RenderSystem.disableCull();com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        var buffer=com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLE_STRIP,com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        for(int i=0;i<=steps;i++){double a=-Math.PI/2+Math.PI*2*progress*i/steps;buffer.addVertex(m,cx+(float)Math.cos(a)*(radius-3),cy+(float)Math.sin(a)*(radius-3),0).setColor(argb);buffer.addVertex(m,cx+(float)Math.cos(a)*radius,cy+(float)Math.sin(a)*radius,0).setColor(argb);}
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(buffer.buildOrThrow());
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();com.mojang.blaze3d.systems.RenderSystem.enableCull();
    }
}
