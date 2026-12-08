package com.roblocraft.client.fx;

public final class G3dRandom {
    static final int N=624,M=397,R=31,U=11,S=7,T=15,L=18,A=0x9908B0DF,B=0x9D2C5680,C=0xEFC60000;
    public static final G3dRandom SHARED=new G3dRandom();
    private final int[] state=new int[N];
    private int index;
    public G3dRandom(){this(0xF018A4D2);}
    public G3dRandom(int seed){seed(seed);}
    public void seed(int seed){
        int x=1812433253;
        state[0]=seed;
        for(index=1;index<N;++index){int prev=state[index-1];state[index]=x*(prev^(prev>>>30))+index;}
    }
    static void reseed(){SHARED.seed(0xF018A4D2);}
    public int bits(){
        int local=index;
        if(Integer.compareUnsigned(local,N)>=0){generate();local=0;}
        ++index;
        int r=state[local];
        r^=r>>>U;
        r^=(r<<S)&B;
        r^=(r<<T)&C;
        r^=r>>>L;
        return r;
    }
    private void generate(){
        int lower=(1<<R)-1,upper=0xFFFFFFFF<<R;
        for(int i=0;i<N-M;++i){int x=(state[i]&upper)|(state[i+1]&lower);state[i]=state[i+M]^(x>>>1)^((x&1)!=0?A:0);}
        for(int i=N-M+1;i<N-1;++i){int x=(state[i]&upper)|(state[i+1]&lower);state[i]=state[i+(M-N)]^(x>>>1)^((x&1)!=0?A:0);}
        int y=(state[N-1]&upper)|(state[0]&lower);
        state[N-1]=state[M-1]^(y>>>1)^((y&1)!=0?A:0);
        index=0;
    }
    public float uniform(float low,float high){
        return low+(high-low)*((float)(bits()&0xFFFFFFFFL)/(float)0xFFFFFFFFL);
    }
}
