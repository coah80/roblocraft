package com.roblocraft.physics;

import java.util.Arrays;

final class ContactStorage {
    private int count;
    double[] depth=new double[64], mu=new double[64], poseX=new double[64], poseY=new double[64], poseZ=new double[64], lambda=new double[64], f1=new double[64], f2=new double[64], nMass=new double[64], tMass1=new double[64], tMass2=new double[64], bounce=new double[64], relativeX=new double[64], relativeY=new double[64], relativeZ=new double[64];
    int acquire(){int index=count++;if(index==depth.length){int capacity=depth.length*2;
        depth=Arrays.copyOf(depth,capacity);
        mu=Arrays.copyOf(mu,capacity);
        poseX=Arrays.copyOf(poseX,capacity);
        poseY=Arrays.copyOf(poseY,capacity);
        poseZ=Arrays.copyOf(poseZ,capacity);
        lambda=Arrays.copyOf(lambda,capacity);
        f1=Arrays.copyOf(f1,capacity);
        f2=Arrays.copyOf(f2,capacity);
        nMass=Arrays.copyOf(nMass,capacity);
        tMass1=Arrays.copyOf(tMass1,capacity);
        tMass2=Arrays.copyOf(tMass2,capacity);
        bounce=Arrays.copyOf(bounce,capacity);
        relativeX=Arrays.copyOf(relativeX,capacity);
        relativeY=Arrays.copyOf(relativeY,capacity);
        relativeZ=Arrays.copyOf(relativeZ,capacity);
    }return index;}
}
