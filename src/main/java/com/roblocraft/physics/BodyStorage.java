package com.roblocraft.physics;

import java.util.Arrays;
import org.joml.Vector3d;

final class BodyStorage {
    Runnable onActivity=()->{};
    double[] history=new double[16*105],historyTime=new double[16],deviation=new double[16];
    int[] historyCount=new int[16],historyIndex=new int[16],awakeSteps=new int[16];
    boolean[] quiet=new boolean[16];
    double toleranceScale=1, gravity=PhysicsWorld.GRAVITY;
    double[] posX=new double[16], posY=new double[16], posZ=new double[16], qX=new double[16], qY=new double[16], qZ=new double[16], qW=new double[16], velX=new double[16], velY=new double[16], velZ=new double[16], angX=new double[16], angY=new double[16], angZ=new double[16], invMass=new double[16], invIx=new double[16], invIy=new double[16], invIz=new double[16], i00=new double[16], i01=new double[16], i02=new double[16], i10=new double[16], i11=new double[16], i12=new double[16], i20=new double[16], i21=new double[16], i22=new double[16];
    void ensure(int count){if(posX.length>=count)return;int capacity=Math.max(count,posX.length*2);
        history=Arrays.copyOf(history,capacity*105);historyTime=Arrays.copyOf(historyTime,capacity);historyCount=Arrays.copyOf(historyCount,capacity);historyIndex=Arrays.copyOf(historyIndex,capacity);awakeSteps=Arrays.copyOf(awakeSteps,capacity);deviation=Arrays.copyOf(deviation,capacity);quiet=Arrays.copyOf(quiet,capacity);
        posX=Arrays.copyOf(posX,capacity);
        posY=Arrays.copyOf(posY,capacity);
        posZ=Arrays.copyOf(posZ,capacity);
        qX=Arrays.copyOf(qX,capacity);
        qY=Arrays.copyOf(qY,capacity);
        qZ=Arrays.copyOf(qZ,capacity);
        qW=Arrays.copyOf(qW,capacity);
        velX=Arrays.copyOf(velX,capacity);
        velY=Arrays.copyOf(velY,capacity);
        velZ=Arrays.copyOf(velZ,capacity);
        angX=Arrays.copyOf(angX,capacity);
        angY=Arrays.copyOf(angY,capacity);
        angZ=Arrays.copyOf(angZ,capacity);
        invMass=Arrays.copyOf(invMass,capacity);
        invIx=Arrays.copyOf(invIx,capacity);
        invIy=Arrays.copyOf(invIy,capacity);
        invIz=Arrays.copyOf(invIz,capacity);
        i00=Arrays.copyOf(i00,capacity);
        i01=Arrays.copyOf(i01,capacity);
        i02=Arrays.copyOf(i02,capacity);
        i10=Arrays.copyOf(i10,capacity);
        i11=Arrays.copyOf(i11,capacity);
        i12=Arrays.copyOf(i12,capacity);
        i20=Arrays.copyOf(i20,capacity);
        i21=Arrays.copyOf(i21,capacity);
        i22=Arrays.copyOf(i22,capacity);
    }
    void read(RigidBox b){int i=b.solverIndex;readPose(b);readVelocity(b);invMass[i]=b.inverseMass;invIx[i]=b.inverseInertia.x;invIy[i]=b.inverseInertia.y;invIz[i]=b.inverseInertia.z;}
    void readPose(RigidBox b){int i=b.solverIndex;posX[i]=b.position.x;posY[i]=b.position.y;posZ[i]=b.position.z;qX[i]=b.orientation.x;qY[i]=b.orientation.y;qZ[i]=b.orientation.z;qW[i]=b.orientation.w;
        var m=b.inverseInertiaWorld;i00[i]=m.m00;i01[i]=m.m01;i02[i]=m.m02;i10[i]=m.m10;i11[i]=m.m11;i12[i]=m.m12;i20[i]=m.m20;i21[i]=m.m21;i22[i]=m.m22;
    }
    void readVelocity(RigidBox b){int i=b.solverIndex;velX[i]=b.linearVelocity.x;velY[i]=b.linearVelocity.y;velZ[i]=b.linearVelocity.z;angX[i]=b.angularVelocity.x;angY[i]=b.angularVelocity.y;angZ[i]=b.angularVelocity.z;}
    void writeVelocity(RigidBox b){int i=b.solverIndex;b.linearVelocity.set(velX[i],velY[i],velZ[i]);b.angularVelocity.set(angX[i],angY[i],angZ[i]);}
    void addVelocity(RigidBox b,double linear,double angular,Vector3d axis,Vector3d torque){
        int i=b.solverIndex;velX[i]=org.joml.Math.fma(linear,axis.x,velX[i]);velY[i]=org.joml.Math.fma(linear,axis.y,velY[i]);velZ[i]=org.joml.Math.fma(linear,axis.z,velZ[i]);
        angX[i]=org.joml.Math.fma(angular,torque.x,angX[i]);angY[i]=org.joml.Math.fma(angular,torque.y,angY[i]);angZ[i]=org.joml.Math.fma(angular,torque.z,angZ[i]);
    }
    void forces(RigidBox b,double h){int i=b.solverIndex;b.velocityRevision++;velY[i]-=gravity*h;double damping=Math.exp(-.911328*h);angX[i]*=damping;angY[i]*=damping;angZ[i]*=damping;writeVelocity(b);}
    void integrate(RigidBox b,double h){int i=b.solverIndex;writeVelocity(b);
        posX[i]=org.joml.Math.fma(h,velX[i],posX[i]);posY[i]=org.joml.Math.fma(h,velY[i],posY[i]);posZ[i]=org.joml.Math.fma(h,velZ[i],posZ[i]);
        b.position.set(posX[i],posY[i],posZ[i]);b.rotate(b.angularVelocity,h);
    }
    void wake(RigidBox b){refill(b);}
    void refill(RigidBox b){
        onActivity.run();
        int i=b.solverIndex;if(i<0||i>=awakeSteps.length)return;double s=KernelConstants.STUD,x=b.position.x/s,y=b.position.y/s,z=b.position.z/s,r=b.radius/s;
        for(int sample=0;sample<15;sample++){int at=i*105+sample*7;history[at]=x;history[at+1]=y;history[at+2]=z;history[at+3]=b.orientation.x*r;history[at+4]=b.orientation.y*r;history[at+5]=b.orientation.z*r;history[at+6]=b.orientation.w*r;}
        historyCount[i]=15;historyIndex[i]=0;historyTime[i]=0;awakeSteps[i]=15;deviation[i]=0;quiet[i]=false;
    }
    void sample(RigidBox b){
        int i=b.solverIndex;awakeSteps[i]=Math.max(0,awakeSteps[i]-1);
        double s=KernelConstants.STUD,x=b.position.x/s,y=b.position.y/s,z=b.position.z/s,r=b.radius/s;
        int at=i*105+historyIndex[i]*7;history[at]=x;history[at+1]=y;history[at+2]=z;history[at+3]=b.orientation.x*r;history[at+4]=b.orientation.y*r;history[at+5]=b.orientation.z*r;history[at+6]=b.orientation.w*r;
        historyIndex[i]=(historyIndex[i]+1)%15;
        double ax=0,ay=0,az=0,qx=0,qy=0,qz=0,qw=0;for(int sample=0;sample<15;sample++){int p=i*105+sample*7;ax+=history[p];ay+=history[p+1];az+=history[p+2];qx+=history[p+3];qy+=history[p+4];qz+=history[p+5];qw+=history[p+6];}
        ax/=15;ay/=15;az/=15;qx/=15;qy/=15;qz/=15;qw/=15;double max=0;
        for(int sample=0;sample<15;sample++){int p=i*105+sample*7;double dx=history[p]-ax,dy=history[p+1]-ay,dz=history[p+2]-az,dq=history[p+3]-qx,dr=history[p+4]-qy,ds=history[p+5]-qz,dt=history[p+6]-qw;max=Math.max(max,dx*dx+dy*dy+dz*dz+dq*dq+dr*dr+ds*ds+dt*dt);}
        deviation[i]=max;quiet[i]=awakeSteps[i]==0&&max<KernelConstants.SLEEP_TOLERANCE_SQ*toleranceScale;
    }
    boolean rested(RigidBox b){return quiet[b.solverIndex];}
    boolean restlessNeighbor(RigidBox b){return deviation[b.solverIndex]>KernelConstants.PREVENT_SLEEP_SQ*toleranceScale;}
    void restoreHistory(RigidBox b){int i=b.solverIndex;historyCount[i]=b.historyCount;historyTime[i]=b.historyTime;historyIndex[i]=b.historyIndex;quiet[i]=b.quietHistory;if(b.detachedHistory!=null){System.arraycopy(b.detachedHistory,0,history,i*105,105);b.detachedHistory=null;}}
    void detach(RigidBox b){int i=b.solverIndex;if(b.discardHistory){b.historyCount=b.historyIndex=0;b.historyTime=0;b.quietHistory=false;b.detachedHistory=null;return;}b.historyCount=historyCount[i];b.historyTime=historyTime[i];b.historyIndex=historyIndex[i];b.quietHistory=quiet[i];if(historyCount[i]>0)b.detachedHistory=Arrays.copyOfRange(history,i*105,(i+1)*105);}
    void removeHistory(int index,int count){int length=count-index-1;if(length>0){System.arraycopy(history,(index+1)*105,history,index*105,length*105);System.arraycopy(historyCount,index+1,historyCount,index,length);System.arraycopy(historyIndex,index+1,historyIndex,index,length);System.arraycopy(historyTime,index+1,historyTime,index,length);System.arraycopy(awakeSteps,index+1,awakeSteps,index,length);System.arraycopy(deviation,index+1,deviation,index,length);System.arraycopy(quiet,index+1,quiet,index,length);}historyCount[count-1]=historyIndex[count-1]=0;historyTime[count-1]=0;awakeSteps[count-1]=0;deviation[count-1]=0;quiet[count-1]=false;}
    void moveHistory(int from,int to){
        System.arraycopy(history,from*105,history,to*105,105);
        historyCount[to]=historyCount[from];historyIndex[to]=historyIndex[from];historyTime[to]=historyTime[from];awakeSteps[to]=awakeSteps[from];deviation[to]=deviation[from];quiet[to]=quiet[from];
    }
    void clearHistory(int from,int to){
        for(int i=from;i<to;i++){historyCount[i]=historyIndex[i]=0;historyTime[i]=0;awakeSteps[i]=0;deviation[i]=0;quiet[i]=false;}
    }
    boolean sleepHistory(RigidBox b,double dt){
        int i=b.solverIndex;historyTime[i]+=dt;if(historyTime[i]<1.0/30)return quiet[i];historyTime[i]-=1.0/30;
        int base=i*105,at=base+historyIndex[i]*7;history[at]=b.position.x;history[at+1]=b.position.y;history[at+2]=b.position.z;history[at+3]=b.orientation.x;history[at+4]=b.orientation.y;history[at+5]=b.orientation.z;history[at+6]=b.orientation.w;
        historyIndex[i]=(historyIndex[i]+1)%15;historyCount[i]=Math.min(15,historyCount[i]+1);if(historyCount[i]<15)return false;
        double x=0,y=0,z=0;for(int sample=0;sample<15;sample++){int p=base+sample*7;x+=history[p];y+=history[p+1];z+=history[p+2];}x/=15;y/=15;z/=15;quiet[i]=true;
        for(int sample=0;sample<15;sample++){int p=base+sample*7;double dx=history[p]-x,dy=history[p+1]-y,dz=history[p+2]-z;double dot=Math.abs(history[p+3]*b.orientation.x+history[p+4]*b.orientation.y+history[p+5]*b.orientation.z+history[p+6]*b.orientation.w);double rotation=2*b.radius*Math.sqrt(Math.max(0,1-dot*dot));if(dx*dx+dy*dy+dz*dz+rotation*rotation>=.036*.036){quiet[i]=false;break;}}
        return quiet[i];
    }

}
