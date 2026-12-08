package com.roblocraft.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.roblocraft.client.roblox.AvatarPreview;
import com.roblocraft.client.roblox.InspectData;
import com.roblocraft.client.roblox.RobloxNames;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;
import java.util.*;

/**
 * Port of CoreScripts/Modules/InspectAndBuy, inspect only: the avatar of the inspected player in 3D, the player's name and headshot, and a grid of the items they wear (thumbnail and name cards); a card opens
 * the item's details (thumbnail, name, favorites, description, creator and type) behind a back arrow. There is no buying: the Buy, Try On and Favorite buttons are not offered.
 * Views and measurements are the Lua's CompactView / WideView / WideLandscapeView tables and InitialView, AssetList, AssetCard, AssetDetails, DetailsText, DetailsThumbnail components.
 * Version 1 of the Lua no longer mounts the avatar viewport but its view tables still reserve the slot (PlayerViewportSize), which is where the 3D avatar goes here: a deliberate deviation. The rest of the
 * layout follows InitialView: one scrolling frame holds the header and the grid (the grid frame is 2 borders narrower than the scrolling frame), here placed beside or below the avatar column.
 */
public final class InspectScreen extends UiDialogScreen {
    private enum Kind{COMPACT,WIDE,LANDSCAPE}
    /** WideView / CompactView / WideLandscapeView entries this port uses. */
    private record View(Kind kind,boolean scrim,int cards,int top,int border,int cardX,int cardY,int textMax,int closeY){}
    private static final View COMPACT=new View(Kind.COMPACT,false,3,90,20,108,157,14,-20),WIDE=new View(Kind.WIDE,true,4,50,40,190,279,18,-30),LANDSCAPE=new View(Kind.LANDSCAPE,false,4,50,20,190,279,14,-20);
    private static final int CARBON=0xFF1F2123,GRAPHITE=0xFF656668,GRAY2=0xFF757575,NAME_BACKGROUND=0xFF2C2D2F,GREEN=0xFF00B06F,PUMICE=0xFFBDBEBE,PADDING=10,BAR=36;
    private static final Map<Integer,String[]> TYPES=new HashMap<>();
    static{
        for(String row:("2|Clothing|Classic T-Shirts;8|Accessory|Hat;11|Clothing|Classic Shirts;12|Clothing|Classic Pants;17|Body|Head;18|Body|Face;19|Accessory|Gear;27|Body|Torso;28|Body|Right Arms;29|Body|Left Arms;30|Body|Left Legs;31|Body|Right Legs;"
            +"41|Accessory|Hair;42|Accessory|Face;43|Accessory|Neck;44|Accessory|Shoulder;45|Accessory|Front;46|Accessory|Back;47|Accessory|Waist;48|Animation|Climb;50|Animation|Fall;51|Animation|Idle;52|Animation|Jump;53|Animation|Run;54|Animation|Swim;55|Animation|Walk;"
            +"61|Animation|Emote;64|Accessory|T-Shirt;65|Accessory|Shirt;66|Accessory|Pants;67|Accessory|Jacket;68|Accessory|Sweater;69|Accessory|Shorts;70|Accessory|Left Shoe;71|Accessory|Right Shoe;72|Accessory|Dresses & Skirts;76|Accessory|Eyebrow;77|Accessory|Eyelash;78|Animation|Mood;79|Body|Dynamic Head").split(";")){var f=row.split("\\|");TYPES.put(Integer.parseInt(f[0]),new String[]{f[1],f[2]});}
    }
    private static boolean layered(int type){return type>=64&&type<=72||type==41||type==76||type==77;}
    private final UUID target;
    private final String name;
    private final long userId;
    private final AvatarPreview avatar=new AvatarPreview();
    private InspectData.Item detail;
    private int scroll,detailScroll,pressTarget=-1;
    private long lastInput=System.nanoTime(),lastFrame=System.nanoTime();

