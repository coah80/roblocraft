package com.roblocraft.client;

import com.google.gson.*;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.*;
import com.roblocraft.client.avatar.RigClip;
import com.roblocraft.client.fx.AvatarEffects;
import com.roblocraft.luau.mc.*;
import com.roblocraft.parts.PhysicsPartEntity;
import com.roblocraft.roblox.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.*;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import java.lang.Math;

public final class LuauFxClient {
    private LuauFxClient() {}
    static final Map<Integer,JsonObject> STATES=new LinkedHashMap<>();
    static final Map<Integer,SoundState> SOUNDS=new LinkedHashMap<>();
    static final Map<Integer,JsonObject> OWNED=new LinkedHashMap<>();
    static final Map<Integer,JsonObject> MARKERS=new LinkedHashMap<>();
    static final Map<Integer,EmissionState> EMISSIONS=new LinkedHashMap<>();
    static final Map<Integer,DecalState> DECALS=new LinkedHashMap<>();
    static final class SoundState {
        final JsonObject raw;
        final int id,entity,playSerial,revision,rollOffMode;
        final boolean playing,positional,loop,finished,hasOffset;
        final String asset,bufferKey;
        final JsonArray effects;
        final double time,len,volume,groupVolume,speed,minDist,maxDist;
        final float ox,oy,oz;
        final Vec3 fixedPos,listener;
        final double[] distCurveD,distCurveV,listenerCurveD,listenerCurveV;
        PhysicsPartEntity part;
        SoundState(JsonObject s){
            raw=s;
            id=s.get("id").getAsInt();
            entity=(int)num(s,"entity",-1);
            playSerial=s.has("playSerial")?s.get("playSerial").getAsInt():0;
            revision=s.has("revision")?s.get("revision").getAsInt():0;
            positional=bool(s,"positional",false);
            var p=s.getAsJsonObject("props");
            playing=p!=null&&bool(p,"Playing",false);
            asset=p!=null?text(p,"SoundId"):"";
            loop=p!=null&&bool(p,"Looped",false);
            len=p!=null?num(p,"TimeLength",0):0;
            time=p!=null?num(p,"TimePosition",0):0;
            finished=!loop&&len>0&&time>=len;
            effects=p!=null&&p.has("Effects")?p.getAsJsonArray("Effects"):null;
            bufferKey=effects==null||effects.isEmpty()?asset:asset+"#"+effects;
            volume=p!=null?num(p,"Volume",.5):0.5;
            groupVolume=p!=null?num(p,"GroupVolume",1):1;
            speed=p!=null?num(p,"PlaybackSpeed",1):1;
            minDist=p!=null?num(p,"RollOffMinDistance",10):10;
            maxDist=p!=null?num(p,"RollOffMaxDistance",10000):10000;
            rollOffMode=p!=null?(int)num(p,"RollOffMode",0):0;
            float[] pos=array(s,"position",0,0,0);
            fixedPos=new Vec3(pos[0],pos[1],pos[2]);
            hasOffset=s.has("offset");
            float[] off=hasOffset?array(s,"offset",0,0,0):null;
            ox=off!=null?off[0]:0;oy=off!=null?off[1]:0;oz=off!=null?off[2]:0;
            Vec3 lst=null;
            if(p!=null&&p.has("Listener")){var arr=p.getAsJsonArray("Listener");if(arr.size()>=3)lst=new Vec3(arr.get(0).getAsDouble(),arr.get(1).getAsDouble(),arr.get(2).getAsDouble());}
            listener=lst;
            double[][] dc=p!=null&&p.has("DistanceCurve")?parseCurve(p.getAsJsonArray("DistanceCurve")):null;
            distCurveD=dc!=null?dc[0]:null;distCurveV=dc!=null?dc[1]:null;
            double[][] lc=p!=null&&p.has("ListenerCurve")?parseCurve(p.getAsJsonArray("ListenerCurve")):null;
            listenerCurveD=lc!=null?lc[0]:null;listenerCurveV=lc!=null?lc[1]:null;
        }
        private static double[][] parseCurve(JsonArray curve){
            if(curve==null||curve.isEmpty())return new double[][]{new double[0],new double[0]};
            double[] ds=new double[curve.size()],vs=new double[curve.size()];int n=0;
            for(var el:curve){if(!el.isJsonArray()||el.getAsJsonArray().size()<2)continue;ds[n]=el.getAsJsonArray().get(0).getAsDouble();vs[n]=el.getAsJsonArray().get(1).getAsDouble();n++;}
            return new double[][]{Arrays.copyOf(ds,n),Arrays.copyOf(vs,n)};
        }
        Vec3 position(){
            if(entity<0)return fixedPos;
            var level=Minecraft.getInstance().level;
            if(part==null||part.isRemoved())part=level!=null&&level.getEntity(entity) instanceof PhysicsPartEntity found?found:null;
            var on=part;
            if(on==null)return fixedPos;
            var base=on.interpolatedPosition(0);
            if(!hasOffset)return base;
            var q=on.interpolatedRotation(0);
            float tx=2*(q.y*oz-q.z*oy),ty=2*(q.z*ox-q.x*oz),tz=2*(q.x*oy-q.y*ox);
            return new Vec3(base.x+ox+q.w*tx+q.y*tz-q.z*ty,base.y+oy+q.w*ty+q.z*tx-q.x*tz,base.z+oz+q.w*tz+q.x*ty-q.y*tx);
        }
    }
    static final class EmissionState {
        final int id,entity,clear;
        final String kind,content;
        final JsonObject props;
        final float px,py,pz;
        final Quaternionf rot,localRot;
        final float[] offset;
        final Vector3f size;
        final Vec3 velocity;
        final Matrix4f frame=new Matrix4f();
        PhysicsPartEntity part;
        ResourceLocation cachedTexture;
        boolean placed,onPart;
        int placedVersion=Integer.MIN_VALUE;
        double wx,wy,wz;
        EmissionState(int id,String kind,JsonObject s){
            this.id=id;this.kind=kind;
            this.props=s.getAsJsonObject("props");
            this.entity=(int)num(s,"entity",-1);
            this.clear=(int)num(s,"clear",0);
            float[] p=array(s,"position",0,0,0);
            this.px=p[0];this.py=p[1];this.pz=p[2];
            this.rot=rotation(s,"rotation");
            this.offset=s.has("offset")?array(s,"offset",0,0,0):null;
            this.localRot=this.offset==null?null:rotation(s,"localRotation");
            float[] sz=bool(s,"attachment",false)?new float[]{0,0,0}:array(s,"size",0,0,0);
            this.size=new Vector3f(sz[0],sz[1],sz[2]);
            float[] vel=array(s,"velocity",0,0,0);
            this.velocity=new Vec3(vel[0],vel[1],vel[2]);
            String c=text(props,"Texture");
            this.content=kind.equals("ParticleEmitter")&&c.isEmpty()?"rbxasset://textures/particles/sparkles_main.dds":c;
        }
        Matrix4f place(float partial){
            var level=Minecraft.getInstance().level;
            if(entity>=0&&(part==null||part.isRemoved()))part=level!=null&&level.getEntity(entity) instanceof PhysicsPartEntity found?found:null;
            var on=part;
            if(on==null){
                if(placed&&!onPart)return frame;
                frame.translation(px,py,pz).rotate(rot);
                placed=true;onPart=false;return frame;
            }
            if(placed&&onPart&&(on.clientStatic!=null||on.anchored&&on.dataVersion==placedVersion)&&on.getX()==wx&&on.getY()==wy&&on.getZ()==wz)return frame;
            var pos=on.interpolatedPosition(partial);
            frame.translation((float)pos.x,(float)pos.y,(float)pos.z).rotate(on.interpolatedRotation(partial));
            if(offset!=null)frame.translate(offset[0],offset[1],offset[2]).rotate(localRot);
            placed=true;onPart=true;placedVersion=on.dataVersion;wx=on.getX();wy=on.getY();wz=on.getZ();
            return frame;
        }
    }
    static DecalState[] decalOrder=new DecalState[0];
    static boolean decalsChanged;
    static final Map<Integer,AvatarEffects.ScriptParticles> EMITTERS=new LinkedHashMap<>();
    static final Map<Integer,Integer> BURSTS=new HashMap<>();
    static final Map<Long,CompletableFuture<FxAssets.AnimationData>> CLIPS=new LinkedHashMap<>();
    static final Map<String,RigClip> EMBEDDED=new LinkedHashMap<>();
    static final Map<Integer,PartTween> PARTS=new HashMap<>();
    static final class PartTween {
        float[] previous,current;
        long received;
        PartTween(JsonObject s){current=data(s);previous=current.clone();received=System.nanoTime();}
        static float[] data(JsonObject s){float[] size=array(s,"size",1,1,1),color=array(s,"color",1,1,1);return new float[]{size[0],size[1],size[2],color[0],color[1],color[2],(float)num(s,"transparency",0)};}
        void receive(JsonObject s){previous=current;current=data(s);received=System.nanoTime();}
        void apply(PartVisual v){float t=Math.clamp((System.nanoTime()-received)/50_000_000f,0,1);v.sx=sample(0,t);v.sy=sample(1,t);v.sz=sample(2,t);v.r=sample(3,t);v.g=sample(4,t);v.b=sample(5,t);v.transparency=sample(6,t);v.translucent=v.transparency>0||v.material==com.roblocraft.physics.Material.Glass;v.typeSignature=Integer.MIN_VALUE;}
        float sample(int i,float t){return previous[i]+(current[i]-previous[i])*t;}
    }
    static boolean tweenPart(int id){return !PARTS.isEmpty()&&PARTS.containsKey(id);}
    static void tweenVisual(PhysicsPartEntity entity,PartVisual v){if(PARTS.isEmpty()){if(v.scriptTween){v.reload(entity);v.scriptTween=false;}return;}var p=PARTS.get(entity.getId());if(p!=null){p.apply(v);v.scriptTween=true;}else if(v.scriptTween){v.reload(entity);v.scriptTween=false;}}
    static FxAssets assets;
    static long epoch,lastFrame;

