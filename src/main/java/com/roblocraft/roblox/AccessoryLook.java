package com.roblocraft.roblox;

import com.google.gson.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.*;
import org.joml.Matrix4f;

/**
 * What an accessory handle (MeshPart or SpecialMesh with a Part) looks like, shared by the R6 and R15 builders: which texture wins, the part color tint,
 * Transparency, Reflectance, the Material (Neon is full bright, glass and force field are see-through, metals are shiny) and the SurfaceAppearance PBR maps.
 * Also collects the lights and particle emitters the accessory carries.
 */
final class AccessoryLook {
    /** Enum.Material values the avatar renderer treats specially. */
    static final int NEON=288,GLASS=1568,FORCE_FIELD=1584,FOIL=1072,METAL=1088,DIAMOND_PLATE=1056,CORRODED_METAL=1040;
    record Result(BufferedImage texture,int tint,boolean textured,BuiltAvatar.Surface surface,boolean material) {}
    record RawEffect(String kind,JsonObject props,BufferedImage texture,float[] cframe) {}

    /**
     * Precedence as in the engine: a SurfaceAppearance child replaces the TextureID of a MeshPart; a SpecialMesh's own TextureId is used by mesh handles of old accessories.
     * A textured mesh ignores the part color (it is the default grey on almost every hat) while an untextured one takes it; VertexColor always multiplies.
     */
    static Result of(AvatarPipeline pipeline,RbxModel.Node handle,RbxModel.Node special) throws IOException {
        int partColor=AvatarPipeline.partColor(handle);
        float transparency=handle.properties.get("Transparency") instanceof Number n?Math.clamp(n.floatValue(),0,1):0,reflectance=handle.properties.get("Reflectance") instanceof Number n?Math.clamp(n.floatValue(),0,1):0;
        int material=handle.properties.get("Material") instanceof Number n?n.intValue():256;
        BufferedImage texture=null;boolean textured=false;int tint=0xffffff;
        float gloss=0,metalness=0;BufferedImage glow=null,normal=null,specular=null;
        RbxModel.Node surface=null;for(var child:handle.children)if(child.className.equals("SurfaceAppearance")){surface=child;break;}
        if(surface!=null){
            var maps=Pbr.read(pipeline,surface);
            if(maps.any()){
                var baked=Pbr.bake(maps,partColor);
                if(maps.color()!=null){texture=baked.color();textured=true;tint=0xffffff;}
                else{
                    // No color map: the part color shows, tinted by the SurfaceAppearance color.
                    tint=multiplyColor(partColor,maps.tint());
                }
                gloss=baked.gloss();metalness=baked.metalness();glow=baked.glow();normal=baked.normal();specular=baked.specular();
                if(maps.alphaMode()==Pbr.TRANSPARENCY&&maps.color()==null)texture=null;
            }
        }
        if(texture==null){
            var own=pipeline.optionalImage(AvatarPipeline.property(handle,"TextureID","TextureId"));
            if(own==null&&special!=null&&special!=handle)own=pipeline.optionalImage(AvatarPipeline.property(special,"TextureId","TextureID"));
            if(own!=null){texture=own;textured=true;tint=0xffffff;}
        }
        boolean patterned=false;
        if(texture==null){
            texture=AvatarPipeline.white();textured=false;tint=tint==0xffffff?partColor:tint;
            // A classic material pattern on an untextured mesh; the builders re-project the mesh UVs for it.
            if(MaterialSkin.has(material)){texture=MaterialSkin.detail(material);patterned=true;}
        }
        if(special!=null)tint=AvatarPipeline.multiply(tint,special.properties.get("VertexColor"));
        boolean neon=material==NEON;
        // Classic materials: glass and force field are see-through, bare metals are shiny.
        if(material==GLASS){transparency=Math.max(transparency,.4f);reflectance=Math.max(reflectance,.15f);}
        else if(material==FORCE_FIELD){transparency=Math.max(transparency,.55f);neon=true;}
        else if(material==FOIL||material==METAL||material==DIAMOND_PLATE||material==CORRODED_METAL){gloss=Math.max(gloss,.45f);if(metalness<=0&&!textured)metalness=.6f;}
        var look=new BuiltAvatar.Surface(transparency,reflectance,neon,gloss,metalness,glow,normal,specular);
        return new Result(texture,tint,textured,look.plain()?BuiltAvatar.Surface.NONE:look,patterned);
    }
    private static int multiplyColor(int color,float[] tint){return Math.round((color>>16&255)*tint[0])<<16|Math.round((color>>8&255)*tint[1])<<8|Math.round((color&255)*tint[2]);}

