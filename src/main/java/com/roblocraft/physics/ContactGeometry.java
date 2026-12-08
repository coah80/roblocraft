package com.roblocraft.physics;

final class ContactGeometry {
    static final int POINT_PLANE=0, EDGE_PLANE=1, EDGE=2, BALL=3, MAX=8;
    private static final int[][] FACE={{0,2,3,1},{0,1,5,4},{0,4,6,2},{4,5,7,6},{2,6,7,3},{1,3,7,5}};
    private static final int[] SX={1,1,1,1,-1,-1,-1,-1};
    private static final int[] SY={1,1,-1,-1,1,1,-1,-1};
    private static final int[] SZ={1,-1,1,-1,1,-1,1,-1};
    int count, feature0=-1, feature1=-1, witness, axis;
    double depth;
    boolean plane=true, hit;
    final int[] kind=new int[MAX], param0=new int[MAX], param1=new int[MAX], owner=new int[MAX];
    private int pairOwner;
    final double[] px=new double[MAX], py=new double[MAX], pz=new double[MAX], nx=new double[MAX], ny=new double[MAX], nz=new double[MAX], sep=new double[MAX];
    private final double[] ax=new double[3], ay=new double[3], az=new double[3], bx=new double[3], by=new double[3], bz=new double[3];
    private final double[] q=new double[8], ah=new double[3], bh=new double[3], loc=new double[3], ox2=new double[4], oy2=new double[4], rect=new double[8];
    private final boolean[] inside=new boolean[4], rectIn=new boolean[4];
    private final boolean[][] rectCross=new boolean[4][4], quadCross=new boolean[4][4];

    void block(RigidBox a, RigidBox b, int hiddenB) {
        count=0; hit=false;
        {
            int firstBase=witness%2, firstAxis=axis%3;
            RigidBox base=firstBase==0?a:b, test=firstBase==0?b:a;
            var direction=base.axes[firstAxis];
            double dx=direction.x, dy=direction.y, dz=direction.z;
            var t0=test.axes[0]; var t1=test.axes[1]; var t2=test.axes[2];
            double projected=Math.abs(dx*t0.x+dy*t0.y+dz*t0.z)*stud(test.halfExtents.x)
                    +Math.abs(dx*t1.x+dy*t1.y+dz*t1.z)*stud(test.halfExtents.y)
                    +Math.abs(dx*t2.x+dy*t2.y+dz*t2.z)*stud(test.halfExtents.z);
            double along=(stud(test.position.x)-stud(base.position.x))*dx+(stud(test.position.y)-stud(base.position.y))*dy+(stud(test.position.z)-stud(base.position.z))*dz;
            double overlap=stud(base.halfExtents.get(firstAxis))+projected-Math.abs(along);
            if(overlap<=0){witness=firstBase;axis=firstAxis;feature0=feature1=-1;return;}
        }
        pose(a, ax, ay, az);
        pose(b, bx, by, bz);
        double a0=stud(a.position.x), a1=stud(a.position.y), a2=stud(a.position.z);
        double b0=stud(b.position.x), b1=stud(b.position.y), b2=stud(b.position.z);
        double ahx=stud(a.halfExtents.x), ahy=stud(a.halfExtents.y), ahz=stud(a.halfExtents.z);
        double bhx=stud(b.halfExtents.x), bhy=stud(b.halfExtents.y), bhz=stud(b.halfExtents.z);
        int last0=feature0, last1=feature1;
        boolean check=last0>=0&&last0<6||last1>=0&&last1<6;
        double bestPlane=Double.POSITIVE_INFINITY, lastPlane=Double.POSITIVE_INFINITY, bestEdge=Double.POSITIVE_INFINITY;
        boolean anyPlane=false;
        int fw=witness, fs=axis;
        for(int pass=0;pass<2;pass++){
            int base=(fw+pass)%2, test=1-base;
            double[] rx=base==0?ax:bx, ry=base==0?ay:by, rz=base==0?az:bz;
            double[] tx=test==0?ax:bx, ty=test==0?ay:by, tz=test==0?az:bz;
            ah[0]=ahx;ah[1]=ahy;ah[2]=ahz;bh[0]=bhx;bh[1]=bhy;bh[2]=bhz;double[] he=base==0?ah:bh;
            double ox=test==0?a0:b0, oy=test==0?a1:b1, oz=test==0?a2:b2;
            double cx=base==0?a0:b0, cy=base==0?a1:b1, cz=base==0?a2:b2;
            double lx=(ox-cx)*rx[0]+(oy-cy)*ry[0]+(oz-cz)*rz[0];
            double ly=(ox-cx)*rx[1]+(oy-cy)*ry[1]+(oz-cz)*rz[1];
            double lz=(ox-cx)*rx[2]+(oy-cy)*ry[2]+(oz-cz)*rz[2];
            loc[0]=lx;loc[1]=ly;loc[2]=lz;
            for(int k=0;k<3;k++){
                int axisId=(fs+k)%3;
                double dirx=rx[axisId], diry=ry[axisId], dirz=rz[axisId];
                double projected=Math.abs(dirx*tx[0]+diry*ty[0]+dirz*tz[0])* (test==0?ahx:bhx)
                        +Math.abs(dirx*tx[1]+diry*ty[1]+dirz*tz[1])*(test==0?ahy:bhy)
                        +Math.abs(dirx*tx[2]+diry*ty[2]+dirz*tz[2])*(test==0?ahz:bhz);
                double overlap=he[axisId]+projected-Math.abs(loc[axisId]);
                if(overlap<=0){witness=base;axis=axisId;feature0=feature1=-1;return;}
                int face=loc[axisId]>0?axisId:axisId+3;
                if(check&&(lastFeature(last0,last1,base)%3)==axisId)lastPlane=overlap;
                if(overlap<bestPlane){
                    bestPlane=overlap;feature0=base==0?face:-1;feature1=base==1?face:-1;witness=base;axis=axisId;anyPlane=true;
                }
            }
        }
        if(check&&(feature0!=last0||feature1!=last1)){
            if(!(bestPlane*1.01<lastPlane)){bestPlane=lastPlane;feature0=last0;feature1=last1;anyPlane=feature0>=0&&feature0<6||feature1>=0&&feature1<6;}
        }
        double pqx=b0-a0, pqy=b1-a1, pqz=b2-a2;
        boolean edgeWins=false;
        edges: for(int i0=0;i0<3;i0++)for(int i1=0;i1<3;i1++){
            double cx=ay[i0]*bz[i1]-az[i0]*by[i1], cy=az[i0]*bx[i1]-ax[i0]*bz[i1], cz=ax[i0]*by[i1]-ay[i0]*bx[i1];
            double len=Math.sqrt(cx*cx+cy*cy+cz*cz);
            if(len<=1e-3)break edges;
            cx/=len;cy/=len;cz/=len;
            double along=cx*pqx+cy*pqy+cz*pqz;
            double p0=Math.abs(cx*ax[0]+cy*ay[0]+cz*az[0])*ahx+Math.abs(cx*ax[1]+cy*ay[1]+cz*az[1])*ahy+Math.abs(cx*ax[2]+cy*ay[2]+cz*az[2])*ahz;
            double p1=Math.abs(cx*bx[0]+cy*by[0]+cz*bz[0])*bhx+Math.abs(cx*bx[1]+cy*by[1]+cz*bz[1])*bhy+Math.abs(cx*bx[2]+cy*by[2]+cz*bz[2])*bhz;
            double overlap=p0+p1-Math.abs(along);
            if(overlap<=0){feature0=feature1=-1;return;}
            if(overlap<bestEdge){
                bestEdge=overlap;
                if(bestEdge*10<bestPlane){
                    int e0,e1;
                    if(along>0){e0=closestEdge(ax,ay,az,i0,cx,cy,cz);e1=closestEdge(bx,by,bz,i1,-cx,-cy,-cz);}
                    else{e0=closestEdge(ax,ay,az,i0,-cx,-cy,-cz);e1=closestEdge(bx,by,bz,i1,cx,cy,cz);}
                    feature0=6+e0;feature1=6+e1;edgeWins=true;plane=false;
                }
            }
        }
        depth=bestPlane;
        plane=!edgeWins&&anyPlane;
        if(!plane&&feature0>=6)edge(a,b,a0,a1,a2,b0,b1,b2,ahx,ahy,ahz,bhx,bhy,bhz);
        else if(anyPlane)clip(a,b,a0,a1,a2,b0,b1,b2,ahx,ahy,ahz,bhx,bhy,bhz);
        hit=count>0;
    }

