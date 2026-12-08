package com.roblocraft.client.gear;

import com.mojang.blaze3d.vertex.*;
import com.roblocraft.client.avatar.*;
import com.roblocraft.gear.*;
import net.fabricmc.fabric.api.client.rendering.v1.*;
import net.minecraft.client.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

import net.minecraft.world.item.ItemStack;
import org.joml.*;
import java.lang.Math;
import java.util.*;

public final class GearRenderer extends EntityRenderer<GearProjectile> {
    private static final ResourceLocation WHITE=GearServer.id("textures/avatar/white.png");
    public GearRenderer(EntityRendererProvider.Context context){super(context);shadowRadius=.18f;}
    public static void initialize(){
        EntityRendererRegistry.register(GearServer.PROJECTILE,GearRenderer::new);
        for(var entry:GearServer.ITEMS.entrySet())HeldItemTransform.register(entry.getValue(),(stack,left)->{
            var mc=Minecraft.getInstance();boolean alt=false;if(mc.player!=null){if(entry.getKey()==GearKind.SWORD||com.roblocraft.gear.impl.ClassicSwordGear.family(entry.getKey()))alt=GearClientState.out(mc.player.getId());else{var behavior=GearClientBehaviors.get(entry.getKey());alt=behavior!=null&&behavior.altGrip(mc.player.getId());}}return entry.getKey().grip(alt).invert();
        });
        WorldRenderEvents.AFTER_ENTITIES.register(context->{
            if(context.matrixStack()==null||context.consumers()==null)return;
            var stack=context.matrixStack();
            var mc=Minecraft.getInstance();
            for(GearClientBehavior behavior:GearClientBehaviors.all())behavior.render(context,GearHands.held(mc.player,behavior.kind));
            if(mc.player!=null&&(GearServer.holding(mc.player)||GearClient.mcMode(mc)&&mc.player.getOffhandItem().getItem() instanceof GearItem)){
                var item=GearHands.stack(mc.player,GearClientState.down?GearClient.activeSlot():GearServer.holding(mc.player)?mc.player.getInventory().selected:net.minecraft.world.entity.player.Inventory.SLOT_OFFHAND);
                if(!(item.getItem() instanceof GearItem gear))return;var kind=gear.kind;float partial=context.tickCounter().getGameTimeDeltaPartialTick(false);
                org.joml.Matrix4f frame=null;org.joml.Vector3f size=null;
                // HammerTool::render3dAdorn marks the part under the cursor SELECT_LIMIT; PartDragTool::render3dAdorn marks the held part SELECT_NORMAL (Clone, Move); Grab draws nothing
                if(kind==GearKind.HAMMER&&GearClient.valid(kind)){
                    if(GearClient.hit() instanceof net.minecraft.world.phys.EntityHitResult hit&&hit.getEntity() instanceof com.roblocraft.parts.PhysicsPartEntity p){frame=frame(p,partial);size=p.size();}
                    else if(GearClient.hit() instanceof net.minecraft.world.phys.BlockHitResult hit){var pos=net.minecraft.world.phys.Vec3.atCenterOf(hit.getBlockPos());frame=new org.joml.Matrix4f().translation((float)pos.x,(float)pos.y,(float)pos.z);size=new org.joml.Vector3f(1);}
                }else if(kind==GearKind.CLONE||kind==GearKind.MOVE){var held=GearClientState.heldPart();if(held!=null){frame=frame(held,partial);size=held.size();}}
                if(frame!=null)com.roblocraft.client.fx.SelectionAdorn.render(frame,size,kind==GearKind.HAMMER,context);
            }
        });
    }
    private static org.joml.Matrix4f frame(com.roblocraft.parts.PhysicsPartEntity p,float partial){var pos=p.interpolatedPosition(partial);return new org.joml.Matrix4f().translation((float)pos.x,(float)pos.y,(float)pos.z).rotate(p.interpolatedRotation(partial));}
    public static void clear(){com.roblocraft.client.fx.FxSystem.clearBursts();}
    public static void explosion(ExplosionPayload p){com.roblocraft.client.fx.FxSystem.explosion(p);com.roblocraft.client.mob.MobBreakup.explosion(p);}
    public static void held(ItemStack item,int player,PoseStack stack,MultiBufferSource buffers,int light){
        GearKind kind=((GearItem)item.getItem()).kind;
        if(kind.buildTool())return;
        var custom=GearClientBehaviors.get(kind);if(custom!=null&&custom.renderHeld(item,player,stack,buffers,light))return;
        stack.pushPose();stack.scale(kind.scale,kind.scale,kind.scale);
        if(kind==GearKind.SUPERBALL){stack.scale(1,1,1);mesh("sphere",WHITE,0xc4281c,stack,buffers,light,1,.2f);}
        else if((kind!=GearKind.TIMEBOMB&&kind!=GearKind.FUSE_BOMB)||GearClient.mcMode(player)||enabled(item,player))body(kind,stack,buffers,light);
        stack.popPose();
    }
    public static void ground(ItemStack item,PoseStack stack,MultiBufferSource buffers,int light){
        GearKind kind=((GearItem)item.getItem()).kind;
        var custom=GearClientBehaviors.get(kind);
        if(custom instanceof com.roblocraft.client.gear.impl.ClassicSwordClientGear&&custom.renderHeld(item,-1,stack,buffers,light))return;
        stack.pushPose();stack.scale(kind.scale,kind.scale,kind.scale);
        if(kind==GearKind.SUPERBALL)mesh("sphere",WHITE,0xc4281c,stack,buffers,light,1,.2f);else body(kind,stack,buffers,light);
        stack.popPose();
    }
    private static void body(GearKind kind,PoseStack stack,MultiBufferSource buffers,int light){
        mesh(kind.mesh,GearServer.id("textures/gear/"+kind.texture.toLowerCase(java.util.Locale.ROOT)+".png"),0xffffff,stack,buffers,light,1,0);
    }
    private static boolean enabled(ItemStack item,int player){
        var mc=Minecraft.getInstance();
        var held=GearClientState.local(GearServer.instanceId(item));
        if(held!=null&&mc.level!=null)return mc.level.getGameTime()>=held.ready();
        return GearClientState.enabled(((GearItem)item.getItem()).kind,player);
    }
    private static void mesh(String name,ResourceLocation texture,int color,PoseStack stack,MultiBufferSource buffers,int light,float alpha){mesh(name,texture,color,stack,buffers,light,alpha,0);}
    public static void mesh(String name,ResourceLocation texture,int color,PoseStack stack,MultiBufferSource buffers,int light,float alpha,float reflectance){
        float[] vertices=ObjMesh.get("gear/"+name).vertices();
        float r=(color>>16&255)/255f,g=(color>>8&255)/255f,b=(color&255)/255f;
        VertexLighting.mesh(vertices,texture,stack,buffers,light,r,g,b,alpha,reflectance);
    }
    @Override public ResourceLocation getTextureLocation(GearProjectile e){return WHITE;}
    @Override public void render(GearProjectile e,float yaw,float partial,PoseStack stack,MultiBufferSource buffers,int light){
        com.roblocraft.client.lighting.RbxRender.refresh();light=com.roblocraft.client.lighting.RbxRender.shade(light,e.level(),e.getX(),e.getY(),e.getZ());
        stack.pushPose();
        if(e.kind()==GearKind.ROCKET_LAUNCHER){
            Vec3Rotation.apply(e,stack);stack.scale(.36f,.36f,1.44f);mesh("cube",GearServer.id("textures/entity/part_studs.png"),e.color(),stack,buffers,light,1);
        }else if(e.kind()==GearKind.FUSE_BOMB){
            if(!e.hidden()){stack.mulPose(e.roll());float s=.36f*e.kind().scale;stack.scale(s,s,s);mesh(e.kind().mesh,GearServer.id("textures/gear/"+e.kind().texture.toLowerCase(java.util.Locale.ROOT)+".png"),0xffffff,stack,buffers,light,1);}
        }else{if(e.kind()==GearKind.TIMEBOMB)stack.mulPose(e.roll());float r=(float)e.radius();stack.scale(r,r,r);mesh("sphere",WHITE,e.color(),stack,buffers,light,1,e.kind()==GearKind.TIMEBOMB?1:e.kind()==GearKind.SUPERBALL?.2f:0);}
        stack.popPose();super.render(e,yaw,partial,stack,buffers,light);
    }
    private static final class Vec3Rotation {
        static void apply(GearProjectile e,PoseStack stack){var v=e.getDeltaMovement();if(v.lengthSqr()>.0001)stack.mulPose(new Quaternionf().rotationTo(new Vector3f(0,0,-1),v.normalize().toVector3f()));}
    }
}
