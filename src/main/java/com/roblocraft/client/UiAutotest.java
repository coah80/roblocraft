package com.roblocraft.client;

import com.roblocraft.Roblocraft;
import com.roblocraft.client.ui.*;
import com.roblocraft.client.gear.*;
import com.roblocraft.gear.*;
import com.roblocraft.client.camera.RobloxCamera;
import net.minecraft.client.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameRules;
import net.minecraft.network.chat.Component;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import org.lwjgl.glfw.GLFW;
import java.util.*;

public final class UiAutotest {
    private static int ticks;
    private static long resetAt;
    private static float orbitYaw, holdYaw;
    private static BlockPos placedAt, gearTarget;
    private static int dirtBefore;
    private static com.roblocraft.mixin.client.MouseAccess mouse(Minecraft mc){return (com.roblocraft.mixin.client.MouseAccess)mc.mouseHandler;}
    private static void cursor(Minecraft mc,double x,double y){GLFW.glfwSetCursorPos(mc.getWindow().getWindow(),x,y);mouse(mc).robloxCursorX(x);mouse(mc).robloxCursorY(y);mouse(mc).robloxDeltaX(0);mouse(mc).robloxDeltaY(0);}
    /** The native mouse checks send real OS input, which lands on whatever window is topmost under the cursor: keep the game window on top and focused. */
    private static void front(Minecraft mc){long window=mc.getWindow().getWindow();GLFW.glfwSetWindowAttrib(window,GLFW.GLFW_FLOATING,GLFW.GLFW_TRUE);GLFW.glfwFocusWindow(window);mc.setWindowActive(true);}
    private static String windowState(Minecraft mc){long window=mc.getWindow().getWindow();return "focused="+GLFW.glfwGetWindowAttrib(window,GLFW.GLFW_FOCUSED)+" hovered="+GLFW.glfwGetWindowAttrib(window,GLFW.GLFW_HOVERED)+" active="+mc.isWindowActive();}
    private static org.joml.Vector2i orbitPress;
    private static org.lwjgl.glfw.GLFWVidMode monitor(){return GLFW.glfwGetVideoMode(GLFW.glfwGetPrimaryMonitor());}
    private static final boolean WINDOWS=System.getProperty("os.name","").startsWith("Windows");
    private static java.awt.Robot robot;
    private static java.awt.Robot robot(){System.setProperty("java.awt.headless","false");if(robot==null)try{robot=new java.awt.Robot();}catch(java.awt.AWTException e){throw new IllegalStateException(e);}return robot;}
    private static org.joml.Vector2i osCursor() {
        if(!WINDOWS){robot();var point=java.awt.MouseInfo.getPointerInfo().getLocation();return new org.joml.Vector2i(point.x,point.y);}
        try(var stack=org.lwjgl.system.MemoryStack.stackPush()) {
            var point=org.lwjgl.system.windows.POINT.malloc(stack);
            if(!org.lwjgl.system.windows.User32.GetCursorPos(point))throw new IllegalStateException("GetCursorPos failed");
            return new org.joml.Vector2i(point.x(),point.y());
        }
    }
    private static void nativeMouse(int dx,int dy,int data,int flags) {
        if(!WINDOWS){
            var robot=robot();
            if(flags==8)robot.mousePress(java.awt.event.InputEvent.BUTTON3_DOWN_MASK);
            else if(flags==16)robot.mouseRelease(java.awt.event.InputEvent.BUTTON3_DOWN_MASK);
            else if(flags==1){var point=java.awt.MouseInfo.getPointerInfo().getLocation();robot.mouseMove(point.x+dx,point.y+dy);}
            else if(flags==0x800)robot.mouseWheel(-data/120);
            else throw new IllegalArgumentException("unsupported native mouse flags "+flags);
            if(flags==8){awaiting=com.roblocraft.client.camera.RightClickInput::tracking;awaitDeadline=System.nanoTime()+5_000_000_000L;}
            else holdUntil=System.nanoTime()+120_000_000L;
            return;
        }
        try(var stack=org.lwjgl.system.MemoryStack.stackPush()) {
            var input=org.lwjgl.system.windows.INPUT.calloc(1,stack);
            input.get(0).type(0).DUMMYUNIONNAME_mi().dx(dx).dy(dy).mouseData(data).dwFlags(flags);
            if(org.lwjgl.system.windows.User32.SendInput(input,org.lwjgl.system.windows.INPUT.SIZEOF)!=1)throw new IllegalStateException("SendInput failed");
        }
    }
    private static long holdUntil,awaitDeadline;
    private static java.util.function.BooleanSupplier awaiting;
    private static UUID owner;
    private static int mealTick;
    private static final UUID BLUE_A=UUID.fromString("77777777-0000-0000-0000-000000000010"),BLUE_Z=UUID.fromString("77777777-0000-0000-0000-000000000011"),NEUTRAL=UUID.fromString("77777777-0000-0000-0000-000000000012");
    private static double previousVolume,previousSensitivity;
    private static boolean previousFollow,previousShift,previousAutomatic,finished;
    private static int previousQuality,previousDistance,notificationBaseline,previousCameraMode;
    private static net.minecraft.client.GraphicsStatus previousGraphics;

