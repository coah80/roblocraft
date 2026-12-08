package com.roblocraft.physics;

final class LegacyKernel {
    double gravity=KernelConstants.GRAVITY_STUD;
    int bodies, contacts, iterations;
    long nsPre, nsImpulse, nsPosition, nsJoints, callsTotal, callsSeparating, callsSkipped;
    /** Position, linear velocity and angular velocity of each body in one run (stride S): the contact loop reads two bodies per contact, so they share cache lines. */
    private static final int S=12;
    private double[] bh=a(32*S);
    private double[] lx=a(32),ly=a(32),lz=a(32),qx=a(32),qy=a(32),qz=a(32),qw=a(32);
    private double[] inv=a(32),gy=a(32),fx=a(32),fy=a(32),fz=a(32),tx=a(32),ty=a(32),tz=a(32);
    private double[] ix=a(32),iy=a(32),iz=a(32),jx=a(32),jy=a(32),jz=a(32),ilx=a(32),ily=a(32),ilz=a(32);
    private double[] i00=a(32),i01=a(32),i02=a(32),i10=a(32),i11=a(32),i12=a(32),i20=a(32),i21=a(32),i22=a(32);
    private double[] b00=a(32),b01=a(32),b02=a(32),b10=a(32),b11=a(32),b12=a(32),b20=a(32),b21=a(32),b22=a(32);
    private double[] pfx=a(32),pfy=a(32),pfz=a(32),ptx=a(32),pty=a(32),ptz=a(32),spent=a(32),frictionBudget=a(32);
    private byte[] mode=new byte[32];
    private boolean[] sym=new boolean[32],vert=new boolean[32];
    private int[] touches=new int[32], frictionContacts=new int[32], links=new int[32];
    private static final int JOINT_CONTACT_CAP=Integer.getInteger("roblocraft.physics.jointContacts",2048);
    private int[] jointContacts=new int[64];
    private boolean substepping;
    /** Per-body velocity version, bumped whenever an impulse or a symmetric-state clear changes what a contact reads; a contact that returned early as separating is skipped until one of its bodies changes. */
    private int[] version=new int[32];
    /** Hot contact fields in one run per contact: ch = normal xyz, penetration length, point xyz (stride 8); ci = body a, body b, version stamps of a and b (stride 4). */
    private double[] ch=new double[64*8];
    private int[] ci=new int[64*4];
    private int[] age=new int[64];
    private double[] mu=a(64),ratio=a(64),rebound=a(64),sum=a(64);
    private double[] matrix=a(64*18);
    private boolean[] computed=new boolean[64];
    private final double[] g=new double[18];
    private final double[] column=new double[3];

    private static final int CAP=Integer.getInteger("roblocraft.physics.contactCap",400);
    int solveWorkers=1;
    private static final int PARTS=4;
    private static final int PARTITION_MIN=Integer.getInteger("roblocraft.physics.partitionContacts",6000);
    private SolverTeam team;
    private int teamSize;
    private int[] bodyPart=new int[32],order=new int[64];
    private final int[] partStart=new int[PARTS+2],partFill=new int[PARTS+1],histogram=new int[256],cut=new int[PARTS];
    private final double[] partResidual=new double[PARTS];
    private final double[][] partScratch=new double[PARTS][18];
    private final SolverTeam.Task partitionTask=(p,w)->{
        double r=0;
        double[] scratch=partScratch[p];
        for(int k=partStart[p];k<partStart[p+1];k++)r+=impulse(order[k],scratch);
        partResidual[p]=r;
    };

    private void partition(){
        if(bodyPart.length<bodies)bodyPart=new int[Math.max(bodies,bodyPart.length*2)];
        if(order.length<contacts)order=new int[Math.max(contacts,order.length*2)];
        double minX=Double.POSITIVE_INFINITY,maxX=Double.NEGATIVE_INFINITY,minZ=Double.POSITIVE_INFINITY,maxZ=Double.NEGATIVE_INFINITY;
        for(int i=0;i<bodies;i++){
            double x=bh[i*S],z=bh[i*S+2];
            if(x<minX)minX=x;
            if(x>maxX)maxX=x;
            if(z<minZ)minZ=z;
            if(z>maxZ)maxZ=z;
        }
        int offset=maxX-minX>=maxZ-minZ?0:2;
        double lo=offset==0?minX:minZ,span=Math.max(1e-9,offset==0?maxX-minX:maxZ-minZ),scale=histogram.length/span;
        java.util.Arrays.fill(histogram,0);
        for(int i=0;i<bodies;i++)histogram[Math.min(histogram.length-1,(int)((bh[i*S+offset]-lo)*scale))]++;
        int running=0,part=0;
        for(int bin=0;bin<histogram.length&&part<PARTS-1;bin++){
            running+=histogram[bin];
            while(part<PARTS-1&&(long)running*PARTS>=(long)bodies*(part+1)){cut[part]=bin;part++;}
        }
        for(;part<PARTS-1;part++)cut[part]=histogram.length-1;
        for(int i=0;i<bodies;i++){
            int bin=Math.min(histogram.length-1,(int)((bh[i*S+offset]-lo)*scale)),p=0;
            while(p<PARTS-1&&bin>cut[p])p++;
            bodyPart[i]=p;
        }
        java.util.Arrays.fill(partStart,0);
        for(int c=0;c<contacts;c++){int group=group(c);if(group>=0)partStart[group+1]++;}
        for(int group=0;group<=PARTS;group++)partStart[group+1]+=partStart[group];
        System.arraycopy(partStart,0,partFill,0,PARTS+1);
        for(int c=0;c<contacts;c++){int group=group(c);if(group>=0)order[partFill[group]++]=c;}
    }

    String partitionStats(){return partStart[1]-partStart[0]+"/"+(partStart[2]-partStart[1])+"/"+(partStart[3]-partStart[2])+"/"+(partStart[4]-partStart[3])+"+b"+(partStart[5]-partStart[4]);}

    private int group(int c){
        int a=ci[c*4],b=ci[c*4+1];
        if(a<0&&b<0)return -1;
        if(a<0)return bodyPart[b];
        if(b<0)return bodyPart[a];
        int pa=bodyPart[a],pb=bodyPart[b];
        return pa==pb?pa:PARTS;
    }

