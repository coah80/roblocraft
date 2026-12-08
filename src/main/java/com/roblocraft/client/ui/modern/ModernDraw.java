package com.roblocraft.client.ui.modern;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.roblocraft.client.ui.UiDraw;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import java.util.List;

public final class ModernDraw {
    public static boolean mouseDown;
    private ModernDraw(){}
    public static final String REGULAR="regular",MEDIUM="medium",BOLD="bold",CHAT="chat";
    public static final int SURFACE=0x121215,CHAT_SURFACE=0x191B1D,EMPHASIS=0xFFF7F7F8,CONTENT=0xFFD5D7DD,MUTED=0xFFBCBEC8,ACTION=0xFF335FFF,ACTION_TEXT=0xFFEBF1FF,STATE_04=0x0AD0D9FB,STATE_08=0x14D0D9FB,STATE_12=0x1FD0D9FB,STATE_16=0x29D0D9FB;
    public static final int TEXT_EMPHASIS=0xFFFFFFFF,TEXT_DEFAULT=0xFFBDBEBE,TEXT_MUTED=0xB3FFFFFF,ICON_EMPHASIS=0xFFFFFFFF;
    public static final int UI_CONTRAST=0xB3000000,ON_HOVER=0x1AFFFFFF,ON_PRESS=0x4D000000,DIVIDER=0x33FFFFFF,OVERLAY=0x80000000;
    public static final int BACKGROUND_DEFAULT=0xFF232527,BACKGROUND_CONTRAST=0xFF191B1D,BACKGROUND_UI_DEFAULT=0xFF393B3D,UI_DEFAULT=0xFF656668;
    public static final int SIZE_900=36,SIZE_1100=44,SIZE_600=24,SIZE_700=28,SIZE_1400=56,RADIUS_SMALL=4,RADIUS_MEDIUM=8,RADIUS_LARGE=12;
    public static final double ASCENDER=980/1260.0;
    private static final double SPRING_RATE=2*Math.PI/.15,SPRING_DAMP=1.1;
    private static final char FF=0xFB00,FI=0xFB01,FL=0xFB02;
    private static float opacity=1;
    private static final java.util.ArrayDeque<int[]> CLIPS=new java.util.ArrayDeque<>();
    public static void opacity(float value){opacity=value;RenderSystem.setShaderColor(1,1,1,value);}
    public static int alpha(int argb,double alpha){return ((int)Math.round(Math.clamp(alpha,0,1)*255)<<24)|(argb&0xFFFFFF);}
    public static int fade(int argb,double keep){int a=argb>>>24;return ((int)Math.round(a*Math.clamp(keep,0,1))<<24)|(argb&0xFFFFFF);}
    public static int ascender(int size){return Math.round((float)(980f*(size+1)/1260));}
    public static int surface(int rgb,double alpha){return alpha(rgb,1-(1-alpha)*com.roblocraft.client.ui.UiConfig.backgroundTransparency);}
    public static int chatDrop(int size){return Math.round(968f*(size+1)/1219)-ascender(size);}
    public static ResourceLocation font(int size,String weight){return ResourceLocation.fromNamespaceAndPath("roblocraft",(CHAT.equals(weight)?"montserrat_medium_":"buildersans_"+weight+"_")+Math.clamp(size,9,60));}
    static String ligatures(String s,String weight){
        if(s.indexOf('f')<0)return s;
        boolean chat=CHAT.equals(weight);StringBuilder out=new StringBuilder(s.length());
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i),n=i+1<s.length()?s.charAt(i+1):0;
            if(c=='f'&&n=='f'&&!chat){out.append(FF);i++;}
            else if(c=='f'&&n=='i'){out.append(FI);i++;}
            else if(c=='f'&&n=='l'){out.append(FL);i++;}
            else out.append(c);
        }
        return out.toString();
    }
    public static Component text(String s,int size,String weight){return Component.literal(ligatures(s,weight)).withStyle(Style.EMPTY.withFont(font(size,weight)));}
    private static FormattedCharSequence plain(String s,int size,String weight){return FormattedCharSequence.forward(ligatures(s,weight),Style.EMPTY.withFont(font(size,weight)));}
    public static float snap(float v){float d=com.roblocraft.client.ui.RobloxFonts.density();return (float)Math.floor(v*d+.5f)/d;}
    public static int width(String s,int size,String weight){return width(plain(s,size,weight));}
    public static int width(FormattedCharSequence s){return (int)Math.ceil(com.roblocraft.client.ui.RobloxTextRun.width(Minecraft.getInstance().font,s));}
    public static List<FormattedCharSequence> wrap(String s,int size,String weight,int width){
        List<FormattedCharSequence> out=new java.util.ArrayList<>();
        for(String paragraph:s.split("\n",-1))for(int[] range:ModernChat.ChatWindowWrap.wrap(paragraph,size,weight,width))out.add(plain(paragraph.substring(range[0],range[1]).stripTrailing(),size,weight));
        return out;
    }
    private static float[] place(float x,float y,float w,float h,int size,int lines,int textWidth,XAlign xa,YAlign ya){
        int height=size*lines;
        float left=xa==XAlign.CENTER?snap(x+w/2)-Math.floorDiv(textWidth,2):xa==XAlign.RIGHT?snap(x+w-textWidth):snap(x);
        float top=ya==YAlign.CENTER?snap(y+(h-height)/2):ya==YAlign.BOTTOM?snap(y+h-height):snap(y);
        return new float[]{left,top+ascender(size)-7,top};
    }
    static void draw(GuiGraphics g,FormattedCharSequence s,float px,float py,int color){
        g.flush();g.pose().pushPose();g.pose().translate(px,py,0);g.drawString(Minecraft.getInstance().font,s,0,0,color,false);g.pose().popPose();
    }
    public static void label(GuiGraphics g,String s,float x,float y,float w,float h,int size,String weight,int color,XAlign xa,YAlign ya){label(g,plain(s,size,weight),x,y,w,h,size,color,xa,ya);}
    public static void label(GuiGraphics g,FormattedCharSequence s,float x,float y,float w,float h,int size,int color,XAlign xa,YAlign ya){
        if(color>>>24<4)return;float[] p=place(x,y,w,h,size,1,width(s),xa,ya);draw(g,s,p[0],p[1],color);
    }
    public static void stroked(GuiGraphics g,FormattedCharSequence s,float x,float y,float w,float h,int size,int color,int stroke,XAlign xa,YAlign ya){
        float[] p=place(x,y,w,h,size,1,width(s),xa,ya);
        if(stroke>>>24>=13)for(int[] o:new int[][]{{-1,-1},{1,-1},{-1,1},{1,1}})draw(g,s,p[0]+o[0],p[1]+o[1],stroke);
        if(color>>>24>3)draw(g,s,p[0],p[1],color);
    }
    public static int wrapped(GuiGraphics g,String s,float x,float y,float w,float h,int size,String weight,int color,XAlign xa,YAlign ya,int maxLines){
        var lines=wrap(s,size,weight,(int)w);if(lines.size()>maxLines)lines=lines.subList(0,maxLines);
        float[] p=place(x,y,w,h,size,Math.max(1,lines.size()),0,xa,ya);float top=p[2];
        for(var line:lines){label(g,line,x,top,w,size,size,color,xa,YAlign.TOP);top+=size;}
        return lines.size();
    }
    public static void fitted(GuiGraphics g,String s,float x,float y,float w,float h,int size,String weight,int color,XAlign xa,YAlign ya){
        int use=size;while(use>9&&width(s,use,weight)>w)use--;
        if(width(s,use,weight)>w){var font=Minecraft.getInstance().font;int dots=width("...",use,weight);String cut=font.plainSubstrByWidth(s,Math.max(0,(int)w-dots));s=cut+"...";}
        label(g,s,x,y,w,h,use,weight,color,xa,ya);
    }
    public static String truncate(String s,int size,String weight,int w){
        if(width(s,size,weight)<=w)return s;var font=Minecraft.getInstance().font;int dots=width("…",size,weight);return font.plainSubstrByWidth(s,Math.max(0,w-dots))+"…";
    }

    private static float[] path(float x,float y,float w,float h,float r,float inset){
        float round=Math.min(r,Math.min(w,h)/2),rr=Math.max(0,round-inset),x0=x+inset,y0=y+inset,x1=x+w-inset,y1=y+h-inset;
        if(x1<x0){x0=x1=(x0+x1)/2;}if(y1<y0){y0=y1=(y0+y1)/2;}
        int steps=round<=0?1:round<4?3:round<12?6:round<28?10:16;float[] out=new float[4*(steps+1)*2];int k=0;
        float[][] c={{x1-rr,y0+rr,-90},{x1-rr,y1-rr,0},{x0+rr,y1-rr,90},{x0+rr,y0+rr,180}};
        for(float[] cc:c)for(int i=0;i<=steps;i++){double a=Math.toRadians(cc[2]+90.0*i/steps);out[k++]=cc[0]+(float)Math.cos(a)*rr;out[k++]=cc[1]+(float)Math.sin(a)*rr;}
        return out;
    }
    private static void begin(){RenderSystem.setShader(GameRenderer::getPositionColorShader);RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableCull();RenderSystem.disableDepthTest();}
    private static void end(){RenderSystem.enableDepthTest();RenderSystem.enableCull();}
    public static void roundRect(GuiGraphics g,float x,float y,float w,float h,float r,int argb){
        if(w<=0||h<=0||argb>>>24==0)return;g.flush();Matrix4f m=g.pose().last().pose();
        float x0=snap(x),y0=snap(y);w=snap(x+w)-x0;h=snap(y+h)-y0;x=x0;y=y0;
        float[] inner=path(x,y,w,h,r,.5f),outer=path(x,y,w,h,r,-.5f);int n=inner.length/2;int clear=argb&0xFFFFFF;
        begin();
        var fan=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN,DefaultVertexFormat.POSITION_COLOR);
        fan.addVertex(m,x+w/2,y+h/2,0).setColor(argb);for(int i=0;i<=n;i++){int j=i%n;fan.addVertex(m,inner[2*j],inner[2*j+1],0).setColor(argb);}
        BufferUploader.drawWithShader(fan.buildOrThrow());
        var strip=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_STRIP,DefaultVertexFormat.POSITION_COLOR);
        for(int i=0;i<=n;i++){int j=i%n;strip.addVertex(m,inner[2*j],inner[2*j+1],0).setColor(argb);strip.addVertex(m,outer[2*j],outer[2*j+1],0).setColor(clear);}
        BufferUploader.drawWithShader(strip.buildOrThrow());
        end();
    }
    public static void roundStroke(GuiGraphics g,float x,float y,float w,float h,float r,float thickness,int argb){
        if(w<=0||h<=0||argb>>>24==0)return;g.flush();Matrix4f m=g.pose().last().pose();int clear=argb&0xFFFFFF;
        float x0=snap(x),y0=snap(y);w=snap(x+w)-x0;h=snap(y+h)-y0;x=x0;y=y0;
        float[] a=path(x,y,w,h,r,-.5f),b=path(x,y,w,h,r,0),c=path(x,y,w,h,r,thickness),d=path(x,y,w,h,r,thickness+.5f);int n=b.length/2;
        begin();
        var s1=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_STRIP,DefaultVertexFormat.POSITION_COLOR);
        for(int i=0;i<=n;i++){int j=i%n;s1.addVertex(m,a[2*j],a[2*j+1],0).setColor(clear);s1.addVertex(m,b[2*j],b[2*j+1],0).setColor(argb);}
        BufferUploader.drawWithShader(s1.buildOrThrow());
        var s2=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_STRIP,DefaultVertexFormat.POSITION_COLOR);
        for(int i=0;i<=n;i++){int j=i%n;s2.addVertex(m,b[2*j],b[2*j+1],0).setColor(argb);s2.addVertex(m,c[2*j],c[2*j+1],0).setColor(argb);}
        BufferUploader.drawWithShader(s2.buildOrThrow());
        var s3=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_STRIP,DefaultVertexFormat.POSITION_COLOR);
        for(int i=0;i<=n;i++){int j=i%n;s3.addVertex(m,c[2*j],c[2*j+1],0).setColor(argb);s3.addVertex(m,d[2*j],d[2*j+1],0).setColor(clear);}
        BufferUploader.drawWithShader(s3.buildOrThrow());
        end();
    }
    public static void diamond(GuiGraphics g,float cx,float cy,float half,int argb){
        if(argb>>>24==0)return;g.flush();Matrix4f m=g.pose().last().pose();int clear=argb&0xFFFFFF;float in=half-.7071f,out=half+.7071f;
        float[][] dir={{0,-1},{1,0},{0,1},{-1,0},{0,-1}};
        begin();
        var fan=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN,DefaultVertexFormat.POSITION_COLOR);
        fan.addVertex(m,cx,cy,0).setColor(argb);for(float[] d:dir)fan.addVertex(m,cx+d[0]*in,cy+d[1]*in,0).setColor(argb);
        BufferUploader.drawWithShader(fan.buildOrThrow());
        var strip=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_STRIP,DefaultVertexFormat.POSITION_COLOR);
        for(float[] d:dir){strip.addVertex(m,cx+d[0]*in,cy+d[1]*in,0).setColor(argb);strip.addVertex(m,cx+d[0]*out,cy+d[1]*out,0).setColor(clear);}
        BufferUploader.drawWithShader(strip.buildOrThrow());
        end();
    }
    public static void circle(GuiGraphics g,float cx,float cy,float radius,int argb){roundRect(g,cx-radius,cy-radius,radius*2,radius*2,radius,argb);}
    public static void image(GuiGraphics g,ResourceLocation texture,float x,float y,float w,float h,int u,int v,int uw,int vh,int texW,int texH,float alpha,int tint){
        if(texture==null||w<=0||h<=0||alpha<=0)return;g.flush();
        RenderSystem.setShaderColor(((tint>>16)&255)/255f,((tint>>8)&255)/255f,(tint&255)/255f,alpha*opacity);RenderSystem.disableDepthTest();RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale(w/uw,h/vh,1);
        g.blit(texture,0,0,uw,vh,u,v,uw,vh,texW,texH);
        g.pose().popPose();g.flush();RenderSystem.setShaderColor(1,1,1,opacity);RenderSystem.disableBlend();RenderSystem.enableDepthTest();
    }
    public static void image(GuiGraphics g,ResourceLocation texture,float x,float y,float w,float h,float alpha,int tint){
        if(texture==null)return;int[] s=ModernAssets.size(key(texture));float x0=snap(x),y0=snap(y);image(g,texture,x0,y0,snap(x+w)-x0,snap(y+h)-y0,0,0,s[0],s[1],s[0],s[1],alpha,tint);
    }
    private static String key(ResourceLocation texture){return texture.getPath().startsWith("modern/")?texture.getPath().substring(7):texture.getPath();}
    public static void texture(GuiGraphics g,String key,float x,float y,float w,float h,float alpha,int tint){
        var t=ModernAssets.texture(key);if(t==null)return;int[] s=ModernAssets.size(key);float x0=snap(x),y0=snap(y);image(g,t,x0,y0,snap(x+w)-x0,snap(y+h)-y0,0,0,s[0],s[1],s[0],s[1],alpha,tint);
    }
    public static void nine(GuiGraphics g,String key,float x,float y,float w,float h,int l,int t,int r,int b,float alpha,int tint){
        var tex=ModernAssets.texture(key);if(tex==null)return;int[] s=ModernAssets.size(key);int tw=s[0],th=s[1];
        float[] dx={x,x+l,x+w-r,x+w},dy={y,y+t,y+h-b,y+h};int[] xs={0,l,tw-r,tw},ys={0,t,th-b,th};
        for(int i=0;i<3;i++)for(int j=0;j<3;j++)if(dx[i+1]>dx[i]&&dy[j+1]>dy[j]&&xs[i+1]>xs[i]&&ys[j+1]>ys[j])image(g,tex,dx[i],dy[j],dx[i+1]-dx[i],dy[j+1]-dy[j],xs[i],ys[j],xs[i+1]-xs[i],ys[j+1]-ys[j],tw,th,alpha,tint);
    }
    public static void nineRect(GuiGraphics g,String key,int u,int v,int uw,int vh,float x,float y,float w,float h,int l,int t,int r,int b,float alpha,int tint){nineRect(g,key,u,v,uw,vh,x,y,w,h,l,t,r,b,1,alpha,tint);}
    public static void nineRect(GuiGraphics g,String key,int u,int v,int uw,int vh,float x,float y,float w,float h,int l,int t,int r,int b,float scale,float alpha,int tint){
        var tex=ModernAssets.texture(key);if(tex==null)return;int[] s=ModernAssets.size(key);
        float x0=snap(x),y0=snap(y),x1=snap(x+w),y1=snap(y+h);
        float[] dx={x0,x0+l*scale,x1-r*scale,x1},dy={y0,y0+t*scale,y1-b*scale,y1};int[] xs={u,u+l,u+uw-r,u+uw},ys={v,v+t,v+vh-b,v+vh};
        for(int i=0;i<3;i++)for(int j=0;j<3;j++)if(dx[i+1]>dx[i]&&dy[j+1]>dy[j]&&xs[i+1]>xs[i]&&ys[j+1]>ys[j])image(g,tex,dx[i],dy[j],dx[i+1]-dx[i],dy[j+1]-dy[j],xs[i],ys[j],xs[i+1]-xs[i],ys[j+1]-ys[j],s[0],s[1],alpha,tint);
    }
    public static boolean icon(GuiGraphics g,String name,float x,float y,float size,float alpha,int tint){
        if(ModernAssets.ready()&&BuilderIcons.draw(g,name,x,y,size,alpha,tint))return true;
        var icon=ModernAssets.icon(name);if(icon==null)return false;
        image(g,icon.sheet(),x,y,size,size,icon.x(),icon.y(),icon.w(),icon.h(),icon.sheetW(),icon.sheetH(),alpha,tint);return true;
    }
    public static void glyph(GuiGraphics g,String name,float x,float y,float size,float alpha,int tint){if(ModernAssets.ready())BuilderIcons.named(g,name,false,x,y,size,alpha,tint);}
    public static void filled(GuiGraphics g,String name,float x,float y,float size,float alpha,int tint){if(ModernAssets.ready())BuilderIcons.named(g,name,true,x,y,size,alpha,tint);}
    public static void scaledGlyph(GuiGraphics g,String name,float cx,float cy,float size,float scale,float alpha,int tint){if(scale<=.01f||alpha<=0)return;g.pose().pushPose();g.pose().translate(cx,cy,0);g.pose().scale(scale,scale,1);glyph(g,name,-size/2,-size/2,size,alpha,tint);g.pose().popPose();}
    public static void topbarIcon(GuiGraphics g,String name,float x,float y,float size,float alpha,int tint){
        var t=ModernAssets.topbar(name);if(t==null)return;image(g,t,x,y,size,size,alpha,tint);
    }
    public static void fill(GuiGraphics g,int x,int y,int r,int b,int argb){UiDraw.fill(g,x,y,r,b,argb);}
    public static void fill(GuiGraphics g,float x,float y,float r,float b,int argb){
        float x0=snap(x),y0=snap(y),x1=snap(r),y1=snap(b);if(x1<=x0||y1<=y0||argb>>>24==0)return;g.flush();Matrix4f m=g.pose().last().pose();
        begin();
        var quad=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
        quad.addVertex(m,x0,y0,0).setColor(argb);quad.addVertex(m,x0,y1,0).setColor(argb);quad.addVertex(m,x1,y1,0).setColor(argb);quad.addVertex(m,x1,y0,0).setColor(argb);
        BufferUploader.drawWithShader(quad.buildOrThrow());
        end();
    }
    public static void boxGlyph(GuiGraphics g,String name,float x,float y,float w,float h,int size,float alpha,int tint){glyph(g,name,snap(x+w/2)-Math.floorDiv(size+1,2),y+(h-size)/2,size,alpha,tint);}
    private static void scissor(int[] box){RenderSystem.enableScissor(box[0],Minecraft.getInstance().getWindow().getHeight()-box[3],Math.max(0,box[2]-box[0]),Math.max(0,box[3]-box[1]));}
    public static void clip(GuiGraphics g,float x,float y,float r,float b){
        float scale=com.roblocraft.client.ui.UiConfig.scale();g.flush();
        int[] box={(int)Math.floor(x*scale+.5f),(int)Math.floor(y*scale+.5f),(int)Math.floor(r*scale+.5f),(int)Math.floor(b*scale+.5f)};
        var outer=CLIPS.peek();if(outer!=null)box=new int[]{Math.max(box[0],outer[0]),Math.max(box[1],outer[1]),Math.min(box[2],outer[2]),Math.min(box[3],outer[3])};
        CLIPS.push(box);scissor(box);
    }
    public static void unclip(GuiGraphics g){g.flush();CLIPS.poll();var outer=CLIPS.peek();if(outer==null)RenderSystem.disableScissor();else scissor(outer);}
    public static double spring(double from,double to,double t,double frequency,double damping){
        if(t>=1)return to;double omega=2*Math.PI*frequency,e=Math.exp(-damping*omega*t);double x=1-e*(1+damping*omega*t);return from+(to-from)*Math.clamp(x,0,1);
    }
    public static double ease(double t){t=Math.clamp(t,0,1);return 1-Math.pow(1-t,3);}
    public static double spring(double seconds){double t=Math.clamp(seconds,0,1),decay=SPRING_RATE*SPRING_DAMP,beat=SPRING_RATE*Math.sqrt(SPRING_DAMP*SPRING_DAMP-1);return Math.clamp(1-Math.exp(-decay*t)*(Math.cosh(beat*t)+decay/beat*Math.sinh(beat*t)),0,1);}
    public static double shepardHealth(double pct){int rgb=com.roblocraft.ui.UiMath.healthColor(pct);return rgb;}
}
