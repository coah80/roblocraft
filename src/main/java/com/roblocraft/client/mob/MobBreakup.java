package com.roblocraft.client.mob;

import com.mojang.blaze3d.vertex.*;
import com.roblocraft.client.ui.*;
import com.roblocraft.client.gear.impl.HyperlaserGunClientGear;
import com.roblocraft.physics.*;
import com.roblocraft.avatar.AvatarSoundEvents;
import com.roblocraft.Roblocraft;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.sounds.SoundSource;
import org.joml.*;
import java.lang.Math;
import java.util.*;

public final class MobBreakup {
    private record Piece(com.roblocraft.parts.MobPieceEntity entity,UUID owner,RigidBox body,List<ModelPart.Cube> cubes,Vector3f center,Vector3f scale,ResourceLocation texture,int light,long birth){}
    private static final List<Piece> PIECES=new ArrayList<>();
    private static final Map<Integer,Piece> RENDER_PIECES=new HashMap<>();
    /** Pieces are captured while the dying mob renders, inside LevelRenderer's walk over the level's entities; adding or removing entities there corrupts that walk (a null entity reaches the dispatcher), so both wait for the start of the next frame. */
    private static final List<com.roblocraft.parts.MobPieceEntity> PENDING_ADD=new ArrayList<>();
    private static final List<Piece> PENDING_RETIRE=new ArrayList<>();
    private record Blast(net.minecraft.world.phys.Vec3 center,double radius,double pressure,long time){}
    private static final List<Blast> BLASTS=new ArrayList<>();
    private static int nextEntityId=-1000000;
    private static final Map<UUID,Long> CAPTURED=new HashMap<>();
    public static final Map<UUID,Integer> COUNTS=new HashMap<>();
    public static int sounds;
    private static ClientLevel level;
    private static PhysicsWorld world;
    private static LivingEntity capturing;
    private static ResourceLocation texture;
    private static int light,id;
    private static double maxFrameMs;
    private static long lastFrame,debrisClock,debrisTick;
    private static ClientVoxels voxels;
    private static boolean primed;
    public static boolean eligible(LivingEntity e){return !HyperlaserGunClientGear.dematerializing(e)&&CoreGui.robloxMode()&&!(e instanceof Player||e instanceof ArmorStand||e instanceof EnderDragon||e instanceof WitherBoss)&&Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e) instanceof LivingEntityRenderer;}
    /** Roblox explosions fling a dying mob's pieces one by one (Explosion.cpp doBlast) instead of the whole entity. */
    public static void explosion(com.roblocraft.gear.ExplosionPayload p){if(p.pressure()>0)BLASTS.add(new Blast(p.center(),p.radius(),p.pressure(),System.nanoTime()));}
    private static void blast(UUID owner){
        long now=System.nanoTime();BLASTS.removeIf(b->now-b.time>2_000_000_000L);
        for(var b:BLASTS)for(var p:PIECES){
            if(!p.owner.equals(owner)||!com.roblocraft.gear.GearRules.radiusAllowed(p.body.radius,b.radius))continue;
            var box=p.body.bounds();
            if(!com.roblocraft.gear.GearMath.cube(box.minX(),box.minY(),box.minZ(),box.maxX(),box.maxY(),box.maxZ(),b.center.x,b.center.y,b.center.z,b.radius))continue;
            com.roblocraft.gear.RobloxExplosion.blast(p.body,new Vector3d(p.body.position).sub(b.center.x,b.center.y,b.center.z),b.pressure);
        }
    }
    public static boolean captured(LivingEntity e){return !HyperlaserGunClientGear.dematerializing(e)&&CAPTURED.containsKey(e.getUUID());}
    public static boolean capturing(){return capturing!=null;}
    public static int count(){return PIECES.size();}
    public static double frameMs(){return maxFrameMs;}
    public static void begin(LivingEntity entity,ResourceLocation skin,int packedLight){ensure();if(HyperlaserGunClientGear.dematerializing(entity)||com.roblocraft.client.avatar.VertexLighting.shadowPass())return;capturing=entity;texture=skin;light=packedLight;}
    public static void setGravity(double value){if(world!=null)world.setGravity(value);}
    private static void ensure(){var current=Minecraft.getInstance().level;if(current!=level){PIECES.clear();RENDER_PIECES.clear();PENDING_ADD.clear();PENDING_RETIRE.clear();CAPTURED.clear();COUNTS.clear();sounds=0;level=current;voxels=current==null?null:new ClientVoxels(current);primed=false;world=current==null?null:new PhysicsWorld(voxels);if(world!=null){world.pairFilter=(a,b)->a.collisionGroup==b.collisionGroup;world.cosmetic=true;world.setGravity(com.roblocraft.luau.mc.WorldGravity.get(current));}maxFrameMs=0;debrisClock=0;debrisTick=System.nanoTime();lastFrame=System.nanoTime();}}
    public static void part(PoseStack.Pose pose,List<ModelPart.Cube> cubes){if(capturing==null||cubes.isEmpty()||world==null)return;var bounds=PartBounds.of(cubes);var center=new Vector3f((float)(bounds.minX()+bounds.maxX())/2,(float)(bounds.minY()+bounds.maxY())/2,(float)(bounds.minZ()+bounds.maxZ())/2);var matrix=pose.pose();var scale=matrix.getScale(new Vector3f());if(!scale.isFinite()||scale.x<1e-5||scale.y<1e-5||scale.z<1e-5)return;
        var local=new Vector3f(center);matrix.transformPosition(local);var camera=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();var pos=new Vector3d(local.x+camera.x,local.y+camera.y,local.z+camera.z);var size=new Vector3d(Math.max(.02,(bounds.maxX()-bounds.minX())*scale.x),Math.max(.02,(bounds.maxY()-bounds.minY())*scale.y),Math.max(.02,(bounds.maxZ()-bounds.minZ())*scale.z));var body=new RigidBox(++id,pos,size,Material.Plastic);body.collisionGroup=capturing.getId();body.orientation.set(matrix.getUnnormalizedRotation(new Quaternionf()));body.refresh();var v=capturing.getDeltaMovement();var random=capturing.getRandom();body.linearVelocity.set(v.x*20+(random.nextDouble()-.5)*1.2,v.y*20+random.nextDouble()*1.2,v.z*20+(random.nextDouble()-.5)*1.2);body.angularVelocity.set((random.nextDouble()-.5)*4,(random.nextDouble()-.5)*4,(random.nextDouble()-.5)*4);world.add(body);var entity=new com.roblocraft.parts.MobPieceEntity(com.roblocraft.parts.MobPieceEntity.TYPE,level);entity.setId(nextEntityId--);entity.setPos(pos.x,pos.y,pos.z);entity.setOldPosAndRot();PENDING_ADD.add(entity);
        var piece=new Piece(entity,capturing.getUUID(),body,List.copyOf(cubes),center,scale,texture,light,debrisClock);PIECES.add(piece);RENDER_PIECES.put(entity.getId(),piece);
        while(PIECES.size()>400)PENDING_RETIRE.add(PIECES.removeFirst());COUNTS.merge(capturing.getUUID(),1,Integer::sum);
    }
    public static boolean finish(){if(capturing==null)return false;var entity=capturing;capturing=null;boolean has=COUNTS.getOrDefault(entity.getUUID(),0)>0;if(has){blast(entity.getUUID());world.markExplosion(PIECES.stream().filter(p->p.owner.equals(entity.getUUID())).map(Piece::body).toList());CAPTURED.put(entity.getUUID(),System.nanoTime());if(UiConfig.mobOof){level.playLocalSound(entity.getX(),entity.getY(),entity.getZ(),AvatarSoundEvents.get("uuhhh"),SoundSource.NEUTRAL,.5f,1,false);sounds++;}if(Boolean.getBoolean("roblocraft.autotest"))Roblocraft.LOGGER.info("[RoblocraftTest] mobdeath capture type={} id={} pieces={} uuhhh={}",entity.getType().toShortString(),entity.getUUID(),COUNTS.get(entity.getUUID()),UiConfig.mobOof);}return has;}
    private static void warmup(){
        var warm=new PhysicsWorld(new VoxelSource(){public boolean loaded(double x,double z){return true;}public java.util.List<Voxel> collisionBoxes(int x,int y,int z){return y==0?List.of(new Voxel(new Bounds(x,y,z,x+1,y+1,z+1),Material.Plastic)):List.of();}public long revision(Bounds bounds){return 0;}});
        warm.cosmetic=true;warm.pairFilter=(a,b)->false;
        for(int i=0;i<16;i++){var body=new RigidBox(i,new Vector3d(i*2,2.5,0),new Vector3d(.3,.6,.3),Material.Plastic);body.angularVelocity.set(.5,1,.5);warm.add(body);}
        for(int i=0;i<100;i++)warm.advance(.0125,1);
    }
    public static void initialize(){warmup();ClientTickEvents.END_CLIENT_TICK.register(mc->{ensure();if(world==null)return;if(!primed&&mc.player!=null&&level.hasChunkAt(mc.player.blockPosition())){primed=true;var pos=mc.player.blockPosition();for(int x=-2;x<=2;x++)for(int y=-2;y<=2;y++)for(int z=-2;z<=2;z++)voxels.collisionBoxes(pos.getX()+x,pos.getY()+y,pos.getZ()+z);}
        long now=System.nanoTime();if(com.roblocraft.DebrisRule.remote()&&!mc.isPaused())debrisClock+=Math.max(0,now-debrisTick);debrisTick=now;PIECES.removeIf(p->{if(debrisClock-p.birth>=5_000_000_000L){retire(p);return true;}return false;});CAPTURED.entrySet().removeIf(e->{boolean expired=now-e.getValue()>10_000_000_000L;if(expired)COUNTS.remove(e.getKey());return expired;});});
        WorldRenderEvents.START.register(c->{ensure();flushPending();long now=System.nanoTime();double dt=Math.clamp((now-lastFrame)/1e9,0,.0125);lastFrame=now;if(world==null||PIECES.isEmpty()||Minecraft.getInstance().isPaused()||!CoreGui.robloxMode()||dt<=0)return;long start=System.nanoTime();world.advance(dt,1);for(var piece:PIECES){var pos=piece.body.position;piece.entity.setPos(pos.x,pos.y,pos.z);}double cost=(System.nanoTime()-start)/1e6;if(cost>maxFrameMs){maxFrameMs=cost;if(Boolean.getBoolean("roblocraft.autotest")&&cost>2)Roblocraft.LOGGER.info("[RoblocraftTest] mobdeath physics peak={} dt={} pieces={} {}",cost,dt,PIECES.size(),world.profile());}});
        net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.roblocraft.parts.MobPieceEntity.TYPE,MobPieceRenderer::new);
    }
    private static void flushPending(){
        if(level==null)return;
        for(var entity:PENDING_ADD)level.addEntity(entity);PENDING_ADD.clear();
        for(var piece:PENDING_RETIRE)retire(piece);PENDING_RETIRE.clear();
    }
    private static void retire(Piece piece){world.remove(piece.body);RENDER_PIECES.remove(piece.entity.getId());piece.entity.discard();}
    private static final class MobPieceRenderer extends net.minecraft.client.renderer.entity.EntityRenderer<com.roblocraft.parts.MobPieceEntity> {
        MobPieceRenderer(net.minecraft.client.renderer.entity.EntityRendererProvider.Context context){super(context);}
        public ResourceLocation getTextureLocation(com.roblocraft.parts.MobPieceEntity entity){var piece=RENDER_PIECES.get(entity.getId());return piece==null?ResourceLocation.withDefaultNamespace("textures/entity/zombie/zombie.png"):piece.texture;}
        public void render(com.roblocraft.parts.MobPieceEntity entity,float yaw,float partial,PoseStack poses,MultiBufferSource buffers,int light){
            Piece p=RENDER_PIECES.get(entity.getId());if(p==null)return;
            poses.pushPose();var pos=p.body.position;
            poses.translate(pos.x-net.minecraft.util.Mth.lerp(partial,entity.xOld,entity.getX()),pos.y-net.minecraft.util.Mth.lerp(partial,entity.yOld,entity.getY()),pos.z-net.minecraft.util.Mth.lerp(partial,entity.zOld,entity.getZ()));
            poses.mulPose(new Quaternionf(p.body.orientation));poses.scale(p.scale.x,p.scale.y,p.scale.z);poses.translate(-p.center.x,-p.center.y,-p.center.z);
            com.roblocraft.client.lighting.RbxRender.refresh();com.roblocraft.client.lighting.RbxRender.resetMaterial();
            var out=com.roblocraft.client.lighting.RbxRender.lit()?com.roblocraft.client.lighting.RbxRender.buffer(buffers,com.roblocraft.client.lighting.RbxRender.partType(p.texture,false,com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,0)):buffers.getBuffer(RenderType.entityCutoutNoCull(p.texture));
            for(var cube:p.cubes)cube.compile(poses.last(),com.roblocraft.client.avatar.VertexLighting.consumer(out,false),p.light,com.roblocraft.client.lighting.RbxRender.overlay(),-1);
            poses.popPose();
        }
    }
}
