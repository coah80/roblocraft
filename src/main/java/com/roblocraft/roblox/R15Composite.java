package com.roblocraft.roblox;

import java.awt.image.BufferedImage;
import java.util.Map;

public final class R15Composite {
    private static final float TEMPLATE_W=585,TEMPLATE_H=559;
    private static final int TORSO_W=388,TORSO_H=272,LIMB_W=264,LIMB_H=284,GAP=4,PADDING=2;
    private static final int SHEET_W=TORSO_W+LIMB_W*2+GAP*2,SHEET_H=LIMB_H*2+GAP;
    private record Region(int x,int y,int w,int h) {}
    private record Group(float px,float fr,float nx,float bk) {}
    private static final Group LEFT=new Group(506,308,374,440),RIGHT=new Group(151,217,19,85);
    private static final Region TORSO=new Region(0,0,TORSO_W,TORSO_H),RIGHT_ARM=new Region(TORSO_W+GAP,0,LIMB_W,LIMB_H),LEFT_ARM=new Region(TORSO_W+LIMB_W+GAP*2,0,LIMB_W,LIMB_H),RIGHT_LEG=new Region(0,LIMB_H+GAP,LIMB_W,LIMB_H),LEFT_LEG=new Region(LIMB_W+GAP,LIMB_H+GAP,LIMB_W,LIMB_H);
    private static final Map<String,Region> REGIONS=Map.of("torso",TORSO,"rightarm",RIGHT_ARM,"leftarm",LEFT_ARM,"rightleg",RIGHT_LEG,"leftleg",LEFT_LEG);
    private R15Composite() {}

