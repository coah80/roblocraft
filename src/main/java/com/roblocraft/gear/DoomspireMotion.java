package com.roblocraft.gear;

import com.roblocraft.DoomspireRule;
import com.roblocraft.RobloxServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

public final class DoomspireMotion {
    public static final double SUPPORT_SPEED=.68,BALL_SUPPORT=.55,SWORD_SPEED=.12,BOOST_SCALE=.9;
    private static final java.util.Map<ServerPlayer,Flight> flights=new java.util.WeakHashMap<>();
    private static final java.util.Map<ServerPlayer,Boost> boosts=new java.util.WeakHashMap<>();
    private static final class Flight {
        final net.minecraft.world.level.Level level;
        final long started;
        boolean airborne;
        long groundTick;
        Flight(ServerPlayer player){level=player.level();started=level.getGameTime();airborne=!player.onGround()&&!player.isInLiquid();}
    }
    private record Boost(double y,long until){}
    public static double blastScale(double radiusBlocks){return Math.min(1.3,.87+Math.max(0,radiusBlocks-1.44)*.149);}
    public static boolean applies(Player player){return player instanceof ServerPlayer server&&DoomspireRule.enabled(server.serverLevel())&&!RobloxServer.enabled(player);}
    public static void launch(Player player){if(applies(player)){var server=(ServerPlayer)player;flights.put(server,new Flight(server));server.resetFallDistance();}}
    public static void expectBoost(ServerPlayer player){if(applies(player))boosts.put(player,new Boost(player.getY(),player.level().getGameTime()+10));}
    public static void tick(Player player){
        if(!(player instanceof ServerPlayer server))return;
        if(!applies(player)||!player.isAlive()||player.isSpectator()||player.getAbilities().flying){flights.remove(server);boosts.remove(server);return;}
        long now=player.level().getGameTime();var boost=boosts.get(server);
        if(boost!=null){if(now>boost.until)boosts.remove(server);else if(player.getY()>boost.y+1.5){launch(player);boosts.remove(server);}}
        var flight=flights.get(server);if(flight==null)return;
        if(flight.level!=player.level()){flights.remove(server);return;}
        if(!player.onGround()&&!player.isInLiquid()){flight.airborne=true;flight.groundTick=0;}
        else if(flight.groundTick==0)flight.groundTick=now;
        else if(now-flight.groundTick>2||!flight.airborne&&now-flight.started>10)flights.remove(server);
    }
    public static boolean landing(Player player){
        if(!(player instanceof ServerPlayer server))return false;
        var flight=flights.remove(server);
        return flight!=null&&flight.level==player.level()&&applies(player);
    }
}
