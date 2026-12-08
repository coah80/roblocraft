package com.roblocraft.roblox;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * SurfaceAppearance: reads the maps of the instance (or of the TexturePack asset it points at) and bakes them into what the mod can draw.
 * Roblox lights these per pixel (GGX with Schlick fresnel, metalness from the Specular red, roughness 0.089 + 0.911 * green, an environment probe for metals);
 * with the CPU vertex lighting there is no per pixel light, so the maps are folded into the color texture instead: metals are tinted and brightened the way a probe
 * reflection of the albedo would look, the normal map becomes a fixed light shading of the surface bumps, and the emissive mask becomes a separate texture drawn full bright.
 * For shader packs the maps are also repacked in the LabPBR layout (normal xy, smoothness, F0 or metal flag, emission).
 */
public final class Pbr {
    /** AlphaMode of a SurfaceAppearance (Enum.AlphaMode values). */
    static final int OVERLAY=0,TRANSPARENCY=1,TINT_MASK=2,OPAQUE=3;
    public record Maps(BufferedImage color,BufferedImage normal,BufferedImage metalness,BufferedImage roughness,BufferedImage emissive,int alphaMode,float[] tint,float emissiveStrength,float[] emissiveTint) {
        boolean any(){return color!=null||normal!=null||metalness!=null||roughness!=null||emissive!=null;}
    }
    public record Baked(BufferedImage color,BufferedImage glow,BufferedImage normal,BufferedImage specular,float gloss,float metalness) {}

    /** The maps of a SurfaceAppearance node; images that fail to load are skipped so one bad map does not lose the item. */
    public static Maps read(AvatarPipeline pipeline,RbxModel.Node node) throws IOException {
        Object color=first(node,"ColorMap","ColorMapContent"),normal=first(node,"NormalMap","NormalMapContent"),metal=first(node,"MetalnessMap","MetalnessMapContent"),rough=first(node,"RoughnessMap","RoughnessMapContent"),emissive=first(node,"EmissiveMask","EmissiveMaskContent");
        int alpha=node.properties.get("AlphaMode") instanceof Number n?n.intValue():OVERLAY;
        long pack=AvatarPipeline.id(first(node,"TexturePack","TexturePackContent"));
        if(pack>0){
            try {
                String xml=new String(pipeline.asset(pack,0),StandardCharsets.UTF_8);
                if(AvatarPipeline.id(color)<=0)color=packed(xml,"color");
                if(AvatarPipeline.id(normal)<=0)normal=packed(xml,"normal");
                if(AvatarPipeline.id(metal)<=0)metal=packed(xml,"metalness");
                if(AvatarPipeline.id(rough)<=0)rough=packed(xml,"roughness");
                if(AvatarPipeline.id(emissive)<=0)emissive=packed(xml,"emissive");
                var m=Pattern.compile("<alphamode>(\\d+)</alphamode>").matcher(xml);if(m.find()&&!node.properties.containsKey("AlphaMode"))alpha=Integer.parseInt(m.group(1));
            } catch(IOException|RuntimeException e) {com.roblocraft.Roblocraft.LOGGER.info("Texture pack {} unavailable: {}",pack,e.toString());}
        }
        float[] tint=rgb(node.properties.get("Color"),new float[]{1,1,1}),emissiveTint=rgb(node.properties.get("EmissiveTint"),new float[]{1,1,1});
        float strength=node.properties.get("EmissiveStrength") instanceof Number n?Math.clamp(n.floatValue(),0,40):1;
        return new Maps(image(pipeline,color),image(pipeline,normal),image(pipeline,metal),image(pipeline,rough),image(pipeline,emissive),alpha,tint,strength,emissiveTint);
    }
    private static final java.util.Set<String> LOGGED=failureLog();
    private static java.util.Set<String> failureLog(){return java.util.Collections.synchronizedSet(new java.util.LinkedHashSet<>());}
    private static BufferedImage image(AvatarPipeline pipeline,Object id){
        try {return AvatarPipeline.id(id)>0?pipeline.dependencyImage(id):null;}
        catch(IOException|RuntimeException e){
            String key=String.valueOf(id);
            if(LOGGED.add(key))com.roblocraft.Roblocraft.LOGGER.warn(com.roblocraft.roblox.AssetFailures.message("image",key,e));
            return null;
        }
    }
    private static Object first(RbxModel.Node node,String... names){for(String name:names){Object v=node.properties.get(name);if(v!=null&&AvatarPipeline.id(v)>0)return v;}return null;}
    private static Object packed(String xml,String tag){var m=Pattern.compile("<"+tag+">(\\d+)</"+tag+">").matcher(xml);return m.find()?Long.parseLong(m.group(1)):null;}
    private static float[] rgb(Object v,float[] fallback){return v instanceof double[] c&&c.length>=3?new float[]{(float)c[0],(float)c[1],(float)c[2]}:fallback;}