    private static final class Layer {
        final int w,h;final int[] argb;final boolean[] covered;final BufferedImage image;
        Layer(int w,int h,BufferedImage image){this.w=w;this.h=h;this.image=image;argb=new int[w*h];covered=new boolean[w*h];}
        void tri(float x0,float y0,float u0,float v0,float x1,float y1,float u1,float v1,float x2,float y2,float u2,float v2){
            float den=(y1-y2)*(x0-x2)+(x2-x1)*(y0-y2);if(Math.abs(den)<1e-6f)return;
            int minx=Math.max(0,(int)Math.floor(Math.min(x0,Math.min(x1,x2)))),maxx=Math.min(w-1,(int)Math.ceil(Math.max(x0,Math.max(x1,x2))));
            int miny=Math.max(0,(int)Math.floor(Math.min(y0,Math.min(y1,y2)))),maxy=Math.min(h-1,(int)Math.ceil(Math.max(y0,Math.max(y1,y2))));
            int iw=image.getWidth(),ih=image.getHeight();
            for(int y=miny;y<=maxy;y++)for(int x=minx;x<=maxx;x++){
                float px=x+.5f,py=y+.5f;
                float a=((y1-y2)*(px-x2)+(x2-x1)*(py-y2))/den,b=((y2-y0)*(px-x2)+(x0-x2)*(py-y2))/den,c=1-a-b;
                if(a<-1e-4f||b<-1e-4f||c<-1e-4f)continue;
                float u=(a*u0+b*u1+c*u2)/TEMPLATE_W,v=(a*v0+b*v1+c*v2)/TEMPLATE_H;
                int o=(h-1-y)*w+x;argb[o]=image.getRGB(Math.clamp((int)(u*iw),0,iw-1),Math.clamp((int)(v*ih),0,ih-1));covered[o]=true;
            }
        }
        void quad(float x0,float y0,float u0,float v0,float x1,float y1,float u1,float v1,float x2,float y2,float u2,float v2,float x3,float y3,float u3,float v3){
            tri(x0,y0,u0,v0,x1,y1,u1,v1,x2,y2,u2,v2);tri(x0,y0,u0,v0,x2,y2,u2,v2,x3,y3,u3,v3);
        }
        void rect(float x0,float y0,float x1,float y1,float tx0,float ty0,float tx1,float ty1){
            quad(x0,y1,tx0,ty0,x0,y0,tx0,ty1,x1,y0,tx1,ty1,x1,y1,tx1,ty0);
        }
        void wedge(float ax,float ay,float au,float bx,float by,float bu,float cx,float cy,float cu,float row,float middle){
            tri(ax,ay,au,row,bx,by,bu,row,cx,cy,cu,middle);
        }
        void pad(){
            for(int pass=0;pass<PADDING;pass++){
                boolean[] before=covered.clone();
                for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                    int o=y*w+x;if(before[o])continue;
                    for(int dy=-1;dy<=1&&!covered[o];dy++)for(int dx=-1;dx<=1;dx++){
                        int nx=x+dx,ny=y+dy;
                        if(nx<0||ny<0||nx>=w||ny>=h||!before[ny*w+nx])continue;
                        argb[o]=argb[ny*w+nx];covered[o]=true;break;
                    }
                }
            }
        }
    }

    private static void torso(Layer t){
        t.rect(2,6,130,70,231,204,359,268);
        t.rect(2,70,130,198,231,74,359,202);
        t.rect(2,198,130,262,231,8,359,72);
        t.rect(130,70,194,198,361,74,425,202);
        t.rect(194,70,322,198,427,74,555,202);
        t.rect(322,70,386,198,165,74,229,202);
        t.wedge(134,66,229,134,34,165,166,50,198,170,170);
        t.wedge(198,34,359,134,34,231,166,50,293,170,170);
        t.wedge(198,66,361,198,34,425,166,50,394,170,170);
        t.wedge(134,66,555,198,66,427,166,50,490,170,170);
        t.wedge(134,234,229,134,202,165,166,218,198,170,170);
        t.wedge(198,202,427,134,202,555,166,218,493,170,170);
        t.wedge(198,234,361,198,202,425,166,218,394,170,170);
        t.wedge(134,234,231,198,234,359,166,218,296,170,170);
    }
    private static void endOpen(Layer t,Group g,float x,float y,float row,float middle,float dp,float df,float dn){
        float x1=x+32,y1=y+32,cx=x+16,cy=y+16;
        t.wedge(x,y1,g.px,x,y,g.px+64,cx,cy,g.px+dp,row,middle);
        t.wedge(x1,y,g.fr+64,x,y,g.fr,cx,cy,g.fr+df,row,middle);
        t.wedge(x1,y1,g.nx+64,x1,y,g.nx,cx,cy,g.nx+dn,row,middle);
        t.wedge(x,y1,g.bk+64,x1,y1,g.bk,cx,cy,g.bk+32,row,middle);
    }
    private static void endClosed(Layer t,Group g,float x,float y,float row){
        float x1=x+32,y1=y+32,cx=x+16,cy=y+16;
        t.wedge(x,y1,g.px+64,x,y,g.px,cx,cy,g.px+33,row,row);
        t.wedge(x1,y,g.bk,x,y,g.bk+64,cx,cy,g.bk+32,row,row);
        t.wedge(x1,y1,g.nx,x1,y,g.nx+64,cx,cy,g.nx+34,row,row);
        t.wedge(x,y1,g.fr,x1,y1,g.fr+64,cx,cy,g.fr+33,row,row);
    }
    private static void limb(Layer t,Group g){
        t.quad(2,218,g.fr,289,66,218,g.fr,353,66,282,g.fr+64,353,2,282,g.fr+64,289);
        t.rect(2,106,66,218,g.px,355,g.px+64,467);
        t.rect(66,106,130,218,g.fr,355,g.fr+64,467);
        t.rect(130,106,194,218,g.nx,355,g.nx+64,467);
        t.rect(194,106,258,218,g.bk,355,g.bk+64,467);
        t.rect(2,50,66,66,g.px,467,g.px+64,483);
        t.rect(66,50,130,66,g.fr,467,g.fr+64,483);
        t.rect(130,50,194,66,g.nx,467,g.nx+64,483);
        t.rect(2,30,66,46,g.bk,467,g.bk+64,483);
        t.rect(198,2,262,66,g.fr,485,g.fr+64,549);
        endOpen(t,g,2,70,416.5f,415.5f,31,31,30);
        endOpen(t,g,162,14,467,467,33,33,34);
        endClosed(t,g,38,70,467);
        endClosed(t,g,70,222,418.5f);
    }
    private static void blend(BufferedImage out,Region r,Layer layer){
        layer.pad();
        for(int y=0;y<r.h;y++)for(int x=0;x<r.w;x++)if(layer.covered[y*r.w+x])out.setRGB(r.x+x,r.y+y,over(layer.argb[y*r.w+x],out.getRGB(r.x+x,r.y+y)));
    }
    private static void fill(BufferedImage out,Region r,int color){
        for(int y=0;y<r.h;y++)for(int x=0;x<r.w;x++)out.setRGB(r.x+x,r.y+y,0xff000000|color);
    }
    private static void limbLayer(BufferedImage out,Region r,Group g,int color,BufferedImage clothing){
        fill(out,r,color);if(clothing==null)return;
        var layer=new Layer(r.w,r.h,clothing);limb(layer,g);blend(out,r,layer);
    }
    public static BufferedImage sheet(int[] colors,BufferedImage pants,BufferedImage shirt,BufferedImage graphic){
        var out=new BufferedImage(SHEET_W,SHEET_H,BufferedImage.TYPE_INT_ARGB);
        fill(out,TORSO,colors[1]);
        for(var clothing:new BufferedImage[]{pants,shirt})if(clothing!=null){var layer=new Layer(TORSO_W,TORSO_H,clothing);torso(layer);blend(out,TORSO,layer);}
        if(graphic!=null){var layer=new Layer(TORSO_W,TORSO_H,graphic);layer.rect(2,70,130,198,0,0,TEMPLATE_W,TEMPLATE_H);blend(out,TORSO,layer);}
        limbLayer(out,RIGHT_ARM,RIGHT,colors[2],shirt);
        limbLayer(out,LEFT_ARM,LEFT,colors[3],shirt);
        limbLayer(out,RIGHT_LEG,RIGHT,colors[4],pants);
        limbLayer(out,LEFT_LEG,LEFT,colors[5],pants);
        return out;
    }
    public static RbxMesh onto(RbxMesh mesh,String limb){
        var r=REGIONS.get(limb);float[][] out=new float[mesh.vertices().length][];
        for(int i=0;i<out.length;i++){
            float[] v=mesh.vertices()[i].clone();
            v[6]=(r.x+Math.clamp(v[6],0f,1f)*r.w)/SHEET_W;v[7]=(r.y+Math.clamp(v[7],0f,1f)*r.h)/SHEET_H;
            out[i]=v;
        }
        return new RbxMesh(out,mesh.faces(),mesh.skin(),mesh.facs());
    }
    static BufferedImage under(BufferedImage overlay,BufferedImage sheet,String limb){
        var r=REGIONS.get(limb);int w=overlay.getWidth(),h=overlay.getHeight();var out=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)out.setRGB(x,y,over(overlay.getRGB(x,y),sheet.getRGB(r.x+Math.min(r.w-1,(int)((x+.5f)/w*r.w)),r.y+Math.min(r.h-1,(int)((y+.5f)/h*r.h)))));
        return out;
    }
    private static int over(int top,int bottom){
        int a=top>>>24;if(a==255)return top;if(a==0)return bottom;
        int r=((top>>16&255)*a+(bottom>>16&255)*(255-a))/255,g=((top>>8&255)*a+(bottom>>8&255)*(255-a))/255,b=((top&255)*a+(bottom&255)*(255-a))/255;
        return 0xff000000|r<<16|g<<8|b;
    }
}
