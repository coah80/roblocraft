package com.roblocraft.client.capture;

import com.roblocraft.HungerRule;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.ui.RobloxMenu;
import com.roblocraft.client.ui.UiConfig;
import com.roblocraft.gear.GearActivatePayload;
import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.GearServer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;
import java.io.File;
import java.util.function.Consumer;

public final class SurvivalHudCapture {
    private static int ticks,pending;
    private static boolean finishing,hop;
    private static Horse horse;
    private SurvivalHudCapture(){}
    public static double forward(){return 0;}
    public static boolean jump(){return hop;}
    private static void server(Minecraft mc,Consumer<ServerPlayer> action){var server=mc.getSingleplayerServer();var id=mc.player.getUUID();server.execute(()->{var p=server.getPlayerList().getPlayer(id);if(p!=null)action.accept(p);});}
    private static void shot(Minecraft mc,String name){pending++;var dir=new File(mc.gameDirectory,"screenshots-capture");new File(dir,"screenshots").mkdirs();Screenshot.grab(dir,"hud-"+name+".png",mc.getMainRenderTarget(),message->mc.execute(()->{pending--;Roblocraft.LOGGER.info("[HudCapture] screenshot={} {}",name,message.getString());}));}
    private static void log(String key,Object value){Roblocraft.LOGGER.info("[HudCapture] {}={}",key,value);}
    private static void food(Minecraft mc,int food){server(mc,p->{p.getFoodData().setFoodLevel(food);p.getFoodData().setSaturation(0);p.getFoodData().setExhaustion(0);});}
    private static void clearEffects(ServerPlayer p){p.removeAllEffects();p.setAbsorptionAmount(0);}
    private static void view(Minecraft mc){mc.player.setYRot(0);mc.player.yBodyRot=0;RobloxCamera.INSTANCE.setView(140,18,18);}
    public static void tick(Minecraft mc){
        if(finishing){if(pending==0){Roblocraft.LOGGER.info("[HudCapture] done");mc.stop();}return;}
        if(mc.player==null||mc.level==null)return;
        if(ticks>0&&(com.roblocraft.client.loading.LoadingScreens.loading(mc.screen)||com.roblocraft.client.loading.LoadingSession.fadeAlpha()>0))return;
        ticks++;mc.options.hideGui=false;mc.options.pauseOnLostFocus=false;hop=false;
        if(ticks==1){UiConfig.uiScale=1;GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);server(mc,p->{
            HungerRule.set(p.server,true);log("hunger_rule_default",HungerRule.get());
            p.server.setDifficulty(Difficulty.EASY,true);p.setGameMode(GameType.SURVIVAL);p.setHealth(p.getMaxHealth());p.getFoodData().setFoodLevel(20);p.getFoodData().setSaturation(5);p.getFoodData().setExhaustion(0);clearEffects(p);
            p.getInventory().clearContent();for(var slot:EquipmentSlot.values())if(slot.isArmor())p.setItemSlot(slot,ItemStack.EMPTY);p.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);
            p.getInventory().setItem(0,new ItemStack(GearServer.ITEMS.get(GearKind.TURKEY_LEG)));p.getInventory().setItem(1,new ItemStack(GearServer.ITEMS.get(GearKind.BLOXY_COLA)));p.getInventory().setItem(2,new ItemStack(Items.GOLDEN_APPLE));p.getInventory().setItem(3,new ItemStack(Items.COOKED_BEEF,8));p.getInventory().setItem(4,new ItemStack(Items.TOTEM_OF_UNDYING));
            p.teleportTo(p.server.overworld(),.5,-60,.5,0,0);var l=p.serverLevel();l.setDayTime(6000);l.setWeatherParameters(0,6000,false,false);l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,p.server);l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,p.server);
            var all=new java.util.ArrayList<net.minecraft.world.entity.Entity>();l.getAllEntities().forEach(all::add);for(var e:all)if(e!=p)e.discard();
            for(int x=-12;x<=12;x++)for(int z=-10;z<=18;z++){l.setBlockAndUpdate(new BlockPos(x,-61,z),Blocks.GRASS_BLOCK.defaultBlockState());for(int y=-60;y<-45;y++)l.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());}
        });}
        if(ticks>=20&&ticks<600)view(mc);
        if(ticks==20)mc.player.getInventory().selected=0;
        if(ticks==30){log("idle_food",mc.player.getFoodData().getFoodLevel());shot(mc,"idle-full");}
        if(ticks==35)food(mc,14);
        if(ticks==45)shot(mc,"food-14");
        if(ticks==50)food(mc,9);
        if(ticks==60)shot(mc,"food-9-yellow");
        if(ticks==65)food(mc,7);
        if(ticks==75)food(mc,6);
        if(ticks==90)shot(mc,"food-6-red-hungry-toast");
        if(ticks==100)food(mc,3);
        if(ticks==110)shot(mc,"food-3-blink-a");
        if(ticks==115)shot(mc,"food-3-blink-b");
        if(ticks==130)food(mc,0);
        if(ticks==140)shot(mc,"food-0-starving-toast");
        if(ticks==225){log("starving_health",mc.player.getHealth());shot(mc,"food-0-starving-damage");}
        if(ticks==230){food(mc,7);server(mc,p->p.setHealth(p.getMaxHealth()));}
        if(ticks>=236&&ticks<=250)mc.player.setAirSupply(150);
        if(ticks==248)shot(mc,"underwater-hungry");
        if(ticks==255)server(mc,p->{p.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));p.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.IRON_CHESTPLATE));p.setItemSlot(EquipmentSlot.LEGS,new ItemStack(Items.IRON_LEGGINGS));p.setItemSlot(EquipmentSlot.FEET,new ItemStack(Items.IRON_BOOTS));});
        if(ticks==270){log("armor_value",mc.player.getArmorValue());shot(mc,"armor-15");}
        if(ticks==275)server(mc,p->{p.setHealth(70);p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION,2400,0));p.addEffect(new MobEffectInstance(MobEffects.REGENERATION,100,1));});
        if(ticks==290){log("absorption",mc.player.getAbsorptionAmount());shot(mc,"absorption-golden-apple");}
        if(ticks==295)server(mc,p->{clearEffects(p);p.setHealth(p.getMaxHealth());p.addEffect(new MobEffectInstance(MobEffects.POISON,600,0));});
        if(ticks==310)shot(mc,"poison");
        if(ticks==315)server(mc,p->{clearEffects(p);p.setHealth(p.getMaxHealth());p.addEffect(new MobEffectInstance(MobEffects.WITHER,400,0));});
        if(ticks==330)shot(mc,"wither");
        if(ticks==335)server(mc,p->{clearEffects(p);p.setHealth(p.getMaxHealth());var l=p.serverLevel();horse=EntityType.HORSE.create(l);horse.moveTo(p.getX(),p.getY(),p.getZ()+1,0,0);horse.setTamed(true);horse.setOwnerUUID(p.getUUID());horse.setHealth(horse.getMaxHealth()*.6f);horse.setNoAi(true);l.addFreshEntity(horse);p.startRiding(horse,true);});
        if(ticks==355){log("mount",mc.player.getVehicle());shot(mc,"mount-horse");}
        if(ticks==360)server(mc,p->{p.stopRiding();if(horse!=null)horse.discard();horse=null;p.teleportTo(.5,-60,.5);});
        if(ticks==370)server(mc,p->{p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,2400,1));p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION,300,0));p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,-1,0));});
        if(ticks==372){var recipes=mc.level.getRecipeManager().getAllRecipesFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING);if(!recipes.isEmpty())net.minecraft.client.gui.components.toasts.RecipeToast.addOrUpdate(mc.getToasts(),recipes.get(0));}
        if(ticks==385)shot(mc,"effects-three-toasts");
        if(ticks==390)server(mc,p->{clearEffects(p);p.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.TOTEM_OF_UNDYING));p.hurt(p.damageSources().generic(),1000);});
        if(ticks==396){log("totem_health",mc.player.getHealth());shot(mc,"totem-flash");}
        if(ticks==430)shot(mc,"totem-after");
        if(ticks==440)server(mc,p->{clearEffects(p);p.setHealth(p.getMaxHealth());p.getFoodData().setFoodLevel(10);p.getFoodData().setSaturation(0);p.getInventory().selected=0;log("gear_food_before",p.getFoodData().getFoodLevel());GearServer.activate(p,new GearActivatePayload(0,p.position().add(0,1,3),p.getLookAngle()));});
        if(ticks==450)server(mc,p->{log("turkey_leg_food_after",p.getFoodData().getFoodLevel()+" saturation="+p.getFoodData().getSaturationLevel());p.getFoodData().setFoodLevel(10);p.getFoodData().setSaturation(0);p.getInventory().selected=1;mc.player.getInventory().selected=1;});
        if(ticks==455)server(mc,p->GearServer.activate(p,new GearActivatePayload(1,p.position().add(0,1,3),p.getLookAngle())));
        if(ticks==530)server(mc,p->{log("bloxy_cola_food_after",p.getFoodData().getFoodLevel()+" saturation="+p.getFoodData().getSaturationLevel());p.getFoodData().setFoodLevel(10);p.getFoodData().setSaturation(0);var beef=new ItemStack(Items.COOKED_BEEF);p.eat(p.serverLevel(),beef,beef.get(DataComponents.FOOD));log("cooked_beef_food_after",p.getFoodData().getFoodLevel()+" saturation="+p.getFoodData().getSaturationLevel()+" canEat="+p.canEat(false));});
        if(ticks==540)server(mc,p->{p.getFoodData().setFoodLevel(20);p.getFoodData().setSaturation(0);p.getFoodData().setExhaustion(0);});
        if(ticks>=550&&ticks<610&&ticks%6==0)hop=true;
        if(ticks==615)server(mc,p->log("after_10_jumps_exhaustion",p.getFoodData().getExhaustionLevel()+" food="+p.getFoodData().getFoodLevel()));
        if(ticks==620){UiConfig.uiScale=1.5;food(mc,7);}
        if(ticks>=626&&ticks<=640)mc.player.setAirSupply(150);
        if(ticks==635)shot(mc,"scale1.5-topbar");
        if(ticks==645){UiConfig.uiScale=1;mc.setScreen(new RobloxMenu());}
        if(ticks==660&&mc.screen instanceof RobloxMenu menu)for(int i=0;i<4;i++)menu.keyPressed(GLFW.GLFW_KEY_PAGE_DOWN,0,0);
        if(ticks==675)shot(mc,"settings-hunger-row");
        if(ticks==680){if(mc.screen!=null)mc.screen.onClose();}
        if(ticks==690)server(mc,p->{for(var slot:EquipmentSlot.values())if(slot.isArmor())p.setItemSlot(slot,ItemStack.EMPTY);p.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);clearEffects(p);p.setHealth(p.getMaxHealth());p.getFoodData().setFoodLevel(20);});
        if(ticks==690)mc.getTextureManager().dumpAllSheets(new File(mc.gameDirectory,"screenshots-capture/sheets").toPath());
        if(ticks==700){UiConfig.save();finishing=true;}
    }
}