    private double solvePartitioned(){
        int wanted=Math.min(solveWorkers,PARTS);
        ensureTeam(wanted);
        if(team!=null)team.run(PARTS,partitionTask);
        else for(int p=0;p<PARTS;p++)partitionTask.run(p,0);
        double residual=0;
        for(int p=0;p<PARTS;p++)residual+=partResidual[p];
        for(int k=partStart[PARTS];k<partStart[PARTS+1];k++)residual+=impulse(order[k],g);
        return residual;
    }
    private void ensureTeam(int wanted){if(wanted<=1){close();return;}if(team==null||teamSize<wanted){if(team!=null)team.close();team=new SolverTeam(wanted);teamSize=wanted;}}
    void close(){if(team!=null){team.close();team=null;teamSize=0;}}

    int maxIterations=Integer.getInteger("roblocraft.physics.maxIterations",KernelConstants.MAX_ITERATIONS);
    private double worldDt=KernelConstants.WORLD_DT,jointDt=KernelConstants.KERNEL_DT;

    void begin(){bodies=contacts=0;}

    void begin(double dt){bodies=contacts=0;worldDt=dt;jointDt=dt==KernelConstants.WORLD_DT?KernelConstants.KERNEL_DT:dt/KernelConstants.KERNEL_STEPS;}

    int add(RigidBox box){
        int i=bodies++;growBodies();
        links[i]=0;
        double s=KernelConstants.STUD,s2=s*s;
        bh[i*S+0]=box.position.x/s;bh[i*S+1]=box.position.y/s;bh[i*S+2]=box.position.z/s;
        bh[i*S+3]=box.linearVelocity.x/s;bh[i*S+4]=box.linearVelocity.y/s;bh[i*S+5]=box.linearVelocity.z/s;
        bh[i*S+6]=box.angularVelocity.x;bh[i*S+7]=box.angularVelocity.y;bh[i*S+8]=box.angularVelocity.z;
        qx[i]=box.orientation.x;qy[i]=box.orientation.y;qz[i]=box.orientation.z;qw[i]=box.orientation.w;
        inv[i]=box.inverseMass;gy[i]=box.mass*gravity;
        fx[i]=0;fy[i]=gy[i];fz[i]=0;tx[i]=ty[i]=tz[i]=0;ix[i]=iy[i]=iz[i]=jx[i]=jy[i]=jz[i]=ilx[i]=ily[i]=ilz[i]=0;
        if(box.compoundInverseInertia!=null){var m=box.compoundInverseInertia;b00[i]=m.m00*s2;b01[i]=m.m01*s2;b02[i]=m.m02*s2;b10[i]=m.m10*s2;b11[i]=m.m11*s2;b12[i]=m.m12*s2;b20[i]=m.m20*s2;b21[i]=m.m21*s2;b22[i]=m.m22*s2;}
        else {b00[i]=box.inverseInertia.x*s2;b11[i]=box.inverseInertia.y*s2;b22[i]=box.inverseInertia.z*s2;b01[i]=b02[i]=b10[i]=b12[i]=b20[i]=b21[i]=0;}
        floorInertia(i);
        rebuildInertia(i);
        if(invert(g,i00[i],i01[i],i02[i],i10[i],i11[i],i12[i],i20[i],i21[i],i22[i])){lx[i]=g[0]*bh[i*S+6]+g[1]*bh[i*S+7]+g[2]*bh[i*S+8];ly[i]=g[3]*bh[i*S+6]+g[4]*bh[i*S+7]+g[5]*bh[i*S+8];lz[i]=g[6]*bh[i*S+6]+g[7]*bh[i*S+7]+g[8]*bh[i*S+8];}
        else lx[i]=ly[i]=lz[i]=0;
        pfx[i]=pfy[i]=pfz[i]=ptx[i]=pty[i]=ptz[i]=0;mode[i]=0;sym[i]=vert[i]=false;touches[i]=0;frictionContacts[i]=0;version[i]=0;
        return i;
    }

    void joint(int slot){if(slot>=0)mode[slot]=2;}
    void countLink(int slot){if(slot>=0)links[slot]++;}
    int linkCount(int slot){return slot>=0?links[slot]:0;}

    void contact(int a,int b,double x,double y,double z,double nx,double ny,double nz,double length,double friction,double spring,int years){
        int i=contacts++;growContacts();
        int h=i*8,k=i*4;
        ch[h]=nx;ch[h+1]=ny;ch[h+2]=nz;ch[h+3]=length;ch[h+4]=x;ch[h+5]=y;ch[h+6]=z;ci[k]=a;ci[k+1]=b;ci[k+2]=ci[k+3]=Integer.MIN_VALUE;
        mu[i]=friction;ratio[i]=spring;age[i]=years;computed[i]=false;
        if(a>=0){touches[a]++;frictionContacts[a]++;}if(b>=0){touches[b]++;frictionContacts[b]++;}
        double mass=a>=0?inv[a]:0;if(b>=0)mass+=inv[b];if(mass<1e-20)return;
        double weight=a>=0?inv[a]/mass:0,fx=nx*length*weight,fy=ny*length*weight,fz=nz*length*weight;
        if(a>=0&&fx*fx+fy*fy+fz*fz>1e-12)accumulatePenetration(a,fx,fy,fz,x,y,z);
        if(b>=0){weight=inv[b]/mass;fx=-nx*length*weight;fy=-ny*length*weight;fz=-nz*length*weight;if(fx*fx+fy*fy+fz*fz>1e-12)accumulatePenetration(b,fx,fy,fz,x,y,z);}
    }

    int age(int i){return age[i];}

