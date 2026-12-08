package com.roblocraft.ui;

public final class UiMath {
    public static final int[] CHAT_COLORS={0xFD2943,0x01A2FF,0x02B857,0x6B327C,0xDA8541,0xF5CD30,0xE8BAC8,0xD7C59A};
    public static int healthColor(double pct) {
        double[] samples={.1,.5,.8};int[][] colors={{255,28,0},{250,235,0},{27,252,107}};
        pct=Double.isFinite(pct)?Math.clamp(pct,0,1):0;
        if(pct<.1)return 0xFF1C00;if(pct>.8)return 0x1BFC6B;
        double r=0,g=0,b=0,total=0;
        for(int i=0;i<3;i++) {if(Math.abs(pct-samples[i])<1e-7)return colors[i][0]<<16|colors[i][1]<<8|colors[i][2];double w=1/Math.pow(pct-samples[i],2);total+=w;r+=w*colors[i][0];g+=w*colors[i][1];b+=w*colors[i][2];}
        return (int)Math.round(r/total)<<16|(int)Math.round(g/total)<<8|(int)Math.round(b/total);
    }
    public static int nameColor(String name) {
        int v=0,len=name.length();for(int i=1;i<=len;i++){int c=name.charAt(i-1),r=len-i+1;if(len%2==1)r--;if(r%4>=2)c=-c;v+=c;}
        return CHAT_COLORS[Math.floorMod(v,8)];
    }
    public static double damageScale(double seconds) {double t=Math.clamp(seconds/10,0,1);return 1+19*(1-(1-t)*(1-t));}
    public static double damageAlpha(double seconds,double edgeRadius) {if(seconds<0||seconds>=10)return 0;return Math.clamp((edgeRadius/damageScale(seconds)-.25)/.75,0,1)*.75;}
    public static double bubbleLifetime(int length,boolean self) {return (self?8:12)+(self?7:8)*Math.min(length/75.0,1);}
}
