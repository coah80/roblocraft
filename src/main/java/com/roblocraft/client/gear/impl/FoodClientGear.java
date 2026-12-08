package com.roblocraft.client.gear.impl;

import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.fx.EffectDefinitions;
import com.roblocraft.client.fx.FxSystem;
import com.roblocraft.client.fx.ParticleEmitter;
import com.roblocraft.gear.FoodEatenPayload;
import com.roblocraft.gear.GearKind;
import com.roblocraft.humanoid.Humanoid;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class FoodClientGear extends com.roblocraft.client.gear.GearClientBehavior {
    private static boolean registered;
    private static final Map<Integer,Long> SPEED_UNTIL=new HashMap<>();
    private static final Map<Integer,Double> SPEED_VALUE=new HashMap<>();
    private static final Map<Integer,List<ParticleEmitter>> GLOW=new HashMap<>();
    private static final Map<Integer,Long> GLOW_UNTIL=new HashMap<>();
    private static boolean modOn;
    public FoodClientGear(GearKind kind){super(kind);}
    @Override public void initialize(){
        if(registered)return;
        registered=true;
        ClientPlayNetworking.registerGlobalReceiver(FoodEatenPayload.TYPE,(payload,context)->receive(payload));
        ConsumablePose.register();
    }
    private static boolean gripSwap(GearKind kind){return switch(kind){case TURKEY_LEG,TACO,CAKE,CHEEZBURGER,CHOCOLATE_MILK->true;default->false;};}
    @Override public boolean altGrip(int playerId){return gripSwap(kind)&&ConsumablePose.drinking(playerId,kind);}
    private static void receive(FoodEatenPayload payload){
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        long now=mc.level.getGameTime();
        if(payload.food()>=0&&payload.food()<GearKind.values().length&&!gripSwap(GearKind.values()[payload.food()])){
            if(mc.level.getEntity(payload.player()) instanceof AbstractClientPlayer player)AvatarClient.playToolAnim(player,"Slash");
        }
        switch(payload.variant()){
            case FoodEatenPayload.BUFF->{
                if(mc.level.getEntity(payload.player()) instanceof AbstractClientPlayer self&&self==mc.player){
                    GearKind kind=payload.food()>=0&&payload.food()<GearKind.values().length?GearKind.values()[payload.food()]:null;
                    if(kind==GearKind.ICE_CREAM){
                        if(payload.seed()<0){SPEED_VALUE.put(payload.player(),12.0);SPEED_UNTIL.put(payload.player(),now+200);}
                        else{SPEED_VALUE.put(payload.player(),20.0*payload.seed());SPEED_UNTIL.put(payload.player(),now+200);}
                    }
                }
            }
            case FoodEatenPayload.SMOKE->smoke(payload.player(),now+payload.seed());
            case FoodEatenPayload.CLEAR->clear(payload.player());
            default->{}
        }
    }
    private static void clear(int id){
        SPEED_UNTIL.remove(id);SPEED_VALUE.remove(id);
        var emitters=GLOW.remove(id);
        if(emitters!=null)FxSystem.stop(emitters);
        GLOW_UNTIL.remove(id);
        if(SPEED_UNTIL.isEmpty()&&modOn){
            modOn=false;
            var controller=com.roblocraft.client.RobloxPlayerState.INSTANCE.getController();
            if(controller!=null)controller.humanoid().removeMod("food");
        }
    }
    private static void smoke(int id,long until){
        stopGlow(id);
        var mc=Minecraft.getInstance();
        if(mc.level==null||!(mc.level.getEntity(id) instanceof AbstractClientPlayer player))return;
        GLOW.put(id,FxSystem.attach(EffectDefinitions.smoke(.1f,2,.5f,0xffffff),FxSystem.torso(player,1)));
        GLOW_UNTIL.put(id,until);
    }
    private static void stopGlow(int id){
        var emitters=GLOW.remove(id);
        if(emitters!=null)FxSystem.stop(emitters);
        GLOW_UNTIL.remove(id);
    }
    @Override public void tick(Minecraft mc,boolean held){
        if(mc.player==null||mc.level==null)return;
        long now=mc.level.getGameTime();
        int id=mc.player.getId();
        SPEED_UNTIL.entrySet().removeIf(entry->now>=entry.getValue());
        boolean active=SPEED_UNTIL.containsKey(id)&&com.roblocraft.RobloxServer.enabled(mc.player);
        if(active&&!modOn){
            modOn=true;
            var controller=com.roblocraft.client.RobloxPlayerState.INSTANCE.getController();
            if(controller!=null)controller.humanoid().setMod("food",new Humanoid.Mod(){
                @Override public void beforeStep(Humanoid humanoid){
                    double speed=16;
                    if(SPEED_VALUE.containsKey(id))speed=SPEED_VALUE.get(id);
                    humanoid.walkSpeed=speed;
                }
            });
        }else if(!active&&modOn){
            modOn=false;
            var controller=com.roblocraft.client.RobloxPlayerState.INSTANCE.getController();
            if(controller!=null)controller.humanoid().removeMod("food");
        }
    }
    @Override public void render(WorldRenderContext context,boolean held){
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        long now=mc.level.getGameTime();
        float partial=context.tickCounter().getGameTimeDeltaPartialTick(false);
        for(var entry:new ArrayList<>(GLOW.entrySet())){
            int id=entry.getKey();
            if(now>=GLOW_UNTIL.getOrDefault(id,0L)){stopGlow(id);continue;}
            if(mc.level.getEntity(id) instanceof AbstractClientPlayer player){
                var frame=FxSystem.torso(player,partial);
                for(var emitter:entry.getValue())emitter.frame.set(frame);
            }
        }
    }
    @Override public void disconnect(){
        for(int id:new ArrayList<>(GLOW.keySet()))stopGlow(id);
        GLOW_UNTIL.clear();
        SPEED_UNTIL.clear();SPEED_VALUE.clear();
        modOn=false;
    }
}
