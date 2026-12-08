package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.avatar.*;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.client.camera.RobloxCamera;
import net.minecraft.client.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;

public final class AvatarAutotest {
    private static final boolean CAPTURE_ONLY=Boolean.getBoolean("roblocraft.autotest.firstPersonCaptureOnly");
    private static long shaderCaptureReady;
    private static int ticks;
    private static boolean prepared;
    private static long died;
    private static boolean respawned;
    private static AvatarSoundProbe sounds;
    public static float forward(){return ticks>=70&&ticks<100 || ticks>=300&&ticks<305 || ticks>=505&&ticks<530?1:0;}
    public static boolean jump(){return ticks==120 || ticks==303;}
    private static void server(Minecraft mc,Consumer<ServerPlayer> action) {
        var server=mc.getSingleplayerServer();var id=mc.player.getUUID();server.execute(()->{var p=server.getPlayerList().getPlayer(id);if(p!=null)action.accept(p);});
    }
    private static void shot(Minecraft mc,String name) {
        if(CAPTURE_ONLY&&!name.contains("complementary"))return;
        Screenshot.grab(mc.gameDirectory,"avatar-"+name+".png",mc.getMainRenderTarget(),message->Roblocraft.LOGGER.info("[RoblocraftTest] avatar screenshot={} {}",name,message.getString()));
    }
    public static void tick(Minecraft mc) {
        if(System.nanoTime()<shaderCaptureReady)return;
        if(!prepared) {
            prepared=true;savedRig=AvatarConfig.r15;UsernameClient.setRig(false);sounds=new AvatarSoundProbe();mc.options.hideGui=true;mc.options.fov().set(70);mc.options.entityShadows().set(true);
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);
            server(mc,p->{
                var level=p.serverLevel();p.setGameMode(GameType.SURVIVAL);p.setHealth(20);level.setDayTime(8000);level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,p.server);
                p.server.setDifficulty(Difficulty.EASY,true);
                for(var e:snapshot(level))if(e.getType()==EntityType.COW||e.getType()==EntityType.ZOMBIE||e instanceof com.roblocraft.parts.PhysicsPartEntity)e.discard();
                for(int x=-12;x<=12;x++)for(int z=-12;z<=22;z++){
                    level.setBlockAndUpdate(new BlockPos(x,-61,z),Blocks.GRASS_BLOCK.defaultBlockState());
                    for(int y=-60;y<=-50;y++)level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());
                }
                p.teleportTo(.5,-60,.5);p.setYRot(0);p.setXRot(0);p.getInventory().clearContent();
                var cow=EntityType.COW.create(level);cow.moveTo(-3,-60,3,180,0);cow.setNoAi(true);level.addFreshEntity(cow);
                var zombie=EntityType.ZOMBIE.create(level);zombie.moveTo(3,-60,3,180,0);zombie.setNoAi(true);zombie.setInvulnerable(true);zombie.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.LEATHER_HELMET));level.addFreshEntity(zombie);
                p.setRespawnPosition(level.dimension(),new BlockPos(0,-60,0),0,true,false);
            });
            Roblocraft.LOGGER.info("[RoblocraftTest] avatar prepared classic=0 cow/zombie vanilla NoAI difficulty=easy");
        }
        ticks++;
        if(ticks==30)RobloxCamera.INSTANCE.setView(180,6,16);
        if(ticks==55)shot(mc,"front-idle");
        if(ticks==56)VertexLighting.debugNormals=true;
        if(ticks==58)shot(mc,"normals-front");
        if(ticks==60)RobloxCamera.INSTANCE.setView(210,6,16);
        if(ticks==63)shot(mc,"normals-orbit");
        if(ticks==64)VertexLighting.debugNormals=false;
        if(ticks==65)RobloxCamera.INSTANCE.setView(90,8,16);
        if(ticks==85)shot(mc,"side-walk");
        if(ticks==105)RobloxCamera.INSTANCE.setView(180,5,16);
        if(ticks==125)shot(mc,"mid-jump");
        if(ticks==145)server(mc,p->p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.DIAMOND_PICKAXE)));
        if(ticks==165)shot(mc,"holding-pickaxe");
        if(ticks==166)RobloxCamera.INSTANCE.setView(90,5,12);
        if(ticks==172)shot(mc,"holding-pickaxe-side");
        if(ticks==175)RobloxCamera.INSTANCE.setView(165,5,3.2);
        if(ticks==190)shot(mc,"close-fade");
        if(ticks==200)RobloxCamera.INSTANCE.setView(0,0,.5);
        if(ticks==207)shot(mc,"first-person-off-pickaxe");
        if(ticks==208)server(mc,p->p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(com.roblocraft.gear.GearServer.ITEMS.get(com.roblocraft.gear.GearKind.SWORD))));
        if(ticks==215){if(!CAPTURE_ONLY)FirstPersonArmProbe.verify(mc);shot(mc,"first-person-off-sword");}
        if(ticks==216&&Boolean.getBoolean("roblocraft.autotest.firstPersonShaderMatrix")){firstPersonShaders(true);shaderCaptureReady=System.nanoTime()+3_000_000_000L;server(mc,p->p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.DIAMOND_PICKAXE)));}
        if(ticks==220&&Boolean.getBoolean("roblocraft.autotest.firstPersonShaderMatrix"))shot(mc,"first-person-complementary-pickaxe");
        if(ticks==221&&Boolean.getBoolean("roblocraft.autotest.firstPersonShaderMatrix"))server(mc,p->p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(com.roblocraft.gear.GearServer.ITEMS.get(com.roblocraft.gear.GearKind.SWORD))));
        if(ticks==224&&Boolean.getBoolean("roblocraft.autotest.firstPersonShaderMatrix"))shot(mc,"first-person-complementary-sword");
        if(ticks==225){if(Boolean.getBoolean("roblocraft.autotest.firstPersonShaderMatrix"))firstPersonShaders(false);RobloxCamera.INSTANCE.setView(180,6,16);server(mc,p->p.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY));}
        if(ticks==225&&CAPTURE_ONLY){AutotestResults.finish("avatar");mc.stop();return;}
        if(ticks==240)mc.player.connection.sendCommand("e wave");
        if(ticks==253)shot(mc,"emote-wave");
        if(ticks==275)server(mc,p->p.serverLevel().setDayTime(18000));
        if(ticks==295)shot(mc,"night");
        if(ticks==300) { mc.level.setDayTime(8000); server(mc,p->p.serverLevel().setDayTime(8000)); RobloxCamera.INSTANCE.setView(180,15,20); }
        if(ticks==305) {
            server(mc,p->{p.serverLevel().setDayTime(8000);p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4),"kill @s");});
            Roblocraft.LOGGER.info("[RoblocraftTest] avatar kill requested");
        }
        if(!mc.player.isAlive()&&died==0){died=System.nanoTime();}
        if(died!=0&&!respawned) {
            double delay=(System.nanoTime()-died)/1e9;
            if(delay>=.3&&!early){early=true;shot(mc,"death-0.3s");server(mc,p->{p.connection.handleClientCommand(new net.minecraft.network.protocol.game.ServerboundClientCommandPacket(net.minecraft.network.protocol.game.ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));AutotestResults.check("avatar","early_respawn_rejected"+rigSuffix(),!p.isAlive(),p.isAlive());});}
            if(delay>=2&&!late){late=true;shot(mc,"death-2s");server(mc,p->{int count=0;for(var e:p.serverLevel().getAllEntities())if(e instanceof com.roblocraft.parts.PhysicsPartEntity part && part.avatarPart()>=0){count++;Roblocraft.LOGGER.info("[RoblocraftTest] avatar death part={} position={} rotation={} lifetime={}",part.avatarPart(),part.position(),part.rotation(),part.lifetime);}AutotestResults.check("avatar",AvatarConfig.r15?"death_pieces_fifteen_r15":"death_pieces_six",count==(AvatarConfig.r15?15:6),count);});}
            if(mc.player.isAlive()) {
                respawned=true;AutotestResults.check("avatar","auto_respawn_window"+rigSuffix(),delay>=4.9&&delay<8,delay);
                RobloxCamera.INSTANCE.setView(180,6,16);
            }
        }
        if(ticks==430)shot(mc,"respawn");
        if(ticks==432)
        if(ticks==438)shot(mc,"classic");
        if(ticks==440){
            posePlayer=new PoseWitness(mc.level,new com.mojang.authlib.GameProfile(java.util.UUID.fromString("77777777-0000-0000-0000-000000000001"),"PoseWitness"));posePlayer.setId(-77777);posePlayer.setPos(2,-60,1);posePlayer.xo=2;posePlayer.yo=-60;posePlayer.zo=1;posePlayer.yBodyRot=180;mc.level.addEntity(posePlayer);
            RobloxCamera.INSTANCE.setView(180,12,24);
        }
        if(ticks==445){var bed=new BlockPos(2,-60,1);mc.level.setBlock(bed,Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING,net.minecraft.core.Direction.SOUTH).setValue(net.minecraft.world.level.block.BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD),3);mc.level.setBlock(bed.north(),Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING,net.minecraft.core.Direction.SOUTH),3);posePlayer.startSleeping(bed);}
        if(ticks==450){poseCheck("sleep_horizontal",posePlayer);shot(mc,"bed");}
        if(ticks==455){posePlayer.stopSleeping();posePlayer.setPose(Pose.STANDING);posePlayer.startFallFlying();posePlayer.setDeltaMovement(0,-.1,-.5);}
        if(ticks==460){poseCheck("elytra_horizontal",posePlayer);shot(mc,"elytra");}
        if(ticks==465){posePlayer.stopFallFlying();posePlayer.setPose(Pose.SWIMMING);}
        if(ticks==470){poseCheck("swim_horizontal",posePlayer);shot(mc,"swimming");}
        if(ticks==475){RobloxCamera.INSTANCE.setView(180,12,12);posePlayer.setPose(Pose.STANDING);posePlayer.setDeltaMovement(0,0,0);server(mc,p->{p.teleportTo(.5,-60,.5);p.getInventory().clearContent();p.serverLevel().setBlockAndUpdate(new BlockPos(0,-60,2),Blocks.STONE.defaultBlockState());});}
        if(ticks>=476&&ticks<=484){RobloxAutotest.pickAt(mc,new net.minecraft.world.phys.Vec3(.5,-59.001,2.5));org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(),mc.mouseHandler.xpos(),mc.mouseHandler.ypos());mc.options.keyAttack.setDown(ticks>=478);if(ticks==478)((com.roblocraft.mixin.client.MouseAccess)mc.mouseHandler).robloxPress(mc.getWindow().getWindow(),0,org.lwjgl.glfw.GLFW.GLFW_PRESS,0);}
        if(ticks==484){var arm=AvatarClient.poses(mc.player,1)[2];AutotestResults.check("avatar","vanilla_mining_swing_arm",mc.gameMode.isDestroying()&&mc.player.swinging&&Math.abs(arm.m12())>.1,"breaking="+mc.gameMode.isDestroying()+" swinging="+mc.player.swinging+" hand="+mc.player.getMainHandItem()+" use="+mc.player.isUsingItem()+" mode="+mc.gameMode.getPlayerMode()+" attack="+mc.options.keyAttack.isDown()+" active="+RobloxCamera.INSTANCE.active()+" hit="+mc.hitResult.getType()+":"+(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult bh?bh.getBlockPos():mc.hitResult.getLocation())+" pos="+mc.player.position()+" state="+mc.level.getBlockState(new BlockPos(0,-60,2))+" focused="+mc.isWindowActive()+" arm="+arm);shot(mc,"mining-swing");}
        if(ticks==485){((com.roblocraft.mixin.client.MouseAccess)mc.mouseHandler).robloxPress(mc.getWindow().getWindow(),0,org.lwjgl.glfw.GLFW.GLFW_RELEASE,0);mc.options.keyAttack.setDown(false);mc.gameMode.stopDestroyBlock();}
        if(ticks==485){posePlayer.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));((PoseWitness)posePlayer).use(net.minecraft.world.InteractionHand.MAIN_HAND);}
        if(ticks==490){var pose=AvatarClient.poses(posePlayer,1);AutotestResults.check("avatar","bow_both_arms_forward",Math.abs(pose[2].m12())>.8&&Math.abs(pose[3].m12())>.8,pose[2]);shot(mc,"bow-aim");}
        if(ticks==495){posePlayer.stopUsingItem();posePlayer.discard();}
        if(ticks==500)server(mc,p->{for(int x=4;x<=7;x++)for(int z=-1;z<=16;z++)for(int y=-60;y<=-57;y++)p.serverLevel().setBlockAndUpdate(new BlockPos(x,y,z),Blocks.WATER.defaultBlockState());p.teleportTo(5.5,-59,.5);p.setYRot(0);});
        if(ticks==505){mc.options.keyUp.setDown(true);mc.options.keySprint.setDown(true);RobloxCamera.INSTANCE.setView(0,0,12);}
        if(ticks==525){AutotestResults.check("avatar","sprint_in_water_is_humanoid_swimming",!mc.player.isSwimming()&&mc.player.getPose()!=Pose.SWIMMING&&RobloxPlayerState.INSTANCE.getController().getState()==com.roblocraft.humanoid.HumanoidController.State.Swimming&&mc.player.getDeltaMovement().horizontalDistanceSqr()>.00001,mc.player.getPose()+" state="+RobloxPlayerState.INSTANCE.getController().getState()+" velocity="+mc.player.getDeltaMovement());shot(mc,"sprint-swim");}
        if(ticks==530){mc.options.keyUp.setDown(false);mc.options.keySprint.setDown(false);}
        if(ticks==540) {
            if(!respawned)AutotestResults.fail("avatar","respawn_watchdog",ticks);sounds.verify();
            // Second pass on the R15 rig: default R15 body, hitbox, bow pose and death breakup.
            UsernameClient.setRig(true);died=0;respawned=false;early=false;late=false;
            server(mc,p->{p.setHealth(20);p.teleportTo(.5,-60,.5);p.setYRot(0);p.getInventory().clearContent();});
            RobloxCamera.INSTANCE.setView(180,6,12);
        }
        if(ticks>540)r15Pass(mc);
    }
    private static String rigSuffix(){return AvatarConfig.r15?"_r15":"";}
    private static boolean savedRig;
    private static void r15Pass(Minecraft mc) {
        int t=ticks-540;
        if(t==15){var definition=AvatarClient.definition(mc.player);AutotestResults.check("avatar","r15_default_rig_has_fifteen_parts",definition.isR15()&&definition.parts().size()==15&&AvatarClient.r15(mc.player),definition.parts().size());}
        if(t==25)shot(mc,"r15-classic");
        if(t==30){
            float expected=R15Rig.DEFAULT.height*.36f;
            AutotestResults.check("avatar","r15_hitbox_scaled_to_rig_height",Math.abs(mc.player.getBbHeight()-expected)<.01f,mc.player.getBbHeight()+" expected "+expected);
        }
        if(t==40){
            posePlayer=new PoseWitness(mc.level,new com.mojang.authlib.GameProfile(java.util.UUID.fromString("77777777-0000-0000-0000-000000000002"),"PoseWitnessR15"));posePlayer.setId(-77778);posePlayer.setPos(2,-60,1);posePlayer.xo=2;posePlayer.yo=-60;posePlayer.zo=1;posePlayer.yBodyRot=180;mc.level.addEntity(posePlayer);
            com.roblocraft.client.roblox.UsernameClient.receive(new com.roblocraft.roblox.UsernamePayload(posePlayer.getUUID(),"",0,1,5f));
            RobloxCamera.INSTANCE.setView(180,12,24);
        }
        if(t==48){posePlayer.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));((PoseWitness)posePlayer).use(net.minecraft.world.InteractionHand.MAIN_HAND);}
        if(t==55){var pose=AvatarClient.poses15(posePlayer,1);AutotestResults.check("avatar","r15_bow_both_arms_forward",Math.abs(pose[R15Rig.RIGHT_UPPER_ARM].m12())>.8&&Math.abs(pose[R15Rig.LEFT_UPPER_ARM].m12())>.8,pose[R15Rig.RIGHT_UPPER_ARM]);shot(mc,"r15-bow-aim");}
        if(t==58){posePlayer.stopUsingItem();posePlayer.discard();RobloxCamera.INSTANCE.setView(180,15,20);}
        if(t==65)server(mc,p->p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4),"kill @s"));
        if(t==300){AutotestResults.check("avatar","r15_player_respawned_after_breakup",respawned&&mc.player.isAlive(),respawned);}
        if(t==305){AvatarConfig.rig(savedRig);AutotestResults.finish("avatar");mc.options.hideGui=false;server(mc,p->{p.serverLevel().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true,p.server);p.server.setDifficulty(Difficulty.PEACEFUL,true);});mc.stop();}
    }
    private static void firstPersonShaders(boolean enabled) {
        try {
            var iris=Class.forName("net.irisshaders.iris.Iris");var config=iris.getMethod("getIrisConfig").invoke(null);
            config.getClass().getMethod("setShaderPackName",String.class).invoke(config,"ComplementaryReimagined_r5.9.3.zip");
            config.getClass().getMethod("setShadersEnabled",boolean.class).invoke(config,enabled);
            config.getClass().getMethod("save").invoke(config);
            iris.getMethod("reload").invoke(null);
            var api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");var instance=api.getMethod("getInstance").invoke(null);
            boolean active=(boolean)api.getMethod("isShaderPackInUse").invoke(instance);
            AutotestResults.check("avatar","first_person_shader_"+(enabled?"enabled":"disabled"),active==enabled,active);
            Roblocraft.LOGGER.info("[RoblocraftTest] first-person capture Complementary enabled={}",enabled);
        }catch(ReflectiveOperationException e){AutotestResults.fail("avatar","first_person_shader_capture",e);}
    }
    private static void poseCheck(String name,net.minecraft.client.player.AbstractClientPlayer p){var root=VanillaAvatarPose.root(p,1);var up=root.transformDirection(new org.joml.Vector3f(0,1,0));AutotestResults.check("avatar",name,Math.abs(up.y)<.3&&Math.hypot(up.x,up.z)>.95,up);}
    private static final class PoseWitness extends net.minecraft.client.player.RemotePlayer {
        PoseWitness(net.minecraft.client.multiplayer.ClientLevel level,com.mojang.authlib.GameProfile profile){super(level,profile);}
        void use(net.minecraft.world.InteractionHand hand){setLivingEntityFlag(2,hand==net.minecraft.world.InteractionHand.OFF_HAND);setLivingEntityFlag(1,true);}
    }
    private static boolean early,late;
    private static net.minecraft.client.player.RemotePlayer posePlayer;
    private static java.util.List<net.minecraft.world.entity.Entity> snapshot(net.minecraft.server.level.ServerLevel level){var result=new java.util.ArrayList<net.minecraft.world.entity.Entity>();for(var entity:level.getAllEntities())if(entity!=null)result.add(entity);return result;}
}