    /** Contact::computeIsColliding(0): true when no separating axis exists, i.e. the shapes touch or overlap. Reads the same axes as block() but keeps no feature state. */
    boolean overlaps(RigidBox a, RigidBox b) {
        if (a.ball != b.ball) return a.ball ? ballOverlaps(a, b) : ballOverlaps(b, a);
        pose(a, ax, ay, az);
        pose(b, bx, by, bz);
        double a0=stud(a.position.x), a1=stud(a.position.y), a2=stud(a.position.z);
        double b0=stud(b.position.x), b1=stud(b.position.y), b2=stud(b.position.z);
        double ahx=stud(a.halfExtents.x), ahy=stud(a.halfExtents.y), ahz=stud(a.halfExtents.z);
        double bhx=stud(b.halfExtents.x), bhy=stud(b.halfExtents.y), bhz=stud(b.halfExtents.z);
        for(int base=0;base<2;base++){
            double[] rx=base==0?ax:bx, ry=base==0?ay:by, rz=base==0?az:bz;
            double[] tx=base==0?bx:ax, ty=base==0?by:ay, tz=base==0?bz:az;
            double thx=base==0?bhx:ahx, thy=base==0?bhy:ahy, thz=base==0?bhz:ahz;
            double cx=base==0?a0:b0, cy=base==0?a1:b1, cz=base==0?a2:b2;
            double ox=base==0?b0:a0, oy=base==0?b1:a1, oz=base==0?b2:a2;
            loc[0]=(ox-cx)*rx[0]+(oy-cy)*ry[0]+(oz-cz)*rz[0];
            loc[1]=(ox-cx)*rx[1]+(oy-cy)*ry[1]+(oz-cz)*rz[1];
            loc[2]=(ox-cx)*rx[2]+(oy-cy)*ry[2]+(oz-cz)*rz[2];
            double[] he=base==0?ah:bh;
            ah[0]=ahx;ah[1]=ahy;ah[2]=ahz;bh[0]=bhx;bh[1]=bhy;bh[2]=bhz;
            for(int axisId=0;axisId<3;axisId++){
                double dirx=rx[axisId], diry=ry[axisId], dirz=rz[axisId];
                double projected=Math.abs(dirx*tx[0]+diry*ty[0]+dirz*tz[0])*thx+Math.abs(dirx*tx[1]+diry*ty[1]+dirz*tz[1])*thy+Math.abs(dirx*tx[2]+diry*ty[2]+dirz*tz[2])*thz;
                if(he[axisId]+projected-Math.abs(loc[axisId])<=0)return false;
            }
        }
        double pqx=b0-a0, pqy=b1-a1, pqz=b2-a2;
        for(int i0=0;i0<3;i0++)for(int i1=0;i1<3;i1++){
            double cx=ay[i0]*bz[i1]-az[i0]*by[i1], cy=az[i0]*bx[i1]-ax[i0]*bz[i1], cz=ax[i0]*by[i1]-ay[i0]*bx[i1];
            double len=Math.sqrt(cx*cx+cy*cy+cz*cz);
            if(len<=1e-3)return true;
            cx/=len;cy/=len;cz/=len;
            double along=cx*pqx+cy*pqy+cz*pqz;
            double p0=Math.abs(cx*ax[0]+cy*ay[0]+cz*az[0])*ahx+Math.abs(cx*ax[1]+cy*ay[1]+cz*az[1])*ahy+Math.abs(cx*ax[2]+cy*ay[2]+cz*az[2])*ahz;
            double p1=Math.abs(cx*bx[0]+cy*by[0]+cz*bz[0])*bhx+Math.abs(cx*bx[1]+cy*by[1]+cz*bz[1])*bhy+Math.abs(cx*bx[2]+cy*by[2]+cz*bz[2])*bhz;
            if(p0+p1-Math.abs(along)<=0)return false;
        }
        return true;
    }

