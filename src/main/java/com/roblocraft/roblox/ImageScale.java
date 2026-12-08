package com.roblocraft.roblox;

import java.awt.image.BufferedImage;

public final class ImageScale {
    private ImageScale() {}

    public static BufferedImage halve(BufferedImage image) {
        int w=image.getWidth(),h=image.getHeight(),outW=Math.max(w/2,1),outH=Math.max(h/2,1);
        var out=new BufferedImage(outW,outH,BufferedImage.TYPE_INT_ARGB);
        int[] row=new int[w*2];
        for(int y=0;y<outH;y++) {
            int top=y*h/outH,rows=Math.max((y+1)*h/outH-top,1);
            image.getRGB(0,top,w,rows,row.length>=w*rows?row:(row=new int[w*rows]),0,w);
            for(int x=0;x<outW;x++) {
                int left=x*w/outW,columns=Math.max((x+1)*w/outW-left,1);
                long a=0,r=0,g=0,b=0;
                for(int j=0;j<rows;j++)for(int i=0;i<columns;i++) {
                    int argb=row[j*w+left+i],alpha=argb>>>24;
                    a+=alpha;r+=alpha*(argb>>16&255);g+=alpha*(argb>>8&255);b+=alpha*(argb&255);
                }
                if(a==0)continue;
                int count=rows*columns;
                out.setRGB(x,y,(int)(a/count)<<24|(int)(r/a)<<16|(int)(g/a)<<8|(int)(b/a));
            }
        }
        return out;
    }
}