    public InspectScreen(UUID target){
        super("Inspect");this.target=target;var level=net.minecraft.client.Minecraft.getInstance().level;var player=level==null?null:level.getPlayerByUUID(target);
        name=player==null?"":RobloxNames.name(target,player.getGameProfile().getName());userId=UsernameClient.userId(target);
    }
    @Override public boolean isPauseScreen(){return false;}
    private View view(){int w=UiDraw.width(),h=UiDraw.height();return w<600?COMPACT:w>h&&w<800?LANDSCAPE:WIDE;}
    /** Container rectangle (MainContainer): WideView centres 70% x (95% - top bar) of the screen below the bar, the other views fill it. */
    private int[] container(View v){
        int w=UiDraw.width(),h=UiDraw.height();
        if(v.kind==Kind.WIDE){int cw=(int)Math.round(w*.7),ch=(int)Math.round(h*.95-BAR);int cy=(int)Math.round(h*.5+BAR-ch/2.0);return new int[]{(w-cw)/2,cy,cw,ch};}
        return new int[]{0,BAR,w,h-BAR};
    }
    private String category(int type){var row=TYPES.get(type);return row==null?"":row[0];}
    private String typeLabel(int type){var row=TYPES.get(type);return row==null?"":row[1];}
    private String itemName(InspectData.Item item){return item.name.isEmpty()?typeLabel(item.type):item.name;}

