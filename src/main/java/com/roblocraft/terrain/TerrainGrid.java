package com.roblocraft.terrain;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

public final class TerrainGrid {
    public static final int SIZE=32,VOLUME=SIZE*SIZE*SIZE,SHIFT=5,LOCAL=SIZE-1;
    public static final TerrainGrid CLIENT=new TerrainGrid();
    private static final int MESSAGE_RAW=800_000,MAX_INFLATED=64<<20;

    public static final class Chunk {
        public final int cx,cy,cz;
        byte[] material,occupancy,water;
        int uniformMaterial,uniformOccupancy;
        public volatile int version;
        Chunk(int cx,int cy,int cz){this.cx=cx;this.cy=cy;this.cz=cz;}
        public int material(int i){return material==null?uniformMaterial:material[i]&255;}
        public int occupancy(int i){return occupancy==null?uniformOccupancy:occupancy[i]&255;}
        public int water(int i){return water==null?0:water[i]&255;}
        public boolean hasWater(){return water!=null;}
        void put(int i,int m,int o,int w){
            if(material==null){
                if(m==uniformMaterial&&o==uniformOccupancy&&w==0&&water==null)return;
                material=new byte[VOLUME];occupancy=new byte[VOLUME];
                if(uniformMaterial!=0)Arrays.fill(material,(byte)uniformMaterial);
                if(uniformOccupancy!=0)Arrays.fill(occupancy,(byte)uniformOccupancy);
            }
            material[i]=(byte)m;occupancy[i]=(byte)o;
            if(w!=0&&water==null)water=new byte[VOLUME];
            if(water!=null)water[i]=(byte)w;
        }
        void compact(){
            if(water!=null){
                boolean none=true;
                for(byte b:water)if(b!=0){none=false;break;}
                if(none)water=null;
            }
            if(material==null)return;
            byte m=material[0],o=occupancy[0];
            for(int i=1;i<VOLUME;i++)if(material[i]!=m||occupancy[i]!=o)return;
            uniformMaterial=m&255;uniformOccupancy=o&255;material=null;occupancy=null;
        }
        boolean empty(){return material==null&&uniformMaterial==0&&water==null;}
    }

    private final ConcurrentHashMap<Long,Chunk> chunks=new ConcurrentHashMap<>();
    private final Set<Long> dirty=ConcurrentHashMap.newKeySet(),changed=ConcurrentHashMap.newKeySet();
    private volatile int minCy=Integer.MAX_VALUE,maxCy=Integer.MIN_VALUE;
    private volatile int version;
    private volatile long materials;

    public static long key(int cx,int cy,int cz){return ((long)(cx&0x1FFFFF)<<42)|((long)(cz&0x1FFFFF)<<21)|(cy&0x1FFFFF);}
    public static int keyX(long key){return (int)(key<<1>>43);}
    public static int keyZ(long key){return (int)(key<<22>>43);}
    public static int keyY(long key){return (int)(key<<43>>43);}
    public static int cell(int x,int y,int z){return (x&LOCAL)|(z&LOCAL)<<SHIFT|(y&LOCAL)<<SHIFT*2;}

    public boolean any(){return !chunks.isEmpty();}
    public int version(){return version;}
    public long materials(){return materials;}
    public Collection<Chunk> chunks(){return chunks.values();}
    public Chunk chunk(int cx,int cy,int cz){return chunks.get(key(cx,cy,cz));}
    public int chunkVersion(int cx,int cy,int cz){Chunk c=chunk(cx,cy,cz);return c==null?0:c.version;}
    public int minCy(){return minCy;}
    public int maxCy(){return maxCy;}
    private void span(int cy){if(cy<minCy)minCy=cy;if(cy>maxCy)maxCy=cy;}

    public int material(int x,int y,int z){Chunk c=chunk(x>>SHIFT,y>>SHIFT,z>>SHIFT);return c==null?0:c.material(cell(x,y,z));}
    public int occupancy(int x,int y,int z){Chunk c=chunk(x>>SHIFT,y>>SHIFT,z>>SHIFT);return c==null?0:c.occupancy(cell(x,y,z));}
    public int water(int x,int y,int z){Chunk c=chunk(x>>SHIFT,y>>SHIFT,z>>SHIFT);return c==null?0:c.water(cell(x,y,z));}