    private boolean ballOverlaps(RigidBox ball, RigidBox block) {
        pose(block, bx, by, bz);
        double radius=stud(ball.halfExtents.x);
        double cx=stud(ball.position.x), cy=stud(ball.position.y), cz=stud(ball.position.z);
        double ox=stud(block.position.x), oy=stud(block.position.y), oz=stud(block.position.z);
        double dx=cx-ox, dy=cy-oy, dz=cz-oz;
        double lx=dx*bx[0]+dy*by[0]+dz*bz[0], ly=dx*bx[1]+dy*by[1]+dz*bz[1], lz=dx*bx[2]+dy*by[2]+dz*bz[2];
        double hx=stud(block.halfExtents.x), hy=stud(block.halfExtents.y), hz=stud(block.halfExtents.z);
        boolean outside=false;
        if(lx>hx){lx=hx;outside=true;} else if(lx<-hx){lx=-hx;outside=true;}
        if(ly>hy){ly=hy;outside=true;} else if(ly<-hy){ly=-hy;outside=true;}
        if(lz>hz){lz=hz;outside=true;} else if(lz<-hz){lz=-hz;outside=true;}
        if(!outside)return true;
        double wx=ox+bx[0]*lx+bx[1]*ly+bx[2]*lz, wy=oy+by[0]*lx+by[1]*ly+by[2]*lz, wz=oz+bz[0]*lx+bz[1]*ly+bz[2]*lz;
        double rx=wx-cx, ry=wy-cy, rz=wz-cz;
        return Math.sqrt(rx*rx+ry*ry+rz*rz)<radius;
    }

    void ball(RigidBox ball, RigidBox block) {
        count=0;hit=false;plane=true;feature0=feature1=-1;pairOwner=0;
        pose(block, bx, by, bz);
        double radius=stud(ball.halfExtents.x);
        double cx=stud(ball.position.x), cy=stud(ball.position.y), cz=stud(ball.position.z);
        double ox=stud(block.position.x), oy=stud(block.position.y), oz=stud(block.position.z);
        double dx=cx-ox, dy=cy-oy, dz=cz-oz;
        double lx=dx*bx[0]+dy*by[0]+dz*bz[0], ly=dx*bx[1]+dy*by[1]+dz*bz[1], lz=dx*bx[2]+dy*by[2]+dz*bz[2];
        double hx=stud(block.halfExtents.x), hy=stud(block.halfExtents.y), hz=stud(block.halfExtents.z);
        int border=0, sx=0, sy=0, sz=0;
        if(lx>hx){lx=hx;border++;sx=1;} else if(lx<-hx){lx=-hx;border++;sx=-1;}
        if(ly>hy){ly=hy;border++;sy=1;} else if(ly<-hy){ly=-hy;border++;sy=-1;}
        if(lz>hz){lz=hz;border++;sz=1;} else if(lz<-hz){lz=-hz;border++;sz=-1;}
        if(border==0){
            double dxs=hx-Math.abs(lx), dys=hy-Math.abs(ly), dzs=hz-Math.abs(lz);
            if(dxs<=dys&&dxs<=dzs)sx=lx>=0?1:-1; else if(dys<=dzs)sy=ly>=0?1:-1; else sz=lz>=0?1:-1;
            border=1;
        }
        double wx=ox+bx[0]*lx+bx[1]*ly+bx[2]*lz, wy=oy+by[0]*lx+by[1]*ly+by[2]*lz, wz=oz+bz[0]*lx+bz[1]*ly+bz[2]*lz;
        if(border==1){
            int face=sx!=0?(sx>0?0:3):sy!=0?(sy>0?1:4):(sz>0?2:5);
            double nxv=face<3? (face==0?bx[0]:face==1?bx[1]:bx[2]) : (face==3?-bx[0]:face==4?-bx[1]:-bx[2]);
            double nyv=face<3? (face==0?by[0]:face==1?by[1]:by[2]) : (face==3?-by[0]:face==4?-by[1]:-by[2]);
            double nzv=face<3? (face==0?bz[0]:face==1?bz[1]:bz[2]) : (face==3?-bz[0]:face==4?-bz[1]:-bz[2]);
            nxv=-nxv;nyv=-nyv;nzv=-nzv;
            double delta=(wx-cx)*nxv+(wy-cy)*nyv+(wz-cz)*nzv;
            add(BALL, face, 0, cx+nxv*delta, cy+nyv*delta, cz+nzv*delta, nxv, nyv, nzv, Math.abs(delta)-radius);
        } else if(border==2){
            double ex=wx-cx, ey=wy-cy, ez=wz-cz;
            double dirx=sx!=0?bx[0]:sy!=0?bx[1]:bx[2], diry=sx!=0?by[0]:sy!=0?by[1]:by[2], dirz=sx!=0?bz[0]:sy!=0?bz[1]:bz[2];
            if(sx==0&&sy!=0&&sz!=0){dirx=bx[Math.abs(sy)>0&&sz!=0?1:0];}
            int axisId=sx==0?0:sy==0?1:2;
            dirx=bx[axisId];diry=by[axisId];dirz=bz[axisId];
            double dot=ex*dirx+ey*diry+ez*dirz;
            double rx=ex-dirx*dot, ry=ey-diry*dot, rz=ez-dirz*dot;
            double mag=Math.sqrt(rx*rx+ry*ry+rz*rz);
            if(mag<1e-12)return;
            add(BALL, 10+axisId, 0, cx+rx, cy+ry, cz+rz, rx/mag, ry/mag, rz/mag, mag-radius);
        } else {
            double rx=wx-cx, ry=wy-cy, rz=wz-cz;
            double mag=Math.sqrt(rx*rx+ry*ry+rz*rz);
            if(mag<1e-8)return;
            add(BALL, 0, 0, wx, wy, wz, rx/mag, ry/mag, rz/mag, mag-radius);
        }
        if(count>0&&sep[0]<-KernelConstants.OVERLAP)hit=true; else count=0;
    }

