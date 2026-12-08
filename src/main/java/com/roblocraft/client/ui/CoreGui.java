package com.roblocraft.client.ui;

import com.roblocraft.client.RobloxPlayerState;
import com.roblocraft.client.roblox.RobloxNames;
import com.roblocraft.client.ui.modern.*;
import com.roblocraft.ui.*;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.*;

import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;

public final class CoreGui {
    public enum Kind{NORMAL,TEAM,WHISPER_TO,WHISPER_FROM,INFO}
    public record Message(String name,String body,long time,Kind kind,String prefix){
        public Message(String name,String body,long time,Kind kind){this(name,body,time,kind,null);}
        public String plainBody(){return prefix==null?body:com.roblocraft.client.ui.modern.ChatRichText.plain(body);}
    }
    public static final List<Message> MESSAGES=ChatWindow.MESSAGES;
    public static final LeaderStats STATS=new LeaderStats();
    public static boolean players=true,chat=true,topbarEnabled=true;
    public static boolean health=true,backpack=true,emotes=true,avatarContextMenu=true,chatEnabled=true,playerListEnabled=true;
    public static long damageTime=-1,lastChat=System.nanoTime();
    public static boolean pendingChat;
    private static final List<Runnable> INSET_LISTENERS=new ArrayList<>();
    public static void vanillaLine(net.minecraft.network.chat.Component line){if(pendingChat){pendingChat=false;return;}add("",RobloxNames.system(line).getString());}
    private static float lastHealth=-1,lastMax;
    private static UUID healthOwner;
    private static int lastXp=-1;
    private static long xpChanged;
    public static int scroll;
    private static int columns(){return com.roblocraft.client.LuauClient.scriptStats()?com.roblocraft.client.LuauClient.columns().size():com.roblocraft.luau.client.VisualLighting.placeMaterials()?0:3;}
    public static int statColumns(){return columns();}
    private static String armed;
    private static boolean hurt;
    public static int listScroll;
    private static final long[] wheelAt=new long[2];
    private static final double[] wheelMult={1,1};
    private static final LinkedHashSet<String> TEAM_ORDER=new LinkedHashSet<>();
    public static void teamPacket(net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket packet){if(packet.getTeamAction()==net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket.Action.ADD)TEAM_ORDER.add(packet.getName());else if(packet.getTeamAction()==net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket.Action.REMOVE)TEAM_ORDER.remove(packet.getName());}
    public static boolean robloxMode(){return RobloxPlayerState.INSTANCE.isEnabled()&&Minecraft.getInstance().player!=null;}
    public static boolean active(){return UiConfig.robloxUi&&robloxMode();}
    public static boolean modern(){return UiStyle.modern();}
    public static int inset(){return !topbarEnabled?0:UiStyle.modern()?58:36;}
    public static com.roblocraft.luau.env.types.RbxRect topbarInset(){float w=UiDraw.width();int left=!topbarEnabled?0:modern()?ModernTopBar.insetLeft():backpack?150:chatEnabled?100:50;return new com.roblocraft.luau.env.types.RbxRect(Math.min(left,w),0,w,inset());}
    public static void onInsetChanged(Runnable listener){INSET_LISTENERS.add(listener);}
    public static void insetChanged(){for(var l:List.copyOf(INSET_LISTENERS))l.run();}
    public static void setTopbarEnabled(boolean enabled){if(topbarEnabled==enabled)return;topbarEnabled=enabled;insetChanged();}
    public static void initialize(){
        UiConfig.load();
        if(UiStyle.modern())ModernAssets.ensure();
        ClientPlayNetworking.registerGlobalReceiver(com.roblocraft.DoomspireRulePayload.TYPE,(p,c)->c.client().execute(()->com.roblocraft.DoomspireRule.applyRemote(p.doomspire())));
        ClientPlayNetworking.registerGlobalReceiver(com.roblocraft.DebrisRulePayload.TYPE,(p,c)->c.client().execute(()->com.roblocraft.DebrisRule.applyRemote(p.debris())));
        HudRenderCallback.EVENT.register((g,d)->render(g));
        ClientPlayNetworking.registerGlobalReceiver(StatsPayload.TYPE,(p,c)->{STATS.set(p.player(),p.kos(),p.wos());STATS.level(p.player(),p.level());});
        ClientReceiveMessageEvents.CHAT.register((message,signed,sender,params,time)->{
            String type=params.chatType().unwrapKey().map(k->k.location().getPath()).orElse("chat");String body=signed==null?message.getString():signed.signedContent();
            Kind kind=type.equals("msg_command_incoming")?Kind.WHISPER_FROM:type.equals("msg_command_outgoing")?Kind.WHISPER_TO:type.startsWith("team_msg_command")?Kind.TEAM:Kind.NORMAL;
            String name=sender==null?"":RobloxNames.name(sender.getId(),sender.getName());
            if(kind==Kind.WHISPER_TO){String raw=params.targetName().map(Component::getString).orElse("");var found=ChatInput.find(raw);name=found==null?raw:RobloxNames.name(found.getProfile().getId(),found.getProfile().getName());}
            pendingChat=true;if(kind!=Kind.WHISPER_TO&&ChatInput.hidden(name))return;
            add(name,body,kind,false);if(sender!=null&&kind==Kind.NORMAL){BubbleChat.add(sender.getId(),body);ModernBubbleChat.add(sender.getId(),body);}
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc->{GameSettings.tick();SurvivalHud.tick(mc);if(mc.player==null){lastHealth=-1;healthOwner=null;return;}legacyMode(mc);if(!mc.player.getUUID().equals(healthOwner)){healthOwner=mc.player.getUUID();lastHealth=-1;}if(lastXp!=mc.player.totalExperience){if(lastXp>=0)xpChanged=System.nanoTime();lastXp=mc.player.totalExperience;}float health=mc.player.getHealth();if(lastHealth>=0&&lastMax==mc.player.getMaxHealth()&&lastHealth-health>=.05f*mc.player.getMaxHealth()&&health!=mc.player.getMaxHealth())damageTime=System.nanoTime();lastHealth=health;lastMax=mc.player.getMaxHealth();});
        ClientPlayConnectionEvents.DISCONNECT.register((h,c)->{ChatWindow.disconnect();ModernChat.disconnect();ChatInput.clear();STATS.clear();TEAM_ORDER.clear();BubbleChat.clear();ModernBubbleChat.clear();ModernPlayerList.reset();ModernTopBar.reset();RobloxNotifications.clear();SurvivalHud.reset();com.roblocraft.HungerRule.applyRemote(com.roblocraft.HungerRule.DEFAULT);com.roblocraft.DebrisRule.applyRemote(com.roblocraft.DebrisRule.DEFAULT);com.roblocraft.DoomspireRule.applyRemote(com.roblocraft.DoomspireRule.DEFAULT);players=true;chat=true;topbarEnabled=true;health=true;backpack=true;emotes=true;avatarContextMenu=true;chatEnabled=true;playerListEnabled=true;damageTime=-1;lastXp=-1;xpChanged=0;UiStyle.leaveWorld();});
        ClientPlayConnectionEvents.JOIN.register((h,sender,c)->{placeWorldStyle(c);ChatWindow.join();ModernChat.join();});
        AvatarContextMenu.initialize();SelfView.initialize();
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc->RobloxCursors.close());
    }
    private static void placeWorldStyle(Minecraft mc){
        try{
            var server=mc.getSingleplayerServer();if(server==null)return;
            var root=server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize();
            var place=root.resolve("roblocraft").resolve("place.json");if(!java.nio.file.Files.isRegularFile(place))return;
            var json=com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(place)).getAsJsonObject();
            String style=json.has("uiStyle")?json.get("uiStyle").getAsString():json.has("settings")&&json.getAsJsonObject("settings").has("uiStyle")?json.getAsJsonObject("settings").get("uiStyle").getAsString():null;
            if(style!=null)UiStyle.enterWorld(root.getFileName().toString(),UiConfig.Style.parse(style));
        }catch(Exception ignored){}
    }
    static int nameColor(String name){var mc=Minecraft.getInstance();var team=mc.level==null?null:mc.level.getScoreboard().getPlayersTeam(profileName(name));return team!=null&&team.getColor().getColor()!=null?team.getColor().getColor():UiMath.nameColor(name);}
    public static int playerNameColor(String name){return nameColor(name);}
    private static String profileName(String name){var mc=Minecraft.getInstance();if(mc.getConnection()!=null)for(var p:mc.getConnection().getOnlinePlayers())if(RobloxNames.name(p.getProfile().getId(),p.getProfile().getName()).equals(name))return p.getProfile().getName();return name;}
    public static boolean legacyChat(){
        var env=com.roblocraft.luau.client.ClientHost.env();
        return com.roblocraft.luau.env.LegacyChat.clientActive(env)&&Minecraft.getInstance().player!=null&&com.roblocraft.RobloxServer.enabled(Minecraft.getInstance().player);
    }
    static void legacyMode(Minecraft mc){
        var env=com.roblocraft.luau.client.ClientHost.env();
        if(!com.roblocraft.luau.env.LegacyChat.clientActive(env)||mc.player==null||env.localPlayer==null)return;
        boolean roblox=com.roblocraft.RobloxServer.enabled(mc.player);
        var pg=env.localPlayer.findFirstChild("PlayerGui",false);
        if(pg==null)return;
        for(var child:new ArrayList<>(pg.children())){
            if(!(child instanceof com.roblocraft.luau.env.GuiClasses.GuiInstance g)||!g.isA("LayerCollector"))continue;
            if(!child.name().equals("Chat")&&!child.name().equals("BubbleChat"))continue;
            Object current=g.value("Enabled");
            if(current instanceof Boolean b&&b==roblox)continue;
            g.set("Enabled",roblox);
            child.changed("Enabled");
        }
    }
    public static void add(String name,String body){add(name,body,Kind.NORMAL,false);}
    public static void add(String name,String body,Kind kind,boolean silently){add(name,body,kind,silently,null);}
    public static void add(String name,String body,Kind kind,boolean silently,String prefix){ChatWindow.add(name,body,kind,silently,prefix);ModernChat.added(silently);}
    public static void system(String text){add("",text,Kind.INFO,false);}
    public static void select(int index){var mc=Minecraft.getInstance();if(mc.player==null||index<0||index>=36)return;var inventory=mc.player.getInventory();var tool=com.roblocraft.luau.client.ToolClient.from(inventory.getItem(index));if(tool!=null){boolean on=!tool.equipped();if(index<9)inventory.selected=index;com.roblocraft.client.EquipClient.set(!on);com.roblocraft.luau.client.ToolClient.select(tool,on);return;}if(index>=9)return;var next=new EquipSelection(inventory.selected,com.roblocraft.EquipState.unequipped(mc.player)).select(index);inventory.selected=next.slot();com.roblocraft.client.EquipClient.set(next.unequipped());var held=com.roblocraft.luau.client.ToolClient.held();if(held!=null)com.roblocraft.luau.client.ToolClient.select(held,false);}
    public static void pressSlot(int key){var mc=Minecraft.getInstance();int slot=com.roblocraft.luau.client.ToolClient.hotbarSlot(key);if(mc.player!=null&&slot>=0&&!mc.player.getInventory().getItem(slot).isEmpty())select(slot);}
    public static net.minecraft.client.gui.screens.Screen menuScreen(){return modern()?new ModernMenu():new RobloxMenu();}
    public static boolean menuOpen(net.minecraft.client.gui.screens.Screen screen){return screen instanceof RobloxMenu||screen instanceof ModernMenu;}
    private static boolean held(long window,int a,int b){return GLFW.glfwGetKey(window,a)==GLFW.GLFW_PRESS||GLFW.glfwGetKey(window,b)==GLFW.GLFW_PRESS;}
    public static boolean key(int key,int action){var mc=Minecraft.getInstance();if(mc.screen!=null||action!=GLFW.GLFW_PRESS)return false;
        if(avatarContextMenu&&AvatarContextMenu.key(key))return true;
        if(!active())return false;
        if(modern()){
            long window=mc.getWindow().getWindow();boolean alt=held(window,GLFW.GLFW_KEY_LEFT_ALT,GLFW.GLFW_KEY_RIGHT_ALT),chord=held(window,GLFW.GLFW_KEY_LEFT_CONTROL,GLFW.GLFW_KEY_RIGHT_CONTROL)&&held(window,GLFW.GLFW_KEY_LEFT_SHIFT,GLFW.GLFW_KEY_RIGHT_SHIFT);
            if(key==GLFW.GLFW_KEY_1&&alt){ModernWindows.screenshot();return true;}
            if(key==GLFW.GLFW_KEY_F7&&chord){mc.getDebugOverlay().toggleOverlay();return true;}
        }
        if(key>=GLFW.GLFW_KEY_1&&key<=GLFW.GLFW_KEY_9){pressSlot(key-GLFW.GLFW_KEY_1);return true;}
        if(key==GLFW.GLFW_KEY_0){pressSlot(9);return true;}
        if(key==GLFW.GLFW_KEY_PRINT_SCREEN){net.minecraft.client.Screenshot.grab(mc.gameDirectory,mc.getMainRenderTarget(),m->mc.execute(()->RobloxNotifications.message("Screenshot saved",2)));return true;}
        if(key==GLFW.GLFW_KEY_F10){int before=GameSettings.step(GameSettings.GRAPHICS_QUALITY);GameSettings.setStep(GameSettings.GRAPHICS_QUALITY,before+(GLFW.glfwGetKey(mc.getWindow().getWindow(),GLFW.GLFW_KEY_LEFT_SHIFT)==GLFW.GLFW_PRESS||GLFW.glfwGetKey(mc.getWindow().getWindow(),GLFW.GLFW_KEY_RIGHT_SHIFT)==GLFW.GLFW_PRESS?-1:1));int after=GameSettings.step(GameSettings.GRAPHICS_QUALITY);if(after!=before)RobloxNotifications.post("Graphics Quality",(after>before?"Increased":"Decreased")+" to ("+after+")",2);return true;}
        if(modern()){
            switch(key){case GLFW.GLFW_KEY_BACKSPACE:break;case GLFW.GLFW_KEY_TAB:if(playerListEnabled)players=!players;return true;case GLFW.GLFW_KEY_GRAVE_ACCENT:if(backpack)mc.setScreen(new BackpackScreen());return true;case GLFW.GLFW_KEY_ESCAPE:if(ModernTopBar.submenuOpen()){ModernTopBar.closeSubmenu();return true;}if(ModernPlayerList.dropdownOpen()){ModernPlayerList.closeDropdown();return true;}if(mc.player.isAlive())mc.setScreen(ModernMenu.keyboard());return true;case GLFW.GLFW_KEY_SLASH:if(legacyChat()){com.roblocraft.luau.env.LegacyChat.focus(com.roblocraft.luau.client.ClientHost.env());return true;}if(!ChatWindow.slashHotkey())return false;if(chatEnabled)ModernChat.open('/');return true;case GLFW.GLFW_KEY_PAGE_UP:case GLFW.GLFW_KEY_PAGE_DOWN:case GLFW.GLFW_KEY_HOME:case GLFW.GLFW_KEY_END:return ModernChat.pagingKey(key);default:break;}
            if(key!=GLFW.GLFW_KEY_BACKSPACE)return false;
        }
        if(legacyChat()&&(key==GLFW.GLFW_KEY_T||key==GLFW.GLFW_KEY_SLASH)){com.roblocraft.luau.env.LegacyChat.focus(com.roblocraft.luau.client.ClientHost.env());return true;}
        switch(key){case GLFW.GLFW_KEY_BACKSPACE:if(com.roblocraft.luau.client.ToolClient.drop())return true;if(!mc.player.getMainHandItem().isEmpty()){if(mc.player.getMainHandItem().getItem() instanceof com.roblocraft.gear.GearItem gear&&!gear.kind.canBeDropped())com.roblocraft.client.EquipClient.set(true);else mc.player.drop(true);}return true;case GLFW.GLFW_KEY_TAB:if(playerListEnabled)players=!players;return true;case GLFW.GLFW_KEY_GRAVE_ACCENT:if(backpack)mc.setScreen(new BackpackScreen());return true;case GLFW.GLFW_KEY_ESCAPE:if(mc.player.isAlive())mc.setScreen(new RobloxMenu());return true;case GLFW.GLFW_KEY_T:case GLFW.GLFW_KEY_SLASH:if(key==GLFW.GLFW_KEY_SLASH&&!ChatWindow.slashHotkey())return false;if(chatEnabled)ChatWindow.open(key==GLFW.GLFW_KEY_T?'t':'/');return true;case GLFW.GLFW_KEY_PAGE_UP:case GLFW.GLFW_KEY_PAGE_DOWN:case GLFW.GLFW_KEY_HOME:case GLFW.GLFW_KEY_END:return ChatWindow.pagingKey(key);default:return false;}}
    public static boolean click(double mouseX,double mouseY,int button){armed=null;var mc=Minecraft.getInstance();if(!active()||mc.screen!=null||button!=0||mc.options.hideGui||mc.mouseHandler.isMouseGrabbed())return false;int x=(int)(mouseX*mc.getWindow().getWidth()/mc.getWindow().getScreenWidth()/UiConfig.scale()),y=(int)(mouseY*mc.getWindow().getHeight()/mc.getWindow().getScreenHeight()/UiConfig.scale());
        if(modern()){
            String t=target(x,y);
            if(ModernTopBar.submenuOpen()&&(t==null||!t.startsWith("sub:")&&!t.equals("nine")))ModernTopBar.closeSubmenu();
            if(ModernPlayerList.dropdownOpen()&&(t==null||!t.startsWith("drop:")))ModernPlayerList.closeDropdown();
            if(t!=null){ModernChat.closeMenu();armed=t;ModernTopBar.pressed(t);return true;}
            if(emotes&&EmoteWheelScreen.bannerClick(x,y))return true;
            if(!legacyChat()&&ModernChat.click(x,y))return true;
            return false;
        }
        if(y<inset()){String t=target(x,y);if(t==null)return false;armed=t;return true;}
        if(emotes&&EmoteWheelScreen.bannerClick(x,y))return true;
        String t=target(x,y);if(t!=null){armed=t;return true;}
        if(!legacyChat()&&ChatWindow.click(x,y))return true;
        return false;
    }
    public static int uiX(double mouseX){var w=Minecraft.getInstance().getWindow();return (int)(mouseX*w.getWidth()/w.getScreenWidth()/UiConfig.scale());}
    public static int uiY(double mouseY){var w=Minecraft.getInstance().getWindow();return (int)(mouseY*w.getHeight()/w.getScreenHeight()/UiConfig.scale());}
    static String target(int x,int y){
        int w=UiDraw.width(),h=UiDraw.height();
        if(modern()){
            String t=ModernTopBar.target(x,y);if(t!=null)return t;
            if(ModernPlayerList.dropdownOpen()){String d=ModernPlayerList.dropdownTarget(x,y);if(d!=null)return d;}
            if(players){String close=ModernPlayerList.headerTarget(x,y);if(close!=null)return close;}
            var slots=hotbar();int left=(w-(slots.size()*65-5))/2;if(y>=h-65&&y<h-5&&x>=left){int i=(x-left)/65;if(i<slots.size()&&(x-left)%65<60)return "slot"+slots.get(i);}
            if(players){var row=ModernPlayerList.rowAt(x,y);if(row!=null)return "row"+row;}
            return null;
        }
        if(y<inset()){if(x<50)return "menu";if(x<100)return chatEnabled?"chat":null;if(x<150)return backpack?"pack":null;if(x>=w-77*columns()-170)return "list";return null;}
        if(shiftLockButton()&&in(x,y,12,h-44,31,31))return "lock";
        var slots=hotbar();int left=(w-(slots.size()*65-5))/2;if(y>=h-65&&y<h-5&&x>=left){int i=(x-left)/65;if(i<slots.size()&&(x-left)%65<60)return "slot"+slots.get(i);}
        if(players){var row=rowAt(x,y);if(row!=null)return "row"+row;}
        return null;
    }
    public static boolean overHud(int x,int y){
        if(!active()||Minecraft.getInstance().options.hideGui)return false;
        if(modern())return ModernTopBar.over(x,y)||target(x,y)!=null||(players&&ModernPlayerList.over(x,y))||(!legacyChat()&&ModernChat.over(x,y));
        return y<inset()||target(x,y)!=null||overList(x,y)||(chat&&!legacyChat()&&x<chatWidth()&&y>=inset()+2&&y<chatBottom()+32);
    }
    public static boolean release(double mouseX,double mouseY,int button){
        if(button!=0||armed==null)return false;String t=armed;armed=null;var mc=Minecraft.getInstance();ModernTopBar.pressed(null);
        if(active()&&mc.screen==null&&t.equals(target(uiX(mouseX),uiY(mouseY))))fire(t);return true;
    }
    static void fire(String t){var mc=Minecraft.getInstance();
        if(modern()){
            if(ModernTopBar.fire(t))return;
            if(t.startsWith("drop:")){ModernPlayerList.fire(t.substring(5));return;}
            switch(t){case "lock"->com.roblocraft.client.camera.RobloxCamera.INSTANCE.shiftLock();case "listclose"->players=false;default->{if(t.startsWith("slot"))select(Integer.parseInt(t.substring(4)));else if(t.startsWith("row"))ModernPlayerList.toggleDropdown(UUID.fromString(t.substring(3)));}}
            return;
        }
        switch(t){case "menu"->mc.setScreen(new RobloxMenu());case "chat"->{if(chatEnabled){if(legacyChat())com.roblocraft.luau.env.LegacyChat.toggle(com.roblocraft.luau.client.ClientHost.env());else toggleChat();}}case "pack"->{if(backpack)mc.setScreen(new BackpackScreen());}case "list"->{if(playerListEnabled)players=!players;}case "lock"->com.roblocraft.client.camera.RobloxCamera.INSTANCE.shiftLock();
            default->{if(t.startsWith("slot"))select(Integer.parseInt(t.substring(4)));else if(t.startsWith("row")&&avatarContextMenu)AvatarContextMenu.togglePlayer(UUID.fromString(t.substring(3)));}}
    }
    public static void toggleChat(){chat=!chat;if(modern())ModernChat.toggled();}
    public static void sendNotification(Object value){
        if(!(value instanceof com.roblocraft.luau.vm.LuaTable t))return;
        Object title=t.get("Title"),text=t.get("Text"),duration=t.get("Duration");
        RobloxNotifications.post(title==null?"":title.toString(),text==null?"":text.toString(),duration instanceof Number n?n.doubleValue():5);
    }
    private static boolean in(int x,int y,int bx,int by,int w,int h){return x>=bx&&y>=by&&x<bx+w&&y<by+h;}
    public static boolean shiftLockButton(){return UiConfig.shiftLockEnabled&&com.roblocraft.client.camera.RobloxCamera.INSTANCE.active();}
    public static List<Integer> hotbar(){List<Integer> slots=new ArrayList<>();var mc=Minecraft.getInstance();if(mc.player!=null)for(int i=0;i<10;i++){int slot=com.roblocraft.luau.client.ToolClient.hotbarSlot(i);if(slot>=0&&!mc.player.getInventory().getItem(slot).isEmpty())slots.add(slot);}return slots;}
    public static int chatWidth(){return modern()?ModernChat.width():ChatWindow.width();}
    public static int chatBottom(){return ChatWindow.barTop();}
    public static int chatView(){return ChatWindow.view();}
    public static void render(GuiGraphics g){var mc=Minecraft.getInstance();LuauGui.frame();if(mc.options.hideGui)return;if(!active()){if(mc.player!=null){UiDraw.begin(g);if(mc.screen==null)LuauGui.render(g);if(avatarContextMenu)AvatarContextMenu.render(g);if(emotes)EmoteWheelScreen.banner(g);UiDraw.end(g);}return;}UiDraw.begin(g);int w=UiDraw.width(),h=UiDraw.height();
        if(modern()){renderModern(g,mc,w,h);UiDraw.end(g);return;}
        if(!(mc.screen instanceof RobloxMenu)){com.roblocraft.client.roblox.RobloxNametag.render(g);if(!legacyChat())BubbleChat.render(g);}
        LuauGui.render(g);
        hurt=true;topbar(g,mc.screen instanceof RobloxMenu);hurt=false;
        if(!(mc.screen instanceof RobloxMenu)){boolean debug=mc.getDebugOverlay().showDebugScreen();if(players&&!debug)playerList(g);if(!debug&&!legacyChat())ChatWindow.hud(g);if(!debug)SurvivalHud.effects(g,mc.player);if(backpack&&!(mc.screen instanceof BackpackScreen))hotbar(g);jumpBar(g,w,h);}
        if(shiftLockButton()&&!(mc.screen instanceof RobloxMenu))UiDraw.image(g,"mouselock_"+(com.roblocraft.client.camera.RobloxCamera.INSTANCE.shiftLocked()?"on":"off"),12,h-44,31,31,31,31);
        SelfView.render(g);if(avatarContextMenu)AvatarContextMenu.render(g);if(emotes)EmoteWheelScreen.banner(g);RobloxNotifications.render(g);RobloxCursors.draw(g);UiDraw.end(g);
    }
    private static void renderModern(GuiGraphics g,Minecraft mc,int w,int h){
        boolean menu=mc.screen instanceof ModernMenu;
        if(!menu){if(UiConfig.peopleNames)com.roblocraft.client.roblox.RobloxNametag.render(g);if(!legacyChat())ModernBubbleChat.render(g);}
        LuauGui.render(g);
        if(!menu){boolean debug=mc.getDebugOverlay().showDebugScreen();if(players&&!debug)ModernPlayerList.render(g);if(!debug&&!legacyChat())ModernChat.hud(g);if(!debug)SurvivalHud.effects(g,mc.player);if(backpack&&!(mc.screen instanceof BackpackScreen))hotbar(g);jumpBar(g,w,h);}
        if(topbarEnabled){if(menu){ModernWindows.render(g,null,false);ModernWindows.captures(g,null,false);}else ModernTopBar.render(g,false);}else SelfView.render(g);
        if(avatarContextMenu)AvatarContextMenu.render(g);if(emotes)EmoteWheelScreen.banner(g);RobloxNotifications.render(g);ModernTopBar.progress(g);hurtOverlay(g);if(!menu)ModernAvatarSwitcher.overlay(g);RobloxCursors.draw(g);
    }
    private static void jumpBar(GuiGraphics g,int w,int h){
        var p=Minecraft.getInstance().player;if(p==null)return;var jumpable=p.jumpableVehicle();if(jumpable==null)return;
        float charge=p.getJumpRidingScale();boolean cooling=jumpable.getJumpCooldown()>0;int bw=200,bx=(w-bw)/2,by=h-78;
        UiDraw.fill(g,bx-2,by-2,bx+bw+2,by+10,0xFF0C0C0C);UiDraw.fill(g,bx,by,bx+bw,by+8,0xFF3A3A3A);
        if(!cooling&&charge>0)UiDraw.fill(g,bx,by,bx+Math.round(bw*Math.clamp(charge,0,1)),by+8,0xFFFFFFFF);
    }
    public static void topbar(GuiGraphics g,boolean menu){var mc=Minecraft.getInstance();int w=UiDraw.width();UiDraw.fill(g,0,0,w,36,menu?0xFF1F1F1F:0x801F1F1F);
        UiDraw.image(g,"menu/hamburger"+(menu?"down":""),9,6,32,25,32,25);if(chatEnabled){UiDraw.image(g,"chat/chat"+(chat?"down":""),61,5,28,27,28,27);ChatWindow.badge(g,61,5);}if(backpack)UiDraw.image(g,"backpack/backpack"+(mc.screen instanceof BackpackScreen?"_down":""),114,4,22,28,22,28);
        if(hurt){hurt=false;hurtOverlay(g);}
        if(mc.player==null)return;int nx=w-77*columns()-170+7,nr=nx+156;
        int armorW=health?SurvivalHud.armor(g,mc.player,nr):0;clip(g,nx,0,nr-armorW,22);UiDraw.flatText(g,RobloxNames.name(mc.player.getUUID(),mc.player.getGameProfile().getName()),nx,0,156,22,14,0xFFFFFFFF,true,XAlign.LEFT,YAlign.BOTTOM);unclip(g);int barY=health?SurvivalHud.bars(g,mc.player,nx):22;
        double xpAge=(System.nanoTime()-xpChanged)/1e9;
        if(xpChanged>0&&xpAge<3){int a=(int)(255*Math.clamp(3-xpAge,0,1));UiDraw.fill(g,nx,barY,nr,barY+2,a<<24|0xE4ECF6);UiDraw.fill(g,nx,barY,nx+Math.round(156*mc.player.experienceProgress),barY+2,a<<24|0x5A8EE9);}
        var s=STATS.get(mc.player.getUUID());String[] names={"KOs","Wipeouts","Level"};int[] values={s.kos(),s.wos(),mc.player.experienceLevel};
        boolean script=com.roblocraft.client.LuauClient.scriptStats();
        for(int i=0;i<columns();i++){int fx=w-77*columns()+2+77*i,fw=i<columns()-1?77:75;String name=script?com.roblocraft.client.LuauClient.columns().get(i):names[i];String value=script?scriptValue(mc.player.getUUID(),i,"-"):formatStat(values[i]);UiDraw.flatText(g,name,fx,4,fw,10,14,-1,false,XAlign.CENTER,YAlign.CENTER);UiDraw.flatText(g,value,fx,19,fw,10,14,-1,true,XAlign.CENTER,YAlign.CENTER);}
    }
    public static String scriptValue(UUID player,int column,String missing){String v=com.roblocraft.client.LuauClient.value(player,column);return v.isEmpty()?missing:formatStat(v);}
    public static String[] statNames(){boolean script=com.roblocraft.client.LuauClient.scriptStats();String[] out=new String[columns()];for(int i=0;i<out.length;i++)out[i]=script?com.roblocraft.client.LuauClient.columns().get(i):new String[]{"KOs","Wipeouts","Level"}[i];return out;}
    public static String statValue(net.minecraft.client.multiplayer.PlayerInfo p,int column){
        if(com.roblocraft.client.LuauClient.scriptStats())return scriptValue(p.getProfile().getId(),column,"");
        var s=STATS.get(p.getProfile().getId());return formatStat(column==0?s.kos():column==1?s.wos():s.level());
    }
    private static int iRound(double v){return (int)(v<0?-Math.round(-v):Math.round(v));}
    private static void hurtOverlay(GuiGraphics g){
        double elapsed=damageTime<0?10:(System.nanoTime()-damageTime)/1e9;if(elapsed>=10)return;
        if(modern()&&ModernAssets.texture("ui/TopBar/HurtOverlayAsset")!=null){if(elapsed<.6)ModernDraw.texture(g,"ui/TopBar/HurtOverlayAsset",0,0,UiDraw.width(),UiDraw.height(),(float)(elapsed<.1?elapsed/.1:1-(elapsed-.1)/.5),0xBB0004);return;}
        int inset=inset(),w=UiDraw.width(),gh=UiDraw.height()-inset;double scale=UiMath.damageScale(elapsed),p=(scale-1)/19;
        UiDraw.image(g,"damage_overlay_34854607",iRound(-10*w*p),inset+iRound(-10*gh*p),iRound(w*scale),iRound(gh*scale),500,375);
    }
    public static String formatStat(int value){return formatStat(String.format(Locale.ROOT,"%,d",value));}
    public static String formatStat(String text){int thin=0;for(char c:text.toCharArray())if("[iIl.,'".indexOf(c)>=0)thin++;return text.length()-thin/2<=12?text:text.substring(0,9)+"...";}
    public static void hotbar(GuiGraphics g){
        var mc=Minecraft.getInstance();var slots=hotbar();int x=(UiDraw.width()-(slots.size()*65-5))/2,y=UiDraw.height()-65;
        int mx=(int)(mc.mouseHandler.xpos()*UiDraw.width()/mc.getWindow().getScreenWidth()),my=(int)(mc.mouseHandler.ypos()*UiDraw.height()/mc.getWindow().getScreenHeight());
        for(int i:slots){
            var stack=mc.player.getInventory().getItem(i);UiDraw.slot(g,stack,i,x,y,false,mc.player.getInventory().selected==i&&!com.roblocraft.EquipState.unequipped(mc.player)&&(com.roblocraft.luau.client.ToolClient.held()==null||com.roblocraft.luau.mc.ToolBridge.id(stack)==com.roblocraft.luau.client.ToolClient.held().netId));
            if(mc.screen==null&&!mc.mouseHandler.isMouseGrabbed()&&mx>=x&&mx<x+60&&my>=y&&my<y+60)tooltip(g,stack,x,y);
            x+=65;
        }
    }
    public static void tooltip(GuiGraphics g,net.minecraft.world.item.ItemStack stack,int x,int y){
        var tool=com.roblocraft.luau.client.ToolClient.from(stack);String tip=tool instanceof com.roblocraft.luau.env.Tool t?com.roblocraft.luau.mc.LuauServer.decode(t.toolTip):stack.getHoverName().getString();if(tip.isEmpty())return;if(tip.length()>1024)tip=tip.substring(0,1024);int tw=UiDraw.width(tip,14,false)+6,tx=x+30-tw/2;
        UiDraw.fill(g,tx,y-25,tx+tw,y-9,0xff666666);UiDraw.flatText(g,tip,tx,y-25,tw,16,14,-1,false,XAlign.CENTER,YAlign.TOP);
    }
    public static java.util.List<net.minecraft.world.scores.PlayerTeam> orderedTeams(){
        var mc=Minecraft.getInstance();var teams=new ArrayList<>(mc.level.getScoreboard().getPlayerTeams());
        teams.sort(Comparator.comparingInt(t->{int index=new ArrayList<>(TEAM_ORDER).indexOf(t.getName());return index<0?Integer.MAX_VALUE:index;}));
        return teams;
    }
    public static java.util.List<net.minecraft.client.multiplayer.PlayerInfo> sortedPlayers(){
        var mc=Minecraft.getInstance();var list=new ArrayList<>(mc.getConnection().getOnlinePlayers());var teams=orderedTeams();
        if(com.roblocraft.client.LuauClient.scriptStats()){list.sort(Comparator.<net.minecraft.client.multiplayer.PlayerInfo>comparingInt(p->com.roblocraft.client.LuauClient.robloxTeams()?com.roblocraft.client.LuauClient.headerIndex(p.getProfile().getId()):p.getTeam()==null?teams.size():teams.indexOf(p.getTeam())).thenComparingInt(p->com.roblocraft.client.LuauClient.number(p.getProfile().getId(),0)==null?1:0).thenComparingDouble(p->{Double n=com.roblocraft.client.LuauClient.number(p.getProfile().getId(),0);return n==null?0:-n;}).thenComparing(p->RobloxNames.name(p.getProfile().getId(),p.getProfile().getName()).toUpperCase(Locale.ROOT)));return list;}
        list.sort(Comparator.<net.minecraft.client.multiplayer.PlayerInfo>comparingInt(p->com.roblocraft.client.LuauClient.robloxTeams()?com.roblocraft.client.LuauClient.headerIndex(p.getProfile().getId()):p.getTeam()==null?teams.size():teams.indexOf(p.getTeam())).thenComparingInt(p->-STATS.get(p.getProfile().getId()).kos()).thenComparing(p->RobloxNames.name(p.getProfile().getId(),p.getProfile().getName()).toUpperCase(Locale.ROOT)));return list;
    }
    public record ListRow(net.minecraft.client.multiplayer.PlayerInfo player,net.minecraft.world.scores.PlayerTeam team,boolean header,int top,int rgb,String title,String key){
        ListRow(net.minecraft.client.multiplayer.PlayerInfo player,net.minecraft.world.scores.PlayerTeam team,boolean header,int top){this(player,team,header,top,-1,null,null);}
    }
    private static List<ListRow> listRows(){return listRows(26,20);}
    public static List<ListRow> listRows(int playerPitch,int headerPitch){
        var mc=Minecraft.getInstance();List<ListRow> rows=new ArrayList<>();var list=sortedPlayers();if(com.roblocraft.client.LuauClient.robloxTeams())return robloxRows(list,playerPitch,headerPitch);var teams=orderedTeams();int top=0;
        if(teams.isEmpty()){for(var p:list){rows.add(new ListRow(p,null,false,top));top+=playerPitch;}return rows;}
        if(list.stream().anyMatch(p->p.getTeam()==null))teams.add(null);
        for(var team:teams){rows.add(new ListRow(null,team,true,top));top+=headerPitch;for(var p:list)if(p.getTeam()==team){rows.add(new ListRow(p,team,false,top));top+=playerPitch;}}
        return rows;
    }
    private static List<ListRow> robloxRows(List<net.minecraft.client.multiplayer.PlayerInfo> list,int playerPitch,int headerPitch){
        List<ListRow> rows=new ArrayList<>();int top=0;var headers=com.roblocraft.client.LuauClient.headers();
        for(var h:headers){rows.add(new ListRow(null,null,true,top,h.rgb(),h.name(),h.colorName()));top+=headerPitch;for(var p:list)if(h.colorName().equals(com.roblocraft.client.LuauClient.headerKey(p.getProfile().getId()))){rows.add(new ListRow(p,null,false,top));top+=playerPitch;}}
        boolean neutral=list.stream().anyMatch(p->"\u0000".equals(com.roblocraft.client.LuauClient.headerKey(p.getProfile().getId())));
        if(neutral){rows.add(new ListRow(null,null,true,top,0xF2F3F3,"Neutral","\u0000"));top+=headerPitch;for(var p:list)if("\u0000".equals(com.roblocraft.client.LuauClient.headerKey(p.getProfile().getId()))){rows.add(new ListRow(p,null,false,top));top+=playerPitch;}}
        if(headers.isEmpty()&&!neutral)for(var p:list){rows.add(new ListRow(p,null,false,top));top+=playerPitch;}
        return rows;
    }
    private static int listCanvas(List<ListRow> rows){return rows.isEmpty()?0:rows.getLast().top()+(rows.getLast().header()?20:26);}
    private static int listMax(){return Math.round((UiDraw.height()-inset())/2f);}
    public static void clip(GuiGraphics g,int x,int y,int r,int b){var mc=Minecraft.getInstance();double scale=UiConfig.scale()/mc.getWindow().getGuiScale();g.flush();g.enableScissor((int)Math.round(x*scale),(int)Math.round(y*scale),(int)Math.round(r*scale),(int)Math.round(b*scale));}
    public static void unclip(GuiGraphics g){g.flush();g.disableScissor();}
    private static UUID rowAt(int x,int y){
        var mc=Minecraft.getInstance();if(mc.getConnection()==null||mc.level==null||mc.player==null)return null;int x0=UiDraw.width()-77*columns()-170,top=inset()+2;
        var rows=listRows();int canvas=listCanvas(rows),view=Math.min(canvas,listMax()),scroll=Math.clamp(listScroll,0,Math.max(0,canvas-view));
        if(x<x0||x>=x0+170||y<top||y>=top+view)return null;
        for(var r:rows)if(!r.header()&&y>=top+r.top()-scroll&&y<top+r.top()-scroll+24)return r.player().getProfile().getId().equals(mc.player.getUUID())?null:r.player().getProfile().getId();
        return null;
    }
    public static boolean overList(int x,int y){var mc=Minecraft.getInstance();if(!players||mc.getConnection()==null||mc.level==null)return false;if(modern())return ModernPlayerList.over(x,y);var rows=listRows();return x>=UiDraw.width()-77*columns()-170&&y>=inset()+2&&y<inset()+2+Math.min(listCanvas(rows),listMax());}
    public static boolean listScrolled(double mouseX,double mouseY,double dy){
        var mc=Minecraft.getInstance();if(!active()||mc.screen!=null||mc.options.hideGui||mc.getConnection()==null||mc.level==null||dy==0||AvatarContextMenu.open())return false;
        if(modern())return ModernTopBar.scrolled(uiX(mouseX),uiY(mouseY),dy)||players&&ModernPlayerList.scrolled(uiX(mouseX),uiY(mouseY),dy)||ModernChat.wheel(uiX(mouseX),uiY(mouseY),dy);
        if(!players)return false;
        var rows=listRows();int canvas=listCanvas(rows),max=listMax();if(canvas<=max||!overList(uiX(mouseX),uiY(mouseY)))return false;
        int dir=dy>0?0:1;long now=System.nanoTime();double delta=10;
        if(now-wheelAt[dir]<=250_000_000L){delta*=wheelMult[dir];wheelMult[dir]=Math.min(wheelMult[dir]==1?2:wheelMult[dir]*4,Math.max(1,canvas*.1/10));}else wheelMult[dir]=1;
        wheelAt[dir]=now;listScroll=Math.clamp(listScroll+(dy>0?-1:1)*(int)Math.round(delta),0,canvas-max);return true;
    }
    public static void playerList(GuiGraphics g){var mc=Minecraft.getInstance();if(mc.getConnection()==null)return;int w=UiDraw.width(),x=w-77*columns()-170,top=inset()+2;
        var rows=listRows();int canvas=listCanvas(rows),max=listMax(),view=Math.min(canvas,max);boolean scrollable=canvas>max;listScroll=Math.clamp(listScroll,0,Math.max(0,canvas-view));
        var list=sortedPlayers();clip(g,x,top,w-(scrollable?7:0),top+view);
        for(var r:rows){int y=top+r.top()-listScroll;if(y+(r.header()?18:24)<=top||y>=top+view)continue;
            if(r.player()!=null){playerRow(g,r.player(),x,y);continue;}
            if(r.title()!=null){int color=r.rgb()<0?0xF2F3F3:r.rgb();row(g,x,y,18,0x80000000|color,r.title());if(com.roblocraft.client.LuauClient.scriptStats()){robloxTeamStats(g,x,y,list,r.key());continue;}int kos=0,wos=0,level=0;for(var member:list)if(r.key().equals(com.roblocraft.client.LuauClient.headerKey(member.getProfile().getId()))){var stats=STATS.get(member.getProfile().getId());kos+=stats.kos();wos+=stats.wos();level+=stats.level();}statsRow(g,x,y,18,kos,wos,level,true);continue;}
            var team=r.team();int color=team==null||team.getColor().getColor()==null?team==null?0xF2F3F3:0xffffff:team.getColor().getColor();row(g,x,y,18,0x80000000|color,team==null?"Neutral":team.getDisplayName().getString());if(com.roblocraft.client.LuauClient.scriptStats()){scriptTeamRow(g,x,y,list,team);continue;}int kos=0,wos=0,level=0;for(var member:list)if(member.getTeam()==team){var stats=STATS.get(member.getProfile().getId());kos+=stats.kos();wos+=stats.wos();level+=stats.level();}statsRow(g,x,y,18,kos,wos,level,true);
        }
        unclip(g);
        if(scrollable){int barH=Math.max(13,view*view/canvas),barY=top+(view-barH)*listScroll/(canvas-view+6);UiDraw.image(g,"scroll-top",w-6,barY,6,6,7,7);UiDraw.image(g,"scroll-middle",w-6,barY+6,6,Math.max(1,barH-12),7,2);UiDraw.image(g,"scroll-bottom",w-6,barY+barH-6,6,6,7,7);}
    }
    private static void playerRow(GuiGraphics g,net.minecraft.client.multiplayer.PlayerInfo p,int x,int y){String name=RobloxNames.name(p.getProfile().getId(),p.getProfile().getName());row(g,x,y,24,p.getProfile().getId().equals(AvatarContextMenu.selected())?0x8000FFFF:0x801F1F1F,name);if(ChatInput.hidden(name))UiDraw.image(g,"playerlist/blockedicon",x+3,y+4,16,16,16,16);if(com.roblocraft.client.LuauClient.scriptStats()){for(int i=0;i<columns();i++)UiDraw.stroked(g,scriptValue(p.getProfile().getId(),i,""),x+172+77*i,y,75,24,14,0xFFFFFFF3,0x40222222,false,XAlign.CENTER,YAlign.CENTER);return;}var stats=STATS.get(p.getProfile().getId());statsRow(g,x,y,24,stats.kos(),stats.wos(),stats.level(),false);}
    public static String teamStat(List<net.minecraft.client.multiplayer.PlayerInfo> list,java.util.function.Predicate<net.minecraft.client.multiplayer.PlayerInfo> member,int column){
        if(com.roblocraft.client.LuauClient.scriptStats()){double sum=0;boolean any=false;for(var m:list)if(member.test(m)){Double n=com.roblocraft.client.LuauClient.number(m.getProfile().getId(),column);if(n!=null){sum+=n;any=true;}}return any?formatStat(sum==Math.rint(sum)&&Math.abs(sum)<1e15?String.format(Locale.ROOT,"%,d",(long)sum):String.valueOf(sum)):"";}
        int total=0;for(var m:list)if(member.test(m)){var s=STATS.get(m.getProfile().getId());total+=column==0?s.kos():column==1?s.wos():s.level();}return formatStat(total);
    }
    private static void robloxTeamStats(GuiGraphics g,int x,int y,List<net.minecraft.client.multiplayer.PlayerInfo> list,String key){for(int i=0;i<columns();i++){double sum=0;boolean any=false;for(var member:list)if(key.equals(com.roblocraft.client.LuauClient.headerKey(member.getProfile().getId()))){Double n=com.roblocraft.client.LuauClient.number(member.getProfile().getId(),i);if(n!=null){sum+=n;any=true;}}UiDraw.stroked(g,any?formatStat(sum==Math.rint(sum)&&Math.abs(sum)<1e15?String.format(Locale.ROOT,"%,d",(long)sum):String.valueOf(sum)):"",x+172+77*i,y,75,18,14,0xFFFFFFF3,0x40222222,true,XAlign.CENTER,YAlign.CENTER);}}
    private static void scriptTeamRow(GuiGraphics g,int x,int y,List<net.minecraft.client.multiplayer.PlayerInfo> list,net.minecraft.world.scores.PlayerTeam team){for(int i=0;i<columns();i++){double sum=0;boolean any=false;for(var member:list)if(member.getTeam()==team){Double n=com.roblocraft.client.LuauClient.number(member.getProfile().getId(),i);if(n!=null){sum+=n;any=true;}}UiDraw.stroked(g,any?formatStat(sum==Math.rint(sum)&&Math.abs(sum)<1e15?String.format(Locale.ROOT,"%,d",(long)sum):String.valueOf(sum)):"",x+172+77*i,y,75,18,14,0xFFFFFFF3,0x40222222,true,XAlign.CENTER,YAlign.CENTER);}}
    private static void row(GuiGraphics g,int x,int y,int h,int color,String name){UiDraw.fill(g,x,y,x+170,y+h,color);for(int i=0;i<columns();i++)UiDraw.fill(g,x+172+77*i,y,x+247+77*i,y+h,color);int tx=x+(h==18?3:21),tw=h==18?168:149;clip(g,tx,y,tx+tw,y+h);UiDraw.stroked(g,name,tx,y,tw,h,14,0xFFFFFFF3,0x40222222,false,XAlign.LEFT,YAlign.CENTER);unclip(g);}
    private static void statsRow(GuiGraphics g,int x,int y,int h,int kos,int wos,int level,boolean bold){int[] values={kos,wos,level};for(int i=0;i<columns();i++)UiDraw.stroked(g,formatStat(values[i]),x+172+77*i,y,75,h,14,0xFFFFFFF3,0x40222222,bold,XAlign.CENTER,YAlign.CENTER);}
    public static void chat(GuiGraphics g,boolean focused){if(modern())ModernChat.draw(g,focused);else ChatWindow.draw(g,focused);}
}
