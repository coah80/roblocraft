package com.roblocraft.roblox;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

final class HsrData {
    private static final int HIDE_VERTICES=1,SYMMETRY_PERCENT=10,TRIANGLE_LISTS=0x11,CLUSTERS=0x12,WIDE=0x14;
    final int cageVertices;
    private final int version;private final byte[] bits;private final int[] start,count,indices,clusterFace;private final short[] cluster;private final float[][] boxes;

    private HsrData(int version,int cageVertices,byte[] bits,int[] start,int[] count,int[] indices,short[] cluster,float[][] boxes,int[] clusterFace){
        this.version=version;this.cageVertices=cageVertices;this.bits=bits;this.start=start;this.count=count;this.indices=indices;this.cluster=cluster;this.boxes=boxes;this.clusterFace=clusterFace;
    }

    static HsrData parse(byte[] asset) throws IOException {
        for(var node:RbxModel.all(RbxModel.parse(asset)))if(node.className.equals("HiddenSurfaceRemovalAsset")&&node.properties.get("HSRData") instanceof String text)return read(text.getBytes(StandardCharsets.ISO_8859_1));
        throw new IOException("asset has no HSRData");
    }

    static HsrData read(byte[] data) throws IOException {
        try{
            var in=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            int version=in.get()&255;if(version<7||version==0x13)throw new IOException("unsupported HSR version "+version);
            int vertices=in.getInt(),faces=in.getInt(),total=in.getInt(),clusters=version>=CLUSTERS?in.getInt():0;
            if(vertices<0||faces<0||total<0||clusters<0||vertices/8L+faces*4L+total*2L+clusters*26L>data.length)throw new IOException("corrupt HSR sizes");
            byte[] bits=new byte[(vertices+7)/8];in.get(bits);
            int[] start=new int[faces],count=new int[faces];
            for(int f=0;f<faces;f++){
                if(version<9||version>=WIDE){start[f]=in.getInt();count[f]=in.getInt();}else{start[f]=in.getShort()&0xffff;count[f]=in.getShort()&0xffff;}
                if(start[f]<0||count[f]<0||(long)start[f]+count[f]>total)throw new IOException("corrupt HSR face table");
            }
            int[] indices=new int[total];for(int i=0;i<total;i++)indices[i]=version<9?in.getInt():in.getShort()&0xffff;
            short[] cluster=new short[faces];float[][] boxes=new float[clusters][6];int[] clusterFace=new int[clusters];Arrays.fill(cluster,(short)-1);
            if(version>=CLUSTERS){
                for(int f=0;f<faces;f++){cluster[f]=in.getShort();if(cluster[f]>=clusters)throw new IOException("corrupt HSR clusters");}
                for(var box:boxes)for(int j=0;j<6;j++)box[j]=in.getFloat();
                for(int c=0;c<clusters;c++){clusterFace[c]=version<WIDE?in.getShort()&0xffff:in.getInt();if(clusterFace[c]<0||clusterFace[c]>=faces)throw new IOException("corrupt HSR clusters");}
            }
            return new HsrData(version,vertices,bits,start,count,indices,cluster,boxes,clusterFace);
        }catch(BufferUnderflowException e){throw new IOException("truncated HSR data",e);}
    }

    int faces(){return start.length;}
    boolean visible(int vertex){return (bits[vertex>>>3]>>(vertex&7)&1)!=0;}

    boolean[] visibleFaces(boolean[] shown,int[] cageToBase){
        boolean[] out=new boolean[start.length],clusterShown=new boolean[boxes.length];int[] pair=pairs();
        for(int c=0;c<boxes.length;c++)clusterShown[c]=faceShown(clusterFace[c],shown,cageToBase);
        for(int f=0;f<out.length;f++){int c=cluster[f];out[f]=c>=0&&(clusterShown[c]||pair[c]>=0&&clusterShown[pair[c]])||faceShown(f,shown,cageToBase);}
        return out;
    }
    private boolean faceShown(int face,boolean[] shown,int[] map){
        int first=start[face],n=count[face];
        if(version<TRIANGLE_LISTS){
            for(int i=0;i<n;i++){int k=base(indices[first+i],map,shown.length);if(k<0||shown[k])return true;}
            return false;
        }
        for(int i=0;i+2<n;i+=3){
            int hidden=0;
            for(int j=0;j<3;j++){int k=base(indices[first+i+j],map,shown.length);if(k<0){hidden=0;break;}if(!shown[k])hidden++;}
            if(hidden<HIDE_VERTICES)return true;
        }
        return false;
    }
    private static int base(int vertex,int[] map,int size){if(vertex>=map.length)return -1;int k=map[vertex];return k>=size?-1:k;}
    private int[] pairs(){
        int[] pair=new int[boxes.length];Arrays.fill(pair,-1);
        for(int i=0;i<boxes.length;i++){
            if(pair[i]!=-1)continue;
            var a=boxes[i];float dx=a[3]-a[0],dy=a[4]-a[1],dz=a[5]-a[2],area=dx*dy+dy*dz+dx*dz;
            for(int j=0;j<i;j++){
                var b=boxes[j];float x0=a[0]+b[3],y0=a[1]-b[1],z0=a[2]-b[2],x1=a[3]+b[0],y1=a[4]-b[4],z1=a[5]-b[5];
                if((x0*x0+y0*y0+z0*z0+x1*x1+y1*y1+z1*z1)/(area+area)<SYMMETRY_PERCENT/100f){pair[i]=j;pair[j]=i;break;}
            }
        }
        return pair;
    }
}