    private void edge(RigidBox a, RigidBox b, double a0,double a1,double a2,double b0,double b1,double b2,double ahx,double ahy,double ahz,double bhx,double bhy,double bhz){
        pairOwner=0;
        int e0=feature0-6, e1=feature1-6;
        pointOn(a,a0,a1,a2,ahx,ahy,ahz,ax,ay,az,e0,q);
        double pax=q[0], pay=q[1], paz=q[2];
        dir(ax,ay,az,e0,q);
        double uax=q[0], uay=q[1], uaz=q[2];
        pointOn(b,b0,b1,b2,bhx,bhy,bhz,bx,by,bz,e1,q);
        double pbx=q[0], pby=q[1], pbz=q[2];
        dir(bx,by,bz,e1,q);
        double ubx=q[0], uby=q[1], ubz=q[2];
        double px=pbx-pax, py=pby-pay, pz=pbz-paz;
        double uaub=uax*ubx+uay*uby+uaz*ubz;
        double q1=uax*px+uay*py+uaz*pz, q2=-(ubx*px+uby*py+ubz*pz);
        double d=1-uaub*uaub;
        if(d<=1e-6)return;
        d=1/d;
        double alpha=(q1+uaub*q2)*d, beta=(uaub*q1+q2)*d;
        pax+=alpha*uax;pay+=alpha*uay;paz+=alpha*uaz;
        pbx+=beta*ubx;pby+=beta*uby;pbz+=beta*ubz;
        double mx=(pax+pbx)*.5, my=(pay+pby)*.5, mz=(paz+pbz)*.5;
        double nxv=pax-pbx, nyv=pay-pby, nzv=paz-pbz;
        double mag=Math.sqrt(nxv*nxv+nyv*nyv+nzv*nzv);
        if(mag<1e-12)return;
        add(EDGE, e0, e1, mx, my, mz, nxv/mag, nyv/mag, nzv/mag, -mag);
        if(count>0&&sep[0]>=-KernelConstants.OVERLAP)count=0;
    }

    private void clip(RigidBox a, RigidBox b, double a0,double a1,double a2,double b0,double b1,double b2,double ahx,double ahy,double ahz,double bhx,double bhy,double bhz){
        int planeBody=feature0>=0?0:1;
        int planeFace=planeBody==0?feature0:feature1;
        double[] prx=planeBody==0?ax:bx, pry=planeBody==0?ay:by, prz=planeBody==0?az:bz;
        double pcx=planeBody==0?a0:b0, pcy=planeBody==0?a1:b1, pcz=planeBody==0?a2:b2;
        double phx=planeBody==0?ahx:bhx, phy=planeBody==0?ahy:bhy, phz=planeBody==0?ahz:bhz;
        int sign=planeFace<3?1:-1;
        int comp=planeFace%3;
        double fnx=prx[comp]*sign, fny=pry[comp]*sign, fnz=prz[comp]*sign;
        int other=closestFace(planeBody==0?bx:ax, planeBody==0?by:ay, planeBody==0?bz:az, -fnx, -fny, -fnz);
        double[] orx=planeBody==0?bx:ax, ory=planeBody==0?by:ay, orz=planeBody==0?bz:az;
        double ocx=planeBody==0?b0:a0, ocy=planeBody==0?b1:a1, ocz=planeBody==0?b2:a2;
        double ohx=planeBody==0?bhx:ahx, ohy=planeBody==0?bhy:ahy, ohz=planeBody==0?bhz:ahz;
        double[] ox=ox2, oy=oy2;
        double rectX=comp==0?phy:comp==1?phz:phx;
        double rectY=comp==0?phz:comp==1?phx:phy;
        if(planeFace>=3){double s=rectX;rectX=rectY;rectY=s;}
        for(int i=0;i<4;i++){
            localCorner(ohx,ohy,ohz,FACE[other][i],q);
            double wx=ocx+orx[0]*q[0]+orx[1]*q[1]+orx[2]*q[2];
            double wy=ocy+ory[0]*q[0]+ory[1]*q[1]+ory[2]*q[2];
            double wz=ocz+orz[0]*q[0]+orz[1]*q[1]+orz[2]*q[2];
            double lx=(wx-pcx)*prx[0]+(wy-pcy)*pry[0]+(wz-pcz)*prz[0];
            double ly=(wx-pcx)*prx[1]+(wy-pcy)*pry[1]+(wz-pcz)*prz[1];
            double lz=(wx-pcx)*prx[2]+(wy-pcy)*pry[2]+(wz-pcz)*prz[2];
            project(planeFace,lx,ly,lz,q);ox[i]=q[0];oy[i]=q[1];
        }
        for(int v=0;v<4;v++)inside[v]=true;
        for(int v=0;v<4;v++){
            rectCross[0][v]=oy[v]<=rectY; if(!rectCross[0][v])inside[v]=false;
            rectCross[1][v]=ox[v]>=-rectX; if(!rectCross[1][v])inside[v]=false;
            rectCross[2][v]=oy[v]>=-rectY; if(!rectCross[2][v])inside[v]=false;
            rectCross[3][v]=ox[v]<=rectX; if(!rectCross[3][v])inside[v]=false;
        }
        int found=0;
        pairOwner=1-planeBody;
        for(int v=3;v>=0;v--)if(inside[v]){if(pointPlane(planeBody, other, v, planeFace, ocx,ocy,ocz,orx,ory,orz,ohx,ohy,ohz, pcx,pcy,pcz,prx,pry,prz,phx,phy,phz))found++;}
        if(found==4)return;
        double[] rx=rect;rx[0]=rectX;rx[1]=rectY;rx[2]=-rectX;rx[3]=rectY;rx[4]=-rectX;rx[5]=-rectY;rx[6]=rectX;rx[7]=-rectY;
        for(int v=0;v<4;v++)rectIn[v]=true;
        for(int v=3;v>=0;v--){
            double dqx=ox[(v+3)%4]-ox[v], dqy=oy[(v+3)%4]-oy[v];
            for(int r=0;r<4;r++){
                double drx=rx[r*2]-ox[v], dry=rx[r*2+1]-oy[v];
                boolean left=dqx*dry-dqy*drx>=0;
                quadCross[v][r]=left; if(!left)rectIn[r]=false;
            }
        }
        boolean none=found==0;
        pairOwner=planeBody;
        for(int r=0;r<4;r++)if(rectIn[r]&&count<MAX){if(pointPlane(1-planeBody, planeFace, r, other, pcx,pcy,pcz,prx,pry,prz,phx,phy,phz, ocx,ocy,ocz,orx,ory,orz,ohx,ohy,ohz))found++;}
        if(none&&found==4)return;
        pairOwner=1-planeBody;
        for(int r=0;r<4&&count<MAX;r++)for(int v=3;v>=0&&count<MAX;v--){
            int v1=(v+3)%4;
            if(rectCross[r][v]!=rectCross[r][v1]&&quadCross[v][r]!=quadCross[v][(r+1)%4])
                edgePlane(v, v1, r, other, planeFace, rectX, rectY, ocx,ocy,ocz,orx,ory,orz,ohx,ohy,ohz, pcx,pcy,pcz,prx,pry,prz,phx,phy,phz);
        }
    }

