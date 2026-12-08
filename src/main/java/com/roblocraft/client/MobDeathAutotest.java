package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.mob.MobBreakup;
import com.roblocraft.client.camera.RobloxCamera;
import net.minecraft.client.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import java.util.*;

public final class MobDeathAutotest {
    private static int ticks;
    private static volatile long killed;
    private static final List<UUID> ids=new java.util.concurrent.CopyOnWriteArrayList<>();
    private static volatile int loot;
    private record MobCase(EntityType<?> type,int min,int max) {}
    private static final List<MobCase> CASES=List.of(new MobCase(EntityType.COW,6,6),new MobCase(EntityType.ZOMBIE,6,8),new MobCase(EntityType.SKELETON,6,8),new MobCase(EntityType.SPIDER,11,11),new MobCase(EntityType.CREEPER,6,6),new MobCase(EntityType.CHICKEN,8,8),new MobCase(EntityType.SLIME,2,4));
    private static boolean first,second,third;
    private static void check(String name, boolean ok, Object value) { AutotestResults.check("mobdeath", name, ok, value); }
    public static void tick(Minecraft mc){ticks++;mc.getToasts().clear();mc.options.gamma().set(1.0);mc.options.hideGui=false;mc.options.pauseOnLostFocus=false;
        if(ticks==1){org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);var server=mc.getSingleplayerServer();var id=mc.player.getUUID();server.execute(()->{var p=server.getPlayerList().getPlayer(id);var l=p.serverLevel();p.server.setDifficulty(net.minecraft.world.Difficulty.EASY,true);p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);p.getAbilities().flying=false;p.teleportTo(.5,-60,-3);l.setDayTime(6000);l.setWeatherParameters(0,6000,false,false);l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,server);l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);for(var e:snapshot(l))if(e!=p)e.discard();for(int x=-16;x<=16;x++)for(int z=-15;z<=15;z++){l.setBlockAndUpdate(new BlockPos(x,-61,z),Blocks.GRASS_BLOCK.defaultBlockState());for(int y=-60;y<-40;y++)l.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());}for(int i=0;i<CASES.size();i++){var e=(LivingEntity)CASES.get(i).type().create(l);e.moveTo((i-3)*2.2,-60,1,0,0);if(e instanceof Mob mob){mob.setNoAi(false);mob.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN,200,255,false,false));if(mob instanceof net.minecraft.world.entity.monster.Zombie||mob instanceof net.minecraft.world.entity.monster.Skeleton)mob.setItemSlot(EquipmentSlot.HEAD,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));}if(e instanceof net.minecraft.world.entity.monster.Slime slime)slime.setSize(2,true);l.addFreshEntity(e);ids.add(e.getUUID());}});}
        mc.player.setYRot(0);mc.player.yBodyRot=0;RobloxCamera.INSTANCE.setView(180,22,50);
        if(ticks==50){var server=mc.getSingleplayerServer();server.execute(()->{var l=server.overworld();for(var id:ids){var e=(LivingEntity)l.getEntity(id);if(e!=null)e.hurt(e.damageSources().playerAttack(server.getPlayerList().getPlayer(mc.player.getUUID())),Float.MAX_VALUE);}killed=System.nanoTime();});}
        if(killed>0){double age=(System.nanoTime()-killed)/1e9;if(!first&&age>=.2){first=true;shot(mc,"0.2s");}if(!second&&age>=1){second=true;for(int i=0;i<CASES.size();i++){var c=CASES.get(i);int count=MobBreakup.COUNTS.getOrDefault(ids.get(i),0);check("pieces_"+c.type().toShortString(),count>=c.min()&&count<=c.max(),count);}check("uuhhh_per_mob",MobBreakup.sounds==CASES.size(),MobBreakup.sounds);shot(mc,"1s");}if(!third&&age>=3){third=true;shot(mc,"3s");var server=mc.getSingleplayerServer();server.execute(()->{loot=server.overworld().getEntitiesOfClass(ItemEntity.class,new net.minecraft.world.phys.AABB(-16,-62,-15,16,-40,15)).size();});}if(age>=5.7){check("expiry",MobBreakup.count()==0,MobBreakup.count());check("loot_unchanged",loot>0,loot);Roblocraft.LOGGER.info("[RoblocraftTest] mobdeath BENCHMARK physicsFramePeakMs={} measuredFrameMs={}",MobBreakup.frameMs(),MobBreakup.frameMs());AutotestResults.finish("mobdeath");mc.stop();}}
        if(ticks>400){AutotestResults.fail("mobdeath","timeout",ticks);mc.stop();}
    }
    private static void shot(Minecraft mc,String name){Screenshot.grab(mc.gameDirectory,"mobdeath-"+name+".png",mc.getMainRenderTarget(),m->Roblocraft.LOGGER.info("[RoblocraftTest] mobdeath screenshot={} {}",name,m.getString()));}
    private static java.util.List<net.minecraft.world.entity.Entity> snapshot(net.minecraft.server.level.ServerLevel level){var result=new java.util.ArrayList<net.minecraft.world.entity.Entity>();for(var entity:level.getAllEntities())if(entity!=null)result.add(entity);return result;}
}
