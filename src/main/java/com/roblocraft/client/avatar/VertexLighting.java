package com.roblocraft.client.avatar;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import org.joml.Vector3f;

public final class VertexLighting {
    private static final Vector3f SUN=new Vector3f(),LAMP=new Vector3f(),POSITION=new Vector3f(),NORMAL=new Vector3f(),HALF=new Vector3f();
    private static final Vector3f MC_LIGHT0=new Vector3f(.2f,1,-.7f).normalize(),MC_LIGHT1=new Vector3f(-.2f,1,.7f).normalize();
    private static final Vector3f HAND_NORMAL=new Vector3f();
    private static final class Iris {
        static final java.lang.invoke.MethodHandle IN_USE,SHADOW;
        static {
            java.lang.invoke.MethodHandle use=null,pass=null;
            try {var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");Object iris=api.getMethod("getInstance").invoke(null);var lookup=java.lang.invoke.MethodHandles.publicLookup();use=lookup.unreflect(api.getMethod("isShaderPackInUse")).bindTo(iris);pass=lookup.unreflect(api.getMethod("isRenderingShadowPass")).bindTo(iris);}
            catch(ReflectiveOperationException|RuntimeException ignored) {use=null;pass=null;}
            IN_USE=use;SHADOW=pass;
        }
    }
    private static boolean shaders;
    private static float dim=1;
    private static float lastNx=Float.NaN,lastNy,lastNz,cr,cg,cb,sr,sg,sb;
    private static int lastLight;
    private static boolean specular;
    private static final float[][] COEFFICIENTS=new float[8][11];
    private static int coefficientSlot,coefficientHint=-1;
    private static com.mojang.blaze3d.platform.NativeImage lightPixels;
    private static final LightingConsumer CONSUMER=new LightingConsumer();
    private static final ReflectionConsumer REFLECTION=new ReflectionConsumer();
    public static final net.minecraft.resources.ResourceLocation ENVIRONMENT=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("roblocraft","textures/fx/environment.png");
    /** Sun highlight strength of the mesh being drawn: 1 for plain parts, higher for glossy or metallic PBR items. */
    private static float glossScale=1;
    public static boolean debugNormals;
    public static boolean cullBack;
    public static boolean preview;
    public static boolean flatHandLighting;
    public static volatile boolean irisPlaceBypassed;
    public static void initialize() {
        com.roblocraft.client.lighting.RbxRender.initialize();
        WorldRenderEvents.START.register(c->prepare(c.tickCounter().getGameTimeDeltaPartialTick(false)));
    }
    public static boolean shaderPackInUse() {
        if (irisPlaceBypassed) return false;
        try {return Iris.IN_USE!=null&&(boolean)Iris.IN_USE.invokeExact();}catch(Throwable e){return false;}
    }
    public static boolean shadowPass() {
        if(!shaders)return false;
        try {return Iris.SHADOW!=null&&(boolean)Iris.SHADOW.invokeExact();}catch(Throwable e){return false;}
    }
    private static void prepare(float partial) {
        shaders=shaderPackInUse();
        lastNx=Float.NaN;for(var cached:COEFFICIENTS)cached[0]=Float.NaN;lightPixels=((com.roblocraft.mixin.client.LightTextureAccess)Minecraft.getInstance().gameRenderer.lightTexture()).roblocraft$pixels();
        com.roblocraft.client.lighting.RbxLighting.prepare(partial);
        SUN.set(com.roblocraft.client.lighting.RbxLighting.LIGHT);LAMP.set(com.roblocraft.client.lighting.RbxLighting.KEY);
        dim=com.roblocraft.client.lighting.RbxLighting.skyDim;
    }
    public static void vertex(VertexConsumer out,PoseStack.Pose pose,float x,float y,float z,float u,float v,float nx,float ny,float nz,float r,float g,float b,float alpha,int light,boolean neon) {
        pose.pose().transformPosition(x,y,z,POSITION);pose.transformNormal(nx,ny,nz,NORMAL);
        if(flatHandLighting&&!shaders)NORMAL.set(HAND_NORMAL);
        out.addVertex(POSITION.x,POSITION.y,POSITION.z);write(out,r,g,b,alpha,light,neon);
        out.setUv(u,v).setOverlay(com.roblocraft.client.lighting.RbxRender.overlay()).setLight(light).setNormal(NORMAL.x,NORMAL.y,NORMAL.z);
    }
    public static void transformed(VertexConsumer out,Vector3f position,Vector3f normal,float r,float g,float b,float alpha,int light,boolean neon) {
        POSITION.set(position);NORMAL.set(normal);out.addVertex(position.x,position.y,position.z);write(out,r,g,b,alpha,light,neon);
    }
    private static void write(VertexConsumer out,float r,float g,float b,float a,int light,boolean neon) {out.setColor(color(r,g,b,a,light,neon));}
    private static int color(float r,float g,float b,float a,int light,boolean neon) {
        if(com.roblocraft.client.lighting.RbxRender.lit()){/* rbx_part lights it */}
        else if(preview){r=r*.765f+.0425f;g=g*.765f+.0425f;b=b*.765f+.0425f;}
        else if(debugNormals){r=NORMAL.x*.5f+.5f;g=NORMAL.y*.5f+.5f;b=NORMAL.z*.5f+.5f;}
        else
        if(!shaders&&!neon&&!com.roblocraft.client.lighting.RbxRender.lit()) {
            if(lastLight!=light||lastNx!=NORMAL.x||lastNy!=NORMAL.y||lastNz!=NORMAL.z) {
                lastLight=light;lastNx=NORMAL.x;lastNy=NORMAL.y;lastNz=NORMAL.z;
                float[] hit=null;
                if(coefficientHint>=0){var cached=COEFFICIENTS[coefficientHint];if(cached[0]==NORMAL.x&&cached[1]==NORMAL.y&&cached[2]==NORMAL.z&&cached[3]==light)hit=cached;}
                else for(var cached:COEFFICIENTS)if(cached[0]==NORMAL.x&&cached[1]==NORMAL.y&&cached[2]==NORMAL.z&&cached[3]==light){hit=cached;break;}
                if(hit!=null){cr=hit[4];cg=hit[5];cb=hit[6];sr=hit[7];sg=hit[8];sb=hit[9];specular=hit[10]!=0;}
                else {
                float sky=LightTexture.sky(light)/15f,block=LightTexture.block(light)/15f;
                float inv=1-sky,inv2=inv*inv;
                float ambient=.98824f*(1-inv2*inv2)*.502f*dim,vis=Math.clamp((sky*15-12)/3,0,1);
                float d=NORMAL.dot(SUN),diff=(Math.max(d,0)+.4f*Math.max(-d,0))*vis;
                specular=d>0;
                float torch=block/(4-3*block);
                float vanilla=Math.min(1,.4f+.6f*(Math.max(0,NORMAL.dot(MC_LIGHT0))+Math.max(0,NORMAL.dot(MC_LIGHT1))));
                int texel=lightPixels.getPixelRGBA(LightTexture.block(light),LightTexture.sky(light));
                float vr=Math.max(.01f,vanilla*(texel&255)/255f),vg=Math.max(.01f,vanilla*(texel>>>8&255)/255f),vb=Math.max(.01f,vanilla*(texel>>>16&255)/255f);
                cr=(ambient+torch+LAMP.x*diff)/vr;cg=(ambient+torch*((torch*.6f+.4f)*.6f+.4f)+LAMP.y*diff)/vg;cb=(ambient+torch*(torch*torch*.6f+.4f)+LAMP.z*diff)/vb;
                sr=.4f*vis*LAMP.x/vr;sg=.4f*vis*LAMP.y/vg;sb=.4f*vis*LAMP.z/vb;
                var cached=COEFFICIENTS[coefficientHint>=0?coefficientHint:coefficientSlot++&7];cached[0]=NORMAL.x;cached[1]=NORMAL.y;cached[2]=NORMAL.z;cached[3]=light;cached[4]=cr;cached[5]=cg;cached[6]=cb;cached[7]=sr;cached[8]=sg;cached[9]=sb;cached[10]=specular?1:0;
                }
            }
            float spec=0;
            if(specular){HALF.set(POSITION).negate();if(HALF.lengthSquared()>1e-12f)HALF.normalize();HALF.add(SUN).normalize();float h=Math.max(0,NORMAL.dot(HALF)),h2=h*h,h4=h2*h2;spec=h4*h4*h;}
            float shine=spec*glossScale;r=Math.max(r*cr+sr*shine,r*.8f);g=Math.max(g*cg+sg*shine,g*.8f);b=Math.max(b*cb+sb*shine,b*.8f);
        }
        return (int)(a*255)<<24|(int)(Math.clamp(r,0,1)*255)<<16|(int)(Math.clamp(g,0,1)*255)<<8|(int)(Math.clamp(b,0,1)*255);
    }
    public static int faceColor(Vector3f position,Vector3f normal,float r,float g,float b,float alpha,int light,boolean neon,int face){POSITION.set(position);NORMAL.set(normal);coefficientHint=face;int value=color(r,g,b,alpha,light,neon);coefficientHint=-1;return value;}
    public static VertexConsumer consumer(VertexConsumer out,boolean neon) {com.roblocraft.client.lighting.RbxRender.refresh();CONSUMER.out=out;CONSUMER.neon=neon;return CONSUMER;}
    private static final class LightingConsumer implements VertexConsumer {
        private VertexConsumer out;
        private boolean neon;
        private final Vector3f position=new Vector3f();
        private float r,g,b,a;
        private int light;
        public VertexConsumer addVertex(float x,float y,float z){position.set(x,y,z);out.addVertex(x,y,z);return this;}
        public VertexConsumer setColor(int r,int g,int b,int a){this.r=r/255f;this.g=g/255f;this.b=b/255f;this.a=a/255f;return this;}
        public VertexConsumer setUv(float u,float v){out.setUv(u,v);return this;}
        public VertexConsumer setUv1(int u,int v){out.setUv1(u,v);return this;}
        public VertexConsumer setUv2(int u,int v){light=u|v<<16;out.setUv2(u,v);return this;}
        public VertexConsumer setNormal(float x,float y,float z){POSITION.set(position);NORMAL.set(x,y,z);write(out,r,g,b,a,light,neon);out.setNormal(x,y,z);return this;}
    }
    public interface MeshSink {void mesh(float[] vertices,net.minecraft.client.renderer.RenderType type,PoseStack.Pose pose,float r,float g,float b,float alpha);}
    public static MeshSink meshSink;
    public static long debugDynCalls, debugDynFloats;
    /** Avatar meshes: triangles, so Iris keeps the smooth vertex normals instead of flattening each quad to its face normal. */
    public static void mesh(float[] vertices,net.minecraft.resources.ResourceLocation texture,PoseStack stack,net.minecraft.client.renderer.MultiBufferSource buffers,int light,float r,float g,float b,float alpha) {
        if(AvatarRenderType.sortedQuads(texture)){mesh(vertices,texture,stack,buffers,light,r,g,b,alpha,0);return;}
        com.roblocraft.client.lighting.RbxRender.refresh();
        if(meshSink!=null&&com.roblocraft.client.lighting.RbxRender.lit()){meshSink.mesh(vertices,com.roblocraft.client.lighting.RbxRender.partType(texture,AvatarRenderType.blend(texture,alpha),com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES,0),stack.last(),r,g,b,alpha);return;}debugDynCalls++;debugDynFloats+=vertices.length;
        var out=com.roblocraft.client.lighting.RbxRender.lit()
            ?com.roblocraft.client.lighting.RbxRender.buffer(buffers,com.roblocraft.client.lighting.RbxRender.partType(texture,AvatarRenderType.blend(texture,alpha),com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES,0))
            :com.roblocraft.client.PartRenderBatch.INSTANCE.getBuffer(buffers,AvatarRenderType.smooth(texture,alpha,cullBack));
        for(int at=0;at<vertices.length;at+=24)for(int corner=0;corner<3;corner++) {
            int i=at+corner*8;
            vertex(out,stack.last(),vertices[i],vertices[i+1],vertices[i+2],vertices[i+3],vertices[i+4],vertices[i+5],vertices[i+6],vertices[i+7],r,g,b,alpha,light,false);
        }
    }
    public static void opaqueMesh(float[] vertices,net.minecraft.resources.ResourceLocation texture,PoseStack stack,net.minecraft.client.renderer.MultiBufferSource buffers,int light,float r,float g,float b) {
        com.roblocraft.client.lighting.RbxRender.refresh();
        if(!com.roblocraft.client.lighting.RbxRender.lit()){mesh(vertices,texture,stack,buffers,light,r,g,b,1);return;}
        if(meshSink!=null){meshSink.mesh(vertices,com.roblocraft.client.lighting.RbxRender.partType(texture,false,com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES,0),stack.last(),r,g,b,1);return;}debugDynCalls++;debugDynFloats+=vertices.length;
        var out=com.roblocraft.client.lighting.RbxRender.buffer(buffers,com.roblocraft.client.lighting.RbxRender.partType(texture,false,com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES,0));
        for(int at=0;at<vertices.length;at+=24)for(int corner=0;corner<3;corner++) {
            int i=at+corner*8;
            vertex(out,stack.last(),vertices[i],vertices[i+1],vertices[i+2],vertices[i+3],vertices[i+4],vertices[i+5],vertices[i+6],vertices[i+7],r,g,b,1,light,false);
        }
    }
    public static void surfaceMesh(float[] vertices,net.minecraft.resources.ResourceLocation texture,PoseStack stack,net.minecraft.client.renderer.MultiBufferSource buffers,int light,float r,float g,float b,float alpha,boolean translucent) {
        com.roblocraft.client.lighting.RbxRender.refresh();
        if(!com.roblocraft.client.lighting.RbxRender.lit()){mesh(vertices,texture,stack,buffers,light,r,g,b,alpha);return;}
        if(meshSink!=null){meshSink.mesh(vertices,com.roblocraft.client.lighting.RbxRender.partType(texture,translucent,com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES,0),stack.last(),r,g,b,alpha);return;}debugDynCalls++;debugDynFloats+=vertices.length;
        var out=com.roblocraft.client.lighting.RbxRender.buffer(buffers,com.roblocraft.client.lighting.RbxRender.partType(texture,translucent,com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES,0));
        for(int at=0;at<vertices.length;at+=24)for(int corner=0;corner<3;corner++) {
            int i=at+corner*8;
            vertex(out,stack.last(),vertices[i],vertices[i+1],vertices[i+2],vertices[i+3],vertices[i+4],vertices[i+5],vertices[i+6],vertices[i+7],r,g,b,alpha,light,false);
        }
    }
    /** Neon: the color is boosted the way the engine's Neon shader does before bloom, (1.35 c)^4 * 4. */
    private static float neon(float c){return Math.min(1,(float)Math.pow(c*1.35f,4)*4);}
    /**
     * A mesh with the Roblox look of its part: Transparency, Reflectance, Neon, PBR gloss and an emissive layer.
     * Where rbx_part is active the look feeds it: Transparency and the mesh alpha pick the blended type, Reflectance the environment mix, gloss and metalness the sun highlight
     * (strength and tightness), Neon the emissive flag with the boosted color. Under a shader pack Neon and the glow layer stay on the vanilla entity types, because only the pack can make those glow.
     */
    public static void mesh(float[] vertices,net.minecraft.resources.ResourceLocation texture,PoseStack stack,net.minecraft.client.renderer.MultiBufferSource buffers,int light,float r,float g,float b,float alpha,Look look) {
        if(look==null||look.plain()){mesh(vertices,texture,stack,buffers,light,r,g,b,alpha);return;}
        float a=alpha*(1-look.transparency());int lit=light;boolean neon=look.neon();
        if(a<=.003f)return;
        var rbx=com.roblocraft.client.lighting.RbxRender.refresh();
        if(neon){if(!com.roblocraft.luau.client.VisualLighting.placeMaterials()){r=neon(r);g=neon(g);b=neon(b);}lit=LightTexture.FULL_BRIGHT;}
        boolean sorted=AvatarRenderType.sortedQuads(texture);
        var batch=com.roblocraft.client.PartRenderBatch.INSTANCE;
        boolean cull=cullBack&&!sorted,outer=cullBack;
        try {
            cullBack=cull;
            com.roblocraft.client.lighting.RbxRender.vanilla(neon&&com.roblocraft.client.lighting.RbxRender.packGlow());
            VertexConsumer out;
            if(com.roblocraft.client.lighting.RbxRender.lit()) {
                com.roblocraft.client.lighting.RbxRender.pbr(look.gloss(),look.metalness());
                out=com.roblocraft.client.lighting.RbxRender.buffer(buffers,com.roblocraft.client.lighting.RbxRender.partType(texture,AvatarRenderType.blend(texture,a),sorted?com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS:com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES,look.reflectance(),neon));
            } else {
                glossScale=look.gloss()>0||look.metalness()>0?.5f+1.7f*Math.max(look.gloss(),look.metalness()*.6f):1;
                out=batch.getBuffer(buffers,sorted?AvatarRenderType.texture(texture,a):AvatarRenderType.smooth(texture,a,cull));
                if(look.reflectance()>0&&rbx!=com.roblocraft.client.lighting.RbxRender.Mode.SHADOW)out=reflective(out,batch.getBuffer(buffers,AvatarRenderType.smooth(ENVIRONMENT,.5f,cull)),look.reflectance()*a);
            }
            int corners=sorted?4:3;
            for(int at=0;at<vertices.length;at+=24)for(int corner=0;corner<corners;corner++){
                int i=at+Math.min(corner,2)*8;
                vertex(out,stack.last(),vertices[i],vertices[i+1],vertices[i+2],vertices[i+3],vertices[i+4],vertices[i+5],vertices[i+6],vertices[i+7],r,g,b,a,lit,neon);
            }
            glossScale=1;
            if(look.glow()!=null&&alpha>.05f){
                // Full bright by definition, so it never goes through rbx_part: the eyes type is unlit without a pack and blooms under one.
                com.roblocraft.client.lighting.RbxRender.vanilla(true);
                var glow=batch.getBuffer(buffers,AvatarRenderType.glow(look.glow(),cull));
                for(int at=0;at<vertices.length;at+=24)for(int corner=0;corner<3;corner++){
                    int i=at+corner*8;
                    vertex(glow,stack.last(),vertices[i],vertices[i+1],vertices[i+2],vertices[i+3],vertices[i+4],vertices[i+5],vertices[i+6],vertices[i+7],1,1,1,alpha,LightTexture.FULL_BRIGHT,true);
                }
            }
        } finally {
            cullBack=outer;glossScale=1;com.roblocraft.client.lighting.RbxRender.vanilla(false);com.roblocraft.client.lighting.RbxRender.resetMaterial();
        }
    }
    public static void mesh(float[] vertices,net.minecraft.resources.ResourceLocation texture,PoseStack stack,net.minecraft.client.renderer.MultiBufferSource buffers,int light,float r,float g,float b,float alpha,float reflectance) {
        boolean outer=cullBack;cullBack=false;
        try {quads(vertices,texture,stack,buffers,light,r,g,b,alpha,reflectance);}
        finally {cullBack=outer;}
    }
    private static void quads(float[] vertices,net.minecraft.resources.ResourceLocation texture,PoseStack stack,net.minecraft.client.renderer.MultiBufferSource buffers,int light,float r,float g,float b,float alpha,float reflectance) {
        if(flatHandLighting&&!shaders) {
            var shader=net.minecraft.client.renderer.GameRenderer.getRendertypeEntityCutoutNoCullShader();
            com.mojang.blaze3d.systems.RenderSystem.setupShaderLights(shader);
            var light0=shader.LIGHT0_DIRECTION.getFloatBuffer();
            var light1=shader.LIGHT1_DIRECTION.getFloatBuffer();
            HAND_NORMAL.set(light0.get(0)+light1.get(0),light0.get(1)+light1.get(1),light0.get(2)+light1.get(2));
            if(HAND_NORMAL.lengthSquared()<1e-6f)HAND_NORMAL.set(light0.get(0),light0.get(1),light0.get(2));
            if(HAND_NORMAL.lengthSquared()<1e-6f)HAND_NORMAL.set(0,1,0);else HAND_NORMAL.normalize();
        }
        var rbx=com.roblocraft.client.lighting.RbxRender.refresh();
        boolean lit=com.roblocraft.client.lighting.RbxRender.lit();
        var out=lit?com.roblocraft.client.lighting.RbxRender.buffer(buffers,com.roblocraft.client.lighting.RbxRender.partType(texture,AvatarRenderType.blend(texture,alpha),com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,reflectance))
            :com.roblocraft.client.PartRenderBatch.INSTANCE.getBuffer(buffers,AvatarRenderType.texture(texture,alpha));
        if(!lit&&reflectance>0&&rbx!=com.roblocraft.client.lighting.RbxRender.Mode.SHADOW)out=reflective(out,com.roblocraft.client.PartRenderBatch.INSTANCE.getBuffer(buffers,net.minecraft.client.renderer.RenderType.entityTranslucent(ENVIRONMENT)),reflectance);
        for(int at=0;at<vertices.length;at+=24)for(int corner=0;corner<4;corner++) {
            int i=at+Math.min(corner,2)*8;
            vertex(out,stack.last(),vertices[i],vertices[i+1],vertices[i+2],vertices[i+3],vertices[i+4],vertices[i+5],vertices[i+6],vertices[i+7],r,g,b,alpha,light,false);
        }
    }
    public static VertexConsumer reflective(VertexConsumer out,VertexConsumer environment,float amount) {REFLECTION.out=out;REFLECTION.environment=environment;REFLECTION.amount=amount;return REFLECTION;}
    private static final class ReflectionConsumer implements VertexConsumer {
        private VertexConsumer out,environment;
        private float amount,x,y,z,a;
        private int light,overlay;
        private final Vector3f ray=new Vector3f();
        public VertexConsumer addVertex(float x,float y,float z){this.x=x;this.y=y;this.z=z;out.addVertex(x,y,z);return this;}
        public VertexConsumer setColor(int r,int g,int b,int a){this.a=a/255f;out.setColor(r,g,b,a);return this;}
        public VertexConsumer setUv(float u,float v){out.setUv(u,v);return this;}
        public VertexConsumer setUv1(int u,int v){overlay=u|v<<16;out.setUv1(u,v);return this;}
        public VertexConsumer setUv2(int u,int v){light=u|v<<16;out.setUv2(u,v);return this;}
        public VertexConsumer setNormal(float nx,float ny,float nz){
            out.setNormal(nx,ny,nz);
            ray.set(x,y,z);if(ray.lengthSquared()>1e-12f)ray.normalize();float d=ray.x*nx+ray.y*ny+ray.z*nz;ray.add(-2*d*nx,-2*d*ny,-2*d*nz);
            float mx=Math.abs(ray.x),my=Math.abs(ray.y),mz=Math.abs(ray.z),u,v;int face;
            if(mx>=my&&mx>=mz){face=ray.x>0?0:1;u=(ray.x>0?-ray.z:ray.z)/Math.max(mx,.001f);v=-ray.y/Math.max(mx,.001f);}
            else if(my>=mz){face=ray.y>0?2:3;u=ray.x/Math.max(my,.001f);v=(ray.y>0?ray.z:-ray.z)/Math.max(my,.001f);}
            else{face=ray.z>0?4:5;u=(ray.z>0?ray.x:-ray.x)/Math.max(mz,.001f);v=-ray.y/Math.max(mz,.001f);}
            u=(face+Math.clamp(u*.5f+.5f,.5f/256,1-.5f/256))/6;v=Math.clamp(v*.5f+.5f,.5f/256,1-.5f/256);
            POSITION.set(x,y,z);NORMAL.set(nx,ny,nz);environment.addVertex(x+nx*.0001f,y+ny*.0001f,z+nz*.0001f);float dim=(com.roblocraft.client.lighting.RbxLighting.REFLECT_TINT.x+com.roblocraft.client.lighting.RbxLighting.REFLECT_TINT.y+com.roblocraft.client.lighting.RbxLighting.REFLECT_TINT.z)/3f;write(environment,1,1,1,a*amount*dim,light,false);
            environment.setUv(u,v).setOverlay(overlay).setLight(light).setNormal(nx,ny,nz);return this;
        }
    }
}
