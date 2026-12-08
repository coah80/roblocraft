package com.roblocraft.mixin.client;

import com.roblocraft.client.mob.MobBreakup;
import com.roblocraft.client.mob.HyperlaserParts;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

@Mixin(ModelPart.class)
public abstract class ModelPartMixin {
    @Shadow @Final private List<ModelPart.Cube> cubes;
    @Inject(method="compile",at=@At("HEAD"))
    private void robloxCapturePart(PoseStack.Pose pose,VertexConsumer vertices,int light,int overlay,int color,CallbackInfo ci){if(MobBreakup.capturing())MobBreakup.part(pose,cubes);HyperlaserParts.part(pose,cubes);}
}