    void simulate(){
        for(int i=0;i<bodies;i++){
            if(mode[i]==2)continue;
            mode[i]=touches[i]>0?(byte)1:0;
            double t2=ptx[i]*ptx[i]+pty[i]*pty[i]+ptz[i]*ptz[i];
            sym[i]=t2<KernelConstants.SYM_TORQUE;
            vert[i]=Math.abs(pfx[i])<KernelConstants.SYM_FORCE&&Math.abs(pfz[i])<KernelConstants.SYM_FORCE;
        }
        for(int i=0;i<bodies;i++)if(mode[i]==0)freeFall(i);
        for(int i=0;i<bodies;i++)if(mode[i]==1)stepVelocity(i);
        if(contacts>0){
            int contactBodies=0;for(int i=0;i<bodies;i++)if(mode[i]==1)contactBodies++;
            double tolerance=KernelConstants.ACCURACY*(Math.min(contactBodies,CAP)/(double)KernelConstants.ACCURACY_SCALAR+1);
            for(int iter=0;iter<KernelConstants.MAX_ITERATIONS;iter++){
                double residual=0;
                for(int c=0;c<contacts;c++)residual+=impulse(c);
                if(contacts>0&&residual/contacts<tolerance)break;
            }
        }
        for(int i=0;i<bodies;i++)if(mode[i]==1)stepPosition(i);
        for(int sub=0;sub<KernelConstants.KERNEL_STEPS;sub++){
            for(int i=0;i<bodies;i++)if(mode[i]==2)step(i,jointDt);
        }
    }

    void substepJoints(Runnable before){
        int n=0;
        for(int c=0;c<contacts;c++){
            int a=ci[c*4],b=ci[c*4+1];
            if(ch[c*8+3]>=0||!((a>=0&&mode[a]==2)||(b>=0&&mode[b]==2)))continue;
            if(computed[c])rebound[c]=bias(ch[c*8+3]);
            if(n==jointContacts.length)jointContacts=java.util.Arrays.copyOf(jointContacts,n*2);
            jointContacts[n++]=c;
        }
        if(n>JOINT_CONTACT_CAP)n=0;
        substepping=true;
        for(int sub=0;sub<KernelConstants.KERNEL_STEPS;sub++){
            before.run();
            for(int i=0;i<bodies;i++)if(mode[i]==2)stepForces(i,jointDt);
            for(int j=0;j<n;j++)if(ch[jointContacts[j]*8+3]<0)impulse(jointContacts[j]);
            for(int i=0;i<bodies;i++)if(mode[i]==2)stepMotion(i,jointDt);
            for(int j=0;j<n;j++)carryContact(jointContacts[j]);
        }
        substepping=false;
    }

    private void carryContact(int c){
        int h=c*8,a=ci[c*4],b=ci[c*4+1];
        boolean ma=a>=0&&mode[a]==2,mb=b>=0&&mode[b]==2;
        double ax=ma?bh[a*S+3]*jointDt:0,ay=ma?bh[a*S+4]*jointDt:0,az=ma?bh[a*S+5]*jointDt:0;
        double bx=mb?bh[b*S+3]*jointDt:0,by=mb?bh[b*S+4]*jointDt:0,bz=mb?bh[b*S+5]*jointDt:0;
        double share=ma&&mb?.5:1;
        ch[h+4]+=(ax+bx)*share;ch[h+5]+=(ay+by)*share;ch[h+6]+=(az+bz)*share;
        ch[h+3]+=ch[h]*(bx-ax)+ch[h+1]*(by-ay)+ch[h+2]*(bz-az);
        if(computed[c])rebound[c]=bias(ch[h+3]);
    }

    private double bias(double length){
        return Math.max(0,-length-KernelConstants.OVERLAP*2)*Math.min(KernelConstants.BIAS_WEIGHT/KernelConstants.WORLD_DT,.5/worldDt);
    }

    void simulateJoints(Runnable before){
        long t0=PhysicsWorld.TRACE?System.nanoTime():0;
        for(int i=0;i<bodies;i++){
            if(mode[i]==2)continue;
            mode[i]=touches[i]>0?(byte)1:0;
            sym[i]=ptx[i]*ptx[i]+pty[i]*pty[i]+ptz[i]*ptz[i]<KernelConstants.SYM_TORQUE;
            vert[i]=Math.abs(pfx[i])<KernelConstants.SYM_FORCE&&Math.abs(pfz[i])<KernelConstants.SYM_FORCE;
        }
        for(int i=0;i<bodies;i++)if(mode[i]==0)freeFall(i);
        for(int i=0;i<bodies;i++)if(mode[i]==1)stepVelocity(i);
        long t1=PhysicsWorld.TRACE?System.nanoTime():0;
        if(contacts>0){
            int contactBodies=0;for(int i=0;i<bodies;i++)if(mode[i]==1)contactBodies++;
            double tolerance=KernelConstants.ACCURACY*(Math.min(contactBodies,CAP)/(double)KernelConstants.ACCURACY_SCALAR+1);
            boolean partitioned=contacts>=PARTITION_MIN;
            if(partitioned)partition();
            for(int iter=0;iter<maxIterations;iter++){
                double residual=0;
                if(partitioned)residual=solvePartitioned();
                else for(int c=0;c<contacts;c++)residual+=impulse(c);
                iterations++;
                if(residual/contacts<tolerance)break;
            }
        }
        long t2=PhysicsWorld.TRACE?System.nanoTime():0;
        for(int i=0;i<bodies;i++)if(mode[i]==1)stepPosition(i);
        long t3=PhysicsWorld.TRACE?System.nanoTime():0;
        substepJoints(before);
        if(PhysicsWorld.TRACE){long t4=System.nanoTime();nsPre+=t1-t0;nsImpulse+=t2-t1;nsPosition+=t3-t2;nsJoints+=t4-t3;}
    }

    void force(int slot,double x,double y,double z,double atX,double atY,double atZ){
        fx[slot]+=x;fy[slot]+=y;fz[slot]+=z;
        double rx=atX-bh[slot*S+0],ry=atY-bh[slot*S+1],rz=atZ-bh[slot*S+2];
        tx[slot]+=ry*z-rz*y;ty[slot]+=rz*x-rx*z;tz[slot]+=rx*y-ry*x;
    }

    /** Live state of a body in studs: 0-2 position, 3-5 linear velocity, 6-8 angular velocity, 9-12 orientation xyzw, 13-15 force, 16-18 torque. */
    void read(int slot,double[] out){
        out[0]=bh[slot*S+0];out[1]=bh[slot*S+1];out[2]=bh[slot*S+2];out[3]=bh[slot*S+3];out[4]=bh[slot*S+4];out[5]=bh[slot*S+5];out[6]=bh[slot*S+6];out[7]=bh[slot*S+7];out[8]=bh[slot*S+8];
        out[9]=qx[slot];out[10]=qy[slot];out[11]=qz[slot];out[12]=qw[slot];out[13]=fx[slot];out[14]=fy[slot];out[15]=fz[slot];out[16]=tx[slot];out[17]=ty[slot];out[18]=tz[slot];
    }