    public void set(int x,int y,int z,int material,int occupancy,int water){
        if(material==0||occupancy==0){material=0;occupancy=0;}
        if(material==1&&water==0){water=occupancy;material=0;occupancy=0;}
        int cx=x>>SHIFT,cy=y>>SHIFT,cz=z>>SHIFT;
        long key=key(cx,cy,cz);
        Chunk c=chunks.get(key);
        if(c==null){
            if(material==0&&water==0)return;
            c=new Chunk(cx,cy,cz);
            chunks.put(key,c);
            span(cy);
        }
        int i=cell(x,y,z);
        if(c.material(i)==material&&c.occupancy(i)==occupancy&&c.water(i)==water)return;
        c.put(i,material,occupancy,water);
        c.version=++version;
        if(material!=0&&(materials>>material&1)==0)materials|=1L<<material;
        dirty.add(key);
        changed.add(key);
    }

    public void clear(){
        for(Long key:chunks.keySet()){dirty.add(key);changed.add(key);}
        for(Chunk c:chunks.values()){c.material=null;c.occupancy=null;c.water=null;c.uniformMaterial=0;c.uniformOccupancy=0;c.version=++version;}
    }

    public void reset(){chunks.clear();dirty.clear();changed.clear();materials=0;minCy=Integer.MAX_VALUE;maxCy=Integer.MIN_VALUE;version++;}

    public boolean hasDirty(){return !dirty.isEmpty();}

    public long[] drainDirty(){
        ArrayList<Long> list=new ArrayList<>(dirty.size());
        for(Long key:dirty){dirty.remove(key);list.add(key);}
        long[] out=new long[list.size()];
        for(int i=0;i<out.length;i++)out[i]=list.get(i);
        return out;
    }

    public long[] drainChanged(){
        ArrayList<Long> list=new ArrayList<>(changed.size());
        for(Long key:changed){changed.remove(key);list.add(key);}
        long[] out=new long[list.size()];
        for(int i=0;i<out.length;i++)out[i]=list.get(i);
        return out;
    }

    public boolean window(int x0,int y0,int z0,int n,byte[] material,byte[] occupancy,byte[] water){
        Arrays.fill(material,(byte)0);Arrays.fill(occupancy,(byte)0);Arrays.fill(water,(byte)0);
        boolean any=false;
        int n2=n*n;
        for(int cy=y0>>SHIFT;cy<=(y0+n-1)>>SHIFT;cy++)for(int cz=z0>>SHIFT;cz<=(z0+n-1)>>SHIFT;cz++)for(int cx=x0>>SHIFT;cx<=(x0+n-1)>>SHIFT;cx++){
            Chunk c=chunk(cx,cy,cz);
            if(c==null)continue;
            byte[] m=c.material,o=c.occupancy,w=c.water;
            int um=c.uniformMaterial,uo=c.uniformOccupancy;
            if(m==null&&um==0&&w==null)continue;
            any=true;
            int lx0=Math.max(x0,cx<<SHIFT),lx1=Math.min(x0+n,(cx+1)<<SHIFT),span=lx1-lx0;
            for(int y=Math.max(y0,cy<<SHIFT);y<Math.min(y0+n,(cy+1)<<SHIFT);y++)for(int z=Math.max(z0,cz<<SHIFT);z<Math.min(z0+n,(cz+1)<<SHIFT);z++){
                int out=lx0-x0+(z-z0)*n+(y-y0)*n2,in=cell(lx0,y,z);
                if(m!=null&&o!=null){System.arraycopy(m,in,material,out,span);System.arraycopy(o,in,occupancy,out,span);}
                else if(um!=0){Arrays.fill(material,out,out+span,(byte)um);Arrays.fill(occupancy,out,out+span,(byte)uo);}
                if(w!=null)System.arraycopy(w,in,water,out,span);
            }
        }
        return any;
    }

    public List<byte[]> encode(long[] keys){
        ArrayList<byte[]> messages=new ArrayList<>();
        ByteArrayOutputStream raw=new ByteArrayOutputStream(1<<16);
        DataOutputStream out=new DataOutputStream(raw);
        try{
            for(long key:keys){
                Chunk c=chunks.get(key);
                if(c==null)continue;
                c.compact();
                record(c,out);
                if(c.empty())chunks.remove(key);
                if(raw.size()>=MESSAGE_RAW){out.flush();messages.add(deflate(raw.toByteArray()));raw.reset();}
            }
            out.flush();
            if(raw.size()>0)messages.add(deflate(raw.toByteArray()));
        }catch(IOException e){throw new IllegalStateException(e);}
        return messages;
    }

