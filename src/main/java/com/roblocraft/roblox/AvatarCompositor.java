package com.roblocraft.roblox;

import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;

public final class AvatarCompositor {
    private static final Map<String,RbxMesh> MESHES=new HashMap<>();
    public static BufferedImage atlas(int[] colors,BufferedImage base,BufferedImage pants,BufferedImage shirt,BufferedImage graphic,BufferedImage overlay) throws IOException {
        float[] pixels=new float[1024*512*4];
        String[] parts={"Torso","RightArm","LeftArm","RightLeg","LeftLeg"};
        for(int i=0;i<parts.length;i++)layer(pixels,"Composit"+parts[i]+"Base",null,colors[i+1]);
        if(base!=null)layer(pixels,"CompositFullAtlasBaseTexture",base,0);
        if(pants!=null)layer(pixels,"CompositPantsTemplate",pants,0);
        if(shirt!=null)layer(pixels,"CompositShirtTemplate",shirt,0);
        if(graphic!=null)layer(pixels,"CompositTShirt",graphic,0);
        if(overlay!=null)layer(pixels,"CompositFullAtlasOverlayTexture",overlay,0);
        var image=new BufferedImage(1024,512,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<512;y++)for(int x=0;x<1024;x++){int o=(y*1024+x)*4;image.setRGB(x,y,channel(pixels[o+3])<<24|channel(pixels[o])<<16|channel(pixels[o+1])<<8|channel(pixels[o+2]));}
        return image;
    }
    private static int channel(float v){return (int)(Math.clamp(v,0,1)*255);}
    private static synchronized RbxMesh mesh(String name) throws IOException {
        var mesh=MESHES.get(name);if(mesh!=null)return mesh;
        try(var in=AvatarCompositor.class.getResourceAsStream("/assets/roblocraft/avatar/composit/"+name+".mesh")){mesh=RbxMesh.parse(Objects.requireNonNull(in).readAllBytes());MESHES.put(name,mesh);return mesh;}
    }
    private static void layer(float[] dst,String name,BufferedImage image,int color) throws IOException {
        var mesh=mesh(name);var vertices=mesh.vertices();
        for(var face:mesh.faces()) {
            float[] p=vertices[face[0]],q=vertices[face[1]],r=vertices[face[2]];
            float x0=p[0],y0=512-p[1],x1=q[0],y1=512-q[1],x2=r[0],y2=512-r[1];
            float den=(y1-y2)*(x0-x2)+(x2-x1)*(y0-y2);if(Math.abs(den)<1e-12)continue;
            int minx=Math.max(0,(int)Math.floor(Math.min(x0,Math.min(x1,x2)))),maxx=Math.min(1023,(int)Math.ceil(Math.max(x0,Math.max(x1,x2))));
            int miny=Math.max(0,(int)Math.floor(Math.min(y0,Math.min(y1,y2)))),maxy=Math.min(511,(int)Math.ceil(Math.max(y0,Math.max(y1,y2))));
            for(int y=miny;y<=maxy;y++)for(int x=minx;x<=maxx;x++) {
                double a=((y1-y2)*(x+.5-x2)+(x2-x1)*(y+.5-y2))/den;
                double b=((y2-y0)*(x+.5-x2)+(x0-x2)*(y+.5-y2))/den,c=1-a-b;
                if(a<-1e-6||b<-1e-6||c<-1e-6)continue;
                int rgba=0xff000000|color;
                if(image!=null){double u=a*p[6]+b*q[6]+c*r[6],v=a*p[7]+b*q[7]+c*r[7];rgba=image.getRGB(Math.clamp((int)(u*image.getWidth()),0,image.getWidth()-1),Math.clamp((int)(v*image.getHeight()),0,image.getHeight()-1));}
                float alpha=(rgba>>>24)/255f;int o=(y*1024+x)*4;
                dst[o]=(rgba>>16&255)/255f*alpha+dst[o]*(1-alpha);dst[o+1]=(rgba>>8&255)/255f*alpha+dst[o+1]*(1-alpha);dst[o+2]=(rgba&255)/255f*alpha+dst[o+2]*(1-alpha);dst[o+3]=alpha+dst[o+3]*(1-alpha);
            }
        }
    }
    public static BufferedImage face(BufferedImage decal,int color) {
        var image=new BufferedImage(decal.getWidth(),decal.getHeight(),BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++) {int p=decal.getRGB(x,y);float a=(p>>>24)/255f;int r=Math.round((p>>16&255)*a+(color>>16&255)*(1-a)),g=Math.round((p>>8&255)*a+(color>>8&255)*(1-a)),b=Math.round((p&255)*a+(color&255)*(1-a));image.setRGB(x,y,0xff000000|r<<16|g<<8|b);}
        return image;
    }
}