    private boolean pointPlane(int pointBody, int pointFace, int pointId, int planeFace, double ocx,double ocy,double ocz,double[] orx,double[] ory,double[] orz,double ohx,double ohy,double ohz, double pcx,double pcy,double pcz,double[] prx,double[] pry,double[] prz,double phx,double phy,double phz){
        localCorner(ohx,ohy,ohz,FACE[pointFace][pointId],q);
        double x=ocx+orx[0]*q[0]+orx[1]*q[1]+orx[2]*q[2];
        double y=ocy+ory[0]*q[0]+ory[1]*q[1]+ory[2]*q[2];
        double z=ocz+orz[0]*q[0]+orz[1]*q[1]+orz[2]*q[2];
        int sign=planeFace<3?1:-1, comp=planeFace%3;
        double nxv=-prx[comp]*sign, nyv=-pry[comp]*sign, nzv=-prz[comp]*sign;
        localCorner(phx,phy,phz,FACE[planeFace][0],q);
        double ppx=pcx+prx[0]*q[0]+prx[1]*q[1]+prx[2]*q[2];
        double ppy=pcy+pry[0]*q[0]+pry[1]*q[1]+pry[2]*q[2];
        double ppz=pcz+prz[0]*q[0]+prz[1]*q[1]+prz[2]*q[2];
        double length=nxv*(ppx-x)+nyv*(ppy-y)+nzv*(ppz-z);
        if(length>=-KernelConstants.OVERLAP||length<-(depth+.05)||count>=MAX)return false;
        int p0=pointBody==0?pointId:planeFace, p1=pointBody==0?planeFace:pointId;
        add(POINT_PLANE, pointBody==0?pointId:planeFace, pointBody==0?planeFace:pointId, x,y,z, nxv,nyv,nzv, length);
        param0[count-1]=pointBody==0?pointId:pointId;
        param1[count-1]=planeFace;
        if(pointBody!=0){param0[count-1]=pointId;param1[count-1]=planeFace;}
        return true;
    }

    private void edgePlane(int v0, int v1, int rectEdge, int otherFace, int planeFace, double rectX, double rectY, double ocx,double ocy,double ocz,double[] orx,double[] ory,double[] orz,double ohx,double ohy,double ohz, double pcx,double pcy,double pcz,double[] prx,double[] pry,double[] prz,double phx,double phy,double phz){
        if(count>=MAX)return;
        double x0=ox2[v0], y0=oy2[v0], x1=ox2[v1], y1=oy2[v1], t;
        if(rectEdge==0||rectEdge==2){
            double dy=y1-y0; if(Math.abs(dy)<1e-12)return;
            t=((rectEdge==0?rectY:-rectY)-y0)/dy;
        } else {
            double dx=x1-x0; if(Math.abs(dx)<1e-12)return;
            t=((rectEdge==3?rectX:-rectX)-x0)/dx;
        }
        if(t<0||t>1)return;
        localCorner(ohx,ohy,ohz,FACE[otherFace][v0],q);
        double ax=ocx+orx[0]*q[0]+orx[1]*q[1]+orx[2]*q[2];
        double ay=ocy+ory[0]*q[0]+ory[1]*q[1]+ory[2]*q[2];
        double az=ocz+orz[0]*q[0]+orz[1]*q[1]+orz[2]*q[2];
        localCorner(ohx,ohy,ohz,FACE[otherFace][v1],q);
        double bx=ocx+orx[0]*q[0]+orx[1]*q[1]+orx[2]*q[2];
        double by=ocy+ory[0]*q[0]+ory[1]*q[1]+ory[2]*q[2];
        double bz=ocz+orz[0]*q[0]+orz[1]*q[1]+orz[2]*q[2];
        double x=ax+(bx-ax)*t, y=ay+(by-ay)*t, z=az+(bz-az)*t;
        int sign=planeFace<3?1:-1, comp=planeFace%3;
        double nxv=-prx[comp]*sign, nyv=-pry[comp]*sign, nzv=-prz[comp]*sign;
        localCorner(phx,phy,phz,FACE[planeFace][0],q);
        double ppx=pcx+prx[0]*q[0]+prx[1]*q[1]+prx[2]*q[2];
        double ppy=pcy+pry[0]*q[0]+pry[1]*q[1]+pry[2]*q[2];
        double ppz=pcz+prz[0]*q[0]+prz[1]*q[1]+prz[2]*q[2];
        double length=nxv*(ppx-x)+nyv*(ppy-y)+nzv*(ppz-z);
        if(length>=-KernelConstants.OVERLAP||length<-(depth+.05))return;
        add(EDGE_PLANE, otherFace*4+v0, planeFace*4+rectEdge, x,y,z, nxv,nyv,nzv, length);
    }

    private final double[] boxV=new double[24], boxN=new double[18], boxD=new double[6], boxC=new double[3];
    private double[] clipA=new double[96], clipB=new double[96];
    private final double[] keptX=new double[64], keptY=new double[64], keptZ=new double[64], keptS=new double[64];
    private final int[] keptF=new int[64];
    private int[] clipFA=new int[32], clipFB=new int[32];
    private static long rank(RigidBox body){RigidBox host=body.pieceOf==null?body:body.pieceOf;return ((long)host.id<<20)+(body.pieceOf==null?0:System.identityHashCode(body.hull)&0xfffff);}
    private ConvexShape shapeA, shapeB;
    private double[] va, na, da, ca, vb, nb, db, cb;

