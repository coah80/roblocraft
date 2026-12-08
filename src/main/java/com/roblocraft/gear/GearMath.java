package com.roblocraft.gear;

import org.joml.Vector3d;
import java.util.*;

public final class GearMath {
    public static final double STUD=.36, GRAVITY=196.2;
    public static double damage(double roblox,double maxHealth,boolean player) {return roblox*(player?maxHealth/100:.2);}
    public static double impulse(double pressure,double radiusStuds) {return pressure*radiusStuds*radiusStuds/4560;}
    public static boolean lunge(long now,long last) {return last>=0&&now-last<4;}
    public static double launchAngle(double dx,double dy) {
        return launchAngle(dx,dy,GRAVITY);
    }
    public static double launchAngle(double dx,double dy,double gravity) {
        double v=85,g=Math.abs(gravity),root=v*v*v*v-g*(g*dx*dx+2*dy*v*v);
        if(g<1e-8)return Math.atan2(dy,dx);
        return root<=0?Math.PI/4:Math.atan2(v*v-Math.sqrt(root),g*dx);
    }
    public static List<Vector3d> wall() {
        List<Vector3d> p=new ArrayList<>();
        for(int row=0;row<4;row++)for(int col=0;col<3;col++)p.add(new Vector3d(-4+col*4,.6+row*1.2,1));
        return List.copyOf(p);
    }
    public static double fuse() {
        double interval=.4,total=0;while(interval>.1){total+=interval;interval*=.9;}return total;
    }
    public static boolean cube(double minX,double minY,double minZ,double maxX,double maxY,double maxZ,double x,double y,double z,double r) {
        return maxX>=x-r&&minX<=x+r&&maxY>=y-r&&minY<=y+r&&maxZ>=z-r&&minZ<=z+r;
    }
}