    void forceAtCenter(int slot,double x,double y,double z){fx[slot]+=x;fy[slot]+=y;fz[slot]+=z;}

    void torque(int slot,double x,double y,double z){tx[slot]+=x;ty[slot]+=y;tz[slot]+=z;}

    double jointDt(){return jointDt;}

    double invMassOf(int slot){return inv[slot];}

    double invInertiaOf(int slot){return (i00[slot]+i11[slot]+i22[slot])/3;}

    private static final double INERTIA_RATIO=100;
    private void floorInertia(int i){
        if(b01[i]==0&&b02[i]==0&&b10[i]==0&&b12[i]==0&&b20[i]==0&&b21[i]==0){
            double lo=Math.min(b00[i],Math.min(b11[i],b22[i]))*INERTIA_RATIO;
            if(lo>0){b00[i]=Math.min(b00[i],lo);b11[i]=Math.min(b11[i],lo);b22[i]=Math.min(b22[i],lo);}
            return;
        }
        if(!invert(g,b00[i],b01[i],b02[i],b10[i],b11[i],b12[i],b20[i],b21[i],b22[i]))return;
        double j00=g[0],j11=g[4],j22=g[8],floor=(j00+j11+j22)/(INERTIA_RATIO+2);
        if(!(Math.min(j00,Math.min(j11,j22))<floor))return;
        double a01=g[1],a02=g[2],a10=g[3],a12=g[5],a20=g[6],a21=g[7];
        if(!invert(g,j00+floor,a01,a02,a10,j11+floor,a12,a20,a21,j22+floor))return;
        b00[i]=g[0];b01[i]=g[1];b02[i]=g[2];b10[i]=g[3];b11[i]=g[4];b12[i]=g[5];b20[i]=g[6];b21[i]=g[7];b22[i]=g[8];
    }

    private final double[] pairInertia=new double[18];
    final double[] turn=new double[3];
    boolean pairInertia(int ra,int rb,double x,double y,double z,double[] out){
        double a00=0,a01=0,a02=0,a10=0,a11=0,a12=0,a20=0,a21=0,a22=0;
        if(ra>=0){a00+=i00[ra];a01+=i01[ra];a02+=i02[ra];a10+=i10[ra];a11+=i11[ra];a12+=i12[ra];a20+=i20[ra];a21+=i21[ra];a22+=i22[ra];}
        if(rb>=0){a00+=i00[rb];a01+=i01[rb];a02+=i02[rb];a10+=i10[rb];a11+=i11[rb];a12+=i12[rb];a20+=i20[rb];a21+=i21[rb];a22+=i22[rb];}
        double[] g=pairInertia;
        if(!invert(g,a00,a01,a02,a10,a11,a12,a20,a21,a22)){out[0]=out[1]=out[2]=0;return false;}
        out[0]=g[0]*x+g[1]*y+g[2]*z;out[1]=g[3]*x+g[4]*y+g[5]*z;out[2]=g[6]*x+g[7]*y+g[8]*z;
        return true;
    }

    double alongInverse(int slot,double atX,double atY,double atZ,double dx,double dy,double dz){
        double rx=atX-bh[slot*S+0],ry=atY-bh[slot*S+1],rz=atZ-bh[slot*S+2];
        double cx=ry*dz-rz*dy,cy=rz*dx-rx*dz,cz=rx*dy-ry*dx;
        return inv[slot]+cx*(i00[slot]*cx+i01[slot]*cy+i02[slot]*cz)+cy*(i10[slot]*cx+i11[slot]*cy+i12[slot]*cz)+cz*(i20[slot]*cx+i21[slot]*cy+i22[slot]*cz);
    }

    double leverInverse(int slot,double atX,double atY,double atZ){
        double rx=atX-bh[slot*S+0],ry=atY-bh[slot*S+1],rz=atZ-bh[slot*S+2];
        double along=rx*(i00[slot]*rx+i01[slot]*ry+i02[slot]*rz)+ry*(i10[slot]*rx+i11[slot]*ry+i12[slot]*rz)+rz*(i20[slot]*rx+i21[slot]*ry+i22[slot]*rz);
        return inv[slot]+Math.max(0,(rx*rx+ry*ry+rz*rz)*(i00[slot]+i11[slot]+i22[slot])-along);
    }

    boolean pointMass(int slot,double atX,double atY,double atZ,double[] out){
        double rx=atX-bh[slot*S+0],ry=atY-bh[slot*S+1],rz=atZ-bh[slot*S+2];
        double[] k=new double[9];
        for(int col=0;col<3;col++){
            double jx=col==0?1:0,jy=col==1?1:0,jz=col==2?1:0;
            double cx=ry*jz-rz*jy,cy=rz*jx-rx*jz,cz=rx*jy-ry*jx;
            double ix=i00[slot]*cx+i01[slot]*cy+i02[slot]*cz,iy=i10[slot]*cx+i11[slot]*cy+i12[slot]*cz,iz=i20[slot]*cx+i21[slot]*cy+i22[slot]*cz;
            k[col]=inv[slot]*jx-(ry*iz-rz*iy);k[3+col]=inv[slot]*jy-(rz*ix-rx*iz);k[6+col]=inv[slot]*jz-(rx*iy-ry*ix);
        }
        return invert(out,k[0],k[1],k[2],k[3],k[4],k[5],k[6],k[7],k[8]);
    }

    void axis(int slot,double x,double y,double z,double[] out){
        double qx=this.qx[slot],qy=this.qy[slot],qz=this.qz[slot],qw=this.qw[slot];
        double xx=qx*qx,yy=qy*qy,zz=qz*qz,xy=qx*qy,xz=qx*qz,yz=qy*qz,wx=qw*qx,wy=qw*qy,wz=qw*qz;
        out[0]=(1-2*(yy+zz))*x+(2*(xy-wz))*y+(2*(xz+wy))*z;
        out[1]=(2*(xy+wz))*x+(1-2*(xx+zz))*y+(2*(yz-wx))*z;
        out[2]=(2*(xz-wy))*x+(2*(yz+wx))*y+(1-2*(xx+yy))*z;
    }