    private void load(RigidBox body, boolean first){
        ConvexShape s; double[] v, n, d, c;
        if(body.hull!=null){s=body.hull;v=body.hullV;n=body.hullN;d=body.hullD;c=body.hullC;}
        else{
            s=ConvexShape.BOX;double[] bv=first?boxV:boxScratchV, bn=first?boxN:boxScratchN, bd=first?boxD:boxScratchD, bc=first?boxC:boxScratchC;
            double hx=stud(body.halfExtents.x), hy=stud(body.halfExtents.y), hz=stud(body.halfExtents.z);
            double px0=stud(body.position.x), py0=stud(body.position.y), pz0=stud(body.position.z);
            var x=body.axes[0]; var y=body.axes[1]; var z=body.axes[2];
            for(int i=0;i<8;i++){double lx=s.v[i*3]*hx, ly=s.v[i*3+1]*hy, lz=s.v[i*3+2]*hz;bv[i*3]=px0+x.x*lx+y.x*ly+z.x*lz;bv[i*3+1]=py0+x.y*lx+y.y*ly+z.y*lz;bv[i*3+2]=pz0+x.z*lx+y.z*ly+z.z*lz;}
            for(int f=0;f<s.faceCount;f++){double lx=s.n[f*3], ly=s.n[f*3+1], lz=s.n[f*3+2];double wx=x.x*lx+y.x*ly+z.x*lz, wy=x.y*lx+y.y*ly+z.y*lz, wz=x.z*lx+y.z*ly+z.z*lz;bn[f*3]=wx;bn[f*3+1]=wy;bn[f*3+2]=wz;int p=s.face[f][0];bd[f]=wx*bv[p*3]+wy*bv[p*3+1]+wz*bv[p*3+2];}
            bc[0]=px0;bc[1]=py0;bc[2]=pz0;v=bv;n=bn;d=bd;c=bc;
        }
        if(first){shapeA=s;va=v;na=n;da=d;ca=c;}else{shapeB=s;vb=v;nb=n;db=d;cb=c;}
    }
    private final double[] boxScratchV=new double[24], boxScratchN=new double[18], boxScratchD=new double[6], boxScratchC=new double[3];

    private static double lowest(double[] v,int count,double x,double y,double z){double m=Double.POSITIVE_INFINITY;for(int i=0;i<count;i++){double s=x*v[i*3]+y*v[i*3+1]+z*v[i*3+2];if(s<m)m=s;}return m;}

    private int bestFaceA, bestFaceB, bestEdgeA, bestEdgeB;
    private double sepA, sepB, sepE, axisX, axisY, axisZ;
    double gap;

    private static final double SEAM=.04;
    private double[] faceSepA=new double[64], faceSepB=new double[64];
    private double leastA, leastB;

    private static int upright(double[] sep,double[] n,int count,double least){
        int pick=-1;double best=-1;
        for(int f=0;f<count;f++){if(sep[f]<least-SEAM)continue;double up=Math.abs(n[f*3+1]);if(pick<0||up>best+1e-6||up>best-1e-6&&sep[f]>sep[pick]){best=up;pick=f;}}
        return pick;
    }

    private boolean separated(){
        if(faceSepA.length<shapeA.faceCount)faceSepA=new double[shapeA.faceCount*2];
        if(faceSepB.length<shapeB.faceCount)faceSepB=new double[shapeB.faceCount*2];
        leastA=Double.NEGATIVE_INFINITY;
        for(int f=0;f<shapeA.faceCount;f++){double s=lowest(vb,shapeB.vertexCount,na[f*3],na[f*3+1],na[f*3+2])-da[f];if(s>0){gap=s;return true;}faceSepA[f]=s;if(s>leastA)leastA=s;}
        leastB=Double.NEGATIVE_INFINITY;
        for(int f=0;f<shapeB.faceCount;f++){double s=lowest(va,shapeA.vertexCount,nb[f*3],nb[f*3+1],nb[f*3+2])-db[f];if(s>0){gap=s;return true;}faceSepB[f]=s;if(s>leastB)leastB=s;}
        bestFaceA=upright(faceSepA,na,shapeA.faceCount,leastA);sepA=faceSepA[bestFaceA];
        bestFaceB=upright(faceSepB,nb,shapeB.faceCount,leastB);sepB=faceSepB[bestFaceB];
        sepE=Double.NEGATIVE_INFINITY;bestEdgeA=bestEdgeB=-1;
        for(int i=0;i<shapeA.edgeCount;i++){
            int fa0=shapeA.edgeFace[i*2], fa1=shapeA.edgeFace[i*2+1];
            double ax0=na[fa0*3], ay0=na[fa0*3+1], az0=na[fa0*3+2], ax1=na[fa1*3], ay1=na[fa1*3+1], az1=na[fa1*3+2];
            double bax=ay1*az0-az1*ay0, bay=az1*ax0-ax1*az0, baz=ax1*ay0-ay1*ax0;
            int a0=shapeA.edge[i*2], a1=shapeA.edge[i*2+1];
            double pax=va[a0*3], pay=va[a0*3+1], paz=va[a0*3+2];
            double eax=va[a1*3]-pax, eay=va[a1*3+1]-pay, eaz=va[a1*3+2]-paz;
            for(int j=0;j<shapeB.edgeCount;j++){
                int fb0=shapeB.edgeFace[j*2], fb1=shapeB.edgeFace[j*2+1];
                double cx0=-nb[fb0*3], cy0=-nb[fb0*3+1], cz0=-nb[fb0*3+2], cx1=-nb[fb1*3], cy1=-nb[fb1*3+1], cz1=-nb[fb1*3+2];
                double cba=cx0*bax+cy0*bay+cz0*baz, dba=cx1*bax+cy1*bay+cz1*baz;
                if(cba*dba>=0)continue;
                double dcx=cy1*cz0-cz1*cy0, dcy=cz1*cx0-cx1*cz0, dcz=cx1*cy0-cy1*cx0;
                double adc=ax0*dcx+ay0*dcy+az0*dcz, bdc=ax1*dcx+ay1*dcy+az1*dcz;
                if(adc*bdc>=0||cba*bdc<=0)continue;
                int b0=shapeB.edge[j*2], b1=shapeB.edge[j*2+1];
                double ebx=vb[b1*3]-vb[b0*3], eby=vb[b1*3+1]-vb[b0*3+1], ebz=vb[b1*3+2]-vb[b0*3+2];
                double nx0=eay*ebz-eaz*eby, ny0=eaz*ebx-eax*ebz, nz0=eax*eby-eay*ebx;
                double len=Math.sqrt(nx0*nx0+ny0*ny0+nz0*nz0);
                double scale=Math.sqrt((eax*eax+eay*eay+eaz*eaz)*(ebx*ebx+eby*eby+ebz*ebz));
                if(len<scale*1e-4)continue;
                nx0/=len;ny0/=len;nz0/=len;
                if(nx0*(pax-ca[0])+ny0*(pay-ca[1])+nz0*(paz-ca[2])<0){nx0=-nx0;ny0=-ny0;nz0=-nz0;}
                double s=nx0*(vb[b0*3]-pax)+ny0*(vb[b0*3+1]-pay)+nz0*(vb[b0*3+2]-paz);
                if(s>0){gap=s;return true;}
                if(s>sepE){sepE=s;bestEdgeA=i;bestEdgeB=j;axisX=nx0;axisY=ny0;axisZ=nz0;}
            }
        }
        return false;
    }