    public List<byte[]> encodeAll(){
        long[] keys=new long[chunks.size()];
        int at=0;
        for(Long key:chunks.keySet()){if(at==keys.length)break;keys[at++]=key;}
        return encode(at==keys.length?keys:Arrays.copyOf(keys,at));
    }

    private static void record(Chunk c,DataOutputStream out)throws IOException{
        out.writeInt(c.cx);out.writeInt(c.cy);out.writeInt(c.cz);
        out.writeByte((c.material!=null?1:0)|(c.water!=null?2:0));
        if(c.material==null){out.writeByte(c.uniformMaterial);out.writeByte(c.uniformOccupancy);}
        else{
            int at=0;
            while(at<VOLUME){
                int start=at;
                byte m=c.material[at],o=c.occupancy[at];
                while(at<VOLUME&&c.material[at]==m&&c.occupancy[at]==o)at++;
                out.writeShort(at-start-1);out.writeByte(m);out.writeByte(o);
            }
        }
        if(c.water!=null){
            int at=0;
            while(at<VOLUME){
                int start=at;
                byte w=c.water[at];
                while(at<VOLUME&&c.water[at]==w)at++;
                out.writeShort(at-start-1);out.writeByte(w);
            }
        }
    }

    public void decode(byte[] message)throws IOException{
        ByteBuffer in=ByteBuffer.wrap(inflate(message));
        while(in.hasRemaining()){
            int cx=in.getInt(),cy=in.getInt(),cz=in.getInt(),flags=in.get()&255;
            Chunk c=new Chunk(cx,cy,cz);
            if((flags&1)==0){c.uniformMaterial=in.get()&255;c.uniformOccupancy=in.get()&255;}
            else{
                c.material=new byte[VOLUME];c.occupancy=new byte[VOLUME];
                int at=0;
                while(at<VOLUME){
                    int run=(in.getShort()&0xffff)+1;
                    byte m=in.get(),o=in.get();
                    if(run>VOLUME-at)throw new IOException("Terrain run overruns chunk");
                    Arrays.fill(c.material,at,at+run,m);Arrays.fill(c.occupancy,at,at+run,o);
                    at+=run;
                }
            }
            if((flags&2)!=0){
                c.water=new byte[VOLUME];
                int at=0;
                while(at<VOLUME){
                    int run=(in.getShort()&0xffff)+1;
                    byte w=in.get();
                    if(run>VOLUME-at)throw new IOException("Terrain run overruns chunk");
                    Arrays.fill(c.water,at,at+run,w);
                    at+=run;
                }
            }
            long key=key(cx,cy,cz);
            c.version=++version;
            if(c.empty())chunks.remove(key);
            else{chunks.put(key,c);note(c);span(cy);}
            dirty.add(key);
            changed.add(key);
        }
    }

    private void note(Chunk c){
        long used=materials;
        if(c.material==null)used|=1L<<c.uniformMaterial;
        else for(byte m:c.material)used|=1L<<(m&63);
        materials=used;
    }

    private static byte[] deflate(byte[] raw){
        Deflater deflater=new Deflater(Deflater.BEST_SPEED);
        deflater.setInput(raw);deflater.finish();
        ByteArrayOutputStream out=new ByteArrayOutputStream(raw.length/4+64);
        byte[] buffer=new byte[1<<16];
        while(!deflater.finished())out.write(buffer,0,deflater.deflate(buffer));
        deflater.end();
        return out.toByteArray();
    }

    private static byte[] inflate(byte[] data)throws IOException{
        Inflater inflater=new Inflater();
        inflater.setInput(data);
        ByteArrayOutputStream out=new ByteArrayOutputStream(data.length*4+64);
        byte[] buffer=new byte[1<<16];
        try{
            while(!inflater.finished()){
                int size=inflater.inflate(buffer);
                if(size==0&&(inflater.needsInput()||inflater.needsDictionary()))throw new IOException("Truncated terrain message");
                out.write(buffer,0,size);
                if(out.size()>MAX_INFLATED)throw new IOException("Terrain message too large");
            }
        }catch(DataFormatException e){throw new IOException(e);}
        finally{inflater.end();}
        return out.toByteArray();
    }
}