    long lost;

    void write(int slot,RigidBox box){
        double s=KernelConstants.STUD;
        if(!Double.isFinite(bh[slot*S+0]+bh[slot*S+1]+bh[slot*S+2]+qx[slot]+qy[slot]+qz[slot]+qw[slot])){
            lost++;
            box.linearVelocity.zero();
            box.angularVelocity.zero();
            box.refresh();
            if(box.storage!=null&&box.compound==null)box.storage.readVelocity(box);
            return;
        }
        box.position.set(bh[slot*S+0]*s,bh[slot*S+1]*s,bh[slot*S+2]*s);
        box.linearVelocity.set(bh[slot*S+3]*s,bh[slot*S+4]*s,bh[slot*S+5]*s);
        box.angularVelocity.set(bh[slot*S+6],bh[slot*S+7],bh[slot*S+8]);
        box.orientation.set(qx[slot],qy[slot],qz[slot],qw[slot]);
        box.refresh();
    }

    void point(int slot,double lx,double ly,double lz,double[] out){
        double x=qx[slot],y=qy[slot],z=qz[slot],w=qw[slot];
        double xx=x*x,yy=y*y,zz=z*z,xy=x*y,xz=x*z,yz=y*z,wx=w*x,wy=w*y,wz=w*z;
        out[0]=bh[slot*S+0]+(1-2*(yy+zz))*lx+(2*(xy-wz))*ly+(2*(xz+wy))*lz;
        out[1]=bh[slot*S+1]+(2*(xy+wz))*lx+(1-2*(xx+zz))*ly+(2*(yz-wx))*lz;
        out[2]=bh[slot*S+2]+(2*(xz-wy))*lx+(2*(yz+wx))*ly+(1-2*(xx+yy))*lz;
    }

    private void accumulatePenetration(int slot,double x,double y,double z,double atX,double atY,double atZ){
        pfx[slot]+=x;pfy[slot]+=y;pfz[slot]+=z;
        double rx=atX-bh[slot*S+0],ry=atY-bh[slot*S+1],rz=atZ-bh[slot*S+2];
        ptx[slot]+=ry*z-rz*y;pty[slot]+=rz*x-rx*z;ptz[slot]+=rx*y-ry*x;
    }

    private double impulse(int c){return impulse(c,g);}

    private double impulse(int c,double[] g){
        final double[] ch=this.ch;final int[] ci=this.ci;
        int h=c*8,k=c*4;
        double nx=ch[h],ny=ch[h+1],nz=ch[h+2],length=ch[h+3];
        if(length>=0){age[c]=0;return 0;}
        int a=ci[k],b=ci[k+1];
        if(a<0&&b<0)return 0;
        if(ci[k+2]==(a>=0?version[a]:0)&&ci[k+3]==(b>=0?version[b]:0)){if(PhysicsWorld.TRACE)callsSkipped++;return 0;}
        if(PhysicsWorld.TRACE)callsTotal++;
        double rvx,rvy,rvz,x=ch[h+4],y=ch[h+5],z=ch[h+6];
        if(a>=0){
            double rx=x-bh[a*S+0],ry=y-bh[a*S+1],rz=z-bh[a*S+2];
            rvx=-(bh[a*S+3]+(bh[a*S+7]*rz-bh[a*S+8]*ry));rvy=-(bh[a*S+4]+(bh[a*S+8]*rx-bh[a*S+6]*rz));rvz=-(bh[a*S+5]+(bh[a*S+6]*ry-bh[a*S+7]*rx));
        }
        else rvx=rvy=rvz=0;
        if(b>=0){
            double rx=x-bh[b*S+0],ry=y-bh[b*S+1],rz=z-bh[b*S+2];
            rvx+=bh[b*S+3]+(bh[b*S+7]*rz-bh[b*S+8]*ry);rvy+=bh[b*S+4]+(bh[b*S+8]*rx-bh[b*S+6]*rz);rvz+=bh[b*S+5]+(bh[b*S+6]*ry-bh[b*S+7]*rx);
        }
        double normalVel=nx*rvx+ny*rvy+nz*rvz;
        double pvx=rvx-nx*normalVel,pvy=rvy-ny*normalVel,pvz=rvz-nz*normalVel;
        boolean symmetric=true,vertical=true;
        boolean fast=Math.abs(normalVel)>60||pvx*pvx+pvy*pvy+pvz*pvz>1;
        if(a>=0){if(sym[a]){if(fast){sym[a]=false;version[a]++;symmetric=vertical=false;}else if(!vert[a])vertical=false;}else symmetric=vertical=false;}
        else symmetric=vertical=false;
        if(b>=0){if(sym[b]){if(fast){sym[b]=false;version[b]++;symmetric=vertical=false;}else if(!vert[b])vertical=false;}else symmetric=vertical=false;}
        if(normalVel>=0&&(!symmetric||age[c]==0)){if(PhysicsWorld.TRACE)callsSeparating++;ci[k+2]=a>=0?version[a]:0;ci[k+3]=b>=0?version[b]:0;return 0;}
        if(!computed[c]){
            age[c]++;
            sum[c]=a>=0?inv[a]:0;if(b>=0)sum[c]+=inv[b];
            matrix[c*18+0]=matrix[c*18+4]=matrix[c*18+8]=sum[c];matrix[c*18+1]=matrix[c*18+2]=matrix[c*18+3]=matrix[c*18+5]=matrix[c*18+6]=matrix[c*18+7]=0;
            if(a>=0)addMass(c,a,x,y,z);
            if(b>=0)addMass(c,b,x,y,z);
            if(!invert(g,matrix[c*18+0],matrix[c*18+1],matrix[c*18+2],matrix[c*18+3],matrix[c*18+4],matrix[c*18+5],matrix[c*18+6],matrix[c*18+7],matrix[c*18+8]))return 0;
            matrix[c*18+9]=g[0];matrix[c*18+10]=g[1];matrix[c*18+11]=g[2];matrix[c*18+12]=g[3];matrix[c*18+13]=g[4];matrix[c*18+14]=g[5];matrix[c*18+15]=g[6];matrix[c*18+16]=g[7];matrix[c*18+17]=g[8];
            double frame=0;
            if(a>=0)frame+=inv[a]*(ilx[a]*nx+ily[a]*ny+ilz[a]*nz);
            if(b>=0)frame-=inv[b]*(ilx[b]*nx+ily[b]*ny+ilz[b]*nz);
            rebound[c]=0;
            if(!substepping&&-normalVel>=KernelConstants.REST&&age[c]<=4&&!symmetric&&frame>=0&&frame<=-normalVel){
                double entrance=normalVel+frame;
                rebound[c]=-ratio[c]*entrance;
            }
            double bias=bias(length);
            if(rebound[c]<bias)rebound[c]=bias;
            computed[c]=true;
        }
        double desired=-normalVel+rebound[c];
        double penetration=Math.max(1,Math.abs(normalVel));
        double residual=Math.abs(desired/penetration);
        double killX=desired*nx-pvx,killY=desired*ny-pvy,killZ=desired*nz-pvz;
        double jx=matrix[c*18+9]*killX+matrix[c*18+10]*killY+matrix[c*18+11]*killZ;
        double jy=matrix[c*18+12]*killX+matrix[c*18+13]*killY+matrix[c*18+14]*killZ;
        double jz=matrix[c*18+15]*killX+matrix[c*18+16]*killY+matrix[c*18+17]*killZ;
        if(!vertical){
            double normalSize=jx*nx+jy*ny+jz*nz;
            double tx=jx-normalSize*nx,ty=jy-normalSize*ny,tz=jz-normalSize*nz;
            double frame=0;
            if(a>=0)frame+=inv[a]*(ilx[a]*nx+ily[a]*ny+ilz[a]*nz);
            if(b>=0)frame-=inv[b]*(ilx[b]*nx+ily[b]*ny+ilz[b]*nz);
            frame=Math.abs(frame);normalSize=Math.abs(normalSize);
            double tangentMax=Math.max(normalSize,sum[c]>1e-20?frame/sum[c]:0)*mu[c];
            if(tx*tx+ty*ty+tz*tz>tangentMax*tangentMax){
                double mag=Math.sqrt(tx*tx+ty*ty+tz*tz);
                double dirX=nx+mu[c]*KernelConstants.FRICTION_GAIN*tx/mag;
                double dirY=ny+mu[c]*KernelConstants.FRICTION_GAIN*ty/mag;
                double dirZ=nz+mu[c]*KernelConstants.FRICTION_GAIN*tz/mag;
                double vx=matrix[c*18+0]*dirX+matrix[c*18+1]*dirY+matrix[c*18+2]*dirZ;
                double vy=matrix[c*18+3]*dirX+matrix[c*18+4]*dirY+matrix[c*18+5]*dirZ;
                double vz=matrix[c*18+6]*dirX+matrix[c*18+7]*dirY+matrix[c*18+8]*dirZ;
                double along=vx*nx+vy*ny+vz*nz;
                if(Math.abs(along)>1e-20){
                    if(desired>0)desired=Math.max(desired,frame);else desired=Math.min(desired,-frame);
                    double scale=desired/along;
                    jx=dirX*scale;jy=dirY*scale;jz=dirZ*scale;
                }
            }
        }
        if(a>=0)apply(a,-jx,-jy,-jz,x,y,z);
        if(b>=0)apply(b,jx,jy,jz,x,y,z);
        return residual;
    }