    private static final Set<String> LIGHTS=Set.of("PointLight","SpotLight","SurfaceLight"),EMITTERS=Set.of("ParticleEmitter","Fire","Smoke","Sparkles","Beam","Trail");
    /** Lights and emitters below an accessory's handle, with their frame inside the handle (an Attachment parent supplies its CFrame; the handle itself is the origin). */
    static List<RawEffect> effects(AvatarPipeline pipeline,RbxModel.Node handle) {
        List<RawEffect> out=new ArrayList<>();
        Deque<RbxModel.Node> stack=new ArrayDeque<>(handle.children);
        while(!stack.isEmpty()){
            var node=stack.pop();stack.addAll(node.children);
            boolean light=LIGHTS.contains(node.className),emitter=EMITTERS.contains(node.className);if(!light&&!emitter)continue;
            if(node.properties.get("Enabled") instanceof Boolean enabled&&!enabled)continue;
            float[] frame={0,0,0,1,0,0,0,1,0,0,0,1};
            if(node.parent!=null&&node.parent.className.equals("Attachment")&&node.parent.properties.get("CFrame") instanceof double[] cf&&cf.length>=12)for(int i=0;i<12;i++)frame[i]=(float)cf[i];
            else if(node.parent!=handle&&node.parent!=null&&!node.parent.className.equals("Attachment"))continue;
            var props=json(node);BufferedImage texture=null;
            if(node.className.equals("Beam")||node.className.equals("Trail")){
                // The two attachments the ribbon runs between, as CFrames in handle space.
                double[] a0=attachment(handle,node.properties.get("Attachment0")),a1=attachment(handle,node.properties.get("Attachment1"));
                if(a0==null||a1==null)continue;
                JsonArray array0=new JsonArray(),array1=new JsonArray();for(double d:a0)array0.add(d);for(double d:a1)array1.add(d);props.add("A0",array0);props.add("A1",array1);
                frame=new float[]{0,0,0,1,0,0,0,1,0,0,0,1};
            }
            if(node.className.equals("ParticleEmitter")||node.className.equals("Beam")||node.className.equals("Trail")){
                long id=AvatarPipeline.id(node.properties.get("Texture"));
                if(id>0)try{texture=pipeline.dependencyImage(node.properties.get("Texture"));}catch(IOException|RuntimeException e){com.roblocraft.Roblocraft.LOGGER.info("Particle texture {} unavailable: {}",id,e.toString());}
            }
            out.add(new RawEffect(node.className,props,texture,frame));
            if(out.size()>=16)break;
        }
        return out;
    }
    /** The CFrame of the Attachment a Beam or Trail property refers to (by referent), searched from the accessory's root, or null. */
    private static double[] attachment(RbxModel.Node handle,Object referent){
        if(!(referent instanceof Number n))return null;
        var root=handle;while(root.parent!=null)root=root.parent;
        Deque<RbxModel.Node> stack=new ArrayDeque<>(List.of(root));
        while(!stack.isEmpty()){
            var node=stack.pop();stack.addAll(node.children);
            if(node.ref==n.intValue()&&node.className.equals("Attachment")&&node.properties.get("CFrame") instanceof double[] cf&&cf.length>=12)return cf;
        }
        return null;
    }
    private static JsonObject json(RbxModel.Node node){
        var o=new JsonObject();
        for(var e:node.properties.entrySet()){
            Object v=e.getValue();if(e.getKey().equals("Name")||v==null)continue;
            if(v instanceof Number n)o.addProperty(e.getKey(),n);else if(v instanceof Boolean b)o.addProperty(e.getKey(),b);else if(v instanceof String s)o.addProperty(e.getKey(),s);
            else if(v instanceof double[] d){var a=new JsonArray();for(double x:d)a.add(x);o.add(e.getKey(),a);}
        }
        return o;
    }
    /** Effect frame in part space: the accessory's handle frame times the effect's own frame inside the handle. */
    static Matrix4f frame(Matrix4f handleFrame,float[] cframe){return new Matrix4f(handleFrame).mul(AvatarPipeline.cframe(toDouble(cframe)));}
    private static double[] toDouble(float[] f){double[] d=new double[f.length];for(int i=0;i<f.length;i++)d[i]=f[i];return d;}
}
