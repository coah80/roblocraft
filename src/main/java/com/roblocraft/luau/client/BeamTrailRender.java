package com.roblocraft.luau.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.roblocraft.client.LuauFxClient;
import com.roblocraft.client.avatar.AvatarRenderType;
import com.roblocraft.luau.env.*;
import com.roblocraft.luau.env.types.*;
import java.util.*;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

public final class BeamTrailRender {
    private BeamTrailRender() {}
    private record Sample(Vector3f a,Vector3f b,double time,float distance) { Vector3f middle() { return new Vector3f(a).add(b).mul(.5f); } }
    private static final class History { final ArrayList<Sample> samples = new ArrayList<>(); double clear; boolean enabled; float distance; }
    private static final WeakHashMap<Instance,History> HISTORIES = new WeakHashMap<>();
    private static final WeakHashMap<Instance,BeamCache> BEAM_CACHE = new WeakHashMap<>();
    private static final class BeamCache {
        int version = Integer.MIN_VALUE;
        boolean enabled, faceCamera, stretch;
        int segments;
        float curve0, curve1, width0, width1, textureLength, textureSpeed, textureOffset;
        float offset, brightness, emission, influence, fade;
        Object color, transparency, att0, att1;
        String textureContent = "";
        ResourceLocation texture;
    }
    private static BeamCache beamCache(Instance i) {
        BeamCache bc = BEAM_CACHE.get(i);
        if (bc == null) { bc = new BeamCache(); BEAM_CACHE.put(i, bc); }
        if (bc.version != i.propsVersion) {
            bc.version = i.propsVersion;
            bc.enabled = Visuals.bool(i, "Enabled", true);
            bc.att0 = Visuals.get(i, "Attachment0");
            bc.att1 = Visuals.get(i, "Attachment1");
            bc.segments = Math.clamp((int) Visuals.number(i, "Segments", 10), 1, 256);
            bc.curve0 = (float) Visuals.number(i, "CurveSize0", 0) * .36f;
            bc.curve1 = -(float) Visuals.number(i, "CurveSize1", 0) * .36f;
            bc.width0 = (float) Visuals.number(i, "Width0", 1);
            bc.width1 = (float) Visuals.number(i, "Width1", 1);
            bc.textureLength = Math.max(1e-5f, (float) Visuals.number(i, "TextureLength", 1));
            bc.textureSpeed = (float) Visuals.number(i, "TextureSpeed", 1);
            bc.textureOffset = (float) Visuals.number(i, "_TextureOffset", 0);
            bc.stretch = Visuals.text(i, "TextureMode").equals("Stretch");
            String content = Visuals.text(i, "TextureContent");
            if (content.isEmpty()) content = Visuals.text(i, "Texture");
            bc.textureContent = content;
            bc.texture = content.isEmpty() ? WHITE : LuauFxClient.texture(content);
            bc.offset = (float) Visuals.number(i, "ZOffset", 0) * .36f;
            bc.brightness = (float) Math.max(0, Visuals.number(i, "Brightness", 1));
            bc.emission = (float) Math.clamp(Visuals.number(i, "LightEmission", 0), 0, 1);
            bc.influence = (float) Math.clamp(Visuals.number(i, "LightInfluence", 0), 0, 1);
            bc.fade = 1 - (float) Visuals.number(i, "LocalTransparencyModifier", 0);
            bc.color = Visuals.get(i, "Color");
            bc.transparency = Visuals.get(i, "Transparency");
            bc.faceCamera = Visuals.bool(i, "FaceCamera", false);
        } else if (bc.texture == null && !bc.textureContent.isEmpty()) {
            bc.texture = LuauFxClient.texture(bc.textureContent);
        }
        return bc;
    }
    private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("roblocraft","textures/avatar/white.png");
    private static final class Style { ResourceLocation texture; float offset,brightness,emission,influence,fade; Object color,transparency; boolean faceCamera; }
    private static final Style STYLE = new Style();
    private static final RbxColor3 WHITE_COLOR = new RbxColor3(1, 1, 1);
    private static final Vector3f P0 = new Vector3f(), P1 = new Vector3f(), P2 = new Vector3f(), P3 = new Vector3f();
    private static final Vector3f TANGENT = new Vector3f(), SIDE = new Vector3f(), SIDE_B = new Vector3f(), CAM = new Vector3f(), LOOK = new Vector3f(), PT = new Vector3f();
    private static final Vector3f[] QUAD_PTS = new Vector3f[4];
    private static Vector3f[] beamPoints = new Vector3f[0], beamLeft = new Vector3f[0], beamRight = new Vector3f[0];
    private static float[] beamDistance = new float[0];
    private static void ensureBeamScratch(int count) {
        if (beamPoints.length >= count) return;
        int n = Math.max(count, 32);
        beamPoints = new Vector3f[n]; beamLeft = new Vector3f[n]; beamRight = new Vector3f[n]; beamDistance = new float[n];
        for (int k = 0; k < n; k++) { beamPoints[k] = new Vector3f(); beamLeft[k] = new Vector3f(); beamRight[k] = new Vector3f(); }
    }
    private static boolean style(Instance i) {
        String content=Visuals.text(i,"TextureContent");if(content.isEmpty())content=Visuals.text(i,"Texture");
        STYLE.texture=content.isEmpty()?WHITE:LuauFxClient.texture(content);
        if(STYLE.texture==null)return false;
        STYLE.offset=(float)Visuals.number(i,"ZOffset",0)*.36f;
        STYLE.brightness=(float)Math.max(0,Visuals.number(i,"Brightness",1));
        STYLE.emission=(float)Math.clamp(Visuals.number(i,"LightEmission",0),0,1);
        STYLE.influence=(float)Math.clamp(Visuals.number(i,"LightInfluence",0),0,1);
        STYLE.fade=1-(float)Visuals.number(i,"LocalTransparencyModifier",0);
        STYLE.color=Visuals.get(i,"Color");
        STYLE.transparency=Visuals.get(i,"Transparency");
        STYLE.faceCamera=Visuals.bool(i,"FaceCamera",false);
        return true;
    }
    private static float fade(float t) { return (1-(STYLE.transparency instanceof RbxNumberSequence s?s.evaluate(t):.5f))*STYLE.fade; }
    static Vector3f position(RbxCFrame f) { return new Vector3f(f.x,f.y,f.z).mul(.36f); }
    public static void render(WorldRenderContext c) {
        RbxEnv env = ClientHost.env;
        if (env == null || c.matrixStack() == null || c.consumers() == null) { HISTORIES.clear(); return; }
        if (com.roblocraft.client.avatar.VertexLighting.shadowPass()) return;
        var beams = env.visuals.beams;
        if (beams.isEmpty()) { if (!HISTORIES.isEmpty()) HISTORIES.clear(); return; }
        Instance workspace = env.service("Workspace");
        double time = (c.world().getGameTime()+c.tickCounter().getGameTimeDeltaPartialTick(false))/20.0;
        int drawn = 0;
        for (int idx = 0, n = beams.size(); idx < n; idx++) {
            Instance i = beams.get(idx);
            if (i.destroyed() || !i.inWorld()) continue;
            if (drawn++ >= 512) break;
            if (i.isA("Beam")) {
                BeamCache bc = beamCache(i);
                if (!bc.enabled) continue;
                if (!(bc.att0 instanceof FxInstance a) || !(bc.att1 instanceof FxInstance b) || a.destroyed() || b.destroyed() || a.parent() == null || b.parent() == null) continue;
                beam(c, bc, a.worldFrame(), b.worldFrame(), time);
            } else {
                Object first = Visuals.get(i,"Attachment0"), second = Visuals.get(i,"Attachment1");
                if (!(first instanceof FxInstance a) || !(second instanceof FxInstance b) || a.destroyed() || b.destroyed() || a.parent() == null || b.parent() == null) { HISTORIES.remove(i); continue; }
                trail(c,i,position(a.worldFrame()),position(b.worldFrame()),time);
            }
        }
        if (!HISTORIES.isEmpty()) HISTORIES.keySet().removeIf(i -> i.destroyed() || !i.inWorld());
    }
    static void beam(WorldRenderContext c,BeamCache bc,RbxCFrame a,RbxCFrame b,double time) {
        if (bc.texture == null) return;
        int segments = bc.segments;
        float c0 = bc.curve0, c1 = bc.curve1;
        P0.set(a.x*.36f,a.y*.36f,a.z*.36f);
        P3.set(b.x*.36f,b.y*.36f,b.z*.36f);
        P1.set(P0.x+c0*a.r00,P0.y+c0*a.r10,P0.z+c0*a.r20);
        P2.set(P3.x+c1*b.r00,P3.y+c1*b.r10,P3.z+c1*b.r20);
        float width0 = bc.width0, width1 = bc.width1;
        var frustum=c.frustum();
        if(frustum!=null) {
            float reach=Math.max(width0,width1)*.18f+.5f;
            float minX=Math.min(Math.min(P0.x,P1.x),Math.min(P2.x,P3.x))-reach;
            float minY=Math.min(Math.min(P0.y,P1.y),Math.min(P2.y,P3.y))-reach;
            float minZ=Math.min(Math.min(P0.z,P1.z),Math.min(P2.z,P3.z))-reach;
            float maxX=Math.max(Math.max(P0.x,P1.x),Math.max(P2.x,P3.x))+reach;
            float maxY=Math.max(Math.max(P0.y,P1.y),Math.max(P2.y,P3.y))+reach;
            float maxZ=Math.max(Math.max(P0.z,P1.z),Math.max(P2.z,P3.z))+reach;
            if(!frustum.isVisible(new net.minecraft.world.phys.AABB(minX,minY,minZ,maxX,maxY,maxZ)))return;
        }
        STYLE.texture = bc.texture;
        STYLE.offset = bc.offset;
        STYLE.brightness = bc.brightness;
        STYLE.emission = bc.emission;
        STYLE.influence = bc.influence;
        STYLE.fade = bc.fade;
        STYLE.color = bc.color;
        STYLE.transparency = bc.transparency;
        STYLE.faceCamera = bc.faceCamera;
        ensureBeamScratch(segments+1);
        var camPos=c.camera().getPosition();
        CAM.set((float)camPos.x,(float)camPos.y,(float)camPos.z);
        beamDistance[0]=0;
        for(int j=0;j<=segments;j++) {
            float t=(float)j/segments,u=1-t,u2=u*u,t2=t*t;
            beamPoints[j].set(P0).mul(u2*u).fma(3*u2*t,P1).fma(3*u*t2,P2).fma(t2*t,P3);
            if(j>0)beamDistance[j]=beamDistance[j-1]+beamPoints[j].distance(beamPoints[j-1]);
        }
        SIDE_B.set(b.r01,b.r11,b.r21);
        for(int j=0;j<=segments;j++) {
            float t=(float)j/segments;
            TANGENT.set(beamPoints[Math.min(j+1,segments)]).sub(beamPoints[Math.max(j-1,0)]);
            if(STYLE.faceCamera) {
                SIDE.set(CAM).sub(beamPoints[j]).cross(TANGENT);
            } else {
                SIDE.set(a.r01,a.r11,a.r21).lerp(SIDE_B,t);
            }
            if(SIDE.lengthSquared()<1e-12f)SIDE.set(1,0,0);
            SIDE.normalize().mul((width0*(1-t)+width1*t)*.18f);
            beamLeft[j].set(beamPoints[j]).sub(SIDE);
            beamRight[j].set(beamPoints[j]).add(SIDE);
        }
        float length=bc.textureLength,scroll=(float)(time*bc.textureSpeed+bc.textureOffset);
        boolean stretch=bc.stretch;
        float total=Math.max(beamDistance[segments],1e-5f),widest=Math.max(Math.max(width0,width1),1e-5f);
        boolean placeFast = com.roblocraft.luau.client.VisualLighting.placeMaterials() && com.roblocraft.client.lighting.RbxRender.beamsReady();
        if (placeFast) {
            VertexConsumer out = com.roblocraft.client.lighting.RbxRender.beamBuffer(STYLE.texture);
            LOOK.set(c.camera().getLookVector());
            float offset = STYLE.offset;
            int emission = Math.round(STYLE.emission * 32767), influence = Math.round((float) Math.sqrt(STYLE.influence) * 32767), bright = Math.clamp(Math.round(STYLE.brightness * 256), 0, 32767);
            for (int j = 0; j < segments; j++) {
                float v0 = stretch ? beamDistance[j] / total * length : beamDistance[j] / .36f / length, v1 = stretch ? beamDistance[j + 1] / total * length : beamDistance[j + 1] / .36f / length;
                float t0 = (float) j / segments, t1 = (float) (j + 1) / segments;
                placeQuadFast(out, offset, emission, influence, bright, beamLeft[j], beamRight[j], beamRight[j + 1], beamLeft[j + 1], v0 - scroll, v1 - scroll, t0, t1, 1, 0, (width0 * (1 - t0) + width1 * t0) / widest, (width0 * (1 - t1) + width1 * t1) / widest);
            }
            return;
        }
        for(int j=0;j<segments;j++) {
            float v0=stretch?beamDistance[j]/total*length:beamDistance[j]/.36f/length,v1=stretch?beamDistance[j+1]/total*length:beamDistance[j+1]/.36f/length;
            float t0=(float)j/segments,t1=(float)(j+1)/segments;
            quad(c,beamLeft[j],beamRight[j],beamRight[j+1],beamLeft[j+1],v0-scroll,v1-scroll,t0,t1,1,0,(width0*(1-t0)+width1*t0)/widest,(width0*(1-t1)+width1*t1)/widest);
        }
    }
    private static void placeQuadFast(VertexConsumer out,float offset,int emission,int influence,int bright,Vector3f a,Vector3f b,Vector3f d,Vector3f e,float v0,float v1,float t0,float t1,float outer,float inner,float q0,float q1) {
        QUAD_PTS[0]=a;QUAD_PTS[1]=b;QUAD_PTS[2]=d;QUAD_PTS[3]=e;
        float a0=Math.clamp(fade(t0),0,1),a1=Math.clamp(fade(t1),0,1);
        RbxColor3 c0=STYLE.color instanceof RbxColorSequence s?s.evaluate(t0):WHITE_COLOR;
        RbxColor3 c1=STYLE.color instanceof RbxColorSequence s?s.evaluate(t1):WHITE_COLOR;
        int iq0=Math.clamp(Math.round(q0*32767),33,32767),iq1=Math.clamp(Math.round(q1*32767),33,32767);
        for(int j=0;j<4;j++) {
            boolean first=j<2;
            float alpha=first?a0:a1;
            RbxColor3 tint=first?c0:c1;
            PT.set(QUAD_PTS[j]).sub(CAM).fma(-offset,LOOK);
            out.addVertex(PT.x,PT.y,PT.z).setColor(Math.clamp(tint.r,0,1),Math.clamp(tint.g,0,1),Math.clamp(tint.b,0,1),alpha).setUv(j==0||j==3?outer:inner,first?v0:v1).setUv1(first?iq0:iq1,emission).setUv2(bright,influence).setNormal(0,1,0);
        }
    }
    static void trail(WorldRenderContext c,Instance i,Vector3f a,Vector3f b,double time) {
        History h=HISTORIES.computeIfAbsent(i,k -> new History());
        double clear=Visuals.number(i,"_TrailClear",0);
        if(clear!=h.clear){h.samples.clear();h.clear=clear;}
        double lifetime=Math.max(0,Visuals.number(i,"Lifetime",2));
        h.samples.removeIf(s -> time-s.time>lifetime || s.time>time);
        boolean enabled=Visuals.bool(i,"Enabled",true);
        if(enabled&&!h.enabled)h.samples.clear();
        h.enabled=enabled;
        float movement=h.samples.isEmpty()?0:new Vector3f(a).add(b).mul(.5f).distance(h.samples.getFirst().middle());
        Sample head=new Sample(a,b,time,h.distance+movement);
        if(enabled&&(h.samples.isEmpty()||Math.max(a.distance(h.samples.getFirst().a),b.distance(h.samples.getFirst().b))>=Visuals.number(i,"MinLength",.1)*.36)){h.samples.addFirst(head);h.distance=head.distance;}
        while(h.samples.size()>1024)h.samples.removeLast();
        if(h.samples.size()<2||lifetime<=0||!style(i))return;
        Object widthScale=Visuals.get(i,"WidthScale");
        ArrayList<Sample> samples=new ArrayList<>(h.samples);
        if(enabled)samples.addFirst(head);
        float total=0;for(int j=1;j<samples.size();j++)total+=samples.get(j-1).middle().distance(samples.get(j).middle());
        float max=(float)Visuals.number(i,"MaxLength",0)*.36f,cumulative=0,length=Math.max(1e-5f,(float)Visuals.number(i,"TextureLength",1));
        String mode=Visuals.text(i,"TextureMode");
        for(int j=0;j+1<samples.size();j++) {
            Sample s=samples.get(j),next=samples.get(j+1);float distance=s.middle().distance(next.middle());
            if(distance<1e-7f)continue;
            float end=cumulative+distance;
            if(max>0&&cumulative>=max)break;
            if(max>0&&end>max){float t=(max-cumulative)/distance;next=new Sample(new Vector3f(s.a).lerp(next.a,t),new Vector3f(s.b).lerp(next.b,t),s.time+(next.time-s.time)*t,s.distance+(next.distance-s.distance)*t);end=max;}
            float t0=(float)Math.clamp((time-s.time)/lifetime,0,1),t1=(float)Math.clamp((time-next.time)/lifetime,0,1);
            Vector3f m0=s.middle(),m1=next.middle(),side0=new Vector3f(s.b).sub(s.a).mul(.5f*(widthScale instanceof RbxNumberSequence w0?w0.evaluate(t0):1)),side1=new Vector3f(next.b).sub(next.a).mul(.5f*(widthScale instanceof RbxNumberSequence w1?w1.evaluate(t1):1));
            if(STYLE.faceCamera) {
                Vector3f side=new Vector3f(m1).sub(m0).cross(new Vector3f(c.camera().getPosition().toVector3f()).sub(m0));
                if(side.lengthSquared()>1e-12f){side.normalize();side0.set(new Vector3f(side).mul(side0.length()));side1.set(new Vector3f(side).mul(side1.length()));}
            }
            float v0=mode.equals("Stretch")?cumulative/Math.max(total,1e-5f)*length:mode.equals("Static")?-s.distance/.36f/length:cumulative/.36f/length,v1=mode.equals("Stretch")?end/Math.max(total,1e-5f)*length:mode.equals("Static")?-next.distance/.36f/length:end/.36f/length;
            float l0=side0.length(),l1=side1.length(),widest=Math.max(Math.max(l0,l1),1e-5f);
            quad(c,new Vector3f(m0).sub(side0),new Vector3f(m0).add(side0),new Vector3f(m1).add(side1),new Vector3f(m1).sub(side1),v0,v1,t0,t1,0,1,l0/widest,l1/widest);
            cumulative=end;
        }
    }
    private static void placeQuad(WorldRenderContext c,Vector3f a,Vector3f b,Vector3f d,Vector3f e,float v0,float v1,float t0,float t1,float outer,float inner,float q0,float q1) {
        VertexConsumer out=com.roblocraft.client.lighting.RbxRender.beamBuffer(STYLE.texture);
        var camPos=c.camera().getPosition();
        CAM.set((float)camPos.x,(float)camPos.y,(float)camPos.z);
        LOOK.set(c.camera().getLookVector());
        float offset=STYLE.offset;
        int emission=Math.round(STYLE.emission*32767),influence=Math.round((float)Math.sqrt(STYLE.influence)*32767),bright=Math.clamp(Math.round(STYLE.brightness*256),0,32767);
        QUAD_PTS[0]=a;QUAD_PTS[1]=b;QUAD_PTS[2]=d;QUAD_PTS[3]=e;
        float a0=Math.clamp(fade(t0),0,1),a1=Math.clamp(fade(t1),0,1);
        RbxColor3 c0=STYLE.color instanceof RbxColorSequence s?s.evaluate(t0):WHITE_COLOR;
        RbxColor3 c1=STYLE.color instanceof RbxColorSequence s?s.evaluate(t1):WHITE_COLOR;
        int iq0=Math.clamp(Math.round(q0*32767),33,32767),iq1=Math.clamp(Math.round(q1*32767),33,32767);
        for(int j=0;j<4;j++) {
            boolean first=j<2;
            float alpha=first?a0:a1;
            RbxColor3 tint=first?c0:c1;
            PT.set(QUAD_PTS[j]).sub(CAM).fma(-offset,LOOK);
            out.addVertex(PT.x,PT.y,PT.z).setColor(Math.clamp(tint.r,0,1),Math.clamp(tint.g,0,1),Math.clamp(tint.b,0,1),alpha).setUv(j==0||j==3?outer:inner,first?v0:v1).setUv1(first?iq0:iq1,emission).setUv2(bright,influence).setNormal(0,1,0);
        }
    }
    static void quad(WorldRenderContext c,Vector3f a,Vector3f b,Vector3f d,Vector3f e,float v0,float v1,float t0,float t1,float outer,float inner,float q0,float q1) {
        ResourceLocation texture=STYLE.texture;
        if(com.roblocraft.luau.client.VisualLighting.placeMaterials()&&com.roblocraft.client.lighting.RbxRender.beamsReady()){placeQuad(c,a,b,d,e,v0,v1,t0,t1,outer,inner,q0,q1);return;}
        float emission=STYLE.emission,influence=STYLE.influence,brightness=(float)Math.sqrt(STYLE.brightness);
        Vector3f camera=c.camera().getPosition().toVector3f();
        Vector3f[] points={a,b,d,e};
        int ambient=LevelRenderer.getLightColor(c.world(),BlockPos.containing(a.x,a.y,a.z));
        int block=Math.round(15*(1-influence)+(ambient&0xffff)/16f*influence),sky=Math.round(15*(1-influence)+((ambient>>>16)&0xffff)/16f*influence);
        for(int pass=0;pass<2;pass++) {
        boolean additive=pass==1;if(additive&&emission<=0||!additive&&emission>=1)continue;
        VertexConsumer out=c.consumers().getBuffer(AvatarRenderType.particle(texture,additive));
        int light=additive?LightTexture.FULL_BRIGHT:LightTexture.pack(Math.clamp(block,0,15),Math.clamp(sky,0,15));
        for(int j=0;j<4;j++) {
            float t=j<2?t0:t1,alpha=fade(t);
            RbxColor3 tint=STYLE.color instanceof RbxColorSequence s?s.evaluate(t):new RbxColor3(1,1,1);
            Vector3f p=new Vector3f(points[j]).sub(camera);float offset=STYLE.offset;
            if(offset!=0&&p.lengthSquared()>1e-12f)p.fma(-offset,new Vector3f(p).normalize());
            float factor=brightness*(additive?alpha*emission:1);
            out.addVertex(c.matrixStack().last().pose(),p.x,p.y,p.z).setColor(Math.clamp(tint.r*factor,0,1),Math.clamp(tint.g*factor,0,1),Math.clamp(tint.b*factor,0,1),additive?1:Math.clamp(alpha*(1-emission),0,1)).setUv(j==0||j==3?outer:inner,j<2?v0:v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,1,0);
        }
        }
    }
}