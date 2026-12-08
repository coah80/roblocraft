package com.roblocraft.roblox;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.*;
import java.nio.charset.StandardCharsets;

public final class DdsImage {
    private DdsImage() {}
    public static BufferedImage parse(byte[] data) throws IOException {
        if(data.length<128||data[0]!='D'||data[1]!='D'||data[2]!='S'||data[3]!=' ')throw new IOException("Invalid DDS header");
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);int height=b.getInt(12),width=b.getInt(16);
        if(width<=0||height<=0||width>4096||height>4096||(long)width*height>16777216)throw new IOException("DDS dimensions exceed limit");
        String format=new String(data,84,4,StandardCharsets.US_ASCII);int block=format.equals("DXT1")?8:format.equals("DXT3")||format.equals("DXT5")?16:0;
        if(block==0&&b.getInt(88)==32&&b.getInt(92)==0xff0000&&b.getInt(96)==0xff00&&b.getInt(100)==0xff){
            if((long)width*height*4>data.length-128)throw new IOException("Truncated DDS pixels");
            BufferedImage raw=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);b.position(128);
            for(int y=0;y<height;y++)for(int x=0;x<width;x++)raw.setRGB(x,y,b.getInt());
            return raw;
        }
        if(block==0)throw new IOException("Unsupported DDS format");
        long size=(long)((width+3)/4)*((height+3)/4)*block;if(size>data.length-128)throw new IOException("Truncated DDS pixels");
        BufferedImage image=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);b.position(128);
        for(int y=0;y<height;y+=4)for(int x=0;x<width;x+=4) {
            int[] alpha=new int[16];java.util.Arrays.fill(alpha,255);
            if(format.equals("DXT3")){long bits=b.getLong();for(int i=0;i<16;i++)alpha[i]=(int)(bits>>>(i*4)&15)*17;}
            if(format.equals("DXT5")) {
                int a0=Byte.toUnsignedInt(b.get()),a1=Byte.toUnsignedInt(b.get());long bits=0;for(int i=0;i<6;i++)bits|=(long)Byte.toUnsignedInt(b.get())<<(8*i);
                int[] palette=new int[8];palette[0]=a0;palette[1]=a1;
                if(a0>a1)for(int i=2;i<8;i++)palette[i]=((8-i)*a0+(i-1)*a1)/7;
                else{for(int i=2;i<6;i++)palette[i]=((6-i)*a0+(i-1)*a1)/5;palette[6]=0;palette[7]=255;}
                for(int i=0;i<16;i++)alpha[i]=palette[(int)(bits>>>(i*3)&7)];
            }
            int c0=Short.toUnsignedInt(b.getShort()),c1=Short.toUnsignedInt(b.getShort()),indices=b.getInt();int[][] colors={rgb(c0),rgb(c1),new int[3],new int[3]};
            boolean transparent=block==8&&c0<=c1;
            for(int i=0;i<3;i++){colors[2][i]=transparent?(colors[0][i]+colors[1][i])/2:(2*colors[0][i]+colors[1][i])/3;colors[3][i]=transparent?0:(colors[0][i]+2*colors[1][i])/3;}
            for(int i=0;i<16;i++) {
                int index=indices>>>(i*2)&3,px=x+i%4,py=y+i/4,a=transparent&&index==3?0:alpha[i];
                if(px<width&&py<height)image.setRGB(px,py,a<<24|colors[index][0]<<16|colors[index][1]<<8|colors[index][2]);
            }
        }
        return image;
    }
    private static int[] rgb(int color) { int r=color>>>11&31,g=color>>>5&63,b=color&31;return new int[]{r*255/31,g*255/63,b*255/31}; }
}
