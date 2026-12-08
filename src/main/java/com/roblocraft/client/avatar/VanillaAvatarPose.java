package com.roblocraft.client.avatar;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.UseAnim;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.Map;
import java.util.HashMap;

public final class VanillaAvatarPose {
    public static Matrix4f root(AbstractClientPlayer p,float partial) {
        float yaw=AvatarClient.flying(p)?AvatarClient.flyYaw(p,partial):AvatarClient.bodyYaw(p,partial);
        var root=new Matrix4f().rotationY((float)Math.toRadians(180-yaw));
        // Pivot heights in studs: the HumanoidRootPart centre (3 for R6) and the head centre (4.5 for R6).
        float pivot=AvatarClient.rootHeight(p),head=AvatarClient.headCenter(p);
        if(p.getPose()==Pose.SLEEPING){
            var direction=p.getBedOrientation();if(direction!=null)root.rotationY((float)Math.toRadians(180-direction.toYRot()));
            return root.translate(0,.22f/R6Rig.STUD,0).rotateX(-(float)Math.PI/2).translate(0,-head,0);
        }
        if(p.isPassenger()&&p.getVehicle()!=null){
            float drop=(float)(p.getVehicle().getPassengerRidingPosition(p).y-p.getY())/R6Rig.STUD-AvatarClient.hipHeight(p);
            root.translate(0,drop,0);
            return root;
        }
        if(AvatarClient.flying(p))return root.translate(0,pivot,0).rotateX(-(float)Math.toRadians(AvatarClient.flyPitch(p,partial))).translate(0,-pivot,0);
        if(p.isFallFlying()){
            var v=p.getDeltaMovement();float pitch=(float)Math.atan2(v.y,v.horizontalDistance());
            if(v.horizontalDistanceSqr()>1e-6)root.rotationY((float)Math.atan2(v.x,-v.z));
            return root.translate(0,.8f/R6Rig.STUD,0).rotateX(-(float)Math.PI/2+pitch).translate(0,-pivot,0);
        }
        if(p.isAutoSpinAttack())return root.translate(0,.3f/R6Rig.STUD,0).rotateX(-(float)Math.PI/2).rotateY((float)Math.toRadians((p.tickCount+partial)*-75)).translate(0,-pivot,0);
        if(p.getPose()==Pose.SWIMMING)return root.translate(0,(p.isInWater()?.3f:.18f)/R6Rig.STUD,0).rotateX(-(float)Math.PI/2-(p.isInWater()?(float)Math.toRadians(p.getViewXRot(partial)):0)).translate(0,-pivot,0);
        var tilt=AvatarClient.tilt(p,partial);
        // The simulated assembly is the same R6-sized body for both rigs and tips about its torso centre, which sits HIP_HEIGHT above the feet whatever the drawn rig's root height is.
        if(tilt.w<.99999f){float centre=(float)com.roblocraft.humanoid.RobloxConstants.HIP_HEIGHT;root.translate(0,centre,0).rotate(tilt).translate(0,-centre,0);}
        return root;
    }
    public static Map<String,R6Rig.Pose> actions(AbstractClientPlayer p,Map<String,R6Rig.Pose> base,float partial){
        var result=new HashMap<>(base);
        if(p.getPose()==Pose.SLEEPING)return Map.of();
        if(p.isFallFlying()){arm(result,"Right Arm",-.25f,0);arm(result,"Left Arm",-.25f,0);}
        if(p.swinging){
            float age=p.getAttackAnim(partial)*.3f;
            var slash=AnimationLibrary.CLIPS.get(AnimationLibrary.resolve("toolslash")).sample(age).get("Right Arm");
            if(slash!=null){if(p.swingingArm==InteractionHand.OFF_HAND)slash=new R6Rig.Pose(new Vector3f(-slash.offset().x,slash.offset().y,slash.offset().z),new org.joml.Quaternionf(slash.rotation().x,-slash.rotation().y,-slash.rotation().z,slash.rotation().w),slash.weight());
                result.put(p.swingingArm==InteractionHand.OFF_HAND?"Left Arm":"Right Arm",slash);}
        }
        if(p.isUsingItem()){
            UseAnim use=p.getUseItem().getUseAnimation();
            switch(use){
                case EAT,DRINK -> arm(result,"Right Arm",2.2f,0);
                case BOW,CROSSBOW -> {arm(result,"Right Arm",(float)Math.PI/2+(float)Math.toRadians(-p.getXRot()),-.1f);arm(result,"Left Arm",(float)Math.PI/2+(float)Math.toRadians(-p.getXRot()),.1f);}
                case BLOCK -> arm(result,"Left Arm",1.8f,.25f);
                default -> {}
            }
        }
        return result;
    }
    private static void arm(Map<String,R6Rig.Pose> result,String name,float angle,float yaw){result.put(name,new R6Rig.Pose(new Vector3f(),new org.joml.Quaternionf().rotationYXZ(yaw,angle,0),1));}

    /** The same vanilla actions (mining swing, eating, bows, elytra) on the R15 shoulder and elbow joints. */
    public static Map<String,R6Rig.Pose> actions15(AbstractClientPlayer p,Map<String,R6Rig.Pose> base,float partial){
        var result=new HashMap<>(base);
        if(p.getPose()==Pose.SLEEPING)return Map.of();
        if(p.isFallFlying()){shoulder(result,false,-.25f,0,0);shoulder(result,true,-.25f,0,0);}
        if(p.swinging){
            float progress=p.getAttackAnim(partial);boolean left=p.swingingArm==InteractionHand.OFF_HAND;
            float swing=(float)Math.sin(progress*Math.PI);
            shoulder(result,left,swing*2.2f,left?.2f:-.2f,swing*.6f);
        }
        if(p.isUsingItem()){
            UseAnim use=p.getUseItem().getUseAnimation();float pitch=(float)Math.PI/2+(float)Math.toRadians(-p.getXRot());
            switch(use){
                case EAT,DRINK -> shoulder(result,false,2.2f,0,1.3f);
                case BOW,CROSSBOW -> {shoulder(result,false,pitch,-.1f,0);shoulder(result,true,pitch,.1f,0);}
                case BLOCK -> shoulder(result,true,1.8f,.25f,.4f);
                default -> {}
            }
        }
        return result;
    }
    /** Pitches a shoulder forward by {@code angle}, with a small yaw and elbow bend. */
    private static void shoulder(Map<String,R6Rig.Pose> result,boolean left,float angle,float yaw,float elbow){
        result.put(left?"LeftUpperArm":"RightUpperArm",new R6Rig.Pose(new Vector3f(),new org.joml.Quaternionf().rotationYXZ(yaw,angle,0),1));
        if(elbow!=0)result.put(left?"LeftLowerArm":"RightLowerArm",new R6Rig.Pose(new Vector3f(),new org.joml.Quaternionf().rotationX(elbow),1));
    }
}