    boolean hullOverlaps(RigidBox a, RigidBox b){load(a,true);load(b,false);return !separated();}

    void hull(RigidBox a, RigidBox b){
        count=0;hit=false;feature0=feature1=-1;witness=axis=0;
        load(a,true);load(b,false);
        if(separated())return;
        double faceBest=Math.max(leastA,leastB), facePick=Math.max(sepA,sepB);
        if(bestEdgeA>=0&&sepE>faceBest*.95+.005&&(facePick>=faceBest||sepE>facePick+SEAM)){
            int a0=shapeA.edge[bestEdgeA*2], a1=shapeA.edge[bestEdgeA*2+1], b0=shapeB.edge[bestEdgeB*2], b1=shapeB.edge[bestEdgeB*2+1];
            double pax=va[a0*3], pay=va[a0*3+1], paz=va[a0*3+2], uax=va[a1*3]-pax, uay=va[a1*3+1]-pay, uaz=va[a1*3+2]-paz;
            double pbx=vb[b0*3], pby=vb[b0*3+1], pbz=vb[b0*3+2], ubx=vb[b1*3]-pbx, uby=vb[b1*3+1]-pby, ubz=vb[b1*3+2]-pbz;
            double rx=pax-pbx, ry=pay-pby, rz=paz-pbz;
            double aa=uax*uax+uay*uay+uaz*uaz, bb=ubx*ubx+uby*uby+ubz*ubz, ab=uax*ubx+uay*uby+uaz*ubz, ar=uax*rx+uay*ry+uaz*rz, br=ubx*rx+uby*ry+ubz*rz;
            double den=aa*bb-ab*ab;
            double s=den>1e-12?Math.clamp((ab*br-bb*ar)/den,0,1):0;
            double t=bb>1e-12?Math.clamp((ab*s+br)/bb,0,1):0;
            s=aa>1e-12?Math.clamp((ab*t-ar)/aa,0,1):0;
            double qx=pax+uax*s, qy=pay+uay*s, qz=paz+uaz*s, wx=pbx+ubx*t, wy=pby+uby*t, wz=pbz+ubz*t;
            if(sepE<0){pairOwner=0;add(EDGE,bestEdgeA,bestEdgeB,(qx+wx)*.5,(qy+wy)*.5,(qz+wz)*.5,axisX,axisY,axisZ,sepE);}
            hit=count>0;
            return;
        }
        boolean refA;
        double upA=Math.abs(na[bestFaceA*3+1]), upB=Math.abs(nb[bestFaceB*3+1]);
        if(Math.abs(sepA-sepB)<=Math.max(Math.abs(sepA),Math.abs(sepB))*.02+.001&&Math.abs(upA-upB)<1e-3)refA=rank(a)<=rank(b);
        else if(Math.abs(sepA-sepB)<=SEAM&&Math.abs(upA-upB)>=1e-3)refA=upA>upB;
        else refA=sepA>sepB;
        ConvexShape rs=refA?shapeA:shapeB, is=refA?shapeB:shapeA;
        double[] rv=refA?va:vb, rn=refA?na:nb, rd=refA?da:db, iv=refA?vb:va, in=refA?nb:na;
        int rf=refA?bestFaceA:bestFaceB;
        double nx0=rn[rf*3], ny0=rn[rf*3+1], nz0=rn[rf*3+2];
        int incident=0;double low=Double.POSITIVE_INFINITY;
        for(int f=0;f<is.faceCount;f++){double dot=in[f*3]*nx0+in[f*3+1]*ny0+in[f*3+2]*nz0;if(dot<low){low=dot;incident=f;}}
        int[] poly=is.face[incident];
        int m=poly.length;
        if(clipA.length<(m+rs.face[rf].length)*3*2){clipA=new double[(m+rs.face[rf].length)*6];clipB=new double[clipA.length];}
        if(clipFA.length<clipA.length/3){clipFA=new int[clipA.length/3];clipFB=new int[clipA.length/3];}
        double[] cur=clipA, next=clipB;
        int[] curF=clipFA, nextF=clipFB;
        for(int i=0;i<m;i++){cur[i*3]=iv[poly[i]*3];cur[i*3+1]=iv[poly[i]*3+1];cur[i*3+2]=iv[poly[i]*3+2];curF[i]=poly[i];}
        int[] ref=rs.face[rf];
        for(int e=0;e<ref.length&&m>0;e++){
            int r0=ref[e], r1=ref[(e+1)%ref.length];
            double ex=rv[r1*3]-rv[r0*3], ey=rv[r1*3+1]-rv[r0*3+1], ez=rv[r1*3+2]-rv[r0*3+2];
            double sx=ey*nz0-ez*ny0, sy=ez*nx0-ex*nz0, sz=ex*ny0-ey*nx0;
            double limit=sx*rv[r0*3]+sy*rv[r0*3+1]+sz*rv[r0*3+2];
            int k=0;
            for(int i=0;i<m;i++){
                int j=(i+1)%m;
                double di=sx*cur[i*3]+sy*cur[i*3+1]+sz*cur[i*3+2]-limit, dj=sx*cur[j*3]+sy*cur[j*3+1]+sz*cur[j*3+2]-limit;
                if(di<=0){next[k*3]=cur[i*3];next[k*3+1]=cur[i*3+1];next[k*3+2]=cur[i*3+2];nextF[k]=curF[i];k++;}
                if((di<=0)!=(dj<=0)){double t=di/(di-dj);next[k*3]=cur[i*3]+(cur[j*3]-cur[i*3])*t;next[k*3+1]=cur[i*3+1]+(cur[j*3+1]-cur[i*3+1])*t;next[k*3+2]=cur[i*3+2]+(cur[j*3+2]-cur[i*3+2])*t;int lo=Math.min(curF[i],curF[j]),hi=Math.max(curF[i],curF[j]);nextF[k]=(((lo*31+hi)*131+e)&0x3fffffff)|0x40000000;k++;}
            }
            double[] swap=cur;cur=next;next=swap;m=k;
            int[] swapF=curF;curF=nextF;nextF=swapF;
        }
        int kept=0;
        for(int i=0;i<m&&kept<keptX.length;i++){
            double s=nx0*cur[i*3]+ny0*cur[i*3+1]+nz0*cur[i*3+2]-rd[rf];
            if(s<0){keptX[kept]=cur[i*3];keptY[kept]=cur[i*3+1];keptZ[kept]=cur[i*3+2];keptS[kept]=s;keptF[kept]=curF[i];kept++;}
        }
        if(kept==0)return;
        pairOwner=refA?1:0;
        int base=rf<<12|incident;
        if(kept<=MAX){for(int i=0;i<kept;i++)add(POINT_PLANE,base,keptF[i],keptX[i],keptY[i],keptZ[i],-nx0,-ny0,-nz0,keptS[i]);hit=true;return;}
        boolean[] used=new boolean[kept];
        int first=0;for(int i=1;i<kept;i++)if(keptS[i]<keptS[first])first=i;
        used[first]=true;add(POINT_PLANE,base,keptF[first],keptX[first],keptY[first],keptZ[first],-nx0,-ny0,-nz0,keptS[first]);
        while(count<MAX){
            int pick=-1;double far=-1;
            for(int i=0;i<kept;i++){if(used[i])continue;double near=Double.POSITIVE_INFINITY;for(int j=0;j<kept;j++)if(used[j]){double dx=keptX[i]-keptX[j],dy=keptY[i]-keptY[j],dz=keptZ[i]-keptZ[j];near=Math.min(near,dx*dx+dy*dy+dz*dz);}if(near>far){far=near;pick=i;}}
            if(pick<0)break;
            used[pick]=true;add(POINT_PLANE,base,keptF[pick],keptX[pick],keptY[pick],keptZ[pick],-nx0,-ny0,-nz0,keptS[pick]);
        }
        hit=true;
    }