    private static void check(String name, boolean ok, Object value) { AutotestResults.check("ui", name, ok, value); }
    private static void shot(Minecraft mc,String name){Screenshot.grab(mc.gameDirectory,"ui-"+name+".png",mc.getMainRenderTarget(),m->Roblocraft.LOGGER.info("[RoblocraftTest] ui screenshot={} {}",name,m.getString()));}
    private static void server(Minecraft mc,java.util.function.Consumer<net.minecraft.server.level.ServerPlayer> work){var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->work.accept(mc.getSingleplayerServer().getPlayerList().getPlayer(id)));}
    public static void tick(Minecraft mc){
        // After the join the clock waits while a loading screen or its Roblox fade covers the HUD, so pixel checks after teleports see the game.
        if(ticks>0&&(com.roblocraft.client.loading.LoadingScreens.loading(mc.screen)||com.roblocraft.client.loading.LoadingSession.fadeAlpha()>0))return;
        if(System.nanoTime()<holdUntil)return;
        if(awaiting!=null){if(awaiting.getAsBoolean()||System.nanoTime()>awaitDeadline)awaiting=null;else return;}
        ticks++;if(ticks==1)mc.getToasts().clear();mc.options.hideGui=false;mc.options.pauseOnLostFocus=false;
        if(ticks==1){previousVolume=mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).get();previousSensitivity=mc.options.sensitivity().get();previousFollow=UiConfig.followCamera;previousCameraMode=UiConfig.cameraMode;previousShift=UiConfig.shiftLockEnabled;previousAutomatic=UiConfig.graphicsAutomatic;previousQuality=UiConfig.graphicsQuality;previousDistance=mc.options.renderDistance().get();previousGraphics=mc.options.graphicsMode().get();UiConfig.followCamera=false;UiConfig.cameraMode=0;UiConfig.shiftLockEnabled=true;UiConfig.graphicsAutomatic=false;owner=mc.player.getUUID();GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);server(mc,p->{com.roblocraft.HungerRule.set(p.server,false);p.server.setDifficulty(net.minecraft.world.Difficulty.EASY,true);p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);p.setHealth(p.getMaxHealth());p.getFoodData().setFoodLevel(20);p.getInventory().clearContent();GearKind[] gears={GearKind.SWORD,GearKind.ROCKET_LAUNCHER,GearKind.HAMMER,GearKind.PAINTBALL_GUN};for(int i=0;i<gears.length;i++)p.getInventory().setItem(i,new ItemStack(GearServer.ITEMS.get(gears[i])));p.getInventory().setItem(4,new ItemStack(Items.DIRT,64));p.getInventory().setItem(5,new ItemStack(Items.IRON_PICKAXE));p.getInventory().setItem(9,new ItemStack(GearServer.ITEMS.get(GearKind.CLONE)));p.getInventory().setItem(10,new ItemStack(Items.OAK_LOG,32));p.getInventory().setItem(11,new ItemStack(Items.APPLE,5));p.getInventory().setItem(12,new ItemStack(Items.COBBLESTONE,64));p.teleportTo(p.server.overworld(),.5,-60,.5,0,0);var l=p.serverLevel();l.setDayTime(6000);l.setWeatherParameters(0,6000,false,false);l.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,p.server);l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,p.server);for(var e:snapshot(l))if(e!=p)e.discard();for(int x=-12;x<=12;x++)for(int z=-10;z<=18;z++){l.setBlockAndUpdate(new BlockPos(x,-61,z),Blocks.GRASS_BLOCK.defaultBlockState());for(int y=-60;y<-45;y++)l.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());}});}
        if(ticks>=20&&ticks<154){mc.player.setYRot(0);mc.player.yBodyRot=0;RobloxCamera.INSTANCE.setView(140,18,18);}
        if(ticks==5)server(mc,p->{
            p.getFoodData().setFoodLevel(0);p.getFoodData().setSaturation(0);p.getFoodData().setExhaustion(40);
            for(int i=0;i<100;i++)p.getFoodData().tick(p);
            check("hunger_frozen",p.getFoodData().getFoodLevel()==20&&p.getFoodData().getSaturationLevel()==20&&p.getFoodData().getExhaustionLevel()==0&&p.getHealth()==p.getMaxHealth(),p.getFoodData().getFoodLevel());
            p.setHealth(10);p.eat(p.serverLevel(),new ItemStack(Items.APPLE),Items.APPLE.getDefaultInstance().get(net.minecraft.core.component.DataComponents.FOOD));p.experienceLevel=7;p.experienceProgress=0;p.totalExperience=0;
            check("nutrition_not_instant",p.getHealth()==10,p.getHealth());mealTick=p.tickCount;
            var board=p.serverLevel().getScoreboard();var team=board.getPlayerTeam("PolishBlue");if(team==null)team=board.addPlayerTeam("PolishBlue");team.setColor(net.minecraft.ChatFormatting.BLUE);board.addPlayerToTeam(p.getGameProfile().getName(),team);board.addPlayerToTeam("aBlue",team);board.addPlayerToTeam("zBlue",team);var empty=board.getPlayerTeam("PolishRed");if(empty==null)empty=board.addPlayerTeam("PolishRed");empty.setColor(net.minecraft.ChatFormatting.RED);
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p,new com.roblocraft.ui.StatsPayload(BLUE_A,5,1,3));net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p,new com.roblocraft.ui.StatsPayload(BLUE_Z,1,2,2));
        });
        if(ticks>=6&&ticks<45)server(mc,p->{if(mealTick>0&&p.tickCount-mealTick>=20){check("nutrition_heals_over_second",p.getHealth()>=29.9999f&&p.getHealth()<31.5f,p.getHealth());mealTick=0;p.setHealth(p.getMaxHealth());}});
        if(ticks==55){check("level_delivered",CoreGui.STATS.get(owner).level()==7,CoreGui.STATS.get(owner));check("team_delivered",mc.getConnection().getPlayerInfo(owner).getTeam()!=null,mc.getConnection().getPlayerInfo(owner).getTeam());}
        if(ticks==25){var buf=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),mc.level.registryAccess());try{buf.writeEnumSet(EnumSet.of(net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER,net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED),net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action.class);buf.writeVarInt(3);UUID[] ids={BLUE_A,BLUE_Z,NEUTRAL};String[] names={"aBlue","zBlue","neutral"};for(int i=0;i<3;i++){buf.writeUUID(ids[i]);buf.writeUtf(names[i]);buf.writeVarInt(0);buf.writeBoolean(true);}net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.STREAM_CODEC.decode(buf).handle(mc.getConnection());}finally{buf.release();}}
        if(ticks>=36&&ticks<=40)mc.player.setAirSupply(150);
        if(ticks==40){try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){int x=mc.getWindow().getWidth()-384;int blue=image.getPixelRGBA(x,31)&0xffffff,empty=image.getPixelRGBA(x+110,31)&0xffffff;check("breath_pixels",blue==0xe98e5a&&empty==0xf6ece4,Integer.toHexString(blue)+","+Integer.toHexString(empty));}shot(mc,"breath");}
        if(ticks==48)server(mc,p->p.giveExperiencePoints(5));
        if(ticks==60){var list=CoreGui.sortedPlayers();check("team_group_order",list.getFirst().getProfile().getId().equals(BLUE_A)&&list.getLast().getProfile().getId().equals(NEUTRAL)&&list.stream().limit(list.size()-1).allMatch(p->p.getTeam()!=null),list.stream().map(p->p.getProfile().getName()).toList());}
        if(ticks==30){mc.player.getInventory().selected=0;RobloxCursors.debugCapture=true;CoreGui.players=false;}
        if(ticks==40)shot(mc,"idle");
        if(ticks==75)server(mc,p->p.hurt(p.damageSources().drown(),12));
        if(ticks==79){check("health_damage_synced",mc.player.getHealth()<mc.player.getMaxHealth(),mc.player.getHealth());check("damage_flash",CoreGui.damageTime>0,CoreGui.damageTime);shot(mc,"damage");}
        if(ticks==55){CoreGui.key(GLFW.GLFW_KEY_TAB,GLFW.GLFW_PRESS);check("tab_toggle",CoreGui.players,CoreGui.players);}
        if(ticks==60)shot(mc,"players");
        if(ticks==65){CoreGui.key(GLFW.GLFW_KEY_T,GLFW.GLFW_PRESS);var chat=(RobloxChatScreen)mc.screen;chat.charTyped('t',0);for(char c:"Hello, Roblox!".toCharArray())chat.charTyped(c,0);chat.keyPressed(GLFW.GLFW_KEY_ENTER,0,0);server(mc,p->p.sendSystemMessage(Component.literal("Welcome to Roblocraft.")));}
        if(ticks==70)mc.player.connection.sendChat("The backpack and chat are ready.");
        if(ticks==81){check("chat_received",CoreGui.MESSAGES.size()>=3,CoreGui.MESSAGES.size());shot(mc,"chat");}
        if(ticks==80){BubbleChat.add(owner,"Hello, Roblox!");}
        if(ticks==84)shot(mc,"bubble");
        if(ticks==90){CoreGui.key(GLFW.GLFW_KEY_GRAVE_ACCENT,GLFW.GLFW_PRESS);check("backquote",mc.screen instanceof BackpackScreen,mc.screen);}
        if(ticks==95)shot(mc,"inventory");
        if(ticks==96){var screen=(BackpackScreen)mc.screen;double s=UiConfig.scale()/mc.getWindow().getGuiScale();screen.mouseClicked((UiDraw.width()/2-327+480)*s,(UiDraw.height()-390+20)*s,0);screen.mouseReleased((UiDraw.width()/2-327+480)*s,(UiDraw.height()-390+20)*s,0);for(char c:"oak".toCharArray())screen.charTyped(c,0);check("inventory_search",screen.visibleItems()==1,screen.visibleItems());screen.keyPressed(GLFW.GLFW_KEY_ESCAPE,0,0);}
        if(ticks==97){var screen=(BackpackScreen)mc.screen;double s=UiConfig.scale()/mc.getWindow().getGuiScale();double x=(UiDraw.width()/2-327+35)*s;double y=(UiDraw.height()-390+75)*s;screen.mouseClicked(x,y,0);screen.mouseReleased((UiDraw.width()/2-327+5+6*65+30)*s,(UiDraw.height()-35)*s,0);}
        if(ticks==100){check("inventory_authority",mc.player.getInventory().getItem(6).getItem()==GearServer.ITEMS.get(GearKind.CLONE)&&mc.player.getInventory().getItem(9).isEmpty(),mc.player.getInventory().getItem(6));mc.screen.onClose();CoreGui.key(GLFW.GLFW_KEY_ESCAPE,GLFW.GLFW_PRESS);}
        if(ticks==105){var screen=(RobloxMenu)mc.screen;clickSetting(mc,screen,0,470);RobloxCamera.INSTANCE.shiftLock();check("settings_shift_off",!UiConfig.shiftLockEnabled&&!RobloxCamera.INSTANCE.cameraRelative(),UiConfig.shiftLockEnabled);clickSetting(mc,screen,0,470);clickSetting(mc,screen,1,470);check("settings_follow",UiConfig.followCamera,UiConfig.followCamera);clickSetting(mc,screen,1,470);
            UiConfig.graphicsAutomatic=true;clickSetting(mc,screen,GameSettings.GRAPHICS_MODE,470);clickSetting(mc,screen,GameSettings.GRAPHICS_QUALITY,58+39);check("settings_graphics",!UiConfig.graphicsAutomatic&&UiConfig.graphicsQuality==2&&mc.options.renderDistance().get()==6&&mc.options.graphicsMode().get()==net.minecraft.client.GraphicsStatus.FAST,mc.options.renderDistance().get());clickSetting(mc,screen,GameSettings.VOLUME,58+4*39);check("settings_volume",mc.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER)==.5f,mc.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER));clickSetting(mc,screen,GameSettings.SENSITIVITY,58+7*39);check("settings_sensitivity",Math.abs(Math.pow(mc.options.sensitivity().get()*.6+.2,3)*8-GameSettings.engineSensitivity(8))<1e-6,mc.options.sensitivity().get());screen.mouseReleased(0,0,0);boolean fullscreen=mc.getWindow().isFullscreen();clickSetting(mc,screen,GameSettings.FULLSCREEN,470);check("settings_fullscreen",mc.getWindow().isFullscreen()!=fullscreen&&mc.options.fullscreen().get()==mc.getWindow().isFullscreen(),mc.getWindow().isFullscreen());GameSettings.change(GameSettings.FULLSCREEN,1);
            try{var config=com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("roblocraft.json"))).getAsJsonObject();check("settings_persisted",config.get("graphicsQuality").getAsInt()==2&&!config.get("graphicsAutomatic").getAsBoolean(),config.get("graphicsQuality"));}catch(Exception e){AutotestResults.fail("ui","settings_persisted",e);}}
        if(ticks==109){check("escape_menu",mc.screen instanceof RobloxMenu,mc.screen);shot(mc,"menu");}
        if(ticks==110)((RobloxMenu)mc.screen).resetConfirm=true;
        if(ticks==115)shot(mc,"reset-confirm");
        if(ticks==120){mc.options.sensitivity().set(previousSensitivity);mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(previousVolume);mc.screen.onClose();mc.player.getInventory().selected=8;RobloxAutotest.pickAt(mc,mc.player.position().add(0,4,12));}
        if(ticks==124){check("cursor_no_target",RobloxCursors.kind().equals("ArrowFarCursor"),RobloxCursors.kind());shot(mc,"cursor-far");}
        if(ticks==126)RobloxAutotest.pickAt(mc,mc.player.position().add(0,-.001,1));
        if(ticks==130){check("cursor_hud_arrow",CoreGui.overHud(10,10)&&!CoreGui.overHud(UiDraw.width()/2,UiDraw.height()/2),RobloxCursors.kind());shot(mc,"cursor-near");}
        if(ticks==132)mc.player.getInventory().selected=0;
        if(ticks==136){check("cursor_sword",RobloxCursors.kind().equals("GunCursor"),RobloxCursors.kind());shot(mc,"cursor-sword");}
        if(ticks==138){mc.player.getInventory().selected=1;RobloxAutotest.pickAt(mc,mc.player.position().add(0,4,12));}
        if(ticks==141){GearClient.click();GearClient.release();}
        if(ticks==145){check("cursor_rocket_wait",RobloxCursors.kind().equals("GunWaitCursor"),RobloxCursors.kind());shot(mc,"cursor-wait");}
        if(ticks==146){mc.player.getInventory().selected=2;RobloxAutotest.pickAt(mc,mc.player.position().add(0,-.001,1));}
        if(ticks==150){check("cursor_hammer",RobloxCursors.kind().equals("HammerOverCursor"),RobloxCursors.kind());shot(mc,"cursor-hammer");}
        if(ticks==151){
            var held=mc.player.getInventory().getItem(2);mc.player.getInventory().selected=2;
            record CursorCase(GearKind kind,long ready,boolean clicked,String expected) {}
            for(var c:List.of(new CursorCase(GearKind.SWORD,0,true,"GunWaitCursor"),new CursorCase(GearKind.TIMEBOMB,0,false,"ArrowCursor"),new CursorCase(GearKind.TIMEBOMB,mc.level.getGameTime()+10,false,"ArrowFarCursor"))){
                mc.player.getInventory().setItem(2,new ItemStack(GearServer.ITEMS.get(c.kind())));
                com.roblocraft.client.gear.GearClientState.receive(new GearStatePayload(mc.player.getId(),c.kind().ordinal(),c.ready(),-100,0,false));
                if(c.clicked())com.roblocraft.client.gear.GearClientState.clicked(c.kind());
                check("gear_cursor_"+c.kind().id+"_"+c.expected(),RobloxCursors.kind().equals(c.expected()),RobloxCursors.kind());
            }
            mc.player.getInventory().setItem(2,held);
        }
        if(ticks==151)server(mc,p->{for(int i=0;i<9;i++)p.getInventory().setItem(i,new ItemStack(GearServer.ITEMS.get(i==2?GearKind.HAMMER:GearKind.SWORD)));});
        if(ticks==154){CoreGui.key(GLFW.GLFW_KEY_3,GLFW.GLFW_PRESS);check("unequip",mc.player.getMainHandItem().isEmpty(),mc.player.getInventory().selected);check("inventory_preserved",!mc.player.getInventory().getItem(2).isEmpty(),mc.player.getInventory().getItem(2));check("q_no_drop_client",!mc.player.drop(false),mc.player.getInventory().getItem(2));mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerActionPacket(net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,BlockPos.ZERO,net.minecraft.core.Direction.DOWN));gearTarget=mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit?hit.getBlockPos():null;GearClient.click();}
        if(ticks==156){server(mc,p->{check("unequip_server",p.getMainHandItem().isEmpty(),p.getMainHandItem());check("gear_click_inert",!GearServer.holding(p)&&gearTarget!=null&&!p.serverLevel().getBlockState(gearTarget).isAir(),p.getMainHandItem());check("offhand_swap_preserves_inventory",p.getInventory().getItem(2).getItem()==GearServer.ITEMS.get(GearKind.HAMMER)&&p.getOffhandItem().isEmpty(),p.getInventory().getItem(2));check("q_no_drop_server",!p.drop(false)&&!p.getInventory().getItem(2).isEmpty(),p.getInventory().getItem(2));});shot(mc,"unequipped");}
        if(ticks==158){CoreGui.key(GLFW.GLFW_KEY_3,GLFW.GLFW_PRESS);}
        if(ticks==160)server(mc,p->check("reequip_server",!p.getMainHandItem().isEmpty(),p.getMainHandItem()));
        if(ticks==162){CoreGui.select(2);CoreGui.select(4);CoreGui.select(4);RobloxPlayerState.INSTANCE.toggle();check("f8_clears_unequip",!com.roblocraft.EquipState.unequipped(mc.player),mc.player.getMainHandItem());RobloxPlayerState.INSTANCE.toggle();}
        if(ticks==166){CoreGui.select(4);mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket(4));}
        if(ticks==169)server(mc,p->check("slot_packet_clears",!com.roblocraft.EquipState.unequipped(p),p.getMainHandItem()));
        if(ticks==170||ticks==183||ticks==192||ticks==213){front(mc);}
        if(ticks==171)cursor(mc,300,200);
        if(ticks==172){RobloxCamera.INSTANCE.setView(140,18,18);cursor(mc,300,200);orbitPress=osCursor();orbitYaw=RobloxCamera.INSTANCE.getYaw();nativeMouse(0,0,0,8);}
        if(ticks==173)nativeMouse(30,0,0,1);
        if(ticks==175){var camera=RobloxCamera.INSTANCE;check("orbit_cursor_press_point",camera.orbitGrab()&&camera.cursorX()==300&&camera.cursorY()==200&&osCursor().equals(orbitPress),"OS="+osCursor()+" press="+orbitPress+" drawn="+camera.cursorX()+","+camera.cursorY()+" "+windowState(mc));shot(mc,"right-drag-press-point");nativeMouse(0,0,0,16);}
        if(ticks==178){double[] x=new double[1],y=new double[1];GLFW.glfwGetCursorPos(mc.getWindow().getWindow(),x,y);check("cursor_restored",Math.abs(x[0]-300)<.01&&Math.abs(y[0]-200)<.01&&osCursor().equals(orbitPress),Arrays.toString(new double[]{x[0],y[0]})+" OS="+osCursor());check("orbit_yaw_changed",RobloxCamera.INSTANCE.getYaw()!=orbitYaw,RobloxCamera.INSTANCE.getYaw());}
        if(ticks==180)server(mc,p->{p.getInventory().setItem(4,new ItemStack(Items.DIRT,64));p.getInventory().selected=4;((com.roblocraft.EquipState)p).robloxUnequipped(false);});
        if(ticks==185){com.roblocraft.client.EquipClient.set(false);RobloxCamera.INSTANCE.setView(140,18,18);RobloxAutotest.pickAt(mc,mc.player.position().add(0,-.001,1));var hit=(net.minecraft.world.phys.BlockHitResult)mc.hitResult;placedAt=hit.getBlockPos().relative(hit.getDirection());dirtBefore=mc.player.getInventory().getItem(4).getCount();cursor(mc,mc.mouseHandler.xpos(),mc.mouseHandler.ypos());mouse(mc).robloxPress(mc.getWindow().getWindow(),1,GLFW.GLFW_PRESS,0);mouse(mc).robloxPress(mc.getWindow().getWindow(),1,GLFW.GLFW_RELEASE,0);}
        if(ticks==190)server(mc,p->check("rmb_tap_one_block",p.serverLevel().getBlockState(placedAt).is(Blocks.DIRT)&&p.getInventory().getItem(4).getCount()==dirtBefore-1,p.getInventory().getItem(4).getCount()));
        if(ticks==194){RobloxAutotest.pickAt(mc,mc.player.position().add(1,-.001,1));cursor(mc,mc.mouseHandler.xpos(),mc.mouseHandler.ypos());dirtBefore=mc.player.getInventory().getItem(4).getCount();nativeMouse(0,0,0,8);}
        if(ticks==195)nativeMouse(30,0,0,1);
        if(ticks==198)nativeMouse(0,0,0,16);
        if(ticks==202)server(mc,p->check("rmb_drag_no_block",p.getInventory().getItem(4).getCount()==dirtBefore,p.getInventory().getItem(4).getCount()));
        if(ticks==205){CoreGui.select(4);check("normal_item_unequip",mc.player.getMainHandItem().isEmpty()&&!mc.player.getInventory().getItem(4).isEmpty(),mc.player.getMainHandItem());CoreGui.select(4);}

        if(ticks==210)server(mc,p->p.getInventory().setItem(4,new ItemStack(Items.SHIELD)));
        if(ticks==214)cursor(mc,400,250);
        if(ticks==215){cursor(mc,400,250);mouse(mc).robloxPress(mc.getWindow().getWindow(),1,GLFW.GLFW_PRESS,0);holdYaw=RobloxCamera.INSTANCE.getYaw();}
        if(ticks==223){check("rmb_hold_using",mc.player.isUsingItem(),mc.player.getUseItem());double x=mc.mouseHandler.xpos()+40,y=mc.mouseHandler.ypos();GLFW.glfwSetCursorPos(mc.getWindow().getWindow(),x,y);mouse(mc).robloxMove(mc.getWindow().getWindow(),x,y);}
        if(ticks==226){check("rmb_hold_movement_keeps_use",mc.player.isUsingItem()&&RobloxCamera.INSTANCE.getYaw()==holdYaw,mc.player.isUsingItem()+","+RobloxCamera.INSTANCE.getYaw());server(mc,p->check("rmb_hold_server",p.isUsingItem(),p.getUseItem()));}
        if(ticks==228){mouse(mc).robloxPress(mc.getWindow().getWindow(),1,GLFW.GLFW_RELEASE,0);check("rmb_hold_release",!mc.player.isUsingItem(),mc.player.isUsingItem());}
        if(ticks==235)com.roblocraft.client.EquipClient.set(true);
        if(ticks==237){server(mc,p->{var end=p.server.getLevel(net.minecraft.world.level.Level.END);for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++){end.setBlockAndUpdate(new BlockPos(x,60,z),Blocks.BEDROCK.defaultBlockState());for(int y=61;y<=66;y++)end.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());}p.teleportTo(end,.5,61,.5,0,0);check("dimension_clears_server",!com.roblocraft.EquipState.unequipped(p),p.getMainHandItem());});awaiting=()->mc.level.dimension()==net.minecraft.world.level.Level.END;awaitDeadline=System.nanoTime()+30_000_000_000L;}
        if(ticks==250){check("dimension_clears_client",mc.level.dimension()==net.minecraft.world.level.Level.END&&!com.roblocraft.EquipState.unequipped(mc.player),mc.level.dimension());}
        if(ticks==255)server(mc,p->p.teleportTo(p.server.overworld(),.5,-60,.5,0,0));
        if(ticks==265){BubbleChat.clear();server(mc,p->{var mob=net.minecraft.world.entity.EntityType.ZOMBIE.create(p.serverLevel());mob.setPos(2,-60,1);mob.setNoAi(true);mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD,new ItemStack(Items.LEATHER_HELMET));mob.setCustomName(Component.literal("Named witness"));mob.setCustomNameVisible(true);mob.setHealth(10);mob.setInvulnerable(true);p.serverLevel().addFreshEntity(mob);});}
        if(ticks==273){RobloxCamera.INSTANCE.setView(180,12,24);shot(mc,"named-mob");}
        if(ticks==286)mc.getToasts().clear();
        // Sampled 1.5 s after the teleport back from the End so the Roblox loading fade has finished over the HUD.
        if(ticks==287){try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){notificationBaseline=image.getPixelRGBA(UiDraw.width()-200,36+Math.round(.5f*(UiDraw.height()-36))+Math.round(.42f*(UiDraw.height()-36))-68+4);}}
        if(ticks==288){server(mc,p->{var holder=p.server.getAdvancements().get(net.minecraft.resources.ResourceLocation.withDefaultNamespace("story/mine_stone"));for(var criterion:holder.value().criteria().keySet())p.getAdvancements().revoke(holder,criterion);for(var criterion:holder.value().criteria().keySet())p.getAdvancements().award(holder,criterion);});}
        if(ticks==299){try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){int pixel=image.getPixelRGBA(UiDraw.width()-200,36+Math.round(.5f*(UiDraw.height()-36))+Math.round(.42f*(UiDraw.height()-36))-68+4);check("notification_frame",pixel!=notificationBaseline&&((pixel&255)<(notificationBaseline&255)),Integer.toHexString(pixel)+" before="+Integer.toHexString(notificationBaseline));}shot(mc,"badge-notification");}
        if(ticks==275)server(mc,p->p.getInventory().setItem(4,new ItemStack(Items.DIAMOND_PICKAXE)));
        if(ticks==280){mc.player.getInventory().selected=4;com.roblocraft.client.EquipClient.set(true);check("unequipped_mining_tool",mc.player.getDestroySpeed(Blocks.STONE.defaultBlockState())==1&&!mc.player.hasCorrectToolForDrops(Blocks.STONE.defaultBlockState()),mc.player.getDestroySpeed(Blocks.STONE.defaultBlockState()));RobloxAutotest.pickAt(mc,mc.player.position().add(0,8,4));((com.roblocraft.mixin.client.MinecraftAccess)mc).robloxPick();check("pick_miss_keeps_unequip",com.roblocraft.EquipState.unequipped(mc.player),mc.hitResult);}
        // Vanilla divides the destroy speed by 5 while the server thinks the player is airborne, and that flag is only as fresh as the client's last movement packet; the check is about the pickaxe not counting, so take the airborne penalty out.
        if(ticks==283)server(mc,p->{float speed=p.getDestroySpeed(Blocks.STONE.defaultBlockState())*(p.onGround()?1:5);check("unequipped_mining_tool_server",speed==1&&!p.hasCorrectToolForDrops(Blocks.STONE.defaultBlockState()),speed);});
        if(ticks==285)server(mc,p->{p.getInventory().setItem(5,new ItemStack(Items.DIRT,64));p.serverLevel().setBlockAndUpdate(new BlockPos(1,-60,1),Blocks.DIRT.defaultBlockState());});
        if(ticks==292){RobloxCamera.INSTANCE.setView(140,18,18);RobloxAutotest.pickAt(mc,new net.minecraft.world.phys.Vec3(1.5,-59.001,1.5));((com.roblocraft.mixin.client.MinecraftAccess)mc).robloxPick();check("pick_block_equips",!com.roblocraft.EquipState.unequipped(mc.player)&&mc.player.getInventory().selected==5,"slot="+mc.player.getInventory().selected+" hit="+mc.hitResult.getType()+" hand="+mc.player.getMainHandItem());}
        if(ticks==300){front(mc);RobloxCamera.INSTANCE.setView(0,0,.5);}
        if(ticks==301||ticks==303)nativeMouse(0,0,-120,0x800);
        if(ticks==305){check("wheel_exits_first_person",!RobloxCamera.INSTANCE.firstPerson()&&mc.options.getCameraType()==CameraType.THIRD_PERSON_BACK,"firstPerson="+RobloxCamera.INSTANCE.firstPerson()+" type="+mc.options.getCameraType());RobloxCamera.INSTANCE.setView(140,18,18);com.roblocraft.client.EquipClient.set(true);}
        if(ticks==307)server(mc,p->{p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND,new ItemStack(Items.TOTEM_OF_UNDYING));});
        if(ticks==292){server(mc,p->{p.getInventory().setItem(4,new ItemStack(Items.DIRT,12));p.getInventory().selected=4;((com.roblocraft.EquipState)p).robloxUnequipped(false);});}
        if(ticks==296){mc.player.getInventory().selected=4;com.roblocraft.client.EquipClient.set(false);CoreGui.key(GLFW.GLFW_KEY_T,GLFW.GLFW_PRESS);check("backspace_typing_ignored",!CoreGui.key(GLFW.GLFW_KEY_BACKSPACE,GLFW.GLFW_PRESS),mc.screen);mc.setScreen(null);check("backspace_key_handled",CoreGui.key(GLFW.GLFW_KEY_BACKSPACE,GLFW.GLFW_PRESS),mc.player.getMainHandItem());}
        if(ticks==299)server(mc,p->check("backspace_stack_removed",p.getInventory().getItem(4).isEmpty(),p.getInventory().getItem(4)));
        if(ticks>=310&&ticks<400)CursorInteractionProbe.tick(mc,ticks-310);
        if(ticks==394){mc.getWindow().toggleFullScreen();mc.options.fullscreen().set(mc.getWindow().isFullscreen());front(mc);RobloxCamera.INSTANCE.setView(140,18,18);}
        if(ticks==395){cursor(mc,300,200);orbitPress=osCursor();nativeMouse(0,0,0,8);}
        if(ticks==396)nativeMouse(30,0,0,1);
        if(ticks==398){var camera=RobloxCamera.INSTANCE;check("fullscreen_orbit_press_point",mc.getWindow().getWidth()==monitor().width()&&mc.getWindow().getHeight()==monitor().height()&&camera.orbitGrab()&&camera.cursorX()==300&&camera.cursorY()==200&&osCursor().equals(orbitPress),"size="+mc.getWindow().getWidth()+"x"+mc.getWindow().getHeight()+" OS="+osCursor()+" press="+orbitPress);shot(mc,"right-drag-fullscreen");nativeMouse(0,0,0,16);}
        if(ticks==400){check("fullscreen_cursor_restored",osCursor().equals(orbitPress),osCursor()+" press="+orbitPress);mc.getWindow().toggleFullScreen();mc.options.fullscreen().set(mc.getWindow().isFullscreen());resetAt=System.nanoTime();ClientPlayNetworking.send(new com.roblocraft.ui.ResetPayload());}
        if(ticks==405){check("reset_kills",mc.player.isDeadOrDying(),mc.player.getHealth());check("no_death_screen",mc.screen==null,mc.screen);}
        if(ticks>405&&mc.player.isAlive()&&!finished){finished=true;double delay=(System.nanoTime()-resetAt)/1e9;check("reset_respawn",delay>=5&&delay<8,delay);check("respawn_clears_unequip",!com.roblocraft.EquipState.unequipped(mc.player),mc.player.getMainHandItem());check("wo_synced",CoreGui.STATS.get(owner).wos()>0,CoreGui.STATS.get(owner));server(mc,p->com.roblocraft.HungerRule.set(p.server,com.roblocraft.HungerRule.DEFAULT));UiConfig.followCamera=previousFollow;UiConfig.cameraMode=previousCameraMode;UiConfig.shiftLockEnabled=previousShift;UiConfig.graphicsAutomatic=previousAutomatic;UiConfig.graphicsQuality=previousQuality;mc.options.renderDistance().set(previousDistance);mc.options.graphicsMode().set(previousGraphics);UiConfig.save();mc.options.save();AutotestResults.finish("ui");mc.stop();}
        if(ticks>660){AutotestResults.fail("ui","timeout",ticks);mc.stop();}
    }
    private static void clickSetting(Minecraft mc,RobloxMenu screen,int row,int localX){double scale=UiConfig.scale()/mc.getWindow().getGuiScale();int top=UiDraw.height()>800?UiDraw.height()/2-360:(int)(UiDraw.height()*.05);double x=(UiDraw.width()/2-400+298+localX+5)*scale,y=(top+60+row*50+25)*scale;screen.mouseClicked(x,y,0);screen.mouseReleased(x,y,0);}
    private static java.util.List<net.minecraft.world.entity.Entity> snapshot(net.minecraft.server.level.ServerLevel level){var result=new java.util.ArrayList<net.minecraft.world.entity.Entity>();for(var entity:level.getAllEntities())if(entity!=null)result.add(entity);return result;}
}
