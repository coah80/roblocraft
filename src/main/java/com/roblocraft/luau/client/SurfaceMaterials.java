package com.roblocraft.luau.client;

import com.roblocraft.luau.env.*;
import com.roblocraft.luau.env.types.*;
import com.roblocraft.roblox.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

public final class SurfaceMaterials {
    private SurfaceMaterials() {}
    public record Surface(ResourceLocation texture,com.roblocraft.client.avatar.Look look) {}
    private record Entry(CompletableFuture<Surface> future,long bytes) {}
    private static final LinkedHashMap<String,Entry> CACHE=new LinkedHashMap<>(32,.75f,true);
    private static final Set<String> LOGGED=new HashSet<>();
    private static int serial;
    private static long bytes;
    public static Instance surfaceAppearance(BasePart part) {
        for(Instance child:part.children())if(child.isA("SurfaceAppearance"))return child;
        return null;
    }
    public static Instance appearance(BasePart part) {
        Instance own=surfaceAppearance(part);if(own!=null)return own;
        if(ClientHost.env==null)return null;
        Instance service=ClientHost.env.service("MaterialService");if(service==null)return null;
        if(service.children().isEmpty())return null;
        String name=Visuals.text(part,"MaterialVariant");
        if(name.isEmpty())name=Visuals.overrides(service).getOrDefault(part.material,"");
        for(Instance child:service.children())if(child.isA("MaterialVariant")&&child.name().equals(name)&&Visuals.text(child,"BaseMaterial").equals(part.material))return child;
        return null;
    }
    public static Surface get(BasePart part) { Instance i=appearance(part);return i==null?null:get(i,part.color.toRgbInt()); }
    public static Surface get(Instance appearance,int partColor) {
        RbxModel.Node node=new RbxModel.Node(appearance.className());StringBuilder signature=new StringBuilder(appearance.className()).append('|').append(partColor);
        for(String name:List.of("ColorMap","NormalMap","RoughnessMap","MetalnessMap","EmissiveMask")) {
            String id=Visuals.text(appearance,name+"Content");if(id.isEmpty())id=Visuals.text(appearance,name);node.properties.put(name,id);signature.append('|').append(id);
        }
        RbxColor3 color=Visuals.color(appearance,"Color",new RbxColor3(1,1,1));
        if(!appearance.isA("SurfaceAppearance"))color=new RbxColor3((partColor>>>16&255)/255f,(partColor>>>8&255)/255f,(partColor&255)/255f);
        node.properties.put("Color",new double[]{color.r,color.g,color.b});signature.append('|').append(color.r).append(',').append(color.g).append(',').append(color.b);
        Object mode=Visuals.get(appearance,"AlphaMode");int alpha=mode instanceof RbxEnumItem e?e.value:0;node.properties.put("AlphaMode",alpha);signature.append('|').append(alpha);
        double strength=Visuals.number(appearance,"EmissiveStrength",1);var glow=Visuals.color(appearance,"EmissiveTint",new RbxColor3(1,1,1));
        node.properties.put("EmissiveStrength",strength);node.properties.put("EmissiveTint",new double[]{glow.r,glow.g,glow.b});signature.append('|').append(strength).append('|').append(glow.r).append(',').append(glow.g).append(',').append(glow.b);
        String key=signature.toString();Entry old=CACHE.get(key);
        if(old!=null)return old.future.isDone()&&!old.future.isCompletedExceptionally()?old.future.getNow(null):null;
        while((CACHE.size()>=1024||bytes>768L*1024*1024)&&!CACHE.isEmpty()) {
            var it=CACHE.entrySet().iterator();var entry=it.next();
            if(!entry.getValue().future.isDone())return null;
            Surface surface=entry.getValue().future.isCompletedExceptionally()?null:entry.getValue().future.getNow(null);if(surface!=null)release(surface);bytes-=entry.getValue().bytes;it.remove();
        }
        CompletableFuture<Surface> future=new CompletableFuture<>();CACHE.put(key,new Entry(future,0));
        try { com.roblocraft.luau.mc.FxAssets.EXECUTOR.execute(() -> {
            try {
                var mc=Minecraft.getInstance();var pipeline=new AvatarPipeline(new AvatarHttp(),new AvatarCache(mc.gameDirectory.toPath()),com.roblocraft.client.roblox.UsernameClient.key());
                Pbr.Baked baked=Pbr.bake(Pbr.read(pipeline,node),partColor);
                long size=(long)baked.color().getWidth()*baked.color().getHeight()*16;
                mc.execute(() -> {
                    if(!CACHE.containsKey(key)){future.completeExceptionally(new java.io.IOException("Surface evicted"));return;}
                    ResourceLocation location=ResourceLocation.fromNamespaceAndPath("roblocraft","luau/surface_"+ ++serial);
                    upload(baked.color(),location);if(baked.normal()!=null)upload(baked.normal(),suffix(location,"_n"));if(baked.specular()!=null)upload(baked.specular(),suffix(location,"_s"));
                    ResourceLocation emissive=null;if(baked.glow()!=null){emissive=suffix(location,"_e");upload(baked.glow(),emissive);}
                    Surface result=new Surface(location,new com.roblocraft.client.avatar.Look(0,0,false,baked.gloss(),baked.metalness(),emissive));
                    bytes+=size;CACHE.put(key,new Entry(future,size));future.complete(result);
                });
            } catch(Exception ex) { future.completeExceptionally(ex); if(LOGGED.add(key))com.roblocraft.Roblocraft.LOGGER.warn(com.roblocraft.roblox.AssetFailures.message("image",key,ex)); }
        }); } catch(RejectedExecutionException ex) { future.completeExceptionally(ex); }
        return null;
    }
    private static ResourceLocation suffix(ResourceLocation location,String suffix) { return ResourceLocation.fromNamespaceAndPath(location.getNamespace(),location.getPath()+suffix); }
    private static void upload(BufferedImage image,ResourceLocation location) {
        var nativeImage=new com.mojang.blaze3d.platform.NativeImage(image.getWidth(),image.getHeight(),false);
        for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++){int argb=image.getRGB(x,y);nativeImage.setPixelRGBA(x,y,(argb&0xff00ff00)|(argb>>>16&255)|(argb&255)<<16);}
        Minecraft.getInstance().getTextureManager().register(location,new net.minecraft.client.renderer.texture.DynamicTexture(nativeImage));
        int visible=0,semi=0;for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++){int a=image.getRGB(x,y)>>>24;if(a>0){visible++;if(a<255)semi++;}}
        com.roblocraft.client.avatar.AvatarRenderType.alpha(location,visible==0?0:(float)semi/visible);
    }
    private static void release(Surface surface) { var manager=Minecraft.getInstance().getTextureManager();manager.release(surface.texture);com.roblocraft.client.avatar.AvatarRenderType.forget(surface.texture);manager.release(suffix(surface.texture,"_n"));manager.release(suffix(surface.texture,"_s"));if(surface.look.glow()!=null)manager.release(surface.look.glow()); }
    public static float[] cube(float sx,float sy,float sz,float tile) {
        float[] result=new float[36*8];int at=0;
        for(int axis=0;axis<3;axis++)for(int sign:new int[]{-1,1}) {
            int u=(axis+1)%3,v=(axis+2)%3;float[] size={sx,sy,sz};
            int[][] corners={{-1,-1},{1,-1},{1,1},{-1,1}};int[] triangles=sign>0?new int[]{0,1,2,0,2,3}:new int[]{0,2,1,0,3,2};
            for(int index:triangles){float[] p=new float[3];p[axis]=sign*size[axis]*.5f;p[u]=corners[index][0]*size[u]*.5f;p[v]=corners[index][1]*size[v]*.5f;result[at++]=p[0];result[at++]=p[1];result[at++]=p[2];result[at++]=(corners[index][0]+1)*.5f*size[u]/tile;result[at++]=(corners[index][1]+1)*.5f*size[v]/tile;for(int j=0;j<3;j++)result[at++]=j==axis?sign:0;}
        }
        return result;
    }
}
