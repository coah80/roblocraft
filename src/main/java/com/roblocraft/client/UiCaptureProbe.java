package com.roblocraft.client;

import com.mojang.authlib.GameProfile;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.avatar.AvatarConfig;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.client.roblox.RoblocraftSettingsScreen;
import com.roblocraft.client.ui.*;
import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.GearServer;
import com.roblocraft.roblox.AvatarFixture;
import com.roblocraft.roblox.AvatarHttp;
import com.roblocraft.roblox.UsernamePayload;
import com.roblocraft.ui.UiMath;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

/**
 * Capture-only run that screenshots every piece of mod HUD/UI at UI scale 1, first at 1280x720 and then at 1920x1080, against the offline avatar fixture.
 * No checks: it only writes run/screenshots/uifid-WxH-name.png for visual comparison against the Roblox original. The scenario list is {@link #SHOTS}.
 * Launch with: ./gradlew runClient -Pautotest -PautotestScenario=uicapture
 */
final class UiCaptureProbe {
    /** Every shot name with what it shows. The file name is uifid-WxH-name.png. */
    static final Map<String, String> SHOTS = new LinkedHashMap<>();
    private static void d(String name, String description) { SHOTS.put(name, description); }
    static {
        d("hud-idle", "HUD only: topbar, faded chat bar, hotbar with 4 gear tools, playerlist with 5 remote players and self, nametags");
        d("chat-unfocused-fresh", "12 chat lines just added (opaque, no background): normal names, a 3 line message, [Team], To, From, system line");
        d("chat-unfocused-names", "8 messages from 8 names that hash to 8 different name colors");
        d("chat-hover", "Mouse over the chat window: background faded in, scrollbar if needed");
        d("chat-focused-empty", "RobloxChatScreen open with an empty bar");
        d("chat-focused-text", "Chat bar holding 'hello world this is a test'");
        d("chat-focused-max", "Chat bar holding 140 characters (the max length, tail visible)");
        d("chat-focused-scrolled", "50 stored messages, scrolled up one page, scrollbar visible");
        d("chat-fading-half", "Unfocused chat 30.5 s after the last message: half way through the fade");
        d("chat-fading-full", "Unfocused chat long after the last message: only the bar left");
        d("chat-mode-team", "Bar in Team mode: yellow [Team] label with typed text");
        d("chat-mode-whisper", "Bar in Whisper mode: blue [builderman] label with typed text");
        d("playerlist-teams", "Playerlist grouped by scoreboard teams (Red, Blue, Neutral headers)");
        d("playerlist-many", "Playerlist with 20 players, long names truncated, cut off at half the screen height");
        d("hotbar-hover-tooltip", "Mouse over the second hotbar slot: name tooltip above it");
        d("hotbar-selected", "Slot 3 selected (blue frame)");
        d("hotbar-count-badge", "A stack of 32 dirt in slot 5: count badge in the corner");
        d("hotbar-9-slots-full", "All nine hotbar slots filled");
        d("backpack-open", "BackpackScreen with 15 inventory items and the hotbar row");
        d("backpack-search", "Backpack with 'sw' typed in the search box (filtered to the swords)");
        d("backpack-dragging", "Backpack with a stack picked up and carried under the mouse");
        d("menu-settings", "RobloxMenu default Settings tab (settled after the slide in)");
        d("menu-hover-button", "Mouse over the Resume Game button");
        d("menu-help", "RobloxMenu Help tab");
        d("menu-reset-confirm", "Reset character confirmation");
        d("menu-leave-confirm", "Leave game confirmation");
        d("menu-username-focused", "Roblox Username box focused, text partly selected");
        d("notifications-sliding", "Two toasts, the second ~0.15 s into its slide in while the first moves up");
        d("notifications-settled", "Two toasts settled");
        d("bubble-chat-popin", "Bubble chat ~0.05 s after the messages: short, wrapped, stacked (3), far 'dots' bubble");
        d("bubble-chat-settled", "Bubble chat settled: short, wrapped, stacked (3), far 'dots' bubble");
        d("nametags", "Remote players with names and health bars at 100%, 75%, 50%, 25%, 10%");
        d("shiftlock-button-off", "Shift lock button (bottom left), off");
        d("shiftlock-button-on", "Shift lock button, on, camera locked");
        d("air-supply-bar", "Topbar with the air supply bar under the health bar");
        d("xp-bar", "Topbar with the xp bar just after xp changed");
        d("low-health-bar", "Topbar with a nearly empty red health bar");
        d("damage-overlay", "Damage overlay right after damageTime is set");
        d("damage-overlay-late", "Damage overlay 2 s later (scaled up and fading)");
        d("emote-wheel", "EmoteWheelScreen with the top slice hovered");
        d("context-menu", "AvatarContextMenu open on a remote player (nothing equipped, as the menu requires)");
        d("inspect-menu", "InspectScreen for a remote player");
        d("usernamesettings-avatar", "RoblocraftSettingsScreen avatar tab with the preview");
        d("usernamesettings-gameplay", "RoblocraftSettingsScreen gameplay tab");
        d("cursor-world-ground", "Software cursor over the ground (ArrowCursor)");
        d("cursor-world-sky", "Software cursor over the sky (ArrowFarCursor)");
        d("cursor-over-button", "Software cursor over the topbar menu button");
        d("cursor-gun", "Software cursor with the rocket launcher equipped, over the ground");
    }

