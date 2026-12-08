package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.avatar.AvatarConfig;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.fx.FxSystem;
import com.roblocraft.client.mob.MobBreakup;
import com.roblocraft.fire.Firecraft;
import com.roblocraft.fire.RobloxBurning;
import com.roblocraft.gear.*;
import com.roblocraft.parts.*;
import com.roblocraft.physics.Material;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

final class ShaderReproduction {
    private static int ticks, pendingWrites;
    private static String pending;
    private static UUID selected, mob;
    private static volatile boolean ready;
    private static DebrisFlightProbe bomb;
    private static volatile boolean benchmarkDone;
    private static final String PACK = System.getProperty("roblocraft.shaderRepro");
    private static void server(Minecraft mc, java.util.function.Consumer<net.minecraft.server.level.ServerPlayer> work) {
        UUID id = mc.player.getUUID();
        mc.getSingleplayerServer().execute(() -> work.accept(mc.getSingleplayerServer().getPlayerList().getPlayer(id)));
    }
    private static void debugSword(Minecraft mc) {
        try {
            net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.getActiveDispatcher().execute("roblox debug swordbox",
                (net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource)mc.player.connection.getSuggestionsProvider());
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException error) { Roblocraft.LOGGER.error("[ShaderRepro] debug command failed", error); }
    }
    private static void shot(String name) { pending = "shaders-" + PACK + "-" + name + ".png"; }
    static void tick(Minecraft mc) {
        if (!FabricLoader.getInstance().isDevelopmentEnvironment() || !Boolean.getBoolean("roblocraft.autotest")) return;
        ticks++;
        mc.options.pauseOnLostFocus = false;
        mc.options.hideGui = false;
        mc.getToasts().clear();
        mc.gui.getChat().clearMessages(true);
        com.roblocraft.client.ui.CoreGui.MESSAGES.clear();
        if (ticks == 1) {
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);
            mc.options.fov().set(70);
            mc.options.framerateLimit().set(120);
            com.roblocraft.client.ui.UiConfig.graphicsAutomatic=false;
            com.roblocraft.client.ui.UiConfig.followCamera=false;

            HudRenderCallback.EVENT.register((graphics, tickCounter) -> {
                if (pending == null) return;
                String filename = pending;
                pending = null;
                pendingWrites++;
                Screenshot.grab(mc.gameDirectory,filename,mc.getMainRenderTarget(),message -> mc.execute(() -> {
                    pendingWrites--;
                    Roblocraft.LOGGER.info("[ShaderRepro] screenshot={} {}",filename,message.getString());
                }));
                Roblocraft.LOGGER.info("[ShaderRepro] pack={} tick={} particles={} layers={} mobPieces={} pick={} at={}",PACK,ticks,FxSystem.count(),FxSystem.counts(),MobBreakup.count(),mc.hitResult==null?null:mc.hitResult.getType(),mc.hitResult==null?null:mc.hitResult.getLocation());
            });
            server(mc,p -> {
                var level=p.serverLevel();
                p.server.setDifficulty(net.minecraft.world.Difficulty.EASY,true);
                p.setGameMode(GameType.CREATIVE);
                p.teleportTo(.5,-60,.5);
                p.getInventory().clearContent();
                p.getInventory().setItem(0,new ItemStack(Items.DIAMOND_PICKAXE));
                p.getInventory().setItem(1,new ItemStack(com.roblocraft.f3x.F3xServer.ITEM));
                p.getInventory().setItem(2,new ItemStack(GearServer.ITEMS.get(GearKind.SWORD)));
                p.getInventory().setItem(3,new ItemStack(GearServer.ITEMS.get(GearKind.HAMMER)));
                p.getInventory().selected=0;
                ((com.roblocraft.EquipState)p).robloxUnequipped(false);
                PhysicsParts.manager(level).clear();
                var entities=new ArrayList<net.minecraft.world.entity.Entity>();
                level.getAllEntities().forEach(entities::add);
                for(var entity:entities)if(entity!=p)entity.discard();
                for(var rule:List.of(GameRules.RULE_DAYLIGHT,GameRules.RULE_WEATHER_CYCLE,GameRules.RULE_DOMOBSPAWNING,GameRules.RULE_DOFIRETICK))level.getGameRules().getRule(rule).set(false,p.server);
                level.setDayTime(6000);level.setWeatherParameters(0,6000,false,false);
                for(int x=-16;x<=16;x++)for(int z=-16;z<=24;z++) {
                    for(int y=-64;y<-61;y++)level.setBlockAndUpdate(new BlockPos(x,y,z),y==-64?Blocks.BEDROCK.defaultBlockState():Blocks.DIRT.defaultBlockState());
                    level.setBlockAndUpdate(new BlockPos(x,-61,z),Blocks.GRASS_BLOCK.defaultBlockState());
                    for(int y=-60;y<-48;y++)level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());
                }
                ((GearEffects)p).roblocraft$forceUntil(level.getGameTime());
                for(int i=0;i<5;i++) {
                    Material material=new Material[]{Material.Plastic,Material.WoodPlanks,Material.DiamondPlate,Material.Marble,Material.Glass}[i];
                    var part=PhysicsParts.spawnBox(level,new Vec3(-4+i*2,-59.4,4),new Vector3f(1.3f,1.2f,1.3f),new Quaternionf().rotationY(.25f),Vec3.ZERO,Vec3.ZERO,material,new int[]{0x04afec,0xd3be96,0xa3a2a5,0xf2f3f3,0x9019ff}[i],1200,true);
                    part.anchored=true;part.body.anchored=true;part.syncBody();
                    if(i==0){selected=part.getUUID();CompoundTag building=new CompoundTag(),surfaces=new CompoundTag();surfaces.putString("0","Studs");surfaces.putString("2","Inlets");surfaces.putString("4","Weld");building.put("Surfaces",surfaces);part.setBuilding(building);}
                    if(i==4)part.setTransparency(.4f);
                }
                for(int i=0;i<2;i++) {
                    var part=PhysicsParts.spawnBox(level,new Vec3(-2+i*4,-59.2,7),new Vector3f(1),new Quaternionf().rotationXYZ(.2f,.4f,.1f),Vec3.ZERO,Vec3.ZERO,Material.Rock,0xffffff,1200,true);
                    part.configure(part.size(),part.rotation(),Material.Rock,0xffffff,i==0?Blocks.GRASS_BLOCK.defaultBlockState():Blocks.STONE.defaultBlockState(),1200,true);
                    part.anchored=true;part.body.anchored=true;part.syncBody();
                }
                var neon=PhysicsParts.spawnBox(level,new Vec3(-6,-59.4,4),new Vector3f(1.1f),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.Neon,0x00ffff,1200,true);neon.anchored=true;neon.body.anchored=true;neon.syncBody();
                var wedge=PhysicsParts.spawnBox(level,new Vec3(6,-59.4,4),new Vector3f(1.2f),new Quaternionf().rotationY(.4f),Vec3.ZERO,Vec3.ZERO,Material.Plastic,0x34bc68,1200,true);wedge.anchored=true;wedge.body.anchored=true;CompoundTag building=new CompoundTag(),mesh=new CompoundTag();mesh.putString("Kind","Wedge");building.put("Mesh",mesh);wedge.setBuilding(building);wedge.syncBody();
                var zombie=EntityType.ZOMBIE.create(level);zombie.setPos(3,-60,1);zombie.setNoAi(true);zombie.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.LEATHER_HELMET));zombie.setCustomName(Component.literal("Shader witness"));zombie.setCustomNameVisible(true);zombie.setHealth(10);level.addFreshEntity(zombie);mob=zombie.getUUID();
                level.setBlockAndUpdate(new BlockPos(-4,-60,0),Firecraft.CAMPFIRE.defaultBlockState());
                level.setBlockAndUpdate(new BlockPos(-3,-60,1),Firecraft.FIRE.defaultBlockState());
                var item=new ItemEntity(level,-2,-59,0,new ItemStack(Items.DIAMOND));item.setNoGravity(true);item.setInvulnerable(true);item.setDeltaMovement(Vec3.ZERO);item.setRemainingFireTicks(600);((RobloxBurning)item).roblocraft$burning(true);level.addFreshEntity(item);
                ready=true;
            });
        }
        if(!ready)return;
        RobloxPlayerState.INSTANCE.getController().setYaw(Math.PI);
        RobloxCamera.INSTANCE.setView(0,12,28);
        if(ticks==50){
            try {
                Class<?> api=Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                Object iris=api.getMethod("getInstance").invoke(null);
                Roblocraft.LOGGER.info("[ShaderRepro] requested={} shaderPackInUse={}",PACK,api.getMethod("isShaderPackInUse").invoke(iris));
            } catch(ReflectiveOperationException error) {Roblocraft.LOGGER.error("[ShaderRepro] Iris API unavailable",error);}
            Roblocraft.LOGGER.info("[ShaderRepro] Iris config={} Sodium installed={}",PACK,FabricLoader.getInstance().isModLoaded("sodium"));shot("scene");}
        if(ticks==55){mc.player.getInventory().selected=1;server(mc,p->p.getInventory().selected=1);}
        if(ticks==64){for(var entity:mc.level.entitiesForRendering())if(entity.getUUID().equals(selected))F3xClient.select(new EntityHitResult(entity),false,false);}
        if(ticks==70)shot("f3x-handles");
        if(ticks==75){mc.player.getInventory().selected=3;server(mc,p->p.getInventory().selected=3);}
        if(ticks>=80&&ticks<=85)RobloxAutotest.pickAt(mc,new Vec3(-4,-59.4,4));
        if(ticks==84)shot("selection-cursor");
        if(ticks==90){mc.player.getInventory().selected=2;server(mc,p->p.getInventory().selected=2);debugSword(mc);}
        if(ticks==96)shot("swordbox");
        if(ticks==100){debugSword(mc);mc.player.getInventory().selected=0;server(mc,p->p.getInventory().selected=0);}
        if(ticks==110)FxSystem.explosion(new ExplosionPayload(new Vec3(.5,-58.5,2),1.44f));
        if(ticks==111)shot("explosion-flash");
        if(ticks==116)shot("explosion-core");
        if(ticks==132)shot("explosion-smoke");
        if(ticks==145)server(mc,GearServer::spawnProtection);
        if(ticks==180)shot("forcefield-fire");
        if(ticks==190)server(mc,p->{var zombie=(Zombie)p.serverLevel().getEntity(mob);zombie.hurt(p.damageSources().genericKill(),Float.MAX_VALUE);});
        if(ticks==198)shot("mob-breakup");
        if(ticks==200){FxSystem.clear();server(mc,p->((GearEffects)p).roblocraft$forceUntil(p.level().getGameTime()));}
        if(ticks>=200&&ticks<=207){RobloxPlayerState.INSTANCE.getController().setYaw(Math.PI/2);RobloxCamera.INSTANCE.setView(90,55,.5);}
        if(ticks==207)shot("first-person-shadow");
        if(ticks==211) { mc.player.getInventory().selected=0;RobloxCamera.INSTANCE.setView(0,0,.5); }
        if(ticks>=211&&ticks<=219){RobloxPlayerState.INSTANCE.getController().setYaw(0);RobloxCamera.INSTANCE.setView(0,0,.5);}
        if(ticks==218)shot("first-person");
        if(ticks==220){FxSystem.clear();server(mc,p->{((GearEffects)p).roblocraft$forceUntil(p.level().getGameTime());p.serverLevel().setBlockAndUpdate(new BlockPos(-4,-60,0),Blocks.AIR.defaultBlockState());p.serverLevel().setBlockAndUpdate(new BlockPos(-3,-60,1),Blocks.AIR.defaultBlockState());for(var entity:p.serverLevel().getAllEntities())if(entity instanceof ItemEntity)entity.discard();});}

        if(ticks==225){RobloxCamera.INSTANCE.setView(90,10,12);shot("avatar-day-shadow");}
        if(ticks==226){mc.player.getInventory().selected=1;server(mc,p->p.getInventory().selected=1);for(var entity:mc.level.entitiesForRendering())if(entity.getUUID().equals(selected))F3xClient.select(new EntityHitResult(entity),false,false);}
        if(ticks>=226&&ticks<=229)RobloxCamera.INSTANCE.setView(90,10,12);
        if(ticks==229)shot("f3x-handles-clear");
        if(ticks==230){mc.player.getInventory().selected=0;server(mc,p->p.getInventory().selected=0);}
        if(ticks==230)server(mc,p->{p.serverLevel().setDayTime(18000);p.serverLevel().setBlockAndUpdate(new BlockPos(-1,-60,0),Blocks.TORCH.defaultBlockState());});
        if(ticks>=230&&ticks<=270)RobloxCamera.INSTANCE.setView(145,10,16);
        if(ticks==260)shot("avatar-night-torch");
        boolean benchmark=(PACK.equals("off")||PACK.equals("complementary"))&&!Boolean.getBoolean("roblocraft.shaderCaptureOnly");
        if(benchmark&&ticks==275){
            FxSystem.clear();server(mc,p->{var level=p.serverLevel();PhysicsParts.manager(level).clear();var remove=new ArrayList<net.minecraft.world.entity.Entity>();level.getAllEntities().forEach(remove::add);for(var entity:remove)if(entity!=p)entity.discard();((GearEffects)p).roblocraft$forceUntil(level.getGameTime());level.setDayTime(6000);bomb=new DebrisFlightProbe(level,p,1);});
        }
        if(benchmark&&ticks>=275)RobloxCamera.INSTANCE.setView(0,20,45);
        if(benchmark&&ticks==310)server(mc,p->bomb.launch());
        if(benchmark&&ticks>310&&ticks<=910)server(mc,p->bomb.sample());
        if(benchmark&&ticks==911)server(mc,p->{bomb.benchmark();PhysicsParts.manager(p.serverLevel()).clear();bomb=new DebrisFlightProbe(p.serverLevel(),p,1);});
        if(benchmark&&ticks==950)server(mc,p->bomb.launch());
        if(benchmark&&ticks>950&&ticks<=1550)server(mc,p->bomb.sample());
        if(benchmark&&ticks==1551)server(mc,p->{bomb.benchmark();benchmarkDone=true;});
        if(ticks>=275&&(!benchmark||benchmarkDone)&&pendingWrites==0&&pending==null){Roblocraft.LOGGER.info("[ShaderRepro] complete pack={}",PACK);mc.stop();}
    }
}