    public static void initialize(){
        com.roblocraft.luau.client.VisualLighting.initialize();
        ClientPlayNetworking.registerGlobalReceiver(FxStatePayload.TYPE,(p,c)->c.client().execute(()->receive(p)));
        ClientPlayConnectionEvents.DISCONNECT.register((h,c)->clear());
        ClientTickEvents.END_CLIENT_TICK.register(mc->{if(mc.level!=null&&!mc.isPaused())LuauSounds.tick(SOUNDS.values());});
        WorldRenderEvents.AFTER_ENTITIES.register(LuauFxClient::render);
        WorldRenderEvents.START.register(c -> com.roblocraft.luau.client.NpcClient.poseNpcs(c.tickCounter().getGameTimeDeltaPartialTick(false)));
        WorldRenderEvents.AFTER_ENTITIES.register(LuauConstraintRender::render);
        WorldRenderEvents.AFTER_ENTITIES.register(com.roblocraft.luau.client.BeamTrailRender::render);
        WorldRenderEvents.AFTER_ENTITIES.register(com.roblocraft.luau.client.TerrainDetailRender::render);
    }
    static void receive(FxStatePayload p){
        if(epoch!=p.epoch()){clear();epoch=p.epoch();}
        for(int id:p.removed()){var removed=STATES.remove(id);SOUNDS.remove(id);OWNED.remove(id);MARKERS.remove(id);EMISSIONS.remove(id);if(DECALS.remove(id)!=null)decalsChanged=true;if(removed!=null&&text(removed,"kind").equals("TweenPart"))PARTS.remove((int)num(removed,"entity",-1));BURSTS.remove(id);var e=EMITTERS.remove(id);if(e!=null)e.stop();com.roblocraft.luau.client.NpcClient.forgetTrack(id);}
        for(String wire:p.states())try{
            JsonObject s=JsonParser.parseString(wire).getAsJsonObject();int id=s.get("id").getAsInt();if(STATES.size()>=8192&&!STATES.containsKey(id))continue;
            STATES.put(id,s);index(id,s);if(text(s,"kind").equals("Sound"))SOUNDS.put(id,new SoundState(s));if(s.has("player"))OWNED.put(id,s);else OWNED.remove(id);int burst=(int)num(s,"burst",0);if(burst>0)BURSTS.merge(id,burst,(a,b)->Math.min(10000,a+b));
            if(text(s,"kind").equals("AnimationTrack"))com.roblocraft.luau.client.NpcClient.acceptTrack(id,s,s.has("props")&&s.get("props").isJsonObject()?s.getAsJsonObject("props"):null);
            if(text(s,"kind").equals("TweenPart")){int entity=(int)num(s,"entity",-1);var visual=PARTS.get(entity);if(visual==null)PARTS.put(entity,new PartTween(s));else visual.receive(s);}
        }catch(RuntimeException ex){com.roblocraft.Roblocraft.LOGGER.warn("Invalid Luau FX state");}
    }
    private static void index(int id,JsonObject s){
        String kind=text(s,"kind");
        switch(kind){
            case "Attachment"->{var p=s.get("props");if(p!=null&&p.isJsonObject()&&bool(p.getAsJsonObject(),"Visible",false))MARKERS.put(id,s);else MARKERS.remove(id);}
            case "Decal","Texture"->{DECALS.put(id,new DecalState(s));decalsChanged=true;}
            case "ParticleEmitter","Fire","Smoke","Sparkles"->EMISSIONS.put(id,new EmissionState(id,kind,s));
            default->{}
        }
    }
    static void clear(){
        for(var e:EMITTERS.values())e.stop();EMITTERS.clear();STATES.clear();SOUNDS.clear();OWNED.clear();MARKERS.clear();EMISSIONS.clear();DECALS.clear();decalsChanged=true;PARTS.clear();BURSTS.clear();LuauSounds.clear();lastFrame=0;
        com.roblocraft.luau.client.NpcClient.clearTracks();
        CLIPS.clear();EMBEDDED.clear();
    }
    public static double num(JsonObject p,String key,double def){try{return p.has(key)?p.get(key).getAsDouble():def;}catch(RuntimeException e){return def;}}
    public static boolean bool(JsonObject p,String key,boolean def){try{return p.has(key)?p.get(key).getAsBoolean():def;}catch(RuntimeException e){return def;}}
    static String text(JsonObject p,String key){try{return p.has(key)?p.get(key).getAsString():"";}catch(RuntimeException e){return "";}}
    static float[] array(JsonObject p,String key,float... def){try{var a=p.getAsJsonArray(key);float[] v=new float[a.size()];for(int i=0;i<v.length;i++)v[i]=a.get(i).getAsFloat();return v;}catch(RuntimeException e){return def;}}
    static Quaternionf rotation(JsonObject s,String key){float[] q=array(s,key,0,0,0,1);return q.length>=4?new Quaternionf(q[0],q[1],q[2],q[3]).normalize():new Quaternionf();}
    static Matrix4f frame(JsonObject s,float partial){
        var mc=Minecraft.getInstance();int id=(int)num(s,"entity",-1);float[] p=array(s,"position",0,0,0);Matrix4f m=new Matrix4f().translation(p[0],p[1],p[2]).rotate(rotation(s,"rotation"));
        if(mc.level!=null&&mc.level.getEntity(id) instanceof PhysicsPartEntity part){var pos=part.interpolatedPosition(partial);m.translation((float)pos.x,(float)pos.y,(float)pos.z).rotate(part.interpolatedRotation(partial));if(s.has("offset")){float[] o=array(s,"offset",0,0,0);m.translate(o[0],o[1],o[2]).rotate(rotation(s,"localRotation"));}}
        return m;
    }
    public static Vec3 position(JsonObject s,float partial){
        int id=(int)num(s,"entity",-1);
        var mc=Minecraft.getInstance();
        if(id<0||mc.level==null||!(mc.level.getEntity(id) instanceof PhysicsPartEntity part)){
            float[] p=array(s,"position",0,0,0);
            return new Vec3(p[0],p[1],p[2]);
        }
        Vector3f p=frame(s,partial).getTranslation(new Vector3f());
        return new Vec3(p.x,p.y,p.z);
    }
    public static List<JsonObject> animationStates(UUID player){var out=new ArrayList<>(OWNED.values().stream().filter(s->s.get("player").getAsString().equals(player.toString())).toList());out.addAll(com.roblocraft.luau.client.NpcClient.localTracks(player));return out;}
    public static List<JsonObject> npcStates(int root){return com.roblocraft.luau.client.NpcClient.trackStates(root);}
    public static FxAssets assets(){if(assets==null)assets=new FxAssets(Minecraft.getInstance().gameDirectory.toPath());return assets;}
    public static RigClip clip(long id){
        if(id<=0)return null;var f=CLIPS.get(id);
        if(f==null){if(CLIPS.size()>=256){var it=CLIPS.keySet().iterator();if(it.hasNext()){it.next();it.remove();}}try{f=assets().animation(Long.toString(id));CLIPS.put(id,f);}catch(RuntimeException ex){return null;}}
        return f.isDone()&&!f.isCompletedExceptionally()?f.getNow(null).clip():null;
    }
    public static RigClip clip(JsonObject state){
        if(!state.has("embedded"))return clip((long)num(state,"asset",0));
        String key=state.get("embedded").toString();RigClip have=EMBEDDED.get(key);if(have!=null)return have;
        if(key.length()>700000)return null;
        try{RigClip value=RigClip.fromRaw(new Gson().fromJson(key,RigClip.Raw.class));if(EMBEDDED.size()>=128){var it=EMBEDDED.keySet().iterator();it.next();it.remove();}EMBEDDED.put(key,value);return value;}catch(RuntimeException ex){return null;}
    }
    public static ResourceLocation texture(String content){
        return com.roblocraft.client.ui.GuiImages.location(content);
    }