    private static final int[][] SIZES = {{1280, 720}, {1920, 1080}};
    private interface Step { boolean run(Minecraft mc); }
    private static final List<Step> STEPS = new ArrayList<>();
    private static int cursor, ticks, pending, curW, curH, shots;
    private static boolean started, restored, keepToasts, finished;
    private static double pinChatAge = -1;
    private static int pinAir = -1;
    private static boolean pinLowHealth;
    private static java.util.concurrent.CompletableFuture<Void> world;
    private static AvatarFixture fixture;
    private static Path temporary;
    private static String savedUsername, savedScenario;
    private static boolean savedRig, savedShiftLock, savedContextMenu;
    private static double savedScale;
    private static final Map<String, RemotePlayer> PLAYERS = new LinkedHashMap<>();
    private static final Map<String, double[]> OFFSETS = new LinkedHashMap<>();
    private static final Set<UUID> LISTED = new LinkedHashSet<>();
    private static final List<net.minecraft.world.scores.PlayerTeam> TEAMS = new ArrayList<>();
    /** key, Roblox username resolved by the fixture ("" = none), x and z offset from the player, health ratio, kos, wos, level */
    private static final Object[][] SPAWNS = {
        {"many", "FixtureMany", -4.2, 0.0, 1.0, 8, 6, 7}, {"plain", "", -1.8, 0.0, .75, 12, 3, 9}, {"builder", "builderman", 1.8, 0.0, .5, 5, 5, 3},
        {"r15", "FixtureR15", 4.2, 0.0, .25, 21, 2, 15}, {"extra", "", 0.0, 3.0, .1, 0, 1, 1}};
    private static final String[] MANY_NAMES = {"Shedletsky", "Telamon", "Stickmasterluke", "Merely", "ChrisH", "guest1234", "Quenty", "Lord_Cloud", "TheRealHumanBeingNamedPaul", "VeryLongUsernameExample_01",
        "NumberTwentyCharsName", "ABCDEFGHIJKLMNOPQRS", "Builderman2000", "ThisNameIsTooLongToFit"};
    private static final String[] CANDIDATES = {"builderman", "Shedletsky", "Telamon", "Stickmasterluke", "Merely", "guest1234", "Quenty", "Lord_Cloud", "ChrisH", "Roblox", "coah", "Seranok", "Mad Paintballer", "Noob",
        "Linkmon99", "Erik.Cassel", "Swordfighter", "xXDarkXx", "Abc", "Zed", "Kohl", "Matt", "Jack", "Dave", "Pixel", "Wolf", "Rin", "Sky", "Nova", "Hana"};

