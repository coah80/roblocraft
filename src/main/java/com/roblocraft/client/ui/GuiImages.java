package com.roblocraft.client.ui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.roblocraft.luau.env.GuiClasses;
import com.roblocraft.luau.env.types.RbxColor3;
import com.roblocraft.luau.env.types.RbxRect;
import com.roblocraft.luau.env.types.RbxUDim2;
import com.roblocraft.luau.env.types.RbxVector2;
import com.roblocraft.luau.mc.FxAssets;
import com.roblocraft.roblox.*;
import java.awt.image.BufferedImage;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

public final class GuiImages {
    static final class Entry {
        ResourceLocation loc;
        DynamicTexture texture;
        int w;
        int h;
        long bytes;
        boolean fetching;
        boolean ready;
        boolean failed;
        boolean linear = true;
        int rev;
        final List<java.util.function.Consumer<Boolean>> waiters=new ArrayList<>();
    }

    static final java.util.concurrent.ScheduledExecutorService THUMB_WAIT=java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"LuauGui thumbnail wait");t.setDaemon(true);return t;});

    static void finish(Entry e,boolean ok){
        List<java.util.function.Consumer<Boolean>> list;
        synchronized(e){
            list=new ArrayList<>(e.waiters);
            e.waiters.clear();
        }
        if(list.isEmpty())return;
        Minecraft.getInstance().execute(()->{for(var w:list)w.accept(ok);});
    }

    static void waitThumb(String key,java.util.function.Consumer<Boolean> done,int tries){
        ResourceLocation got=thumbReady(key);
        if(got!=null||thumbFailed(key)||tries<=0){
            Minecraft.getInstance().execute(()->done.accept(got!=null));
            return;
        }
        THUMB_WAIT.schedule(()->waitThumb(key,done,tries-1),100,java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    static final Map<String,Entry> CACHE=new LinkedHashMap<>(256,.75f,true);
    static final Map<String,Long> WARNED=new HashMap<>();
    static final Map<String,String> FAILURES=new LinkedHashMap<>();
    static AvatarPipeline PIPELINE;
    static int serial;
    static long textureBytes;
    private static final long TEXTURE_BUDGET=768L*1024*1024;
    private static final int MAX_SIDE=2048,MIN_SIDE=64,BYTES_PER_PIXEL=6;
    private static boolean tooBig(BufferedImage image){
        int w=image.getWidth(),h=image.getHeight();
        if(w>MAX_SIDE||h>MAX_SIDE)return true;
        synchronized(GuiImages.class){return Math.max(w,h)>MIN_SIDE&&textureBytes+(long)w*h*BYTES_PER_PIXEL>TEXTURE_BUDGET;}
    }

    static AvatarPipeline pipeline(){
        if(PIPELINE!=null)return PIPELINE;
        return PIPELINE=new AvatarPipeline(new AvatarHttp(),new AvatarCache(Minecraft.getInstance().gameDirectory.toPath()),com.roblocraft.client.roblox.UsernameClient.key());
    }

    public static String normalize(String content){
        if(content==null)return null;
        String s=ContentPaths.normalize(content).trim();
        if(s.isEmpty())return null;
        if(s.regionMatches(true,0,"rbxthumb://",0,11))return "rbxthumb://"+s.substring(11);
        if(s.startsWith("rbxasset://textures/"))return s;
        if(s.startsWith("rbxasset://sky/"))return s;
        if(s.startsWith("rbxasset://editable/"))return s;
        if(s.regionMatches(true,0,"rbxassetid://",0,13)){
            long asset=FxAssets.id(s);
            return asset>0?"rbxassetid://"+asset:null;
        }
        long id=FxAssets.id(s);
        if(id>0)return "rbxassetid://"+id;
        warnOnce("image-unsupported:"+s);
        return null;
    }

    static void warnOnce(String key){
        long now=System.nanoTime();
        Long last=WARNED.get(key);
        if(last!=null&&now-last<60_000_000_000L)return;
        WARNED.put(key,now);
        com.roblocraft.Roblocraft.LOGGER.warn("[LuauGui] unsupported image content {}",key);
    }

    static synchronized Entry entry(String key){
        Entry e=CACHE.get(key);
        if(e==null){
            if(CACHE.size()>=4096){
                var it=CACHE.entrySet().iterator();
                if(it.hasNext()){
                    var old=it.next().getValue();
                    it.remove();
                    release(old);
                }
            }
            e=new Entry();
            CACHE.put(key,e);
        }
        return e;
    }

    static void release(Entry e){
        ResourceLocation loc=e.loc;
        e.texture=null;
        e.loc=null;
        e.ready=false;
        synchronized(GuiImages.class){textureBytes-=e.bytes;e.bytes=0;}
        if(loc==null)return;
        Minecraft mc=client();
        if(mc==null)return;
        mc.execute(()->{
            if(mc.getTextureManager().getTexture(loc)==null)return;
            NativeImage blank=new NativeImage(1,1,false);
            mc.getTextureManager().register(loc,new DynamicTexture(blank));
        });
    }

    public static boolean cached(String content){
        String key=normalize(content);
        if(key==null)return true;
        if(key.startsWith("rbxthumb://"))return thumbReady(key)!=null||thumbFailed(key);
        Entry e;
        synchronized(GuiImages.class){e=CACHE.get(key);}
        return e!=null&&(e.ready||e.failed);
    }

    public static void prefetch(String content,java.util.function.Consumer<Boolean> done){
        String key=normalize(content);
        if(key==null){
            done.accept(false);
            return;
        }
        if(key.startsWith("rbxthumb://")){
            ResourceLocation loc=thumbReady(key);
            if(loc!=null||thumbFailed(key)){
                done.accept(loc!=null);
                return;
            }
            THUMB_WAIT.schedule(()->waitThumb(key,done,100),100,java.util.concurrent.TimeUnit.MILLISECONDS);
            return;
        }
        Entry e=entry(key);
        synchronized(e){
            if(e.ready){
                done.accept(true);
                return;
            }
            if(e.failed){
                done.accept(false);
                return;
            }
        }
        fetch(key,done);
    }

    public static Entry get(String content){
        String key=normalize(content);
        if(key==null)return null;
        if(key.startsWith("rbxthumb://"))return thumbEntry(key);
        Entry e=entry(key);
        synchronized(e){
            if(!e.ready&&!e.failed&&!e.fetching)fetch(key,null);
        }
        return e;
    }

    public static ResourceLocation location(String content){
        String key=normalize(content);
        if(key==null||key.startsWith("rbxthumb://"))return null;
        Entry e=entry(key);
        synchronized(e){
            if(!e.ready&&!e.failed&&!e.fetching)fetch(key,null);
            return e.ready&&e.loc!=null?e.loc:null;
        }
    }

    public static boolean failed(String content){
        String key=normalize(content);
        if(key==null)return true;
        synchronized(GuiImages.class){return FAILURES.containsKey(key);}
    }

    public static String state(String content){
        String key=normalize(content);
        if(key==null)return "unsupported";
        Entry e;
        synchronized(GuiImages.class){e=CACHE.get(key);}
        if(e==null)return "unrequested";
        synchronized(e){return e.ready?"loaded":e.failed?"failed":e.fetching?"loading":"pending";}
    }

    public static Map<String,String> failures(){
        synchronized(GuiImages.class){return new LinkedHashMap<>(FAILURES);}
    }

    public static String stats(){
        synchronized(GuiImages.class){return "cache="+CACHE.size()+" bytes="+textureBytes+" failures="+FAILURES.size();}
    }

    static void fetch(String key,java.util.function.Consumer<Boolean> done){
        Entry e=entry(key);
        synchronized(e){
            if(e.ready||e.failed){
                if(done!=null)done.accept(e.ready);
                return;
            }
            if(done!=null)e.waiters.add(done);
            if(e.fetching)return;
            e.fetching=true;
        }
        try{
            FxAssets.EXECUTOR.execute(()->{
                try{
                    BufferedImage source=load(key);
                    if(source==null)throw new java.io.IOException("Empty image");
                    BufferedImage fitted=source;
                    while(tooBig(fitted))fitted=ImageScale.halve(fitted);
                    long bytes=(long)fitted.getWidth()*fitted.getHeight()*BYTES_PER_PIXEL;
                    synchronized(GuiImages.class){textureBytes+=bytes;}
                    synchronized(e){e.bytes=bytes;}
                    BufferedImage image=fitted;int sourceW=source.getWidth(),sourceH=source.getHeight();
                    Minecraft.getInstance().execute(()->upload(key,image,sourceW,sourceH));
                }catch(Exception ex){
                    synchronized(e){
                        e.fetching=false;
                        e.failed=true;
                    }
                    synchronized(GuiImages.class){FAILURES.put(key,com.roblocraft.roblox.AssetFailures.reason("image",ex));}
                    com.roblocraft.Roblocraft.LOGGER.warn(com.roblocraft.roblox.AssetFailures.message("image",key,ex));
                    finish(e,false);
                }
            });
        } catch(java.util.concurrent.RejectedExecutionException ex){
            synchronized(e){
                e.fetching=false;
                e.failed=true;
            }
            synchronized(GuiImages.class){FAILURES.put(key,"Image queue is full");}
            finish(e,false);
        }
    }

    static BufferedImage load(String key)throws Exception{
        if(key.startsWith("rbxasset://textures/"))return builtinImage(key);
        if(key.startsWith("rbxasset://sky/"))return AvatarPipeline.image(assets().builtinTexture("sky/"+key.substring("rbxasset://sky/".length())));
        long id=FxAssets.id(key);
        if(id<=0)throw new java.io.IOException("Invalid image id");
        return modelImage(id);
    }

    static BufferedImage modelImage(long id)throws Exception{
        byte[] data=pipeline().model(id);
        for(int i=0;i<8;i++){
            try{
                return AvatarPipeline.image(data);
            } catch(java.io.IOException first){
                long next=0;
                for(var node:RbxModel.all(RbxModel.parse(data)))for(String k:List.of("Texture","TextureId")){
                    Object value=node.properties.get(k);
                    long candidate=FxAssets.id(Objects.toString(value,""));
                    if(candidate>0){
                        next=candidate;
                        break;
                    }
                }
                if(next<=0)throw first;
                data=pipeline().model(next);
            }
        }
        throw new java.io.IOException("Image indirection too deep");
    }

    static BufferedImage builtinImage(String key)throws Exception{
        String path=key.substring("rbxasset://textures/".length());
        return AvatarPipeline.image(assets().builtinTexture(path));
    }

    static FxAssets builtinAssets;
    static synchronized FxAssets assets(){if(builtinAssets==null)builtinAssets=new FxAssets(Minecraft.getInstance().gameDirectory.toPath());return builtinAssets;}

    static void upload(String key,BufferedImage image,int sourceW,int sourceH){
        Entry e=entry(key);
        try{
            NativeImage nativeImage=new NativeImage(image.getWidth(),image.getHeight(),false);
            for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++){
                int argb=image.getRGB(x,y);
                nativeImage.setPixelRGBA(x,y,(argb&0xff00ff00)|(argb>>16&255)|(argb&255)<<16);
            }
            DynamicTexture texture=new DynamicTexture(nativeImage);
            ResourceLocation name=ResourceLocation.fromNamespaceAndPath("roblocraft","luau/gui_"+ ++serial);
            Minecraft.getInstance().getTextureManager().register(name,texture);
            int unit=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE);
            org.lwjgl.opengl.GL13.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
            texture.bind();
            int levels=31-Integer.numberOfLeadingZeros(Math.max(image.getWidth(),image.getHeight()));
            org.lwjgl.opengl.GL11.glTexParameteri(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,org.lwjgl.opengl.GL12.GL_TEXTURE_MAX_LEVEL,levels);
            org.lwjgl.opengl.GL11.glTexParameterf(org.lwjgl.opengl.GL11.GL_TEXTURE_2D,org.lwjgl.opengl.GL12.GL_TEXTURE_MAX_LOD,levels);
            org.lwjgl.opengl.GL30.glGenerateMipmap(org.lwjgl.opengl.GL11.GL_TEXTURE_2D);
            texture.setFilter(true,true);
            com.roblocraft.client.PartMaterials.anisotropy();
            texture.setPixels(null);
            org.lwjgl.opengl.GL13.glActiveTexture(unit);
            synchronized(e){
                ResourceLocation oldLoc=e.loc;
                e.texture=null;
                e.loc=null;
                e.ready=false;
                if(oldLoc!=null)Minecraft.getInstance().getTextureManager().release(oldLoc);
                e.texture=texture;
                e.loc=name;
                e.w=sourceW;
                e.h=sourceH;
                e.ready=true;
                e.fetching=false;
            }
            com.roblocraft.Roblocraft.LOGGER.info("[LuauGui] image {} loaded {}x{}",key,image.getWidth(),image.getHeight());
            finish(e,true);
        } catch(RuntimeException ex){
            synchronized(e){
                e.fetching=false;
                e.failed=true;
            }
            synchronized(GuiImages.class){textureBytes-=e.bytes;e.bytes=0;}
            warnOnce("upload:"+key);
            synchronized(GuiImages.class){FAILURES.put(key,"Texture upload failed");}
            com.roblocraft.Roblocraft.LOGGER.warn("[LuauGui] image {} upload failed: {}",key,ex.toString());
            finish(e,false);
        }
    }

    static Map<String,int[]> THUMB_DIMS=new HashMap<>();

    static Entry thumbEntry(String key){
        ResourceLocation loc=thumbReady(key);
        int[] dims=THUMB_DIMS.get(key);
        if(dims==null){
            dims=thumbDims(key);
            THUMB_DIMS.put(key,dims);
        }
        if(loc==null)return null;
        Entry e=entry(key);
        synchronized(e){
            e.loc=loc;
            e.w=dims[0];
            e.h=dims[1];
            e.ready=true;
        }
        return e;
    }

    static ResourceLocation thumbReady(String key){
        try{
            Map<String,String> q=thumbQuery(key);
            long id=Long.parseLong(q.getOrDefault("id","0"));
            int w=Integer.parseInt(q.getOrDefault("w","100"));
            int h=Integer.parseInt(q.getOrDefault("h","100"));
            String type=q.getOrDefault("type","Asset");
            int size=Math.clamp(Math.max(w,h),16,512);
            if(type.equals("AvatarHeadShot")||type.equals("AvatarBust"))return Thumbnails.headshot(id,size);
            if(type.equals("Avatar")||type.equals("AvatarFullBody"))return Thumbnails.avatar(id,size);
            if(type.equals("GroupIcon"))return Thumbnails.group(id,size);
            return Thumbnails.asset(id,size);
        } catch(RuntimeException ex){
            return null;
        }
    }

    static boolean thumbFailed(String key){
        try{
            Map<String,String> q=thumbQuery(key);
            long id=Long.parseLong(q.getOrDefault("id","0"));
            int size=Math.clamp(Math.max(Integer.parseInt(q.getOrDefault("w","100")),Integer.parseInt(q.getOrDefault("h","100"))),16,512);
            String type=q.getOrDefault("type","Asset");
            return Thumbnails.failed(!type.equals("Asset"),id,size);
        } catch(RuntimeException ex){
            return true;
        }
    }

    static int[] thumbDims(String key){
        try{
            Map<String,String> q=thumbQuery(key);
            return new int[]{Math.max(1,Integer.parseInt(q.getOrDefault("w","100"))),Math.max(1,Integer.parseInt(q.getOrDefault("h","100")))};
        } catch(RuntimeException ex){
            return new int[]{100,100};
        }
    }

    static Map<String,String> thumbQuery(String key){
        Map<String,String> out=new HashMap<>();
        String s=key.substring("rbxthumb://".length());
        for(String part:s.split("&")){
            int eq=part.indexOf('=');
            if(eq>0)out.put(part.substring(0,eq),part.substring(eq+1));
        }
        return out;
    }

    public static void draw(GuiGraphics g,GuiClasses.GuiInstance img,double x,double y,double w,double h,double alphaMul,double cr,double cg,double cb){
        String content=(String)img.value("Image");
        if(img.isA("ImageButton")){
            boolean pressed=GuiClasses.isPressed(img.env,img);
            boolean hovered=GuiClasses.isHovered(img.env,img);
            if(pressed){
                String p=(String)img.value("PressedImage");
                if(p!=null&&!p.isEmpty())content=p;
            } else if(hovered){
                String hv=(String)img.value("HoverImage");
                if(hv!=null&&!hv.isEmpty())content=hv;
            }
        }
        Entry live=editableEntry(img);
        if(live==null&&content!=null&&content.startsWith("rbxasset://editable/"))return;
        Entry e=live!=null?live:get(content);
        boolean loaded=e!=null&&e.ready&&e.loc!=null;
        if(live!=null||awaited(content,e))GuiWorldRender.live();
        if(loaded!=img.imgLoaded){
            img.imgLoaded=loaded;
            img.changed("IsLoaded",false);
        }
        if(!loaded||e.w<=0||e.h<=0||w<=0||h<=0)return;
        double[] tint=tint(img,alphaMul,cr,cg,cb);
        if(tint[3]<=0.003)return;
        if(e.texture!=null){
            boolean linear=!img.text("ResampleMode").equals("Pixelated");
            if(linear!=e.linear){
                e.linear=linear;
                e.texture.setFilter(linear,true);
            }
        }
        RbxVector2 off=(RbxVector2)img.value("ImageRectOffset");
        RbxVector2 size=(RbxVector2)img.value("ImageRectSize");
        double sx0=Math.clamp(off.x,0,e.w);
        double sy0=Math.clamp(off.y,0,e.h);
        double sw=size.x<=0?e.w-sx0:Math.min(size.x,e.w-sx0);
        double sh=size.y<=0?e.h-sy0:Math.min(size.y,e.h-sy0);
        if(sw<=0||sh<=0)return;
        String scale=img.text("ScaleType");
        g.flush();
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor((float)tint[0],(float)tint[1],(float)tint[2],(float)tint[3]);
        try{
            if(scale.equals("Tile"))drawTile(g,e,sw,sh,sx0,sy0,x,y,w,h,img);
            else if(scale.equals("Slice"))drawSlice(g,e,sw,sh,sx0,sy0,x,y,w,h,img);
            else if(scale.equals("Fit")||scale.equals("Crop")){
                double s=scale.equals("Fit")?Math.min(w/sw,h/sh):Math.max(w/sw,h/sh);
                double dw=sw*s;
                double dh=sh*s;
                blit(g,e,x+(w-dw)/2,y+(h-dh)/2,dw,dh,sx0,sy0,sw,sh,img,x,y,w,h);
            } else blit(g,e,x,y,w,h,sx0,sy0,sw,sh,img,x,y,w,h);
        } finally{
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            g.flush();
        }
    }

    static boolean awaited(String content,Entry e){
        if(e!=null)return !e.ready&&!e.failed;
        String key=normalize(content);
        return key!=null&&key.startsWith("rbxthumb://")&&!thumbFailed(key);
    }

    static double[] tint(GuiClasses.GuiInstance img,double alphaMul,double cr,double cg,double cb){
        RbxColor3 c=(RbxColor3)img.value("ImageColor3");
        double a=(1-((Double)img.value("ImageTransparency")))*alphaMul;
        double f=1;
        if(img.isA("ImageButton")&&img.bool("AutoButtonColor")){
            if(GuiClasses.isPressed(img.env,img))f=0.5;
            else if(GuiClasses.isHovered(img.env,img))f=0.7;
        }
        return new double[]{Math.clamp(c.r*cr*f,0,1),Math.clamp(c.g*cg*f,0,1),Math.clamp(c.b*cb*f,0,1),Math.clamp(a,0,1)};
    }

    static void blit(GuiGraphics g,Entry e,double x,double y,double w,double h,double u,double v,double uw,double vh,GuiClasses.GuiInstance img,double ex,double ey,double ew,double eh){
        if(w<=0||h<=0||uw<=0||vh<=0)return;
        GuiMods.blitTex(g,e.loc,e.w,e.h,img,ex,ey,ew,eh,x,y,w,h,u,v,u+uw,v+vh);
    }

    static void drawTile(GuiGraphics g,Entry e,double sw,double sh,double sx0,double sy0,double x,double y,double w,double h,GuiClasses.GuiInstance img){
        RbxUDim2 tile=(RbxUDim2)img.value("TileSize");
        double tw=w*tile.x.scale+tile.x.offset;
        double th=h*tile.y.scale+tile.y.offset;
        if(tw<=0||th<=0)return;
        double drawn=0;
        while(drawn<w){
            double dw=Math.min(tw,w-drawn);
            double du=sw*dw/tw;
            double drawnH=0;
            while(drawnH<h){
                double dh=Math.min(th,h-drawnH);
                double dv=sh*dh/th;
                blit(g,e,x+drawn,y+drawnH,dw,dh,sx0,sy0,du,dv,img,x,y,w,h);
                drawnH+=th;
            }
            drawn+=tw;
        }
    }

    static void drawSlice(GuiGraphics g,Entry e,double sw,double sh,double sx0,double sy0,double x,double y,double w,double h,GuiClasses.GuiInstance img){
        RbxRect sc=(RbxRect)img.value("SliceCenter");
        double s=Math.max(0,((Double)img.value("SliceScale")));
        double cx0=Math.clamp(sc.min.x-sx0,0,sw);
        double cy0=Math.clamp(sc.min.y-sy0,0,sh);
        double cx1=Math.clamp(sc.max.x-sx0,0,sw);
        double cy1=Math.clamp(sc.max.y-sy0,0,sh);
        if(cx1<cx0)cx1=cx0;
        if(cy1<cy0)cy1=cy0;
        double lx=cx0*s;
        double tx=cy0*s;
        double rx=(sw-cx1)*s;
        double bx=(sh-cy1)*s;
        double mx=Math.max(0,w-lx-rx);
        double my=Math.max(0,h-tx-bx);
        double[] xs={0,lx,lx+mx,w};
        double[] ys={0,tx,tx+my,h};
        double[] us={sx0,sx0+cx0,sx0+cx1,sx0+sw};
        double[] vs={sy0,sy0+cy0,sy0+cy1,sy0+sh};
        for(int i=0;i<3;i++)for(int j=0;j<3;j++){
            double dw=xs[i+1]-xs[i];
            double dh=ys[j+1]-ys[j];
            if(dw<=0||dh<=0)continue;
            blit(g,e,x+xs[i],y+ys[j],dw,dh,us[i],vs[j],us[i+1]-us[i],vs[j+1]-vs[j],img,x,y,w,h);
        }
    }

    static final Map<com.roblocraft.luau.env.EditableAssets.Img, Entry> LIVE=new WeakHashMap<>();
    static final Object LIVE_LOCK=new Object();

    static Minecraft client(){
        try{
            return Minecraft.getInstance();
        }catch(Throwable ignored){
            return null;
        }
    }

    static void freeEntry(Entry e){
        if(e==null)return;
        ResourceLocation loc=e.loc;
        DynamicTexture texture=e.texture;
        e.loc=null;
        e.texture=null;
        e.ready=false;
        e.rev=0;
        synchronized(GuiImages.class){textureBytes-=e.bytes;e.bytes=0;}
        Minecraft mc=client();
        if(mc!=null&&loc!=null){
            mc.getTextureManager().release(loc);
            return;
        }
        if(texture!=null)texture.close();
    }

    static {
        com.roblocraft.luau.env.EditableAssets.onRelease=obj->{
            if(!(obj instanceof com.roblocraft.luau.env.EditableAssets.Img image))return;
            Minecraft mc=client();
            if(mc==null){
                Entry e;
                synchronized(LIVE_LOCK){e=LIVE.remove(image);}
                freeEntry(e);
                return;
            }
            mc.execute(()->{
                Entry e;
                synchronized(LIVE_LOCK){e=LIVE.remove(image);}
                freeEntry(e);
            });
        };
    }

    static Entry editableEntry(GuiClasses.GuiInstance img){
        com.roblocraft.luau.env.EditableAssets.Img live=com.roblocraft.luau.env.EditableAssets.imageOf(img.value("ImageContent"));
        if(live==null||live.pixels==null||live.w<=0||live.h<=0)return null;
        Minecraft mc=client();
        if(mc==null)return null;
        synchronized(LIVE_LOCK){
            Entry e=LIVE.get(live);
            if(e!=null&&e.rev==live.rev&&e.texture!=null&&e.loc!=null)return e;
            if(e!=null)freeEntry(e);
            if(e==null)e=new Entry();
            NativeImage image=new NativeImage(live.w,live.h,false);
            byte[] px=live.pixels;
            for(int y=0;y<live.h;y++)for(int x=0;x<live.w;x++){
                int i=(y*live.w+x)*4;
                int r=px[i]&255,g=px[i+1]&255,b=px[i+2]&255,a=px[i+3]&255;
                image.setPixelRGBA(x,y,(a<<24)|(b<<16)|(g<<8)|r);
            }
            DynamicTexture texture=new DynamicTexture(image);
            ResourceLocation loc=ResourceLocation.fromNamespaceAndPath("roblocraft","luau/editable_"+(++serial));
            mc.getTextureManager().register(loc,texture);
            e.texture=texture;
            e.loc=loc;
            e.w=live.w;
            e.h=live.h;
            e.ready=true;
            e.failed=false;
            e.rev=live.rev;
            e.linear=true;
            LIVE.put(live,e);
            return e;
        }
    }
}

