package com.roblocraft;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

public final class DoomspireRule extends SavedData {
    public static final boolean DEFAULT=true;
    public static final Factory<DoomspireRule> FACTORY=new Factory<>(DoomspireRule::new,DoomspireRule::load,null);
    private static volatile boolean remote=DEFAULT;
    private boolean value=DEFAULT&&!Boolean.getBoolean("roblocraft.autotest");
    private static final java.util.Map<MinecraftServer,java.util.Map<java.util.UUID,Long>> protection=new java.util.WeakHashMap<>();
    public static void protectBlast(ServerLevel level,ServerPlayer owner,net.minecraft.world.phys.Vec3 center){
        if(owner==null||!enabled(level)||owner.position().distanceTo(center)>=30*com.roblocraft.gear.GearMath.STUD)return;
        var timers=protection.computeIfAbsent(level.getServer(),server->new java.util.HashMap<>());
        timers.entrySet().removeIf(entry->entry.getValue()<level.getGameTime());
        for(var player:level.players())if(player==owner||owner.getTeam()!=null&&player.getTeam()!=null&&owner.getTeam().getColor()==player.getTeam().getColor())timers.put(player.getUUID(),level.getGameTime()+11);
    }
    public static boolean protectedFromGear(net.minecraft.world.entity.Entity entity){
        if(!(entity instanceof ServerPlayer player)||!enabled(player.serverLevel()))return false;
        var timers=protection.get(player.server);
        return timers!=null&&timers.getOrDefault(player.getUUID(),Long.MIN_VALUE)>player.serverLevel().getGameTime();
    }
    public static void clear(MinecraftServer server){protection.remove(server);}
    private static DoomspireRule rule(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(FACTORY,"roblocraft_doomspire_rule");}
    private static DoomspireRule load(CompoundTag tag,HolderLookup.Provider registries){var rule=new DoomspireRule();rule.value=tag.contains("Tools")?tag.getBoolean("Tools"):!tag.contains("SelfBlast")||tag.getBoolean("SelfBlast");return rule;}
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries){tag.putBoolean("Tools",value);return tag;}
    public static boolean get(MinecraftServer server){return rule(server).value;}
    public static boolean enabled(ServerLevel level){return get(level.getServer());}
    public static boolean remote(){return remote;}
    public static void applyRemote(boolean on){remote=on;}
    public static void set(MinecraftServer server,boolean on){var rule=rule(server);rule.value=on;rule.setDirty();for(var player:server.getPlayerList().getPlayers())send(player);}
    public static void send(ServerPlayer player){if(ServerPlayNetworking.canSend(player,DoomspireRulePayload.TYPE))ServerPlayNetworking.send(player,new DoomspireRulePayload(get(player.server)));}
}
