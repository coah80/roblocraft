package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.fx.*;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.fire.*;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.*;
import java.util.*;

final class FirecraftAutotest {
    private static final BlockPos CAMP=new BlockPos(-2,-60,2),SIGNAL=new BlockPos(2,-59,2),UNLIT=new BlockPos(4,-60,2);
    private static volatile boolean ready;
    private static volatile UUID zombieId;
    private static int stage=-1,ticks,shaderAt;
    private static String savedPack;
    private static boolean savedShaders,shadersStarted;
    private static String pending;
    private static boolean done;
    private static final List<Double> COSTS=new ArrayList<>(),GPU_COSTS=new ArrayList<>();
    private static void check(String name,boolean ok,Object value){AutotestResults.check("fx","firecraft_"+name,ok,value);}
    private static UseOnContext use(ServerPlayer p,ItemStack item,BlockPos pos) {
        p.setItemInHand(InteractionHand.MAIN_HAND,item);
        return new UseOnContext(p,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false));
    }
    private static ItemStack craft(ServerLevel l,int width,int height,List<ItemStack> items) {
        var input=CraftingInput.of(width,height,items);
        return l.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,input,l).map(r->r.value().assemble(input,l.registryAccess())).orElse(ItemStack.EMPTY);
    }
    private static void prepare(ServerPlayer p) {
        var l=p.serverLevel();l.setDayTime(6000);l.setWeatherParameters(6000,0,false,false);l.setRainLevel(0);
        l.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(true,p.server);
        var pos=new BlockPos(10,-60,0);var wood=pos.east();var random=RandomSource.create(13013);
        boolean spread=false;
        for(int i=0;i<500&&!spread;i++) {
            l.setBlockAndUpdate(pos.below(),Blocks.NETHERRACK.defaultBlockState());
            l.setBlockAndUpdate(wood.below(),Blocks.NETHERRACK.defaultBlockState());
            l.setBlockAndUpdate(wood,Blocks.OAK_PLANKS.defaultBlockState());
            l.setBlockAndUpdate(pos,Firecraft.FIRE.defaultBlockState());
            l.getBlockState(pos).tick(l,pos,random);
            spread=l.getBlockState(wood).is(Firecraft.FIRE);
        }
        check("spread_identity",spread,l.getBlockState(wood));
        var registry=net.fabricmc.fabric.api.registry.FlammableBlockRegistry.getDefaultInstance();
        registry.add(Blocks.COPPER_BLOCK,300,300);
        boolean registeredSpread=false;
        try {
            for(int i=0;i<50&&!registeredSpread;i++) {
                l.setBlockAndUpdate(wood,Blocks.COPPER_BLOCK.defaultBlockState());
                l.setBlockAndUpdate(pos,Firecraft.FIRE.defaultBlockState());
                l.getBlockState(pos).tick(l,pos,random);
                registeredSpread=l.getBlockState(wood).is(Firecraft.FIRE);
            }
        } finally {registry.clear(Blocks.COPPER_BLOCK);}
        check("registered_flammable_spread",registeredSpread,l.getBlockState(wood));
        l.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());l.setBlockAndUpdate(wood,Blocks.AIR.defaultBlockState());
        l.setBlockAndUpdate(pos.below(),Blocks.STONE.defaultBlockState());
        l.setBlockAndUpdate(pos,Firecraft.FIRE.defaultBlockState().setValue(FireBlock.AGE,15));
        l.getBlockState(pos).tick(l,pos,RandomSource.create(1));
        check("burnout",l.getBlockState(pos).isAir(),l.getBlockState(pos));
        l.setBlockAndUpdate(pos,Firecraft.FIRE.defaultBlockState());
        l.getBlockState(pos).tick(l,pos,RandomSource.create(4096));
        boolean drySurvives=l.getBlockState(pos).is(Firecraft.FIRE);
        l.setWeatherParameters(0,6000,true,false);l.setRainLevel(1);
        l.setBlockAndUpdate(pos,Firecraft.FIRE.defaultBlockState());
        l.getBlockState(pos).tick(l,pos,RandomSource.create(4096));
        check("rain",drySurvives&&l.isRainingAt(pos)&&l.getBlockState(pos).isAir(),l.getBlockState(pos));
        l.setWeatherParameters(6000,0,false,false);l.setRainLevel(0);
        p.setGameMode(GameType.SURVIVAL);
        var flint=new ItemStack(Firecraft.FLINT);
        var result=Firecraft.FLINT.useOn(use(p,flint,pos.below()));
        check("flint_places_and_wears",result.consumesAction()&&l.getBlockState(pos).is(Firecraft.FIRE)&&flint.getDamageValue()==1,flint.getDamageValue());
        p.gameMode.destroyBlock(pos);
        check("punch_extinguishes",l.getBlockState(pos).isAir(),l.getBlockState(pos));
        l.setBlockAndUpdate(pos,Blocks.TNT.defaultBlockState());
        var igniter=new ItemStack(Firecraft.FLINT);var context=use(p,igniter,pos);
        var ignition=p.gameMode.useItemOn(p,l,igniter,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false));
        var primed=l.getEntitiesOfClass(net.minecraft.world.entity.item.PrimedTnt.class,new AABB(pos).inflate(1));
        check("flint_tnt",ignition.consumesAction()&&l.getBlockState(pos).isAir()&&primed.size()==1&&primed.getFirst().getOwner()==p&&igniter.getDamageValue()==1&&igniter.getCount()==1,primed.size());
        for(var t:primed)t.discard();
        boolean candles=true;p.getFoodData().setFoodLevel(10);
        for(var block:List.of(Blocks.CANDLE,Blocks.CANDLE_CAKE)) {
            l.setBlockAndUpdate(pos,block.defaultBlockState());
            var tool=new ItemStack(Firecraft.FLINT);var ctx=use(p,tool,pos);
            p.gameMode.useItemOn(p,l,tool,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false));
            candles &= l.getBlockState(pos).is(block)&&l.getBlockState(pos).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)&&tool.getDamageValue()==1;
        }
        p.getFoodData().setFoodLevel(20);check("candle_interactions",candles,l.getBlockState(pos));l.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
        var creeper=new net.minecraft.world.entity.monster.Creeper(EntityType.CREEPER,l);
        var creeperTool=new ItemStack(Firecraft.FLINT);p.setItemInHand(InteractionHand.MAIN_HAND,creeperTool);
        var creeperUse=creeper.interact(p,InteractionHand.MAIN_HAND);
        check("creeper_igniter",creeperUse.consumesAction()&&creeper.isIgnited()&&creeperTool.getDamageValue()==1&&creeperTool.getCount()==1,creeper.isIgnited());
        var portal=new BlockPos(8,-60,-8);
        for(int x=0;x<4;x++)for(int y=0;y<5;y++)l.setBlockAndUpdate(portal.offset(x,y,0),x==0||x==3||y==0||y==4?Blocks.OBSIDIAN.defaultBlockState():Blocks.AIR.defaultBlockState());
        Firecraft.FLINT.useOn(use(p,new ItemStack(Firecraft.FLINT),portal.offset(1,0,0)));
        check("portal",l.getBlockState(portal.offset(1,1,0)).is(Blocks.NETHER_PORTAL),l.getBlockState(portal.offset(1,1,0)));
        for(int x=0;x<4;x++)for(int y=0;y<5;y++)l.setBlockAndUpdate(portal.offset(x,y,0),Blocks.AIR.defaultBlockState());
        var crafted=craft(l,2,1,List.of(new ItemStack(Items.FLINT_AND_STEEL),new ItemStack(Items.RED_DYE)));
        check("flint_recipe",crafted.is(Firecraft.FLINT),crafted);
        for(var fuel:List.of(Items.COAL,Items.CHARCOAL)) {
            var base=craft(l,3,3,List.of(ItemStack.EMPTY,new ItemStack(Items.STICK),ItemStack.EMPTY,new ItemStack(Items.STICK),new ItemStack(fuel),new ItemStack(Items.STICK),new ItemStack(Items.OAK_LOG),new ItemStack(Items.OAK_LOG),new ItemStack(Items.OAK_LOG)));
            var converted=craft(l,2,1,List.of(base,new ItemStack(Items.RED_DYE)));
            check("campfire_recipe_"+fuel.toString(),converted.is(Firecraft.CAMPFIRE_ITEM),converted);
        }
        l.setBlockAndUpdate(CAMP,Firecraft.CAMPFIRE.defaultBlockState());
        var be=(CampfireBlockEntity)l.getBlockEntity(CAMP);
        var beef=new ItemStack(Items.BEEF,5);var recipe=be.getCookableRecipe(beef).orElseThrow();
        boolean four=true;for(int i=0;i<4;i++)four &= be.placeFood(null,beef,recipe.value().getCookingTime());
        boolean full=!be.placeFood(null,beef,recipe.value().getCookingTime());
        for(int i=0;i<recipe.value().getCookingTime();i++)CampfireBlockEntity.cookTick(l,CAMP,l.getBlockState(CAMP),be);
        int steak=l.getEntitiesOfClass(ItemEntity.class,new AABB(CAMP).inflate(1)).stream().filter(e->e.getItem().is(Items.COOKED_BEEF)).mapToInt(e->e.getItem().getCount()).sum();
        check("four_slots_cook_beef",four&&full&&be.getItems().stream().allMatch(ItemStack::isEmpty)&&steak>=4,steak);
        for(var e:l.getEntitiesOfClass(ItemEntity.class,new AABB(CAMP).inflate(1)))e.discard();
        var zombie=new Zombie(EntityType.ZOMBIE,l);zombie.setNoAi(true);zombie.setPos(-4,-60,1);zombie.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.DIAMOND_HELMET));
        l.addFreshEntity(zombie);zombieId=zombie.getUUID();
        float health=zombie.getHealth();l.getBlockState(CAMP).entityInside(l,CAMP,zombie);
        check("campfire_damage",zombie.getHealth()<health,zombie.getHealth());
        zombie.setInvulnerable(true);zombie.setRemainingFireTicks(-1);Firecraft.FIRE.defaultBlockState().entityInside(l,pos,zombie);
        check("burn_source",zombie.isOnFire()&&((RobloxBurning)zombie).roblocraft$burning(),zombie.getRemainingFireTicks());
        var tag=new net.minecraft.nbt.CompoundTag();zombie.saveWithoutId(tag);var loaded=new Zombie(EntityType.ZOMBIE,l);loaded.load(tag);
        check("burn_source_saved",((RobloxBurning)loaded).roblocraft$burning(),tag.getBoolean("RoblocraftBurning"));
        Blocks.FIRE.defaultBlockState().entityInside(l,pos,zombie);
        check("vanilla_source_restored",zombie.isOnFire()&&!((RobloxBurning)zombie).roblocraft$burning(),zombie.getRemainingFireTicks());
        Firecraft.FIRE.defaultBlockState().entityInside(l,pos,zombie);
        var bolt=EntityType.LIGHTNING_BOLT.create(l);
        zombie.thunderHit(l,bolt);
        check("vanilla_after_roblox",zombie.isOnFire()&&!((RobloxBurning)zombie).roblocraft$burning(),zombie.getRemainingFireTicks());
        Firecraft.FIRE.defaultBlockState().entityInside(l,pos,zombie);
        var firePos=new BlockPos(12,-60,6);
        l.setBlockAndUpdate(firePos.below(),Blocks.NETHERRACK.defaultBlockState());
        l.setBlockAndUpdate(firePos,Firecraft.FIRE.defaultBlockState());
        var touch=new Zombie(EntityType.ZOMBIE,l);
        touch.setNoAi(true);touch.setNoGravity(true);touch.setInvulnerable(true);
        touch.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.DIAMOND_HELMET));
        l.addFreshEntity(touch);
        touch.setPos(firePos.getX()-0.2,firePos.getY(),firePos.getZ()+0.5);
        touch.setRemainingFireTicks(-1);((RobloxBurning)touch).roblocraft$burning(false);
        for(int i=0;i<8&&!((RobloxBurning)touch).roblocraft$burning();i++)touch.move(MoverType.SELF,Vec3.ZERO);
        boolean outside=touch.blockPosition().getX()!=firePos.getX();
        touch.igniteForSeconds(8);
        check("burn_touch",outside&&touch.isOnFire()&&((RobloxBurning)touch).roblocraft$burning(),touch.blockPosition());
        touch.discard();l.setBlockAndUpdate(firePos,Blocks.AIR.defaultBlockState());
        Items.IRON_SHOVEL.useOn(use(p,new ItemStack(Items.IRON_SHOVEL),CAMP));
        check("shovel_douses",!l.getBlockState(CAMP).getValue(CampfireBlock.LIT),l.getBlockState(CAMP));
        Firecraft.FLINT.useOn(use(p,new ItemStack(Firecraft.FLINT),CAMP));
        check("roblox_relights",l.getBlockState(CAMP).getValue(CampfireBlock.LIT),l.getBlockState(CAMP));
        ((CampfireBlock)Firecraft.CAMPFIRE).placeLiquid(l,CAMP,l.getBlockState(CAMP),Fluids.WATER.getSource(false));
        var wet=l.getBlockState(CAMP);check("water_douses",wet.getValue(CampfireBlock.WATERLOGGED)&&!wet.getValue(CampfireBlock.LIT)&&!CampfireBlock.canLight(wet),wet);
        l.setBlockAndUpdate(CAMP,Firecraft.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT,false));
        Items.FLINT_AND_STEEL.useOn(use(p,new ItemStack(Items.FLINT_AND_STEEL),CAMP));
        check("vanilla_flint_relights",l.getBlockState(CAMP).getValue(CampfireBlock.LIT),l.getBlockState(CAMP));
        Items.IRON_SHOVEL.useOn(use(p,new ItemStack(Items.IRON_SHOVEL),CAMP));
        Items.FIRE_CHARGE.useOn(use(p,new ItemStack(Items.FIRE_CHARGE),CAMP));
        check("fire_charge_relights",l.getBlockState(CAMP).getValue(CampfireBlock.LIT),l.getBlockState(CAMP));
        var water=new net.minecraft.world.entity.projectile.ThrownPotion(l,p) {
            void hit(BlockPos at) { super.onHitBlock(new BlockHitResult(Vec3.atCenterOf(at),Direction.UP,at,false)); }
        };
        var potion=new ItemStack(Items.SPLASH_POTION);
        potion.set(net.minecraft.core.component.DataComponents.POTION_CONTENTS,new net.minecraft.world.item.alchemy.PotionContents(net.minecraft.world.item.alchemy.Potions.WATER));
        water.setItem(potion);water.hit(CAMP);
        check("splash_douses_campfire",!l.getBlockState(CAMP).getValue(CampfireBlock.LIT),l.getBlockState(CAMP));
        l.setBlockAndUpdate(pos,Firecraft.FIRE.defaultBlockState());water.hit(pos);
        check("splash_douses_fire",l.getBlockState(pos).isAir(),l.getBlockState(pos));
        Firecraft.FLINT.useOn(use(p,new ItemStack(Firecraft.FLINT),CAMP));
        l.setBlockAndUpdate(SIGNAL.below(),Blocks.HAY_BLOCK.defaultBlockState());l.setBlockAndUpdate(SIGNAL,Firecraft.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.SIGNAL_FIRE,true));
        l.setBlockAndUpdate(UNLIT,Firecraft.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT,false));
        check("bee_smoke",CampfireBlock.isSmokeyPos(l,CAMP.above(3)),CampfireBlock.isSmokeyPos(l,CAMP.above(3)));
        for(int x=-3;x<=3;x++)for(int z=-3;z<=-1;z++) {
            var fire=new BlockPos(x,-60,z);l.setBlockAndUpdate(fire.below(),Blocks.NETHERRACK.defaultBlockState());l.setBlockAndUpdate(fire,Firecraft.FIRE.defaultBlockState().setValue(FireBlock.AGE,(x+3)*2));
        }
        l.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false,p.server);
        p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);p.setGameMode(GameType.SURVIVAL);p.setInvulnerable(true);p.teleportTo(.5,-60,.5);
        p.setRemainingFireTicks(-1);Firecraft.FIRE.defaultBlockState().entityInside(l,pos,p);
        be.placeFood(null,new ItemStack(Items.BEEF),600);be.placeFood(null,new ItemStack(Items.PORKCHOP),600);
        ready=true;
    }
    static boolean tick(Minecraft mc) {
        if(done)return true;
        if(stage==-1) {stage=0;ticks=0;ready=false;mc.getSingleplayerServer().execute(()->{try{var l=mc.getSingleplayerServer().overworld();mc.getSingleplayerServer().setDifficulty(Difficulty.NORMAL,true);prepare(mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID()));}catch(Exception e){AutotestResults.fail("fx","firecraft_prepare",e);ready=true;}});}
        if(!ready)return false;
        ticks++;
        if(stage==3&&ticks==8)check("burn_transfer",RobloxBurning.active(mc.player)&&!mc.player.displayFireAnimation()&&findZombie(mc)!=null&&RobloxBurning.active(findZombie(mc))&&!findZombie(mc).displayFireAnimation(),mc.player.getRemainingFireTicks());
        if(stage==3&&ticks==12){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);var l=p.serverLevel();var z=l.getEntity(zombieId);if(z!=null){z.setRemainingFireTicks(-1);Firecraft.FIRE.defaultBlockState().entityInside(l,CAMP,z);}p.setRemainingFireTicks(-1);Firecraft.FIRE.defaultBlockState().entityInside(l,CAMP,p);});}
        if(stage==3&&ticks==110){pending="fx-firecraft-burning-entities.png";}
        if(stage==3&&ticks==120)RobloxCamera.INSTANCE.setView(145,5,1.5);
        if(ticks==1){if(stage==0)FxSystem.clear();RobloxCamera.INSTANCE.setView(145,16,34);}
        if(stage==0&&ticks==60){check("client_source",findZombie(mc)!=null && RobloxBurning.active(findZombie(mc)),zombieId);pending="fx-firecraft-field-day.png";next(mc);}
        else if(stage==1&&ticks==60){pending="fx-firecraft-field-night.png";next(mc);}
        else if(stage==2&&ticks==100){pending="fx-firecraft-campfires.png";next(mc);}
        else if(stage==3&&ticks==130){check("burning_entity_emitters",FxSystem.counts().getOrDefault("fire.main",0)>0&&RobloxBurning.active(mc.player)&&RobloxBurning.active(findZombie(mc))&&!mc.player.displayFireAnimation()&&!findZombie(mc).displayFireAnimation(),FxSystem.counts());pending="fx-firecraft-burning-firstperson.png";next(mc);}
        else if(stage==4&&ticks==120){check("doused_emitters_expire",FxSystem.count()==0,FxSystem.counts());pending="fx-firecraft-unlit.png";next(mc);}
        else if(stage==5&&ticks==140){var camera=mc.gameRenderer.getMainCamera().getPosition().toVector3f();var flames=FirecraftFx.fireMainsWithin(camera,32);int expected=0;for(int x=-10;x<10;x++)for(int z=-10;z<10;z++)if(new BlockPos(x,-60,z).distToCenterSqr(camera.x,camera.y,camera.z)<=32*32)expected++;check("forest_flame_coverage",flames.size()==expected&&flames.stream().allMatch(e->e.particles.stream().anyMatch(p->p.life>0&&p.age()>=.15f&&p.age()<=.75f)),flames.size()+"/"+expected+" covered="+flames.stream().filter(e->e.particles.stream().anyMatch(p->p.life>0&&p.age()>=.15f&&p.age()<=.75f)).count()+" reservation removed; packet and dist checks do not see the forest");var sorted=new ArrayList<>(COSTS);Collections.sort(sorted);Roblocraft.LOGGER.info("[RoblocraftTest] firecraft forest benchmark blocks=400 samples={} meanMs={} p95Ms={} maxMs={} particles={}",sorted.size(),sorted.stream().mapToDouble(Double::doubleValue).average().orElse(0),sorted.get((int)(sorted.size()*.95)),sorted.getLast(),FxSystem.count());if(!GPU_COSTS.isEmpty()){var gpu=new ArrayList<>(GPU_COSTS);Collections.sort(gpu);Roblocraft.LOGGER.info("[RoblocraftTest] firecraft forest gpu samples={} meanMs={} p95Ms={} maxMs={}",gpu.size(),gpu.stream().mapToDouble(Double::doubleValue).average().orElse(0),gpu.get((int)(gpu.size()*.95)),gpu.getLast());}pending="fx-firecraft-forest.png";next(mc);}
        else if(stage==6&&ticks==120){var far=new BlockPos(80,-60,0);check("fire_beyond_64_blocks_emits",mc.level.getBlockState(far).is(Firecraft.FIRE)&&FxSystem.count()>0,FxSystem.counts()+" 80 blocks is inside the 1000-stud falloff; the old 64-block spawn skip emitted 0");next(mc);}
        else if(stage==7&&ticks==20){RobloxCamera.INSTANCE.setView(90,12,8);pending="fx-burn-zombie-third.png";}
        else if(stage==7&&ticks==40){RobloxCamera.INSTANCE.setView(90,8,5);pending="fx-burn-player-third.png";}
        else if(stage==7&&ticks==60){RobloxCamera.INSTANCE.setView(90,8,0.5);pending="fx-burn-player-first.png";}
        else if(stage==7&&ticks==80)next(mc);
        else if(stage==8&&ticks==1)shaders(true);
        else if(stage==8){
            if(!shadersOn()){if(ticks>400){check("burn_shaders",false,"timeout");shaders(false);next(mc);}return false;}
            if(shaderAt==0){shaderAt=ticks;check("burn_shaders",true,true);var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);var l=p.serverLevel();var z=l.getEntity(zombieId);if(z!=null){z.setRemainingFireTicks(-1);Firecraft.FIRE.defaultBlockState().entityInside(l,z.blockPosition(),z);}p.setRemainingFireTicks(-1);Firecraft.FIRE.defaultBlockState().entityInside(l,p.blockPosition(),p);});}
            int age=ticks-shaderAt;
            if(age==15){RobloxCamera.INSTANCE.setView(90,12,8);pending="fx-burn-zombie-third-complementary.png";}
            else if(age==35){RobloxCamera.INSTANCE.setView(90,8,5);pending="fx-burn-player-third-complementary.png";}
            else if(age==55){RobloxCamera.INSTANCE.setView(90,8,0.5);pending="fx-burn-player-first-complementary.png";}
            else if(age==75){shaders(false);next(mc);}
        }
        return false;
    }
    private static Entity findZombie(Minecraft mc){for(var e:mc.level.entitiesForRendering())if(e.getUUID().equals(zombieId))return e;return null;}
    private static void next(Minecraft mc) {
        stage++;ticks=0;ready=false;var id=mc.player.getUUID();
        mc.getSingleplayerServer().execute(()->{
            var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);var l=p.serverLevel();
            if(stage==1)l.setDayTime(18000);
            if(stage==2){l.setDayTime(6000);clearField(l);p.clearFire();var z=l.getEntity(zombieId);if(z!=null)z.clearFire();}
            if(stage==3){p.teleportTo(4.5,-60,-2.5);for(var pos:List.of(CAMP,SIGNAL,UNLIT))l.setBlockAndUpdate(pos,l.getBlockState(pos).setValue(CampfireBlock.LIT,false));var z=l.getEntity(zombieId);if(z instanceof Zombie zombie){zombie.setRemainingFireTicks(-1);Firecraft.FIRE.defaultBlockState().entityInside(l,CAMP,zombie);p.clearFire();p.setInvulnerable(false);for(int i=0;i<40&&!(((RobloxBurning)p).roblocraft$burning()&&p.isOnFire());i++){p.invulnerableTime=0;p.setHealth(p.getMaxHealth());zombie.doHurtTarget(p);}p.setInvulnerable(true);}}
            if(stage==4){p.clearFire();var z=l.getEntity(zombieId);if(z!=null)z.clearFire();}
            if(stage==5){for(int x=-10;x<10;x++)for(int z=-10;z<10;z++){var pos=new BlockPos(x,-60,z);l.setBlockAndUpdate(pos.below(),Blocks.NETHERRACK.defaultBlockState());l.setBlockAndUpdate(pos,Firecraft.FIRE.defaultBlockState());}p.teleportTo(.5,-60,14);}
            if(stage==6){for(int x=-10;x<10;x++)for(int z=-10;z<10;z++)l.setBlockAndUpdate(new BlockPos(x,-60,z),Blocks.AIR.defaultBlockState());var far=new BlockPos(80,-60,0);l.setBlockAndUpdate(far.below(),Blocks.NETHERRACK.defaultBlockState());l.setBlockAndUpdate(far,Firecraft.FIRE.defaultBlockState());}
            if(stage==7){l.setDayTime(6000);var z=l.getEntity(zombieId);if(z instanceof Mob mob){mob.setNoAi(true);mob.setDeltaMovement(Vec3.ZERO);mob.setPos(0,-60,10);mob.setRemainingFireTicks(-1);Firecraft.FIRE.defaultBlockState().entityInside(l,mob.blockPosition(),mob);p.teleportTo(2,-60,10);p.setYRot(90);p.setXRot(8);p.setRemainingFireTicks(-1);Firecraft.FIRE.defaultBlockState().entityInside(l,p.blockPosition(),p);}}
            if(stage==9){l.setBlockAndUpdate(new BlockPos(80,-60,0),Blocks.AIR.defaultBlockState());l.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(true,p.server);if(l.getEntity(zombieId)!=null)l.getEntity(zombieId).discard();p.setInvulnerable(false);p.setGameMode(GameType.CREATIVE);done=true;}
            ready=true;
        });
    }
    private static void clearField(ServerLevel l){for(int x=-3;x<=3;x++)for(int z=-3;z<=-1;z++)l.setBlockAndUpdate(new BlockPos(x,-60,z),Blocks.AIR.defaultBlockState());}
    static void afterFrame(){if(stage==5&&ticks>60){COSTS.add(FxSystem.frameMillis);if(Double.isFinite(FxSystem.gpuMillis))GPU_COSTS.add(FxSystem.gpuMillis);}}
    static void capture(){if(pending==null)return;var mc=Minecraft.getInstance();var name=pending;pending=null;Screenshot.grab(mc.gameDirectory,name,mc.getMainRenderTarget(),m->Roblocraft.LOGGER.info("[RoblocraftTest] fx screenshot={}",m.getString()));}
    private static void shaders(boolean enabled) {
        try {
            var iris=Class.forName("net.irisshaders.iris.Iris");
            var config=iris.getMethod("getIrisConfig").invoke(null);
            if(!shadersStarted){
                var current=config.getClass().getMethod("getShaderPackName").invoke(config);
                savedPack=current instanceof java.util.Optional<?> optional&&optional.isPresent()?optional.get().toString():"";
                savedShaders=(boolean)config.getClass().getMethod("areShadersEnabled").invoke(config);
                shadersStarted=true;
            }
            config.getClass().getMethod("setShaderPackName",String.class).invoke(config,enabled?"ComplementaryReimagined_r5.9.3.zip":savedPack);
            config.getClass().getMethod("setShadersEnabled",boolean.class).invoke(config,enabled||savedShaders);
            config.getClass().getMethod("save").invoke(config);
            iris.getMethod("reload").invoke(null);
        } catch(ReflectiveOperationException e) {AutotestResults.fail("fx","firecraft_burn_shaders",e);}
    }
    private static boolean shadersOn() {
        try {
            var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            return (boolean)api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null));
        } catch(ReflectiveOperationException e) {return false;}
    }
}
