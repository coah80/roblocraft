package com.roblocraft.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.audio.*;
import com.roblocraft.luau.mc.FxAssets;
import com.roblocraft.mixin.client.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;

public final class LuauSounds {
    private LuauSounds() {}
    record Pcm(byte[] data,AudioFormat format) {}
    static final Map<String,CompletableFuture<Pcm>> DATA=new LinkedHashMap<>();
    static final Map<Integer,Voice> VOICES=new HashMap<>();
    static final Map<Integer,Token> BUSY=new HashMap<>();
    static final Map<Integer,Desire> WANTED=new HashMap<>();
    static final Set<String> REJECTED=new HashSet<>();
    static final Map<String,Shared> BUFFERS=new HashMap<>();
    static final java.util.concurrent.atomic.AtomicLong decodedBytes=new java.util.concurrent.atomic.AtomicLong();
    static final java.util.concurrent.atomic.AtomicLong bufferBytes=new java.util.concurrent.atomic.AtomicLong();
    static final long BUFFER_CAP=128L*1024*1024;
    static final int DSP_LIMIT=2;
    static final int DSP_QUEUE=4;
    static final Object DSP=new Object();
    static int dspRun;
    static final ArrayDeque<Runnable> dspWait=new ArrayDeque<>();
    static FxAssets assets;
    static float volume=1;
    static long generation;
    static final class Shared {final SoundBuffer buffer;final int bytes;int refs;Shared(SoundBuffer b,int bytes){buffer=b;this.bytes=bytes;}}
    public static float volume(){return volume;}
    public static void volume(float v){volume=Math.clamp(v,0,1);}
    static ChannelAccess channels(){var manager=(FxSoundManagerAccess)Minecraft.getInstance().getSoundManager();return ((FxSoundEngineAccess)manager.roblocraft$engine()).roblocraft$channels();}
    static final class Voice {
        final String asset;final String bufferKey;final int serial;final ChannelAccess.ChannelHandle handle;final SoundBuffer buffer;final Shared shared;
        double expected;int revision;float lastGain=-1;boolean stateLogged;volatile boolean started;
        Voice(String asset,String bufferKey,int serial,ChannelAccess.ChannelHandle handle,Shared shared,double time,int revision){this.asset=asset;this.bufferKey=bufferKey;this.serial=serial;this.handle=handle;this.shared=shared;buffer=shared.buffer;expected=time;this.revision=revision;}
        void close(){boolean last;synchronized(BUFFERS){last=--shared.refs==0;if(last){BUFFERS.remove(bufferKey,shared);bufferBytes.addAndGet(-shared.bytes);}}handle.execute(c->{c.stop();if(last)buffer.discardAlBuffer();});}
    }
    static CompletableFuture<Pcm> load(String id){
        var old=DATA.get(id);if(old!=null)return old;
        if(assets==null)assets=new FxAssets(Minecraft.getInstance().gameDirectory.toPath());
        if(DATA.size()>=64||decodedBytes.get()>96L*1024*1024){String remove=DATA.keySet().stream().filter(k->VOICES.values().stream().noneMatch(v->v.asset.equals(k))&&DATA.get(k).isDone()).findFirst().orElse(null);if(remove==null)return CompletableFuture.failedFuture(new IOException("Audio cache full"));var removed=DATA.remove(remove);if(!removed.isCompletedExceptionally())decodedBytes.addAndGet(-removed.getNow(null).data.length);}
        var f=assets.sound(id).thenApplyAsync(data->{try{Pcm pcm=decode(data);if(decodedBytes.addAndGet(pcm.data.length)>128L*1024*1024){decodedBytes.addAndGet(-pcm.data.length);throw new IOException("Audio memory limit reached");}return pcm;}catch(IOException x){throw new CompletionException(x);}},FxAssets.EXECUTOR);DATA.put(id,f);return f;
    }
    static Pcm decode(byte[] data)throws IOException{
        byte[] bytes;AudioFormat format;
        if(data.length>4&&data[0]=='O'&&data[1]=='g'){
            try(var stream=new JOrbisAudioStream(new ByteArrayInputStream(data))){format=stream.getFormat();var out=new ByteArrayOutputStream();for(;;){ByteBuffer b=stream.read(8192);if(!b.hasRemaining())break;if(out.size()+b.remaining()>64*1024*1024)throw new IOException("Decoded sound exceeds 64 MB");byte[] block=new byte[b.remaining()];b.get(block);out.write(block);}bytes=out.toByteArray();}
        }else{
            try(var sound=new fr.delthas.javamp3.Sound(new ByteArrayInputStream(data))){format=sound.getAudioFormat();var out=new ByteArrayOutputStream();byte[] block=new byte[8192];for(int n;(n=sound.read(block))>=0;){if(out.size()+n>64*1024*1024)throw new IOException("Decoded sound exceeds 64 MB");out.write(block,0,n);}bytes=out.toByteArray();}
        }
        if(format.getChannels()==2){ByteBuffer in=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);ByteBuffer mono=ByteBuffer.allocate(bytes.length/2).order(ByteOrder.LITTLE_ENDIAN);while(in.remaining()>=4)mono.putShort((short)(((int)in.getShort()+in.getShort())/2));bytes=mono.array();format=new AudioFormat(format.getSampleRate(),16,1,true,false);}
        return new Pcm(bytes,format);
    }
    public static CompletableFuture<Double> preload(String id){return load(id).thenApply(pcm->(double)pcm.data.length/(pcm.format.getFrameSize()*pcm.format.getFrameRate()));}
    public static double rollOff(double distance,double min,double max,int mode){
        if(distance<=min)return 1;if(distance>=max||max<=min)return 0;double linear=1-(distance-min)/(max-min),inverse=min/Math.max(min,distance);
        return switch(mode){case 1->linear;case 2->linear*linear;case 3->Math.min(inverse,linear*linear);default->inverse;};
    }
    record Token(String bufferKey,int serial,long generation) {}
    static final class Desire {int serial;String bufferKey;String asset;JsonObject state;}
    static boolean current(int id,Token token){if(token.generation!=generation)return false;Desire d=WANTED.get(id);return d!=null&&d.serial==token.serial&&token.bufferKey.equals(d.bufferKey);}
    static boolean offerDsp(Runnable job){
        synchronized(DSP){
            if(dspRun<DSP_LIMIT){dspRun++;try{FxAssets.EXECUTOR.execute(()->{try{job.run();}finally{finishDsp();}});}catch(RuntimeException ex){dspRun--;return false;}return true;}
            if(dspWait.size()>=DSP_QUEUE)return false;dspWait.add(job);return true;
        }
    }
    static void finishDsp(){
        Runnable next;synchronized(DSP){next=dspWait.poll();if(next==null){dspRun--;return;}}
        try{FxAssets.EXECUTOR.execute(()->{try{next.run();}finally{finishDsp();}});}catch(RuntimeException ex){synchronized(DSP){dspRun--;}}
    }
    static double inverseSquare(double studs){double x=Math.max(studs,1);return 1/(x*x);}
    static double curveGain(double[] ds,double[] vs,double distance){
        int n=ds==null?0:ds.length;
        if(n==0)return inverseSquare(distance);
        if(distance<=ds[0])return vs[0];if(distance>=ds[n-1])return vs[n-1];
        int hi=1;while(hi<n&&ds[hi]<distance)hi++;int lo=hi-1;double span=ds[hi]-ds[lo];if(span<=0)return vs[hi];
        double t=(distance-ds[lo])/span;return vs[lo]+(vs[hi]-vs[lo])*t;
    }
    static double curveGain(JsonArray curve,double distance){
        if(curve==null||curve.isEmpty())return inverseSquare(distance);
        double[] ds=new double[curve.size()];double[] vs=new double[curve.size()];int n=0;
        for(var el:curve){if(!el.isJsonArray()||el.getAsJsonArray().size()<2)continue;ds[n]=el.getAsJsonArray().get(0).getAsDouble();vs[n]=el.getAsJsonArray().get(1).getAsDouble();n++;}
        if(n==0)return inverseSquare(distance);
        if(distance<=ds[0])return vs[0];if(distance>=ds[n-1])return vs[n-1];
        int hi=1;while(hi<n&&ds[hi]<distance)hi++;int lo=hi-1;double span=ds[hi]-ds[lo];if(span<=0)return vs[hi];
        double t=(distance-ds[lo])/span;return vs[lo]+(vs[hi]-vs[lo])*t;
    }
    static void start(int id,LuauFxClient.SoundState state,Pcm pcm){
        long run=generation;String asset=state.asset;
        JsonArray effects=state.effects;boolean dry=effects==null||effects.isEmpty();String bufferKey=state.bufferKey;
        if(REJECTED.contains(bufferKey))return;
        Token token=new Token(bufferKey,state.playSerial,run);
        if(BUSY.putIfAbsent(id,token)!=null)return;
        if(dry){arm(id,pcm,pcm.data,token);return;}
        JsonArray fx=effects.deepCopy().getAsJsonArray();float rate=pcm.format.getSampleRate();byte[] raw=pcm.data;
        Runnable job=()->{
            if(!current(id,token))return;
            byte[] samples;try{samples=AudioDsp.cached(asset,raw,rate,fx);}catch(RuntimeException ex){Minecraft.getInstance().execute(()->BUSY.remove(id,token));return;}
            byte[] ready=samples;Minecraft.getInstance().execute(()->{if(!current(id,token)){BUSY.remove(id,token);return;}arm(id,pcm,ready,token);});
        };
        if(!offerDsp(job))BUSY.remove(id,token);
    }
    static void arm(int id,Pcm pcm,byte[] samples,Token token){
        if(!current(id,token)){BUSY.remove(id,token);return;}
        Desire d=WANTED.get(id);JsonObject state=d.state;JsonObject p=state.getAsJsonObject("props");
        String asset=d.asset;String bufferKey=token.bufferKey;int serial=token.serial;long run=token.generation;
        double time=LuauFxClient.num(p,"TimePosition",0);int rev=state.get("revision").getAsInt();
        Shared shared;synchronized(BUFFERS){
            shared=BUFFERS.get(bufferKey);
            if(shared==null){
                if(REJECTED.contains(bufferKey)){BUSY.remove(id,token);return;}
                if(bufferBytes.addAndGet(samples.length)>BUFFER_CAP){bufferBytes.addAndGet(-samples.length);if(REJECTED.add(bufferKey))com.roblocraft.Roblocraft.LOGGER.warn("[LuauFX] rejected audio buffer {} bytes {} cap {}",bufferKey,samples.length,BUFFER_CAP);BUSY.remove(id,token);return;}
                ByteBuffer data=ByteBuffer.allocateDirect(samples.length).order(ByteOrder.LITTLE_ENDIAN);data.put(samples).flip();shared=new Shared(new SoundBuffer(data,pcm.format),samples.length);BUFFERS.put(bufferKey,shared);
            }
            shared.refs++;
        }
        Shared slot=shared;
        channels().createHandle(Library.Pool.STATIC).thenAccept(handle->{if(handle==null){Minecraft.getInstance().execute(()->{BUSY.remove(id,token);release(bufferKey,slot);});return;}
            Minecraft.getInstance().execute(()->{
                if(!current(id,token)){BUSY.remove(id,token);handle.execute(c->c.stop());release(bufferKey,slot);return;}
                Voice old=VOICES.remove(id);if(old!=null)old.close();
                Voice voice=new Voice(asset,bufferKey,serial,handle,slot,time,rev);VOICES.put(id,voice);BUSY.remove(id,token);
                boolean positional=state.get("positional").getAsBoolean();boolean loop=LuauFxClient.bool(p,"Looped",false);float pitch=(float)Math.max(.001,LuauFxClient.num(p,"PlaybackSpeed",1));float at=(float)time;
                handle.execute(c->{if(run!=generation||VOICES.get(id)!=voice){c.stop();return;}c.attachStaticBuffer(slot.buffer);c.disableAttenuation();c.setRelative(!positional);c.setVolume(0);c.setLooping(loop);c.setPitch(pitch);c.play();AL10.alSourcef(((FxChannelAccess)c).roblocraft$source(),AL11.AL_SEC_OFFSET,at);voice.started=true;});
                com.roblocraft.Roblocraft.LOGGER.info("[LuauFX] source play id={} asset={} offset={} muted={}",id,asset,time,Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.MASTER)==0);
            });
        });
    }
    static void release(String bufferKey,Shared slot){synchronized(BUFFERS){if(--slot.refs==0){BUFFERS.remove(bufferKey,slot);bufferBytes.addAndGet(-slot.bytes);}}}
    private static final ArrayList<LuauFxClient.SoundState> PLAYING_SCRATCH=new ArrayList<>();
    private static final ArrayList<Vec3> POS_SCRATCH=new ArrayList<>();
    private static final HashSet<Integer> WANTED_IDS=new HashSet<>();
    private static double[] farScratch=new double[0];
    private static int[] orderScratch=new int[0];
    static void tick(Collection<LuauFxClient.SoundState> states){
        var mc=Minecraft.getInstance();if(mc.player==null)return;
        PLAYING_SCRATCH.clear();POS_SCRATCH.clear();
        for(LuauFxClient.SoundState s:states)if(s.playing)PLAYING_SCRATCH.add(s);
        var local=com.roblocraft.luau.client.ClientHost.localSounds();
        if(!local.isEmpty())for(JsonObject raw:local){LuauFxClient.SoundState s=new LuauFxClient.SoundState(raw);if(s.playing)PLAYING_SCRATCH.add(s);}
        int count=PLAYING_SCRATCH.size();
        if(count==0){
            if(!VOICES.isEmpty()){for(Voice v:VOICES.values())v.close();VOICES.clear();}
            if(!BUSY.isEmpty())BUSY.clear();
            if(!WANTED.isEmpty())WANTED.clear();
            return;
        }
        var ear0=mc.player.position();
        if(farScratch.length<count){farScratch=new double[count*2];orderScratch=new int[count*2];}
        for(int i=0;i<count;i++){Vec3 p0=PLAYING_SCRATCH.get(i).position();POS_SCRATCH.add(p0);farScratch[i]=p0.distanceToSqr(ear0);orderScratch[i]=i;}
        for(int i=1;i<count;i++){int k=orderScratch[i];double fk=farScratch[k];int j=i-1;while(j>=0&&farScratch[orderScratch[j]]>fk){orderScratch[j+1]=orderScratch[j];j--;}orderScratch[j+1]=k;}
        int limit=Math.min(64,count);
        WANTED_IDS.clear();
        Vec3 camEar=mc.gameRenderer.getMainCamera().getPosition();
        float playerVol=mc.options.getSoundSourceVolume(SoundSource.PLAYERS);
        boolean trace=Boolean.getBoolean("roblocraft.luau.fxTrace");
        for(int si=0;si<limit;si++){int idx=orderScratch[si];LuauFxClient.SoundState s=PLAYING_SCRATCH.get(idx);if(s.asset.isEmpty())continue;int id=s.id;String asset=s.asset;WANTED_IDS.add(id);Voice v=VOICES.get(id);int serial=s.playSerial;
            boolean loop=s.loop;double time=s.time;boolean finished=s.finished;
            String bufferKey=s.bufferKey;
            Desire desire=WANTED.computeIfAbsent(id,k->new Desire());desire.serial=serial;desire.bufferKey=bufferKey;desire.asset=asset;desire.state=s.raw;
            Token busy=BUSY.get(id);if(busy!=null&&(busy.serial!=serial||!busy.bufferKey.equals(bufferKey)||busy.generation!=generation))BUSY.remove(id,busy);
            if(v!=null&&(!v.asset.equals(asset)||v.serial!=serial||v.started&&v.handle.isStopped()&&!finished)){v.close();VOICES.remove(id);BUSY.remove(id);v=null;}
            if((v==null||!v.bufferKey.equals(bufferKey))&&!finished&&!REJECTED.contains(bufferKey)&&BUSY.get(id)==null){var load=load(asset);if(load.isDone()&&!load.isCompletedExceptionally())start(id,s,load.getNow(null));}
            if(v==null)continue;
            var pos=POS_SCRATCH.get(idx);Vec3 ear=s.listener!=null?s.listener:camEar;double distance=pos.distanceTo(ear)/.36;
            double gain=1;if(s.positional){if(s.distCurveD!=null){gain=curveGain(s.distCurveD,s.distCurveV,distance);if(s.listenerCurveD!=null)gain*=curveGain(s.listenerCurveD,s.listenerCurveV,distance);}else gain=rollOff(distance,s.minDist,s.maxDist,s.rollOffMode);}
            float g=(float)(gain*s.volume*s.groupVolume*volume*playerVol);
            double speed=s.speed;
            boolean seek=Math.abs(time-v.expected)>.2;v.expected=time+.05*speed;
            if(trace&&Math.abs(g-v.lastGain)>.005){com.roblocraft.Roblocraft.LOGGER.info("[LuauFX] gain id={} distanceStuds={} gain={} sourcePlaying=true",id,distance,g);v.lastGain=g;}
            Voice voice=v;float pitch=(float)Math.max(.001,speed);v.handle.execute(c->{c.setSelfPosition(pos);c.setVolume(g);c.setPitch(pitch);c.setLooping(loop);if(seek)AL10.alSourcef(((FxChannelAccess)c).roblocraft$source(),AL11.AL_SEC_OFFSET,(float)time);if(!voice.stateLogged){voice.stateLogged=true;com.roblocraft.Roblocraft.LOGGER.info("[LuauFX] source state id={} playing={} pitch={} gain={} listenerVolume={}",id,c.playing(),pitch,g,mc.options.getSoundSourceVolume(SoundSource.MASTER));}});
        }
        if(VOICES.size()>WANTED_IDS.size()){for(var it=VOICES.entrySet().iterator();it.hasNext();){var e=it.next();if(!WANTED_IDS.contains(e.getKey())){e.getValue().close();it.remove();}}}
        if(!BUSY.isEmpty())BUSY.keySet().retainAll(WANTED_IDS);
        WANTED.keySet().retainAll(WANTED_IDS);
    }
    public static void clear(){generation++;synchronized(DSP){dspWait.clear();}for(Voice v:VOICES.values())v.close();VOICES.clear();BUSY.clear();WANTED.clear();REJECTED.clear();AudioDsp.clear();}
}

