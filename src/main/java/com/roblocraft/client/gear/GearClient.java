package com.roblocraft.client.gear;

import com.roblocraft.gear.*;
import com.roblocraft.client.camera.RobloxCamera;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.*;

public final class GearClient {
    private static final java.util.ArrayDeque<Integer> ROTATIONS=new java.util.ArrayDeque<>();
    /** The camera ray under the cursor, as the server needs it to snap a drag the way RunDragger does. */
    private static Vec3 rayOrigin,rayDir;
    private static double downX,downY;private static Vec3 downDir;private static boolean moved;
    private static HitResult gearHit;
    private static net.minecraft.client.KeyMapping downKey;
    private static boolean downMc;
    private static int downSlot=-1;
    private static java.util.UUID downInstance;
    private static GearKind downKind;
    private static long nextSling;
    private static long lastJumpNanos,lastBombNanos;
    private static boolean wasJumping,bombBoosted;
    private static net.minecraft.client.player.LocalPlayer bombPlayer;
    private static void bombJumpTick(Minecraft mc){
        if(mc.player!=bombPlayer){bombPlayer=mc.player;lastJumpNanos=lastBombNanos=0;wasJumping=false;bombBoosted=false;}
        if(mc.player==null||mc.level==null||!com.roblocraft.DoomspireRule.remote())return;
        boolean jumping=mcMode(mc)?mc.player.getDeltaMovement().y>0&&!mc.player.onGround():com.roblocraft.client.RobloxPlayerState.INSTANCE.getController().getState()==com.roblocraft.humanoid.HumanoidController.State.Jumping;
        if(jumping&&!wasJumping){
            lastJumpNanos=System.nanoTime();
            if(!bombBoosted&&lastBombNanos>0)bombBoost(mc,lastJumpNanos-lastBombNanos);
        }
        wasJumping=jumping;
    }
    private static void bombBoost(Minecraft mc,long elapsed){
        if(elapsed<0||elapsed>50_000_000)return;
        int frame=Math.max(1,(int)Math.ceil(elapsed/1_000_000_000.0*60));
        double low=frame==1?125:frame==2?87.5:50,high=frame==1?150:frame==2?112.5:75;
        double boost=mc.player.getRandom().nextInt((int)low,(int)high+1);
        if(mcMode(mc))mc.player.setDeltaMovement(mc.player.getDeltaMovement().add(0,boost*com.roblocraft.gear.DoomspireMotion.BOOST_SCALE*GearMath.STUD/20,0));
        else com.roblocraft.client.RobloxPlayerState.INSTANCE.gearImpulse(new Vec3(0,boost*GearMath.STUD,0),false);
        bombBoosted=true;
    }
    public static int slot(GearKind kind){var mc=Minecraft.getInstance();return mc.player==null?-1:GearHands.slot(mc.player,kind);}
    private static boolean downHeld(Minecraft mc){return mc.player!=null&&GearHands.matches(GearHands.stack(mc.player,downSlot),downKind)&&java.util.Objects.equals(downInstance,GearServer.instanceId(GearHands.stack(mc.player,downSlot)));}
    public static int activeSlot(){return downSlot;}
    public static java.util.UUID downInstance(){return downInstance;}
    public static boolean mcMode(Minecraft mc){return mc.player!=null&&!com.roblocraft.RobloxServer.enabled(mc.player);}
    public static boolean mcMode(int player){var mc=Minecraft.getInstance();if(mc.player!=null&&mc.player.getId()==player)return mcMode(mc);return mc.level!=null&&mc.level.getEntity(player) instanceof net.minecraft.world.entity.player.Player holder&&!com.roblocraft.RobloxServer.enabled(holder);}
    public static HitResult hit(){return gearHit!=null?gearHit:Minecraft.getInstance().hitResult;}
    public static boolean hammerPicking(){
        var mc=Minecraft.getInstance();if(mc.player==null)return false;
        if(GearClientState.down&&downHeld(mc))return downKind==GearKind.HAMMER;
        if(mc.player.getMainHandItem().getItem() instanceof GearItem item)return item.kind==GearKind.HAMMER;
        return mcMode(mc)&&GearHands.matches(mc.player.getOffhandItem(),GearKind.HAMMER);
    }
    public static boolean useHeld(net.minecraft.client.KeyMapping key){return GearClientState.down&&downKey==key;}
    public static void poll(){
        if(!GearClientState.down)return;
        var mc=Minecraft.getInstance();
        if(downMc!=mcMode(mc)||!downHeld(mc)||mc.screen!=null||downKey!=null&&!downKey.isDown())release();
    }
    /** PartDragTool::onMouseMove: a Clone or Move only starts once the cursor is more than 4 px from where it went down; a locked cursor measures the turn of the ray instead. */
    private static double pixelsFromDown(Minecraft mc){
        if(rayDir==null||downDir==null)return 0;
        boolean free=RobloxCamera.INSTANCE.active()&&!RobloxCamera.INSTANCE.firstPerson()&&!RobloxCamera.INSTANCE.wantsGrab();
        if(free)return Math.hypot(mc.mouseHandler.xpos()-downX,mc.mouseHandler.ypos()-downY);
        double fov=((com.roblocraft.mixin.client.GameRendererAccess)mc.gameRenderer).robloxFov(mc.gameRenderer.getMainCamera(),1,true);
        return Math.acos(Math.max(-1,Math.min(1,rayDir.dot(downDir))))*mc.getWindow().getScreenHeight()/(2*Math.tan(Math.toRadians(fov)/2));
    }
    public static void initialize(){
        net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register((g,d)->bombJumpTick(Minecraft.getInstance()));
        SwordBoxDebug.initialize();
        for(GearClientBehavior behavior:GearClientBehaviors.all())behavior.initialize();
        ClientPlayNetworking.registerGlobalReceiver(GearStatePayload.TYPE,(p,c)->GearClientState.receive(p));
        ClientPlayNetworking.registerGlobalReceiver(GearImpulsePayload.TYPE,(p,c)->c.client().execute(()->com.roblocraft.client.RobloxPlayerState.INSTANCE.gearImpulse(p.velocity(),p.support())));
        ClientPlayNetworking.registerGlobalReceiver(ExplosionPayload.TYPE,(p,c)->{GearRenderer.explosion(p);com.roblocraft.client.RobloxPlayerState.INSTANCE.blast(p.center(),p.radius(),p.pressure());});
        ClientPlayConnectionEvents.DISCONNECT.register((h,c)->{GearClientState.clear();GearRenderer.clear();RocketWhoosh.clear();ROTATIONS.clear();for(GearClientBehavior behavior:GearClientBehaviors.all())behavior.disconnect();});
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            RocketWhoosh.update(mc);
            if(mc.player==null||mc.level==null)return;
            GearClientState.syncCooldowns();
            var heldKind=GearServer.holding(mc.player)?((GearItem)mc.player.getMainHandItem().getItem()).kind:null;
            for(GearClientBehavior behavior:GearClientBehaviors.all())behavior.tick(mc,GearHands.held(mc.player,behavior.kind));
            McGearMotion.tick(mc,heldKind);
            poll();
            if(GearClientState.down&&mc.screen==null&&downHeld(mc)){
                var kind=downKind;
                if(kind==GearKind.SLINGSHOT&&com.roblocraft.DoomspireRule.remote()&&mc.level.getGameTime()>=nextSling){
                    nextSling=mc.level.getGameTime()+kind.cooldown;
                    var hit=hit();var point=hit==null?mc.player.getEyePosition().add(mc.player.getLookAngle().scale(1000)):hit.getLocation();
                    if(ClientPlayNetworking.canSend(GearActivatePayload.TYPE))ClientPlayNetworking.send(new GearActivatePayload(downSlot,point,aimDirection(mc),rayOrigin,downInstance));
                }
                if(kind==GearKind.GRAB||kind==GearKind.CLONE||kind==GearKind.MOVE){
                    if(!moved&&kind!=GearKind.GRAB&&pixelsFromDown(mc)>4)moved=true;
                    if((moved||kind==GearKind.GRAB)&&ClientPlayNetworking.canSend(GearDragPayload.TYPE))ClientPlayNetworking.send(new GearDragPayload(false,rayDir==null?aimDirection(mc):rayDir,ROTATIONS.isEmpty()?0:ROTATIONS.removeFirst(),rayOrigin));
                }
            }else if(GearClientState.down&&mcMode(mc))release();
        });
        net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.BEFORE_BLOCK_OUTLINE.register((ctx,hit)->{var p=Minecraft.getInstance().player;return p==null||!GearServer.holding(p)||mcMode(Minecraft.getInstance());});
        GearRenderer.initialize();
    }
    public static GearClientState.CursorKind moveCursor(){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null)return GearClientState.CursorKind.ARROW_FAR;
        if(GearClientState.held())return GearClientState.dragging()?GearClientState.CursorKind.GRAB_ROTATE:GearClientState.CursorKind.DRAG;
        if(hit()==null||hit().getType()==HitResult.Type.MISS)return GearClientState.CursorKind.ARROW_FAR;
        boolean blocked;
        net.minecraft.core.BlockPos pos;
        if(hit() instanceof BlockHitResult hit){
            pos=hit.getBlockPos();var state=mc.level.getBlockState(pos);
            if(state.isAir())return GearClientState.CursorKind.ARROW_FAR;
            blocked=!GearRules.convertible(state,mc.level,pos)||GearRules.moveJoined(mc.level,pos);
        }else if(hit() instanceof EntityHitResult hit&&hit.getEntity() instanceof com.roblocraft.parts.PhysicsPartEntity part){
            pos=net.minecraft.core.BlockPos.containing(part.position());
            var state=part.blockState();
            float hardness=state==null?0:state.getDestroySpeed(mc.level,pos);
            blocked=part.isRemoved()||part.getTags().contains("roblocraft_drag")||hardness<0||hardness>=50||GearRules.moveJoined(part);
        }else return GearClientState.CursorKind.ARROW_FAR;
        blocked|=!GearRules.moveInReach(mc.player.getEyePosition(),hit().getLocation())
                ||!mc.level.mayInteract(mc.player,pos)||mc.player.blockActionRestricted(mc.level,pos,mc.gameMode.getPlayerMode())||mc.player.isSpectator();
        return blocked?GearClientState.CursorKind.ARROW_READY:GearClientState.CursorKind.DRAG;
    }
    /** The cursor is over something Grab / Clone / Hammer can act on: GrabTool.cpp's "unlocked part", with the mod's reach and permission rules. */
    public static boolean valid(GearKind kind){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||mc.gameMode==null||hit()==null||hit().getType()==HitResult.Type.MISS||mc.player.isSpectator())return false;
        net.minecraft.core.BlockPos pos;
        if(hit() instanceof BlockHitResult hit){
            pos=hit.getBlockPos();var state=mc.level.getBlockState(pos);float hardness=state.getDestroySpeed(mc.level,pos);
            if(state.isAir()||hardness<0||hardness>=50||!state.getFluidState().isEmpty()||kind!=GearKind.HAMMER&&!GearRules.convertible(state,mc.level,pos))return false;
        }else if(hit() instanceof EntityHitResult hit&&hit.getEntity() instanceof com.roblocraft.parts.PhysicsPartEntity part){
            pos=net.minecraft.core.BlockPos.containing(part.position());var state=part.blockState();
            float hardness=state==null?0:state.getDestroySpeed(mc.level,pos);
            if(part.isRemoved()||hardness<0||hardness>=50)return false;
        }else return false;
        return mc.player.getEyePosition().distanceTo(hit().getLocation())<=(kind==GearKind.HAMMER?com.roblocraft.RobloxServer.CURSOR_BLOCK_REACH:60*.36+1)&&mc.level.mayInteract(mc.player,pos)&&!mc.player.blockActionRestricted(mc.level,pos,mc.gameMode.getPlayerMode());
    }
    public static void pick(float partial){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.level==null)return;
        boolean vanilla=mcMode(mc);
        Vec3 ray,start;
        if(vanilla){start=mc.player.getEyePosition(partial);ray=mc.player.getViewVector(partial);}
        else{
            var camera=mc.gameRenderer.getMainCamera();
            camera.setup(mc.level,mc.player,!mc.options.getCameraType().isFirstPerson(),mc.options.getCameraType().isMirrored(),partial);
            double width=mc.getWindow().getScreenWidth(),height=mc.getWindow().getScreenHeight();
            boolean free=RobloxCamera.INSTANCE.active()&&!RobloxCamera.INSTANCE.firstPerson()&&!RobloxCamera.INSTANCE.wantsGrab();
            double cx=free?mc.mouseHandler.xpos():width/2,cy=free?mc.mouseHandler.ypos():height/2;
            double fov=((com.roblocraft.mixin.client.GameRendererAccess)mc.gameRenderer).robloxFov(camera,partial,true);
            double tan=Math.tan(Math.toRadians(fov)/2);
            var direction=new org.joml.Vector3f((float)((2*cx/width-1)*tan*width/height),(float)((1-2*cy/height)*tan),-1).rotate(camera.rotation()).normalize();
            ray=new Vec3(direction);start=camera.getPosition();
        }
        rayOrigin=start;rayDir=ray;
        boolean hammer=hammerPicking();double rayRange=1000;
        Vec3 eye=mc.player.getEyePosition(partial);
        if(hammer){
            ray=ray.normalize();Vec3 offset=start.subtract(eye);double projection=offset.dot(ray);
            double reach=com.roblocraft.RobloxServer.CURSOR_BLOCK_REACH;
            double discriminant=projection*projection-offset.lengthSqr()+reach*reach;
            double exit=discriminant<0?-1:-projection+Math.sqrt(discriminant);
            if(exit<0){
                gearHit=BlockHitResult.miss(start,net.minecraft.core.Direction.getNearest(ray.x,ray.y,ray.z),net.minecraft.core.BlockPos.containing(start));
                if(!vanilla){mc.hitResult=gearHit;mc.crosshairPickEntity=null;}
                return;
            }
            double entry=Math.max(0,-projection-Math.sqrt(discriminant));
            start=start.add(ray.scale(entry));rayRange=exit-entry;
        }
        Vec3 end=start;
        for(double d=0;d<=rayRange;d+=.5){Vec3 point=start.add(ray.scale(d));if(!mc.level.hasChunkAt(net.minecraft.core.BlockPos.containing(point)))break;end=point;}
        if(hammer&&start.distanceTo(end)+.5>rayRange){Vec3 point=start.add(ray.scale(rayRange));if(mc.level.hasChunkAt(net.minecraft.core.BlockPos.containing(point)))end=point;}
        var block=mc.level.clip(new net.minecraft.world.level.ClipContext(start,end,net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,mc.player));
        HitResult result=block;double distance=start.distanceToSqr(block.getLocation());
        for(var entity:mc.level.getEntities(mc.player,new AABB(start,end).inflate(1),GearRules::collision)){
            var hit=entity.getBoundingBox().inflate(entity.getPickRadius()).clip(start,end);
            if(hit.isPresent()&&start.distanceToSqr(hit.get())<distance){result=new EntityHitResult(entity,hit.get());distance=start.distanceToSqr(hit.get());}
        }
        if(hammer&&eye.distanceTo(result.getLocation())>com.roblocraft.RobloxServer.CURSOR_BLOCK_REACH)result=BlockHitResult.miss(result.getLocation(),net.minecraft.core.Direction.getNearest(ray.x,ray.y,ray.z),net.minecraft.core.BlockPos.containing(result.getLocation()));
        gearHit=result;
        if(!vanilla){mc.hitResult=result;mc.crosshairPickEntity=result instanceof EntityHitResult e?e.getEntity():null;}
    }
    public static boolean rotateKey(int key,int action){
        var mc=Minecraft.getInstance();
        if(mc.screen==null&&mc.player!=null&&action!=org.lwjgl.glfw.GLFW.GLFW_REPEAT){
            for(var hand:net.minecraft.world.InteractionHand.values()){
                int slot=GearHands.slot(mc.player,hand);var stack=GearHands.stack(mc.player,slot);
                if(!(stack.getItem() instanceof GearItem item)||hand==net.minecraft.world.InteractionHand.OFF_HAND&&item.sword())continue;
                var behavior=GearClientBehaviors.get(item.kind);
                if(behavior!=null)for(int wanted:behavior.keys())if(wanted==key){
                    if(ClientPlayNetworking.canSend(GearKeyPayload.TYPE))ClientPlayNetworking.send(new GearKeyPayload(slot,key,action==org.lwjgl.glfw.GLFW.GLFW_PRESS));
                    return true;
                }
            }
        }
        if(turnBlock(mc,key,action))return true;
        if(mc.screen!=null||mc.player==null||!GearClientState.dragging()||action!=org.lwjgl.glfw.GLFW.GLFW_PRESS)return false;
        int rotation=key==org.lwjgl.glfw.GLFW.GLFW_KEY_R?1:key==org.lwjgl.glfw.GLFW.GLFW_KEY_T?2:0;
        if(rotation==0)return false;
        if(ROTATIONS.size()<32)ROTATIONS.addLast(rotation);return true;
    }
    private static boolean turnBlock(Minecraft mc,int key,int action){
        if(mc.screen!=null||mc.player==null||action!=org.lwjgl.glfw.GLFW.GLFW_PRESS||GearClientState.down||GearClientState.dragging())return false;
        int slot=GearHands.slot(mc.player,GearKind.GRAB);if(slot<0)return false;
        int which=key==org.lwjgl.glfw.GLFW.GLFW_KEY_R?1:key==org.lwjgl.glfw.GLFW.GLFW_KEY_T?2:0;
        if(which==0||!(hit() instanceof net.minecraft.world.phys.BlockHitResult block)||block.getType()==HitResult.Type.MISS)return false;
        if(!ClientPlayNetworking.canSend(GearTurnPayload.TYPE))return false;
        Vec3 look=aimDirection(mc);
        ClientPlayNetworking.send(new GearTurnPayload(slot,block.getBlockPos(),which,look));
        return true;
    }
    public static Vec3 aimDirection(Minecraft mc){
        var target=hit();Vec3 point=target==null?mc.player.getEyePosition().add(mc.player.getLookAngle().scale(1000)):target.getLocation();
        return point.subtract(mc.player.getEyePosition()).normalize();
    }
    public static void click(){click(null);}
    public static void click(net.minecraft.client.KeyMapping key){click(key,net.minecraft.world.InteractionHand.MAIN_HAND);}
    public static void click(net.minecraft.client.KeyMapping key,net.minecraft.world.InteractionHand hand){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.screen!=null||hand==net.minecraft.world.InteractionHand.OFF_HAND&&!mcMode(mc))return;
        var stack=mc.player.getItemInHand(hand);if(!(stack.getItem() instanceof GearItem item)||hand==net.minecraft.world.InteractionHand.OFF_HAND&&item.sword())return;
        bombJumpTick(mc);
        if(item.kind==GearKind.TIMEBOMB&&com.roblocraft.DoomspireRule.remote()&&GearClientState.enabled(item.kind)){
            lastBombNanos=System.nanoTime();bombBoosted=false;
            if(wasJumping&&lastJumpNanos>0)bombBoost(mc,lastBombNanos-lastJumpNanos);
        }
        if(GearClientState.down&&mcMode(mc))release();
        downSlot=GearHands.slot(mc.player,hand);downInstance=GearServer.instanceId(stack);downKind=item.kind;
        nextSling=mc.level.getGameTime()+item.kind.cooldown;
        GearClientState.clicked(item.kind);GearClientState.down=true;downKey=key;downMc=mcMode(mc);mc.gameRenderer.pick(1);
        if(downMc&&!item.kind.buildTool())mc.player.swing(hand);
        moved=false;downDir=rayDir;downX=mc.mouseHandler.xpos();downY=mc.mouseHandler.ypos();
        Vec3 dir=aimDirection(mc);if(dir.lengthSqr()<.5)dir=mc.player.getLookAngle();
        var target=hit();Vec3 point=target==null||target.getType()==HitResult.Type.MISS?mc.player.getEyePosition().add(dir.scale(1000)):target.getLocation();
        if(ClientPlayNetworking.canSend(GearActivatePayload.TYPE))ClientPlayNetworking.send(new GearActivatePayload(downSlot,point,dir,rayOrigin,downInstance,new Vec3(mc.gameRenderer.getMainCamera().getLookVector()),new Vec3(mc.gameRenderer.getMainCamera().getUpVector())));
    }
    public static void release(){
        ROTATIONS.clear();if(!GearClientState.down)return;GearClientState.down=false;downKey=null;downSlot=-1;downInstance=null;downKind=null;
        if(ClientPlayNetworking.canSend(GearDragPayload.TYPE))ClientPlayNetworking.send(new GearDragPayload(true,Vec3.ZERO));
    }
}