    private void addMass(int c,int body,double x,double y,double z){
        double rx=x-bh[body*S+0],ry=y-bh[body*S+1],rz=z-bh[body*S+2];
        for(int col=0;col<3;col++){
            double jx=col==0?1:0,jy=col==1?1:0,jz=col==2?1:0;
            double cx=ry*jz-rz*jy,cy=rz*jx-rx*jz,cz=rx*jy-ry*jx;
            double ix=i00[body]*cx+i01[body]*cy+i02[body]*cz;
            double iy=i10[body]*cx+i11[body]*cy+i12[body]*cz;
            double iz=i20[body]*cx+i21[body]*cy+i22[body]*cz;
            double ox=-(ry*iz-rz*iy),oy=-(rz*ix-rx*iz),oz=-(rx*iy-ry*ix);
            if(col==0){matrix[c*18+0]+=ox;matrix[c*18+3]+=oy;matrix[c*18+6]+=oz;}
            else if(col==1){matrix[c*18+1]+=ox;matrix[c*18+4]+=oy;matrix[c*18+7]+=oz;}
            else {matrix[c*18+2]+=ox;matrix[c*18+5]+=oy;matrix[c*18+8]+=oz;}
        }
    }

    private void pointVelocity(int body,double x,double y,double z,double[] out){
        double rx=x-bh[body*S+0],ry=y-bh[body*S+1],rz=z-bh[body*S+2];
        out[0]=bh[body*S+3]+(bh[body*S+7]*rz-bh[body*S+8]*ry);
        out[1]=bh[body*S+4]+(bh[body*S+8]*rx-bh[body*S+6]*rz);
        out[2]=bh[body*S+5]+(bh[body*S+6]*ry-bh[body*S+7]*rx);
    }

    private void apply(int body,double jx,double jy,double jz,double x,double y,double z){
        version[body]++;
        double rx=x-bh[body*S+0],ry=y-bh[body*S+1],rz=z-bh[body*S+2];
        double cx=ry*jz-rz*jy,cy=rz*jx-rx*jz,cz=rx*jy-ry*jx;
        lx[body]*=KernelConstants.ANGULAR_DAMP;ly[body]*=KernelConstants.ANGULAR_DAMP;lz[body]*=KernelConstants.ANGULAR_DAMP;
        lx[body]+=cx;ly[body]+=cy;lz[body]+=cz;
        bh[body*S+6]=i00[body]*lx[body]+i01[body]*ly[body]+i02[body]*lz[body]+KernelConstants.DENORM;
        bh[body*S+7]=i10[body]*lx[body]+i11[body]*ly[body]+i12[body]*lz[body]+KernelConstants.DENORM;
        bh[body*S+8]=i20[body]*lx[body]+i21[body]*ly[body]+i22[body]*lz[body]+KernelConstants.DENORM;
        bh[body*S+3]+=inv[body]*jx+KernelConstants.DENORM;bh[body*S+4]+=inv[body]*jy+KernelConstants.DENORM;bh[body*S+5]+=inv[body]*jz+KernelConstants.DENORM;
        lx[body]+=KernelConstants.DENORM;ly[body]+=KernelConstants.DENORM;lz[body]+=KernelConstants.DENORM;
    }

