package com.roblocraft.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.client.ui.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.AbstractClientPlayer;
import org.lwjgl.glfw.GLFW;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Capture-only remote control for the multiplayer verification: a dev client started with -Droblocraft.mp.control=<dir> executes the commands an outside script drops into <dir>/cmd.txt
 * (one per line) and appends what it saw to <dir>/out.log. No checks, only evidence (screenshots land in the game directory's screenshots folder).
 */
public final class MpControl {
    private static final String CONTROL = System.getProperty("roblocraft.mp.control");
    private static final Deque<String> QUEUE = new ArrayDeque<>();
    private static int wait, pending, watchLeft, watchEvery, watchTick, frameLeft, facingLeft;
    private static Path dir;

    public static void initialize() {
        if (CONTROL == null || !FabricLoader.getInstance().isDevelopmentEnvironment()) return;
        dir = Path.of(CONTROL);
        try { Files.createDirectories(dir); } catch (Exception e) { throw new IllegalStateException(e); }
        PartsBench.initialize();
        ClientTickEvents.START_CLIENT_TICK.register(MpControl::tick);
        net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.START.register(c -> frame(Minecraft.getInstance(), c.tickCounter().getGameTimeDeltaPartialTick(false)));
    }

    private static void frame(Minecraft mc, float partial) {
        if (frameLeft <= 0 || mc.player == null) return;
        frameLeft--;
        var p = mc.player;
        var cam = mc.gameRenderer.getMainCamera().getPosition();
        out(String.format(java.util.Locale.ROOT, "frame t=%d partial=%.3f y=%.4f lerpY=%.4f z=%.4f camY=%.4f", mc.level.getGameTime(), partial, p.getY(), net.minecraft.util.Mth.lerp(partial, p.yo, p.getY()), net.minecraft.util.Mth.lerp(partial, p.zo, p.getZ()), cam.y));
    }

    public static void facing(AbstractClientPlayer p, float renderedYaw, float partial) {
        var mc = Minecraft.getInstance();
        if (facingLeft <= 0 || p != mc.player || mc.level == null) return;
        facingLeft--;
        float camera = RobloxCamera.INSTANCE.getYaw();
        out(String.format(java.util.Locale.ROOT, "facing t=%d partial=%.3f camYaw=%.4f bodyYaw=%.4f err=%.4f shiftLock=%b firstPerson=%b", mc.level.getGameTime(), partial, camera, renderedYaw, net.minecraft.util.Mth.wrapDegrees(renderedYaw - camera), RobloxCamera.INSTANCE.shiftLocked(), RobloxCamera.INSTANCE.firstPerson()));
    }

    static void out(String line) {
        Roblocraft.LOGGER.info("[MpControl] {}", line);
        try { Files.writeString(dir.resolve("out.log"), line + System.lineSeparator(), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND); } catch (Exception ignored) { }
    }

    private static void tick(Minecraft mc) {
        mc.options.pauseOnLostFocus = false;
        mc.options.onboardAccessibility = false;
        if (watchLeft > 0 && mc.level != null && mc.player != null) {
            watchLeft--;
            if (watchTick++ % watchEvery == 0) {
                var sb = new StringBuilder("watch t=" + mc.level.getGameTime());
                for (var q : mc.level.players()) {
                    var tilt = AvatarClient.tilt(q, 1);
                    sb.append(String.format(" | %s %.2f,%.2f,%.2f %s tilt=%.2f hp=%.0f", q.getGameProfile().getName(), q.getX(), q.getY(), q.getZ(), AvatarClient.motion(q).state(), tilt.w, q.getHealth()));
                }
                out(sb.toString());
            }
        }
        if (mc.getOverlay() != null) return;
        if (wait > 0) { wait--; return; }
        if (QUEUE.isEmpty()) {
            Path file = dir.resolve("cmd.txt");
            if (!Files.isRegularFile(file)) return;
            try {
                Path taken = dir.resolve("cmd.taken");
                Files.move(file, taken, StandardCopyOption.REPLACE_EXISTING);
                for (String line : Files.readAllLines(taken)) if (!line.isBlank() && !line.startsWith("#")) QUEUE.add(line.trim());
            } catch (Exception e) { return; }
        }
        while (!QUEUE.isEmpty() && wait == 0) {
            String line = QUEUE.poll();
            try { run(mc, line); } catch (Exception e) { out("error " + line + " : " + e); }
        }
    }

    private static void key(Minecraft mc, String name, boolean down) {
        var map = switch (name) {
            case "forward" -> mc.options.keyUp; case "back" -> mc.options.keyDown; case "left" -> mc.options.keyLeft; case "right" -> mc.options.keyRight;
            case "jump" -> mc.options.keyJump; case "sneak" -> mc.options.keyShift; case "attack" -> mc.options.keyAttack; case "use" -> mc.options.keyUse;
            default -> throw new IllegalArgumentException("key " + name);
        };
        map.setDown(down);
    }

    private static AbstractClientPlayer other(Minecraft mc, String name) {
        for (var p : mc.level.players()) if (p != mc.player && p.getGameProfile().getName().equalsIgnoreCase(name)) return p;
        return null;
    }

    private static void run(Minecraft mc, String line) throws Exception {
        String[] a = line.split("\\s+", 2);
        String cmd = a[0], rest = a.length > 1 ? a[1] : "";
        switch (cmd) {
            case "clientlua" -> com.roblocraft.luau.client.ClientHost.runConsole(rest);
            case "guihit" -> {
                var env=com.roblocraft.luau.client.ClientHost.env();
                if(env==null||env.view==null){out("guihit no client environment");break;}
                String[] xy=rest.isBlank()?new String[0]:rest.split("\\s+");
                double x=xy.length==0?env.view.viewport().x/2:Double.parseDouble(xy[0]);
                double y=xy.length==0?env.view.viewport().y/2:Double.parseDouble(xy[1]);
                com.roblocraft.luau.env.GuiLayout.sync(env);
                out("guihit x="+x+" y="+y+" inset="+env.guiInset+" sink="+com.roblocraft.luau.env.GuiClasses.peekConsume(env,"MouseButton1","Begin",x,y)+" cursor="+RobloxCursors.kind()+" icon="+com.roblocraft.luau.client.ToolClient.icon());
                for(var g:com.roblocraft.luau.env.GuiClasses.underAll(env,x,y))out("guihit "+g.fullName()+" class="+g.className()+" rect="+g.absX+","+g.absY+","+g.absW+","+g.absH+" active="+g.bool("Active")+" interactable="+g.bool("Interactable")+" transparency="+g.number("BackgroundTransparency")+" z="+g.number("ZIndex"));
            }
            case "wait" -> wait = Integer.parseInt(rest);
            case "shot" -> {
                pending++;
                Screenshot.grab(mc.gameDirectory, rest + ".png", mc.getMainRenderTarget(), m -> mc.execute(() -> { pending--; out("shot " + rest + " " + m.getString()); }));
            }
            case "window" -> { String[] s = rest.split(" "); GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), Integer.parseInt(s[0]), Integer.parseInt(s[1])); mc.resizeDisplay(); }
            case "backpack" -> mc.setScreen(new BackpackScreen());
            case "selfview" -> SelfView.toggle();
            case "guiscale" -> { mc.options.guiScale().set(Integer.parseInt(rest)); mc.resizeDisplay(); }
            case "uiinfo" -> out("uiinfo window=" + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight() + " guiScale=" + mc.getWindow().getGuiScale() + " uiScale=" + com.roblocraft.client.ui.UiConfig.uiScale + " density=" + com.roblocraft.client.ui.UiConfig.scale() + " ui=" + com.roblocraft.client.ui.UiDraw.width() + "x" + com.roblocraft.client.ui.UiDraw.height() + " inset=" + com.roblocraft.client.ui.CoreGui.inset() + " style=" + com.roblocraft.client.ui.UiConfig.uiStyle + " fps=" + mc.getFps());
            case "mouserelease" -> mc.mouseHandler.releaseMouse();
            case "uiscale" -> { com.roblocraft.client.ui.UiConfig.uiScale = Math.clamp(Double.parseDouble(rest), .5, 3); com.roblocraft.client.ui.UiConfig.save(); }
            case "chat" -> { if (rest.startsWith("/")) mc.player.connection.sendCommand(rest.substring(1)); else mc.player.connection.sendChat(rest); }
            case "key" -> { String[] s = rest.split(" "); key(mc, s[0], s[1].equals("down")); }
            case "click" -> net.minecraft.client.KeyMapping.click((rest.equals("use") ? mc.options.keyUse : mc.options.keyAttack).getDefaultKey());
            case "release" -> { for (String k : new String[]{"forward", "back", "left", "right", "jump", "sneak", "attack", "use"}) key(mc, k, false); }
            case "view" -> { String[] s = rest.split(" "); RobloxCamera.INSTANCE.setView(Float.parseFloat(s[0]), Float.parseFloat(s[1]), Double.parseDouble(s[2])); }
            case "aim" -> {
                var target = other(mc, rest);
                if (target == null) { out("aim no player " + rest); break; }
                var d = target.position().add(0, .9, 0).subtract(mc.player.getEyePosition());
                float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
                RobloxCamera.INSTANCE.setView(yaw, pitch, 0.5);
                mc.player.setYRot(yaw); mc.player.setXRot(pitch);
            }
            case "aimat" -> {
                String[] c = rest.split(" ");
                var d = new net.minecraft.world.phys.Vec3(Double.parseDouble(c[0]), Double.parseDouble(c[1]), Double.parseDouble(c[2])).subtract(mc.player.getEyePosition());
                float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
                RobloxCamera.INSTANCE.setView(yaw, pitch, 0.5);
                mc.player.setYRot(yaw); mc.player.setXRot(pitch);
            }
            case "blast" -> { String[] c = rest.split(" "); RobloxPlayerState.INSTANCE.blast(new net.minecraft.world.phys.Vec3(mc.player.getX() + Double.parseDouble(c[0]), mc.player.getY() + Double.parseDouble(c[1]), mc.player.getZ() + Double.parseDouble(c[2])), Float.parseFloat(c[3]), Float.parseFloat(c[4])); }
            case "tumble" -> {
                String[] c = rest.split(" ");
                var h = RobloxPlayerState.INSTANCE.getController().humanoid();
                var v = h.body.velocity(new org.joml.Vector3d());
                h.setActivatePhysics(true, new org.joml.Vector3d(0, 0, 0));
                h.body.setVelocity(new org.joml.Vector3d(v.x, Double.parseDouble(c[0]), v.z), new org.joml.Vector3d(Double.parseDouble(c[1]), Double.parseDouble(c[2]), Double.parseDouble(c[3])));
            }
            case "f3x" -> {
                String[] c = rest.split(" ");
                switch (c[0]) {
                    case "select" -> {
                        var at = new net.minecraft.world.phys.Vec3(Double.parseDouble(c[1]), Double.parseDouble(c[2]), Double.parseDouble(c[3]));
                        var near = mc.level.getEntitiesOfClass(com.roblocraft.parts.PhysicsPartEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(1.2));
                        boolean toggle = c.length > 4 && c[4].equals("add");
                        if (!near.isEmpty()) F3xClient.select(new net.minecraft.world.phys.EntityHitResult(near.get(0)), toggle, false);
                        else { var pos = net.minecraft.core.BlockPos.containing(at); F3xClient.select(new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false), toggle, false); }
                        out("f3x selected parts=" + F3xClient.PARTS.size() + " blocks=" + F3xClient.BLOCKS.size());
                    }
                    case "tool" -> F3xClient.choose(Integer.parseInt(c[1]));
                    case "do" -> F3xClient.send(c[1], Integer.parseInt(c[2]), Integer.parseInt(c[3]), Double.parseDouble(c[4]));
                    case "clear" -> { F3xClient.PARTS.clear(); F3xClient.BLOCKS.clear(); }
                    default -> out("f3x unknown " + rest);
                }
            }
            case "partbench" -> {
                String[] c = rest.split(" ");
                if (c[0].equals("setup")) PartsBench.setup(mc);
                else if (c[0].equals("run")) PartsBench.run(mc, c[1], Double.parseDouble(c[2]));
                else if (c[0].equals("static")) out("partbench static " + StaticParts.stats());
                else if (c[0].equals("scripts")) {
                    var env = com.roblocraft.luau.client.ClientHost.env();
                    if (env == null) out("partbench scripts none");
                    else { boolean was = env.scheduler.profiling; env.scheduler.profiling = true; out("partbench scripts " + (was ? env.scheduler.profileReport(12) : "started")); }
                }
                else out("partbench unknown " + rest);
            }
            case "framelog" -> frameLeft = Integer.parseInt(rest);
            case "facinglog" -> facingLeft = Integer.parseInt(rest);
            case "shiftlock" -> { com.roblocraft.client.ui.UiConfig.shiftLockEnabled = true; RobloxCamera.INSTANCE.shiftLock(); }
            case "turnburst" -> {
                String[] c = rest.split(" ");
                double dx = Double.parseDouble(c[0]);
                int count = Integer.parseInt(c[1]);
                long period = 1000L / Integer.parseInt(c[2]);
                new Thread(() -> {
                    try { for (int i = 0; i < count; i++) { mc.execute(() -> RobloxCamera.INSTANCE.rotate(dx, 0)); Thread.sleep(period); } } catch (InterruptedException ignored) { }
                }, "MpControl-turnburst").start();
            }
            case "uiclick" -> { String[] c = rest.split(" "); if (mc.screen != null) { double x = Double.parseDouble(c[0]), y = Double.parseDouble(c[1]); mc.screen.mouseClicked(x, y, 0); mc.screen.mouseReleased(x, y, 0); } }
            case "gearkey" -> out("gearkey " + rest + " handled=" + com.roblocraft.client.gear.GearClient.rotateKey(Integer.parseInt(rest), GLFW.GLFW_PRESS));
            case "perspective" -> mc.options.setCameraType(net.minecraft.client.CameraType.values()[Integer.parseInt(rest)]);
            case "chatopen" -> mc.setScreen(UiStyle.modern() ? new com.roblocraft.client.ui.modern.ModernChatScreen('\0') : new com.roblocraft.client.ui.RobloxChatScreen());
            case "chatdraft" -> mc.setScreen(UiStyle.modern() ? new com.roblocraft.client.ui.modern.ModernChatScreen(rest) : new com.roblocraft.client.ui.RobloxChatScreen(rest));
            case "screentype" -> { if (mc.screen != null) for (char c : rest.replace("_", " ").toCharArray()) mc.screen.charTyped(c, 0); }
            case "screenkey" -> { if (mc.screen != null) { int k = Integer.parseInt(rest); mc.screen.keyPressed(k, 0, 0); mc.screen.keyReleased(k, 0, 0); } }
            case "uiwheel" -> { String[] c = rest.split(" "); if (mc.screen != null) mc.screen.mouseScrolled(Double.parseDouble(c[0]), Double.parseDouble(c[1]), 0, Double.parseDouble(c[2])); }
            case "uidrag" -> { String[] c = rest.split(" "); if (mc.screen != null) { double x0 = Double.parseDouble(c[0]), y0 = Double.parseDouble(c[1]), x1 = Double.parseDouble(c[2]), y1 = Double.parseDouble(c[3]); mc.screen.mouseClicked(x0, y0, 0); mc.screen.mouseDragged(x1, y1, 0, x1 - x0, y1 - y0); mc.screen.mouseReleased(x1, y1, 0); } }
            case "uirclick" -> { String[] c = rest.split(" "); if (mc.screen != null) { mc.screen.mouseClicked(Double.parseDouble(c[0]), Double.parseDouble(c[1]), 1); mc.screen.mouseReleased(Double.parseDouble(c[0]), Double.parseDouble(c[1]), 1); } }
            case "menu" -> mc.setScreen(com.roblocraft.client.ui.CoreGui.menuScreen());
            case "watch" -> { String[] c = rest.split(" "); watchLeft = Integer.parseInt(c[0]); watchEvery = Math.max(1, Integer.parseInt(c[1])); watchTick = 0; }
            case "face" -> { float yaw = Float.parseFloat(rest); mc.player.setYRot(yaw); RobloxCamera.INSTANCE.setView(yaw, 12, 12); }
            case "username" -> UsernameClient.setUsername(rest.equals("-") ? "" : rest);
            case "rig" -> UsernameClient.setRig(rest.equalsIgnoreCase("r15"));
            case "toggle" -> RobloxPlayerState.INSTANCE.toggle();
            case "world" -> {
                if (mc.getLevelSource().levelExists(rest)) mc.createWorldOpenFlows().openWorld(rest, () -> mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
                else mc.createWorldOpenFlows().createFreshLevel(rest, new net.minecraft.world.level.LevelSettings(rest, net.minecraft.world.level.GameType.CREATIVE, false, net.minecraft.world.Difficulty.PEACEFUL, true, new net.minecraft.world.level.GameRules(), net.minecraft.world.level.WorldDataConfiguration.DEFAULT),
                    new net.minecraft.world.level.levelgen.WorldOptions(1337L, false, false), registry -> registry.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET).getHolderOrThrow(net.minecraft.world.level.levelgen.presets.WorldPresets.FLAT).value().createWorldDimensions(), new net.minecraft.client.gui.screens.TitleScreen());
            }
            case "setting" -> { String[] c = rest.split(" "); GameSettings.change(Integer.parseInt(c[0]), Integer.parseInt(c[1])); out("setting " + c[0] + " = " + GameSettings.value(Integer.parseInt(c[0]))); }
            case "limit" -> out("limit " + com.roblocraft.parts.PhysicsLimit.get() + " editable=" + PhysicsLimitSetting.editable());
            case "uistylekey" -> net.minecraft.client.KeyMapping.click(RoblocraftClient.uiStyle.getDefaultKey());
            case "uistyle" -> { if (rest.equals("toggle")) UiStyle.toggle(); else UiStyle.set(com.roblocraft.client.ui.UiConfig.Style.parse(rest)); out("uistyle " + UiStyle.label(UiConfig.robloxUi)); }
            case "config" -> mc.setScreen(new com.roblocraft.client.roblox.RoblocraftSettingsScreen(rest.equals("pause") ? new net.minecraft.client.gui.screens.PauseScreen(true) : null));
            case "pausegame" -> mc.pauseGame(false);
            case "physicslimit" -> { PhysicsLimitSetting.set(Integer.parseInt(rest)); out("physicslimit " + com.roblocraft.parts.PhysicsLimit.get()); }
            case "attr" -> out(String.format("attr speed=%.4f jump=%.4f gravity=%.4f maxhp=%.1f hp=%.1f food=%d flying=%b", mc.player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED), mc.player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.JUMP_STRENGTH), mc.player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.GRAVITY), mc.player.getMaxHealth(), mc.player.getHealth(), mc.player.getFoodData().getFoodLevel(), mc.player.getAbilities().flying));
            case "respawn" -> mc.player.respawn();
            case "tp" -> { String[] t = rest.split(" "); mc.player.setPos(Double.parseDouble(t[0]), Double.parseDouble(t[1]), Double.parseDouble(t[2])); }
            case "gearraw" -> com.roblocraft.client.gear.McHeldGear.raw = rest.equals("1");
            case "gearxf" -> { String[] c = rest.split(" "); float[] t = c[0].equals("first") ? com.roblocraft.client.gear.McHeldGear.FIRST : com.roblocraft.client.gear.McHeldGear.THIRD; for (int i = 0; i < 7; i++) t[i] = Float.parseFloat(c[i + 1]); }
            case "mode" -> { if (RobloxPlayerState.INSTANCE.isEnabled() != rest.equals("roblox")) RobloxPlayerState.INSTANCE.toggle(); }
            case "emote" -> out("emote " + rest + " ok=" + AvatarClient.emote(rest));
            case "wheel" -> mc.setScreen(new EmoteWheelScreen());
            case "walkspeed" -> RobloxPlayerState.INSTANCE.getController().humanoid().walkSpeed = Double.parseDouble(rest);
            case "wheelkey" -> { if (mc.screen instanceof EmoteWheelScreen wheel) wheel.keyPressed(GLFW.GLFW_KEY_0 + Integer.parseInt(rest), 0, 0); else out("wheelkey no wheel open"); }
            case "anim" -> {
                var target = rest.isEmpty() ? mc.player : other(mc, rest);
                if (target == null) { out("anim no player " + rest); break; }
                var animator = AvatarClient.r15Animator(target); var clip = animator.mainClip();
                out(String.format("anim %s slot=%s emoting=%b clip=%s", target.getGameProfile().getName(), animator.slot(), animator.emoting(),
                    clip == null ? "-" : String.format("%s len=%.3f loop=%b priority=%d parts=%d face=%d t=%.2f", clip.name, clip.length, clip.loop, clip.priority, clip.parts().size(), clip.faceControls().size(), animator.mainTime())));
            }
            case "screen" -> { if (rest.equals("none")) mc.setScreen(null); }
            case "importfile" -> {
                java.nio.file.Path file = java.nio.file.Path.of(rest);
                if (!java.nio.file.Files.isRegularFile(file)) { out("importfile missing " + rest); break; }
                com.roblocraft.client.place.ImportPlaceScreen.open(mc.screen, file);
            }
            case "scroll" -> { String[] c = rest.split(" "); ((com.roblocraft.mixin.client.MouseAccess) mc.mouseHandler).robloxScroll(mc.getWindow().getWindow(), Double.parseDouble(c[0]), Double.parseDouble(c[1])); }
            case "scrollburst" -> {
                String[] c = rest.split(" ");
                double sx = Double.parseDouble(c[0]), sy = Double.parseDouble(c[1]);
                int count = Integer.parseInt(c[2]);
                long period = 1000L / Integer.parseInt(c[3]);
                var access = (com.roblocraft.mixin.client.MouseAccess) mc.mouseHandler;
                long window = mc.getWindow().getWindow();
                new Thread(() -> {
                    try { for (int i = 0; i < count; i++) { mc.execute(() -> access.robloxScroll(window, sx, sy)); Thread.sleep(period); } } catch (InterruptedException ignored) { }
                }, "MpControl-scrollburst").start();
            }
            case "hotbar" -> mc.player.getInventory().selected = Integer.parseInt(rest);
            case "gear" -> { if (rest.equals("click")) com.roblocraft.client.gear.GearClient.click(); else com.roblocraft.client.gear.GearClient.release(); }
            case "worldclick" -> {
                var target = other(mc, rest);
                if (target == null) { out("worldclick no player " + rest); break; }
                var p = WorldProjection.project(target.position().add(0, .9, 0));
                if (p == null) { out("worldclick offscreen " + rest); break; }
                double x = p.x() * UiConfig.scale() * mc.getWindow().getScreenWidth() / mc.getWindow().getWidth(), y = p.y() * UiConfig.scale() * mc.getWindow().getScreenHeight() / mc.getWindow().getHeight();
                var mouse = (com.roblocraft.mixin.client.MouseAccess) mc.mouseHandler;
                mouse.robloxCursorX(x); mouse.robloxCursorY(y);
                boolean used = AvatarContextMenu.world(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_PRESS, x, y);
                AvatarContextMenu.world(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_RELEASE, x, y);
                out("worldclick " + rest + " consumed=" + used + " open=" + AvatarContextMenu.open());
            }
            case "srvrig" -> {
                var server = mc.getSingleplayerServer();
                var sp = server == null ? null : server.getPlayerList().getPlayer(mc.player.getUUID());
                if (sp == null) { out("srvrig none"); break; }
                var s = (com.roblocraft.roblox.UsernameState) sp;
                out("srvrig name=" + s.robloxUsername() + " id=" + s.robloxUserId() + " rig=" + s.robloxRig() + " height=" + s.robloxHeight() + " client r15=" + UsernameClient.rig(mc.player.getUUID()));
            }
            case "pickat" -> {
                String[] c = rest.split(" ");
                var p = WorldProjection.project(new net.minecraft.world.phys.Vec3(Double.parseDouble(c[0]), Double.parseDouble(c[1]), Double.parseDouble(c[2])));
                if (p == null) { out("pickat offscreen"); break; }
                var mouse = (com.roblocraft.mixin.client.MouseAccess) mc.mouseHandler;
                mouse.robloxCursorX(p.x() * UiConfig.scale() * mc.getWindow().getScreenWidth() / mc.getWindow().getWidth());
                mouse.robloxCursorY(p.y() * UiConfig.scale() * mc.getWindow().getScreenHeight() / mc.getWindow().getHeight());
                RobloxCamera.INSTANCE.pick(1);
                var h = mc.hitResult;
                var cam = mc.gameRenderer.getMainCamera().getPosition();
                out("pickat cam=" + String.format("%.2f,%.2f,%.2f", cam.x, cam.y, cam.z) + " player=" + mc.player.blockPosition().toShortString() + " " + (h instanceof net.minecraft.world.phys.BlockHitResult b ? h.getType() + " " + b.getBlockPos().toShortString() + " " + b.getDirection() : String.valueOf(h == null ? null : h.getType())));
            }
            case "menuitem" -> {
                var pt = AvatarContextMenu.capturePoint("item:" + rest);
                var mouse = (com.roblocraft.mixin.client.MouseAccess) mc.mouseHandler;
                mouse.robloxCursorX(pt[0]); mouse.robloxCursorY(pt[1]);
                AvatarContextMenu.mouse(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_PRESS, pt[0], pt[1]);
                AvatarContextMenu.mouse(GLFW.GLFW_MOUSE_BUTTON_LEFT, GLFW.GLFW_RELEASE, pt[0], pt[1]);
            }
            case "inspect" -> { var t = other(mc, rest); if (t != null) mc.setScreen(new InspectScreen(t.getUUID())); else out("inspect no player " + rest); }
            case "disconnect" -> { if (mc.level != null) mc.level.disconnect(); mc.disconnect(); }
            case "connect" -> {
                var address = net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(rest);
                var data = new net.minecraft.client.multiplayer.ServerData("mp", rest, net.minecraft.client.multiplayer.ServerData.Type.OTHER);
                net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new net.minecraft.client.gui.screens.TitleScreen(), mc, address, data, false, null);
            }
            case "relay" -> { out("state " + com.roblocraft.client.roblox.RelayClient.debug()); for (String l : com.roblocraft.client.roblox.RelayClient.recent()) out("relaylog " + l); }
            case "relayinject" -> out("relayinject " + com.roblocraft.client.roblox.RelayDev.inject(rest));
            case "state" -> out("state " + state(mc));
            case "grid" -> out("no grid");
            case "lighting" -> out(com.roblocraft.client.lighting.RbxLighting.debug());
            case "decals" -> out(com.roblocraft.client.LuauFxClient.decalDebug());
            case "materials" -> out(com.roblocraft.client.PartMaterials.stats() + " place=" + com.roblocraft.luau.client.VisualLighting.placeMaterials() + " " + com.roblocraft.client.lighting.RbxRender.maps() + " " + com.roblocraft.client.PartMaterials.failures());
            case "lights" -> out(com.roblocraft.client.lighting.RbxLights.debug());
                        case "echo" -> out("echo " + rest);
            case "reloadres" -> mc.reloadResourcePacks();
            case "inv" -> {
                var inv = mc.player.getInventory();
                var sb = new StringBuilder("inv sel=" + inv.selected);
                for (int i = 0; i < inv.getContainerSize(); i++) { var st = inv.getItem(i); if (!st.isEmpty()) sb.append(" | ").append(i).append(":").append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath()).append("x").append(st.getCount()).append(st.isDamageableItem() ? "(d" + st.getDamageValue() + "/" + st.getMaxDamage() + ")" : ""); }
                out(sb.toString());
            }
            case "opentable" -> {
                String[] c = rest.split(" ");
                var pos = new net.minecraft.core.BlockPos(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]));
                mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false));
            }
            case "craft" -> {
                if (!(mc.player.containerMenu instanceof net.minecraft.world.inventory.CraftingMenu menu)) { out("craft no crafting menu"); break; }
                var holder = mc.level.getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.parse(rest.contains(":") ? rest : "roblocraft:" + rest)).orElse(null);
                if (holder == null || !(holder.value() instanceof net.minecraft.world.item.crafting.CraftingRecipe recipe)) { out("craft unknown recipe " + rest); break; }
                var ingredients = recipe.getIngredients();
                int width = recipe instanceof net.minecraft.world.item.crafting.ShapedRecipe shaped ? shaped.getWidth() : 3;
                int id = menu.containerId;
                for (int i = 0; i < ingredients.size(); i++) {
                    var ing = ingredients.get(i);
                    if (ing.isEmpty()) continue;
                    int slot = (recipe instanceof net.minecraft.world.item.crafting.ShapedRecipe) ? 1 + (i / width) * 3 + (i % width) : 1 + i;
                    int from = -1;
                    for (int k = 10; k < 46 && from < 0; k++) if (ing.test(menu.getSlot(k).getItem())) from = k;
                    if (from < 0) { out("craft missing ingredient " + i + " for " + rest); break; }
                    mc.gameMode.handleInventoryMouseClick(id, from, 0, net.minecraft.world.inventory.ClickType.PICKUP, mc.player);
                    mc.gameMode.handleInventoryMouseClick(id, slot, 1, net.minecraft.world.inventory.ClickType.PICKUP, mc.player);
                    mc.gameMode.handleInventoryMouseClick(id, from, 0, net.minecraft.world.inventory.ClickType.PICKUP, mc.player);
                }
            }
            case "take" -> {
                if (!(mc.player.containerMenu instanceof net.minecraft.world.inventory.CraftingMenu menu)) { out("take no crafting menu"); break; }
                var result = menu.getSlot(0).getItem();
                out("take result=" + (result.isEmpty() ? "EMPTY" : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(result.getItem()).getPath() + "x" + result.getCount()));
                if (!result.isEmpty()) mc.gameMode.handleInventoryMouseClick(menu.containerId, 0, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, mc.player);
            }
            case "fx" -> {
                var sb = new StringBuilder("fx counts=" + com.roblocraft.client.fx.FxSystem.counts());
                for (var e : com.roblocraft.client.fx.FxSystem.emitters()) if (!e.particles.isEmpty()) { var t = e.frame.getTranslation(new org.joml.Vector3f()); sb.append(String.format(" | %s n=%d emitting=%b at %.1f,%.1f,%.1f", e.settings.name, e.particles.size(), e.emitting, t.x, t.y, t.z)); }
                out(sb.toString());
            }
            case "vp" -> {
                var sb = new StringBuilder("vp total=" + mc.particleEngine.countParticles());
                try {
                    var f = net.minecraft.client.particle.ParticleEngine.class.getDeclaredField("particles");
                    f.setAccessible(true);
                    var map = (java.util.Map<?, ?>) f.get(mc.particleEngine);
                    for (var q : map.values()) for (var o : (java.util.Collection<?>) q) {
                        var pp = (net.minecraft.client.particle.Particle) o;
                        var bb = pp.getBoundingBox();
                        sb.append(String.format(" | %s at %.1f,%.1f,%.1f", pp.getClass().getSimpleName(), (bb.minX + bb.maxX) / 2, bb.minY, (bb.minZ + bb.maxZ) / 2));
                    }
                } catch (Exception e) { sb.append(" err ").append(e); }
                out(sb.toString());
            }
            case "rawkey" -> { String[] c = rest.split(" "); mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), Integer.parseInt(c[0]), 0, c[1].equals("down") ? 1 : 0, 0); }
            case "rawbutton" -> { String[] c = rest.split(" "); ((com.roblocraft.mixin.client.MouseAccess) mc.mouseHandler).robloxPress(mc.getWindow().getWindow(), Integer.parseInt(c[0]), c[1].equals("down") ? 1 : 0, 0); }
            case "rawmouse" -> { String[] c = rest.split(" "); ((com.roblocraft.mixin.client.MouseAccess) mc.mouseHandler).robloxMove(mc.getWindow().getWindow(), Double.parseDouble(c[0]), Double.parseDouble(c[1])); }
            case "guichar" -> { try{var m=net.minecraft.client.KeyboardHandler.class.getDeclaredMethod("charTyped",long.class,int.class,int.class);m.setAccessible(true);for(int o=0;o<rest.length();){int cp=rest.codePointAt(o);o+=Character.charCount(cp);m.invoke(mc.keyboardHandler,mc.getWindow().getWindow(),cp,0);}}catch(Exception ex){out("guichar failed "+ex);} out("guichar "+rest.length()); }
            case "drop" -> mc.player.drop(false);
            case "creative" -> {
                var screen = new net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen(mc.player, mc.player.connection.enabledFeatures(), true);
                mc.setScreen(screen);
                var tab = net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("roblocraft", "gears"));
                var select = net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen.class.getDeclaredMethod("selectTab", net.minecraft.world.item.CreativeModeTab.class);
                select.setAccessible(true);
                select.invoke(screen, tab);
                String[] cc = rest.split(" ");
                if (cc.length > 1) ((net.fabricmc.fabric.api.client.itemgroup.v1.FabricCreativeInventoryScreen) screen).switchToPage(Integer.parseInt(cc[1]));
                select.invoke(screen, tab);
                float scroll = Float.parseFloat(cc[0]);
                var field = net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen.class.getDeclaredField("scrollOffs");
                field.setAccessible(true);
                field.setFloat(screen, scroll);
                screen.getMenu().scrollTo(scroll);
                out("creative tab=" + (tab == null ? "missing" : tab.getDisplayName().getString()) + " items=" + screen.getMenu().items.size());
            }
            case "quit" -> mc.stop();
            default -> { if (!com.roblocraft.client.netown.NetOwnProbe.run(mc, cmd, rest, MpControl::out)) out("unknown " + line); }
        }
    }

    private static JsonObject state(Minecraft mc) {
        var o = new JsonObject();
        o.addProperty("screen", mc.screen == null ? null : mc.screen.getClass().getSimpleName());
        o.addProperty("serverFeatures", com.roblocraft.RobloxServer.serverPresent());
        o.addProperty("robloxMode", RobloxPlayerState.INSTANCE.isEnabled());
        if (mc.player == null || mc.level == null) return o;
        var p = mc.player;
        o.addProperty("name", p.getGameProfile().getName());
        o.addProperty("pos", String.format("%.2f,%.2f,%.2f", p.getX(), p.getY(), p.getZ()));
        o.addProperty("health", p.getHealth());
        o.addProperty("alive", p.isAlive());
        o.addProperty("gamemode", String.valueOf(mc.gameMode == null ? null : mc.gameMode.getPlayerMode()));
        o.addProperty("holding", p.getMainHandItem().toString());
        o.addProperty("camera", String.format(java.util.Locale.ROOT, "yaw=%.3f pitch=%.3f zoom=%.3f slot=%d gesture[%s]", RobloxCamera.INSTANCE.getYaw(), RobloxCamera.INSTANCE.getPitch(), RobloxCamera.INSTANCE.getZoom(), p.getInventory().selected, com.roblocraft.client.camera.TrackpadScroll.INSTANCE.lastGesture()));
        o.addProperty("humanoidState", String.valueOf(RobloxPlayerState.INSTANCE.getController().getState()));
        o.addProperty("controllerYaw", Math.round(net.minecraft.util.Mth.wrapDegrees((float) Math.toDegrees(RobloxPlayerState.INSTANCE.getController().getYaw()))));
        o.addProperty("delta", String.format("%.3f,%.3f,%.3f", p.getDeltaMovement().x, p.getDeltaMovement().y, p.getDeltaMovement().z));
        var players = new JsonArray();
        for (var q : mc.level.players()) {
            var e = new JsonObject();
            var id = q.getUUID();
            e.addProperty("name", q.getGameProfile().getName());
            e.addProperty("roblox", UsernameClient.displayName(id, "-"));
            e.addProperty("userId", UsernameClient.userId(id));
            e.addProperty("r15", UsernameClient.rig(id));
            e.addProperty("definition", UsernameClient.definition(id) == null ? "none" : UsernameClient.definition(id).getClass().getSimpleName());
            var shown = UsernameClient.definition(id);
            e.addProperty("parts", shown == null ? 0 : shown.parts().size());
            e.addProperty("layered", shown == null ? 0 : shown.parts().stream().filter(x -> x.index() == com.roblocraft.roblox.BuiltAvatar.SKINNED).count());
            e.addProperty("effects", shown == null ? 0 : shown.effects().size());
            e.addProperty("tier", UsernameClient.tier(id));
            e.addProperty("pos", String.format("%.2f,%.2f,%.2f", q.getX(), q.getY(), q.getZ()));
            e.addProperty("health", q.getHealth());
            e.addProperty("alive", q.isAlive());
            e.addProperty("motion", String.valueOf(AvatarClient.motion(q).state()));
            e.addProperty("bodyYaw", Math.round(net.minecraft.util.Mth.wrapDegrees(AvatarClient.bodyYaw(q, 1))));
            var tilt = AvatarClient.tilt(q, 1);
            e.addProperty("tiltW", Math.round(tilt.w * 1000) / 1000f);
            e.addProperty("flying", AvatarClient.flying(q));
            e.addProperty("held", q.getMainHandItem().getItem().toString());
            e.addProperty("mode", com.roblocraft.RobloxServer.visual(q) ? "roblox" : "minecraft");
            e.addProperty("maxHealth", q.getMaxHealth());
            players.add(e);
        }
        o.add("players", players);
        var types = new JsonObject();
        for (var e : mc.level.entitiesForRendering()) { if (e instanceof net.minecraft.world.entity.player.Player) continue; String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(); types.addProperty(id, (types.has(id) ? types.get(id).getAsInt() : 0) + 1); }
        o.add("entities", types);
        var parts = new JsonArray();
        var sorted = new java.util.ArrayList<com.roblocraft.parts.PhysicsPartEntity>(mc.level.getEntitiesOfClass(com.roblocraft.parts.PhysicsPartEntity.class, p.getBoundingBox().inflate(48)));
        sorted.sort(java.util.Comparator.comparingDouble(e -> e.getX() * 1000 + e.getZ() + e.getY() * .001));
        for (var e : sorted) { if (parts.size() >= 12) break; parts.add(String.format("%.2f,%.2f,%.2f a=%b", e.getX(), e.getY(), e.getZ(), e.anchored)); }
        o.add("parts", parts);
        return o;
    }
}
