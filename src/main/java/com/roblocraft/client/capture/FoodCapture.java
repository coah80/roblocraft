package com.roblocraft.client.capture;

import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.gear.GearActivatePayload;
import com.roblocraft.gear.GearItem;
import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.GearServer;
import com.roblocraft.gear.impl.FoodState;
import com.roblocraft.stud.Studcraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class FoodCapture extends GearCapture {
    private static final int FLOOR=100;
    private static final GearKind[] KINDS={
        GearKind.TURKEY_LEG,GearKind.TACO,GearKind.CAKE,GearKind.CHEEZBURGER,GearKind.CHOCOLATE_MILK,
        GearKind.HOT_CHOCOLATE,GearKind.ICE_CREAM
    };
    private int phase,phaseTicks,gear,recipe;
    private boolean countQueued;
    private volatile boolean counted;
    private volatile BlockPos orePos;
    @Override protected String prefix(){return "consumables-";}
    private void advance(int next){phase=next;phaseTicks=0;}
    private static void view(float yaw,float pitch,double distance){RobloxCamera.INSTANCE.setView(yaw,pitch,distance);}
    private static void face(ServerPlayer p,float yaw,float pitch){
        p.setYRot(yaw);p.setXRot(pitch);p.setYHeadRot(yaw);
    }
    private static void faceClient(Minecraft mc,float yaw,float pitch){
        if(mc.player==null)return;
        mc.player.setYRot(yaw);mc.player.setXRot(pitch);mc.player.yBodyRot=yaw;mc.player.yHeadRot=yaw;
    }
    private static void home(ServerPlayer p){
        p.teleportTo(.5,FLOOR+1,.5);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance=0;
        p.setYRot(20);p.setXRot(0);
    }
    private static void select(ServerPlayer p,GearKind kind){
        var inv=p.getInventory();
        for(int i=0;i<inv.getContainerSize();i++){
            var stack=inv.getItem(i);
            if(stack.getItem() instanceof GearItem gear&&gear.kind==kind){
                if(i!=0){var hot=inv.getItem(0);inv.setItem(0,stack);inv.setItem(i,hot);}
                break;
            }
        }
        inv.selected=0;
        sync(p);
    }
    private static void sync(ServerPlayer p){
        p.inventoryMenu.sendAllDataToRemote();
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(p.getInventory().selected));
    }
    private static boolean activate(ServerPlayer p){
        Vec3 target=p.getEyePosition().add(p.getLookAngle().scale(8));
        return GearServer.activate(p,new GearActivatePayload(0,target,target.subtract(p.getEyePosition()).normalize()));
    }
    private static boolean healGear(GearKind kind){
        return switch(kind){
            case TURKEY_LEG,TACO,CAKE,CHEEZBURGER,CHOCOLATE_MILK->true;
            default->false;
        };
    }
    private static int linger(GearKind kind){
        return switch(kind){
            case HOT_CHOCOLATE->45;
            default->28;
        };
    }
    private static int near(ItemStack stack){return stack.is(Studcraft.STUD)?stack.getCount():0;}
    private static int drops(ServerPlayer p,BlockPos pos){
        int studs=0;
        for(Entity e:p.serverLevel().getEntitiesOfClass(Entity.class,new AABB(pos).inflate(4))){
            if(e instanceof ItemEntity item)studs+=near(item.getItem());
        }
        return studs;
    }
    private void countOres(ServerPlayer p){
        var level=p.serverLevel();
        int chunks=0,stud=0,deep=0,gold=0,iron=0,lapis=0,yMin=999,yMax=-999;
        BlockPos found=null,beside=null;
        for(int cx=6;cx<=13;cx++)for(int cz=6;cz<=13;cz++){
            var chunk=level.getChunk(cx,cz);
            chunks++;
            int x0=chunk.getPos().getMinBlockX(),z0=chunk.getPos().getMinBlockZ();
            for(int x=x0;x<x0+16;x++)for(int z=z0;z<z0+16;z++)for(int y=level.getMinBuildHeight();y<level.getMaxBuildHeight();y++){
                BlockState state=level.getBlockState(new BlockPos(x,y,z));
                Block block=state.getBlock();
                boolean studOre=state.is(Studcraft.STUD_ORE),deepOre=state.is(Studcraft.DEEPSLATE_STUD_ORE);
                if(studOre)stud++;
                else if(deepOre)deep++;
                else if(state.is(Blocks.GOLD_ORE)||state.is(Blocks.DEEPSLATE_GOLD_ORE))gold++;
                else if(state.is(Blocks.IRON_ORE)||state.is(Blocks.DEEPSLATE_IRON_ORE))iron++;
                else if(state.is(Blocks.LAPIS_ORE)||state.is(Blocks.DEEPSLATE_LAPIS_ORE))lapis++;
                if(!studOre&&!deepOre)continue;
                if(y<yMin)yMin=y;
                if(y>yMax)yMax=y;
                var pos=new BlockPos(x,y,z);
                if(found==null)found=pos;
                if(beside!=null)continue;
                for(int dx=-5;dx<=5&&beside==null;dx++)for(int dy=-3;dy<=3&&beside==null;dy++)for(int dz=-5;dz<=5;dz++){
                    var other=level.getBlockState(pos.offset(dx,dy,dz));
                    if(other.is(Blocks.GOLD_ORE)||other.is(Blocks.DEEPSLATE_GOLD_ORE)||other.is(Blocks.IRON_ORE)||other.is(Blocks.DEEPSLATE_IRON_ORE)||other.is(Blocks.LAPIS_ORE)||other.is(Blocks.DEEPSLATE_LAPIS_ORE)||other.is(Blocks.COAL_ORE)||other.is(Blocks.DEEPSLATE_COAL_ORE)||other.is(Blocks.COPPER_ORE)||other.is(Blocks.DEEPSLATE_COPPER_ORE)||other.is(Blocks.REDSTONE_ORE)||other.is(Blocks.DEEPSLATE_REDSTONE_ORE)||other.is(Blocks.DIAMOND_ORE)||other.is(Blocks.DEEPSLATE_DIAMOND_ORE)){beside=pos;break;}
                }
            }
        }
        orePos=beside!=null?beside:found;
        double n=Math.max(1,chunks);
        log("ore_sample_chunks",chunks);
        log("ore_stud_blocks",stud+deep);
        log("ore_stud_stone",stud);
        log("ore_stud_deepslate",deep);
        log("ore_gold_blocks",gold);
        log("ore_iron_blocks",iron);
        log("ore_lapis_blocks",lapis);
        log("ore_stud_per_chunk",(stud+deep)/n);
        log("ore_gold_per_chunk",gold/n);
        log("ore_iron_per_chunk",iron/n);
        log("ore_lapis_per_chunk",lapis/n);
        log("ore_stud_y_min",yMin==999?"none":yMin);
        log("ore_stud_y_max",yMax);
        log("ore_beside_vanilla",beside);
        counted=true;
    }
    private void openPocket(ServerPlayer p){
        var level=p.serverLevel();
        var ore=orePos;
        if(ore==null){log("stud_ore_found",false);return;}
        for(int x=-2;x<=3;x++)for(int y=-1;y<=3;y++)for(int z=-2;z<=2;z++){
            var pos=ore.offset(x,y,z);
            if(level.getBlockState(pos).is(Studcraft.STUD_ORE)||level.getBlockState(pos).is(Studcraft.DEEPSLATE_STUD_ORE))continue;
            level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
        }
        for(int y=ore.getY()+1;y<level.getMaxBuildHeight()-1&&y<ore.getY()+80;y++){
            var pos=new BlockPos(ore.getX(),y,ore.getZ());
            if(level.getBlockState(pos).is(Studcraft.STUD_ORE)||level.getBlockState(pos).is(Studcraft.DEEPSLATE_STUD_ORE))continue;
            level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            if(level.canSeeSky(pos))break;
        }
        level.setBlockAndUpdate(ore.offset(1,3,0),Blocks.GLOWSTONE.defaultBlockState());
        level.setBlockAndUpdate(ore.offset(0,3,1),Blocks.GLOWSTONE.defaultBlockState());
        level.setBlockAndUpdate(ore.offset(2,3,-1),Blocks.GLOWSTONE.defaultBlockState());
        level.setBlockAndUpdate(ore.offset(3,-1,0),Blocks.STONE.defaultBlockState());
        p.setInvisible(true);
        p.teleportTo(ore.getX()+2.7,ore.getY(),ore.getZ()+.5);
        face(p,90,8);
        log("stud_ore_found",ore);
        log("stud_ore_block",level.getBlockState(ore).getBlock().getDescriptionId());
    }
    private void studio(ServerPlayer p){
        var level=p.serverLevel();
        level.setDayTime(6000);
        level.setWeatherParameters(6000,0,false,false);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,p.server);
        level.getGameRules().getRule(GameRules.RULE_FALL_DAMAGE).set(false,p.server);
        for(int x=-14;x<=14;x++)for(int z=-8;z<=16;z++){
            level.setBlockAndUpdate(new BlockPos(x,FLOOR,z),Blocks.GRASS_BLOCK.defaultBlockState());
            for(int y=1;y<=6;y++)level.setBlockAndUpdate(new BlockPos(x,FLOOR+y,z),Blocks.AIR.defaultBlockState());
        }
        Block[] ores={Blocks.COAL_ORE,Blocks.COPPER_ORE,Blocks.IRON_ORE,Blocks.GOLD_ORE,Blocks.REDSTONE_ORE,Blocks.LAPIS_ORE,Blocks.DIAMOND_ORE,Studcraft.STUD_ORE,Studcraft.DEEPSLATE_STUD_ORE};
        for(int i=0;i<ores.length;i++)level.setBlockAndUpdate(new BlockPos(-8+i*2,FLOOR+1,6),ores[i].defaultBlockState());
        level.setBlockAndUpdate(new BlockPos(12,FLOOR+1,6),Studcraft.STUD_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(new BlockPos(0,FLOOR+1,7),Blocks.WHITE_WOOL.defaultBlockState());
        p.getInventory().clearContent();
        p.getInventory().setItem(0,new ItemStack(Studcraft.STUD));
        p.getInventory().setItem(1,new ItemStack(Studcraft.STUD_BLOCK.asItem()));
        p.getInventory().selected=0;
        p.setGameMode(GameType.SURVIVAL);
        ((com.roblocraft.gear.GearEffects)p).roblocraft$forceUntil(0);
        p.setInvisible(false);
        home(p);
        sync(p);
        var drop=new ItemEntity(level,2.5,FLOOR+1,1.5,new ItemStack(Studcraft.STUD));
        drop.setPickUpDelay(6000);
        drop.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(drop);
    }
    private void craft(ServerPlayer p,int which){
        var level=p.serverLevel();
        var pos=new BlockPos(4,FLOOR,2);
        level.setBlockAndUpdate(pos,Blocks.CRAFTING_TABLE.defaultBlockState());
        p.openMenu(new SimpleMenuProvider((id,inv,player)->new CraftingMenu(id,inv,ContainerLevelAccess.create(level,pos)),Component.literal("Crafting")));
        if(!(p.containerMenu instanceof CraftingMenu menu)){log("craft_menu","missing");return;}
        for(int i=1;i<=9;i++)menu.getSlot(i).set(ItemStack.EMPTY);
        switch(which){
            case 0->{menu.getSlot(1).set(new ItemStack(Items.COOKED_CHICKEN));menu.getSlot(2).set(new ItemStack(Studcraft.STUD));}
            case 1->{
                menu.getSlot(2).set(new ItemStack(Studcraft.STUD));
                menu.getSlot(5).set(new ItemStack(Items.IRON_INGOT));
                menu.getSlot(7).set(new ItemStack(Items.IRON_INGOT));
                menu.getSlot(8).set(new ItemStack(Items.STICK));
                menu.getSlot(9).set(new ItemStack(Items.IRON_INGOT));
            }
            default->{
                menu.getSlot(1).set(new ItemStack(Items.TNT));
                menu.getSlot(2).set(new ItemStack(Items.CLOCK));
                menu.getSlot(3).set(new ItemStack(Items.STRING));
                menu.getSlot(4).set(new ItemStack(Studcraft.STUD));
                menu.getSlot(5).set(new ItemStack(Studcraft.STUD));
            }
        }
        var result=menu.getSlot(0).getItem();
        log("craft_result_"+which,result.isEmpty()?"empty":result.getItem()+" x"+result.getCount());
    }
    private void stock(ServerPlayer p){
        p.closeContainer();
        p.getInventory().clearContent();
        var first=new ItemStack(GearServer.ITEMS.get(GearKind.TURKEY_LEG));
        var second=new ItemStack(GearServer.ITEMS.get(GearKind.TURKEY_LEG));
        p.getInventory().setItem(0,first);
        p.getInventory().setItem(1,second);
        p.getInventory().selected=0;
        p.setHealth(8);
        boolean used=activate(p);
        log("turkey_copy_used",used);
        log("turkey_copy_a_last",FoodState.lastUse(p.getInventory().getItem(0)));
        log("turkey_copy_b_last",FoodState.lastUse(p.getInventory().getItem(1)));
        log("turkey_copies_independent",FoodState.lastUse(p.getInventory().getItem(0))!=FoodState.lastUse(p.getInventory().getItem(1)));
        p.getInventory().clearContent();
        for(GearKind kind:KINDS)p.getInventory().add(new ItemStack(GearServer.ITEMS.get(kind)));
        p.setHealth(p.getMaxHealth());
        home(p);
        sync(p);
    }
    private void use(ServerPlayer p,GearKind kind){
        if(healGear(kind))p.setHealth(2);
        if(kind==GearKind.ICE_CREAM)p.setHealth(p.getMaxHealth());
        home(p);
        face(p,20,0);
        select(p,kind);
        boolean ok;
        if(kind==GearKind.ICE_CREAM){ok=activate(p);ok=activate(p)||ok;}
        else ok=activate(p);
        log(kind.id+"_activated",ok);
        log(kind.id+"_health",p.getHealth());
    }
    @Override public void tick(Minecraft mc){
        phaseTicks++;
        mc.getToasts().clear();
        if(mc.screen==null){
            if(phase==6){faceClient(mc,20,0);view(200,16,8);}
            else if(phase==1){faceClient(mc,90,8);view(90,12,6);}
            else if(phase!=3&&phase!=4)view(200,14,11);
        }
        switch(phase){
            case 0->{
                if(ticks==1){
                    mc.options.hideGui=false;
                    if(!com.roblocraft.client.RobloxPlayerState.INSTANCE.isEnabled())com.roblocraft.client.RobloxPlayerState.INSTANCE.toggle();
                    com.roblocraft.client.roblox.UsernameClient.setUsername("");
                    com.roblocraft.client.roblox.UsernameClient.setRig(false);
                }
                if(ticks>=50&&!countQueued){
                    countQueued=true;
                    server(mc,this::countOres);
                }
                if(counted)advance(1);
            }
            case 1->{
                if(phaseTicks==1)server(mc,this::openPocket);
                if(phaseTicks==25)shot(mc,"stud-ore-found");
                if(phaseTicks==30)server(mc,p->{
                    if(orePos==null)return;
                    var pick=new ItemStack(Items.IRON_PICKAXE);
                    pick.enchant(p.serverLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.FORTUNE),3);
                    p.getInventory().setItem(0,pick);
                    p.getInventory().selected=0;
                    int before=drops(p,orePos);
                    p.gameMode.destroyBlock(orePos);
                    int studs=drops(p,orePos)-before,orbs=0;
                    for(Entity e:p.serverLevel().getEntitiesOfClass(ExperienceOrb.class,new AABB(orePos).inflate(4)))orbs++;
                    log("stud_ore_fortune_drops",studs);
                    log("stud_ore_xp_orbs",orbs);
                });
                if(phaseTicks==48){shot(mc,"stud-mined");advance(2);}
            }
            case 2->{
                if(phaseTicks==1)server(mc,this::studio);
                if(phaseTicks==18)view(50,20,6);
                if(phaseTicks==20){view(50,20,6);shot(mc,"stud-hand");}
                if(phaseTicks==28)shot(mc,"stud-ground");
                if(phaseTicks==32)mc.setScreen(new InventoryScreen(mc.player));
                if(phaseTicks==48){shot(mc,"stud-inventory");mc.setScreen(null);}
                if(phaseTicks==50)server(mc,p->p.teleportTo(.5,FLOOR+1,.5));
                if(phaseTicks==54)view(0,18,11);
                if(phaseTicks==56){view(0,18,11);shot(mc,"stud-ore-wall");}
                if(phaseTicks==60)server(mc,p->{
                    var pos=new BlockPos(-8,FLOOR+1,8);
                    p.serverLevel().setBlockAndUpdate(pos,Studcraft.STUD_ORE.defaultBlockState());
                    p.getInventory().setItem(0,new ItemStack(Items.WOODEN_PICKAXE));
                    p.getInventory().selected=0;
                    p.gameMode.destroyBlock(pos);
                    log("stud_ore_wood_drops",drops(p,pos));
                });
                if(phaseTicks==70)advance(3);
            }
            case 3->{
                if(phaseTicks==1)server(mc,p->craft(p,recipe));
                if(phaseTicks==18){
                    shot(mc,"craft-"+switch(recipe){case 0->"turkey-leg";case 1->"sword";default->"timebomb";});
                    mc.setScreen(null);
                    if(recipe>=2)advance(4);
                    else{recipe++;phaseTicks=0;}
                }
            }
            case 4->{
                if(phaseTicks==1){mc.setScreen(null);server(mc,this::stock);}
                if(phaseTicks==15){gear=0;advance(6);}
            }
            case 6->{
                var kind=KINDS[gear];
                if(phaseTicks==1){
                    var current=kind;
                    server(mc,p->{
                        if(p.containerMenu!=p.inventoryMenu)p.closeContainer();
                        home(p);
                        if(healGear(current))p.setHealth(2);
                        select(p,current);
                        face(p,20,0);
                    });
                }
                if(phaseTicks==14)shot(mc,kind.id+"-hold");
                if(phaseTicks==20){var current=kind;server(mc,p->use(p,current));}
                if(phaseTicks==20+linger(kind)){
                    shot(mc,kind.id+"-use");
                    if(gear+1>=KINDS.length)advance(7);
                    else{gear++;phaseTicks=0;}
                }
            }
            case 7->finish(mc);
            default->{}
        }
    }
}
