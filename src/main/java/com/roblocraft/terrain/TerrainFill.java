package com.roblocraft.terrain;

public final class TerrainFill {
    public enum Kind{BLOCK,BALL,CYLINDER,WEDGE}
    public static final int AIR=0,WATER=1;
    private TerrainFill(){}

    public static void shape(TerrainGrid grid,Kind kind,double px,double py,double pz,double[] r,double hx,double hy,double hz,int material){
        double ex=Math.abs(r[0])*hx+Math.abs(r[1])*hy+Math.abs(r[2])*hz+2,ey=Math.abs(r[3])*hx+Math.abs(r[4])*hy+Math.abs(r[5])*hz+2,ez=Math.abs(r[6])*hx+Math.abs(r[7])*hy+Math.abs(r[8])*hz+2;
        int x0=(int)Math.floor((px-ex)/4-.5),y0=(int)Math.floor((py-ey)/4-.5),z0=(int)Math.floor((pz-ez)/4-.5),x1=(int)Math.ceil((px+ex)/4-.5),y1=(int)Math.ceil((py+ey)/4-.5),z1=(int)Math.ceil((pz+ez)/4-.5);
        for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++)for(int x=x0;x<=x1;x++){
            double dx=(x+.5)*4-px,dy=(y+.5)*4-py,dz=(z+.5)*4-pz;
            int value=value(kind,r[0]*dx+r[3]*dy+r[6]*dz,r[1]*dx+r[4]*dy+r[7]*dz,r[2]*dx+r[5]*dy+r[8]*dz,hx,hy,hz);
            if(value>0)put(grid,x,y,z,value,material);
        }
    }

    public static void region(TerrainGrid grid,int x0,int y0,int z0,int x1,int y1,int z1,int material){
        for(int y=y0;y<y1;y++)for(int z=z0;z<z1;z++)for(int x=x0;x<x1;x++)put(grid,x,y,z,255,material);
    }

    private static int value(Kind kind,double x,double y,double z,double hx,double hy,double hz){
        return switch(kind){
            case BLOCK->rounded(.5+Math.min(hx-Math.abs(x),Math.min(hy-Math.abs(y),hz-Math.abs(z)))/4);
            case BALL->rounded(.5+(hx-Math.sqrt(x*x+y*y+z*z))/4);
            case CYLINDER->Math.abs(y)>hy?0:(int)(clamp((hx-Math.sqrt(x*x+z*z))/4)*255);
            case WEDGE->hz<=0||Math.abs(x)-2>=hx||Math.abs(y)-2>=hy||Math.abs(z)-2>=hz?0:rounded(((z-2)*hy/hz-(y-2))/4);
        };
    }

    private static double clamp(double v){return v<0?0:Math.min(v,1);}
    private static int rounded(double v){return (int)Math.round(clamp(v)*255);}

    private static void put(TerrainGrid grid,int x,int y,int z,int value,int material){
        int oldMaterial=grid.material(x,y,z),oldSolid=grid.occupancy(x,y,z),oldWater=grid.water(x,y,z);
        if(material==AIR){
            int keep=255-value,solid=Math.min(oldSolid,keep),water=Math.min(oldWater,keep);
            grid.set(x,y,z,solid==0?AIR:oldMaterial,solid,water);
        }else if(material==WATER){
            if(oldMaterial>=2&&oldSolid==255)return;
            grid.set(x,y,z,oldMaterial,oldSolid,Math.max(oldWater,value));
        }else if(value>=Math.max(oldMaterial>=2?oldSolid:0,oldWater))grid.set(x,y,z,material,value,0);
    }
}