    private void stepVelocity(int i){
        double dt=worldDt;
        lx[i]*=KernelConstants.ANGULAR_DAMP_WORLD;ly[i]*=KernelConstants.ANGULAR_DAMP_WORLD;lz[i]*=KernelConstants.ANGULAR_DAMP_WORLD;
        lx[i]+=jx[i]+tx[i]*dt;ly[i]+=jy[i]+ty[i]*dt;lz[i]+=jz[i]+tz[i]*dt;
        rotate(i);
        ilx[i]=ix[i]+fx[i]*dt;ily[i]=iy[i]+fy[i]*dt;ilz[i]=iz[i]+fz[i]*dt;
        bh[i*S+3]+=inv[i]*ilx[i];bh[i*S+4]+=inv[i]*ily[i];bh[i*S+5]+=inv[i]*ilz[i];
        clear(i);
    }

    private void step(int i,double dt){
        stepForces(i,dt);
        stepMotion(i,dt);
    }

    private void stepForces(int i,double dt){
        version[i]++;
        lx[i]*=KernelConstants.ANGULAR_DAMP;ly[i]*=KernelConstants.ANGULAR_DAMP;lz[i]*=KernelConstants.ANGULAR_DAMP;
        lx[i]+=jx[i]+tx[i]*dt;ly[i]+=jy[i]+ty[i]*dt;lz[i]+=jz[i]+tz[i]*dt;
        rotate(i);
        double spin=bh[i*S+6]*bh[i*S+6]+bh[i*S+7]*bh[i*S+7]+bh[i*S+8]*bh[i*S+8];
        if(!(spin<=KernelConstants.MAX_SPIN_SQ)){
            double scale=spin<Double.POSITIVE_INFINITY?Math.sqrt(KernelConstants.MAX_SPIN_SQ/spin):0;
            lx[i]*=scale;ly[i]*=scale;lz[i]*=scale;
            if(!(lx[i]*lx[i]+ly[i]*ly[i]+lz[i]*lz[i]<Double.POSITIVE_INFINITY))lx[i]=ly[i]=lz[i]=0;
            rotate(i);
        }
        bh[i*S+3]+=inv[i]*(ix[i]+fx[i]*dt);bh[i*S+4]+=inv[i]*(iy[i]+fy[i]*dt);bh[i*S+5]+=inv[i]*(iz[i]+fz[i]*dt);
        double sp2=bh[i*S+3]*bh[i*S+3]+bh[i*S+4]*bh[i*S+4]+bh[i*S+5]*bh[i*S+5];
        if(Double.isNaN(sp2)){bh[i*S+3]=0;bh[i*S+4]=0;bh[i*S+5]=0;bh[i*S+6]=0;bh[i*S+7]=0;bh[i*S+8]=0;}
        else if(sp2>1e10){double s=1e5/Math.sqrt(sp2);bh[i*S+3]*=s;bh[i*S+4]*=s;bh[i*S+5]*=s;}
        clear(i);
    }

    private void stepMotion(int i,double dt){
        integrateOrientation(i,dt);
        rebuildInertia(i);
        bh[i*S+0]+=bh[i*S+3]*dt;bh[i*S+1]+=bh[i*S+4]*dt;bh[i*S+2]+=bh[i*S+5]*dt;
    }

    private void stepPosition(int i){
        double dt=worldDt;
        integrateOrientation(i,dt);
        bh[i*S+0]+=bh[i*S+3]*dt;bh[i*S+1]+=bh[i*S+4]*dt;bh[i*S+2]+=bh[i*S+5]*dt;
        rebuildInertia(i);
    }

    private void freeFall(int i){
        double dt=worldDt;
        bh[i*S+6]*=KernelConstants.ANGULAR_DAMP_WORLD;bh[i*S+7]*=KernelConstants.ANGULAR_DAMP_WORLD;bh[i*S+8]*=KernelConstants.ANGULAR_DAMP_WORLD;
        integrateOrientation(i,dt);
        double half=gravity*dt*.5;
        bh[i*S+4]+=half;bh[i*S+0]+=bh[i*S+3]*dt;bh[i*S+1]+=bh[i*S+4]*dt;bh[i*S+2]+=bh[i*S+5]*dt;bh[i*S+4]+=half;
        bh[i*S+6]+=KernelConstants.DENORM;bh[i*S+7]+=KernelConstants.DENORM;bh[i*S+8]+=KernelConstants.DENORM;
        bh[i*S+3]+=KernelConstants.DENORM;bh[i*S+4]+=KernelConstants.DENORM;bh[i*S+5]+=KernelConstants.DENORM;
        rebuildInertia(i);
    }

    private void rotate(int i){
        bh[i*S+6]=i00[i]*lx[i]+i01[i]*ly[i]+i02[i]*lz[i]+KernelConstants.DENORM;
        bh[i*S+7]=i10[i]*lx[i]+i11[i]*ly[i]+i12[i]*lz[i]+KernelConstants.DENORM;
        bh[i*S+8]=i20[i]*lx[i]+i21[i]*ly[i]+i22[i]*lz[i]+KernelConstants.DENORM;
    }

    private void integrateOrientation(int i,double dt){
        double w=qw[i],x=qx[i],y=qy[i],z=qz[i],ox=bh[i*S+6],oy=bh[i*S+7],oz=bh[i*S+8];
        double dw=-ox*x-oy*y-oz*z,dx=ox*w+oy*z-oz*y,dy=oy*w+oz*x-ox*z,dz=oz*w+ox*y-oy*x;
        x+=dx*.5*dt;y+=dy*.5*dt;z+=dz*.5*dt;w+=dw*.5*dt;
        double mag=Math.sqrt(x*x+y*y+z*z+w*w);
        if(mag>1e-20){qx[i]=x/mag;qy[i]=y/mag;qz[i]=z/mag;qw[i]=w/mag;}
    }

