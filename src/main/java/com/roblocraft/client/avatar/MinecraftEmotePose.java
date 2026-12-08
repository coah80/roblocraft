package com.roblocraft.client.avatar;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.Map;

public final class MinecraftEmotePose {
    public static boolean firstPerson;
    private static final float SCALE=R6Rig.STUD*16;
    private static final Matrix4f TO_MODEL=new Matrix4f().translation(0,24,0).scale(-SCALE,-SCALE,SCALE);
    private static final Matrix4f TO_RIG=new Matrix4f(TO_MODEL).invert();
    private static final Matrix4f[] REST6=R6Rig.pose(Map.of());
    private static final int[] PARTS15={R15Rig.HEAD,R15Rig.UPPER_TORSO,R15Rig.RIGHT_UPPER_ARM,R15Rig.LEFT_UPPER_ARM,R15Rig.RIGHT_UPPER_LEG,R15Rig.LEFT_UPPER_LEG};
    private static final int[] LOWER15={-1,-1,R15Rig.RIGHT_LOWER_ARM,R15Rig.LEFT_LOWER_ARM,R15Rig.RIGHT_LOWER_LEG,R15Rig.LEFT_LOWER_LEG};

    public static void apply(PlayerModel<?> model,AbstractClientPlayer player,float partial){
        var pose=AvatarClient.emotePose(player,partial);
        boolean r15=AvatarClient.r15(player);
        var layout=r15?AvatarClient.definition(player).layout():null;
        var rest=r15?layout.pose(Map.of()):REST6;
        var posed=r15?layout.pose(pose):R6Rig.pose(pose);
        var root=pose.getOrDefault("HumanoidRootPart",R6Rig.Pose.IDENTITY);
        var rootTransform=new Matrix4f().translate(0,r15?layout.rootHeight:3,0).translate(root.offset()).rotate(root.rotation()).translate(0,-(r15?layout.rootHeight:3),0);
        var parts=MinecraftDancePose.parts(model);
        for(int i=0;i<6;i++){
            int part=r15?PARTS15[i]:i;
            var rotation=posed[part].getNormalizedRotation(new Quaternionf());
            if(r15&&LOWER15[i]>=0){
                var lower=pose.getOrDefault(R15Rig.NAMES[LOWER15[i]],R6Rig.Pose.IDENTITY);
                rotation.mul(new Quaternionf().slerp(lower.rotation(),.5f));
            }
            var animated=new Matrix4f().translation(posed[part].getTranslation(new Vector3f())).rotate(rotation);
            var delta=new Matrix4f(TO_MODEL).mul(rootTransform).mul(animated).mul(new Matrix4f(rest[part]).invert()).mul(TO_RIG);
            var bind=parts[i].getInitialPose();
            var pivot=delta.transformPosition(new Vector3f(bind.x,bind.y,bind.z));
            var angles=delta.getNormalizedRotation(new Quaternionf()).getEulerAnglesZYX(new Vector3f());
            parts[i].setPos(pivot.x,pivot.y,pivot.z);
            parts[i].setRotation(angles.x,angles.y,angles.z);
            parts[i+6].copyFrom(parts[i]);
        }
    }

    private MinecraftEmotePose(){}
}
