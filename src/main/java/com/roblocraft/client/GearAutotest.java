package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.gear.*;
import com.roblocraft.parts.*;
import com.roblocraft.physics.Material;
import com.roblocraft.client.camera.RobloxCamera;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.network.*;
import net.minecraft.network.*;
import net.minecraft.network.protocol.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import org.joml.*;
import java.lang.Math;
import java.util.*;

public final class GearAutotest {
    private static boolean started,finished;
        private static volatile String screenshot;
    private static volatile int phase,t;
    private static ServerPlayer player;
    private static ServerLevel level;
    private static Zombie zombie;
    private static Cow cow;
    private static GearProjectile projectile,firstPaint;
    private static Vec3 initial;
    private static List<PhysicsPartEntity> wall=List.of();
    private static List<Vec3> wallInitial=List.of();
    private static PhysicsPartEntity dragged;
    private static ServerPlayer lunger, sweeper;
    private static Vec3 rollStart;
    private static double peak,total,steady,serverPeak;
    private static double serverSteady;
    private static int samples;
    private static boolean bounced,hit;
    private static int exitDelay;
    private static int clientPhase=-1;
    private static void check(String gear,String name,boolean ok,Object value){
        AutotestResults.check("gears",gear+"_"+name,ok,value);
    }
    public static void clientTick(Minecraft mc){
        if(!started){
            started=true;mc.options.hideGui=true;mc.options.pauseOnLostFocus=false;mc.options.fov().set(70);
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);
            ServerTickEvents.END_WORLD_TICK.register(GearAutotest::tick);
            var server=mc.getSingleplayerServer();var uuid=mc.player.getUUID();
            server.execute(()->{player=server.getPlayerList().getPlayer(uuid);level=player.serverLevel();prepare();});
        }
        if(clientPhase!=phase){clientPhase=phase;com.roblocraft.client.gear.GearRenderer.clear();mc.particleEngine.setLevel(mc.level);}
        mc.player.setYRot(0);mc.player.yBodyRot=0;mc.player.yHeadRot=0;mc.player.setXRot(0);
        RobloxCamera.INSTANCE.setView(phase==0||phase==6?120:90,18,phase==0||phase==6?18:32);
        String shot=screenshot;
        if(shot!=null){screenshot=null;Screenshot.grab(mc.gameDirectory,"gear-"+shot+".png",mc.getMainRenderTarget(),m->Roblocraft.LOGGER.info("[RoblocraftTest] gear screenshot={} {}",shot,m.getString()));}
        if(finished&&++exitDelay>=40){mc.stop();}
    }
    private static void verifyReleaseRecipes(){
        record Grid(String id,String[] rows,Map<Character,Item> key){}
        var stud=com.roblocraft.stud.Studcraft.STUD;
        var grids=List.of(
            new Grid("sword",new String[]{" O "," I ","ISI"},Map.of('O',stud,'I',Items.IRON_INGOT,'S',Items.STICK)),
            new Grid("rocket_launcher",new String[]{"IOI","DFT","IOI"},Map.of('I',Items.IRON_INGOT,'O',stud,'D',Items.DISPENSER,'F',Items.FIREWORK_ROCKET,'T',Items.TNT)),
            new Grid("slingshot",new String[]{"SGS"," L ","SOS"},Map.of('S',Items.STICK,'G',Items.STRING,'L',Items.LEATHER,'O',stud)),
            new Grid("superball",new String[]{" O ","BYB"," B "},Map.of('O',stud,'B',Items.SLIME_BALL,'Y',Items.RED_DYE)),
            new Grid("paintball_gun",new String[]{"YYY","IIP","OSO"},Map.of('Y',Items.RED_DYE,'I',Items.IRON_INGOT,'P',Items.PISTON,'O',stud,'S',Items.STICK)),
            new Grid("trowel",new String[]{" II"," II","SO "},Map.of('I',Items.IRON_INGOT,'S',Items.STICK,'O',stud)),
            new Grid("timebomb",new String[]{"TCG","OO "},Map.of('T',Items.TNT,'C',Items.CLOCK,'G',Items.STRING,'O',stud)),
            new Grid("roblox_flint_and_steel",new String[]{"FRO"},Map.of('F',Items.FLINT_AND_STEEL,'R',Items.RED_DYE,'O',stud)),
            new Grid("roblox_campfire",new String[]{"CRO"},Map.of('C',Items.CAMPFIRE,'R',Items.RED_DYE,'O',stud)));
        var manager=level.getRecipeManager();
        for(var grid:grids){
            boolean crafted=true,collision=false;
            for(boolean mirror:new boolean[]{false,true})for(int oy=0;oy<=3-grid.rows().length;oy++)for(int ox=0;ox<=3-grid.rows()[0].length();ox++){
                var slots=new ArrayList<ItemStack>(Collections.nCopies(9,ItemStack.EMPTY));
                for(int y=0;y<grid.rows().length;y++)for(int x=0;x<grid.rows()[y].length();x++){char c=grid.rows()[y].charAt(mirror?grid.rows()[y].length()-1-x:x);if(c!=' ')slots.set((y+oy)*3+x+ox,new ItemStack(grid.key().get(c)));}
                var input=net.minecraft.world.item.crafting.CraftingInput.of(3,3,slots);
                var matching=manager.getRecipesFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,input,level);
                collision|=matching.stream().anyMatch(r->!r.id().toString().equals("roblocraft:"+grid.id()));
                crafted&=matching.size()==1&&matching.getFirst().value().assemble(input,level.registryAccess()).is(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("roblocraft",grid.id())))&&matching.getFirst().value().assemble(input,level.registryAccess()).getCount()==1;
            }
            check("recipe",grid.id()+"_crafts",crafted,grid.id());
            check("recipe",grid.id()+"_no_vanilla_collision",!collision,"all offsets and mirrors, all loaded recipes");
        }
        var fresh=fake("recipeunlock",new Vec3(24,-60,0),GameType.SURVIVAL);
        fresh.getInventory().clearContent();
        fresh.initInventoryMenu();
        var sword=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("roblocraft","sword");
        var slingshot=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("roblocraft","slingshot");
        var superball=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("roblocraft","superball");
        check("recipe","fresh_player_unknown",!fresh.getRecipeBook().contains(sword)&&!fresh.getRecipeBook().contains(slingshot)&&!fresh.getRecipeBook().contains(superball),"before pickup");
        for(var ingredient:List.of(Items.STICK,Items.SLIME_BALL)){
            var drop=new ItemEntity(level,fresh.getX(),fresh.getY(),fresh.getZ(),new ItemStack(ingredient));
            drop.setNoPickUpDelay();drop.playerTouch(fresh);fresh.inventoryMenu.broadcastChanges();
            if(ingredient==Items.STICK)check("recipe","stick_unlocks_sword_and_slingshot",fresh.getRecipeBook().contains(sword)&&fresh.getRecipeBook().contains(slingshot)&&!fresh.getRecipeBook().contains(superball),"one picked-up stick");
            else check("recipe","slime_unlocks_superball",fresh.getRecipeBook().contains(superball),"one picked-up slime ball");
            drop.discard();
        }
        fresh.discard();
        var tools=new ArrayList<Item>();for(var kind:GearKind.values())if(kind.buildTool())tools.add(GearServer.ITEMS.get(kind));tools.add(com.roblocraft.f3x.F3xServer.ITEM);
        for(var item:tools){String id=BuiltInRegistries.ITEM.getKey(item).getPath();check("creative",id+"_epic",item.getDefaultInstance().getRarity()==Rarity.EPIC,item);check("creative",id+"_no_recipe",manager.getRecipes().stream().noneMatch(r->r.value().getResultItem(level.registryAccess()).is(item)),item);}
    }
    private static void prepare(){
        player.server.setDifficulty(Difficulty.EASY,true);player.setGameMode(GameType.CREATIVE);player.getAbilities().flying=false;
        level.setWeatherParameters(0,6000,false,false);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false,player.server);
        level.setDayTime(6000);level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,player.server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,player.server);
        level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(true,player.server);
        for(var entity:snapshot(level))if(entity!=player&&!(entity instanceof net.minecraft.world.entity.player.Player))entity.discard();
        for(int x=-15;x<=15;x++)for(int z=-10;z<=32;z++){
            level.setBlockAndUpdate(new BlockPos(x,-61,z),Blocks.STONE.defaultBlockState());
            for(int y=-60;y<=-40;y++)level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());
        }
        player.teleportTo(.5,-60,.5);player.setYRot(0);player.yBodyRot=0;
        record Registration(GearKind kind,String id) {}
        for(var row:List.of(new Registration(GearKind.SWORD,"sword"),new Registration(GearKind.ROCKET_LAUNCHER,"rocket_launcher"),new Registration(GearKind.SLINGSHOT,"slingshot"),new Registration(GearKind.SUPERBALL,"superball"),new Registration(GearKind.PAINTBALL_GUN,"paintball_gun"),new Registration(GearKind.TROWEL,"trowel"),new Registration(GearKind.TIMEBOMB,"timebomb"),new Registration(GearKind.GRAB,"grab"),new Registration(GearKind.CLONE,"clone"),new Registration(GearKind.HAMMER,"hammer"),new Registration(GearKind.MOVE,"move"))){
            var item=GearServer.ITEMS.get(row.kind());check("framework","registered_"+row.id(),item instanceof GearItem gear&&gear.kind==row.kind()&&BuiltInRegistries.ITEM.getKey(item).toString().equals("roblocraft:"+row.id()),item);
        }
        verifyReleaseRecipes();
        var freshJoin=fake("freshjoin",new Vec3(12,-60,.5),GameType.SURVIVAL);
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.invoker().onPlayReady(freshJoin.connection,net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.getSender(freshJoin),freshJoin.server);
        check("framework","fresh_join_no_gears",java.util.stream.IntStream.range(0,freshJoin.getInventory().getContainerSize()).noneMatch(i->freshJoin.getInventory().getItem(i).getItem() instanceof GearItem),freshJoin.getInventory().items);
        freshJoin.discard();
        level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(false,player.server);
        var victim=fake("geardrop",new Vec3(8,-60,.5),GameType.SURVIVAL);
        ((GearEffects)victim).roblocraft$forceUntil(0);
        victim.getInventory().clearContent();
        victim.getInventory().setItem(0,new ItemStack(GearServer.ITEMS.get(GearKind.SWORD)));
        victim.hurt(victim.damageSources().genericKill(),1000);
        var deathDrops=level.getEntitiesOfClass(ItemEntity.class,victim.getBoundingBox().inflate(8),e->e.getItem().is(GearServer.ITEMS.get(GearKind.SWORD)));
        check("framework","gear_drops_on_death",!victim.isAlive()&&victim.getInventory().getItem(0).isEmpty()&&deathDrops.size()==1,deathDrops.size());
        deathDrops.forEach(Entity::discard);victim.discard();
        check("framework","stack_size",GearServer.ITEMS.values().stream().allMatch(i->i.getDefaultMaxStackSize()==1&&!i.getDefaultInstance().isDamageableItem()),10);
        player.getInventory().clearContent();
        player.getInventory().setItem(0,new ItemStack(Items.DIAMOND));
        long room=player.getInventory().items.stream().filter(ItemStack::isEmpty).count();
        long defaults=Arrays.stream(GearKind.values()).filter(GearKind::defaultGear).count();
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack(),"roblocraft gears");
        long got=player.getInventory().items.stream().filter(i->i.getItem() instanceof GearItem).count();
        check("framework","command_full_set_no_overwrite",player.getInventory().getItem(0).is(Items.DIAMOND)&&got==Math.min(defaults,room),got);
        player.getInventory().clearContent();
        player.getInventory().selected=0;
        player.getInventory().setItem(0,new ItemStack(GearServer.ITEMS.get(GearKind.SWORD)));
        check("drop","tool_drops",player.drop(true)&&player.getInventory().getItem(0).isEmpty(),player.getInventory().getItem(0));
        var dropped=level.getEntitiesOfClass(ItemEntity.class,player.getBoundingBox().inflate(4),e->e.getItem().is(GearServer.ITEMS.get(GearKind.SWORD)));
        check("drop","tool_pickup",dropped.size()==1,dropped.size());
        if(dropped.size()==1){dropped.getFirst().setNoPickUpDelay();dropped.getFirst().playerTouch(player);check("drop","pickup_inventory",player.getInventory().contains(new ItemStack(GearServer.ITEMS.get(GearKind.SWORD))),player.getInventory().items);}
        player.getInventory().clearContent();
        for(var kind:List.of(GearKind.GRAB,GearKind.CLONE,GearKind.HAMMER,GearKind.MOVE)){player.getInventory().setItem(0,new ItemStack(GearServer.ITEMS.get(kind)));check("drop","hopperbin_"+kind.id,!player.drop(true)&&!player.getInventory().getItem(0).isEmpty(),player.getInventory().getItem(0));}
        player.getInventory().clearContent();
        String only=System.getProperty("roblocraft.autotest.gear");
        if(only!=null)phase=GearKind.valueOf(only.toUpperCase(java.util.Locale.ROOT)).ordinal();
        Roblocraft.LOGGER.info("[RoblocraftTest] gears prepared difficulty=easy seed=1337");
    }
    private static void clear(){
        PhysicsParts.manager(level).clear();
        for(var entity:snapshot(level))if(entity!=player&&(entity instanceof ServerPlayer||entity instanceof GearProjectile||entity instanceof Zombie||entity instanceof Cow||entity instanceof ItemEntity))entity.discard();
        zombie=null;cow=null;projectile=null;dragged=null;hit=false;bounced=false;
        player.teleportTo(.5,-60,.5);player.setYRot(0);player.yBodyRot=0;player.setDeltaMovement(Vec3.ZERO);
        for(int x=-6;x<=6;x++)for(int z=-6;z<=16;z++){
            for(int y=-63;y<=-61;y++)level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.STONE.defaultBlockState());
            for(int y=-60;y<=-54;y++)level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());
        }
        level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(true,player.server);
    }
    private static void equip(GearKind kind){player.getInventory().setItem(0,GearServer.freshStack(kind));player.getInventory().selected=0;}
    private static boolean activate(Vec3 target){return GearServer.activate(player,new GearActivatePayload(0,target,target.subtract(player.getEyePosition()).normalize()));}
    private static Zombie zombie(Vec3 pos){
        var z=EntityType.ZOMBIE.create(level);z.moveTo(pos.x,pos.y,pos.z,180,0);z.setNoAi(true);z.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.LEATHER_HELMET));z.setDropChance(EquipmentSlot.HEAD,0);level.addFreshEntity(z);return z;
    }
    private static Cow cow(Vec3 pos){var c=EntityType.COW.create(level);c.moveTo(pos.x,pos.y,pos.z,180,0);c.setNoAi(true);level.addFreshEntity(c);return c;}
    private static GearProjectile projectile(){return level.getEntitiesOfClass(GearProjectile.class,new AABB(-100,-100,-100,100,100,200)).stream().max(Comparator.comparingInt(Entity::getId)).orElse(null);}
    private static ServerPlayer fake(String name,Vec3 pos,GameType mode){
        var profile=new GameProfile(UUID.randomUUID(),name);
        var p=new ServerPlayer(player.server,level,profile,ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(player.server,new Connection(PacketFlow.SERVERBOUND),p,CommonListenerCookie.createInitial(profile,false)){
            @Override public void send(Packet<?> packet){}
            @Override public void send(Packet<?> packet,PacketSendListener listener){}
        };
        p.setGameMode(mode);p.setPos(pos);p.setNoGravity(true);level.addNewPlayer(p);for(int i=0;i<60;i++)p.tick();return p;
    }
    private static void equip(ServerPlayer p,GearKind kind){p.getInventory().selected=0;p.getInventory().setItem(0,GearServer.freshStack(kind));}
    private static boolean activate(ServerPlayer p,Vec3 target){return GearServer.activate(p,new GearActivatePayload(0,target,target.subtract(p.getEyePosition()).normalize()));}
    private static void bombInteractions(){
        clear();var bomb=GearServer.spawn(player,GearKind.TIMEBOMB,new Vec3(.5,-55,6.5),Vec3.ZERO,0xc4281c);RobloxExplosion.explode(level,new Vec3(.5,-55,6.5),4,500000,player,false);check("timebomb","explosion_impulse",bomb.velocity.length()>.1,bomb.velocity);
        clear();var p=fake("pusher",new Vec3(.5,-55,6.5).add(0,-.9,0),GameType.SURVIVAL);p.setDeltaMovement(.1,0,0);bomb=GearServer.spawn(player,GearKind.TIMEBOMB,new Vec3(.5,-55,6.5),Vec3.ZERO,0xc4281c);bomb.tick();check("timebomb","player_push",bomb.velocity.x>1,bomb.velocity);
        clear();p=fake("positionpusher",new Vec3(.5,-55,6.5).add(0,-.9,0),GameType.SURVIVAL);bomb=GearServer.spawn(player,GearKind.TIMEBOMB,new Vec3(.5,-55,6.5),Vec3.ZERO,0xc4281c);bomb.tick();p.setPos(p.position().add(.1,0,0));p.setDeltaMovement(Vec3.ZERO);bomb.tick();check("timebomb","player_position_push",bomb.velocity.x>1,bomb.velocity);
    }
    private static void next(){phase=System.getProperty("roblocraft.autotest.gear")==null?phase+1:11;t=0;}
    private static void tick(ServerLevel current){
        if(level==null||current!=level||finished)return;t++;
        try{
            switch(phase){
                case 0->sword();case 1->rocket();case 2->slingshot();case 3->superball();case 4->paintball();case 5->trowel();case 6->bomb();case 7->grab();case 8->cloneGear();case 9->hammer();case 10->performance();default->finish();
            }
        }catch(Exception e){AutotestResults.fail("gears","exception",e);Roblocraft.LOGGER.error("[RoblocraftTest] gear=scenario check=exception FAIL phase={} tick={}",phase,t,e);next();}
    }
    private static void bladeTarget(){
        var blade=GearServer.swordTransform(player);Vector3f center=blade.transformPosition(new Vector3f(0,0,.4f));
        zombie=zombie(new Vec3(center.x,center.y-.8,center.z));
    }
    private static void sword(){
        if(t==1){clear();equip(GearKind.SWORD);}
        if(t==20){check("sword","slash_activate",activate(new Vec3(.5,-59,5)),true);bladeTarget();}
        if(t==21){check("sword","slash_damage",Math.abs(zombie.getHealth()-18)<.001,zombie.getHealth());zombie.discard();}
        if(t==22){check("sword","lunge_activate",activate(new Vec3(.5,-59,5)),true);bladeTarget();}
        if(t==23){check("sword","lunge_damage",Math.abs(zombie.getHealth()-14)<.001,zombie.getHealth());zombie.discard();}
        if(t==24)check("sword","lunge_locked",!activate(new Vec3(.5,-59,5)),GearServer.toolState(player,player.getMainHandItem()).ready-level.getGameTime());
        if(t==30)screenshot="sword";
        if(t==41)check("sword","lock_19_ticks",!activate(new Vec3(.5,-59,5)),GearServer.toolState(player,player.getMainHandItem()).ready-level.getGameTime());
        if(t==42)check("sword","lock_releases_20_ticks",activate(new Vec3(.5,-59,5)),GearServer.toolState(player,player.getMainHandItem()).swordDamage);
        if(t==50){check("sword","damage_remains_10",GearServer.toolState(player,player.getMainHandItem()).swordDamage==10,GearServer.toolState(player,player.getMainHandItem()).swordDamage);lunger=fake("lunger",new Vec3(8,-60,.5),GameType.SURVIVAL);com.roblocraft.RobloxServer.setMode(lunger,false);equip(lunger,GearKind.SWORD);activate(lunger,new Vec3(8,-59,8));lunger.setDeltaMovement(1,0,1);}
        if(t==52){activate(lunger,new Vec3(8,-59,8));}
        if(t==59)check("sword","vanilla_lunge_sustained_velocity",Math.abs(lunger.getDeltaMovement().y-.18)<.001&&lunger.getDeltaMovement().horizontalDistance()<.02,lunger.getDeltaMovement());
        if(t==60)lunger.setDeltaMovement(0,.123,0);
        if(t==61){check("sword","vanilla_lunge_before_boundary",Math.abs(lunger.getDeltaMovement().y-.18)<.001,lunger.getDeltaMovement());lunger.setDeltaMovement(0,.123,0);}
        if(t==62)check("sword","vanilla_lunge_end_boundary",Math.abs(lunger.getDeltaMovement().y-.123)<.001,lunger.getDeltaMovement());
        if(t==63){lunger.hurt(GearServer.source(level,"reset",player),Float.MAX_VALUE);}
        if(t==65){check("sword","damage_resets_on_death",GearServer.toolState(lunger,lunger.getMainHandItem()).swordDamage==5,GearServer.toolState(lunger,lunger.getMainHandItem()).swordDamage);lunger.discard();}
        if(t==69){player.getInventory().setItem(0,ItemStack.EMPTY);sweeper=fake("reach",new Vec3(8,-60,.5),GameType.SURVIVAL);sweeper.setYRot(0);sweeper.yBodyRot=0;equip(sweeper,GearKind.SWORD);zombie=zombie(new Vec3(8,-60,3));}
        if(t==70)activate(sweeper,new Vec3(8,-59,5));
        if(t==77){check("sword","slash_hits_2_5_without_body_contact",zombie.getHealth()<20&&!zombie.getBoundingBox().intersects(sweeper.getBoundingBox()),zombie.getHealth()+" attacker="+sweeper.position()+" yaw="+sweeper.yBodyRot);zombie.discard();zombie=zombie(new Vec3(8,-60,5));}
        if(t==79)activate(sweeper,new Vec3(8,-59,5));
        if(t==86){check("sword","slash_misses_4_5",zombie.getHealth()==20,zombie.getHealth());zombie.discard();sweeper.discard();equip(GearKind.SWORD);}
        if(t==87)activate(new Vec3(.5,-59,5));
        if(t==89){check("sword","crossing_lunge_activate",activate(new Vec3(.5,-59,5)),true);zombie=zombie(new Vec3(-2,-60,2));}
        if(t>=94&&t<=101){zombie.setPos(-.4+(t-94)*.13,-60,2);zombie.invulnerableTime=0;}
        if(t==102)zombie.setPos(4,-60,2);
        if(t==104){check("sword","crossing_lunge_hits_once",Math.abs(zombie.getHealth()-14)<.001,zombie.getHealth());zombie.discard();}
        if(t==106){sweeper=fake("sweeper",new Vec3(16.5,-60,.5),GameType.SURVIVAL);sweeper.yBodyRot=0;equip(sweeper,GearKind.SWORD);zombie=zombie(new Vec3(20,-60,1));zombie.setNoGravity(true);}
        if(t==107)sweeper.setPos(23.5,-60,.5);
        if(t==109){check("sword","swept_between_tick_poses",Math.abs(zombie.getHealth()-19)<.001,zombie.getHealth());zombie.discard();sweeper.discard();}
        if(t==110){screenshot="sword-expanded";next();}
    }
    private static void rocket(){
        if(t==1){clear();equip(GearKind.ROCKET_LAUNCHER);zombie=zombie(new Vec3(.5,-60,8.8));cow=cow(new Vec3(4,-60,12));
            for(int x=-1;x<=1;x++)for(int y=-60;y<=-59;y++)level.setBlockAndUpdate(new BlockPos(x,y,8),Blocks.DIRT.defaultBlockState());}
        if(t==20){check("rocket_launcher","activate",activate(new Vec3(.5,-59,9)),true);projectile=projectile();initial=projectile==null?Vec3.ZERO:projectile.position();check("rocket_launcher","spawn",projectile!=null,initial);}
        if(t==22){check("rocket_launcher","travel",projectile!=null&&projectile.position().distanceTo(initial)>.4,projectile==null?0:projectile.position().distanceTo(initial));check("rocket_launcher","cooldown_7s",!activate(new Vec3(.5,-59,9)),GearServer.toolState(player,player.getMainHandItem()).ready-level.getGameTime());screenshot="rocket-flight";}
        if(t==36)screenshot="rocket_launcher";
        if(t==50){check("rocket_launcher","contact_explosion",projectile!=null&&projectile.isRemoved(),projectile==null?false:projectile.isRemoved());check("rocket_launcher","zombie_killed",!zombie.isAlive(),zombie.getHealth());check("rocket_launcher","cow_outside_cube",cow.isAlive(),cow.getHealth());}
        if(t==159)check("rocket_launcher","cooldown_139_ticks",!activate(new Vec3(.5,-59,9)),GearServer.toolState(player,player.getMainHandItem()).ready-level.getGameTime());
        if(t==160){clear();equip(GearKind.ROCKET_LAUNCHER);check("rocket_launcher","cooldown_releases",activate(new Vec3(.5,-59,9)),true);}
        if(t==161)next();
    }
    private static void slingshot(){
        if(t==1){clear();equip(GearKind.SLINGSHOT);zombie=zombie(new Vec3(.5,-60,8));}
        if(t==20){check("slingshot","activate",activate(new Vec3(.5,-59,8)),true);projectile=projectile();check("slingshot","spawn",projectile!=null,projectile==null?0:projectile.velocity.length());}
        if(t==22)screenshot="slingshot";
        if(t==28){check("slingshot","damage_8",Math.abs(zombie.getHealth()-18.4f)<.001,zombie.getHealth());}
        if(t==50){clear();equip(GearKind.SLINGSHOT);player.teleportTo(.5,-20,.5);activate(new Vec3(.5,-19,30));projectile=projectile();}
        if(t==89)check("slingshot","alive_before_2s",projectile!=null&&!projectile.isRemoved(),projectile==null?-1:projectile.age);
        if(t==90){check("slingshot","lifetime_2s",projectile!=null&&projectile.isRemoved(),projectile==null?-1:projectile.age);next();}
    }
    private static void superball(){
        if(t==1){clear();equip(GearKind.SUPERBALL);}
        if(t==20){activate(new Vec3(.5,-65,15));projectile=projectile();check("superball","spawn_200_studs",projectile!=null&&Math.abs(projectile.velocity.length()-72)<.01,projectile==null?0:projectile.velocity.length());}
        if(projectile!=null&&!projectile.isRemoved()&&projectile.bounces>=2&&!bounced){
            bounced=true;check("superball","two_ground_bounces",true,projectile.bounces);
            Vec3 pos=projectile.position(),velocity=projectile.velocity;
            for(int i=0;i<16;i++){pos=pos.add(velocity.scale(.0125)).add(0,-.5*GearMath.GRAVITY*GearMath.STUD*.0125*.0125,0);velocity=velocity.add(0,-GearMath.GRAVITY*GearMath.STUD*.0125,0);if(pos.y<-60+projectile.radius()){pos=new Vec3(pos.x,-60+projectile.radius()+.002,pos.z);velocity=new Vec3(velocity.x,Math.abs(velocity.y)*GearRules.elasticity(PhysicsParts.material(Blocks.STONE.defaultBlockState())),velocity.z);}}
            zombie=zombie(pos.add(0,-.8,0));zombie.setNoGravity(true);
        }
        if(zombie!=null&&!hit&&zombie.getHealth()<20){hit=true;check("superball","damage_after_bounces",Math.abs(zombie.getHealth()-(20-projectile.damage*.2))<.01,zombie.getHealth());}
        if(t==21)screenshot="superball";
        if(t==120){check("superball","bounces_and_damages",bounced&&hit,"bounced="+bounced+" hit="+hit);check("superball","lifetime_5s",projectile!=null&&projectile.isRemoved(),projectile==null?-1:projectile.age);next();}
    }
    private static void paintball(){
        if(t==1){clear();equip(GearKind.PAINTBALL_GUN);zombie=zombie(new Vec3(.5,-60,8));}
        if(t==20){activate(new Vec3(.5,-59,8));projectile=projectile();firstPaint=projectile;}
        if(t==22)screenshot="paintball-flight";
        if(t==28){check("paintball_gun","damage_2",Math.abs(zombie.getHealth()-19.6f)<.001,zombie.getHealth());zombie.discard();level.setBlockAndUpdate(new BlockPos(3,-59,8),Blocks.STONE.defaultBlockState());}
        if(t==32){activate(new Vec3(3.5,-58.5,8.5));projectile=projectile();}
        if(t==33){check("paintball_gun","cooldown_half_second",!activate(new Vec3(3.5,-58.5,8.5)),GearServer.toolState(player,player.getMainHandItem()).ready-level.getGameTime());}
        if(t==45){
            var block=level.getBlockState(new BlockPos(3,-59,8));check("paintball_gun","block_painted",BuiltInRegistries.BLOCK.getKey(block.getBlock()).getPath().endsWith("_concrete"),block);
            var splats=PhysicsParts.manager(level).parts().stream().filter(p->p.getTags().contains("roblocraft_splat")).toList();
            check("paintball_gun","three_splats_per_hit",firstPaint.paintTouches>0&&projectile.paintTouches>0&&splats.size()==3*(firstPaint.paintTouches+projectile.paintTouches),splats.size());
            check("paintball_gun","splats_120s_dynamic",splats.stream().allMatch(p->!p.anchored&&p.lifetime>=2370&&p.lifetime<=2400),splats.stream().map(p->p.lifetime).toList());
            for(var p:splats)p.lifetime=2;screenshot="paintball_gun";
        }
        if(t==49){check("paintball_gun","splats_expire",PhysicsParts.manager(level).parts().stream().noneMatch(p->p.getTags().contains("roblocraft_splat")),PhysicsParts.manager(level).parts().size());next();}
    }
    private static void trowel(){
        if(t==1){clear();equip(GearKind.TROWEL);}
        if(t==20)check("trowel","activate",activate(new Vec3(.5,-60,7.5)),true);
        if(t==33){wall=PhysicsParts.manager(level).parts().stream().filter(p->p.getTags().contains("roblocraft_wall")).toList();wallInitial=wall.stream().map(Entity::position).toList();check("trowel","twelve_bricks",wall.size()==12,wall.size());check("trowel","one_color",wall.stream().map(PhysicsPartEntity::color).distinct().count()==1,wall.stream().map(PhysicsPartEntity::color).distinct().toList());screenshot="trowel";}
        if(t==131)screenshot="trowel-5s";
        if(t==133){double drift=0;for(int i=0;i<wall.size();i++)drift=Math.max(drift,wall.get(i).position().distanceTo(wallInitial.get(i)));check("trowel","stands_5s",drift<.05,drift);equip(GearKind.ROCKET_LAUNCHER);activate(new Vec3(.5,-59,7));}
        if(t==180){double drift=0;for(int i=0;i<wall.size();i++)drift=Math.max(drift,wall.get(i).position().distanceTo(wallInitial.get(i)));check("trowel","rocket_knocks_over",drift>.2,drift);screenshot="trowel-exploded";}
        if(t==520){check("trowel","removed_24s",wall.stream().allMatch(Entity::isRemoved),wall.stream().filter(p->!p.isRemoved()).count());next();}
    }
    private static void bomb(){
        if(t==1){clear();equip(GearKind.TIMEBOMB);zombie=zombie(new Vec3(.5,-60,2.5));}
        if(t==20){check("timebomb","activate",activate(new Vec3(.5,-60,4)),true);projectile=projectile();initial=projectile==null?Vec3.ZERO:projectile.position();check("timebomb","spawn",projectile!=null,initial);}
        if(t==22)player.teleportTo(-2,-60,.5);
        if(t==40){check("timebomb","falls",projectile!=null&&projectile.getY()<initial.y,projectile==null?0:projectile.getY());screenshot="timebomb";}
        if(t==80)check("timebomb","alive_before_fuse",projectile!=null&&!projectile.isRemoved()&&zombie.isAlive(),projectile==null?-1:projectile.age);
        if(t==84){check("timebomb","fuse_62_ticks",projectile!=null&&projectile.isRemoved()&&projectile.age==62,projectile==null?-1:projectile.age);check("timebomb","radius_12_kills",!zombie.isAlive(),zombie.getHealth());screenshot="timebomb-explosion";}
        if(t==100){check("timebomb","cooldown_6s",!activate(new Vec3(.5,-60,4)),GearServer.toolState(player,player.getMainHandItem()).ready-level.getGameTime());bombInteractions();projectile=GearServer.spawn(player,GearKind.TIMEBOMB,new Vec3(.5,-59.5,5),new Vec3(6,0,0),0xc4281c);rollStart=projectile.position();}
        if(t==110){check("timebomb","rolls_and_translates",projectile.position().distanceTo(rollStart)>1&&Math.abs(projectile.roll().w)<.999,projectile.position());next();}
    }
    private static void grab(){
        if(t==1){clear();equip(GearKind.GRAB);level.setBlockAndUpdate(new BlockPos(0,-59,5),Blocks.STONE.defaultBlockState());}
        if(t==20){check("grab","activate",activate(new Vec3(.5,-58.5,5.5)),true);dragged=GearServer.state(player).drag;initial=dragged==null?Vec3.ZERO:dragged.position();check("grab","block_to_part",dragged!=null&&dragged.lifetime==-1&&level.getBlockState(new BlockPos(0,-59,5)).isAir(),initial);}
        if(t==23){GearServer.drag(player,new GearDragPayload(false,new Vec3(3.3,-60,7.3).subtract(player.getEyePosition()).normalize()));}
        if(t==25)screenshot="grab";
        if(t==25){check("grab","cursor_moves_part",dragged!=null&&dragged.position().distanceTo(initial)>1,dragged==null?0:dragged.position());initial=dragged==null?Vec3.ZERO:dragged.position();GearServer.drag(player,new GearDragPayload(true,Vec3.ZERO));}
        if(t==35){check("grab","release_places_block",dragged!=null&&dragged.isRemoved()&&level.getBlockState(BlockPos.containing(initial)).is(Blocks.STONE),dragged==null?0:level.getBlockState(BlockPos.containing(initial)));next();}
    }
    private static void cloneGear(){
        if(t==1){clear();equip(GearKind.CLONE);level.setBlockAndUpdate(new BlockPos(0,-59,5),Blocks.DIRT.defaultBlockState());}
        if(t==20){check("clone","activate",activate(new Vec3(.5,-58.5,5.5)),true);dragged=GearServer.state(player).drag;check("clone","immediate_drag",dragged!=null&&dragged.anchored,dragged!=null);}
        if(t==25){GearServer.drag(player,new GearDragPayload(false,new Vec3(-2.6,-60,7.3).subtract(player.getEyePosition()).normalize()));}
        if(t==27)screenshot="clone";
        if(t==30){initial=dragged==null?Vec3.ZERO:dragged.position();GearServer.drag(player,new GearDragPayload(true,Vec3.ZERO));check("clone","release_copy_places_block",dragged!=null&&dragged.isRemoved()&&level.getBlockState(BlockPos.containing(initial)).is(Blocks.DIRT),dragged!=null);next();}
    }
    private static void hammer(){
        if(t==1){clear();equip(GearKind.HAMMER);level.setBlockAndUpdate(new BlockPos(0,-59,5),Blocks.STONE.defaultBlockState());cow=cow(new Vec3(1.5,-60,5));}
        if(t==20){check("hammer","activate",activate(new Vec3(.5,-58.5,5.5)),true);check("hammer","deletes_block",level.getBlockState(new BlockPos(0,-59,5)).isAir(),level.getBlockState(new BlockPos(0,-59,5)));}
        if(t==22)screenshot="hammer";
        if(t==25){check("hammer","visual_only_no_damage",cow.getHealth()==cow.getMaxHealth(),cow.getHealth());next();}
    }
    private static void performance(){
        if(t==1){clear();level.setBlockAndUpdate(new BlockPos(0,-59,5),Blocks.AIR.defaultBlockState());
            for(int i=0;i<64;i++)PhysicsParts.spawnBox(level,new Vec3((i%4-1.5)*.5+.5,-59.8+(i/16)*.4,7+(i/4%4-1.5)*.5),new Vector3f(.3f),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.Plastic,GearServer.PAINT_COLORS[i%7],300,true);
            peak=0;total=0;samples=0;serverPeak=0;serverSteady=0;}
        if(t==30)RobloxExplosion.explode(level,new Vec3(.5,-59.5,7),4,500000,player,false);
        if(t>30&&t<=150){double ms=PhysicsParts.manager(level).milliseconds();peak=Math.max(peak,ms);total+=ms;samples++;
            long[] times=player.server.getTickTimesNanos();double whole=times[Math.floorMod(player.server.getTickCount()-1,times.length)]/1e6;
            serverPeak=Math.max(serverPeak,whole);if(t>130)serverSteady+=whole/20;}
        if(t==40)screenshot="explosion-performance";
        if(t==150){steady=PhysicsParts.manager(level).milliseconds();            Roblocraft.LOGGER.info("[RoblocraftTest] gear=explosion BENCHMARK parts={} peakMs={} meanMs={} steadyMs={} wholeTickPeakMs={} wholeTickSteadyMs={}",PhysicsParts.manager(level).parts().size(),peak,total/samples,steady,serverPeak,serverSteady);next();}
    }
    private static void finish(){
        AutotestResults.finish("gears");
        PhysicsParts.manager(level).clear();player.server.setDifficulty(Difficulty.PEACEFUL,true);level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true,player.server);level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(true,player.server);level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(true,player.server);
        finished=true;
    }
    private static java.util.List<net.minecraft.world.entity.Entity> snapshot(net.minecraft.server.level.ServerLevel level){var result=new java.util.ArrayList<net.minecraft.world.entity.Entity>();for(var entity:level.getAllEntities())if(entity!=null)result.add(entity);return result;}
}
