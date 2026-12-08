package com.roblocraft.client;

import com.mojang.blaze3d.vertex.*;
import com.roblocraft.client.avatar.AvatarRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import java.util.LinkedHashMap;

final class FirstPersonArmProbe {
    static void verify(Minecraft mc) {
        try(var storage=new ByteBufferBuilder(256)) {
            var buffers=new RecordingBuffers(storage);
            AvatarRenderer.render(mc.player,1,new PoseStack(),buffers,LightTexture.FULL_BRIGHT,false);
            int arms=buffers.armVertices;
            boolean hidden=buffers.lowestArmY>.5f&&!buffers.head;
            buffers.vertices=0;
            new ItemInHandRenderer(mc,mc.getEntityRenderDispatcher(),mc.getItemRenderer()).renderHandsWithItems(1,new PoseStack(),buffers,mc.player,LightTexture.FULL_BRIGHT);
            AutotestResults.check("avatar","first_person_r6_arms_without_vanilla",arms>0&&hidden&&buffers.vertices==0,"armVertices="+arms+" lowestY="+buffers.lowestArmY+" head="+buffers.head+" vanillaVertices="+buffers.vertices);
        }
    }
    private static final class RecordingBuffers extends MultiBufferSource.BufferSource {
        int vertices,armVertices;boolean head;float lowestArmY=Float.POSITIVE_INFINITY;
        RecordingBuffers(ByteBufferBuilder storage){super(storage,new LinkedHashMap<>());}
        @Override public VertexConsumer getBuffer(RenderType type) {
            boolean arm=type.toString().contains("textures/avatar/white.png");
            if(type.toString().contains("face_classic"))head=true;
            return new VertexConsumer() {
                public VertexConsumer addVertex(float x,float y,float z){vertices++;if(arm){armVertices++;lowestArmY=Math.min(lowestArmY,y);}return this;}
                public VertexConsumer setColor(int r,int g,int b,int a){return this;}
                public VertexConsumer setUv(float u,float v){return this;}
                public VertexConsumer setUv1(int u,int v){return this;}
                public VertexConsumer setUv2(int u,int v){return this;}
                public VertexConsumer setNormal(float x,float y,float z){return this;}
            };
        }
    }
}
