package com.roblocraft;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

public final class DebrisRule extends SavedData {
    public static final boolean DEFAULT=true;
    public static final Factory<DebrisRule> FACTORY=new Factory<>(DebrisRule::new,DebrisRule::load,null);
    private static volatile boolean remote=DEFAULT;
    private boolean value=DEFAULT;
    private static DebrisRule rule(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(FACTORY,"roblocraft_debris_rule");}
    private static DebrisRule load(CompoundTag tag,HolderLookup.Provider registries){var rule=new DebrisRule();rule.value=!tag.contains("Despawn")||tag.getBoolean("Despawn");return rule;}
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries){tag.putBoolean("Despawn",value);return tag;}
    public static boolean get(MinecraftServer server){return rule(server).value;}
    public static boolean enabled(ServerLevel level){return get(level.getServer());}
    public static boolean remote(){return remote;}
    public static void applyRemote(boolean on){remote=on;}
    public static void set(MinecraftServer server,boolean on){var rule=rule(server);rule.value=on;rule.setDirty();for(var player:server.getPlayerList().getPlayers())send(player);}
    public static void send(ServerPlayer player){if(ServerPlayNetworking.canSend(player,DebrisRulePayload.TYPE))ServerPlayNetworking.send(player,new DebrisRulePayload(get(player.server)));}
}
