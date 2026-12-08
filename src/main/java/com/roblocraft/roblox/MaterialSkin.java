package com.roblocraft.roblox;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * The classic surface materials on untextured avatar meshes (Wood, Slate, Concrete, CorrodedMetal, DiamondPlate, Foil, Grass, Ice). The patterns are the material swatches shipped with the 2016
 * client (content/textures/ui), the only material images it carries: each is turned into a grey detail map (mean brightness kept near 0.85 so the part color still decides the tone) and tiled.
 * The engine draws materials by projecting the pattern along the world axes, so a mesh given a material gets box-projected UVs, one stud per 26 px tile edge about every 2 studs.
 */
final class MaterialSkin {
    private static final Map<Integer,String> SWATCH=Map.ofEntries(Map.entry(512,"wood"),Map.entry(528,"wood"),Map.entry(800,"slate"),Map.entry(816,"concrete"),Map.entry(1040,"corrodedmetal"),Map.entry(1056,"diamondplate"),Map.entry(1072,"foil"),Map.entry(1280,"grass"),Map.entry(1284,"grass"),Map.entry(1536,"ice"),Map.entry(1552,"ice"));
    private static final Map<String,BufferedImage> CACHE=new HashMap<>();
    /** Studs one tile of the pattern spans. */
    static final float STUDS_PER_TILE=2f;

    static boolean has(int material){return SWATCH.containsKey(material);}

    /** A 104 px tile (the 26 px swatch magnified 4x, smoothly) as a grey detail map for {@code material}. */
    static synchronized BufferedImage detail(int material) throws IOException {
        String name=SWATCH.get(material);if(name==null)throw new IOException("No swatch for material "+material);
        var cached=CACHE.get(name);if(cached!=null)return cached;
        var swatch=AvatarPipeline.resourceImage("/assets/roblocraft/textures/materials/"+name+".png");
        int w=swatch.getWidth(),h=swatch.getHeight(),scale=4;var out=new BufferedImage(w*scale,h*scale,BufferedImage.TYPE_INT_ARGB);
        double[] luminance=new double[w*h];double mean=0;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){int p=swatch.getRGB(x,y);double l=(.299*(p>>16&255)+.587*(p>>8&255)+.114*(p&255))/255;luminance[y*w+x]=l;mean+=l;}
        mean=Math.max(mean/luminance.length,.05);
        for(int y=0;y<out.getHeight();y++)for(int x=0;x<out.getWidth();x++){
            // Bilinear sample of the wrapped swatch.
            double fx=(x+.5)/scale-.5,fy=(y+.5)/scale-.5;int x0=(int)Math.floor(fx),y0=(int)Math.floor(fy);double tx=fx-x0,ty=fy-y0;
            double a=at(luminance,w,h,x0,y0),b=at(luminance,w,h,x0+1,y0),c=at(luminance,w,h,x0,y0+1),d=at(luminance,w,h,x0+1,y0+1);
            double l=(a*(1-tx)+b*tx)*(1-ty)+(c*(1-tx)+d*tx)*ty;
            int v=(int)Math.round(Math.clamp(l/mean*.85,0,1)*255);out.setRGB(x,y,0xff000000|v<<16|v<<8|v);
        }
        CACHE.put(name,out);return out;
    }
    private static double at(double[] data,int w,int h,int x,int y){return data[Math.floorMod(y,h)*w+Math.floorMod(x,w)];}

    /** The mesh with box-projected UVs: every triangle gets its own corners, projected along the axis its normal points along most, one tile per {@link #STUDS_PER_TILE} studs. */
    static RbxMesh projectUv(RbxMesh mesh){
        var source=mesh.vertices();var faces=mesh.faces();float[][] vertices=new float[faces.length*3][];int[][] out=new int[faces.length][3];
        for(int f=0;f<faces.length;f++){
            float[] a=source[faces[f][0]],b=source[faces[f][1]],c=source[faces[f][2]];
            float ux=b[0]-a[0],uy=b[1]-a[1],uz=b[2]-a[2],wx=c[0]-a[0],wy=c[1]-a[1],wz=c[2]-a[2];
            float nx=Math.abs(uy*wz-uz*wy),ny=Math.abs(uz*wx-ux*wz),nz=Math.abs(ux*wy-uy*wx);
            int axis=nx>=ny&&nx>=nz?0:ny>=nz?1:2;int ua=axis==0?1:0,va=axis==2?1:2;
            for(int k=0;k<3;k++){
                var v=source[faces[f][k]].clone();v[6]=v[ua]/STUDS_PER_TILE;v[7]=v[va]/STUDS_PER_TILE;
                vertices[f*3+k]=v;out[f][k]=f*3+k;
            }
        }
        return new RbxMesh(vertices,out,mesh.skin());
    }
}
