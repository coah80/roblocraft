package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.gear.*;
import com.roblocraft.parts.*;
import com.roblocraft.physics.Material;
import com.roblocraft.client.camera.RobloxCamera;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.network.*;
import net.minecraft.network.protocol.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.*;
import net.minecraft.world.entity.decoration.*;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.vehicle.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;
import org.joml.*;
import com.mojang.authlib.GameProfile;
import java.util.*;
import java.lang.Math;

public final class WorldfxAutotest {
    private static boolean started,finished;
    private static volatile String screenshot;
    private static int ticks,exitDelay,aimTicks;
    private static DebrisFlightProbe debrisProbe;
    private static ServerPlayer player;
    private static ServerLevel level;
    private static PhysicsPartEntity drag;
    private static long forceStart;
    private static final Set<String> contactChecked=new HashSet<>();
    private static ServerPlayer spectator;
    private static LivingEntity swordWitness;
    private static int paintCowId;
    private static volatile boolean aimDone;
    private static volatile int view;
    private static final Vec3 CENTER=new Vec3(.5,-55,6.5);
    private static void check(String name, boolean ok, Object value) { AutotestResults.check("worldfx", name, ok, value); }
    public static void clientTick(Minecraft mc){
        if(!started){started=true;mc.options.hideGui=true;mc.options.pauseOnLostFocus=false;mc.options.fov().set(70);org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);ServerTickEvents.END_WORLD_TICK.register(WorldfxAutotest::tick);var server=mc.getSingleplayerServer();UUID uuid=mc.player.getUUID();server.execute(()->{player=server.getPlayerList().getPlayer(uuid);level=player.serverLevel();prepare();});}
        com.roblocraft.client.gear.GearRenderer.clear();RobloxCamera.INSTANCE.setView(100,20,26);
        if(view==5)RobloxCamera.INSTANCE.setView(0,15,26);
        mc.player.setYRot(0);mc.player.yBodyRot=0;mc.player.yHeadRot=0;mc.player.setXRot(0);
        if(view==4&&!aimDone&&++aimTicks>=3){aimModes(mc);aimDone=true;}
        if(ticks>=105&&ticks<110){var cow=mc.level.getEntity(paintCowId);if(cow!=null&&((GearEffects)cow).roblocraft$tint()==0xc4281c){check("paint_tint_synced_to_client",true,((GearEffects)cow).roblocraft$tint());paintCowId=-1;}}
        if(view==3)RobloxAutotest.pickAt(mc,new Vec3(.5,-58.5,5.5));
        String shot=screenshot;if(shot!=null){screenshot=null;Screenshot.grab(mc.gameDirectory,"worldfx-"+shot+".png",mc.getMainRenderTarget(),m->Roblocraft.LOGGER.info("[RoblocraftTest] worldfx screenshot={} {}",shot,m.getString()));}
        if(finished&&++exitDelay>=30)mc.stop();
    }
    private static void aimModes(Minecraft mc){
        Vec3 point=new Vec3(.5,-58.4,30);
        RobloxCamera.INSTANCE.setView(0,0,12.5);RobloxAutotest.pickAt(mc,point);
        check("aim_long_third_person",mc.hitResult instanceof EntityHitResult&&mc.hitResult.getLocation().distanceTo(mc.player.getEyePosition())>20,mc.hitResult);
        RobloxCamera.INSTANCE.setView(0,0,1);mc.player.setYRot(0);mc.player.setXRot(0);com.roblocraft.client.gear.GearClient.pick(1);
        check("aim_long_first_person",mc.hitResult instanceof EntityHitResult&&mc.hitResult.getLocation().distanceTo(mc.player.getEyePosition())>20,mc.hitResult);
        boolean shiftLockAllowed=com.roblocraft.client.ui.UiConfig.shiftLockEnabled;com.roblocraft.client.ui.UiConfig.shiftLockEnabled=true;RobloxCamera.INSTANCE.setView(0,0,12.5);RobloxCamera.INSTANCE.shiftLock();RobloxCamera.INSTANCE.setView(-1.2f,0,12.5);com.roblocraft.client.gear.GearClient.pick(1);
        check("aim_long_shift_lock",mc.hitResult instanceof EntityHitResult&&mc.hitResult.getLocation().distanceTo(mc.player.getEyePosition())>20,mc.hitResult);RobloxCamera.INSTANCE.shiftLock();com.roblocraft.client.ui.UiConfig.shiftLockEnabled=shiftLockAllowed;
        RobloxPlayerState.INSTANCE.toggle();mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);mc.player.setYRot(0);mc.player.setXRot(0);com.roblocraft.client.gear.GearClient.pick(1);
        check("aim_long_vanilla_f8",mc.hitResult instanceof EntityHitResult&&mc.hitResult.getLocation().distanceTo(mc.player.getEyePosition())>20,mc.hitResult);RobloxPlayerState.INSTANCE.toggle();

    }
    private static void prepare(){
        player.server.setDifficulty(Difficulty.EASY,true);player.setGameMode(GameType.CREATIVE);player.getAbilities().flying=false;
        player.getInventory().selected=0;player.teleportTo(.5,-60,.5);player.setYRot(0);player.yBodyRot=0;
        level.setDayTime(6000);level.setWeatherParameters(0,6000,false,false);
        for(var rule:java.util.List.of(GameRules.RULE_DAYLIGHT,GameRules.RULE_WEATHER_CYCLE,GameRules.RULE_DOMOBSPAWNING))level.getGameRules().getRule(rule).set(false,player.server);
        clear();
        for(int x=-16;x<=16;x++)for(int z=-10;z<=24;z++){level.setBlockAndUpdate(new BlockPos(x,-61,z),Blocks.BEDROCK.defaultBlockState());for(int y=-60;y<=-48;y++)level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());}
        GearServer.spawnProtection(player);forceStart=level.getGameTime();
    }
    private static void clear(){
        GearTestFixtures.protectedCell=null;
        PhysicsParts.manager(level).clear();
        var entities=new ArrayList<Entity>();for(var e:level.getAllEntities())if(e!=null&&e!=player)entities.add(e);for(var e:entities)e.discard();
        level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(false,player.server);
        for(int x=-3;x<=4;x++)for(int z=3;z<=10;z++)for(int y=-60;y<=-50;y++)level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());
    }
    private static ServerPlayer fake(String name,Vec3 pos,GameType mode){
        var profile=new GameProfile(UUID.randomUUID(),name);
        var p=new ServerPlayer(player.server,level,profile,ClientInformation.createDefault());
        new ServerGamePacketListenerImpl(player.server,new Connection(PacketFlow.SERVERBOUND),p,CommonListenerCookie.createInitial(profile,false)){
            @Override public void send(Packet<?> packet){}
            @Override public void send(Packet<?> packet,PacketSendListener listener){}
        };
        p.setGameMode(mode);p.setPos(pos);p.setNoGravity(true);level.addNewPlayer(p);for(int i=0;i<60;i++)p.tick();return p;
    }
    private static Entity target(String type,Vec3 center){
        Entity e=switch(type){
            case "zombie"->EntityType.ZOMBIE.create(level);case "cow"->EntityType.COW.create(level);case "villager"->EntityType.VILLAGER.create(level);
            case "armor_stand"->EntityType.ARMOR_STAND.create(level);
            case "item_frame"->new ItemFrame(level,BlockPos.containing(center),Direction.NORTH);
            case "item"->new ItemEntity(level,center.x,center.y,center.z,new ItemStack(Items.DIAMOND));
            case "boat"->EntityType.BOAT.create(level);case "minecart"->EntityType.MINECART.create(level);
            case "primed_tnt"->new PrimedTnt(level,center.x,center.y,center.z,player);
            case "end_crystal"->EntityType.END_CRYSTAL.create(level);
            case "physics_part"->PhysicsParts.spawnBox(level,center,new Vector3f(.5f),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.Plastic,0xf5cd30,300,false);
            case "creative_player"->fake(type,center.add(0,-.9,0),GameType.CREATIVE);
            case "totem_player","forcefield_player","outside_player","limb_player"->fake(type,center.add(type.equals("outside_player")?10:0,-.9,0),GameType.SURVIVAL);
            case "size10_slime"->EntityType.SLIME.create(level);case "marker"->EntityType.MARKER.create(level);
            case "xp"->new ExperienceOrb(level,center.x,center.y,center.z,1);
            case "display"->EntityType.BLOCK_DISPLAY.create(level);case "interaction"->EntityType.INTERACTION.create(level);
            case "cloud"->EntityType.AREA_EFFECT_CLOUD.create(level);case "leash"->EntityType.LEASH_KNOT.create(level);
            default->throw new IllegalArgumentException(type);
        };
        if(e instanceof ServerPlayer p){if(type.equals("totem_player"))p.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.TOTEM_OF_UNDYING));if(type.equals("forcefield_player"))GearServer.spawnProtection(p);return p;}
        e.setPos(center.x,center.y-(e instanceof LivingEntity?e.getBbHeight()/2:0),center.z);e.setNoGravity(true);e.setDeltaMovement(Vec3.ZERO);
        if(e instanceof Mob m)m.setNoAi(true);
        if(e instanceof Zombie z){z.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.LEATHER_HELMET));z.setDropChance(EquipmentSlot.HEAD,0);}
        if(e instanceof Slime s){s.setSize(10,true);s.getAttribute(Attributes.SCALE).setBaseValue(2);s.refreshDimensions();}
        if(e instanceof PrimedTnt t)t.setFuse(200);
        if(!(e instanceof PhysicsPartEntity))level.addFreshEntity(e);
        return e;
    }
    private static void detonate(GearKind kind,Vec3 center){
        if(kind==GearKind.TIMEBOMB){var p=GearServer.spawn(player,kind,center,Vec3.ZERO,0xc4281c);p.age=61;p.tick();}
        else {
            BlockPos contact=BlockPos.containing(center.add(.72,0,0));
            level.setBlockAndUpdate(contact,Blocks.STONE.defaultBlockState());
            Vec3 brickCenter=new Vec3(contact.getX()-.72,center.y,center.z);
            var p=GearServer.spawn(player,kind,brickCenter.add(-.05,0,0),new Vec3(10.8,0,0),0x0d69ac);p.tick();
            if(contactChecked.add("rocket"))check("rocket_brick_contact_center",p.isRemoved()&&Math.abs(p.getX()-brickCenter.x)<.001,p.position());
            level.removeBlock(contact,false);
        }
    }
    private static void explosionMatrix(){
        weldExplosion();
        String[] types={"zombie","cow","villager","armor_stand","item_frame","item","boat","minecart","primed_tnt","end_crystal","physics_part","creative_player","totem_player","forcefield_player","outside_player","size10_slime"};
        for(var kind:new GearKind[]{GearKind.ROCKET_LAUNCHER,GearKind.TIMEBOMB})for(String type:types){
            clear();Entity e=target(type,CENTER);float health=e instanceof LivingEntity l?l.getHealth():0;
            detonate(kind,CENTER);
            boolean ok=switch(type){
                case "zombie","cow","villager","totem_player"->!e.isAlive();
                case "armor_stand"->e.isRemoved()&&items(Items.ARMOR_STAND)>0;
                case "item_frame"->e.isRemoved()&&items(Items.ITEM_FRAME)>0;
                case "end_crystal"->e.isRemoved();
                case "creative_player","forcefield_player","outside_player","size10_slime"->e.isAlive()&&((LivingEntity)e).getHealth()==health;
                case "physics_part"->((PhysicsPartEntity)e).body.linearVelocity.length()>.01;
                default->e.getDeltaMovement().lengthSqr()>.00001;
            };
            check(kind.id+"_explosion_"+type,ok,e instanceof LivingEntity l?l.getHealth():e.getDeltaMovement());
        }
        clear();var p=fake("limbs",CENTER.add(0,.3,0),GameType.SURVIVAL);
        RobloxExplosion.explode(level,CENTER.add(0,-1,0),4,500000,player,false);
        check("player_limb_only_survives",p.isAlive(),p.getHealth());
    }
    private static void weldExplosion() {
        clear();
        var a=PhysicsParts.spawnBox(level,CENTER,new Vector3f(.36f),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.Plastic,0xffffff,-1,true);
        var b=PhysicsParts.spawnBox(level,CENTER.add(4,0,0),new Vector3f(.36f),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.Plastic,0xffffff,-1,true);
        var c=PhysicsParts.spawnBox(level,CENTER.add(5,0,0),new Vector3f(.36f),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.Plastic,0xffffff,-1,true);
        com.roblocraft.f3x.F3xJoints.weld(List.of(a,b,c),b);PhysicsParts.manager(level).refreshJoints();
        RobloxExplosion.explode(level,CENTER.add(0,-.2,0),4,500000,player,false);
        boolean endpoints=com.roblocraft.f3x.F3xJoints.links(a).isEmpty()&&!com.roblocraft.f3x.F3xJoints.linked(b,a.getUUID());
        boolean outside=com.roblocraft.f3x.F3xJoints.linked(b,c.getUUID())&&com.roblocraft.f3x.F3xJoints.linked(c,b.getUUID());
        check("explosion_breaks_incident_welds",endpoints&&outside&&a.body.linearVelocity.lengthSquared()>0,"affected endpoints disconnected, outside edge retained, affected part flung");
        clear();
    }
    private static long items(Item item){return level.getEntitiesOfClass(ItemEntity.class,new AABB(-30,-70,-30,30,-40,30)).stream().filter(e->e.getItem().is(item)).mapToLong(e->e.getItem().getCount()).sum();}
    private static void projectileMatrix(){
        String[] types={"zombie","cow","villager","armor_stand","boat","minecart","physics_part","item","marker","xp","display","interaction","cloud","leash","item_frame","primed_tnt","end_crystal","creative_player","totem_player","forcefield_player","outside_player","size10_slime"};
        for(var kind:new GearKind[]{GearKind.SLINGSHOT,GearKind.SUPERBALL,GearKind.PAINTBALL_GUN})for(String type:types){
            clear();var e=target(type,CENTER);float health=e instanceof LivingEntity l?l.getHealth():0;
            Vec3 center=e.getBoundingBox().getCenter();if(type.equals("outside_player"))center=CENTER;Vec3 start=center.add(-Math.max(1.5,e.getBoundingBox().getXsize()/2+.5),0,0);
            var p=GearServer.spawn(player,kind,start,new Vec3(72,0,0),0xc4281c);p.age=3;p.tick();
            boolean ignored=Set.of("item","marker","xp","display","interaction","cloud","leash","outside_player").contains(type);
            boolean immune=type.equals("creative_player")||type.equals("forcefield_player");
            boolean ok=ignored?p.position().distanceTo(start)>3:Set.of("zombie","cow","villager","creative_player","totem_player","forcefield_player","outside_player","size10_slime").contains(type)?(immune?((LivingEntity)e).getHealth()==health:((LivingEntity)e).getHealth()<health)&&e.getDeltaMovement().horizontalDistance()<.001:e instanceof PhysicsPartEntity part?part.body.linearVelocity.length()>.001:e.getDeltaMovement().lengthSqr()>.000001;
            if(type.equals("armor_stand"))ok&=e.isAlive()&&((LivingEntity)e).getHealth()==health;
            check(kind.id+"_projectile_"+type,ok,e instanceof LivingEntity l?l.getHealth()+" velocity="+e.getDeltaMovement():e.getDeltaMovement());
            if(kind==GearKind.PAINTBALL_GUN&&type.equals("cow"))check("cow_synced_paint",((GearEffects)e).roblocraft$tint()==0xc4281c,((GearEffects)e).roblocraft$tint());
        }
        clear();var cow=target("cow",CENTER);var p=GearServer.spawn(player,GearKind.SUPERBALL,CENTER,new Vec3(72,0,0),0xc4281c);p.tick();
        check("spawn_inside_entity_exits",p.getX()>CENTER.x+3&&((LivingEntity)cow).getHealth()==10,p.position());
        clear();cow=target("cow",CENTER);p=GearServer.spawn(player,GearKind.SUPERBALL,CENTER.add(-1.5,0,0),new Vec3(72,0,0),0xc4281c);p.tick();check("superball_initial_debounce",((LivingEntity)cow).getHealth()==10,((LivingEntity)cow).getHealth());
        clear();cow=target("cow",CENTER);p=GearServer.spawn(player,GearKind.PAINTBALL_GUN,CENTER.add(-1.5,0,0),new Vec3(36,0,0),0xc4281c);p.tick();check("paint_humanoid_lingers",!p.isRemoved(),p.age);
        cow.discard();cow=target("cow",CENTER.add(0,4,0));p.setPos(CENTER.add(-1.5,4,0));p.velocity=new Vec3(36,0,0);p.tick();check("paint_linger_touch_handler_live",p.paintTouches==2&&((LivingEntity)cow).getHealth()<10,p.paintTouches);
        p.velocity=Vec3.ZERO;p.setPos(CENTER.add(0,4,0));p.setNoGravity(true);for(int i=0;i<40&&!p.isRemoved();i++)p.tick();check("paint_linger_expires",p.isRemoved()&&p.age<=42,p.age);
        clear();var heavy=PhysicsParts.spawnBox(level,CENTER,new Vector3f(3),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.Metal,0xffffff,300,true);p=GearServer.spawn(player,GearKind.PAINTBALL_GUN,CENTER.add(-3,0,0),new Vec3(72,0,0),0xc4281c);p.tick();check("paint_mass_240_gate",heavy.color()==0xffffff,heavy.body.mass);
        clear();BlockPos far=new BlockPos(200000,-55,200000);boolean unloaded=!level.hasChunkAt(far);p=GearServer.spawn(player,GearKind.SUPERBALL,Vec3.atCenterOf(far),new Vec3(72,0,0),0xffffff);check("unloaded_projectile_removed",unloaded&&p==null&&!level.hasChunkAt(far),p==null);
        int boundary=16;while(boundary<4096&&level.isPositionEntityTicking(new BlockPos(boundary,-55,6)))boundary+=16;
        var nextChunk=new BlockPos(boundary,-55,6);boolean wasLoaded=level.hasChunkAt(nextChunk);p=GearServer.spawn(player,GearKind.SUPERBALL,new Vec3(boundary-.5,-55,6.5),new Vec3(72,0,0),0xffffff);
        if(p!=null)p.tick();check("projectile_next_chunk_removed_without_load",p!=null&&p.isRemoved()&&level.hasChunkAt(nextChunk)==wasLoaded,boundary);
        Vec3 loadedAim=GearServer.loadedAim(player,Vec3.atCenterOf(far));check("aim_loaded_512_clamp",loadedAim!=null&&loadedAim.distanceTo(player.getEyePosition())<=512&&level.hasChunkAt(BlockPos.containing(loadedAim))&&!level.hasChunkAt(far),loadedAim);
    }
    private static void crater(){
        clear();level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(true,player.server);
        BlockPos stone=new BlockPos(0,-59,5),door=new BlockPos(1,-59,5),chest=new BlockPos(-1,-59,5),sign=new BlockPos(0,-59,6),tnt=new BlockPos(1,-59,6),obsidian=new BlockPos(-1,-59,6),bedrock=new BlockPos(0,-59,7);
        for(var entry:Map.of(stone,Blocks.STONE,chest,Blocks.CHEST,sign,Blocks.OAK_SIGN,tnt,Blocks.TNT,obsidian,Blocks.OBSIDIAN,bedrock,Blocks.BEDROCK).entrySet())level.setBlockAndUpdate(entry.getKey(),entry.getValue().defaultBlockState());
        level.setBlockAndUpdate(door,Blocks.OAK_DOOR.defaultBlockState());level.setBlockAndUpdate(door.above(),Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));
        ((net.minecraft.world.Container)level.getBlockEntity(chest)).setItem(0,new ItemStack(Items.DIAMOND,3));
        RobloxExplosion.explode(level,new Vec3(.5,-58.5,5.5),12,1000000,player,false);
        check("crater_stone_outward_debris",PhysicsParts.manager(level).parts().stream().anyMatch(p->p.converted&&p.blockState().is(Blocks.STONE)&&p.body.linearVelocity.y>0),PhysicsParts.manager(level).parts().size());
        check("crater_door_vanilla_drop",level.getBlockState(door).isAir()&&level.getBlockState(door.above()).isAir()&&items(Items.OAK_DOOR)==1,items(Items.OAK_DOOR));
        check("crater_chest_contents",level.getBlockState(chest).isAir()&&items(Items.DIAMOND)==3,items(Items.DIAMOND));
        check("crater_sign_vanilla_drop",level.getBlockState(sign).isAir()&&items(Items.OAK_SIGN)==1,items(Items.OAK_SIGN));
        check("crater_tnt_primed",level.getBlockState(tnt).isAir()&&level.getEntitiesOfClass(PrimedTnt.class,new AABB(tnt).inflate(2)).stream().anyMatch(e->e.getFuse()<20),true);
        check("crater_protected_hardness",level.getBlockState(obsidian).is(Blocks.OBSIDIAN)&&level.getBlockState(bedrock).is(Blocks.BEDROCK),true);
        for(var block:new Block[]{Blocks.PISTON_HEAD,Blocks.MOVING_PISTON}){
            clear();level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(true,player.server);level.setBlock(stone,block.defaultBlockState(),2);
            RobloxExplosion.explode(level,Vec3.atCenterOf(stone),4,500000,player,false);
            check("crater_"+net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath()+"_vanilla_destroy",level.getBlockState(stone).isAir()&&PhysicsParts.manager(level).parts().stream().noneMatch(p->p.blockState()!=null&&p.blockState().is(block)),level.getBlockState(stone));
        }
        clear();level.setBlockAndUpdate(stone,Blocks.STONE.defaultBlockState());RobloxExplosion.explode(level,Vec3.atCenterOf(stone),12,1000000,player,false);check("crater_mobgriefing_false",level.getBlockState(stone).is(Blocks.STONE)&&PhysicsParts.manager(level).parts().isEmpty(),true);
        var nonop=fake("protected",new Vec3(10,-60,0),GameType.SURVIVAL);GearTestFixtures.protectedCell=stone;level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(true,player.server);RobloxExplosion.explode(level,Vec3.atCenterOf(stone),12,1000000,nonop,false);check("crater_spawn_protected_nonop",!GearRules.allowed(nonop,stone)&&level.getBlockState(stone).is(Blocks.STONE),true);GearTestFixtures.protectedCell=null;
    }
    private static void equip(ServerPlayer p,GearKind kind){p.getInventory().selected=0;p.getInventory().setItem(0,new ItemStack(GearServer.ITEMS.get(kind)));}
    private static boolean activate(ServerPlayer p,Vec3 target){return GearServer.activate(p,new GearActivatePayload(0,target,target.subtract(p.getEyePosition()).normalize()));}
    private static void tools(){
        clear();BlockPos pos=new BlockPos(0,-59,5);player.setGameMode(GameType.SURVIVAL);player.getInventory().clearContent();level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());var part=PhysicsParts.convertBlockToPart(level,pos,Vec3.ZERO);part.hurt(level.damageSources().playerAttack(player),1);check("grab_stone_hand_no_loot",items(Items.COBBLESTONE)==0&&part.isRemoved(),true);
        level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());part=PhysicsParts.convertBlockToPart(level,pos,Vec3.ZERO);player.getInventory().setItem(0,new ItemStack(Items.DIAMOND_PICKAXE));part.hurt(level.damageSources().playerAttack(player),1);check("grab_stone_pickaxe_cobblestone",items(Items.COBBLESTONE)==1,items(Items.COBBLESTONE));
        clear();part=PhysicsParts.spawnBox(level,Vec3.atCenterOf(pos),new Vector3f(1),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.Wood,Blocks.CHEST.defaultBlockState(),-1,true);part.hurt(level.damageSources().playerAttack(player),1);check("clone_chest_state_no_contents_or_loot",part.isRemoved()&&items(Items.CHEST)==0&&items(Items.DIAMOND)==0,part.converted);
        level.setBlockAndUpdate(pos,Blocks.CHEST.defaultBlockState());((net.minecraft.world.Container)level.getBlockEntity(pos)).setItem(0,new ItemStack(Items.DIAMOND,3));equip(player,GearKind.CLONE);check("clone_block_entity_refused",!activate(player,Vec3.atCenterOf(pos)),true);equip(player,GearKind.GRAB);check("grab_container_refused",!activate(player,Vec3.atCenterOf(pos))&&items(Items.DIAMOND)==0,true);
        var hammer=fake("hammer",new Vec3(.5,-60,.5),GameType.CREATIVE);equip(hammer,GearKind.HAMMER);check("hammer_chest_contents_only",activate(hammer,Vec3.atCenterOf(pos))&&level.getBlockState(pos).isAir()&&items(Items.DIAMOND)==3&&items(Items.CHEST)==0,items(Items.DIAMOND));level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());check("build_rate_limit_same_tick",!activate(hammer,Vec3.atCenterOf(pos))&&level.getBlockState(pos).is(Blocks.STONE),true);
        hammer.setGameMode(GameType.ADVENTURE);check("adventure_permission_denied",!GearRules.allowed(hammer,pos),true);
        clear();player.setGameMode(GameType.CREATIVE);equip(player,GearKind.GRAB);level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        var p=fake("placer",new Vec3(.5,-60,.5),GameType.SURVIVAL);equip(p,GearKind.GRAB);check("grab_activation_real_block",activate(p,Vec3.atCenterOf(pos)),true);var s=GearServer.state(p);part=s.drag;Vec3 hit=new Vec3(2.5,-60,5.5);GearServer.drag(p,new GearDragPayload(false,hit.subtract(p.getEyePosition()).normalize()));BlockPos placed=BlockPos.containing(part.position());GearServer.drag(p,new GearDragPayload(true,Vec3.ZERO));check("grab_release_real_block",part.isRemoved()&&level.getBlockState(placed).is(Blocks.STONE),placed);
        clear();level.setBlockAndUpdate(pos,Blocks.DIRT.defaultBlockState());p=fake("cloneplacer",new Vec3(.5,-60,.5),GameType.SURVIVAL);equip(p,GearKind.CLONE);p.getInventory().setItem(1,new ItemStack(Items.DIRT,2));check("clone_activation",activate(p,Vec3.atCenterOf(pos)),true);s=GearServer.state(p);part=s.drag;GearServer.drag(p,new GearDragPayload(false,hit.subtract(p.getEyePosition()).normalize()));placed=BlockPos.containing(part.position());GearServer.drag(p,new GearDragPayload(true,Vec3.ZERO));check("survival_clone_consumes_item",part.isRemoved()&&level.getBlockState(placed).is(Blocks.DIRT)&&p.getInventory().getItem(1).getCount()==1,p.getInventory().getItem(1));
        clear();level.setBlockAndUpdate(pos,Blocks.DIRT.defaultBlockState());p=fake("unpaidclone",new Vec3(.5,-60,.5),GameType.SURVIVAL);equip(p,GearKind.CLONE);activate(p,Vec3.atCenterOf(pos));part=GearServer.state(p).drag;GearServer.drag(p,new GearDragPayload(false,hit.subtract(p.getEyePosition()).normalize()));GearServer.drag(p,new GearDragPayload(true,Vec3.ZERO));check("unpaid_clone_remains_no_drop_part",!part.isRemoved()&&!part.converted,true);
        clear();var original=PhysicsParts.spawnBox(level,new Vec3(.5,-58.5,5.5),new Vector3f(.5f),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.Plastic,0xffffff,-1,true);original.anchored=true;original.body.anchored=true;p=fake("anchorclone",new Vec3(.5,-60,.5),GameType.CREATIVE);equip(p,GearKind.CLONE);activate(p,original.position());part=GearServer.state(p).drag;GearServer.drag(p,new GearDragPayload(true,Vec3.ZERO));check("clone_preserves_anchored",part!=null&&part.anchored,true);
        clear();level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());p=fake("dragger1",new Vec3(.5,-60,.5),GameType.CREATIVE);equip(p,GearKind.GRAB);activate(p,Vec3.atCenterOf(pos));part=GearServer.state(p).drag;var second=fake("dragger2",new Vec3(.5,-60,.5),GameType.CREATIVE);equip(second,GearKind.GRAB);check("one_dragger_per_part",!activate(second,part.position()),true);
        Vec3 before=part.position();GearServer.drag(p,new GearDragPayload(false,new Vec3(1,0,1).normalize()));Vec3 first=part.position();GearServer.drag(p,new GearDragPayload(false,new Vec3(-1,0,1).normalize()));check("drag_rate_one_per_tick",part.position().equals(first),before);
        p.setServerLevel(player.server.getLevel(Level.NETHER));GearServer.drag(p,new GearDragPayload(false,new Vec3(1,0,1).normalize()));check("drag_dimension_released",GearServer.state(p).drag==null&&(part.isRemoved()||!part.anchored),true);p.setServerLevel(level);
    }
    private static void cap(){
        clear();int limit=com.roblocraft.parts.PhysicsLimit.get();var manager=PhysicsParts.manager(level);
        for(int i=0;i<limit;i++)PhysicsParts.spawnBox(level,new Vec3(10+(i%80)*.3,-40,10+(i/80)*.3),new Vector3f(.1f),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.Plastic,0xffffff,-1,true);
        manager.enforceLimit();
        check("cap_fills_to_limit",manager.parts().size()==limit&&frozenByLimit()==0,frozenByLimit());
        BlockPos pos=new BlockPos(0,-59,5);level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        var extra=PhysicsParts.convertBlockToPart(level,pos,Vec3.ZERO);manager.enforceLimit();
        check("cap_freezes_past_limit",extra!=null&&level.getBlockState(pos).isAir()&&extra.body.limitFrozen&&frozenByLimit()==1,frozenByLimit());
        var grounded=PhysicsParts.spawnBox(level,new Vec3(8,-40,8),new Vector3f(.1f),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.Plastic,0xffffff,-1,true);grounded.anchored=true;grounded.body.anchored=true;manager.enforceLimit();
        check("cap_ignores_anchored",!grounded.body.limitFrozen&&frozenByLimit()==1,frozenByLimit());
        var first=manager.parts().iterator().next();first.discard();manager.remove(first);manager.enforceLimit();
        check("cap_thaws_when_room",extra!=null&&!extra.body.limitFrozen&&frozenByLimit()==0,frozenByLimit());clear();
    }
    private static long frozenByLimit(){return PhysicsParts.manager(level).parts().stream().filter(p->p.body!=null&&p.body.limitFrozen).count();}
    private static void extraInteractions(){
        for(var kind:new GearKind[]{GearKind.SUPERBALL,GearKind.PAINTBALL_GUN}){clear();var shooter=fake("headspawn",new Vec3(.5,-60,.5),GameType.CREATIVE);equip(shooter,kind);level.setBlockAndUpdate(new BlockPos(0,-59,2),Blocks.STONE.defaultBlockState());GearServer.activate(shooter,new GearActivatePayload(0,shooter.getEyePosition().add(0,0,10),new Vec3(0,0,1)));var shot=level.getEntitiesOfClass(GearProjectile.class,new AABB(-2,-61,0,2,-55,5)).stream().findFirst().orElse(null);check(kind.id+"_head_spawn",shot!=null&&Math.abs(shot.getY()-(shooter.getY()+4.5*.36))<.0001,shot==null?null:shot.position());}
        clear();var p=fake("teamrocket",new Vec3(.5,-60,.5),GameType.CREATIVE);equip(p,GearKind.ROCKET_LAUNCHER);var scoreboard=level.getScoreboard();var team=scoreboard.getPlayerTeam("worldfx")!=null?scoreboard.getPlayerTeam("worldfx"):scoreboard.addPlayerTeam("worldfx");team.setColor(net.minecraft.ChatFormatting.AQUA);scoreboard.addPlayerToTeam(p.getScoreboardName(),team);activate(p,CENTER);check("rocket_scoreboard_team_color",level.getEntitiesOfClass(GearProjectile.class,new AABB(-10,-65,-10,10,-45,20)).stream().anyMatch(e->e.color()==0x55ffff),true);
        clear();var pos=new BlockPos(0,-59,5);p=fake("restrictedparts",new Vec3(.5,-60,.5),GameType.CREATIVE);equip(p,GearKind.CLONE);
        for(var block:new Block[]{Blocks.OAK_DOOR,Blocks.RED_BED,Blocks.TALL_GRASS,Blocks.PISTON_HEAD,Blocks.MOVING_PISTON,Blocks.OAK_SIGN,Blocks.BEEHIVE,Blocks.SPAWNER,Blocks.LECTERN,Blocks.CAMPFIRE,Blocks.WHITE_BANNER,Blocks.OAK_PRESSURE_PLATE,Blocks.REPEATER,Blocks.LANTERN,Blocks.AMETHYST_CLUSTER,Blocks.CAKE,Blocks.CANDLE,Blocks.CACTUS,Blocks.SUGAR_CANE,Blocks.SCAFFOLDING,Blocks.COCOA,Blocks.CHORUS_PLANT,Blocks.HANGING_ROOTS,Blocks.BAMBOO,Blocks.POINTED_DRIPSTONE}){level.setBlockAndUpdate(pos,block.defaultBlockState());check("clone_refuses_"+net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath(),!GearRules.convertible(level.getBlockState(pos),level,pos),true);level.removeBlock(pos,false);}
        clear();var bedPos=new BlockPos(0,-60,5);level.setBlockAndUpdate(bedPos,Blocks.RED_BED.defaultBlockState());level.setBlockAndUpdate(bedPos.north(),Blocks.RED_BED.defaultBlockState().setValue(BedBlock.PART,BedPart.HEAD));level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(true,player.server);RobloxExplosion.explode(level,Vec3.atCenterOf(bedPos),12,1000000,player,false);check("crater_bed_single_vanilla_drop",items(Items.RED_BED)==1&&level.getBlockState(bedPos).isAir()&&level.getBlockState(bedPos.north()).isAir(),items(Items.RED_BED));
        clear();p=fake("rotation",new Vec3(.5,-60,.5),GameType.CREATIVE);equip(p,GearKind.GRAB);level.setBlockAndUpdate(pos,Blocks.OAK_LOG.defaultBlockState());activate(p,Vec3.atCenterOf(pos));var part=GearServer.state(p).drag;GearServer.drag(p,new GearDragPayload(false,new Vec3(2,-1,5).normalize(),1));check("drag_R_quarter_turn",Math.abs(part.body.orientation.w-Math.sqrt(.5))<.001&&GearRules.axisAligned(part.body.orientation),part.body.orientation);
        clear();p=fake("rotationT",new Vec3(.5,-60,.5),GameType.CREATIVE);equip(p,GearKind.GRAB);level.setBlockAndUpdate(pos,Blocks.OAK_LOG.defaultBlockState());activate(p,Vec3.atCenterOf(pos));part=GearServer.state(p).drag;GearServer.drag(p,new GearDragPayload(false,new Vec3(2,-1,5).normalize(),2));check("drag_T_quarter_turn",Math.abs(part.body.orientation.w-Math.sqrt(.5))<.001&&GearRules.axisAligned(part.body.orientation),part.body.orientation);
        clear();p=fake("forcegear",CENTER.add(0,-.9,0),GameType.SURVIVAL);GearServer.spawnProtection(p);GearServer.damage(p,100,player);check("forcefield_gear_damage_immune",p.getHealth()==20,p.getHealth());((GearEffects)p).roblocraft$forceUntil(level.getGameTime());GearServer.damage(p,5,player);check("forcefield_expired_gear_damage",p.getHealth()==19,p.getHealth());
    }
    private static void paintBlocks(){
        clear();level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(true,player.server);
        for(var block:new Block[]{Blocks.STONE,Blocks.STONE_SLAB,Blocks.CHEST}){
            BlockPos pos=new BlockPos(0,-56,6);level.setBlockAndUpdate(pos,block.defaultBlockState());var p=GearServer.spawn(player,GearKind.PAINTBALL_GUN,new Vec3(-1,-55.8,6.5),new Vec3(72,0,0),0xc4281c);p.tick();var state=level.getBlockState(pos);check("paint_"+net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath(),block==Blocks.STONE?state.is(Blocks.RED_CONCRETE):state.is(block),state);clear();level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(true,player.server);
        }
    }
    private static void tick(ServerLevel current){
        if(level==null||current!=level||finished)return;ticks++;
        try{
            if(ticks==10){check("forcefield_initial_200_ticks",((GearEffects)player).roblocraft$forceUntil()-forceStart==200,true);screenshot="forcefield";}
            if(ticks==30)explosionMatrix();
            if(ticks==40)projectileMatrix();
            if(ticks==50)crater();
            if(ticks==60)tools();
            if(ticks==70)cap();
            if(ticks==80){paintBlocks();extraInteractions();}
            if(ticks==100){clear();view=2;var cow=target("cow",new Vec3(1,-59.3,4));paintCowId=cow.getId();var paint=GearServer.spawn(player,GearKind.PAINTBALL_GUN,new Vec3(-.5,-59.3,4),new Vec3(72,0,0),0xc4281c);paint.tick();}
            if(ticks==110){screenshot="cow-paint";}
            if(ticks==125){clear();view=3;equip(player,GearKind.HAMMER);level.setBlockAndUpdate(new BlockPos(0,-59,5),Blocks.STONE.defaultBlockState());}
            if(ticks==135)screenshot="selection-box";
            if(ticks==145){equip(player,GearKind.GRAB);activate(player,new Vec3(.5,-58.5,5.5));drag=GearServer.state(player).drag;GearServer.drag(player,new GearDragPayload(false,new Vec3(.5,-60,5.5).subtract(player.getEyePosition()).normalize()));}
            if(ticks==155){screenshot="drag-snap";check("drag_screenshot_grid_snapped",GearServer.state(player).snapped,drag.position());}
            if(ticks==165){GearServer.drag(player,new GearDragPayload(true,Vec3.ZERO));clear();}
            if(ticks==199)check("forcefield_before_10s",GearEffects.protectedByForceField(player),level.getGameTime()-forceStart);
            if(ticks==200)check("forcefield_expires_10s",!GearEffects.protectedByForceField(player),level.getGameTime()-forceStart);
            if(ticks==210){clear();view=0;level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(true,player.server);for(int x=-2;x<=2;x++)for(int z=4;z<=8;z++)level.setBlockAndUpdate(new BlockPos(x,-60,z),Blocks.OAK_PLANKS.defaultBlockState());RobloxExplosion.explode(level,new Vec3(.5,-60.25,6),12,1000000,player,false);}
            if(ticks==212){check("crater_debris_airborne",PhysicsParts.manager(level).parts().stream().anyMatch(p->p.getY()>-59&&p.body.linearVelocity.y>0),PhysicsParts.manager(level).parts().size());screenshot="crater-flying";}
            if(ticks==235)sword();
            if(ticks==236){check("spectator_no_passive_sword_touch",swordWitness.getHealth()==18,swordWitness.getHealth());trowelGap();}
            if(ticks==244)screenshot="trowel-before";
            if(ticks==245){var walls=PhysicsParts.manager(level).parts().stream().filter(p->p.getTags().contains("roblocraft_wall")).toList();check("trowel_never_ceiling_snap",walls.stream().filter(p->p.getX()<3).count()==12&&walls.stream().filter(p->p.getX()<3).allMatch(p->p.getY()<-56),walls.stream().map(Entity::getY).toList());check("trowel_gap_falls_awake",walls.stream().anyMatch(p->p.getX()>3&&p.getY()<-54.1&&!p.sleeping()),true);}
            if(ticks==246)RobloxExplosion.explode(level,new Vec3(.5,-58,5.5),4,500000,player,false);
            if(ticks==250)screenshot="trowel-after";
            if(ticks==260){clear();player.teleportTo(.5,-60,.5);equip(player,GearKind.SLINGSHOT);var cow=target("cow",new Vec3(.5,-58.4,30));cow.setNoGravity(true);view=4;}
            if(ticks>=320&&ticks<2520){
                int scene=ticks<920?0:ticks<1920?1:2,length=scene==1?1000:600,phase=ticks-(scene==0?320:scene==1?920:1920);// the timebomb pile of 229 blocks wakes itself for ~30s before it sleeps
                if(phase==0){clear();view=5;debrisProbe=new DebrisFlightProbe(level,player,scene);}
                if(phase==1)debrisProbe.launch();
                else if(phase>1)debrisProbe.sample();
                if(phase==8)screenshot="terrain-flight-"+scene;
                if(phase==12)screenshot="terrain-spread-"+scene;
                if(phase==length-100){player.teleportTo(.5,-53,-3.5);player.setDeltaMovement(0,0,0);}// the blast throws the player away from the pile
                if(phase==length-60)screenshot="terrain-rest-"+scene;
                if(phase==length-1)debrisProbe.finish();
            }
            if(ticks==2520&&aimDone){AutotestResults.finish("worldfx");clear();player.server.setDifficulty(Difficulty.PEACEFUL,true);finished=true;}
        }catch(Exception e){AutotestResults.fail("worldfx","exception",e);Roblocraft.LOGGER.error("[RoblocraftTest] worldfx check=exception FAIL tick={}",ticks,e);}
    }
    private static void sword(){
        clear();var p=fake("spectator",new Vec3(.5,-60,.5),GameType.SPECTATOR);spectator=p;equip(p,GearKind.SWORD);var matrix=GearServer.swordTransform(p);Vector3f center=matrix.transformPosition(new Vector3f());var mob=(LivingEntity)target("zombie",new Vec3(center.x,center.y,center.z));swordWitness=mob;GearServer.damage(mob,10,player);check("sword_zero_knockback",mob.getDeltaMovement().horizontalDistance()<.001,mob.getDeltaMovement());check("spectator_activation_denied",!activate(p,mob.position()),true);
    }
    private static void trowelGap(){
        clear();equip(player,GearKind.TROWEL);level.setBlockAndUpdate(new BlockPos(0,-56,5),Blocks.STONE.defaultBlockState());var target=new Vec3(.5,-59,5.5);check("trowel_below_ceiling_activate",activate(player,target),true);
        var floating=fake("floatingwall",new Vec3(.5,-60,.5),GameType.CREATIVE);equip(floating,GearKind.TROWEL);check("trowel_gap_activate",activate(floating,new Vec3(5,-54,6)),true);
    }
}
