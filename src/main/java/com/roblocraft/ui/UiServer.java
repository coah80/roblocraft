package com.roblocraft.ui;

import com.roblocraft.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.damagesource.DamageSource;

public final class UiServer {
    public static final LeaderStats STATS=new LeaderStats();
    public static void initialize() {
        PayloadTypeRegistry.playS2C().register(StatsPayload.TYPE,StatsPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ResetPayload.TYPE,ResetPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ClearPhysicsPayload.TYPE,ClearPhysicsPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ClearPhysicsPayload.TYPE,(p,c)->{
            var player=c.player();
            if(!player.server.isSingleplayerOwner(player.getGameProfile())&&!player.hasPermissions(2)){player.sendSystemMessage(net.minecraft.network.chat.Component.literal("Clearing physics is unavailable on this server."));return;}
            com.roblocraft.parts.PhysicsParts.clearAll(player.serverLevel());
        });
        ServerPlayNetworking.registerGlobalReceiver(ResetPayload.TYPE,(p,c)->{
            var player=c.player();if(!RobloxServer.enabled(player)||!player.isAlive())return;
            var key=ResourceKey.create(Registries.DAMAGE_TYPE,ResourceLocation.fromNamespaceAndPath("roblocraft","reset"));
            player.hurt(new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key)),Float.MAX_VALUE);
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((victim,source)->{
            if(victim instanceof ServerPlayer p)STATS.died(p.getUUID());
            var killer=victim.getKillCredit();
            if(killer instanceof ServerPlayer p && killer!=victim)STATS.killed(p.getUUID());
        });
        ServerTickEvents.END_SERVER_TICK.register(s->{if(s.getTickCount()%20!=0)return;for(var p:s.getPlayerList().getPlayers()){var score=STATS.get(p.getUUID());for(var viewer:s.getPlayerList().getPlayers())if(ServerPlayNetworking.canSend(viewer,StatsPayload.TYPE))ServerPlayNetworking.send(viewer,new StatsPayload(p.getUUID(),score.kos(),score.wos(),p.experienceLevel));}});
        ServerLifecycleEvents.SERVER_STOPPED.register(s->STATS.clear());
    }
}
