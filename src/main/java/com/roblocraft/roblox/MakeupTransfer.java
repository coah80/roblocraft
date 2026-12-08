package com.roblocraft.roblox;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Face, lip and eye makeup: Decals with a WrapTextureTransfer child. The artwork lives in the UV space of the head's cage (UVMinBound to UVMaxBound is the rectangle it covers);
 * every texel of the head texture finds the point of the cage nearest to its surface position, and if that cage UV falls inside the rectangle the decal is blended there.
 * The edge fades with the engine's soft mask: smoothstep over 0.05 of the rectangle inside and 0.05 outside its border (research/modern-avatar-re.md section 5.1).
 */
final class MakeupTransfer {
    record Layer(int order,BufferedImage image,int color,float transparency,float[] min,float[] max) {}
    private static final float SOFT_INNER=.05f,SOFT_OUTER=.05f;

    /** One makeup item's decals as layers; texture and bounds come from the Decal and its WrapTextureTransfer child. */
    static List<Layer> read(AvatarPipeline pipeline,List<RbxModel.Node> nodes,int order) throws IOException {
        List<Layer> out=new ArrayList<>();
        for(var node:nodes){
            if(!node.className.equals("Decal"))continue;
            var transfer=node.children.stream().filter(n->n.className.equals("WrapTextureTransfer")).findFirst().orElse(null);if(transfer==null)continue;
            if(!(transfer.properties.get("UVMinBound") instanceof double[] lo)||!(transfer.properties.get("UVMaxBound") instanceof double[] hi)||lo.length<2||hi.length<2)continue;
            Object texture=node.properties.get("Texture");
            if(AvatarPipeline.id(texture)<=0){
                long pack=AvatarPipeline.id(node.properties.get("TexturePack"));
                if(pack>0){var m=Pattern.compile("<color>(\\d+)</color>").matcher(new String(pipeline.asset(pack,0),StandardCharsets.UTF_8));if(m.find())texture=Long.parseLong(m.group(1));}
            }
            if(AvatarPipeline.id(texture)<=0)continue;
            var image=pipeline.dependencyImage(texture);
            float[] c=node.properties.get("Color3") instanceof double[] v&&v.length>=3?new float[]{(float)v[0],(float)v[1],(float)v[2]}:new float[]{1,1,1};
            float transparency=node.properties.get("Transparency") instanceof Number n?Math.clamp(n.floatValue(),0,1):0;
            out.add(new Layer(order,image,(int)(c[0]*255)<<16|(int)(c[1]*255)<<8|(int)(c[2]*255),transparency,new float[]{(float)lo[0],(float)lo[1]},new float[]{(float)hi[0],(float)hi[1]}));
        }
        return out;
    }