    private void add(int type,int p0,int p1,double x,double y,double z,double nxv,double nyv,double nzv,double length){
        if(count>=MAX)return;
        int i=count++;
        kind[i]=type;param0[i]=p0;param1[i]=p1;owner[i]=pairOwner;px[i]=x;py[i]=y;pz[i]=z;nx[i]=nxv;ny[i]=nyv;nz[i]=nzv;sep[i]=length;
    }

    private static int lastFeature(int f0,int f1,int base){return base==0?f0:f1;}
    private static double stud(double blocks){return blocks/KernelConstants.STUD;}

    private static void pose(RigidBox box, double[] x, double[] y, double[] z){
        x[0]=box.axes[0].x;x[1]=box.axes[1].x;x[2]=box.axes[2].x;
        y[0]=box.axes[0].y;y[1]=box.axes[1].y;y[2]=box.axes[2].y;
        z[0]=box.axes[0].z;z[1]=box.axes[1].z;z[2]=box.axes[2].z;
    }

    private static void localCorner(double hx,double hy,double hz,int id,double[] out){out[0]=SX[id]*hx;out[1]=SY[id]*hy;out[2]=SZ[id]*hz;}

    private static void project(int face,double x,double y,double z,double[] out){
        switch(face){
            case 0-> {out[0]=y;out[1]=z;}
            case 1-> {out[0]=z;out[1]=x;}
            case 2-> {out[0]=x;out[1]=y;}
            case 3-> {out[0]=z;out[1]=y;}
            case 4-> {out[0]=x;out[1]=z;}
            default-> {out[0]=y;out[1]=x;}
        }
    }

    private static int closestFace(double[] x,double[] y,double[] z,double nx,double ny,double nz){
        int best=0;double dot=-Double.MAX_VALUE;
        for(int face=0;face<6;face++){
            int sign=face<3?1:-1, comp=face%3;
            double d=(x[comp]*nx+y[comp]*ny+z[comp]*nz)*sign;
            if(d>dot){dot=d;best=face;}
        }
        return best;
    }

    private static int closestEdge(double[] x,double[] y,double[] z,int normal,double cx,double cy,double cz){
        double lx=cx*x[0]+cy*y[0]+cz*z[0], ly=cx*x[1]+cy*y[1]+cz*z[1], lz=cx*x[2]+cy*y[2]+cz*z[2];
        double u,v;
        if(normal==0){u=ly;v=lz;} else if(normal==1){u=lz;v=lx;} else {u=lx;v=ly;}
        if(v>0)return u>0?normal*4:normal*4+1;
        return u>0?normal*4+3:normal*4+2;
    }

    private static void pointOn(RigidBox box,double px,double py,double pz,double hx,double hy,double hz,double[] x,double[] y,double[] z,int edge,double[] out){
        int face=edge/4, vert=edge%4;
        localCorner(hx,hy,hz,FACE[face][vert],out);
        double lx=out[0], ly=out[1], lz=out[2];
        out[0]=px+x[0]*lx+x[1]*ly+x[2]*lz;
        out[1]=py+y[0]*lx+y[1]*ly+y[2]*lz;
        out[2]=pz+z[0]*lx+z[1]*ly+z[2]*lz;
    }

    private static void dir(double[] x,double[] y,double[] z,int edge,double[] out){
        int normal=(edge/4)+(3*(edge%2));
        if(edge>12)normal=(normal+3)%6;
        int sign=normal<3?1:-1, comp=normal%3;
        out[0]=x[comp]*sign;out[1]=y[comp]*sign;out[2]=z[comp]*sign;
    }
}