    // ---- engine --------------------------------------------------------------------------------------------------------------------------------------------------------------------------
    private static void act(Consumer<Minecraft> action) { STEPS.add(mc -> { action.accept(mc); return true; }); }
    private static void pause(int ticks) { int[] n = {0}; STEPS.add(mc -> ++n[0] >= ticks); }
    private static void until(String what, int timeout, java.util.function.Predicate<Minecraft> ready) {
        int[] n = {0};
        STEPS.add(mc -> { if (ready.test(mc)) return true; if (++n[0] > timeout) { Roblocraft.LOGGER.warn("[UiCapture] gave up waiting for {}", what); return true; } return false; });
    }
    private static void shot(String name) { act(mc -> grab(mc, name)); }
    /** For screens with a blinking text caret: waits for the first third of the half second the caret is on, so every run shows it. */
    private static void caretShot(String name) {
        STEPS.add(mc -> { long ms = System.currentTimeMillis() % 1000; if (ms < 60 || ms > 330) return false; grab(mc, name); return true; });
    }
    private static void grab(Minecraft mc, String name) {
        if (!SHOTS.containsKey(name)) Roblocraft.LOGGER.warn("[UiCapture] unknown shot name {}", name);
        String file = "uifid-" + curW + "x" + curH + "-" + name + ".png";
        int w = mc.getMainRenderTarget().width, h = mc.getMainRenderTarget().height;
        if (w != curW || h != curH) Roblocraft.LOGGER.warn("[UiCapture] {} captured at {}x{} instead of {}x{}", name, w, h, curW, curH);
        pending++; shots++;
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), message -> mc.execute(() -> { pending--; Roblocraft.LOGGER.info("[UiCapture] screenshot={} {}", file, message.getString()); }));
    }
    private static void server(Minecraft mc, Consumer<ServerPlayer> work) {
        var server = mc.getSingleplayerServer(); if (server == null) return;
        var id = mc.player.getUUID();
        server.execute(() -> { var p = server.getPlayerList().getPlayer(id); if (p != null) work.accept(p); });
    }
    /** UI units (what CoreGui draws in at UI scale 1) to window pixels, the space MouseHandler.xpos lives in. */
    private static double[] screen(Minecraft mc, double x, double y) {
        var w = mc.getWindow();
        return new double[]{x * UiConfig.scale() * w.getScreenWidth() / w.getWidth(), y * UiConfig.scale() * w.getScreenHeight() / w.getHeight()};
    }
    private static void aim(Minecraft mc, double x, double y) {
        var p = screen(mc, x, y); var mouse = (com.roblocraft.mixin.client.MouseAccess) mc.mouseHandler;
        mouse.robloxCursorX(p[0]); mouse.robloxCursorY(p[1]);
    }
    private static void neutral(Minecraft mc) { aim(mc, UiDraw.width() * .62, UiDraw.height() * .4); }
    /** UI units to the gui scaled coordinates Screen.mouseClicked receives. */
    private static double[] gui(Minecraft mc, double x, double y) { double k = UiConfig.scale() / mc.getWindow().getGuiScale(); return new double[]{x * k, y * k}; }
    private static void click(Minecraft mc, double x, double y) {
        var g = gui(mc, x, y); aim(mc, x, y);
        mc.screen.mouseClicked(g[0], g[1], 0); mc.screen.mouseReleased(g[0], g[1], 0);
    }
    private static void type(Minecraft mc, String text) { for (char c : text.toCharArray()) mc.screen.charTyped(c, 0); }
    private static boolean worldClick(Minecraft mc, RemotePlayer player) {
        var p = WorldProjection.project(player.position().add(0, .9, 0));
        if (p == null) return false;
        double x = p.x() * UiConfig.scale() * mc.getWindow().getScreenWidth() / mc.getWindow().getWidth(), y = p.y() * UiConfig.scale() * mc.getWindow().getScreenHeight() / mc.getWindow().getHeight();
        var mouse = (com.roblocraft.mixin.client.MouseAccess) mc.mouseHandler; mouse.robloxCursorX(x); mouse.robloxCursorY(y);
        AvatarContextMenu.world(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_PRESS, x, y);
        AvatarContextMenu.world(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_RELEASE, x, y);
        return true;
    }
    @SuppressWarnings("unchecked")
    private static Map<UUID, PlayerInfo> infoMap(Minecraft mc) {
        try { var field = ClientPacketListener.class.getDeclaredField("playerInfoMap"); field.setAccessible(true); return (Map<UUID, PlayerInfo>) field.get(mc.getConnection()); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    /** Adds a listed player to the connection by hand: the integrated server only ever lists the local player, and the packet codec caps names at 16 characters. */
    private static void list(Minecraft mc, UUID id, String name) { infoMap(mc).put(id, new PlayerInfo(new GameProfile(id, name), false)); LISTED.add(id); }
    private static void unlist(Minecraft mc, Collection<UUID> ids) { if (mc.getConnection() == null) return; var map = infoMap(mc); for (UUID id : ids) map.remove(id); LISTED.removeAll(ids); }
    private static UUID extra(int i) { return UUID.fromString(String.format("c19070c0-aab4-4a25-a56f-00a94955d%03d", i)); }

    private static void window(Minecraft mc, int width, int height) {
        var win = mc.getWindow();
        double ratio = win.getWidth() > 0 ? (double) win.getScreenWidth() / win.getWidth() : 1;
        GLFW.glfwSetWindowPos(win.getWindow(), 0, 0);
        GLFW.glfwSetWindowSize(win.getWindow(), (int) Math.round(width * ratio), (int) Math.round(height * ratio));
        mc.resizeDisplay();
    }
    /** Windows may clamp a window larger than the usable desktop, so keep asking until the framebuffer really is the size for ten steady ticks; after 30 ticks drop the title bar. */
    private static void size(int width, int height) {
        int[] n = {0, 0};
        STEPS.add(mc -> {
            var win = mc.getWindow(); n[0]++;
            if (win.getWidth() == width && win.getHeight() == height) { if (++n[1] >= 10) { curW = width; curH = height; Roblocraft.LOGGER.info("[UiCapture] window {}x{} guiScale={} uiScale={} screen={}x{}", width, height, win.getGuiScale(), UiConfig.scale(), win.getScreenWidth(), win.getScreenHeight()); return true; } return false; }
            n[1] = 0;
            if (n[0] == 31) { GLFW.glfwSetWindowAttrib(win.getWindow(), GLFW.GLFW_DECORATED, GLFW.GLFW_FALSE); Roblocraft.LOGGER.info("[UiCapture] window clamped at {}x{}, dropping the title bar", win.getWidth(), win.getHeight()); }
            if (n[0] % 5 == 1) window(mc, width, height);
            if (n[0] > 300) { curW = width; curH = height; Roblocraft.LOGGER.warn("[UiCapture] could not reach {}x{}, staying at {}x{}", width, height, win.getWidth(), win.getHeight()); return true; }
            return false;
        });
    }

    // ---- per tick upkeep ---------------------------------------------------------------------------------------------------------------------------------------------------------
    private static void upkeep(Minecraft mc) {
        mc.options.hideGui = false;
        if (!keepToasts) mc.getToasts().clear();
        for (var entry : PLAYERS.entrySet()) {
            var o = OFFSETS.get(entry.getKey());
            if (o != null) { var p = entry.getValue(); p.setPos(mc.player.position().add(o[0], 0, o[1])); }
        }
        CoreGui.STATS.set(mc.player.getUUID(), 17, 4);
        CoreGui.MESSAGES.removeIf(m -> m.name().isEmpty() && m.body().contains("has made the advancement"));
        if (pinChatAge >= 0) CoreGui.lastChat = System.nanoTime() - (long) (pinChatAge * 1e9);
        if (pinAir >= 0) mc.player.setAirSupply(pinAir);
        if (pinLowHealth && ticks % 4 == 0) server(mc, p -> p.setHealth(p.getMaxHealth() * .2f));
    }

    static void tick(Minecraft mc) {
        ticks++;
        if (!started) { started = true; begin(mc); build(); }
        if (finished) return;
        upkeep(mc);
        if (cursor < STEPS.size()) { if (STEPS.get(cursor).run(mc)) cursor++; return; }
        if (pending != 0) return;
        finished = true;
        Roblocraft.LOGGER.info("[UiCapture] complete: {} screenshots, {} named shots per size", shots, SHOTS.size());
        SHOTS.forEach((name, description) -> Roblocraft.LOGGER.info("[UiCapture] shot {} - {}", name, description));
        restore(); mc.setScreen(null); mc.stop();
    }

    private static void begin(Minecraft mc) {
        savedUsername = AvatarConfig.robloxUsername; savedRig = AvatarConfig.r15; savedScale = UiConfig.uiScale; savedShiftLock = UiConfig.shiftLockEnabled; savedContextMenu = UiConfig.avatarContextMenu;
        // UsernameClient only talks to the fixture for a few named scenarios; borrow the ctxcapture one so remote avatars, thumbnails and inspect data resolve offline.
        savedScenario = System.getProperty("roblocraft.autotest.scenario"); System.setProperty("roblocraft.autotest.scenario", "ctxcapture");
        UsernameClient.setRig(false); UiConfig.uiScale = 1; UiConfig.shiftLockEnabled = false; UiConfig.avatarContextMenu = true;
        try {
            temporary = Files.createTempDirectory("roblocraft-uicapture-");
            fixture = new AvatarFixture(temporary); UsernameClient.fixture(new AvatarHttp(fixture.uri()), temporary.resolve("case"));
        } catch (Exception e) { Roblocraft.LOGGER.error("[UiCapture] fixture failed", e); mc.stop(); finished = true; return; }
        UsernameClient.setUsername("");
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(client -> restore());
    }

    // ---- script ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------
    private static void build() {
        size(SIZES[0][0], SIZES[0][1]);
        // world: a cleared grass platform, creative player with four gears, fifteen backpack items
        act(mc -> {
            var server = mc.getSingleplayerServer(); if (server == null) return;
            world = new java.util.concurrent.CompletableFuture<>(); var id = mc.player.getUUID();
            server.execute(() -> {
                try {
                    var player = server.getPlayerList().getPlayer(id); var level = player.serverLevel();
                    for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) { level.setBlockAndUpdate(new BlockPos(x, -61, z), Blocks.GRASS_BLOCK.defaultBlockState()); for (int y = -60; y <= -51; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState()); }
                    level.setDayTime(6000); player.setGameMode(GameType.CREATIVE); player.getInventory().clearContent(); player.setHealth(player.getMaxHealth()); player.teleportTo(.5, -60, .5); player.setYRot(0); player.setXRot(0);
                    int slot = 0; for (var kind : new GearKind[]{GearKind.SWORD, GearKind.ROCKET_LAUNCHER, GearKind.SLINGSHOT, GearKind.TIMEBOMB}) player.getInventory().setItem(slot++, new ItemStack(GearServer.ITEMS.get(kind)));
                    var backpack = new ItemStack[]{new ItemStack(Items.IRON_SWORD), new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.WOODEN_SWORD), new ItemStack(Items.NETHERITE_SWORD), new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.IRON_AXE),
                        new ItemStack(Items.BOW), new ItemStack(Items.APPLE, 16), new ItemStack(Items.BREAD, 8), new ItemStack(Items.TORCH, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.OAK_PLANKS, 32), new ItemStack(Items.GOLDEN_APPLE, 3),
                        new ItemStack(Items.SHIELD), new ItemStack(Items.COMPASS)};
                    for (int i = 0; i < backpack.length; i++) player.getInventory().setItem(9 + i, backpack[i]);
                    player.setExperienceLevels(12);
                    world.complete(null);
                } catch (Exception e) { world.completeExceptionally(e); }
            });
        });
        until("world", 600, mc -> world != null && world.isDone() && Math.abs(mc.player.getY() + 60) < .1 && mc.screen == null && !mc.player.getInventory().getItem(3).isEmpty());
        pause(30);
        act(mc -> {
            if (!RobloxPlayerState.INSTANCE.isEnabled()) RobloxPlayerState.INSTANCE.toggle();
            UsernameClient.setUsername("FixtureUser");
            RobloxCamera.INSTANCE.setView(180, 12, 12);
        });
        pause(40);
        act(mc -> {
            for (int i = 0; i < SPAWNS.length; i++) {
                var spawn = SPAWNS[i]; String key = (String) spawn[0], username = (String) spawn[1];
                var p = new RemotePlayer(mc.level, new GameProfile(UUID.fromString("c19070c0-aab4-4a25-a56f-00a94955c0" + (10 + i)), key.equals("extra") ? "ExtraPlayer" : key.equals("plain") ? "PlainPlayer" : "mc_" + key));
                p.setId(-300 - i); p.setNoGravity(true); p.setOnGround(true); mc.level.addEntity(p); PLAYERS.put(key, p); OFFSETS.put(key, new double[]{(double) spawn[2], (double) spawn[3]});
                if (!username.isEmpty()) UsernameClient.receive(new UsernamePayload(p.getUUID(), username, 0, i == 3 ? 1 : 0, i == 3 ? 5f : 0f));
            }
        });
        until("avatars", 600, mc -> {
            for (int i = 0; i < SPAWNS.length; i++) { var p = PLAYERS.get((String) SPAWNS[i][0]); if (!((String) SPAWNS[i][1]).isEmpty() && (UsernameClient.definition(p.getUUID()) == null || UsernameClient.userId(p.getUUID()) <= 0)) return false; }
            return UsernameClient.definition(mc.player.getUUID()) != null;
        });
        pause(60);
        act(mc -> {
            CoreGui.STATS.set(mc.player.getUUID(), 17, 4); CoreGui.STATS.level(mc.player.getUUID(), 12);
            for (var spawn : SPAWNS) {
                var p = PLAYERS.get((String) spawn[0]); list(mc, p.getUUID(), p.getGameProfile().getName());
                CoreGui.STATS.set(p.getUUID(), (int) spawn[5], (int) spawn[6]); CoreGui.STATS.level(p.getUUID(), (int) spawn[7]);
                p.setHealth(p.getMaxHealth() * (float) (double) spawn[4]);
            }
            Roblocraft.LOGGER.info("[UiCapture] ready, listed={} mouseGrabbed={}", mc.getConnection().getOnlinePlayers().size(), mc.mouseHandler.isMouseGrabbed());
        });
        suite(SIZES[0][0], SIZES[0][1], true);
        suite(SIZES[1][0], SIZES[1][1], false);
        act(mc -> { mc.setScreen(null); RobloxCursors.debugCapture = false; });
        pause(10);
    }

    /** The state every shot starts from: no screen, empty bubbles and toasts, default chat, mouse parked over empty world. */
    private static void reset(Minecraft mc) {
        if (AvatarContextMenu.open()) AvatarContextMenu.close();
        mc.setScreen(null); keepToasts = false; pinChatAge = -1; pinAir = -1; pinLowHealth = false; mc.getToasts().clear();
        CoreGui.MESSAGES.clear(); CoreGui.scroll = 0; CoreGui.players = true; CoreGui.chat = true; CoreGui.damageTime = -1;
        ChatInput.mode = ChatInput.Mode.ALL; ChatInput.target = ""; BubbleChat.clear();
        UiConfig.shiftLockEnabled = false; RobloxCursors.debugCapture = false; mc.player.getInventory().selected = 0;
        CoreGui.add("", "Please chat '/?' for a list of commands", CoreGui.Kind.NORMAL, true); CoreGui.lastChat = System.nanoTime() - (long) 100e9;
        neutral(mc);
    }

    private static String longBody(String name) {
        var font = Minecraft.getInstance().font; int width = CoreGui.chatWidth() - 22;
        int spaces = (int) Math.ceil(UiDraw.width("[" + name + "]:", 18, true) / (double) UiDraw.width(" ", 18, true)) + 1;
        String[] words = "I have been building this huge castle on the hill for hours and honestly the view from the top tower is incredible you should all come and see it before the server restarts tonight because it is going to be gone".split(" ");
        String body = "";
        for (String word : words) { String next = body.isEmpty() ? word : body + " " + word; if (font.split(UiDraw.text(" ".repeat(spaces) + next, 18, true), width).size() > 3) break; body = next; }
        return body;
    }
    /** One name per hashed chat color, so the colors the name hash can produce all show. */
    private static List<String> colorNames() {
        var seen = new LinkedHashMap<Integer, String>();
        for (String name : CANDIDATES) { seen.putIfAbsent(UiMath.nameColor(name), name); if (seen.size() == 8) break; }
        return new ArrayList<>(seen.values());
    }
    private static int[] menuGeometry() {
        int w = UiDraw.width(), h = UiDraw.height(); double usable = h - (h * .05 * 2 + 120); int page = usable > 600 ? 600 : (int) Math.max(150, usable); int pageTop = h / 2 - page / 2;
        return new int[]{w / 2 - 400, pageTop - 60, pageTop + page};
    }

    private static void suite(int width, int height, boolean first) {
        if (!first) size(width, height);
        act(mc -> Roblocraft.LOGGER.info("[UiCapture] suite {}x{}", width, height));
        act(UiCaptureProbe::reset);

        // 1 HUD
        pause(20); shot("hud-idle");

        // 2-8 chat
        act(mc -> {
            CoreGui.MESSAGES.clear(); String[][] lines = {{"builderman", "Hey everyone!"}, {"Shedletsky", "o/"}, {"Telamon", "anyone want to try the new sword?"}, {"Roblox", "Welcome to the game, please be nice"}, {"Merely", "brb"}, {"guest1234", "wait what?"}};
            for (var line : lines) CoreGui.add(line[0], line[1]);
            CoreGui.add("coah", "Rally at the flag!", CoreGui.Kind.TEAM, false);
            CoreGui.add("Stickmasterluke", longBody("Stickmasterluke"));
            CoreGui.add("builderman", "psst are you there?", CoreGui.Kind.WHISPER_TO, false);
            CoreGui.system("Server shutting down in 5 minutes");
            CoreGui.add("Shedletsky", "yeah, one sec", CoreGui.Kind.WHISPER_FROM, false);
            CoreGui.add("Quenty", "see you in the arena");
        });
        shot("chat-unfocused-fresh");
        act(mc -> { CoreGui.MESSAGES.clear(); int i = 0; for (String name : colorNames()) CoreGui.add(name, new String[]{"hello", "good game", "nice shot!", "over here", "lag?", "thanks", "who has the flag", "heal me"}[i++ % 8]); });
        shot("chat-unfocused-names");
        act(mc -> { for (String name : new String[]{"Shedletsky", "Telamon"}) CoreGui.add(name, "scrolling the history later"); aim(mc, 150, 120); });
        pause(40); shot("chat-hover");
        act(mc -> { neutral(mc); mc.setScreen(new RobloxChatScreen()); });
        pause(15); act(mc -> aim(mc, UiDraw.width() * .62, UiDraw.height() * .4)); caretShot("chat-focused-empty");
        act(mc -> type(mc, "hello world this is a test")); caretShot("chat-focused-text");
        act(mc -> type(mc, " the quick brown fox jumps over the lazy dog and keeps running through the forest until the tail of this line is cut at the limit of the bar!!!")); caretShot("chat-focused-max");
        act(mc -> {
            mc.setScreen(null); CoreGui.MESSAGES.clear(); var names = colorNames();
            for (int i = 1; i <= 60; i++) CoreGui.add(names.get(i % names.size()), "message number " + i + (i % 7 == 0 ? " with a longer body so that this line has to wrap onto another row of the chat window" : ""));
            mc.setScreen(new RobloxChatScreen());
        });
        pause(30); act(mc -> mc.screen.keyPressed(GLFW.GLFW_KEY_PAGE_UP, 0, 0)); pause(5); caretShot("chat-focused-scrolled");
        act(mc -> { mc.setScreen(null); CoreGui.scroll = 0; neutral(mc); pinChatAge = 30.5; });
        pause(10); shot("chat-fading-half");
        act(mc -> pinChatAge = 40); pause(6); shot("chat-fading-full");
        act(mc -> { pinChatAge = -1; CoreGui.MESSAGES.clear(); mc.setScreen(new RobloxChatScreen("/t ")); });
        pause(10); act(mc -> type(mc, "Defend the base!")); caretShot("chat-mode-team");
        act(mc -> { mc.setScreen(null); ChatInput.mode = ChatInput.Mode.ALL; ChatInput.target = ""; mc.setScreen(new RobloxChatScreen("/w builderman ")); });
        pause(10); act(mc -> type(mc, "are you coming?")); caretShot("chat-mode-whisper");
        act(mc -> { mc.setScreen(null); ChatInput.mode = ChatInput.Mode.ALL; ChatInput.target = ""; CoreGui.MESSAGES.clear(); CoreGui.lastChat = System.nanoTime() - (long) 100e9; });

        // 9 playerlist
        act(mc -> {
            var board = mc.level.getScoreboard();
            var red = board.getPlayerTeam("Red Team"); if (red == null) red = board.addPlayerTeam("Red Team"); red.setColor(ChatFormatting.RED);
            var blue = board.getPlayerTeam("Blue Team"); if (blue == null) blue = board.addPlayerTeam("Blue Team"); blue.setColor(ChatFormatting.BLUE);
            TEAMS.clear(); TEAMS.add(red); TEAMS.add(blue);
            board.addPlayerToTeam(mc.player.getGameProfile().getName(), red); board.addPlayerToTeam(PLAYERS.get("many").getGameProfile().getName(), red);
            board.addPlayerToTeam(PLAYERS.get("plain").getGameProfile().getName(), blue); board.addPlayerToTeam(PLAYERS.get("r15").getGameProfile().getName(), blue);
        });
        pause(15); shot("playerlist-teams");
        act(mc -> {
            var board = mc.level.getScoreboard(); for (var team : TEAMS) board.removePlayerTeam(team); TEAMS.clear();
            for (int i = 0; i < MANY_NAMES.length; i++) { UUID id = extra(i); list(mc, id, MANY_NAMES[i]); CoreGui.STATS.set(id, (i * 7) % 25, (i * 3) % 9); CoreGui.STATS.level(id, 1 + i); }
        });
        pause(15); shot("playerlist-many");
        act(mc -> { unlist(mc, new ArrayList<>(LISTED.stream().filter(id -> PLAYERS.values().stream().noneMatch(p -> p.getUUID().equals(id))).toList())); });

        // 10 hotbar
        act(mc -> { int left = (UiDraw.width() - (CoreGui.hotbar().size() * 65 - 5)) / 2; aim(mc, left + 65 + 30, UiDraw.height() - 65 + 30); });
        pause(6); act(mc -> Roblocraft.LOGGER.info("[UiCapture] hotbar hover mouseGrabbed={} screen={}", mc.mouseHandler.isMouseGrabbed(), mc.screen)); shot("hotbar-hover-tooltip");
        act(mc -> { neutral(mc); mc.player.getInventory().selected = 2; EquipClient.set(false); }); pause(8); shot("hotbar-selected");
        act(mc -> { mc.player.getInventory().selected = 0; server(mc, p -> p.getInventory().setItem(4, new ItemStack(Items.DIRT, 32))); });
        until("dirt", 40, mc -> !mc.player.getInventory().getItem(4).isEmpty()); pause(6); shot("hotbar-count-badge");
        act(mc -> server(mc, p -> { var inv = p.getInventory(); inv.setItem(5, new ItemStack(Items.IRON_PICKAXE)); inv.setItem(6, new ItemStack(Items.COMPASS)); inv.setItem(7, new ItemStack(Items.BREAD, 5)); inv.setItem(8, new ItemStack(Items.CLOCK)); }));
        until("hotbar", 40, mc -> !mc.player.getInventory().getItem(8).isEmpty()); pause(6); shot("hotbar-9-slots-full");
        act(mc -> server(mc, p -> { for (int i = 4; i < 9; i++) p.getInventory().setItem(i, ItemStack.EMPTY); }));
        until("hotbar cleared", 40, mc -> mc.player.getInventory().getItem(8).isEmpty() && mc.player.getInventory().getItem(4).isEmpty());

        // 11 backpack
        act(mc -> mc.setScreen(new BackpackScreen())); pause(12); act(UiCaptureProbe::neutral); pause(2); shot("backpack-open");
        act(mc -> { int left = UiDraw.width() / 2 - 327, top = UiDraw.height() - 390; click(mc, left + 460 + 40, top + 20); type(mc, "sw"); }); pause(6); shot("backpack-search");
        act(mc -> { int left = UiDraw.width() / 2 - 327, top = UiDraw.height() - 390; click(mc, left + 620 + 10, top + 20); });
        pause(3);
        act(mc -> {
            int left = UiDraw.width() / 2 - 327, top = UiDraw.height() - 390; var g = gui(mc, left + 5 + 4 * 65 + 30, top + 45 + 30); aim(mc, left + 5 + 4 * 65 + 30, top + 45 + 30);
            mc.screen.mouseClicked(g[0], g[1], 0); aim(mc, left + 300, top + 200);
        });
        pause(8); shot("backpack-dragging");
        act(mc -> { int left = UiDraw.width() / 2 - 327, top = UiDraw.height() - 390; var g = gui(mc, left + 5 + 4 * 65 + 30, top + 45 + 30); mc.screen.mouseReleased(g[0], g[1], 0); mc.setScreen(null); });

        // 12 menu
        act(mc -> { neutral(mc); mc.setScreen(new RobloxMenu()); }); pause(25); act(UiCaptureProbe::neutral); pause(2); shot("menu-settings");
        act(mc -> { int[] m = menuGeometry(); aim(mc, m[0] + 540 + 130, m[2] + 5 + 35); }); pause(4); shot("menu-hover-button");
        act(mc -> { neutral(mc); mc.screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0); mc.screen.keyReleased(GLFW.GLFW_KEY_TAB, 0, 0); }); pause(25); shot("menu-help");
        act(mc -> { mc.screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0); mc.screen.keyReleased(GLFW.GLFW_KEY_TAB, 0, 0); }); pause(25); act(mc -> ((RobloxMenu) mc.screen).resetConfirm = true); pause(5); shot("menu-reset-confirm");
        act(mc -> { var menu = (RobloxMenu) mc.screen; menu.resetConfirm = false; menu.leaveConfirm = true; }); pause(5); shot("menu-leave-confirm");
        act(mc -> { ((RobloxMenu) mc.screen).leaveConfirm = false; var box = mc.screen.children().stream().filter(UiEditBox.class::isInstance).map(UiEditBox.class::cast).findFirst().orElseThrow(); click(mc, box.getX() + 120, box.getY() + box.getHeight() / 2); });
        pause(3);
        act(mc -> {
            var box = mc.screen.children().stream().filter(UiEditBox.class::isInstance).map(UiEditBox.class::cast).findFirst().orElseThrow();
            box.moveCursorTo(box.getValue().length(), false); box.setHighlightPos(3);
        });
        pause(3); caretShot("menu-username-focused");
        act(mc -> mc.setScreen(null));

        // 13 notifications
        act(mc -> { keepToasts = true; mc.getToasts().clear(); neutral(mc); mc.getToasts().addToast(new SystemToast(SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.literal("Badge Earned"), Component.literal("Welcome to Roblocraft"))); });
        pause(8);
        act(mc -> mc.getToasts().addToast(new SystemToast(SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.literal("Friend Request"), Component.literal("coah wants to be your friend on this server"))));
        pause(2); shot("notifications-sliding");
        pause(14); shot("notifications-settled");
        act(mc -> { keepToasts = false; mc.getToasts().clear(); });

        // 14 bubble chat
        act(mc -> {
            var far = new RemotePlayer(mc.level, new GameProfile(UUID.fromString("c19070c0-aab4-4a25-a56f-00a94955c016"), "FarPlayer"));
            far.setId(-306); far.setNoGravity(true); far.setOnGround(true); mc.level.addEntity(far); PLAYERS.put("far", far); OFFSETS.put("far", new double[]{0, 28});
        });
        pause(10);
        act(mc -> {
            BubbleChat.clear();
            BubbleChat.add(PLAYERS.get("many").getUUID(), "Hello!");
            BubbleChat.add(PLAYERS.get("plain").getUUID(), "This is a much longer bubble chat message that has to wrap over several lines because it is wider than the billboard allows");
            for (String s : new String[]{"First message", "Second one right after it", "Third message stacked on top"}) BubbleChat.add(PLAYERS.get("builder").getUUID(), s);
            BubbleChat.add(PLAYERS.get("r15").getUUID(), "A medium length message that wraps once");
            BubbleChat.add(PLAYERS.get("far").getUUID(), "I am far away");
        });
        shot("bubble-chat-popin"); pause(25); shot("bubble-chat-settled");
        act(mc -> { BubbleChat.clear(); var far = PLAYERS.remove("far"); OFFSETS.remove("far"); if (far != null) far.discard(); });

        // 15 nametags
        pause(8); shot("nametags");

        // 16 shift lock, bars, damage
        act(mc -> UiConfig.shiftLockEnabled = true); pause(12); shot("shiftlock-button-off");
        act(mc -> RobloxCamera.INSTANCE.shiftLock()); pause(25); shot("shiftlock-button-on");
        act(mc -> RobloxCamera.INSTANCE.shiftLock()); pause(12); act(mc -> { UiConfig.shiftLockEnabled = false; neutral(mc); });
        act(mc -> pinAir = 110); pause(6); shot("air-supply-bar");
        act(mc -> { pinAir = -1; server(mc, p -> { p.setExperiencePoints(0); }); });
        pause(6); act(mc -> server(mc, p -> p.giveExperiencePoints(p.getXpNeededForNextLevel() / 2))); pause(5); shot("xp-bar");
        act(mc -> pinLowHealth = true); pause(14); act(mc -> CoreGui.damageTime = -1); pause(3); shot("low-health-bar");
        act(mc -> { pinLowHealth = false; server(mc, p -> p.setHealth(p.getMaxHealth())); }); pause(14); act(mc -> CoreGui.damageTime = -1);
        pause(3); act(mc -> CoreGui.damageTime = System.nanoTime()); pause(2); shot("damage-overlay");
        pause(38); shot("damage-overlay-late");
        act(mc -> CoreGui.damageTime = -1); pause(5);

        // 17 emote wheel, context menu, inspect
        act(mc -> { UsernameClient.setRig(true); UsernameClient.setUsername("FixtureR15"); });
        until("R15 emotes", 600, mc -> { var d = AvatarClient.definition(mc.player); return d != null && d.isR15() && d.layout() != null && d.r15() != null && !d.r15().emotes().isEmpty(); });
        act(mc -> mc.setScreen(new EmoteWheelScreen())); pause(60);
        act(mc -> aim(mc, UiDraw.width() / 2.0, UiDraw.height() / 2.0 - 150)); pause(3); shot("emote-wheel");
        act(mc -> { mc.setScreen(null); neutral(mc); UsernameClient.setRig(false); UsernameClient.setUsername("FixtureUser"); }); pause(10);
        until("R6 again", 600, mc -> { var d = AvatarClient.definition(mc.player); return d != null && !d.isR15(); });
        act(mc -> EquipClient.set(true)); pause(10);
        until("context menu click", 60, mc -> worldClick(mc, PLAYERS.get("many")));
        pause(40); shot("context-menu");
        act(mc -> { AvatarContextMenu.key(GLFW.GLFW_KEY_ESCAPE); neutral(mc); EquipClient.set(false); }); pause(20);
        act(mc -> mc.setScreen(new InspectScreen(PLAYERS.get("many").getUUID()))); pause(150); act(UiCaptureProbe::neutral); pause(2); shot("inspect-menu");
        act(mc -> mc.setScreen(null)); pause(5);

        // 18 username settings (setScreen(null) instead of onClose, which would write the config)
        act(mc -> mc.setScreen(new RoblocraftSettingsScreen(null))); pause(100); act(UiCaptureProbe::neutral); pause(2); shot("usernamesettings-avatar");
        act(mc -> mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).filter(b -> b.getMessage().getString().equals("Gameplay")).findFirst().orElseThrow().onPress());
        pause(8); shot("usernamesettings-gameplay");
        act(mc -> mc.setScreen(null)); pause(5);

        // 19 software cursors
        act(mc -> { RobloxCursors.debugCapture = true; RobloxAutotest.pickAt(mc, mc.player.position().add(0, -.001, 1.5)); }); pause(8); act(mc -> RobloxAutotest.pickAt(mc, mc.player.position().add(0, -.001, 1.5))); pause(2); shot("cursor-world-ground");
        act(mc -> aim(mc, UiDraw.width() * .5, UiDraw.height() * .12)); pause(8); shot("cursor-world-sky");
        act(mc -> aim(mc, 30, 18)); pause(8); shot("cursor-over-button");
        act(mc -> { mc.player.getInventory().selected = 1; EquipClient.set(false); RobloxAutotest.pickAt(mc, mc.player.position().add(0, -.001, 1.5)); }); pause(10); act(mc -> RobloxAutotest.pickAt(mc, mc.player.position().add(0, -.001, 1.5))); pause(2); shot("cursor-gun");
        act(mc -> { mc.player.getInventory().selected = 0; RobloxCursors.debugCapture = false; neutral(mc); });
    }

    private static void restore() {
        if (restored) return; restored = true;
        var mc = Minecraft.getInstance();
        try {
            if (mc.level != null) { var board = mc.level.getScoreboard(); for (var team : TEAMS) board.removePlayerTeam(team); }
            TEAMS.clear(); unlist(mc, new ArrayList<>(LISTED));
        } catch (RuntimeException e) { Roblocraft.LOGGER.warn("[UiCapture] cleanup failed", e); }
        if (savedUsername != null) AvatarConfig.username(savedUsername);
        AvatarConfig.rig(savedRig); UiConfig.uiScale = savedScale; UiConfig.shiftLockEnabled = savedShiftLock; UiConfig.avatarContextMenu = savedContextMenu; RobloxCursors.debugCapture = false;
        if (savedScenario != null) System.setProperty("roblocraft.autotest.scenario", savedScenario);
        if (fixture != null) { fixture.close(); fixture = null; }
        for (var p : PLAYERS.values()) p.discard();
        PLAYERS.clear();
    }
}
