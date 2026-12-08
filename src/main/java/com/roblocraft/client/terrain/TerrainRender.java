package com.roblocraft.client.terrain;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.roblocraft.client.PartShadows;
import com.roblocraft.client.lighting.PlaceLight;
import com.roblocraft.client.lighting.RbxRender;
import com.roblocraft.luau.client.ClientHost;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.Terrain;
import com.roblocraft.terrain.TerrainGrid;
import com.roblocraft.terrain.TerrainMesher;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

public final class TerrainRender {
    private static final int UNIT_ENV=21,UNIT_BRDF=22,UNIT_SHADOW=23,UNIT_LIGHTS=27,UNIT_ATLAS=28;
    private static final float STUD=.36f,CHUNK=TerrainMesher.CHUNK_STUDS*STUD,PAD=8*STUD;
    private static final FrustumIntersection FRUSTUM=new FrustumIntersection();
    private static final Matrix4f CLIP=new Matrix4f();
    private static int program,chunkAt,studsAt,rowAt,tintAt,blendAt,albedoAt,surfaceAt,envAt,brdfAt,shadowAt,lightsAt,atlasAt;
    private static int waterProgram,waterChunkAt,waterStudsAt,waveAt,waterColorAt,waterShadeAt,framesAt,screenAt,normalsAt,sceneColorAt,sceneDepthAt,waterEnvAt,waterShadowAt,waterLightsAt,waterAtlasAt;

    private static boolean drawnInline;

    public interface Caster{void section(int vbo,int vertices,double x,double y,double z);}

    private TerrainRender(){}