    private void rebuildInertia(int i){
        double x=qx[i],y=qy[i],z=qz[i],w=qw[i];
        double xx=x*x,yy=y*y,zz=z*z,xy=x*y,xz=x*z,yz=y*z,wx=w*x,wy=w*y,wz=w*z;
        double r00=1-2*(yy+zz),r01=2*(xy-wz),r02=2*(xz+wy);
        double r10=2*(xy+wz),r11=1-2*(xx+zz),r12=2*(yz-wx);
        double r20=2*(xz-wy),r21=2*(yz+wx),r22=1-2*(xx+yy);
        double c00=r00*b00[i]+r01*b10[i]+r02*b20[i],c01=r00*b01[i]+r01*b11[i]+r02*b21[i],c02=r00*b02[i]+r01*b12[i]+r02*b22[i];
        double c10=r10*b00[i]+r11*b10[i]+r12*b20[i],c11=r10*b01[i]+r11*b11[i]+r12*b21[i],c12=r10*b02[i]+r11*b12[i]+r12*b22[i];
        double c20=r20*b00[i]+r21*b10[i]+r22*b20[i],c21=r20*b01[i]+r21*b11[i]+r22*b21[i],c22=r20*b02[i]+r21*b12[i]+r22*b22[i];
        i00[i]=c00*r00+c01*r01+c02*r02;i01[i]=c00*r10+c01*r11+c02*r12;i02[i]=c00*r20+c01*r21+c02*r22;
        i10[i]=c10*r00+c11*r01+c12*r02;i11[i]=c10*r10+c11*r11+c12*r12;i12[i]=c10*r20+c11*r21+c12*r22;
        i20[i]=c20*r00+c21*r01+c22*r02;i21[i]=c20*r10+c21*r11+c22*r12;i22[i]=c20*r20+c21*r21+c22*r22;
    }

    private void clear(int i){
        fx[i]=0;fy[i]=gy[i];fz[i]=0;tx[i]=ty[i]=tz[i]=0;ix[i]=iy[i]=iz[i]=jx[i]=jy[i]=jz[i]=0;
        lx[i]+=KernelConstants.DENORM;ly[i]+=KernelConstants.DENORM;lz[i]+=KernelConstants.DENORM;
        bh[i*S+3]+=KernelConstants.DENORM;bh[i*S+4]+=KernelConstants.DENORM;bh[i*S+5]+=KernelConstants.DENORM;
    }

    private boolean invert(double[] g,double a00,double a01,double a02,double a10,double a11,double a12,double a20,double a21,double a22){
        g[0]=a00;g[1]=a01;g[2]=a02;g[3]=1;g[4]=0;g[5]=0;
        g[6]=a10;g[7]=a11;g[8]=a12;g[9]=0;g[10]=1;g[11]=0;
        g[12]=a20;g[13]=a21;g[14]=a22;g[15]=0;g[16]=0;g[17]=1;
        for(int col=0;col<3;col++){
            int pivot=col;double best=Math.abs(g[col*6+col]);
            for(int row=col+1;row<3;row++){double v=Math.abs(g[row*6+col]);if(v>best){best=v;pivot=row;}}
            if(best<1e-20)return false;
            if(pivot!=col)for(int k=0;k<6;k++){double t=g[col*6+k];g[col*6+k]=g[pivot*6+k];g[pivot*6+k]=t;}
            double div=g[col*6+col];
            for(int k=0;k<6;k++)g[col*6+k]/=div;
            for(int row=0;row<3;row++)if(row!=col){double scale=g[row*6+col];if(scale!=0)for(int k=0;k<6;k++)g[row*6+k]-=scale*g[col*6+k];}
        }
        double i00=g[3],i01=g[4],i02=g[5],i10=g[9],i11=g[10],i12=g[11],i20=g[15],i21=g[16],i22=g[17];
        g[0]=i00;g[1]=i01;g[2]=i02;g[3]=i10;g[4]=i11;g[5]=i12;g[6]=i20;g[7]=i21;g[8]=i22;
        return true;
    }

    private void growBodies(){
        if(bodies<=version.length)return;int n=version.length*2;
        bh=c(bh,n*S);
        lx=c(lx,n);ly=c(ly,n);lz=c(lz,n);qx=c(qx,n);qy=c(qy,n);qz=c(qz,n);qw=c(qw,n);
        inv=c(inv,n);gy=c(gy,n);fx=c(fx,n);fy=c(fy,n);fz=c(fz,n);tx=c(tx,n);ty=c(ty,n);tz=c(tz,n);
        ix=c(ix,n);iy=c(iy,n);iz=c(iz,n);jx=c(jx,n);jy=c(jy,n);jz=c(jz,n);ilx=c(ilx,n);ily=c(ily,n);ilz=c(ilz,n);
        i00=c(i00,n);i01=c(i01,n);i02=c(i02,n);i10=c(i10,n);i11=c(i11,n);i12=c(i12,n);i20=c(i20,n);i21=c(i21,n);i22=c(i22,n);
        b00=c(b00,n);b01=c(b01,n);b02=c(b02,n);b10=c(b10,n);b11=c(b11,n);b12=c(b12,n);b20=c(b20,n);b21=c(b21,n);b22=c(b22,n);
        pfx=c(pfx,n);pfy=c(pfy,n);pfz=c(pfz,n);ptx=c(ptx,n);pty=c(pty,n);ptz=c(ptz,n);spent=c(spent,n);frictionBudget=c(frictionBudget,n);
        version=java.util.Arrays.copyOf(version,n);mode=java.util.Arrays.copyOf(mode,n);sym=java.util.Arrays.copyOf(sym,n);vert=java.util.Arrays.copyOf(vert,n);touches=java.util.Arrays.copyOf(touches,n);frictionContacts=java.util.Arrays.copyOf(frictionContacts,n);links=java.util.Arrays.copyOf(links,n);
    }
    private void growContacts(){
        if(contacts<=age.length)return;int n=age.length*2;
        ch=java.util.Arrays.copyOf(ch,n*8);ci=java.util.Arrays.copyOf(ci,n*4);age=java.util.Arrays.copyOf(age,n);computed=java.util.Arrays.copyOf(computed,n);
        mu=c(mu,n);ratio=c(ratio,n);rebound=c(rebound,n);sum=c(sum,n);
        matrix=c(matrix,n*18);
    }
    private static double[] c(double[] src,int n){return java.util.Arrays.copyOf(src,n);}

    private static double[] a(int n){return new double[n];}
}
