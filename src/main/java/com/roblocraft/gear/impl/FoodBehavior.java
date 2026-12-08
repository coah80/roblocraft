package com.roblocraft.gear.impl;

import com.roblocraft.gear.*;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public abstract class FoodBehavior extends GearBehavior {
    protected FoodBehavior(GearKind kind){super(kind);}
    private static boolean soundsRegistered;
    private static final String[] SOUNDS={
        "turkey_leg_13076573","turkey_leg_13075805","taco_15174422","taco_15047813",
        "cake_16213987","cheezburger_16647570","cheezburger_16647579",
        "chocolate_milk_21391849","chocolate_milk_21391806",
        "hot_chocolate_10722059","ice_cream_57723734"
    };
    @Override public void register(){
        if(soundsRegistered)return;
        soundsRegistered=true;
        FoodSpeed.initialize();
        for(String name:SOUNDS)GearServer.SOUNDS.put(name,net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT,GearServer.id("gear."+name),net.minecraft.sounds.SoundEvent.createVariableRangeEvent(GearServer.id("gear."+name))));
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.playS2C().register(FoodEatenPayload.TYPE,FoodEatenPayload.CODEC);
    }
    protected static boolean cooledDown(ItemStack stack,long now,long cooldown){
        long last=FoodState.lastUse(stack);
        return last<=0||now-last>=cooldown;
    }
    protected void eat(ServerPlayer player,String sound){
        GearServer.sound(player.serverLevel(),player.position(),sound,1,1);
        send(player,FoodEatenPayload.EAT,0);
        nourish(player,kind);
    }
    private static final java.util.Map<GearKind,float[]> NUTRITION=java.util.Map.ofEntries(
        java.util.Map.entry(GearKind.BLOXY_COLA,new float[]{4,2.4f}),
        java.util.Map.entry(GearKind.CHOCOLATE_MILK,new float[]{4,3.2f}),
        java.util.Map.entry(GearKind.HOT_CHOCOLATE,new float[]{3,1.8f}),
        java.util.Map.entry(GearKind.PIZZA,new float[]{6,7.2f}),
        java.util.Map.entry(GearKind.TURKEY_LEG,new float[]{6,7.2f}),
        java.util.Map.entry(GearKind.TACO,new float[]{5,6}),
        java.util.Map.entry(GearKind.CAKE,new float[]{2,.4f}),
        java.util.Map.entry(GearKind.CHEEZBURGER,new float[]{13,18.8f}),
        java.util.Map.entry(GearKind.ICE_CREAM,new float[]{4,2.4f}));
    public static float[] nutrition(GearKind kind){return NUTRITION.get(kind);}
    public static void nourish(ServerPlayer player,GearKind kind){
        float[] food=NUTRITION.get(kind);
        if(food==null||com.roblocraft.RobloxServer.enabled(player)&&!com.roblocraft.HungerRule.enabled(player))return;
        int nutrition=(int)food[0];
        player.getFoodData().eat(nutrition,food[1]/(2f*nutrition));
    }
    protected void send(ServerPlayer player,int variant,int seed){
        if(variant==FoodEatenPayload.CLEAR)FoodSpeed.clear(player);
        else if(kind==GearKind.ICE_CREAM&&variant==FoodEatenPayload.BUFF)FoodSpeed.start(player,seed);
        var payload=new FoodEatenPayload(player.getId(),kind.ordinal(),variant,seed);
        ServerPlayNetworking.send(player,payload);
        for(var viewer:PlayerLookup.tracking(player))ServerPlayNetworking.send(viewer,payload);
    }
    protected void heal(ServerPlayer player,float amount){
        if(com.roblocraft.RobloxHealth.scripted(player)){
            if(player.isAlive())player.setHealth(Math.min(player.getMaxHealth(),player.getHealth()+amount*(player.getMaxHealth()/com.roblocraft.RobloxHealth.MAX)));
            return;
        }
        player.heal(amount*(player.getMaxHealth()/com.roblocraft.RobloxHealth.MAX)/com.roblocraft.RobloxHealth.scale(player));
    }
    protected void say(ServerPlayer player,String text){
        player.sendSystemMessage(Component.literal(text));
    }
    @Override public void reset(ServerPlayer player,GearServer.State state){
        send(player,FoodEatenPayload.CLEAR,0);
    }
    @Override public Matrix4f grip(boolean alt){
        if(alt){
            var eating=switch(kind){
                case TURKEY_LEG -> ConsumableDrinkGear.grip(.4f,-.59f,1.1f,.212f,-.212f,.954f,.707f,.707f,0,-.675f,.675f,.3f);
                case TACO -> ConsumableDrinkGear.grip(-.2f,0,-1.23f,.197f,.581f,-.79f,-.141f,.814f,.563f,.97f,-1.02e-5f,.243f);
                case CAKE -> ConsumableDrinkGear.grip(.4f,-.9f,.9f,.212f,-.212f,.954f,.707f,.707f,0,-.675f,.675f,.3f);
                case CHEEZBURGER -> ConsumableDrinkGear.grip(-.5f,-.6f,-1.5f,0,0,-1,.196f,.981f,0,.981f,-.196f,0);
                case CHOCOLATE_MILK -> ConsumableDrinkGear.grip(-.2f,0,-1.5f,0,0,-1,0,1,0,1,0,0);
                default -> null;
            };
            if(eating!=null)return new Matrix4f().translation(eating.m30(),eating.m31(),eating.m32()).rotate(eating.getNormalizedRotation(new org.joml.Quaternionf()).normalize());
        }
        return switch(kind){
            case TURKEY_LEG -> matrix(0.0f,-0.400000006f,0.0f,0.217036352f,0.0f,0.976163507f,0.0f,1.0f,-0.0f,-0.976163507f,0.0f,0.217036352f);
            case TACO -> matrix(0.200000003f,0.0f,0.0f,0.0f,0.0f,1.0f,0.0f,1.0f,-0.0f,-1.0f,0.0f,0.0f);
            case CAKE -> matrix(0.200000003f,0.0f,0.0f,0.0f,0.0f,1.0f,0.0f,1.0f,-0.0f,-1.0f,0.0f,-0.0f);
            case CHEEZBURGER -> matrix(0.5f,-0.100000001f,0.0f,0.0f,0.0f,1.0f,0.0f,1.0f,-0.0f,-1.0f,0.0f,0.0f);
            case CHOCOLATE_MILK -> matrix(0.25f,-0.2f,0.0f,0.0f,0.0f,1.0f,0.0f,1.0f,0.0f,-1.0f,0.0f,0.0f);
            case HOT_CHOCOLATE -> matrix(0.0500000007f,-0.150000006f,-0.150000006f,1.0f,0.0f,-0.0f,0.0f,0.0f,-1.0f,0.0f,1.0f,-0.0f);
            case ICE_CREAM -> matrix(0.0f,0.0f,-0.349999994f,1.0f,0.0f,0.0f,0.0f,0.0f,-1.0f,-0.0f,1.0f,0.0f);
            default -> null;
        };
    }
    private static Matrix4f matrix(float x,float y,float z,float r0,float r1,float r2,float u0,float u1,float u2,float b0,float b1,float b2){
        return new Matrix4f(r0,u0,b0,0,r1,u1,b1,0,r2,u2,b2,0,x,y,z,1);
    }
}