    public static void initialize(){
        WorldRenderEvents.START.register(TerrainRender::start);
        WorldRenderEvents.BEFORE_ENTITIES.register(TerrainRender::inline);
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client)->client.execute(TerrainClient::reset));
    }

    private static void start(WorldRenderContext context){
        drawnInline=false;
        if(context.camera()!=null)TerrainClient.tick(context.camera().getPosition());
    }

    private static void inline(WorldRenderContext context){
        if(RbxRender.refresh()!=RbxRender.Mode.INLINE||!pending())return;
        drawnInline=true;
        draw(context.positionMatrix(),context.projectionMatrix());
    }

    public static boolean pending(){return TerrainClient.hidesBlocks()&&RbxRender.terrainShader()!=null&&!TerrainClient.SECTIONS.isEmpty();}

    public static void drawDeferred(){
        if(pending()&&!drawnInline)draw(RenderSystem.getModelViewMatrix(),RenderSystem.getProjectionMatrix());
    }

    private static void locateWater(ShaderInstance shader){
        int id=shader.getId();
        if(id==waterProgram)return;
        waterProgram=id;
        waterChunkAt=GL20.glGetUniformLocation(id,"RbxChunk");
        waterStudsAt=GL20.glGetUniformLocation(id,"RbxChunkStuds");
        waveAt=GL20.glGetUniformLocation(id,"RbxWave");
        waterColorAt=GL20.glGetUniformLocation(id,"RbxWaterColor");
        waterShadeAt=GL20.glGetUniformLocation(id,"RbxWaterShade");
        framesAt=GL20.glGetUniformLocation(id,"RbxFrames");
        screenAt=GL20.glGetUniformLocation(id,"RbxScreen");
        normalsAt=GL20.glGetUniformLocation(id,"RbxNormals");
        sceneColorAt=GL20.glGetUniformLocation(id,"RbxSceneColor");
        sceneDepthAt=GL20.glGetUniformLocation(id,"RbxSceneDepth");
        waterEnvAt=GL20.glGetUniformLocation(id,"RbxEnvMap");
        waterShadowAt=GL20.glGetUniformLocation(id,"RbxShadowMap");
        waterLightsAt=GL20.glGetUniformLocation(id,"RbxLightMap");
        waterAtlasAt=GL20.glGetUniformLocation(id,"RbxLightAtlas");
    }

    public static void drawWater(){
        ShaderInstance shader=RbxRender.waterShader();
        if(shader==null||!TerrainClient.hidesBlocks())return;
        boolean any=false;
        for(TerrainClient.Section s:TerrainClient.SECTIONS.values())if(s.waterCount>0){any=true;break;}
        if(!any||!TerrainWater.ready())return;
        var env=ClientHost.env();
        Instance terrain=env==null||env.service("Workspace")==null?null:env.service("Workspace").findFirstChild("Terrain",false);
        TerrainWater.update(terrain instanceof Terrain t?t:null);
        int sceneColor=RbxRender.sceneColorTexture(),sceneDepth=RbxRender.sceneDepthTexture();
        var camera=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        var main=Minecraft.getInstance().getMainRenderTarget();
        Matrix4f view=RenderSystem.getModelViewMatrix(),projection=RenderSystem.getProjectionMatrix();
        locateWater(shader);
        int oldVao=GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING),oldArray=GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        boolean cull=GL11.glIsEnabled(GL11.GL_CULL_FACE),blend=GL11.glIsEnabled(GL11.GL_BLEND);
        RenderSystem.enableDepthTest();RenderSystem.depthMask(true);RenderSystem.disableBlend();RenderSystem.disableCull();
        RenderSystem.setShader(()->shader);
        RbxRender.placeUniforms(shader);
        shader.setDefaultUniforms(VertexFormat.Mode.TRIANGLES,view,projection,Minecraft.getInstance().getWindow());
        shader.apply();
        GL20.glUniform4f(waveAt,TerrainWater.frequency,TerrainWater.wavePhase,TerrainWater.waveSize,TerrainWater.lerp);
        GL20.glUniform3f(waterColorAt,TerrainWater.red,TerrainWater.green,TerrainWater.blue);
        GL20.glUniform3f(waterShadeAt,TerrainWater.slope,TerrainWater.offset,TerrainWater.reflectance);
        GL20.glUniform2f(framesAt,TerrainWater.frameA,TerrainWater.frameB);
        GL20.glUniform2f(screenAt,main.viewWidth,main.viewHeight);
        GL20.glUniform1i(normalsAt,TerrainWater.UNIT_NORMALS);
        GL20.glUniform1i(sceneColorAt,TerrainWater.UNIT_COLOR);
        GL20.glUniform1i(sceneDepthAt,TerrainWater.UNIT_DEPTH);
        GL20.glUniform1i(waterEnvAt,UNIT_ENV);
        GL20.glUniform1i(waterShadowAt,UNIT_SHADOW);
        GL20.glUniform1i(waterLightsAt,UNIT_LIGHTS);
        GL20.glUniform1i(waterAtlasAt,UNIT_ATLAS);
        TerrainWater.bind();
        bind(TerrainWater.UNIT_COLOR,sceneColor);
        bind(TerrainWater.UNIT_DEPTH,sceneDepth);
        bind(UNIT_ENV,PlaceLight.environment());
        bind(UNIT_SHADOW,PartShadows.texture());
        bind(UNIT_LIGHTS,com.roblocraft.client.lighting.RbxLights.texture());
        bind(UNIT_ATLAS,com.roblocraft.client.LightShadows.texture());
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        CLIP.set(projection).mul(view);
        FRUSTUM.set(CLIP,false);
        for(TerrainClient.Section s:TerrainClient.SECTIONS.values()){
            if(s.waterCount==0)continue;
            float x=(float)(s.cx*(double)CHUNK-camera.x),y=(float)(s.cy*(double)CHUNK-camera.y),z=(float)(s.cz*(double)CHUNK-camera.z);
            if(!FRUSTUM.testAab(x-PAD,y-PAD,z-PAD,x+CHUNK+PAD,y+CHUNK+PAD,z+CHUNK+PAD))continue;
            GL20.glUniform3f(waterChunkAt,x,y,z);
            GL20.glUniform3f(waterStudsAt,s.cx*(float)TerrainMesher.CHUNK_STUDS,s.cy*(float)TerrainMesher.CHUNK_STUDS,s.cz*(float)TerrainMesher.CHUNK_STUDS);
            GL30.glBindVertexArray(s.waterVao);
            GL11.glDrawArrays(GL11.GL_TRIANGLES,0,s.waterCount);
        }
        GL30.glBindVertexArray(oldVao);GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,oldArray);
        shader.clear();
        if(cull)RenderSystem.enableCull();
        if(blend)RenderSystem.enableBlend();
        RbxRender.sceneChanged();
    }

    public static void sections(Caster caster){
        for(TerrainClient.Section s:TerrainClient.SECTIONS.values())if(s.count>0)caster.section(s.vbo,s.count,s.cx*(double)CHUNK,s.cy*(double)CHUNK,s.cz*(double)CHUNK);
    }

    private static void locate(ShaderInstance shader){
        int id=shader.getId();
        if(id==program)return;
        program=id;
        chunkAt=GL20.glGetUniformLocation(id,"RbxChunk");
        studsAt=GL20.glGetUniformLocation(id,"RbxChunkStuds");
        rowAt=GL20.glGetUniformLocation(id,"RbxRow");
        tintAt=GL20.glGetUniformLocation(id,"RbxTint");
        blendAt=GL20.glGetUniformLocation(id,"RbxBlend");
        albedoAt=GL20.glGetUniformLocation(id,"RbxAlbedo");
        surfaceAt=GL20.glGetUniformLocation(id,"RbxSurfaceMap");
        envAt=GL20.glGetUniformLocation(id,"RbxEnvMap");
        brdfAt=GL20.glGetUniformLocation(id,"RbxBrdfMap");
        shadowAt=GL20.glGetUniformLocation(id,"RbxShadowMap");
        lightsAt=GL20.glGetUniformLocation(id,"RbxLightMap");
        atlasAt=GL20.glGetUniformLocation(id,"RbxLightAtlas");
        emissiveAt=GL20.glGetUniformLocation(id,"RbxEmissiveMap");
    }

    private static int emissiveAt;

    private static void draw(Matrix4f view,Matrix4f projection){
        ShaderInstance shader=RbxRender.terrainShader();
        var env=ClientHost.env();
        Instance terrain=env==null||env.service("Workspace")==null?null:env.service("Workspace").findFirstChild("Terrain",false);
        TerrainTextures.refresh(TerrainClient.GRID.materials(),terrain instanceof Terrain t?t:null);
        var camera=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        locate(shader);
        int oldVao=GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING),oldArray=GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        boolean cull=GL11.glIsEnabled(GL11.GL_CULL_FACE),blend=GL11.glIsEnabled(GL11.GL_BLEND);
        RenderSystem.enableDepthTest();RenderSystem.depthMask(true);RenderSystem.disableBlend();RenderSystem.enableCull();
        RenderSystem.setShader(()->shader);
        RbxRender.placeUniforms(shader);
        shader.setDefaultUniforms(VertexFormat.Mode.TRIANGLES,view,projection,Minecraft.getInstance().getWindow());
        shader.apply();
        GL20.glUniform4fv(rowAt,TerrainTextures.rows());
        GL20.glUniform4fv(tintAt,TerrainTextures.tints());
        GL20.glUniform4fv(blendAt,TerrainTextures.blends());
        GL20.glUniform1i(albedoAt,TerrainTextures.UNIT_ALBEDO);
        GL20.glUniform1i(surfaceAt,TerrainTextures.UNIT_SURFACE);
        GL20.glUniform1i(emissiveAt,TerrainTextures.UNIT_EMISSIVE);
        GL20.glUniform1i(envAt,UNIT_ENV);
        GL20.glUniform1i(brdfAt,UNIT_BRDF);
        GL20.glUniform1i(shadowAt,UNIT_SHADOW);
        GL20.glUniform1i(lightsAt,UNIT_LIGHTS);
        GL20.glUniform1i(atlasAt,UNIT_ATLAS);
        TerrainTextures.bind();
        bind(UNIT_ENV,PlaceLight.environment());
        bind(UNIT_BRDF,PlaceLight.brdf());
        bind(UNIT_SHADOW,PartShadows.texture());
        bind(UNIT_LIGHTS,com.roblocraft.client.lighting.RbxLights.texture());
        bind(UNIT_ATLAS,com.roblocraft.client.LightShadows.texture());
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        CLIP.set(projection).mul(view);
        FRUSTUM.set(CLIP,false);
        for(TerrainClient.Section s:TerrainClient.SECTIONS.values()){
            if(s.count==0)continue;
            float x=(float)(s.cx*(double)CHUNK-camera.x),y=(float)(s.cy*(double)CHUNK-camera.y),z=(float)(s.cz*(double)CHUNK-camera.z);
            if(!FRUSTUM.testAab(x-PAD,y-PAD,z-PAD,x+CHUNK+PAD,y+CHUNK+PAD,z+CHUNK+PAD))continue;
            GL20.glUniform3f(chunkAt,x,y,z);
            GL20.glUniform3f(studsAt,s.cx*(float)TerrainMesher.CHUNK_STUDS,s.cy*(float)TerrainMesher.CHUNK_STUDS,s.cz*(float)TerrainMesher.CHUNK_STUDS);
            GL30.glBindVertexArray(s.vao);
            GL11.glDrawArrays(GL11.GL_TRIANGLES,0,s.count);
        }
        shader.clear();
        GL30.glBindVertexArray(oldVao);GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,oldArray);
        if(!cull)RenderSystem.disableCull();
        if(blend)RenderSystem.enableBlend();
    }

    public static boolean hasGrass(){
        if(!pending())return false;
        for(TerrainClient.Section s:TerrainClient.SECTIONS.values())if(s.grass!=null||s.grassCount>0||s.grassHiresCount>0)return true;
        return false;
    }

    public static void drawGrass(boolean hires){
        if(!pending())return;
        var env=ClientHost.env();
        Instance terrain=env==null||env.service("Workspace")==null?null:env.service("Workspace").findFirstChild("Terrain",false);
        if(!(terrain instanceof Terrain placed))return;
        int oldVao=GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING),oldArray=GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        boolean cull=GL11.glIsEnabled(GL11.GL_CULL_FACE),blend=GL11.glIsEnabled(GL11.GL_BLEND);
        TerrainGrass.draw(RenderSystem.getModelViewMatrix(),RenderSystem.getProjectionMatrix(),Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(),placed,hires);
        GL30.glBindVertexArray(oldVao);GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER,oldArray);
        if(!cull)RenderSystem.disableCull();
        if(blend)RenderSystem.enableBlend();
    }

    private static void bind(int unit,int texture){
        GL13.glActiveTexture(GL13.GL_TEXTURE0+unit);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D,texture);
    }
}
