package com.roblocraft.client.avatar;

import com.roblocraft.client.gear.impl.DancePotionClientGear;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.HashMap;
import java.util.Map;

public final class MinecraftDancePose {
    private static final float PIXELS_PER_STUD = R6Rig.STUD * 16;
    private static final Matrix4f TO_MODEL = new Matrix4f().translation(0, 24, 0).scale(-PIXELS_PER_STUD, -PIXELS_PER_STUD, PIXELS_PER_STUD);
    private static final Matrix4f TO_RIG = new Matrix4f(TO_MODEL).invert();
    private static final Matrix4f[] REST = R6Rig.pose(Map.of());

    public static ModelPart[] parts(PlayerModel<?> model) {
        return new ModelPart[]{model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg,
                model.hat, model.jacket, model.rightSleeve, model.leftSleeve, model.rightPants, model.leftPants};
    }

    public static void apply(PlayerModel<?> model, AbstractClientPlayer player, float partial) {
        var clip = AnimationLibrary.CLIPS.get(DancePotionClientGear.CLIP);
        float time = DancePotionClientGear.danceTime(player, partial);
        float previous = (float) Math.floor(time * 20) * .05f;
        float alpha = Math.clamp((time - previous) * 20, 0, 1);
        var a = clip.sample(previous);
        var b = clip.sample(previous + .05f);
        var sampled = new HashMap<String, R6Rig.Pose>();
        for (String joint : R6Rig.PARTS) {
            var pose = R6Rig.Pose.interpolate(a.getOrDefault(joint, R6Rig.Pose.IDENTITY), b.getOrDefault(joint, R6Rig.Pose.IDENTITY), alpha);
            float weight = Math.clamp(pose.weight(), 0, 1);
            sampled.put(joint, new R6Rig.Pose(new Vector3f(pose.offset()).mul(weight), new Quaternionf().nlerp(pose.rotation(), weight), 1));
        }
        var posed = R6Rig.pose(sampled);
        var parts = parts(model);
        for (int i = 0; i < REST.length; i++) {
            var delta = new Matrix4f(TO_MODEL).mul(posed[i]).mul(new Matrix4f(REST[i]).invert()).mul(TO_RIG);
            var bind = parts[i].getInitialPose();
            var pivot = delta.transformPosition(new Vector3f(bind.x, bind.y, bind.z));
            var rotation = delta.getNormalizedRotation(new Quaternionf()).getEulerAnglesZYX(new Vector3f());
            parts[i].setPos(pivot.x, pivot.y, pivot.z);
            parts[i].setRotation(rotation.x, rotation.y, rotation.z);
        }
        for (int i = 0; i < REST.length; i++) parts[i + REST.length].copyFrom(parts[i]);
    }

    private MinecraftDancePose() {}
}
