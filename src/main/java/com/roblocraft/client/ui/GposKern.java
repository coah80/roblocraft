package com.roblocraft.client.ui;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

public final class GposKern {
    private static final int LOOKUP_PAIR=2,LOOKUP_EXTENSION=9,VALUE_X_ADVANCE=4;
    private record Pair(int offset,int coverage,int format,int value1,int value2){}
    private final ByteBuffer b;
    private final List<List<Pair>> lookups=new ArrayList<>();
    private final Long2IntOpenHashMap cache=new Long2IntOpenHashMap();

    private GposKern(ByteBuffer b,int gpos){
        this.b=b;
        int scripts=gpos+u16(gpos+4),features=gpos+u16(gpos+6),list=gpos+u16(gpos+8);
        for(int index:kernLookups(scripts,features)){
            int lookup=list+u16(list+2+2*index),type=u16(lookup),count=u16(lookup+4);
            List<Pair> subtables=new ArrayList<>();
            for(int s=0;s<count;s++){
                int sub=lookup+u16(lookup+6+2*s),subType=type;
                if(type==LOOKUP_EXTENSION){subType=u16(sub+2);sub+=b.getInt(sub+4);}
                if(subType==LOOKUP_PAIR)subtables.add(new Pair(sub,sub+u16(sub+2),u16(sub),u16(sub+4),u16(sub+6)));
            }
            if(!subtables.isEmpty())lookups.add(subtables);
        }
    }
    public static GposKern read(byte[] font){
        try{
            ByteBuffer b=ByteBuffer.wrap(font).order(ByteOrder.BIG_ENDIAN);
            int tables=b.getShort(4)&0xFFFF;
            for(int i=0;i<tables;i++){
                int at=12+16*i;
                if(new String(font,at,4,StandardCharsets.ISO_8859_1).equals("GPOS"))return new GposKern(b,b.getInt(at+8));
            }
        }catch(IndexOutOfBoundsException|IllegalArgumentException e){return null;}
        return null;
    }
    private int u16(int at){return b.getShort(at)&0xFFFF;}
    private static String tag(ByteBuffer b,int at){char[] c=new char[4];for(int i=0;i<4;i++)c[i]=(char)(b.get(at+i)&0xFF);return new String(c);}
    private TreeSet<Integer> kernLookups(int scripts,int features){
        int script=-1;
        for(int i=0,n=u16(scripts);i<n;i++){
            String name=tag(b,scripts+2+6*i);
            if(name.equals("latn")){script=scripts+u16(scripts+6+6*i);break;}
            if(name.equals("DFLT"))script=scripts+u16(scripts+6+6*i);
        }
        TreeSet<Integer> out=new TreeSet<>();
        if(script<0||u16(script)==0)return out;
        int lang=script+u16(script),count=u16(lang+4);
        for(int i=0;i<count;i++){
            int index=u16(lang+6+2*i);
            if(!tag(b,features+2+6*index).equals("kern"))continue;
            int feature=features+u16(features+6+6*index);
            for(int k=0,m=u16(feature+2);k<m;k++)out.add(u16(feature+4+2*k));
        }
        return out;
    }
    private int coverage(int table,int glyph){
        int format=u16(table),count=u16(table+2);
        if(format==1){
            int lo=0,hi=count-1;
            while(lo<=hi){int mid=(lo+hi)>>>1,g=u16(table+4+2*mid);if(g==glyph)return mid;if(g<glyph)lo=mid+1;else hi=mid-1;}
        }else if(format==2){
            int lo=0,hi=count-1;
            while(lo<=hi){int mid=(lo+hi)>>>1,at=table+4+6*mid;if(glyph<u16(at))hi=mid-1;else if(glyph>u16(at+2))lo=mid+1;else return u16(at+4)+glyph-u16(at);}
        }
        return -1;
    }
    private int classOf(int table,int glyph){
        int format=u16(table);
        if(format==1){int start=u16(table+2),count=u16(table+4);return glyph>=start&&glyph<start+count?u16(table+6+2*(glyph-start)):0;}
        if(format==2){
            int lo=0,hi=u16(table+2)-1;
            while(lo<=hi){int mid=(lo+hi)>>>1,at=table+4+6*mid;if(glyph<u16(at))hi=mid-1;else if(glyph>u16(at+2))lo=mid+1;else return u16(at+4);}
        }
        return 0;
    }
    private int xAdvance(int record,int format){return (format&VALUE_X_ADVANCE)==0?0:b.getShort(record+2*Integer.bitCount(format&3));}
    private boolean apply(Pair p,int left,int right,int[] sum){
        int covered=coverage(p.coverage(),left);if(covered<0)return false;
        int size1=2*Integer.bitCount(p.value1()),size2=2*Integer.bitCount(p.value2());
        if(p.format()==1){
            if(covered>=u16(p.offset()+8))return false;
            int set=p.offset()+u16(p.offset()+10+2*covered),record=2+size1+size2,lo=0,hi=u16(set)-1;
            while(lo<=hi){
                int mid=(lo+hi)>>>1,at=set+2+record*mid,g=u16(at);
                if(g==right){sum[0]+=xAdvance(at+2,p.value1());return true;}
                if(g<right)lo=mid+1;else hi=mid-1;
            }
            return false;
        }
        if(p.format()!=2)return false;
        int class1=classOf(p.offset()+u16(p.offset()+8),left),class2=classOf(p.offset()+u16(p.offset()+10),right),count1=u16(p.offset()+12),count2=u16(p.offset()+14);
        if(class1>=count1||class2>=count2)return false;
        sum[0]+=xAdvance(p.offset()+16+(size1+size2)*(class1*count2+class2),p.value1());
        return true;
    }
    public synchronized int kern(int left,int right){
        long key=((long)left<<32)|right;
        if(cache.containsKey(key))return cache.get(key);
        int[] sum={0};
        try{for(var subtables:lookups)for(Pair p:subtables)if(apply(p,left,right,sum))break;}
        catch(IndexOutOfBoundsException e){sum[0]=0;}
        cache.put(key,sum[0]);
        return sum[0];
    }
}
