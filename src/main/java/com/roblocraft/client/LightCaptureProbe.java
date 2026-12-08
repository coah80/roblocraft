package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.avatar.AvatarConfig;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.gear.*;
import com.roblocraft.parts.PhysicsParts;
import com.roblocraft.physics.Material;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Evidence capture for the Roblox lighting port (not a test). Walks packs x environments x shots in one client run and writes the PNGs to LC_EVIDENCE/LC_OUT.
 * Launch: ./gradlew runClient -Pautotest -PautotestScenario=lightcapture
 * Environment: LC_PACKS (off,complementary,photon,solas), LC_ENVS (noon,sunset,night,cave,water), LC_SHOTS (overview,avatar,parts,gear), LC_RIG (r6|r15), LC_USER (Roblox name for r15), LC_OUT (subfolder).
 */
final class LightCaptureProbe {
    private static final String[] ALL_PACKS={"off","complementary","photon","solas"};
    private static final java.util.Map<String,String> FILES=java.util.Map.of("complementary","ComplementaryReimagined_r5.9.3.zip","photon","photon_v1.3b.zip","solas","Solas Shader V3.7b.zip");
    private static final List<String> PACKS=list("LC_PACKS","off,complementary,photon,solas"),ENVS=list("LC_ENVS","noon,sunset,night,cave,water"),SHOTS=list("LC_SHOTS","scene,avatar,parts,gear,swatch");
    private static final boolean R15="r15".equals(System.getenv().getOrDefault("LC_RIG","r6"));
    private static final String USER=R15?"FixtureR15":"FixtureUser",OTHER=R15?"FixtureUser":"FixtureR15";
    private static final Path OUT=Path.of(System.getenv().getOrDefault("LC_EVIDENCE","evidence/roblox-lighting"),System.getenv().getOrDefault("LC_OUT","captures"));
    private static final int WAIT_PACK=Integer.getInteger("roblocraft.lc.packWait",160),WAIT_ENV=Integer.getInteger("roblocraft.lc.envWait",70),WAIT_SHOT=Integer.getInteger("roblocraft.lc.shotWait",24);
    private static com.roblocraft.roblox.AvatarFixture fixture;
    private static java.nio.file.Path temporary;
    private static net.minecraft.client.player.RemotePlayer other;
    private static final double[] OTHER_OFFSET={-2.6,1.0};
    private enum Phase { WORLD, LOAD, PACK, ENV, SHOT, DONE }
    private static Phase phase=Phase.WORLD;
    private static int ticks,phaseTicks,pending,packIndex,envIndex,shotIndex;
    private static boolean savedRig;
    private static String savedUsername;
    private static boolean savedNight,savedBlend;
    private static List<String> list(String name,String fallback){return List.of(System.getenv().getOrDefault(name,fallback).split(","));}
    private static void server(Minecraft mc,Consumer<ServerPlayer> action){var server=mc.getSingleplayerServer();var id=mc.player.getUUID();server.execute(()->{var p=server.getPlayerList().getPlayer(id);if(p!=null)action.accept(p);});}
    private static void advance(Phase next){phase=next;phaseTicks=0;Roblocraft.LOGGER.info("[LightCapture] phase={} pack={} env={} shot={}",next,packIndex<PACKS.size()?PACKS.get(packIndex):"-",envIndex<ENVS.size()?ENVS.get(envIndex):"-",shotIndex<SHOTS.size()?SHOTS.get(shotIndex):"-");}
    private static void shaders(String pack){
        try{
            var iris=Class.forName("net.irisshaders.iris.Iris");var config=iris.getMethod("getIrisConfig").invoke(null);
            boolean on=!pack.equals("off");
            if(on)config.getClass().getMethod("setShaderPackName",String.class).invoke(config,FILES.get(pack));
            config.getClass().getMethod("setShadersEnabled",boolean.class).invoke(config,on);
            config.getClass().getMethod("save").invoke(config);
            iris.getMethod("reload").invoke(null);
        }catch(ReflectiveOperationException e){Roblocraft.LOGGER.error("[LightCapture] Iris unavailable",e);}
    }
    private static void shot(Minecraft mc,String name){
        pending++;
        String file=PACKS.get(packIndex)+"__"+ENVS.get(envIndex)+"__"+name+".png";
        var image=Screenshot.takeScreenshot(mc.getMainRenderTarget());
        if(name.equals("swatch"))measure(mc,image);
        if(name.equals("scene"))pairs(mc,image);
        Path path=OUT.resolve(R15?"r15":"r6").resolve(file);
        Util.ioPool().execute(()->{try{Files.createDirectories(path.getParent());image.writeToFile(path);}catch(IOException e){Roblocraft.LOGGER.error("[LightCapture] could not write {}",path,e);}finally{image.close();mc.execute(()->pending--);}});
        Roblocraft.LOGGER.info("[LightCapture] shot {} inUse={}",file,com.roblocraft.client.avatar.VertexLighting.shaderPackInUse());
    }
    private static final double SWATCH_YAW=Math.toRadians(215);
    /** The reference cube: a 1 block SmoothPlastic cube of albedo 0.5 grey, right of the avatar from the swatch camera. */
    private static Vec3 swatch(int cx){double dx=-Math.sin(SWATCH_YAW),dz=Math.cos(SWATCH_YAW);return new Vec3(cx+.5-dz*1.9-dx*.6,-59.5,.5+dx*1.9-dz*.6);}
    private static final StringBuilder CSV=new StringBuilder("pack,env,face,pixelX,pixelY,measuredR,measuredG,measuredB,expectedR,expectedG,expectedB,camX,camY,camZ,faceX,faceY,faceZ,nx,ny,nz,light,dayTime\n");
    private static void measure(Minecraft mc,com.mojang.blaze3d.platform.NativeImage image){
        var camera=mc.gameRenderer.getMainCamera();int cx=stageX(ENVS.get(envIndex));Vec3 c=swatch(cx).add(0,oy(ENVS.get(envIndex)),0);
        double fov=((com.roblocraft.mixin.client.GameRendererAccess)mc.gameRenderer).robloxFov(camera,1,true),tan=Math.tan(Math.toRadians(fov)/2);
        int w=image.getWidth(),h=image.getHeight();var camPos=camera.getPosition();
        int light=net.minecraft.client.renderer.LevelRenderer.getLightColor(mc.level,net.minecraft.core.BlockPos.containing(c));
        String[] faces={"top","south","west"};double[][] centers={{c.x,c.y+.5,c.z},{c.x,c.y,c.z+.5},{c.x-.5,c.y,c.z}};float[][] normals={{0,1,0},{0,0,1},{-1,0,0}};
        for(int i=0;i<3;i++){
            var point=new Vec3(centers[i][0],centers[i][1],centers[i][2]);
            var local=point.subtract(camPos).toVector3f().rotate(new org.joml.Quaternionf(camera.rotation()).conjugate());
            double px=(local.x/-local.z/(tan*w/h)+1)*w/2,py=(1-local.y/-local.z/tan)*h/2;
            float r=0,g=0,b=0;int n=0;
            for(int dy=-3;dy<=3;dy++)for(int dx=-3;dx<=3;dx++){int x=(int)px+dx,y=(int)py+dy;if(x<0||y<0||x>=w||y>=h)continue;int abgr=image.getPixelRGBA(x,y);r+=(abgr&255)/255f;g+=(abgr>>8&255)/255f;b+=(abgr>>16&255)/255f;n++;}
            var expected=new Vector3f();var normal=new Vector3f(normals[i][0],normals[i][1],normals[i][2]);
            com.roblocraft.client.lighting.RbxLighting.reference(normal,new Vector3f((float)point.x,(float)point.y,(float)point.z),camPos.toVector3f(),light,.5f,.5f,.5f,191/255f,81,expected);
            CSV.append(String.format(java.util.Locale.ROOT,"%s,%s,%s,%.1f,%.1f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.0f,%.0f,%.0f,%d,%d%n",PACKS.get(packIndex),ENVS.get(envIndex),faces[i],px,py,n==0?0:r/n,n==0?0:g/n,n==0?0:b/n,expected.x,expected.y,expected.z,camPos.x,camPos.y,camPos.z,point.x,point.y,point.z,normal.x,normal.y,normal.z,light,mc.level.getDayTime()%24000));
        }
        try{Files.createDirectories(OUT.resolve(R15?"r15":"r6"));Files.writeString(OUT.resolve(R15?"r15":"r6").resolve("swatches.csv"),CSV.toString());}catch(IOException e){Roblocraft.LOGGER.error("[LightCapture] csv",e);}
    }
    private static final StringBuilder PAIRS=new StringBuilder("pack,env,pair,face,mcR,mcG,mcB,rbxR,rbxG,rbxB,albedoR,albedoG,albedoB\n");
    private static float[] sample(Minecraft mc,com.mojang.blaze3d.platform.NativeImage image,Vec3 point){
        var camera=mc.gameRenderer.getMainCamera();
        double fov=((com.roblocraft.mixin.client.GameRendererAccess)mc.gameRenderer).robloxFov(camera,1,true),tan=Math.tan(Math.toRadians(fov)/2);
        int w=image.getWidth(),h=image.getHeight();
        var local=point.subtract(camera.getPosition()).toVector3f().rotate(new org.joml.Quaternionf(camera.rotation()).conjugate());
        double px=(local.x/-local.z/(tan*w/h)+1)*w/2,py=(1-local.y/-local.z/tan)*h/2;
        float r=0,g=0,b=0;int n=0;
        for(int dy=-3;dy<=3;dy++)for(int dx=-3;dx<=3;dx++){int x=(int)px+dx,y=(int)py+dy;if(x<0||y<0||x>=w||y>=h)continue;int abgr=image.getPixelRGBA(x,y);r+=(abgr&255)/255f;g+=(abgr>>8&255)/255f;b+=(abgr>>16&255)/255f;n++;}
        return n==0?new float[]{0,0,0}:new float[]{r/n,g/n,b/n};
    }
    private static void pairs(Minecraft mc,com.mojang.blaze3d.platform.NativeImage image){
        int cx=stageX(ENVS.get(envIndex));double oy=oy(ENVS.get(envIndex));
        for(int pair=0;pair<LINEUP.length;pair++){
            int bx=cx+3+pair*3;var cube=lineupCube(cx,pair);
            double[][] mcPoints={{bx+.5,-59+oy,LINEUP_Z+.5},{bx+.5,-59.5+oy,LINEUP_Z+1}},rbxPoints={{cube.x,cube.y+.5+oy,cube.z},{cube.x,cube.y+oy,cube.z+.5}};
            for(int face=0;face<2;face++){
                var m=sample(mc,image,new Vec3(mcPoints[face][0],mcPoints[face][1],mcPoints[face][2]));var r=sample(mc,image,new Vec3(rbxPoints[face][0],rbxPoints[face][1],rbxPoints[face][2]));
                int c=LINEUP[pair];
                PAIRS.append(String.format(java.util.Locale.ROOT,"%s,%s,%d,%s,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f%n",PACKS.get(packIndex),ENVS.get(envIndex),pair,face==0?"top":"south",m[0],m[1],m[2],r[0],r[1],r[2],(c>>16&255)/255f,(c>>8&255)/255f,(c&255)/255f));
            }
        }
        try{Files.createDirectories(OUT.resolve(R15?"r15":"r6"));Files.writeString(OUT.resolve(R15?"r15":"r6").resolve("pairs.csv"),PAIRS.toString());}catch(IOException e){Roblocraft.LOGGER.error("[LightCapture] pairs csv",e);}
    }
    private static boolean isWater(String env){return env.equals("water")||env.equals("dive");}
    private static int stageX(String env){return switch(env){case "cave"->60;case "water","dive"->-60;case "shade"->120;case "tree"->180;default->0;};}
    private static int oy(String env){return env.equals("nether")?124:0;}
    private static void build(ServerLevel level,String env){
        int cx=stageX(env);int oy=oy(env);
        var air=Blocks.AIR.defaultBlockState();
        for(var e:new ArrayList<>(com.roblocraft.parts.PhysicsParts.manager(level).parts()))if(Math.abs(e.getX()-cx)<20){PhysicsParts.manager(level).remove(e);e.discard();}
        var area=new net.minecraft.world.phys.AABB(cx-20,-70+oy,-20,cx+20,-40+oy,20);
        for(var e:new ArrayList<>(level.getEntitiesOfClass(GearProjectile.class,area)))e.discard();
        for(var e:new ArrayList<>(level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,area)))e.discard();
        boolean cave=env.equals("cave"),water=env.equals("water")||env.equals("dive"),nether=env.equals("nether");
        var floor=nether?Blocks.NETHERRACK.defaultBlockState():Blocks.SMOOTH_STONE.defaultBlockState();var under=nether?Blocks.NETHERRACK.defaultBlockState():Blocks.STONE.defaultBlockState();
        for(int x=cx-16;x<=cx+16;x++)for(int z=-16;z<=16;z++){
            for(int y=-64;y<=-48;y++)level.setBlockAndUpdate(new BlockPos(x,y+oy,z),air);
            level.setBlockAndUpdate(new BlockPos(x,-61+oy,z),floor);
            level.setBlockAndUpdate(new BlockPos(x,-62+oy,z),under);
            level.setBlockAndUpdate(new BlockPos(x,-63+oy,z),under);
        }
        if(cave||nether){
            var roof=nether?Blocks.NETHERRACK.defaultBlockState():Blocks.STONE.defaultBlockState();
            for(int x=cx-12;x<=cx+12;x++)for(int z=-12;z<=12;z++){
                level.setBlockAndUpdate(new BlockPos(x,-54+oy,z),roof);
                level.setBlockAndUpdate(new BlockPos(x,-55+oy,z),roof);
                if(Math.abs(x-cx)==12||Math.abs(z)==12)for(int y=-60;y<=-56;y++)level.setBlockAndUpdate(new BlockPos(x,y+oy,z),roof);
            }
            if(cave)for(int[] t:new int[][]{{-3,-3},{3,-3},{-3,3},{3,3},{0,-8},{-8,0},{8,0}})level.setBlockAndUpdate(new BlockPos(cx+t[0],-60+oy,t[1]),Blocks.TORCH.defaultBlockState());
            if(nether){
                for(int x=cx+5;x<=cx+9;x++)for(int z=-9;z<=-5;z++)level.setBlockAndUpdate(new BlockPos(x,-61+oy,z),Blocks.LAVA.defaultBlockState());
                for(int[] t:new int[][]{{-4,-4},{4,4},{-4,4}})level.setBlockAndUpdate(new BlockPos(cx+t[0],-56+oy,t[1]),Blocks.GLOWSTONE.defaultBlockState());
            }
        }
        if(env.equals("shade")){
            for(int z=-5;z<=5;z++)for(int y=-60;y<=-53;y++)for(int x=cx-3;x<=cx-2;x++)level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.STONE_BRICKS.defaultBlockState());
        }
        if(env.equals("tree")){
            for(int y=-60;y<=-55;y++)level.setBlockAndUpdate(new BlockPos(cx-5,y,-1),Blocks.OAK_LOG.defaultBlockState());
            for(int y=-56;y<=-54;y++)for(int x=cx-9;x<=cx+9;x++)for(int z=-9;z<=7;z++){
                double d=Math.hypot(x-cx,z+1);if(d>8.2-(y+56)*1.2)continue;
                level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT,true));
            }
        }
        if(water){
            for(int x=cx-12;x<=cx+12;x++)for(int z=-12;z<=12;z++){
                for(int y=-60;y<=-56;y++)level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.WATER.defaultBlockState());
                if(Math.abs(x-cx)==12||Math.abs(z)==12)for(int y=-60;y<=-56;y++)level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.GLASS.defaultBlockState());
            }
        }
        // brick wall behind the avatar: Roblox 4x1.2x2 stud bricks, staggered courses
        int[] colors={0xc4281c,0x0d69ac,0xf5cd30,0xa3a2a5,0x287f47,0x694028};
        for(int row=0;row<5;row++)for(int col=0;col<7;col++){
            double x=cx-4.3+col*1.44+(row%2==0?0:.72);
            var part=PhysicsParts.spawnBox(level,new Vec3(x,-59.78+row*.432+oy,-6),new Vector3f(1.44f,.432f,.72f),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.Plastic,colors[(row*3+col)%colors.length],100_000_000,true);
            part.anchored=true;part.body.anchored=true;part.syncBody();
        }
        // material row in front
        Material[] materials={Material.Plastic,Material.SmoothPlastic,Material.Wood,Material.Metal,Material.DiamondPlate,Material.Marble,Material.Neon};
        for(int i=0;i<materials.length;i++){
            var part=PhysicsParts.spawnBox(level,new Vec3(cx-3.6+i*1.2,-59.64+oy,3.2),new Vector3f(.72f),new Quaternionf().rotationY(.5f),Vec3.ZERO,Vec3.ZERO,materials[i],i==6?0x00ffff:i<2?0x0d69ac:0xc4281c,100_000_000,true);
            part.anchored=true;part.body.anchored=true;part.syncBody();
        }
        var glass=PhysicsParts.spawnBox(level,new Vec3(cx+4.8,-59.5+oy,3.2),new Vector3f(.72f),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.Glass,0x9019ff,100_000_000,true);glass.setTransparency(.5f);glass.anchored=true;glass.body.anchored=true;glass.syncBody();
        var mirror=PhysicsParts.spawnBox(level,new Vec3(cx+5.8,-59.5+oy,3.2),new Vector3f(.72f),new Quaternionf().rotationY(.7f),Vec3.ZERO,Vec3.ZERO,Material.Metal,0xe5e4df,100_000_000,true);mirror.setReflectance(.6f);mirror.anchored=true;mirror.body.anchored=true;mirror.syncBody();
        var cube=PhysicsParts.spawnBox(level,swatch(cx).add(0,oy,0),new Vector3f(1),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.SmoothPlastic,0x808080,100_000_000,true);cube.anchored=true;cube.body.anchored=true;cube.syncBody();
        // block debris
        var states=new net.minecraft.world.level.block.state.BlockState[]{Blocks.GRASS_BLOCK.defaultBlockState(),Blocks.STONE.defaultBlockState(),Blocks.OAK_PLANKS.defaultBlockState(),Blocks.GOLD_BLOCK.defaultBlockState()};
        for(int i=0;i<states.length;i++){
            var part=PhysicsParts.spawnBox(level,new Vec3(cx-5+i*1.1,-59.7+oy,-2.5),new Vector3f(.6f),new Quaternionf().rotationXYZ(.3f*i,.5f+i,.2f),Vec3.ZERO,Vec3.ZERO,Material.Rock,states[i],100_000_000,true);
            part.anchored=true;part.body.anchored=true;part.syncBody();
        }
        for(int pair=0;pair<LINEUP.length;pair++){
            int bx=cx+3+pair*3;
            level.setBlockAndUpdate(new BlockPos(bx,-60+oy,LINEUP_Z),LINEUP_BLOCKS[pair].defaultBlockState());
            var rbx=PhysicsParts.spawnBox(level,lineupCube(cx,pair).add(0,oy,0),new Vector3f(1),new Quaternionf(),Vec3.ZERO,Vec3.ZERO,Material.SmoothPlastic,LINEUP[pair],100_000_000,true);
            rbx.anchored=true;rbx.body.anchored=true;rbx.syncBody();
        }
        for(var mob:new net.minecraft.world.entity.EntityType<?>[]{EntityType.PIG,EntityType.VILLAGER}){
            var e=mob.create(level);if(e==null)continue;
            e.moveTo(cx+(mob==EntityType.PIG?-4.8:-6.6),-60+oy,mob==EntityType.PIG?1.6:.8,mob==EntityType.PIG?20:340,0);
            if(e instanceof net.minecraft.world.entity.Mob m){m.setNoAi(true);m.setPersistenceRequired();}
            e.setInvulnerable(true);level.addFreshEntity(e);
        }
    }
    private static final int[] LINEUP={0xcfd5d6,0x7d7d73,0x8e2121};
    private static final net.minecraft.world.level.block.Block[] LINEUP_BLOCKS={Blocks.WHITE_CONCRETE,Blocks.LIGHT_GRAY_CONCRETE,Blocks.RED_CONCRETE};
    private static final int LINEUP_Z=-2;
    private static Vec3 lineupCube(int cx,int pair){return new Vec3(cx+3+pair*3+1.5,-59.5,LINEUP_Z+.5);}
    static void tick(Minecraft mc){
        ticks++;phaseTicks++;
        mc.getToasts().clear();
        if(ticks%20==0)Roblocraft.LOGGER.info("[LightCapture] tick={} phase={} pos={} vel={} state={}",ticks,phase,mc.player.position(),mc.player.getDeltaMovement(),RobloxPlayerState.INSTANCE.getController().getState());
        if(other!=null&&other.level()!=mc.level){
            var gone=other;other=new net.minecraft.client.player.RemotePlayer(mc.level,new com.mojang.authlib.GameProfile(gone.getUUID(),"mc_other"));
            other.setId(-400);other.setNoGravity(true);other.setOnGround(true);mc.level.addEntity(other);
            UsernameClient.receive(new com.roblocraft.roblox.UsernamePayload(other.getUUID(),OTHER,0,R15?0:1,0f));
        }
        if(other!=null)other.setPos(mc.player.position().add(OTHER_OFFSET[0],0,OTHER_OFFSET[1]));
        if(phase!=Phase.WORLD&&phase!=Phase.LOAD&&phase!=Phase.DONE)RobloxPlayerState.INSTANCE.getController().setYaw(0);
        switch(phase){
            case WORLD->{
                if(ticks==1){
                    mc.options.fov().set(70);mc.options.hideGui=true;mc.options.entityShadows().set(true);mc.options.pauseOnLostFocus=false;
                    org.lwjgl.glfw.GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);
                    server(mc,p->{
                        var level=p.serverLevel();p.setGameMode(GameType.CREATIVE);p.setHealth(20);p.server.setDifficulty(Difficulty.PEACEFUL,true);
                        for(var rule:List.of(GameRules.RULE_DAYLIGHT,GameRules.RULE_WEATHER_CYCLE,GameRules.RULE_DOMOBSPAWNING,GameRules.RULE_DOFIRETICK))level.getGameRules().getRule(rule).set(false,p.server);
                        level.setWeatherParameters(1_000_000,0,false,false);level.setDayTime(6000);
                        for(var e:new ArrayList<>(java.util.stream.StreamSupport.stream(level.getAllEntities().spliterator(),false).toList()))if(e!=p&&e.getType()!=EntityType.PLAYER)e.discard();
                        p.getInventory().clearContent();p.getInventory().setItem(0,new ItemStack(GearServer.ITEMS.get(GearKind.SWORD)));p.getInventory().selected=0;
                        ((com.roblocraft.EquipState)p).robloxUnequipped(false);
                    });
                }
                if(ticks<40)return;
                savedRig=AvatarConfig.r15;savedUsername=AvatarConfig.robloxUsername;savedNight=AvatarConfig.faithfulNight;savedBlend=AvatarConfig.blendedLighting;AvatarConfig.blendedLighting=!"classic".equals(System.getenv("LC_LIGHTING"));AvatarConfig.faithfulNight=!"dim".equals(System.getenv("LC_NIGHT"));
                if(!RobloxPlayerState.INSTANCE.isEnabled())RobloxPlayerState.INSTANCE.toggle();
                mc.player.getInventory().selected=0;
                try{temporary=Files.createTempDirectory("roblocraft-lightcapture-");fixture=new com.roblocraft.roblox.AvatarFixture(temporary);UsernameClient.fixture(new com.roblocraft.roblox.AvatarHttp(fixture.uri()),temporary.resolve("case"));}
                catch(Exception e){Roblocraft.LOGGER.error("[LightCapture] fixture failed",e);mc.stop();return;}
                AvatarConfig.rig(R15);UsernameClient.setUsername(USER);
                advance(Phase.LOAD);
            }
            case LOAD->{
                RobloxCamera.INSTANCE.setView(180,8,9);
                var definition=UsernameClient.definition(mc.player.getUUID());
                if(definition==null||definition.isR15()!=R15||!UsernameClient.status().startsWith("Loaded ")){if(phaseTicks%100==0)Roblocraft.LOGGER.info("[LightCapture] waiting for avatar status={}",UsernameClient.status());return;}
                if(other==null){
                    other=new net.minecraft.client.player.RemotePlayer(mc.level,new com.mojang.authlib.GameProfile(java.util.UUID.fromString("c19070c0-aab4-4a25-a56f-00a94955c0aa"),"mc_other"));
                    other.setId(-400);other.setNoGravity(true);other.setOnGround(true);other.setPos(mc.player.position().add(OTHER_OFFSET[0],0,OTHER_OFFSET[1]));mc.level.addEntity(other);
                    UsernameClient.receive(new com.roblocraft.roblox.UsernamePayload(other.getUUID(),OTHER,0,R15?0:1,0f));
                }
                var otherDefinition=UsernameClient.definition(other.getUUID());
                if(otherDefinition==null||UsernameClient.userId(other.getUUID())<=0){if(phaseTicks%100==0)Roblocraft.LOGGER.info("[LightCapture] waiting for the other player");return;}
                packIndex=0;envIndex=0;shotIndex=0;
                advance(Phase.PACK);shaders(PACKS.get(0));
            }
            case PACK->{
                boolean want=!PACKS.get(packIndex).equals("off");
                if(com.roblocraft.client.avatar.VertexLighting.shaderPackInUse()!=want){if(phaseTicks>1200){Roblocraft.LOGGER.error("[LightCapture] pack never loaded");advance(Phase.DONE);}return;}
                if(phaseTicks<WAIT_PACK)return;
                envIndex=0;advance(Phase.ENV);
            }
            case ENV->{
                String env=ENVS.get(envIndex);
                if(phaseTicks==1){
                    server(mc,p->{
                        var over=p.server.overworld();boolean rain=env.equals("rain"),nether=env.equals("nether");
                        over.setDayTime(switch(env){case "sunset"->12700;case "night"->18000;case "shade","tree"->8500;default->6000;});
                        over.setWeatherParameters(rain?0:1_000_000,rain?1_000_000:0,rain,false);
                        ServerLevel target=nether?p.server.getLevel(net.minecraft.world.level.Level.NETHER):over;
                        build(target,env);
                        double y=-60+oy(env);
                        if(p.serverLevel()!=target)p.teleportTo(target,stageX(env)+.5,y,.5,0,0);else p.teleportTo(stageX(env)+.5,y,.5);
                        p.setYRot(0);p.setXRot(0);
                        ((GearEffects)p).roblocraft$forceUntil(0);
                    });
                }
                RobloxCamera.INSTANCE.setView(180,8,9);
                if(phaseTicks<(env.equals("rain")?240:env.equals("nether")?200:WAIT_ENV))return;
                shotIndex=0;advance(Phase.SHOT);
            }
            case SHOT->{
                String name=SHOTS.get(shotIndex);
                boolean water=ENVS.get(envIndex).equals("dive");
                switch(name){
                    case "overview"->RobloxCamera.INSTANCE.setView(180,water?-12:12,18);
                    case "avatar"->RobloxCamera.INSTANCE.setView(215,water?-14:8,5.2f);
                    case "parts"->RobloxCamera.INSTANCE.setView(0,water?-12:14,6);
                    case "inventory"->{if(phaseTicks==1){mc.options.hideGui=false;server(mc,p->p.setGameMode(GameType.SURVIVAL));}if(phaseTicks==4)mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));}
                    case "settings"->{if(phaseTicks==1){mc.options.hideGui=false;mc.setScreen(new com.roblocraft.client.roblox.RoblocraftSettingsScreen(null,com.roblocraft.client.roblox.RoblocraftSettingsScreen.GRAPHICS));}}
                    case "swatch"->RobloxCamera.INSTANCE.setView(215,10,7);
                    case "scene"->RobloxCamera.INSTANCE.setView(180,13,15);
                    case "gear"->{RobloxCamera.INSTANCE.setView(215,water?-14:8,6);if(phaseTicks==1)server(mc,p->{int cx=stageX(ENVS.get(envIndex));for(var old:new ArrayList<>(p.serverLevel().getEntitiesOfClass(GearProjectile.class,new net.minecraft.world.phys.AABB(cx-20,-70+oy(ENVS.get(envIndex)),-20,cx+20,-40+oy(ENVS.get(envIndex)),20))))old.discard();
                        double yaw=Math.toRadians(215),dx=-Math.sin(yaw),dz=Math.cos(yaw);var rocket=new GearProjectile(GearServer.PROJECTILE,p.serverLevel());rocket.setPos(cx+.5+dz*1.4-dx*.2,-59.1+oy(ENVS.get(envIndex)),.5-dx*1.4-dz*.2);rocket.configure(GearKind.ROCKET_LAUNCHER,p,new Vec3(0,0,-.2),0x0d69ac);p.serverLevel().addFreshEntity(rocket);});}
                    default->{}
                }
                if(com.roblocraft.gear.GearEffects.protectedByForceField(mc.player))return;
                if(phaseTicks<WAIT_SHOT)return;
                var state=RobloxPlayerState.INSTANCE.getController().getState();boolean settled=state==com.roblocraft.humanoid.HumanoidController.State.Running||state==com.roblocraft.humanoid.HumanoidController.State.Swimming&&isWater(ENVS.get(envIndex));
                if(!settled||mc.player.getDeltaMovement().lengthSqr()>1e-6){if(phaseTicks>400)Roblocraft.LOGGER.warn("[LightCapture] shooting anyway state={}",state);else return;}
                shot(mc,name);
                if(name.equals("inventory")||name.equals("settings")){mc.setScreen(null);mc.options.hideGui=true;if(name.equals("inventory"))server(mc,p->p.setGameMode(GameType.CREATIVE));}
                shotIndex++;
                if(shotIndex>=SHOTS.size()){envIndex++;if(envIndex>=ENVS.size()){packIndex++;if(packIndex>=PACKS.size()){advance(Phase.DONE);return;}advance(Phase.PACK);shaders(PACKS.get(packIndex));return;}advance(Phase.ENV);return;}
                phaseTicks=0;
            }
            case DONE->{
                if(pending==0&&phaseTicks>10){shaders("off");AvatarConfig.faithfulNight=savedNight;AvatarConfig.blendedLighting=savedBlend;AvatarConfig.rig(savedRig);AvatarConfig.username(savedUsername);Roblocraft.LOGGER.info("[LightCapture] complete");mc.stop();phaseTicks=-100000;}
            }
        }
    }
}
