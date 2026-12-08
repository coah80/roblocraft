package com.roblocraft.physics;

import java.util.Arrays;

final class PersistentPartGrid {
    private int[] heads,awake;
    private int[] bodyHead=new int[16],ranges=new int[16*7];
    private boolean[] moving=new boolean[16];
    private int[] body=new int[256],next=new int[256],previous=new int[256],bodyNext=new int[256],bucket=new int[256];
    private int nodes,free=-1;
    private long revision=Long.MIN_VALUE;

    boolean begin(int count,long version){
        if(heads==null){heads=new int[KernelConstants.BUCKETS*KernelConstants.HASH_LEVELS];awake=new int[heads.length];}
        if(bodyHead.length<count){int n=Math.max(count,bodyHead.length*2);bodyHead=Arrays.copyOf(bodyHead,n);ranges=Arrays.copyOf(ranges,n*7);moving=Arrays.copyOf(moving,n);revision=Long.MIN_VALUE;}
        if(revision==version)return false;
        Arrays.fill(heads,-1);Arrays.fill(awake,0);Arrays.fill(bodyHead,-1);Arrays.fill(ranges,Integer.MIN_VALUE);nodes=0;free=-1;revision=version;
        return true;
    }
    void remove(int index){
        int node=bodyHead[index];
        while(node>=0){
            int following=bodyNext[node],b=bucket[node],before=previous[node],after=next[node];
            if(before>=0)next[before]=after;else heads[b]=after;
            if(after>=0)previous[after]=before;
            if(moving[index])awake[b]--;
            next[node]=free;free=node;node=following;
        }
        bodyHead[index]=-1;ranges[index*7]=Integer.MIN_VALUE;
    }
    void update(int index,int level,int x0,int y0,int z0,int x1,int y1,int z1,boolean moves){
        int r=index*7;
        if(ranges[r]==level&&ranges[r+1]==x0&&ranges[r+2]==y0&&ranges[r+3]==z0&&ranges[r+4]==x1&&ranges[r+5]==y1&&ranges[r+6]==z1){
            if(moves!=moving[index]){for(int n=bodyHead[index];n>=0;n=bodyNext[n])awake[bucket[n]]+=moves?1:-1;moving[index]=moves;}
            return;
        }
        remove(index);moving[index]=moves;
        ranges[r]=level;ranges[r+1]=x0;ranges[r+2]=y0;ranges[r+3]=z0;ranges[r+4]=x1;ranges[r+5]=y1;ranges[r+6]=z1;
        int cells=0;
        for(int x=x0;x<=x1&&cells<KernelConstants.MAX_CELLS;x++)for(int y=y0;y<=y1&&cells<KernelConstants.MAX_CELLS;y++)for(int z=z0;z<=z1&&cells<KernelConstants.MAX_CELLS;z++){
            int b=level*KernelConstants.BUCKETS+KernelConstants.hash(x,y,z),node;
            if(free>=0){node=free;free=next[node];}else{node=nodes++;if(node==body.length){int n=body.length*2;body=Arrays.copyOf(body,n);next=Arrays.copyOf(next,n);previous=Arrays.copyOf(previous,n);bodyNext=Arrays.copyOf(bodyNext,n);bucket=Arrays.copyOf(bucket,n);}}
            body[node]=index;bucket[node]=b;bodyNext[node]=bodyHead[index];bodyHead[index]=node;
            int before=-1,after=heads[b];
            while(after>=0&&body[after]>index){before=after;after=next[after];}
            previous[node]=before;next[node]=after;
            if(before>=0)next[before]=node;else heads[b]=node;
            if(after>=0)previous[after]=node;
            if(moves)awake[b]++;
            cells++;
        }
    }
    int head(int bucket){return heads[bucket];}
    boolean contains(int index){return bodyHead[index]>=0;}
    int next(int node){return next[node];}
    int body(int node){return body[node];}
    boolean awake(int bucket){return awake[bucket]>0;}
}