    private static final float LIGHT_X=-.35f,LIGHT_Y=.45f,LIGHT_Z=.82f;
    /** Bakes the maps. {@code partColor} is the part color the Overlay mode shows through transparent texels; base is the color texture to bake onto (the ColorMap itself, or white for maps without one). */
    public static Baked bake(Maps maps,int partColor) {
        BufferedImage base=maps.color();
        int w=base==null?(maps.normal()!=null?maps.normal().getWidth():maps.emissive()!=null?maps.emissive().getWidth():maps.metalness()!=null?maps.metalness().getWidth():maps.roughness()!=null?maps.roughness().getWidth():1):base.getWidth();
        int h=base==null?(maps.normal()!=null?maps.normal().getHeight():maps.emissive()!=null?maps.emissive().getHeight():maps.metalness()!=null?maps.metalness().getHeight():maps.roughness()!=null?maps.roughness().getHeight():1):base.getHeight();
        var color=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        boolean glowing=maps.emissive()!=null&&maps.emissiveStrength()>0;
        var glow=glowing?new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB):null;
        var normalOut=maps.normal()!=null?new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB):null;
        boolean specularMaps=maps.metalness()!=null||maps.roughness()!=null||glowing;
        var specular=specularMaps?new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB):null;
        float pr=(partColor>>16&255)/255f,pg=(partColor>>8&255)/255f,pb=(partColor&255)/255f;
        double glossSum=0,metalSum=0;long counted=0;
        float lightLength=(float)Math.sqrt(LIGHT_X*LIGHT_X+LIGHT_Y*LIGHT_Y+LIGHT_Z*LIGHT_Z),lx=LIGHT_X/lightLength,ly=LIGHT_Y/lightLength,lz=LIGHT_Z/lightLength;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            float u=(x+.5f)/w,v=(y+.5f)/h;
            int c=base==null?0xffffffff:base.getRGB(x,y);
            float a=(c>>>24)/255f,r=(c>>16&255)/255f,g=(c>>8&255)/255f,b=(c&255)/255f;
            float tr=r*maps.tint()[0],tg=g*maps.tint()[1],tb=b*maps.tint()[2];
            float outR,outG,outB,outA=1;
            if(base==null){outR=pr*maps.tint()[0];outG=pg*maps.tint()[1];outB=pb*maps.tint()[2];}
            else switch(maps.alphaMode()){
                case TRANSPARENCY->{outR=tr;outG=tg;outB=tb;outA=a;}
                case TINT_MASK->{outR=r+(tr-r)*a;outG=g+(tg-g)*a;outB=b+(tb-b)*a;}
                case OPAQUE->{outR=tr;outG=tg;outB=tb;}
                default->{outR=pr+(tr-pr)*a;outG=pg+(tg-pg)*a;outB=pb+(tb-pb)*a;}
            }
            float metal=maps.metalness()==null?0:sample(maps.metalness(),u,v,0);
            float roughnessSource=maps.roughness()==null?1:sample(maps.roughness(),u,v,0);
            float roughness=.089f+roughnessSource*.911f,gloss=1-roughness;
            float emission=glowing?sample(maps.emissive(),u,v,0):0;
            if(metal>0){
                float lift=1.12f+.2f*gloss;
                float mr=(float)Math.pow(outR,1.25)*lift,mg=(float)Math.pow(outG,1.25)*lift,mb=(float)Math.pow(outB,1.25)*lift;
                outR+=(mr-outR)*metal;outG+=(mg-outG)*metal;outB+=(mb-outB)*metal;
            }
            float shade=1;
            if(maps.normal()!=null){
                int n=sampleRgb(maps.normal(),u,v);
                float nx=(n>>16&255)/127.5f-1,ny=(n>>8&255)/127.5f-1,nz=(float)Math.sqrt(Math.max(0,1-nx*nx-ny*ny));
                float lit=Math.clamp((nx*lx+ny*ly+nz*lz)/lz,.45f,1.55f);
                shade=1+(lit-1)*.55f;
                if(normalOut!=null)normalOut.setRGB(x,y,0xff000000|(n&0xff0000)|(n&0xff00)|255);
            }
            outR*=shade;outG*=shade;outB*=shade;
            color.setRGB(x,y,pack(outA,outR,outG,outB));
            if(glow!=null){float k=Math.clamp(emission*maps.emissiveStrength(),0,1.5f);float er=Math.clamp(outR*maps.emissiveTint()[0]*k,0,1),eg=Math.clamp(outG*maps.emissiveTint()[1]*k,0,1),eb=Math.clamp(outB*maps.emissiveTint()[2]*k,0,1);glow.setRGB(x,y,pack(emission>.02f?1:0,er,eg,eb));}
            if(specular!=null){
                float smooth=1-(float)Math.sqrt(roughness);int f0=metal>=.5f?255:10;
                int e=glowing&&emission>.02f?(int)Math.min(254,emission*Math.min(maps.emissiveStrength(),1)*254):255;
                specular.setRGB(x,y,(e<<24)|(Math.clamp(Math.round(smooth*255),0,255)<<16)|(f0<<8));
            }
            if(a>0.02f){glossSum+=gloss;metalSum+=metal;counted++;}
        }
        float gloss=counted==0?0:(float)(glossSum/counted),metal=counted==0?0:(float)(metalSum/counted);
        if(maps.roughness()==null)gloss=0;
        return new Baked(color,glow,normalOut,specular,gloss,metal);
    }
    private static int pack(float a,float r,float g,float b){return (int)(Math.clamp(a,0,1)*255+.5f)<<24|(int)(Math.clamp(r,0,1)*255+.5f)<<16|(int)(Math.clamp(g,0,1)*255+.5f)<<8|(int)(Math.clamp(b,0,1)*255+.5f);}
    /** One channel (0 red, 1 green, 2 blue) of a map at uv, 0 to 1. */
    private static float sample(BufferedImage image,float u,float v,int channel){
        int p=image.getRGB(Math.clamp((int)(u*image.getWidth()),0,image.getWidth()-1),Math.clamp((int)(v*image.getHeight()),0,image.getHeight()-1));
        return (p>>(16-8*channel)&255)/255f;
    }
    private static int sampleRgb(BufferedImage image,float u,float v){return image.getRGB(Math.clamp((int)(u*image.getWidth()),0,image.getWidth()-1),Math.clamp((int)(v*image.getHeight()),0,image.getHeight()-1));}
}
