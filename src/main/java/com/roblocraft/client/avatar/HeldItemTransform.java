package com.roblocraft.client.avatar;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import org.joml.Matrix4f;
import java.util.*;
import java.util.function.BiFunction;

public final class HeldItemTransform {
    private static final Map<Item,BiFunction<ItemStack,Boolean,Matrix4f>> GRIPS=new IdentityHashMap<>();
    private static final float TOOL_SIZE=2.1f,SPRITE_SIZE=1.6f,PLACEABLE_SIZE=2.4f,BLOCK_SIZE=1.4f,FACE_TURN=(float)Math.toRadians(30);
    public static void register(Item item,BiFunction<ItemStack,Boolean,Matrix4f> transform) {GRIPS.put(item,transform);}
    public static Matrix4f get(LivingEntity holder,ItemStack stack,boolean left,float avatarScale) {
        var hook=GRIPS.get(stack.getItem());
        if(hook!=null)return new Matrix4f(hook.apply(stack,left));
        var mc=Minecraft.getInstance();
        var model=mc.getItemRenderer().getModel(stack,mc.level,holder,holder.getId());
        if(model.isGui3d())return handle(BLOCK_SIZE*avatarScale,-.4f,-.25f,0,left);
        if(stack.getItem() instanceof ProjectileWeaponItem)return handle(TOOL_SIZE*avatarScale,0,0,FACE_TURN,left);
        if(model.getTransforms().thirdPersonRightHand.rotation.lengthSquared()>0)return handle(TOOL_SIZE*avatarScale,-.22f,-.22f,FACE_TURN,left);
        if(stack.getItem() instanceof BlockItem)return handle(PLACEABLE_SIZE*avatarScale,0,-.2f,FACE_TURN,left);
        return handle(SPRITE_SIZE*avatarScale,0,-.15f,FACE_TURN,left);
    }
    private static Matrix4f handle(float size,float gripX,float gripY,float turn,boolean left) {
        return new Matrix4f().rotateY(left?-turn:turn).mul(new Matrix4f(0,0,-1,0, 0,1,0,0, left?-1:1,0,0,0, 0,0,0,1)).scale(size).translate(-gripX,-gripY,0);
    }
}
