package com.roblocraft.physics;

final class KernelConstants {
    static final double STUD=.36;
    static final int WORLD_HZ=240, KERNEL_STEPS=19, MAX_ITERATIONS=60, ACCURACY_SCALAR=400;
    static final double WORLD_DT=1.0/WORLD_HZ, KERNEL_DT=1.0/(WORLD_HZ*KERNEL_STEPS), GRAVITY_STUD=-196.2;
    static final double ACCURACY=.1, SYM_TORQUE=.05, SYM_FORCE=.001, OVERLAP=.01;
    static final double MAX_SPIN_SQ=1e8;
    static final double REST=1, BIAS_WEIGHT=.1, FRICTION_GAIN=1.2, ANGULAR_DAMP=.9998, ANGULAR_DAMP_WORLD=.99621, DENORM=1e-20;
    static final double SLEEP_TOLERANCE_SQ=.01, PREVENT_SLEEP_SQ=.02;
    static final int SLEEP_SAMPLES=15, SAMPLE_SKIP=8, SLEEP_PERIOD=4, WAKE_DEPTH=8;
    static final double WAKE_SPEED=1;
    static final int CELL=8, HASH_LEVELS=10, ANCHORED_LEVEL=2, BUCKETS=65536, MAX_CELLS=100;
    static final double PART_FRICTION=.3, PART_ELASTICITY=.5;
    private static final double[] GLUE={0,1.098,2.134,2.427,3.191,4.571,4.681};
    private static final double LEGO_GRID_MASS=0.4*0.001*0.33333333;

    private KernelConstants(){}

    static double stud(double blocks){return blocks/STUD;}
    static double block(double studs){return studs*STUD;}

    static double friction(double a,double b){
        a=Math.clamp(a,0,2);b=Math.clamp(b,0,2);
        if((a<=1&&b<=1)||(a>=1&&b>=1))return Math.min(a,b);
        return a+b-1;
    }

    static double elasticMultiplier(double elasticity){
        if(elasticity<.05)return .28;
        if(elasticity<.26)return .42;
        if(elasticity<.51)return .57;
        if(elasticity<.76)return .8;
        return 1;
    }

    static double jointK(double x,double y,double z,boolean ball){
        double a=x,b=y,c=z;
        if(a>b){double t=a;a=b;b=t;}
        if(b>c){double t=b;b=c;c=t;}
        if(a>b){double t=a;a=b;b=t;}
        double ca=Math.max(a,1),cb=Math.max(b,1),cc=Math.max(c,1);
        int ix=(int)ca,iy=(int)cb,iz=(int)cc;
        double multiplier=ball?ballMultiplier(ix):blockMultiplier(ix,iy,iz);
        if(a<1)multiplier*=a;
        return multiplier*960000;
    }

    private static double ballMultiplier(int x){
        return switch(x){case 1->.23;case 2->1.49;case 3->4.43;case 4->11.50;default->x*(double)x*x*.175;};
    }

    private static double blockMultiplier(int x,int y,int z){
        if(x==1){
            if(y==1)return switch(z){case 1->.91;case 2->1.61;case 3->2;case 4->2.13;default->z*.4;};
            if(y==2)return switch(z){case 2->3.5;case 3->4.16;case 4->4.79;default->z<15?z*.9:z*.75;};
            if(y==3)return z<7?z*1.66:z*1.18;
            if(y==4)return z<7?z*2.26:z*1.53;
            return z*(y*.3+.66);
        }
        if(x==2){
            if(y==2)return switch(z){case 2->7.34;case 3->9.90;case 4->11.22;default->z<15?z*1.9:z*1.5;};
            if(y==3)return switch(z){case 3->15;case 4->19;default->z<15?z*2:z*1.5;};
            return z*(y*.66);
        }
        return x*(double)y*z*.25;
    }

    static double glueForce(double gridA,double gridB){
        int a=Math.max(1,(int)Math.round(gridA)),b=Math.max(1,(int)Math.round(gridB));
        int overlap=Math.max(a,b),width=Math.min(a,b);
        double edge=overlap<GLUE.length?GLUE[overlap]:GLUE[GLUE.length-1]*(overlap/(double)GLUE.length);
        return edge*.5*width/LEGO_GRID_MASS*20;
    }

    static int hash(int x,int y,int z){
        return (x*73856093^y*19349663^z*83492791)&(BUCKETS-1);
    }

    static int level(double ex,double ey,double ez,boolean anchored){return level(CELL,ex,ey,ez,anchored);}

    static int level(double cell,double ex,double ey,double ez,boolean anchored){
        double extra=cell*2;
        double volume=(ex+extra)*(ey+extra)*(ez+extra);
        int max=anchored?ANCHORED_LEVEL:3;
        double limit=cell*cell*cell*MAX_CELLS;
        int answer=0;
        while(answer<max&&volume>=limit){answer++;limit*=8;}
        while(answer<HASH_LEVELS-1){
            double width=cell*(1<<answer);
            if((Math.ceil(ex/width)+1)*(Math.ceil(ey/width)+1)*(Math.ceil(ez/width)+1)<=MAX_CELLS)break;
            answer++;
        }
        return answer;
    }
}
