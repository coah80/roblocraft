package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.admin.KohlsAdmin;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.gear.*;
import com.roblocraft.parts.PhysicsParts;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.client.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;
import java.util.function.Consumer;

public final class FlyAutotest {
    private static int ticks;
    private static boolean started,respawnChecked;
    private static volatile boolean prepared,unknownChat,recognizedChat;
    private static double previousZ,topSpeed,decayStart,climbY,descendY;
    private static Vec3 pitchedStart;
    private static UUID owner;
    public static boolean running() { return net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment() && Boolean.getBoolean("roblocraft.autotest") && "fly".equals(System.getProperty("roblocraft.autotest.scenario")); }
    public static boolean inspectionView() { return running() && (ticks>=120&&ticks<130 || ticks>=220&&ticks<225); }
    public static double forward() { return ticks>=50 && ticks<130 || ticks>=145 && ticks<185 ? 1 : 0; }
    public static boolean up() { return ticks>=36 && ticks<45 || ticks>=235 && ticks<255; }
    public static boolean down() { return ticks>=275 && ticks<295 || ticks>=310 && ticks<335; }
    private static void check(String name, boolean ok, Object value) { AutotestResults.check("fly", name, ok, value); }
    private static void server(Minecraft mc,Consumer<ServerPlayer> work) { var server=mc.getSingleplayerServer();server.execute(()->{var p=server.getPlayerList().getPlayer(owner);if(p!=null)work.accept(p);}); }
    private static void shot(Minecraft mc,String name) { Screenshot.grab(mc.gameDirectory,"fly-"+name+".png",mc.getMainRenderTarget(),m->Roblocraft.LOGGER.info("[RoblocraftTest] fly screenshot={} {}",name,m.getString())); }
    private static void relocate(Minecraft mc,double y) { server(mc,p->{p.teleportTo(.5,y,.5);p.getAbilities().flying=true;p.onUpdateAbilities();});RobloxPlayerState.INSTANCE.resetFly(); }
    public static void tick(Minecraft mc) {
        mc.options.pauseOnLostFocus=false;mc.options.hideGui=false;mc.getToasts().clear();
        if(!started) {
            started=true;owner=mc.player.getUUID();org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);
            ServerMessageEvents.CHAT_MESSAGE.register((message,p,params)->{if(message.signedContent().equals(":unknown-fly-test"))unknownChat=true;if(message.signedContent().startsWith(":fly")||message.signedContent().startsWith(":unfly")||message.signedContent().startsWith(":btools"))recognizedChat=true;});
            server(mc,p->{
                p.server.getPlayerList().op(p.getGameProfile());p.server.getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(p.getGameProfile(),4,false));p.setGameMode(GameType.CREATIVE);p.getAbilities().flying=false;p.onUpdateAbilities();p.teleportTo(.5,-60,.5);p.getInventory().clearContent();
                ((GearEffects)p).roblocraft$forceUntil(0);
                var level=p.serverLevel();level.setDayTime(6000);level.setWeatherParameters(0,6000,false,false);PhysicsParts.manager(level).clear();
                for(var e:snapshot(level))if(e!=p)e.discard();
                for(int x=-4;x<=4;x++)for(int z=-10;z<=145;z++) { level.setBlockAndUpdate(new BlockPos(x,-61,z),Blocks.BEDROCK.defaultBlockState());for(int y=-60;y<=-35;y++)level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState()); }
                prepared=true;
            });
        }
        if(!prepared)return;
        ticks++;
        if(ticks<120)RobloxCamera.INSTANCE.setView(0,0,18);
        if(ticks>=120&&ticks<130)RobloxCamera.INSTANCE.setView(0,30,18);
        if(ticks>=135&&ticks<165)RobloxCamera.INSTANCE.setView(0,60,18);
        if(ticks>=165&&ticks<225)RobloxCamera.INSTANCE.setView(0,-60,18);
        if(ticks>=225&&ticks<335)RobloxCamera.INSTANCE.setView(0,0,18);
        mc.options.keyJump.setDown(ticks==30||ticks==34||ticks==348||ticks==350||ticks==352||ticks==354);
        if(ticks==40)check("creative_double_tap_controller",mc.player.getAbilities().flying&&RobloxPlayerState.INSTANCE.flyController().active(),RobloxPlayerState.INSTANCE.flyController().active());
        if(ticks>=105&&ticks<119)topSpeed=Math.max(topSpeed,Math.abs(mc.player.getZ()-previousZ)*20);
        previousZ=mc.player.getZ();
        if(ticks==119){check("top_speed_blocks_per_second",Math.abs(topSpeed-36)<.36,topSpeed);check("platform_standing",com.roblocraft.client.avatar.AvatarClient.motion(mc.player).state()==com.roblocraft.humanoid.HumanoidController.State.PlatformStanding,com.roblocraft.client.avatar.AvatarClient.motion(mc.player));}
        if(ticks==127)shot(mc,"forward");
        if(ticks==130)relocate(mc,-20);
        if(ticks==145)pitchedStart=mc.player.position();
        if(ticks==164)checkPitchedFlight(mc,"pitched_w_descends",60);
        if(ticks==166)pitchedStart=mc.player.position();
        if(ticks==184)checkPitchedFlight(mc,"pitched_w_climbs",-60);
        if(ticks==185){decayStart=RobloxPlayerState.INSTANCE.flyController().velocity().length();}
        if(ticks==190){double ratio=RobloxPlayerState.INSTANCE.flyController().velocity().length()/decayStart;check("hover_decay_0_25s",Math.abs(ratio-Math.pow(.95,15))<.02,ratio);}
        if(ticks==222){double speed=RobloxPlayerState.INSTANCE.flyController().velocity().length();check("hover_below_one_stud_per_second",speed<1,speed);shot(mc,"hover");}
        if(ticks==225)relocate(mc,-40);
        if(ticks==235)climbY=mc.player.getY();
        if(ticks==255)check("space_climbs",mc.player.getY()>climbY+15,mc.player.getY()-climbY);
        if(ticks==260)relocate(mc,-30);
        if(ticks==275)descendY=mc.player.getY();
        if(ticks==295)check("control_descends",mc.player.getY()<descendY-15,mc.player.getY()-descendY);
        if(ticks==300)relocate(mc,-59);
        if(ticks==335)check("landing_ends_flight",!mc.player.getAbilities().flying&&!RobloxPlayerState.INSTANCE.flyController().active(),mc.player.getY());
        if(ticks==340)server(mc,p->{p.setGameMode(GameType.SURVIVAL);p.teleportTo(.5,-40,.5);});
        if(ticks==345)mc.player.connection.sendChat(":fly me");
        if(ticks==351)check("survival_double_tap_off",!mc.player.getAbilities().flying&&mc.player.getAbilities().mayfly,mc.player.getAbilities().flying);
        if(ticks==355){check("survival_chat_fly",mc.player.getAbilities().mayfly&&mc.player.getAbilities().flying&&RobloxPlayerState.INSTANCE.flyController().active(),mc.player.getAbilities().flying);server(mc,p->check("persistent_grant",p.getTags().contains(KohlsAdmin.GRANT),p.getTags()));}
        if(ticks==360){mc.player.connection.sendChat(":unfly me");server(mc,p->p.teleportTo(.5,-60,.5));}
        if(ticks==367)check("survival_chat_unfly",!mc.player.getAbilities().mayfly&&!mc.player.getAbilities().flying,mc.player.getAbilities().mayfly);
        if(ticks==370)mc.player.connection.sendChat(":unknown-fly-test");
        if(ticks==377){check("unknown_colon_chat_passes",unknownChat,unknownChat);server(mc,p->{p.server.getPlayerList().deop(p.getGameProfile());check("non_op_denied",KohlsAdmin.execute(p,"fly","me")==0&&!p.getTags().contains(KohlsAdmin.GRANT),KohlsAdmin.power(p));p.server.getPlayerList().op(p.getGameProfile());p.server.getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(p.getGameProfile(),4,false));p.getInventory().clearContent();});}
        if(ticks==382)mc.player.connection.sendChat(":btools me");
        if(ticks==390){
            check("recognized_commands_suppressed",!recognizedChat,recognizedChat);
            boolean tools=mc.player.getInventory().getItem(0).is(GearServer.ITEMS.get(GearKind.MOVE))&&mc.player.getInventory().getItem(1).is(GearServer.ITEMS.get(GearKind.CLONE))&&mc.player.getInventory().getItem(2).is(GearServer.ITEMS.get(GearKind.HAMMER));check("btools_order",tools,mc.player.getInventory().items);shot(mc,"btools");
            server(mc,p->{check("btools_no_duplicates",GearServer.giveBtools(p)==0,p.getInventory().items);p.teleportTo(.5,-60,.5);p.getInventory().selected=0;prepareMove(p);});
        }
        if(ticks==396)server(mc,p->pickupMove(p));
        if(ticks==397)server(mc,p->{var part=GearServer.state(p).drag;if(part!=null){Vec3 before=part.position();Vec3 at=new Vec3(3.5,-58.5,4.5).subtract(p.getEyePosition()).normalize();GearServer.drag(p,new GearDragPayload(false,at,0));check("move_drag_position",part.position().distanceTo(before)>.1,part.position().distanceTo(before));GearServer.drag(p,new GearDragPayload(true,at,0));check("move_release",GearServer.state(p).drag==null,true);}});
        if(ticks==405)mc.player.connection.sendCommand("roblocraft fly me");
        if(ticks==415){server(mc,p->p.serverLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_KEEPINVENTORY).set(true,p.server));check("brigadier_fly",mc.player.getAbilities().flying,mc.player.getAbilities().flying);ClientPlayNetworking.send(new com.roblocraft.ui.ResetPayload());}
        if(ticks==425){check("death_ends_flight",!mc.player.isAlive()&&!mc.player.getAbilities().flying,mc.player.getHealth());server(mc,p->check("death_removes_grant",!p.getTags().contains(KohlsAdmin.GRANT),p.getTags()));}
        if(ticks>425&&mc.player.isAlive()&&!respawnChecked){
            respawnChecked=true;
            check("respawn_no_fly",!mc.player.getAbilities().mayfly&&!mc.player.getAbilities().flying,mc.player.getAbilities().mayfly);
            server(mc,p->check("respawn_no_move",!p.getInventory().contains(new ItemStack(GearServer.ITEMS.get(GearKind.MOVE))),p.getInventory().items));
            server(mc,p->p.serverLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_KEEPINVENTORY).set(false,p.server));
            ticks=600;
        }
        if(ticks==610){AutotestResults.finish("fly");mc.stop();}
        if(ticks>750){AutotestResults.fail("fly","timeout",ticks);mc.stop();}
    }
    private static void checkPitchedFlight(Minecraft mc,String name,float pitch) {
        Vec3 delta=mc.player.position().subtract(pitchedStart),look=Vec3.directionFromRotation(pitch,0);
        double angle=Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,delta.normalize().dot(look)))));
        double speed=RobloxPlayerState.INSTANCE.flyController().velocity().length();
        check(name,delta.y()*pitch<0&&angle<1,"dy="+delta.y()+" angle_degrees="+angle+" speed_studs_per_second="+speed);
    }
    private static void prepareMove(ServerPlayer p) {
        p.serverLevel().setBlockAndUpdate(new BlockPos(0,-59,4),Blocks.STONE.defaultBlockState());
        var locked=new BlockPos(3,-59,4);for(var pos:java.util.List.of(locked,locked.above(),locked.below()))p.serverLevel().setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        Vec3 aim=Vec3.atCenterOf(locked);boolean refused=!GearServer.activate(p,new GearActivatePayload(0,aim,aim.subtract(p.getEyePosition()).normalize()));check("move_sandwich_refused",refused&&p.serverLevel().getBlockState(locked).is(Blocks.STONE),refused);
    }
    private static void pickupMove(ServerPlayer p) {
        var pos=new BlockPos(0,-59,4);var aim=Vec3.atCenterOf(pos);p.getInventory().selected=0;
        boolean moved=GearServer.activate(p,new GearActivatePayload(0,aim,aim.subtract(p.getEyePosition()).normalize()));
        check("move_block_pickup",moved&&GearServer.state(p).drag!=null&&p.serverLevel().getBlockState(pos).isAir(),moved);
    }
    private static java.util.List<net.minecraft.world.entity.Entity> snapshot(net.minecraft.server.level.ServerLevel level){var result=new java.util.ArrayList<net.minecraft.world.entity.Entity>();for(var entity:level.getAllEntities())if(entity!=null)result.add(entity);return result;}
}
