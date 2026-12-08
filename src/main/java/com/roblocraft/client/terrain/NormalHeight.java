package com.roblocraft.client.terrain;

public final class NormalHeight {
    private static final double MIN_Z=.3;

    private NormalHeight(){}

    public static byte[] fromNormals(int[] normals,int size){
        int count=size*size;
        double[] xr=new double[count],xi=new double[count],yr=new double[count],yi=new double[count];
        for(int i=0;i<count;i++){
            double x=(normals[i]>>8&255)/127.5-1,y=(normals[i]&255)/127.5-1;
            double z=Math.max(Math.sqrt(Math.max(1-x*x-y*y,0)),MIN_Z);
            xr[i]=-x/z;
            yr[i]=y/z;
        }
        transform(xr,xi,size,false);
        transform(yr,yi,size,false);
        double[] hr=new double[count],hi=new double[count];
        for(int row=0;row<size;row++){
            double fy=frequency(row,size);
            for(int column=0;column<size;column++){
                double fx=frequency(column,size),power=fx*fx+fy*fy;
                if(power==0)continue;
                int i=row*size+column;
                double scale=2*Math.PI*power;
                hr[i]=(fx*xi[i]+fy*yi[i])/scale;
                hi[i]=-(fx*xr[i]+fy*yr[i])/scale;
            }
        }
        transform(hr,hi,size,true);
        double low=Double.POSITIVE_INFINITY,high=Double.NEGATIVE_INFINITY;
        for(double value:hr){low=Math.min(low,value);high=Math.max(high,value);}
        byte[] out=new byte[count];
        double range=high-low;
        for(int i=0;i<count;i++)out[i]=(byte)(range<=1e-9?128:Math.round((hr[i]-low)/range*255));
        return out;
    }

    private static double frequency(int index,int size){
        return (index<size/2?index:index-size)/(double)size;
    }

    private static void transform(double[] re,double[] im,int size,boolean inverse){
        double[] lineRe=new double[size],lineIm=new double[size];
        for(int row=0;row<size;row++){
            System.arraycopy(re,row*size,lineRe,0,size);
            System.arraycopy(im,row*size,lineIm,0,size);
            line(lineRe,lineIm,inverse);
            System.arraycopy(lineRe,0,re,row*size,size);
            System.arraycopy(lineIm,0,im,row*size,size);
        }
        for(int column=0;column<size;column++){
            for(int row=0;row<size;row++){lineRe[row]=re[row*size+column];lineIm[row]=im[row*size+column];}
            line(lineRe,lineIm,inverse);
            for(int row=0;row<size;row++){re[row*size+column]=lineRe[row];im[row*size+column]=lineIm[row];}
        }
    }

    private static void line(double[] re,double[] im,boolean inverse){
        int n=re.length;
        for(int i=1,j=0;i<n;i++){
            int bit=n>>1;
            for(;(j&bit)!=0;bit>>=1)j^=bit;
            j^=bit;
            if(i<j){double t=re[i];re[i]=re[j];re[j]=t;t=im[i];im[i]=im[j];im[j]=t;}
        }
        for(int span=2;span<=n;span<<=1){
            double angle=(inverse?2:-2)*Math.PI/span,stepRe=Math.cos(angle),stepIm=Math.sin(angle);
            for(int start=0;start<n;start+=span){
                double wr=1,wi=0;
                for(int k=0;k<span/2;k++){
                    int a=start+k,b=a+span/2;
                    double tr=re[b]*wr-im[b]*wi,ti=re[b]*wi+im[b]*wr;
                    re[b]=re[a]-tr;im[b]=im[a]-ti;
                    re[a]+=tr;im[a]+=ti;
                    double next=wr*stepRe-wi*stepIm;
                    wi=wr*stepIm+wi*stepRe;
                    wr=next;
                }
            }
        }
        if(inverse)for(int i=0;i<n;i++){re[i]/=n;im[i]/=n;}
    }
}