    /** Blends the layers (lowest order first) onto a copy of the head texture. {@code cageToHead} places the cage mesh in the head mesh's space (the WrapTarget's CageOrigin). */
    static BufferedImage apply(BufferedImage base,RbxMesh head,RbxMesh cage,Matrix4f cageToHead,List<Layer> layers) {
        if(layers.isEmpty())return base;
        int w=base.getWidth(),h=base.getHeight();var out=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)out.setRGB(x,y,base.getRGB(x,y));
        var grid=new Grid(cage,cageToHead);
        var sorted=new ArrayList<>(layers);sorted.sort(Comparator.comparingInt(Layer::order));
        // cage UV of every head texel, computed once: nearest cage point per texel
        float[] cu=new float[w*h],cv=new float[w*h];Arrays.fill(cu,Float.NaN);
        var p=new float[3];var hit=new float[3];
        for(var f:head.faces()){
            var a=head.vertices()[f[0]];var b=head.vertices()[f[1]];var c=head.vertices()[f[2]];
            float x0=a[6]*w,y0=a[7]*h,x1=b[6]*w,y1=b[7]*h,x2=c[6]*w,y2=c[7]*h;
            float den=(y1-y2)*(x0-x2)+(x2-x1)*(y0-y2);if(Math.abs(den)<1e-9f)continue;
            int minx=Math.max(0,(int)Math.floor(Math.min(x0,Math.min(x1,x2)))),maxx=Math.min(w-1,(int)Math.ceil(Math.max(x0,Math.max(x1,x2))));
            int miny=Math.max(0,(int)Math.floor(Math.min(y0,Math.min(y1,y2)))),maxy=Math.min(h-1,(int)Math.ceil(Math.max(y0,Math.max(y1,y2))));
            for(int y=miny;y<=maxy;y++)for(int x=minx;x<=maxx;x++){
                float l0=((y1-y2)*(x+.5f-x2)+(x2-x1)*(y+.5f-y2))/den,l1=((y2-y0)*(x+.5f-x2)+(x0-x2)*(y+.5f-y2))/den,l2=1-l0-l1;
                if(l0<-.02f||l1<-.02f||l2<-.02f)continue;
                for(int k=0;k<3;k++)p[k]=l0*a[k]+l1*b[k]+l2*c[k];
                if(grid.nearest(p,hit)){cu[y*w+x]=hit[0];cv[y*w+x]=hit[1];}
            }
        }
        for(var layer:sorted){
            var image=layer.image();int iw=image.getWidth(),ih=image.getHeight();float spanU=layer.max()[0]-layer.min()[0],spanV=layer.max()[1]-layer.min()[1];if(spanU<=1e-6f||spanV<=1e-6f)continue;
            for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                float u=cu[y*w+x];if(Float.isNaN(u))continue;
                float s=(u-layer.min()[0])/spanU,t=(cv[y*w+x]-layer.min()[1])/spanV;
                if(s<-SOFT_OUTER||s>1+SOFT_OUTER||t<-SOFT_OUTER||t>1+SOFT_OUTER)continue;
                float mask=edge(s,t);if(mask<=0)continue;
                int texel=image.getRGB(Math.clamp((int)(s*iw),0,iw-1),Math.clamp((int)(t*ih),0,ih-1));
                float alpha=(texel>>>24)/255f*mask*(1-layer.transparency());if(alpha<=0)continue;
                int dst=out.getRGB(x,y);
                float r=((texel>>16&255)*(layer.color()>>16&255)/255f),g=((texel>>8&255)*(layer.color()>>8&255)/255f),b=((texel&255)*(layer.color()&255)/255f);
                int nr=Math.round(r*alpha+(dst>>16&255)*(1-alpha)),ng=Math.round(g*alpha+(dst>>8&255)*(1-alpha)),nb=Math.round(b*alpha+(dst&255)*(1-alpha));
                out.setRGB(x,y,(dst&0xff000000)|nr<<16|ng<<8|nb);
            }
        }
        return out;
    }
    /** 1 inside the rectangle, fading to 0 across 0.05 inside and 0.05 outside its border with a smoothstep. */
    private static float edge(float s,float t){
        float dx=Math.max(s-1,-s),dy=Math.max(t-1,-t),d=Math.max(dx,dy);
        if(d<-SOFT_INNER)return 1;
        float k=Math.clamp((d+SOFT_INNER)/(SOFT_INNER+SOFT_OUTER),0,1);return 1-(3-2*k)*k*k;
    }

    /** Uniform grid over the cage triangles for nearest point queries; hits return the cage UV of the closest point. */
    private static final class Grid {
        final float[][] pos;final float[][] uv;final int[][] tris;final Map<Long,List<Integer>> cells=new HashMap<>();final float cell;
        Grid(RbxMesh cage,Matrix4f place){
            var vs=cage.vertices();pos=new float[vs.length][];uv=new float[vs.length][];var t=new Vector3f();
            float[] lo={1e9f,1e9f,1e9f},hi={-1e9f,-1e9f,-1e9f};
            for(int i=0;i<vs.length;i++){place.transformPosition(vs[i][0],vs[i][1],vs[i][2],t);pos[i]=new float[]{t.x,t.y,t.z};uv[i]=new float[]{vs[i][6],vs[i][7]};for(int j=0;j<3;j++){lo[j]=Math.min(lo[j],pos[i][j]);hi[j]=Math.max(hi[j],pos[i][j]);}}
            tris=cage.faces();cell=Math.max(.05f,Math.max(hi[0]-lo[0],Math.max(hi[1]-lo[1],hi[2]-lo[2]))/24);
            for(int f=0;f<tris.length;f++){
                float[] a=pos[tris[f][0]],b=pos[tris[f][1]],c=pos[tris[f][2]];
                int[] min=new int[3],max=new int[3];for(int j=0;j<3;j++){min[j]=(int)Math.floor(Math.min(a[j],Math.min(b[j],c[j]))/cell);max[j]=(int)Math.floor(Math.max(a[j],Math.max(b[j],c[j]))/cell);}
                for(int x=min[0];x<=max[0];x++)for(int y=min[1];y<=max[1];y++)for(int z=min[2];z<=max[2];z++)cells.computeIfAbsent(key(x,y,z),k->new ArrayList<>()).add(f);
            }
        }
        static long key(int x,int y,int z){return ((long)(x&0x1fffff)<<42)|((long)(y&0x1fffff)<<21)|(z&0x1fffff);}
        /** Closest cage point within 3 cells; writes its (u, v) into {@code out}. */
        boolean nearest(float[] p,float[] out){
            int cx=(int)Math.floor(p[0]/cell),cy=(int)Math.floor(p[1]/cell),cz=(int)Math.floor(p[2]/cell);
            float best=Float.MAX_VALUE;boolean found=false;float[] q=new float[3];float[] bary=new float[3];
            for(int ring=1;ring<=3&&!found;ring++){
                for(int x=cx-ring;x<=cx+ring;x++)for(int y=cy-ring;y<=cy+ring;y++)for(int z=cz-ring;z<=cz+ring;z++){
                    var list=cells.get(key(x,y,z));if(list==null)continue;
                    for(int f:list){
                        float d=closest(p,pos[tris[f][0]],pos[tris[f][1]],pos[tris[f][2]],q,bary);
                        if(d<best){best=d;found=true;float[] ua=uv[tris[f][0]],ub=uv[tris[f][1]],uc=uv[tris[f][2]];out[0]=bary[0]*ua[0]+bary[1]*ub[0]+bary[2]*uc[0];out[1]=bary[0]*ua[1]+bary[1]*ub[1]+bary[2]*uc[1];}
                    }
                }
            }
            return found&&best<(cell*3)*(cell*3);
        }
    }
    /** Closest point on a triangle (Ericson, Real-Time Collision Detection); returns the squared distance and the barycentric coordinates of the point. */
    private static float closest(float[] p,float[] a,float[] b,float[] c,float[] q,float[] bary){
        float abx=b[0]-a[0],aby=b[1]-a[1],abz=b[2]-a[2],acx=c[0]-a[0],acy=c[1]-a[1],acz=c[2]-a[2],apx=p[0]-a[0],apy=p[1]-a[1],apz=p[2]-a[2];
        float d1=abx*apx+aby*apy+abz*apz,d2=acx*apx+acy*apy+acz*apz;
        float u,v,w;
        if(d1<=0&&d2<=0){u=1;v=0;w=0;}
        else{
            float bpx=p[0]-b[0],bpy=p[1]-b[1],bpz=p[2]-b[2],d3=abx*bpx+aby*bpy+abz*bpz,d4=acx*bpx+acy*bpy+acz*bpz;
            if(d3>=0&&d4<=d3){u=0;v=1;w=0;}
            else{
                float vc=d1*d4-d3*d2;
                if(vc<=0&&d1>=0&&d3<=0){float t=d1/(d1-d3);u=1-t;v=t;w=0;}
                else{
                    float cpx=p[0]-c[0],cpy=p[1]-c[1],cpz=p[2]-c[2],d5=abx*cpx+aby*cpy+abz*cpz,d6=acx*cpx+acy*cpy+acz*cpz;
                    if(d6>=0&&d5<=d6){u=0;v=0;w=1;}
                    else{
                        float vb=d5*d2-d1*d6;
                        if(vb<=0&&d2>=0&&d6<=0){float t=d2/(d2-d6);u=1-t;v=0;w=t;}
                        else{
                            float va=d3*d6-d5*d4;
                            if(va<=0&&(d4-d3)>=0&&(d5-d6)>=0){float t=(d4-d3)/((d4-d3)+(d5-d6));u=0;v=1-t;w=t;}
                            else{float den=1f/(va+vb+vc);v=vb*den;w=vc*den;u=1-v-w;}
                        }
                    }
                }
            }
        }
        bary[0]=u;bary[1]=v;bary[2]=w;
        q[0]=u*a[0]+v*b[0]+w*c[0];q[1]=u*a[1]+v*b[1]+w*c[1];q[2]=u*a[2]+v*b[2]+w*c[2];
        float dx=p[0]-q[0],dy=p[1]-q[1],dz=p[2]-q[2];return dx*dx+dy*dy+dz*dz;
    }
}