    // ---- text helpers ----
    private static int fit(String text,int max,int width,int height,boolean bold){for(int size=Math.min(48,Math.min(max,height));size>9;size--)if(UiDraw.width(text,size,bold)<=width)return size;return 9;}
    private static List<String> lines(String text,int size,int width,boolean bold){
        List<String> out=new ArrayList<>();for(String paragraph:text.split("\n",-1)){String line="";
            for(String word:paragraph.split(" ",-1)){String next=line.isEmpty()?word:line+" "+word;if(UiDraw.width(next,size,bold)<=width||line.isEmpty()&&word.isEmpty()){line=next;continue;}
                if(!line.isEmpty())out.add(line);line=word;while(UiDraw.width(line,size,bold)>width&&line.length()>1){int cut=line.length()-1;while(cut>1&&UiDraw.width(line.substring(0,cut),size,bold)>width)cut--;out.add(line.substring(0,cut));line=line.substring(cut);}}
            out.add(line);}
        return out;
    }
    /** TextScaled for a wrapped label: the largest size up to {@code max} whose wrapped lines fit the box (9 is the smallest font the mod has). */
    private static int fitBox(String text,int max,int width,int height,boolean bold){for(int size=Math.min(48,max);size>9;size--)if(lines(text,size,width,bold).size()*size<=height)return size;return 9;}
    /** Wrapped, shadowless text centred vertically in the box when {@code ya} is CENTER. */
    private static void wrapped(GuiGraphics g,String text,int x,int y,int w,int h,int size,int color,boolean bold,XAlign xa,YAlign ya){
        var lines=lines(text,size,w,bold);int top=ya==YAlign.CENTER?y+(h-lines.size()*size)/2:y;
        for(String line:lines){UiDraw.flatText(g,line,x,top,w,size,size,color,bold,xa,YAlign.TOP);top+=size;}
    }
    private static void tinted(GuiGraphics g,String path,int x,int y,int w,int h,int tw,int th,int rgb){
        g.flush();RenderSystem.setShaderColor((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,1);UiDraw.image(g,path,x,y,w,h,tw,th);RenderSystem.setShaderColor(1,1,1,1);
    }
    private static void picture(GuiGraphics g,ResourceLocation texture,int x,int y,int size,int source){
        g.flush();g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale(size/(float)source,size/(float)source,1);RenderSystem.enableBlend();g.blit(texture,0,0,source,source,0,0,source,source,source,source);RenderSystem.disableBlend();g.pose().popPose();
    }

    // ---- geometry ----
    /** The clip box of InitialView's ScrollingFrame, which holds the header row and the grid. */
    private record Frame(int x,int y,int w,int h){}
    private record Grid(Frame frame,int x,int y,int w,int cardW,int cardH,int cols){}
    private record Viewport(int x,int y,int w,int h){}
    private Viewport viewport(View v,int[] c){
        int b=v.border;
        if(v.kind==Kind.COMPACT){int bottom=c[1]+(int)Math.round(c[3]*.41);return new Viewport(c[0]+b,c[1]+10,c[2]-2*b,Math.max(60,bottom-c[1]-15));}
        int right=c[0]+(int)Math.round(c[2]*.33);return new Viewport(c[0]+b,c[1]+10,right-c[0]-b-10,c[3]-20);
    }
    /** InitialView: (border, 10) and (W - 2 border, H - 36) of the container; the avatar column takes the left third (or the top 41% when compact), so the frame starts after it. */
    private Frame frame(View v,int[] c){
        int b=v.border;
        if(v.kind==Kind.COMPACT){int y=c[1]+(int)Math.round(c[3]*.41)+5;return new Frame(c[0]+b,y,c[2]-2*b,c[1]+c[3]-26-y);}
        int x=c[0]+(int)Math.round(c[2]*.33)+10;return new Frame(x,c[1]+10,c[0]+c[2]-b-x,c[3]-36);
    }
    /** AssetList: the grid frame is (1, -2 border) of the scrolling frame, below the Top row and a 15 px gap; cards are floor((width - 10 gaps) / n) wide and width / 0.68 tall, capped by the view. */
    private Grid grid(View v,int[] c){
        var f=frame(v,c);int gw=f.w()-2*v.border,cols=v.cards,width=(gw-PADDING*(cols-1))/cols,cardW=Math.min(width,v.cardX),cardH=(int)Math.min(width/.68,v.cardY);
        return new Grid(f,f.x(),f.y()+v.top+15,gw,Math.max(20,cardW),Math.max(30,cardH),cols);
    }
    /** AssetList:calculateCanvasSize: rows of (card + 10) plus the Top row and the 15 px gap. */
    private int maxScroll(View v,Grid grid,int count){return Math.max(0,(count+grid.cols()-1)/grid.cols()*(grid.cardH()+PADDING)+v.top+15-grid.frame().h());}
    private int closeX(View v,int[] c){return c[0]+6;}
    private int closeY(View v,int[] c){return c[1]+v.closeY;}
    private void clip(GuiGraphics g,int x,int y,int w,int h){double scale=UiConfig.scale()/minecraft.getWindow().getGuiScale();g.flush();g.enableScissor((int)(x*scale),(int)(y*scale),(int)((x+w)*scale),(int)((y+h)*scale));}
    private static void unclip(GuiGraphics g){g.flush();g.disableScissor();}
    private int cardAt(View v,int[] c,List<InspectData.Item> items,double x,double y){
        var grid=grid(v,c);var f=grid.frame();if(!in(x,y,f.x(),f.y(),f.w(),f.h()))return -1;
        for(int i=0;i<items.size();i++){int cx=grid.x()+i%grid.cols()*(grid.cardW()+PADDING),cy=grid.y()+i/grid.cols()*(grid.cardH()+PADDING)-scroll;if(in(x,y,cx,cy,grid.cardW(),grid.cardH()))return i;}
        return -1;
    }

    // ---- drawing ----
    @Override protected void draw(GuiGraphics g,int mx,int my,float partial){
        var v=view();var c=container(v);int w=UiDraw.width(),h=UiDraw.height();
        UiDraw.fill(g,0,0,w,h,v.scrim?0xB3000000:CARBON);
        UiDraw.fill(g,c[0],c[1],c[0]+c[2],c[1]+c[3],CARBON);
        var wearing=InspectData.wearing(userId);
        if(detail==null)initial(g,v,c,wearing,mx,my);else details(g,v,c);
        UiDraw.image(g,detail==null?"inspectmenu/x":"inspectmenu/caret_tail_left",closeX(v,c),closeY(v,c),26,26,detail==null?46:52,detail==null?46:52);
        if(v.scrim)CoreGui.topbar(g,false);
    }
    private void initial(GuiGraphics g,View v,int[] c,InspectData.Wearing wearing,int mx,int my){
        int b=v.border;
        // Player viewport: Graphite well, the avatar turns by itself two seconds after the last drag.
        var vp=viewport(v,c);UiDraw.fill(g,vp.x(),vp.y(),vp.x()+vp.w(),vp.y()+vp.h(),GRAPHITE);
        long now=System.nanoTime();float dt=Math.min(.1f,(now-lastFrame)/1e9f);lastFrame=now;
        if(!avatar.dragging()&&now-lastInput>2_000_000_000L)avatar.spin((float)Math.toRadians(.7)*60*dt);
        var definition=UsernameClient.definition(target);if(definition==null)definition=UsernameClient.classic(UsernameClient.rig(target));
        clip(g,vp.x(),vp.y(),vp.w(),vp.h());
        boolean over=in(mx,my,vp.x(),vp.y(),vp.w(),vp.h());avatar.draw(g,definition,vp.x(),vp.y(),vp.w(),vp.h(),over?mx:vp.x()+vp.w()/2,over?my:vp.y()+vp.h()/2);unclip(g);
        // The scrolling frame: Top (AvatarHeadShot 48 x 48 behind the circular mask, PlayerNameLabel "<name>'s Avatar" up to 36 px) and the grid scroll together.
        var grid=grid(v,c);var f=grid.frame();var items=wearing.items;scroll=items.isEmpty()?0:Math.clamp(scroll,0,maxScroll(v,grid,items.size()));
        clip(g,f.x(),f.y(),f.w(),f.h());
        int hx=f.x(),hy=f.y()-scroll;
        UiDraw.fill(g,hx,hy,hx+48,hy+48,0xFFD8D8D8);var head=Thumbnails.headshot(userId,150);if(head!=null)picture(g,head,hx,hy,48,150);
        tinted(g,"inspectmenu/avatar_mask",hx,hy,48,48,180,180,CARBON&0xFFFFFF);
        String title=name.isEmpty()?"":name+"'s Avatar";int labelW=f.w()-2*b-58,size=fit(title,36,labelW,v.top,true);
        UiDraw.flatText(g,title,hx+58,hy,labelW,v.top,size,0xFFFFFFFF,true,XAlign.LEFT,YAlign.CENTER);
        if(items.isEmpty())skeletons(g,grid);else cards(g,v,grid,items,mx,my);
        unclip(g);
        if(wearing.done&&items.isEmpty())notWearing(g,v,c,wearing);
    }
    /** NoInventoryNotice fills the container (beside the avatar column here), a centred vertical list with 15 px padding: a square image of 25% of the smaller side, then 80% x 30% of text, 20 px at most. */
    private void notWearing(GuiGraphics g,View v,int[] c,InspectData.Wearing wearing){
        int ax=c[0],ay=c[1],aw=c[2],ah=c[3];
        if(v.kind==Kind.COMPACT){var vp=viewport(v,c);ay=vp.y()+vp.h()+5;ah=c[1]+c[3]-ay;}else{ax=frame(v,c).x();aw=c[0]+c[2]-ax;}
        int icon=(int)Math.round(Math.min(.25*aw,.25*ah)),boxW=(int)Math.round(aw*.8),boxH=(int)Math.round(ah*.3),group=icon+15+boxH,top=ay+(ah-group)/2,cx=ax+aw/2;
        UiDraw.image(g,"inspectmenu/not_wearing",cx-icon/2,top,icon,icon,206,200);
        String text=wearing.error.isEmpty()?"This user isn't wearing any items you can inspect.":"Could not load this user's items.";int size=fitBox(text,20,boxW,boxH,false);
        wrapped(g,text,cx-boxW/2,top+icon+15,boxW,boxH,size,0xFFFFFFFF,false,XAlign.CENTER,YAlign.TOP);
    }
    /** AssetList shows 30 Foundation Skeleton panels (grid cells of the card size) while the assets table is empty; each carries a 3-stop gradient (10% white, 30% white, 10% white, rotated 15 degrees) sweeping at speed 2 over a 3 wide offset range. */
    private void skeletons(GuiGraphics g,Grid grid){
        double offset=System.nanoTime()/1e9*2%3-1.5,k=Math.tan(Math.toRadians(15));int steps=12;g.flush();
        var buffer=com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);var m=g.pose().last().pose();
        for(int i=0;i<30;i++){
            int x=grid.x()+i%grid.cols()*(grid.cardW()+PADDING),y=grid.y()+i/grid.cols()*(grid.cardH()+PADDING),w=grid.cardW(),h=grid.cardH();
            if(y>=grid.frame().y()+grid.frame().h())break;
            double extent=w+h*k;
            for(int a=0;a<steps;a++)for(int b2=0;b2<steps;b2++){
                float[] px=new float[4],py=new float[4];int[] argb=new int[4];
                for(int corner=0;corner<4;corner++){
                    float fx=a+(corner==1||corner==2?1:0),fy=b2+(corner>=2?1:0);px[corner]=x+w*fx/steps;py[corner]=y+h*fy/steps;
                    double t=((px[corner]-x)+(py[corner]-y-h/2.0)*k)/extent+.5-offset,mid=1-Math.min(1,Math.abs(t-.5)*2);if(t<0||t>1)mid=0;
                    argb[corner]=Math.round((.1f+.2f*(float)mid)*255)<<24|0xFFFFFF;
                }
                for(int corner=0;corner<4;corner++)buffer.addVertex(m,px[corner],py[corner],0).setColor(argb[corner]);
            }
        }
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);com.mojang.blaze3d.systems.RenderSystem.enableBlend();com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();com.mojang.blaze3d.systems.RenderSystem.disableCull();
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(buffer.buildOrThrow());com.mojang.blaze3d.systems.RenderSystem.enableCull();
    }
    private Set<Long> mine(){long local=minecraft.player==null?0:UsernameClient.userId(minecraft.player.getUUID());Set<Long> ids=new HashSet<>();if(local>0&&local!=userId)for(var item:InspectData.wearing(local).items)ids.add(item.id);return ids;}
    private void cards(GuiGraphics g,View v,Grid grid,List<InspectData.Item> items,int mx,int my){
        Set<Long> equipped=mine();var f=grid.frame();
        for(int i=0;i<items.size();i++){
            var item=items.get(i);int x=grid.x()+i%grid.cols()*(grid.cardW()+PADDING),y=grid.y()+i/grid.cols()*(grid.cardH()+PADDING)-scroll;if(y+grid.cardH()<f.y()||y>f.y()+f.h())continue;
            int cw=grid.cardW(),ch=grid.cardH();
            UiDraw.fill(g,x,y,x+cw,y+ch,GRAY2);UiDraw.fill(g,x,y,x+cw,y+cw,GRAPHITE);var thumb=Thumbnails.asset(item.id,150);if(thumb!=null)picture(g,thumb,x,y,cw,150);
            UiDraw.fill(g,x,y+cw,x+cw,y+ch,NAME_BACKGROUND);
            String label=itemName(item);int tw=cw-10,th=ch-cw-10,size=Math.min(v.textMax,Math.max(9,th));
            List<String> lines=lines(label,size,tw,false);while(size>9&&lines.size()*size>th){size--;lines=lines(label,size,tw,false);}
            int rows=Math.max(1,th/size);if(lines.size()>rows){var cut=new ArrayList<>(lines.subList(0,rows));String last=cut.get(rows-1);while(!last.isEmpty()&&UiDraw.width(last+"...",size,false)>tw)last=last.substring(0,last.length()-1);cut.set(rows-1,last+"...");lines=cut;}
            int ty=y+cw+5+(th-lines.size()*size)/2;for(String line:lines){UiDraw.flatText(g,line,x+5,ty,tw,size,size,0xFFFFFFFF,false,XAlign.LEFT,YAlign.TOP);ty+=size;}
            if(equipped.contains(item.id)){outline(g,x,y,cw,ch,GREEN&0xFFFFFF);tinted(g,"inspectmenu/selector_triangle",x+cw-25,y,25,25,96,96,GREEN&0xFFFFFF);}
        }
    }
    /** AssetCard's gr-item-selector.png, Slice with a 2.5 px centre inset, tinted Green: drawn in texel units (a third of a pixel) so the 6 texel border is exactly 2 px. */
    private static void outline(GuiGraphics g,int x,int y,int w,int h,int rgb){
        g.flush();g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale(1/3f,1/3f,1);RenderSystem.setShaderColor((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,1);
        UiDraw.nine(g,"inspectmenu/selector",0,0,w*3,h*3,15,15,7,7,7,7);RenderSystem.setShaderColor(1,1,1,1);g.pose().popPose();
    }
    /** AssetDetails: the content list starts at the top of the container, 10 px apart: DetailsText (a fixed 131 px: 45 notice, 50 name, 16 favorites), the 250 px thumbnail, the description, the info rows. The 55 px button band below stays empty. */
    private void details(GuiGraphics g,View v,int[] c){
        var item=detail;var info=InspectData.details(item.id);int b=v.border,x=c[0]+b,w=c[2]-2*b,top=c[1],bottom=c[1]+c[3]-8-55;
        int y=top-detailScroll;clip(g,x,top,w,bottom-top);
        String notice=notice(item,info);int nameY=y;
        if(notice!=null){UiDraw.image(g,"inspectmenu/alert",x,y+(45-16)/2,16,16,32,32);int size=fitBox(notice,16,w-40,45,false);wrapped(g,notice,x+26,y,w-40,45,size,0xFFFFFFFF,false,XAlign.LEFT,YAlign.CENTER);nameY=y+45;}
        String title=info!=null&&!info.name().isEmpty()?info.name():itemName(item);int size=fit(title,32,w-10,50,true);UiDraw.flatText(g,title,x,nameY,w-10,50,size,0xFFFFFFFF,true,XAlign.LEFT,YAlign.CENTER);
        int favoritesY=nameY+50;var favorites=InspectData.favorites(item.id);UiDraw.image(g,"inspectmenu/favorite",x,favoritesY,16,16,32,32);UiDraw.flatText(g,favorites==null?"":favorites,x+21,favoritesY,w-21,16,12,0xFFFFFFFF,false,XAlign.LEFT,YAlign.CENTER);
        y+=131+PADDING;
        // DetailsThumbnail: a 250 px frame, the 420 px picture square inside and centred.
        int frame=250,square=Math.min(w,frame);
        var big=Thumbnails.asset(item.id,420);if(big!=null)picture(g,big,x+(w-square)/2,y,square,420);y+=frame+PADDING;
        String description=info==null?"":info.description();List<String> lines=description.isEmpty()?List.of():lines(description,16,w-20,false);
        for(String line:lines){UiDraw.flatText(g,line,x,y,w-20,16,16,0xFFFFFFFF,false,XAlign.LEFT,YAlign.TOP);y+=16;}y+=PADDING;
        // ItemInfoList rows.
        String category=category(item.type),sub=typeLabel(item.type);String type=category.isEmpty()||sub.isEmpty()?"":category+" | "+sub;
        for(String[] row:new String[][]{{"Creator",info==null?"":info.creator()},{"Type",type}}){if(row[1].isEmpty())continue;
            UiDraw.flatText(g,row[0],x,y,w/3,28,16,PUMICE,false,XAlign.LEFT,YAlign.CENTER);UiDraw.flatText(g,row[1],x+w/3,y,w*2/3,28,16,0xFFFFFFFF,false,XAlign.LEFT,YAlign.CENTER);y+=28;}
        detailContent=y+detailScroll-top;
        unclip(g);
    }
    private int detailContent;
    private String notice(InspectData.Item item,InspectData.Details info){
        boolean r6=!(minecraft.player!=null&&UsernameClient.rig(minecraft.player.getUUID()));
        if(info!=null&&info.limited())return "This item can only be purchased from resellers in the Catalog.";
        if(layered(item.type)&&r6)return "The R6 body type doesn't support this item.";
        return null;
    }

    /** Centre of an element in raw GUI coordinates ({@code card:N}, {@code close}), for the capture probe's synthetic mouse. */
    public double[] capturePoint(String what){
        var v=view();var c=container(v);double k=UiConfig.scale()/minecraft.getWindow().getGuiScale();
        if(what.equals("close"))return new double[]{(closeX(v,c)+13)*k,(closeY(v,c)+13)*k};
        int i=Integer.parseInt(what.substring(5));var grid=grid(v,c);return new double[]{(grid.x()+i%grid.cols()*(grid.cardW()+PADDING)+grid.cardW()/2.0)*k,(grid.y()+i/grid.cols()*(grid.cardH()+PADDING)-scroll+grid.cardH()/2.0)*k};
    }
    // ---- input ----
    /** What a point presses: -2 the close/back button, -3 the Wide scrim, a card index, -1 nothing. Buttons fire on release over the same target (Activated). */
    private int target(View v,int[] c,double x,double y){
        if(in(x,y,closeX(v,c),closeY(v,c),26,26))return -2;
        if(!in(x,y,c[0],c[1],c[2],c[3]))return v.kind==Kind.WIDE?-3:-1;
        return detail!=null?-1:cardAt(v,c,InspectData.wearing(userId).items,x,y);
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        double x=px(mx),y=py(my);var v=view();var c=container(v);lastInput=System.nanoTime();
        if(button!=0)return true;
        pressTarget=target(v,c,x,y);
        if(pressTarget==-1&&detail==null&&in(x,y,c[0],c[1],c[2],c[3])){var vp=viewport(v,c);avatar.press(x,y,vp.x(),vp.y(),vp.w(),vp.h());}
        return true;
    }
    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy){lastInput=System.nanoTime();return avatar.drag(px(dx))||true;}
    @Override public boolean mouseReleased(double mx,double my,int button){
        avatar.release();lastInput=System.nanoTime();
        if(button==0){int was=pressTarget;pressTarget=-1;var v=view();var c=container(v);
            if(was!=-1&&was==target(v,c,px(mx),py(my))){
                if(was==-2){if(detail!=null)detail=null;else onClose();}
                else if(was==-3)onClose();
                else{detail=InspectData.wearing(userId).items.get(was);detailScroll=0;}
            }}
        return true;
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        var v=view();var c=container(v);
        if(detail!=null){detailScroll=Math.clamp(detailScroll-(int)(dy*40),0,Math.max(0,detailContent-(c[3]-8-55)));return true;}
        var grid=grid(v,c);var items=InspectData.wearing(userId).items;scroll=Math.clamp(scroll-(int)(dy*40),0,maxScroll(v,grid,items.size()));return true;
    }
    /** InspectAndBuy closes on Escape and passes it on, so the game menu opens too. */
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==GLFW.GLFW_KEY_ESCAPE){onClose();if(minecraft.player!=null&&minecraft.player.isAlive())minecraft.setScreen(new RobloxMenu());return true;}
        return super.keyPressed(key,scan,mods);
    }
}
