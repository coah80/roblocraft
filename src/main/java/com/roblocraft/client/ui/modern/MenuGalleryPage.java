package com.roblocraft.client.ui.modern;

import com.mojang.blaze3d.platform.NativeImage;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

final class MenuGalleryPage extends MenuPage {
    private record Shot(Path file,long size,long modified,int index){}
    private record Thumb(ResourceLocation id,int width,int height){}
    private static final int PANEL_Y=17,PANEL_W=800,PANEL_H=568,PANEL_BG=0xFF121215,COUNT_X=9,COUNT_Y=25,COUNT_H=20,COUNT_TEXT=15,INFO=15,INFO_GAP=4,GEAR_X=758,GEAR_BOX=36,GEAR=24,GRID_X=6,GRID_Y=53,GRID_W=788,GRID_H=520,ITEM_W=194,ITEM_H=94,ITEM_GAP=4,COLUMNS=4,THUMB_W=388,CANVAS=500;
    private static final float INFO_Y=27.5f;
    private static final ExecutorService LOADER=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"Roblocraft-gallery");t.setDaemon(true);return t;});
    private final List<Shot> shots=new ArrayList<>();
    private final Map<Integer,Thumb> thumbs=new HashMap<>();
    private final Set<Integer> queued=new HashSet<>();
    private long total;
    private int grid;
    private long generation;
    private boolean listed;
    MenuGalleryPage(ModernMenu menu){super(menu);}
    private Path folder(){return minecraft.gameDirectory.toPath().resolve("screenshots");}
    private void list(){
        listed=true;shots.clear();total=0;
        if(!Files.isDirectory(folder()))return;
        try(var stream=Files.list(folder())){
            var found=new ArrayList<Path>();stream.filter(p->p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")).forEach(found::add);
            found.sort(Comparator.comparingLong(MenuGalleryPage::modified).reversed());
            for(int i=0;i<found.size();i++){var p=found.get(i);long size=Files.size(p);total+=size;shots.add(new Shot(p,size,modified(p),i));}
        }catch(IOException e){com.roblocraft.Roblocraft.LOGGER.warn("Could not list screenshots",e);}
    }
    private static long modified(Path p){try{return Files.getLastModifiedTime(p).toMillis();}catch(IOException e){return 0;}}
    @Override int canvas(){return CANVAS;}
    private int gridCanvas(){return (shots.size()+COLUMNS-1)/COLUMNS*(ITEM_H+ITEM_GAP);}
    private static String label(int count,long bytes){return count+(count==1?" Capture, ":" Captures, ")+Math.round(bytes/1048576.0)+"MB";}
    @Override void render(GuiGraphics g,float x,float y,int mx,int my,String hover,boolean down){
        if(!listed)list();
        ModernDraw.roundRect(g,x,y+PANEL_Y,PANEL_W,PANEL_H,8,PANEL_BG);
        String count=label(shots.size(),total);int tw=ModernDraw.width(count,COUNT_TEXT,ModernDraw.REGULAR);
        ModernDraw.label(g,count,x+COUNT_X,y+COUNT_Y,tw,COUNT_H,COUNT_TEXT,ModernDraw.REGULAR,ModernDraw.CONTENT,XAlign.LEFT,YAlign.CENTER);
        ModernDraw.glyph(g,"circle-i",x+COUNT_X+tw+INFO_GAP,y+INFO_Y,INFO,1,ModernDraw.CONTENT);
        float gx=x+GEAR_X,gy=y+PANEL_Y;
        if("folder".equals(hover))ModernDraw.roundRect(g,gx,gy,GEAR_BOX,GEAR_BOX,8,down?ModernDraw.STATE_16:ModernDraw.STATE_08);
        ModernDraw.glyph(g,"gear",gx+(GEAR_BOX-GEAR)/2f,gy+(GEAR_BOX-GEAR)/2f,GEAR,1,ModernDraw.CONTENT);
        float left=x+GRID_X,top=y+GRID_Y;grid=Math.clamp(grid,0,Math.max(0,gridCanvas()-GRID_H));
        ModernDraw.clip(g,left,top,left+GRID_W,top+GRID_H);
        for(var shot:shots){
            float ix=left+(shot.index()%COLUMNS)*(ITEM_W+ITEM_GAP),iy=top+(shot.index()/COLUMNS)*(ITEM_H+ITEM_GAP)-grid;
            if(iy+ITEM_H<=top||iy>=top+GRID_H)continue;
            ModernDraw.fill(g,ix,iy,ix+ITEM_W,iy+ITEM_H,ModernDraw.STATE_08);
            var thumb=thumb(shot);
            if(thumb!=null){
                float aspect=ITEM_W/(float)ITEM_H;int vh=Math.round(thumb.width()/aspect),v=Math.max(0,(thumb.height()-vh)/2);vh=Math.min(vh,thumb.height());
                ModernDraw.image(g,thumb.id(),ModernDraw.snap(ix),ModernDraw.snap(iy),ITEM_W,ITEM_H,0,v,thumb.width(),vh,thumb.width(),thumb.height(),1,0xFFFFFF);
            }
            if(("shot:"+shot.index()).equals(hover))ModernDraw.fill(g,ix,iy,ix+ITEM_W,iy+ITEM_H,down?ModernDraw.STATE_16:ModernDraw.STATE_08);
        }
        ModernDraw.unclip(g);
    }
    private Thumb thumb(Shot shot){
        var ready=thumbs.get(shot.index());if(ready!=null)return ready;
        if(queued.add(shot.index())){long at=generation;LOADER.execute(()->load(shot,at));}
        return null;
    }
    private void load(Shot shot,long at){
        try(InputStream in=Files.newInputStream(shot.file());NativeImage full=NativeImage.read(in)){
            int h=Math.max(1,full.getHeight()*THUMB_W/Math.max(1,full.getWidth()));
            var small=new NativeImage(full.format(),THUMB_W,h,false);
            full.resizeSubRectTo(0,0,full.getWidth(),full.getHeight(),small);
            minecraft.execute(()->{
                if(at!=generation){small.close();return;}
                var texture=new DynamicTexture(small);texture.setFilter(true,false);
                var id=ResourceLocation.fromNamespaceAndPath("roblocraft","gallery/"+at+"_"+shot.index());
                minecraft.getTextureManager().register(id,texture);thumbs.put(shot.index(),new Thumb(id,THUMB_W,h));
            });
        }catch(IOException|RuntimeException e){com.roblocraft.Roblocraft.LOGGER.warn("Could not read screenshot {}",shot.file(),e);}
    }
    @Override String target(float x,float y,int mx,int my){
        if(in(mx,my,x+GEAR_X,y+PANEL_Y,GEAR_BOX,GEAR_BOX))return "folder";
        float left=x+GRID_X,top=y+GRID_Y;if(!in(mx,my,left,top,GRID_W,GRID_H))return null;
        int col=(int)((mx-left)/(ITEM_W+ITEM_GAP)),row=(int)((my-top+grid)/(ITEM_H+ITEM_GAP)),i=row*COLUMNS+col;
        boolean onItem=(mx-left)%(ITEM_W+ITEM_GAP)<ITEM_W&&(my-top+grid)%(ITEM_H+ITEM_GAP)<ITEM_H;
        return onItem&&col<COLUMNS&&i<shots.size()?"shot:"+i:null;
    }
    @Override void fire(String id){
        if(id.equals("folder")){try{Files.createDirectories(folder());}catch(IOException ignored){}Util.getPlatform().openPath(folder());return;}
        int i=Integer.parseInt(id.substring(5));if(i<shots.size())Util.getPlatform().openPath(shots.get(i).file());
    }
    @Override boolean scrolled(int mx,int my,double dy){grid-=(int)Math.round(dy*40);return true;}
    @Override void closed(){
        generation++;for(var thumb:thumbs.values())minecraft.getTextureManager().release(thumb.id());
        thumbs.clear();queued.clear();listed=false;
    }
}
