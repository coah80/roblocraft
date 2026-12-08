package com.roblocraft.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import com.roblocraft.gear.GearItem;
import com.mojang.blaze3d.systems.RenderSystem;
import com.roblocraft.ui.TextLayout;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;

public final class UiDraw {
    /** Roblox blue accent shared by tabs, primary buttons and focused fields. */
    public static final int ACCENT=0xFF32B5FF,OUTLINE=0xFF0C0C0C,PANEL=0xFF232323,MUTED=0xFFB4B4B4;
    /** Minecraft-style raised frame: 1px outline, 2px light top/left and dark bottom/right bevel. */
    public static void frame(GuiGraphics g,int x,int y,int r,int b,int fill,int light,int dark){
        fill(g,x,y,r,b,OUTLINE);fill(g,x+1,y+1,r-1,b-1,fill);
        fill(g,x+1,y+1,r-1,y+3,light);fill(g,x+1,y+1,x+3,b-1,light);
        fill(g,x+1,b-3,r-1,b-1,dark);fill(g,r-3,y+1,r-1,b-1,dark);
    }
    public static void panel(GuiGraphics g,int x,int y,int r,int b){frame(g,x,y,r,b,PANEL,0xFF3A3A3A,0xFF141414);}
    /** Sunken box for text fields and preview wells; the outline turns accent blue while focused. */
    public static void inset(GuiGraphics g,int x,int y,int r,int b,int fill,boolean focused){
        fill(g,x,y,r,b,focused?ACCENT:OUTLINE);fill(g,x+1,y+1,r-1,b-1,fill);
        fill(g,x+1,y+1,r-1,y+3,0xFF101010);fill(g,x+1,y+1,x+3,b-1,0xFF101010);
        fill(g,x+1,b-3,r-1,b-1,0xFF474747);fill(g,r-3,y+1,r-1,b-1,0xFF474747);
    }
    public static void separator(GuiGraphics g,int x,int y,int r){fill(g,x,y,r,y+1,OUTLINE);fill(g,x,y+1,r,y+2,0xFF3A3A3A);}
    /** SettingsHub MakeStyledButton art: MenuButton 9-slice (8,6,46,44) of a 54x54 image; MenuButtonSelected while hovered or selected. */
    public static void menuButton(GuiGraphics g,int x,int y,int w,int h,boolean selected,float alpha){nine(g,"settings/menubarassets/menubutton"+(selected?"selected":""),x,y,w,h,54,54,8,6,8,10,alpha);}
    /** MenuBackground bar, slice (4,4,6,6) of a 10x10 image. */
    public static void menuBar(GuiGraphics g,int x,int y,int w,int h){nine(g,"settings/menubarassets/menubackground",x,y,w,h,10,10,4,4,4,4);}
    /** MenuSelection underline of the active tab, slice (3,1,4,5) of a 7x6 image. */
    public static void menuSelection(GuiGraphics g,int x,int y,int w,int h){nine(g,"settings/menubarassets/menuselection",x,y,w,h,7,6,3,1,3,1);}
    /** Shadowless wrapped text for menu labels (the bitmap typesetter draws no shadow). */
    public static void wrappedFlat(GuiGraphics g,String s,int x,int y,int w,int h,int size,int color,boolean bold,XAlign xa,YAlign ya){wrappedFlat(g,s,x,y,w,h,size,color,bold,xa,ya,Integer.MAX_VALUE);}
    /** TextWrapped label: lines past {@code maxLines} are dropped the way a fixed-height Roblox TextLabel cuts them. */
    public static void wrappedFlat(GuiGraphics g,String s,int x,int y,int w,int h,int size,int color,boolean bold,XAlign xa,YAlign ya,int maxLines){
        var lines=split(s,size,bold,w);if(lines.size()>maxLines)lines=lines.subList(0,maxLines);
        var pos=TextLayout.place(x,y,w,h,size,Math.max(1,lines.size()),0,xa,ya);
        int top=Math.round(pos.baseline()-TextLayout.ascender(size));
        for(var line:lines){flatText(g,line,x,top,w,size,size,color,xa,YAlign.TOP);top+=size;}
    }
    /** ScrollingFrame vertical scrollbar: a 12 px thumb of scroll-top/middle/bottom (14 px art) at the right edge, height viewH/canvasH*viewH (min 25), no track. */
    public static void scrollbar(GuiGraphics g,int right,int y,int viewH,int canvasH,int pos){
        if(canvasH<=viewH)return;
        int max=canvasH-viewH,bar=Math.max(25,Math.round((float)viewH/canvasH*viewH)),by=y+Math.round((viewH-bar)*(float)Math.clamp(pos,0,max)/max),x=right-12;
        image(g,"settings/scroll/scroll-top",x,by,12,12,14,14);image(g,"settings/scroll/scroll-middle",x,by+12,12,bar-24,14,2);image(g,"settings/scroll/scroll-bottom",x,by+bar-12,12,12,14,14);
    }
    public static ResourceLocation texture(String path){return ResourceLocation.fromNamespaceAndPath("roblocraft","textures/ui/"+path.toLowerCase()+".png");}
    public static Component text(String s,boolean bold){return text(s,14,bold);}
    public static Component text(String s,int size,boolean bold){return Component.literal(ComplexScripts.shape(EmojiSequences.apply(sourceLigatures(s)))).withStyle(Style.EMPTY.withFont(sourceFont(size,bold?"bold":"regular")));}
    public static ResourceLocation sourceFont(int size,String weight){return ResourceLocation.fromNamespaceAndPath("roblocraft",(UiStyle.modern()?"sourcepro_":"sourcesans_")+weight+"_"+size);}
    public static String sourceLigatures(String s){
        if(s.indexOf('f')<0||!UiStyle.modern()||!com.roblocraft.client.ui.modern.ModernAssets.fontsReady())return s;
        StringBuilder out=new StringBuilder(s.length());
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i),n=i+1<s.length()?s.charAt(i+1):0,m=i+2<s.length()?s.charAt(i+2):0;
            if(c=='f'&&n=='f'&&m=='t'){out.append(SourceSansGlyphProvider.FFT_LIGATURE);i+=2;}
            else if(c=='f'&&n=='f'){out.append(SourceSansGlyphProvider.FF_LIGATURE);i++;}
            else if(c=='f'&&n=='t'){out.append(SourceSansGlyphProvider.FT_LIGATURE);i++;}
            else out.append(c);
        }
        return out.toString();
    }
    public static int width(String s,int size,boolean bold){return width(text(s,size,bold).getVisualOrderText());}
    public static int width(net.minecraft.util.FormattedCharSequence s){var font=Minecraft.getInstance().font;return UiStyle.modern()?(int)Math.ceil(RobloxTextRun.width(font,s)):font.width(s);}
    public static java.util.List<net.minecraft.util.FormattedCharSequence> split(String s,int size,boolean bold,int w){
        if(!UiStyle.modern())return Minecraft.getInstance().font.split(text(s,size,bold),w);
        var out=new java.util.ArrayList<net.minecraft.util.FormattedCharSequence>();
        for(String paragraph:s.split("\n",-1))for(int[] range:com.roblocraft.client.ui.modern.ModernChat.ChatWindowWrap.wrap(paragraph,w,part->width(part,size,bold)))out.add(text(paragraph.substring(range[0],range[1]),size,bold).getVisualOrderText());
        return out;
    }
    /** A one-line label that must stay inside {@code w}: the largest size from {@code size} down to 12 that fits, then the text cut to width with an ellipsis at 12. */
    public static void fittedFlat(GuiGraphics g,String s,int x,int y,int w,int h,int size,int color,boolean bold,XAlign xa,YAlign ya){
        int use=size;while(use>12&&width(s,use,bold)>w)use-=2;
        if(width(s,use,bold)>w){var font=Minecraft.getInstance().font;int dots=width("...",use,bold);s=font.plainSubstrByWidth(s,Math.max(0,w-dots))+"...";}
        flatText(g,s,x,y,w,h,use,color,bold,xa,ya);
    }
    public static void text(GuiGraphics g,String s,int x,int y,int w,int h,int size,int color,boolean bold,TextLayout.XAlign xa,TextLayout.YAlign ya){
        text(g,text(s,size,bold).getVisualOrderText(),x,y,w,h,size,color,xa,ya);
    }
    public static void text(GuiGraphics g,net.minecraft.util.FormattedCharSequence s,int x,int y,int w,int h,int size,int color,TextLayout.XAlign xa,TextLayout.YAlign ya){
        text(g,s,x,y,w,h,size,color,xa,ya,false);
    }
    /** Same as {@link #text}: the bitmap typesetter has no drop shadow, so no UiDraw text is shadowed. */
    public static void flatText(GuiGraphics g,String s,int x,int y,int w,int h,int size,int color,boolean bold,TextLayout.XAlign xa,TextLayout.YAlign ya){
        text(g,text(s,size,bold).getVisualOrderText(),x,y,w,h,size,color,xa,ya,false);
    }
    public static void flatText(GuiGraphics g,net.minecraft.util.FormattedCharSequence s,int x,int y,int w,int h,int size,int color,TextLayout.XAlign xa,TextLayout.YAlign ya){text(g,s,x,y,w,h,size,color,xa,ya,false);}
    /** Roblox TextStroke (TypesetterBitmap kBorderOffsets): the glyphs repeated on the four diagonals in {@code stroke} (only when its alpha byte is >= 13, i.e. > 0.05), then the fill on top. */
    public static void stroked(GuiGraphics g,net.minecraft.util.FormattedCharSequence s,int x,int y,int w,int h,int size,int color,int stroke,TextLayout.XAlign xa,TextLayout.YAlign ya){
        if(stroke>>>24>=13)for(int[] o:new int[][]{{-1,-1},{1,-1},{-1,1},{1,1}})text(g,s,x+o[0],y+o[1],w,h,size,stroke,xa,ya,false);
        if(color>>>24>3)text(g,s,x,y,w,h,size,color,xa,ya,false);
    }
    public static void stroked(GuiGraphics g,String s,int x,int y,int w,int h,int size,int color,int stroke,boolean bold,TextLayout.XAlign xa,TextLayout.YAlign ya){stroked(g,text(s,size,bold).getVisualOrderText(),x,y,w,h,size,color,stroke,xa,ya);}
    private static void text(GuiGraphics g,net.minecraft.util.FormattedCharSequence s,int x,int y,int w,int h,int size,int color,TextLayout.XAlign xa,TextLayout.YAlign ya,boolean shadow){
        var pos=TextLayout.place(x,y,w,h,size,1,width(s),xa,ya);
        g.flush();g.pose().pushPose();g.pose().translate(pos.x(),pos.y(),0);
        g.drawString(Minecraft.getInstance().font,s,0,0,color,shadow);g.pose().popPose();
    }
    public static void wrapped(GuiGraphics g,String s,int x,int y,int w,int h,int size,int color,boolean bold,TextLayout.XAlign xa,TextLayout.YAlign ya){
        var lines=split(s,size,bold,w);
        var pos=TextLayout.place(x,y,w,h,size,Math.max(1,lines.size()),0,xa,ya);
        int top=Math.round(pos.baseline()-TextLayout.ascender(size));
        for(var line:lines){text(g,line,x,top,w,size,size,color,xa,TextLayout.YAlign.TOP);top+=size;}
    }
    public static void fill(GuiGraphics g,int x,int y,int r,int b,int color){g.flush();g.fill(net.minecraft.client.renderer.RenderType.guiOverlay(),x,y,r,b,color);g.flush();}
    public static int width(){return Math.round(Minecraft.getInstance().getWindow().getWidth()/UiConfig.scale());}
    public static int height(){return Math.round(Minecraft.getInstance().getWindow().getHeight()/UiConfig.scale());}
    public static void begin(GuiGraphics g){RobloxFonts.sync(g);g.pose().pushPose();g.pose().translate(0,0,3000);float scale=UiConfig.scale()/(float)Minecraft.getInstance().getWindow().getGuiScale();g.pose().scale(scale,scale,1);}
    public static void end(GuiGraphics g){g.flush();g.pose().popPose();}
    public static void image(GuiGraphics g,String path,int x,int y,int w,int h,int tw,int th,float alpha){g.flush();RenderSystem.setShaderColor(1,1,1,alpha);image(g,path,x,y,w,h,tw,th);RenderSystem.setShaderColor(1,1,1,1);}
    public static void image(GuiGraphics g,String path,int x,int y,int w,int h,int tw,int th){g.flush();RenderSystem.disableDepthTest();RenderSystem.enableBlend();g.blit(texture(path),x,y,w,h,0,0,tw,th,tw,th);RenderSystem.disableBlend();RenderSystem.enableDepthTest();}
    public static void nine(GuiGraphics g,String path,int x,int y,int w,int h,int tw,int th,int l,int t,int r,int b,float alpha){g.flush();RenderSystem.setShaderColor(1,1,1,alpha);nine(g,path,x,y,w,h,tw,th,l,t,r,b);RenderSystem.setShaderColor(1,1,1,1);}
    public static void nine(GuiGraphics g,String path,int x,int y,int w,int h,int tw,int th,int l,int t,int r,int b){
        int[] xs={0,l,tw-r,tw},ys={0,t,th-b,th},dx={x,x+l,x+w-r,x+w},dy={y,y+t,y+h-b,y+h};
        g.flush();RenderSystem.disableDepthTest();RenderSystem.enableBlend();for(int i=0;i<3;i++)for(int j=0;j<3;j++)g.blit(texture(path),dx[i],dy[j],dx[i+1]-dx[i],dy[j+1]-dy[j],xs[i],ys[j],xs[i+1]-xs[i],ys[j+1]-ys[j],tw,th);RenderSystem.disableBlend();RenderSystem.enableDepthTest();
    }
    /** Backpack.lua slot: a flat square, 1F1F1F at 0.5 when locked (closed hotbar, or no tool) and opaque 313131 when {@code open} makes a tool draggable. */
    public static void slot(GuiGraphics g,ItemStack stack,int index,int x,int y,boolean open,boolean selected){
        fill(g,x,y,x+60,y+60,open&&!stack.isEmpty()?0xFF313131:0x801F1F1F);
        int pad=UiStyle.modern()?1:6,box=60-pad*2;
        if(!stack.isEmpty()){
            g.pose().pushPose();g.pose().translate(x+6,y+6,20);g.pose().scale(3,3,1);
            var tool=com.roblocraft.luau.client.ToolClient.from(stack);if(tool!=null){var icon=com.roblocraft.luau.client.ToolClient.texture(tool.textureId);if(icon!=null){RenderSystem.enableBlend();g.blit(icon,0,0,16,16,0,0,16,16,16,16);RenderSystem.disableBlend();}else{g.pose().popPose();CoreGui.clip(g,x+pad,y+pad,x+pad+box,y+pad+box);wrapped(g,stack.getHoverName().getString(),x+pad,y+pad,box,box,14,-1,false,XAlign.CENTER,YAlign.CENTER);CoreGui.unclip(g);g.pose().pushPose();}}else if(stack.getItem() instanceof GearItem gear){RenderSystem.enableBlend();g.blit(ResourceLocation.fromNamespaceAndPath("roblocraft","textures/item/"+gear.kind.id+".png"),0,0,16,16,0,0,128,128,128,128);RenderSystem.disableBlend();}else g.renderItem(stack,0,0);
            g.pose().popPose();
        }
        if(index>=0){int key=com.roblocraft.luau.client.ToolClient.hotbarKey(index);flatText(g,""+((key+1)%10),x,y,9,9,14,0xFFFFFFFF,false,XAlign.CENTER,YAlign.CENTER);}
        if(selected){int c=0xFF5A8EE9;fill(g,x,y,x+60,y+6,c);fill(g,x,y+54,x+60,y+60,c);fill(g,x,y,x+6,y+60,c);fill(g,x+54,y,x+60,y+60,c);}
        if(stack.getCount()>1){g.pose().pushPose();g.pose().translate(0,0,400);flatText(g,""+stack.getCount(),x+3,y+41,54,16,14,0xFFFFFFFF,false,XAlign.RIGHT,YAlign.BOTTOM);g.pose().popPose();}
    }
}
