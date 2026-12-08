package com.roblocraft.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.roblocraft.client.fx.*;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;

final class FxShaderProbe {
    static void verify(){
        var target=new TextureTarget(8,8,true,false);var memory=new ByteBufferBuilder(4096);
        RenderSystem.backupProjectionMatrix();var mv=RenderSystem.getModelViewStack();mv.pushMatrix();mv.identity();RenderSystem.applyModelViewMatrix();
        float start=RenderSystem.getShaderFogStart(),end=RenderSystem.getShaderFogEnd();
        try{
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0,8,8,0,-100,100),VertexSorting.ORTHOGRAPHIC_Z);RenderSystem.setShaderFogStart(100);RenderSystem.setShaderFogEnd(1000);
            record Case(String name,EmitterSettings.Appearance appearance,float age,int r,int g,int b,int a) {}
            var cases=java.util.List.of(
                new Case("crazy_strip_early",new EmitterSettings.Appearance("white","fire_color","fire_alpha",EmitterSettings.Shader.CRAZY,EmitterSettings.Blend.PREMULTIPLIED,.4f,.25f,.5f,.75f,1,0),.25f,64,128,191,102),
                new Case("crazy_strip_middle",new EmitterSettings.Appearance("white","fire_color","fire_alpha",EmitterSettings.Shader.CRAZY,EmitterSettings.Blend.PREMULTIPLIED,.4f,.25f,.5f,.75f,1,0),.5f,64,128,191,102),
                new Case("crazy_strip_end",new EmitterSettings.Appearance("white","fire_color","fire_alpha",EmitterSettings.Shader.CRAZY,EmitterSettings.Blend.PREMULTIPLIED,.4f,.25f,.5f,.75f,1,0),1,0,0,0,0),
                new Case("modulate_alpha",new EmitterSettings.Appearance("white","white","fire_alpha",EmitterSettings.Shader.MODULATE,EmitterSettings.Blend.ALPHA,0,.25f,.5f,.75f,.5f,0),.5f,32,64,96,128),
                new Case("add_alpha_one",new EmitterSettings.Appearance("white","white","fire_alpha",EmitterSettings.Shader.ADD,EmitterSettings.Blend.ALPHA_ONE,0,.1f,.2f,.3f,1,0),.5f,51,102,153,255),
                new Case("sparkles_premultiplied",new EmitterSettings.Appearance("white","fire_color","fire_alpha",EmitterSettings.Shader.CRAZY_SPARKLES,EmitterSettings.Blend.PREMULTIPLIED,.6f,.25f,.5f,.75f,1,0),.5f,255,255,255,153));
            for(var row:cases){
                target.setClearColor(0,0,0,0);target.clear(false);target.bindWrite(true);
                ParticleRenderType.modulate(row.appearance.r(),row.appearance.g(),row.appearance.b(),row.appearance.a());
                var b=new BufferBuilder(memory,VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
                short size=ParticleEmitter.quantizeSize(0),life=ParticleEmitter.quantizeLife(1-row.age);
                for(int corner:new int[]{0,1,3,2})b.addVertex((corner&1)*8,(corner>>1)*8,0).setColor(0,64,255,255).setUv(corner&1,corner>>1).setUv1(size,size).setUv2(0,life).setNormal(0,1,0);
                ParticleRenderType.type(row.appearance).draw(b.buildOrThrow());RenderSystem.bindTexture(target.getColorTextureId());
                try(var image=new NativeImage(8,8,false)){image.downloadTexture(0,false);int pixel=image.getPixelRGBA(4,4);int r=pixel&255,g=pixel>>>8&255,blue=pixel>>>16&255,a=pixel>>>24&255;
                    boolean ok=Math.abs(r-row.r)<=2&&Math.abs(g-row.g)<=2&&Math.abs(blue-row.b)<=2&&Math.abs(a-row.a)<=2;
                    AutotestResults.check("fx","shader_"+row.name,ok,r+","+g+","+blue+","+a);
                }
            }
            var depthTarget=new TextureTarget(64,64,true,false);
            try{
                var projection=new Matrix4f().setPerspective((float)Math.PI/2,1,.1f,100);
                RenderSystem.setProjectionMatrix(projection,VertexSorting.DISTANCE_TO_ORIGIN);
                var plane=projection.transform(new org.joml.Vector4f(0,0,-3,1));double occluderDepth=(plane.z/plane.w+1)/2;
                int baseline=0;
                for(int offset:new int[]{0,4,-4}){
                    for(boolean occluded:new boolean[]{false,true}){
                        depthTarget.setClearColor(0,0,0,0);depthTarget.clear(false);depthTarget.bindWrite(true);
                        org.lwjgl.opengl.GL11.glClearDepth(occluded?occluderDepth:1);org.lwjgl.opengl.GL11.glClear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT);org.lwjgl.opengl.GL11.glClearDepth(1);
                        ParticleRenderType.modulate(1,1,1,1);
                        var b=new BufferBuilder(memory,VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
                        short size=ParticleEmitter.quantizeSize(0),life=ParticleEmitter.quantizeLife(.75f);
                        for(int corner:new int[]{0,1,3,2})b.addVertex(((corner&1)*2-1),((corner>>1)*2-1),-4).setColor(0,64,255,255).setUv(.5f,.5f).setUv1(size,size).setUv2(0,life).setNormal(0,1,0);
                        ParticleRenderType.type(new EmitterSettings.Appearance("white","white","fire_alpha",EmitterSettings.Shader.ADD,EmitterSettings.Blend.ADDITIVE,0,1,1,1,1,offset)).draw(b.buildOrThrow());RenderSystem.bindTexture(depthTarget.getColorTextureId());
                        int pixels=0;
                        try(var image=new NativeImage(64,64,false)){image.downloadTexture(0,false);for(int x=0;x<64;x++)for(int y=0;y<64;y++)if((image.getPixelRGBA(x,y)&255)>0)pixels++;}
                        if(offset==0&&!occluded)baseline=pixels;
                        boolean ok=occluded?(offset>0?pixels==baseline:pixels==0):pixels==baseline&&pixels>0;
                        AutotestResults.check("fx","shader_zoffset_"+offset+"_"+occluded,ok,pixels+" baseline="+baseline);
                    }
                }
            }finally{depthTarget.destroyBuffers();}

        }finally{memory.close();target.destroyBuffers();RenderSystem.setShaderFogStart(start);RenderSystem.setShaderFogEnd(end);mv.popMatrix();RenderSystem.applyModelViewMatrix();RenderSystem.restoreProjectionMatrix();Minecraft.getInstance().getMainRenderTarget().bindWrite(true);}
    }
}