    static final float[][][] FACES={
        {{.5f,-.5f,-.5f},{.5f,-.5f,.5f},{.5f,.5f,.5f},{.5f,.5f,-.5f}},
        {{-.5f,.5f,-.5f},{.5f,.5f,-.5f},{.5f,.5f,.5f},{-.5f,.5f,.5f}},
        {{.5f,-.5f,.5f},{-.5f,-.5f,.5f},{-.5f,.5f,.5f},{.5f,.5f,.5f}},
        {{-.5f,-.5f,.5f},{-.5f,-.5f,-.5f},{-.5f,.5f,-.5f},{-.5f,.5f,.5f}},
        {{-.5f,-.5f,.5f},{.5f,-.5f,.5f},{.5f,-.5f,-.5f},{-.5f,-.5f,-.5f}},
        {{-.5f,-.5f,-.5f},{.5f,-.5f,-.5f},{.5f,.5f,-.5f},{-.5f,.5f,-.5f}}
    };
    static int frameDecals;
    static final class DecalState {
        final int id,entity,color;
        final float transparency,zIndex;
        final long slot;
        final String texture;
        final float[] position,offset;
        final Quaternionf rotation,localRotation;
        final Vector3f a,u,v,normal;
        final float[][] corners;
        final Matrix4f world=new Matrix4f();
        PhysicsPartEntity part;
        net.minecraft.world.phys.AABB box;
        boolean placed,onPart;
        int placedVersion=Integer.MIN_VALUE;
        double wx,wy,wz;
        int rank,light,cachedSig=Integer.MIN_VALUE;
        long lightAt=Long.MIN_VALUE;
        ResourceLocation cachedImage,resolvedTexture;
        RenderType cachedType;
        DecalState(JsonObject s){
            var p=s.getAsJsonObject("props");
            id=s.get("id").getAsInt();entity=(int)num(s,"entity",-1);
            transparency=(float)num(p,"Transparency",0);zIndex=(float)num(p,"ZIndex",1);texture=text(p,"Texture");
            int face=Math.clamp((int)num(p,"Face",5),0,5);float[][] f=FACES[face];float[] size=array(s,"size",4,1,2),tint=array(p,"Color3",1,1,1);
            slot=(long)entity<<3|face;
            position=array(s,"position",0,0,0);rotation=rotation(s,"rotation");
            offset=s.has("offset")?array(s,"offset",0,0,0):null;localRotation=offset==null?null:rotation(s,"localRotation");
            a=new Vector3f(f[0][0]*size[0],f[0][1]*size[1],f[0][2]*size[2]).mul(.36f);
            u=new Vector3f(f[1][0]*size[0],f[1][1]*size[1],f[1][2]*size[2]).mul(.36f).sub(a);
            v=new Vector3f(f[3][0]*size[0],f[3][1]*size[1],f[3][2]*size[2]).mul(.36f).sub(a);
            normal=new Vector3f(u).cross(v).normalize().negate();
            boolean tiled=s.get("kind").getAsString().equals("Texture");double tileU=tiled?num(p,"StudsPerTileU",2):u.length()/.36,tileV=tiled?num(p,"StudsPerTileV",2):v.length()/.36;
            double countU=u.length()/.36/Math.max(.001,tileU),countV=v.length()/.36/Math.max(.001,tileV),offsetU=tiled?num(p,"OffsetStudsU",0)/tileU:0,offsetV=tiled?num(p,"OffsetStudsV",0)/tileV:0;
            color=(int)((1-transparency)*255)<<24|(int)(tint[0]*255)<<16|(int)(tint[1]*255)<<8|(int)(tint[2]*255);
            float u0=(float)offsetU,u1=(float)(offsetU+countU),v0=(float)(1-offsetV),v1=(float)(1-offsetV-countV);
            corners=new float[][]{{0,0,u0,v0},{1,0,u1,v0},{1,1,u1,v1},{0,1,u0,v1}};
        }
        void place(float partial){
            var level=Minecraft.getInstance().level;
            if(part==null||part.isRemoved())part=level!=null&&level.getEntity(entity) instanceof PhysicsPartEntity found?found:null;
            var on=part;
            if(on==null){
                if(placed&&!onPart)return;
                world.translation(position[0],position[1],position[2]).rotate(rotation);
                placed=true;onPart=false;box=null;lightAt=Long.MIN_VALUE;return;
            }
            if(placed&&onPart&&(on.clientStatic!=null||on.anchored&&on.dataVersion==placedVersion)&&on.getX()==wx&&on.getY()==wy&&on.getZ()==wz)return;
            var pos=on.interpolatedPosition(partial);
            world.translation((float)pos.x,(float)pos.y,(float)pos.z).rotate(on.interpolatedRotation(partial));
            if(offset!=null)world.translate(offset[0],offset[1],offset[2]).rotate(localRotation);
            placed=true;onPart=true;placedVersion=on.dataVersion;wx=on.getX();wy=on.getY();wz=on.getZ();box=null;lightAt=Long.MIN_VALUE;
        }
        net.minecraft.world.phys.AABB bounds(){
            DECAL_ROT.set(world);double minX=Double.MAX_VALUE,minY=Double.MAX_VALUE,minZ=Double.MAX_VALUE,maxX=-Double.MAX_VALUE,maxY=-Double.MAX_VALUE,maxZ=-Double.MAX_VALUE;
            for(int i=0;i<4;i++){
                DECAL_PT.set(a).fma(i==1||i==2?1:0,u).fma(i>=2?1:0,v);DECAL_ROT.transform(DECAL_PT);DECAL_PT.add(world.m30(),world.m31(),world.m32());
                minX=Math.min(minX,DECAL_PT.x);minY=Math.min(minY,DECAL_PT.y);minZ=Math.min(minZ,DECAL_PT.z);
                maxX=Math.max(maxX,DECAL_PT.x);maxY=Math.max(maxY,DECAL_PT.y);maxZ=Math.max(maxZ,DECAL_PT.z);
            }
            return new net.minecraft.world.phys.AABB(minX-.01,minY-.01,minZ-.01,maxX+.01,maxY+.01,maxZ+.01);
        }
    }
    private static void sortDecals(){
        decalsChanged=false;
        var list=new ArrayList<>(DECALS.values());
        list.sort(Comparator.<DecalState>comparingDouble(d->d.zIndex));
        var ranks=new HashMap<Long,Integer>();
        for(var d:list)d.rank=ranks.merge(d.slot,1,Integer::sum)-1;
        decalOrder=list.toArray(new DecalState[0]);
    }
    private static final Matrix4f DECAL_FRAME=new Matrix4f(),DECAL_POSE=new Matrix4f();
    private static final Matrix3f DECAL_ROT=new Matrix3f();
    private static final Vector3f DECAL_AT=new Vector3f(),DECAL_PT=new Vector3f();
    static void decal(WorldRenderContext c,DecalState d,float partial,boolean place,com.roblocraft.client.lighting.RbxRender.Mode mode){
        if(d.transparency>=1)return;
        var hidden=d.part!=null?ClientParts.of(d.part):ClientParts.of(d.entity);
        if(hidden!=null&&(hidden.mask&ClientParts.FADE)!=0&&hidden.fade>=.5f)return;
        d.place(partial);
        if(d.box==null)d.box=d.bounds();
        if(c.frustum()!=null&&!c.frustum().isVisible(d.box))return;
        ResourceLocation image=d.resolvedTexture;if(image==null){image=texture(d.texture);if(image==null)return;d.resolvedTexture=image;}
        var cam=c.camera().getPosition();
        DECAL_FRAME.set(d.world);
        DECAL_FRAME.m30(DECAL_FRAME.m30()-(float)cam.x).m31(DECAL_FRAME.m31()-(float)cam.y).m32(DECAL_FRAME.m32()-(float)cam.z);
        if(place){
            d.light=LightTexture.FULL_BRIGHT;
        }else{
            long time=c.world().getGameTime();
            if(time>=d.lightAt){d.world.getTranslation(DECAL_AT);d.light=LevelRenderer.getLightColor(c.world(),net.minecraft.core.BlockPos.containing(DECAL_AT.x,DECAL_AT.y,DECAL_AT.z));d.lightAt=time+40+(d.id&15);}
        }
        VertexConsumer out;
        if(place){
            com.roblocraft.client.lighting.RbxRender.current=mode;
            int sig=com.roblocraft.client.lighting.RbxRender.generation;
            if(d.cachedType==null||d.cachedImage!=image||d.cachedSig!=sig){
                com.roblocraft.client.lighting.RbxRender.materialMaps(null,com.roblocraft.luau.client.VisualLighting.exposure());
                com.roblocraft.client.lighting.RbxRender.linear(true);
                com.roblocraft.client.lighting.RbxRender.filtered(true);
                com.roblocraft.client.lighting.RbxRender.resetMaterial();
                com.roblocraft.client.lighting.RbxRender.decal(true);
                d.cachedType=com.roblocraft.client.lighting.RbxRender.partType(image,true,VertexFormat.Mode.QUADS,0);
                com.roblocraft.client.lighting.RbxRender.resetMaps();
                d.cachedImage=image;
                d.cachedSig=sig;
            }
            out=com.roblocraft.client.lighting.RbxRender.buffer(c.consumers(),d.cachedType);
        }else out=c.consumers().getBuffer(FxDecalType.get(image));
        DECAL_POSE.set(c.matrixStack().last().pose()).mul(DECAL_FRAME);
        float lift=.0005f+d.rank*.0001f,bx=d.a.x+d.normal.x*lift,by=d.a.y+d.normal.y*lift,bz=d.a.z+d.normal.z*lift;
        for(float[] k:d.corners)out.addVertex(DECAL_POSE,bx+k[0]*d.u.x+k[1]*d.v.x,by+k[0]*d.u.y+k[1]*d.v.y,bz+k[0]*d.u.z+k[1]*d.v.z).setColor(d.color).setUv(k[2],k[3]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(d.light).setNormal(d.normal.x,d.normal.y,d.normal.z);
        frameDecals++;
    }
    private static final HashSet<Integer> SEEN_EMITTERS=new HashSet<>();
    static void render(WorldRenderContext c){
        if(c.world()==null||c.matrixStack()==null)return;long now=System.nanoTime();float dt=lastFrame==0?0:Math.min(.1f,(now-lastFrame)*1e-9f);lastFrame=now;
        float partial=c.tickCounter().getGameTimeDeltaPartialTick(false);
        for(var s:MARKERS.values()){var pos=position(s,partial);AvatarEffects.pointGlow(c,(float)pos.x,(float)pos.y,(float)pos.z,0,1,0,.5f,1);}
        SEEN_EMITTERS.clear();int active=0;
        for(var es:EMISSIONS.values()){
            if(active++>=512)break;
            int id=es.id;SEEN_EMITTERS.add(id);
            var emitter=EMITTERS.get(id);
            if(emitter==null){emitter=new AvatarEffects.ScriptParticles(es.kind);EMITTERS.put(id,emitter);}
            int burst=BURSTS.isEmpty()?0:BURSTS.getOrDefault(id,0);
            if(burst!=0)BURSTS.remove(id);
            if(es.cachedTexture==null)es.cachedTexture=texture(es.content);
            emitter.update(es.props,es.cachedTexture,es.place(partial),es.size,es.velocity,burst,es.clear,dt);
        }
        if(EMITTERS.size()>SEEN_EMITTERS.size()){
            for(var it=EMITTERS.entrySet().iterator();it.hasNext();){
                var e=it.next();
                if(!SEEN_EMITTERS.contains(e.getKey())){e.getValue().stop();it.remove();}
            }
        }
        capParticles();
        if(!EMITTERS.isEmpty()){
            AvatarEffects.beginDraw(c);
            try{for(var e:EMITTERS.values())if(!e.empty())e.draw(c);}
            finally{AvatarEffects.endDraw();}
        }
        if(decalsChanged)sortDecals();
        frameDecals=0;
        if(c.consumers()==null)return;
        var mode=com.roblocraft.client.lighting.RbxRender.detect();
        boolean place=com.roblocraft.luau.client.VisualLighting.placeMaterials()&&(mode==com.roblocraft.client.lighting.RbxRender.Mode.INLINE||mode==com.roblocraft.client.lighting.RbxRender.Mode.DEFERRED);
        for(var d:decalOrder)decal(c,d,partial,place,mode);
    }
    public static String decalDebug(){
        int decals=0,textures=0,withContent=0,loaded=0,failed=0,unrequested=0;
        var cam=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        TreeMap<Double,String> near=new TreeMap<>();
        for(var s:STATES.values()){
            String kind=text(s,"kind");if(!kind.equals("Decal")&&!kind.equals("Texture"))continue;
            if(kind.equals("Decal"))decals++;else textures++;
            var p=s.getAsJsonObject("props");String content=text(p,"Texture");
            String state=com.roblocraft.client.ui.GuiImages.state(content);
            if(!content.isEmpty())withContent++;
            if(state.equals("loaded"))loaded++;else if(state.equals("failed"))failed++;else if(state.equals("unrequested"))unrequested++;
            var at=frame(s,1).getTranslation(new Vector3f());
            String where="entity="+((int)num(s,"entity",-1));
            int entity=(int)num(s,"entity",-1);
            if(entity>0&&Minecraft.getInstance().level!=null&&Minecraft.getInstance().level.getEntity(entity) instanceof PhysicsPartEntity part){
                String path=com.roblocraft.luau.client.ClientHost.partPath(part);
                if(path!=null)where=path;
            }
            near.put((double)at.distance(new Vector3f((float)cam.x,(float)cam.y,(float)cam.z)),
                String.format("%s %s face=%s tr=%.2f %s %s at %.1f,%.1f,%.1f",kind,where,text(p,"Face"),num(p,"Transparency",0),content,state,at.x,at.y,at.z));
        }
        StringBuilder sb=new StringBuilder(String.format("decals=%d textures=%d content=%d loaded=%d failed=%d unrequested=%d quads=%d %s",decals,textures,withContent,loaded,failed,unrequested,frameDecals,com.roblocraft.client.ui.GuiImages.stats()));
        int n=0;for(var e:near.entrySet()){if(n++>=6)break;sb.append(" | ").append(e.getValue());}
        var failures=com.roblocraft.client.ui.GuiImages.failures();
        n=0;for(var e:failures.entrySet()){if(n++>=10)break;sb.append(" | failed ").append(e.getKey()).append(": ").append(e.getValue());}
        sb.append(" | failures=").append(failures.size());
        return sb.toString();
    }
    private static long[] births=new long[0];
    public static void capParticles(){int total=0;for(var e:EMITTERS.values())total+=e.count();if(total<=10200)return;if(births.length<total)births=new long[total*2];int n=0;for(var e:EMITTERS.values())n=e.birthTimes(births,n);java.util.Arrays.sort(births,0,n);long cutoff=births[n-9900-1];for(var e:EMITTERS.values())e.dropBorn(cutoff);}
}
