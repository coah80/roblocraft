package com.roblocraft.client.ui;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import org.joml.Matrix4f;

public final class SnappedGlyph extends BakedGlyph {
    private final float left,up;
    private final boolean snapX;
    public SnappedGlyph(GlyphRenderTypes types,float u0,float u1,float v0,float v1,float left,float right,float up,float down,boolean snapX){
        super(types,u0,u1,v0,v1,left,right,up,down);
        this.left=left;this.up=up;this.snapX=snapX;
    }
    @Override public void render(boolean italic,float x,float y,Matrix4f m,VertexConsumer buffer,float r,float g,float b,float a,int light){
        if(m.m01()==0&&m.m10()==0&&m.m20()==0&&m.m21()==0&&m.m03()==0&&m.m13()==0&&m.m00()>0&&m.m11()>0){
            double scale=Minecraft.getInstance().getWindow().getGuiScale();
            double sx=m.m00()*scale,sy=m.m11()*scale;
            double px=(m.m00()*(x+left)+m.m30())*scale,py=(m.m11()*(y+up)+m.m31())*scale;
            if(snapX)x+=(float)((Math.round(px)-px)/sx);
            y+=(float)((Math.round(py)-py)/sy);
        }
        super.render(italic,x,y,m,buffer,r,g,b,a,light);
    }
}
