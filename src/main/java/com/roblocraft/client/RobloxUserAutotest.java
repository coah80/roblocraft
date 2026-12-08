package com.roblocraft.client;

import com.mojang.authlib.GameProfile;
import com.roblocraft.Roblocraft;
import com.roblocraft.client.avatar.AvatarClient;
import com.roblocraft.client.avatar.AvatarConfig;
import com.roblocraft.client.avatar.AvatarDefinition;
import com.roblocraft.client.avatar.R15Rig;
import com.roblocraft.client.roblox.AnimationStore;
import com.roblocraft.client.camera.RobloxCamera;
import com.roblocraft.client.roblox.RobloxNames;
import com.roblocraft.client.roblox.UsernameClient;
import com.roblocraft.client.roblox.RoblocraftSettingsScreen;
import com.roblocraft.client.ui.CoreGui;
import com.roblocraft.client.ui.RobloxMenu;
import com.roblocraft.client.ui.UiConfig;
import com.roblocraft.roblox.AvatarFixture;
import com.roblocraft.roblox.AvatarHttp;
import com.roblocraft.roblox.UsernamePayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class RobloxUserAutotest {
    private enum Phase { WORLD, LIVE, LIVE_SHOT, FULL, FULL_SHOT, REMOTES, REMOTE_SHOT, FIRST_PERSON, VANILLA, OCCLUDED, ERROR, ERROR_SHOT, PARTIAL, PARTIAL_SHOT, BASIC, BASIC_SHOT, R15_LOAD, R15_SYNC, R15_REMOTE, R15_ANIM, R15_WHEEL, R15_SETTINGS, R15_BACK, SETTINGS, ESC, TUTORIAL, PAUSE, TITLE, TITLE_SETTINGS, FINISH, DONE }
    private static final boolean MANUAL_LIVE = Boolean.getBoolean("roblocraft.avatar.manualLive");
    private static AvatarFixture fixture;
    private static AvatarHttp transport;
    private static Path temporary;
    private static String savedUsername;
    private static boolean savedRig;
    private static double savedScale;
    private static boolean initialized, restored;
    private static int phaseTicks, cacheNumber, pendingShots;
    private static long deadline;
    private static Phase phase = Phase.WORLD;
    private static CompletableFuture<Void> world;
    private static CompletableFuture<Boolean> synchronizedPlayer;
    private static AvatarDefinition previous, full;
    private static RemotePlayer remote, builderman;
    private static boolean remoteR15;
    private static java.util.List<com.roblocraft.client.avatar.EmoteWheel.Slot> wheelSlots = java.util.List.of();

    public static boolean prepare(Minecraft mc) {
        if (initialized) return phase != Phase.DONE;
        initialized = true;
        savedUsername = AvatarConfig.robloxUsername;
        savedRig = AvatarConfig.r15;
        UsernameClient.setRig(false);
        savedScale = UiConfig.uiScale;
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> restore());
        try {
            temporary = Files.createTempDirectory("roblocraft-robloxuser-");
            if (MANUAL_LIVE) {
                UsernameClient.manualLive(temporary);
                Roblocraft.LOGGER.info("[RoblocraftAuto] robloxuser manualLive=true username=builderman key=none cache={}", temporary);
            } else {
                fixture = new AvatarFixture(temporary);
                transport = new AvatarHttp(fixture.uri());
                freshCache();
                Roblocraft.LOGGER.info("[RoblocraftAuto] robloxuser offline fixture={} cache={}", fixture.uri(), temporary);
            }
            UsernameClient.setUsername("");
            UiConfig.uiScale = 1;
            mc.options.hideGui = false;
            GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1280, 720);
            advance(Phase.WORLD);
            return true;
        } catch (Exception error) {
            AutotestResults.fail("robloxuser", "fixture_start", error);
            finish(mc);
            return false;
        }
    }

    private static void freshCache() {
        UsernameClient.fixture(transport, temporary.resolve("case-" + cacheNumber++));
    }

    private static void advance(Phase next) {
        phase = next;
        phaseTicks = 0;
        deadline = System.nanoTime() + 60_000_000_000L;
        Roblocraft.LOGGER.info("[RoblocraftAuto] robloxuser phase={}", next);
    }

    private static void check(String name, boolean ok, Object value) { AutotestResults.check("robloxuser", name, ok, value); }

    private static void shot(Minecraft mc, String name) {
        screenshot(mc, name, "robloxuser_" + name + ".png");
    }

    private static void screenshot(Minecraft mc, String name, String filename) {
        pendingShots++;
        Screenshot.grab(mc.gameDirectory, filename, mc.getMainRenderTarget(), message -> mc.execute(() -> {
            pendingShots--;
            Roblocraft.LOGGER.info("[RoblocraftAuto] robloxuser screenshot={} {}", filename, message.getString());
        }));
    }

    private static AvatarDefinition local(Minecraft mc) {
        return UsernameClient.definition(mc.player.getUUID());
    }

    private static boolean loaded(Minecraft mc, String status) {
        return local(mc) != null && local(mc) != previous && UsernameClient.status().equals(status);
    }

    private static void refresh(Minecraft mc, Phase next) {
        previous = local(mc);
        freshCache();
        UsernameClient.request(mc.player.getUUID(), "FixtureUser");
        advance(next);
    }

    private static RemotePlayer player(Minecraft mc, String id, String name, int entityId) {
        var player = new RemotePlayer(mc.level, new GameProfile(UUID.fromString(id), name));
        player.setId(entityId);
        player.setNoGravity(true);
        player.setOnGround(true);
        mc.level.addEntity(player);
        return player;
    }

    private static EditBox field(Screen screen, String label) {
        return screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
            .filter(box -> box.getMessage().getString().equals(label)).findFirst().orElseThrow();
    }

    public static void tick(Minecraft mc) {
        if (phase == Phase.DONE) return;
        phaseTicks++;
        mc.getToasts().clear();
        if (System.nanoTime() > deadline) {
            AutotestResults.fail("robloxuser", "timeout_" + phase, UsernameClient.status());
            finish(mc);
            return;
        }
        try {
            if (remote != null) remote.setPos(mc.player.position().add(-1.6, 0, 0));
            if (builderman != null) builderman.setPos(mc.player.position().add(1.6, 0, 0));
            switch (phase) {
                case WORLD -> {
                    if (world == null) {
                        var server = mc.getSingleplayerServer();
                        if (server == null) return;
                        world = new CompletableFuture<>();
                        var id = mc.player.getUUID();
                        server.execute(() -> {
                            try {
                                var player = server.getPlayerList().getPlayer(id);
                                if (player == null) throw new IllegalStateException("Missing test player");
                                var level = player.serverLevel();
                                for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) {
                                    level.setBlockAndUpdate(new BlockPos(x, -61, z), Blocks.GRASS_BLOCK.defaultBlockState());
                                    for (int y = -60; y <= -51; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                                }
                                level.setDayTime(6000);
                                player.setGameMode(GameType.CREATIVE);
                                player.getInventory().clearContent();
                                player.setHealth(player.getMaxHealth());
                                player.teleportTo(.5, -60, .5);
                                player.setYRot(0);
                                player.setXRot(0);
                                world.complete(null);
                            } catch (Exception error) { world.completeExceptionally(error); }
                        });
                    }
                    if (!world.isDone() || phaseTicks < 30 || Math.abs(mc.player.getY() + 60) > .1 || mc.screen != null) return;
                    world.join();
                    if (!RobloxPlayerState.INSTANCE.isEnabled()) RobloxPlayerState.INSTANCE.toggle();
                    RobloxCamera.INSTANCE.setView(180, 12, 12);
                    CoreGui.chat = true;
                    check("classic_default",AvatarClient.definition(mc.player)==AvatarDefinition.CLASSIC,AvatarClient.definition(mc.player).id());
                    previous = local(mc);
                    UsernameClient.setUsername(MANUAL_LIVE ? "builderman" : "FixtureUser");
                    advance(MANUAL_LIVE ? Phase.LIVE : Phase.FULL);
                }
                case LIVE -> {
                    String status = UsernameClient.status();
                    if (!status.startsWith("Loaded ") && !status.startsWith("Error ") && !status.equals("User not found")) return;
                    var definition = local(mc);
                    String tier = status.startsWith("Loaded R6 full") ? "FULL" : status.startsWith("Loaded R6 partial") ? "PARTIAL"
                        : status.startsWith("Loaded basic") ? "BASIC" : "ERROR";
                    Roblocraft.LOGGER.info("[RoblocraftAuto] robloxuser manualLive builderman tier={} status={}", tier, status);
                    check("manual_live_builderman", definition != null && definition.id() == 156 && status.startsWith("Loaded "), status);
                    advance(Phase.LIVE_SHOT);
                }
                case LIVE_SHOT -> {
                    if (phaseTicks < 20) return;
                    screenshot(mc, "live_builderman", "robloxuser-live-builderman.png");
                    advance(Phase.FINISH);
                }
                case FULL -> {
                    if (!loaded(mc, "Loaded R6 full")) return;
                    full = local(mc);
                    check("full_avatar_installed", full.id()==1001&&full.parts().size()==7&&AvatarClient.definition(mc.player)==full,full.parts().size());
                    check("resolved_username_not_displayname", RobloxNames.name(mc.player.getUUID(), "MinecraftLocal").equals("FixtureUser"), RobloxNames.name(mc.player.getUUID(), "MinecraftLocal"));
                    advance(Phase.FULL_SHOT);
                }
                case FULL_SHOT -> {
                    if (phaseTicks < 20) return;
                    shot(mc, "full");
                    remote = player(mc, "c19070c0-aab4-4a25-a56f-00a94955c001", "coah_remote", -225);
                    builderman = player(mc, "c19070c0-aab4-4a25-a56f-00a94955c002", "coah_builder", -226);
                    UsernameClient.receive(new UsernamePayload(remote.getUUID(), "FixtureUser", 1001));
                    UsernameClient.receive(new UsernamePayload(builderman.getUUID(), "builderman", 156));
                    advance(Phase.REMOTES);
                }
                case REMOTES -> {
                    var same = UsernameClient.definition(remote.getUUID());
                    var different = UsernameClient.definition(builderman.getUUID());
                    if (same == null || different == null) return;
                    if(synchronizedPlayer==null){var serverPlayer=mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());if(serverPlayer==null||!((com.roblocraft.roblox.UsernameState)serverPlayer).robloxUsername().equals("FixtureUser")||((com.roblocraft.roblox.UsernameState)serverPlayer).robloxUserId()!=1001)return;synchronizedPlayer=new CompletableFuture<>();var id=mc.player.getUUID();mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(id);var state=(com.roblocraft.roblox.UsernameState)p;var tag=p.saveWithoutId(new net.minecraft.nbt.CompoundTag());com.roblocraft.roblox.UsernameServer.request(p,"FixtureUser",0);com.roblocraft.roblox.UsernameServer.request(p,"FixtureUser",1001);boolean valid=tag.getString("RoblocraftUsername").equals("FixtureUser")&&tag.getLong("RoblocraftUserId")==1001&&!com.roblocraft.roblox.UsernameServer.request(p,"bad name",0)&&!com.roblocraft.roblox.UsernameServer.request(p,"builderman",156)&&state.robloxUsername().equals("FixtureUser");synchronizedPlayer.complete(valid);});return;}
                    if(!synchronizedPlayer.isDone())return;
                    check("c2s_server_nbt_validation_rate_limit",synchronizedPlayer.join(),"FixtureUser/1001 persisted, invalid and early change rejected");
                    check("remote_synced_avatar", same.id() == 1001 && same.parts().size() == 7 && AvatarClient.definition(remote) == same, same.parts().size());
                    check("builderman_different_avatar", different.id() == 156 && different.parts().size() == 6 && AvatarClient.definition(builderman) == different && different.id() != same.id(), different.id());
                    check("per_user_request_coalescing",fixture.avatarRequests.get()==2,fixture.avatarRequests.get());
                    check("remote_display_name", RobloxNames.name(remote.getUUID(), "coah_remote").equals("FixtureUser"), RobloxNames.name(remote.getUUID(), "coah_remote"));
                    check("builderman_display_name", RobloxNames.name(builderman.getUUID(), "coah_builder").equals("builderman"), RobloxNames.name(builderman.getUUID(), "coah_builder"));
                    check("minecraft_name_fallback", RobloxNames.name(UUID.fromString("c19070c0-aab4-4a25-a56f-00a94955c003"), "coah_fallback").equals("coah_fallback"), "coah_fallback");
                    remote.setHealth(remote.getMaxHealth() * .4f);
                    builderman.setHealth(builderman.getMaxHealth());
                    CoreGui.add(RobloxNames.name(remote.getUUID(), "coah_remote"), "offline avatar sync");
                    advance(Phase.REMOTE_SHOT);
                }
                case REMOTE_SHOT -> {
                    if (phaseTicks < 15) return;
                    shot(mc, "remote_names_health");
                    RobloxCamera.INSTANCE.setView(0,0,.5);
                    advance(Phase.FIRST_PERSON);
                }
                case FIRST_PERSON -> {
                    if(phaseTicks<15)return;
                    check("local_first_person_nametag_hidden",!com.roblocraft.client.roblox.RobloxNametag.visible(mc.player),RobloxCamera.INSTANCE.firstPerson());
                    shot(mc,"first_person");
                    RobloxPlayerState.INSTANCE.toggle();
                    mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
                    advance(Phase.VANILLA);
                }
                case VANILLA -> {
                    mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
                    if(phaseTicks<15)return;
                    check("f8_vanilla_nametags",!RobloxPlayerState.INSTANCE.isEnabled(),"vanilla renderer active");
                    shot(mc,"vanilla_nametags");
                    RobloxPlayerState.INSTANCE.toggle();
                    mc.player.setYRot(0);mc.player.yBodyRot=0;
                    RobloxCamera.INSTANCE.setView(180,12,12);
                    mc.getSingleplayerServer().execute(()->{for(int x=-2;x<=-1;x++)for(int y=-60;y<=-54;y++)mc.getSingleplayerServer().overworld().setBlockAndUpdate(new BlockPos(x,y,2),Blocks.STONE.defaultBlockState());});
                    advance(Phase.OCCLUDED);
                }
                case OCCLUDED -> {
                    if(phaseTicks<20)return;
                    shot(mc,"nametag_occlusion");
                    mc.getSingleplayerServer().execute(()->{for(int x=-2;x<=-1;x++)for(int y=-60;y<=-54;y++)mc.getSingleplayerServer().overworld().setBlockAndUpdate(new BlockPos(x,y,2),Blocks.AIR.defaultBlockState());});
                    fixture.avatarDown=true;
                    refresh(mc,Phase.ERROR);
                }
                case ERROR -> {
                    if (!UsernameClient.status().startsWith("Error ")) return;
                    check("avatar_api_error", UsernameClient.status().contains("503"), UsernameClient.status());
                    check("error_retains_previous_avatar", local(mc) == previous && local(mc) == full && AvatarClient.definition(mc.player) == full, local(mc).parts().size());
                    advance(Phase.ERROR_SHOT);
                }
                case ERROR_SHOT -> {
                    if (phaseTicks < 15) return;
                    shot(mc, "avatar_api_error");
                    fixture.avatarDown = false;
                    fixture.clothingDenied = true;
                    refresh(mc, Phase.PARTIAL);
                }
                case PARTIAL -> {
                    if (!loaded(mc, "Loaded R6 partial")) return;
                    check("clothing401_partial", local(mc).id() == 1001 && local(mc).parts().size() == 7 && AvatarClient.definition(mc.player)==local(mc), local(mc).parts().size());
                    advance(Phase.PARTIAL_SHOT);
                }
                case PARTIAL_SHOT -> {
                    if (phaseTicks < 15) return;
                    shot(mc, "partial_clothing401");
                    fixture.allDenied = true;
                    refresh(mc, Phase.BASIC);
                }
                case BASIC -> {
                    if (!loaded(mc, "Loaded basic")) return;
                    check("all401_basic_six_parts", local(mc).id() == 1001 && local(mc).parts().size() == 6 && AvatarClient.definition(mc.player)==local(mc), local(mc).parts().size());
                    check("remote_avatar_unchanged", AvatarClient.definition(remote).parts().size() == 7 && AvatarClient.definition(builderman).id() == 156, AvatarClient.definition(remote).parts().size());
                    advance(Phase.BASIC_SHOT);
                }
                case BASIC_SHOT -> {
                    if (phaseTicks < 15) return;
                    shot(mc, "basic_all401");
                    fixture.allDenied=false;fixture.clothingDenied=false;freshCache();
                    previous=local(mc);UsernameClient.setUsername("FixtureR15");UsernameClient.setRig(true);
                    advance(Phase.R15_LOAD);
                }
                case R15_LOAD -> {
                    var definition = local(mc);
                    if (definition == null || !definition.isR15() || !UsernameClient.status().equals("Loaded R15 full")) return;
                    check("r15_avatar_installed", definition.parts().size() == 16 && AvatarClient.definition(mc.player) == definition && AvatarClient.r15(mc.player) && definition.layout().heightScale == 1.05f, definition.parts().size());
                    advance(Phase.R15_SYNC);
                }
                case R15_SYNC -> {
                    var definition = local(mc);
                    var serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    var state = (com.roblocraft.roblox.UsernameState) serverPlayer;
                    float expected = definition.layout().height * .36f;
                    if (state.robloxRig() != 1 || Math.abs(state.robloxHeight() - definition.layout().height) > .01f || Math.abs(serverPlayer.getBbHeight() - expected) > .01f || Math.abs(mc.player.getBbHeight() - expected) > .01f) return;
                    check("r15_rig_choice_reaches_server_and_sizes_hitbox", true, serverPlayer.getBbHeight() + " vs " + expected);
                    UsernameClient.receive(new UsernamePayload(remote.getUUID(), "FixtureUser", 1001, 1, 5f));
                    advance(Phase.R15_REMOTE);
                }
                case R15_REMOTE -> {
                    var definition = UsernameClient.definition(remote.getUUID());
                    if (phaseTicks == 1 || definition == null) return;
                    if (definition.isR15() && AvatarClient.r15(remote)) {
                        if (!remoteR15) {
                            remoteR15 = true;
                            check("rig_toggle_syncs_to_another_player_as_r15", AvatarClient.definition(remote) == definition && definition.parts().size() >= 15, definition.parts().size());
                            UsernameClient.receive(new UsernamePayload(remote.getUUID(), "FixtureUser", 1001, 0, 0f));
                        }
                    } else if (remoteR15 && !definition.isR15() && !AvatarClient.r15(remote)) {
                        check("rig_toggle_syncs_back_to_r6", AvatarClient.definition(remote) == definition, definition.parts().size());
                        advance(Phase.R15_ANIM);
                    }
                }
                case R15_ANIM -> {
                    var animator = AvatarClient.r15Animator(mc.player);
                    if (phaseTicks < 45 || !animator.slot().equals("idle") || AnimationStore.INSTANCE.clip(313) == null) return;
                    var rotation = AvatarClient.poses15(mc.player, 1)[R15Rig.RIGHT_UPPER_ARM].getUnnormalizedRotation(new org.joml.Quaternionf());
                    check("r15_equipped_animation_package_drives_joints", rotation.angle() > .05f, rotation.angle());
                    mc.setScreen(new com.roblocraft.client.ui.EmoteWheelScreen());
                    advance(Phase.R15_WHEEL);
                }
                case R15_WHEEL -> {
                    if (phaseTicks <= 20 && !(mc.screen instanceof com.roblocraft.client.ui.EmoteWheelScreen)) return;
                    if (phaseTicks == 1) {
                        wheelSlots = ((com.roblocraft.client.ui.EmoteWheelScreen) mc.screen).slots();
                        check("emote_wheel_shows_equipped_emotes_by_slot", wheelSlots.get(0).key().equals("asset:401") && wheelSlots.get(2).label().equals("Fixture Wave") && wheelSlots.get(1).empty(), wheelSlots.get(0).label() + "/" + wheelSlots.get(2).label());
                        return;
                    }
                    if (phaseTicks == 15) shot(mc, "emote_wheel");
                    if (phaseTicks == 20) {
                        mc.setScreen(null);
                        check("emote_wheel_slot_plays_equipped_emote", AvatarClient.emote(wheelSlots.get(2).key()), wheelSlots.get(2).key());
                    }
                    if (phaseTicks > 20 && AvatarClient.r15Animator(mc.player).emoting()) {
                        check("equipped_emote_clip_plays_on_animator", AvatarClient.r15Animator(mc.player).slot().equals("emote"), AvatarClient.r15Animator(mc.player).slot());
                        shot(mc, "emote_playing");
                        mc.setScreen(new RoblocraftSettingsScreen(null));
                        advance(Phase.R15_SETTINGS);
                    }
                }
                case R15_SETTINGS -> {
                    if (phaseTicks < 25 || UsernameClient.preview().parts().size() != 16) return;
                    check("settings_preview_follows_r15_toggle", UsernameClient.preview().isR15() && UsernameClient.preview().id() == 2001, UsernameClient.preview().parts().size());
                    shot(mc, "settings_r15");
                    UsernameClient.setRig(false);
                    mc.setScreen(null);
                    UsernameClient.setUsername("FixtureUser");freshCache();
                    advance(Phase.R15_BACK);
                }
                case R15_BACK -> {
                    var serverPlayer = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    if (local(mc) == null || local(mc).isR15() || local(mc).id() != 1001 || Math.abs(serverPlayer.getBbHeight() - 1.8f) > .01f || Math.abs(mc.player.getBbHeight() - 1.8f) > .01f) return;
                    check("r6_choice_restores_hitbox_and_avatar", ((com.roblocraft.roblox.UsernameState) serverPlayer).robloxRig() == 0 && !AvatarClient.r15(mc.player), serverPlayer.getBbHeight());
                    mc.setScreen(new RoblocraftSettingsScreen(null));
                    var username = field(mc.screen, "Roblox Username");
                    check("settings_username_field", username.getValue().equals("FixtureUser"), username.getValue());
                    var key = field(mc.screen, "Open Cloud API key");
                    key.setResponder(value -> {});
                    key.setValue("offline-mask-probe");
                    advance(Phase.SETTINGS);
                }
                case SETTINGS -> {
                    if (phaseTicks < 20 || UsernameClient.preview().parts().size()!=7) return;
                    check("settings_resolved_3d_preview",UsernameClient.preview().id()==1001,UsernameClient.preview().parts().size());
                    shot(mc, "settings_masked");
                    mc.setScreen(new RobloxMenu());
                    var username = field(mc.screen, "Roblox Username");
                    check("esc_username_field", username.getValue().equals("FixtureUser"), username.getValue());
                    advance(Phase.ESC);
                }
                case ESC -> {
                    if (phaseTicks < 25) return;
                    shot(mc, "esc_username");
                    mc.setScreen(new RoblocraftSettingsScreen(null));
                    press(mc.screen,"API key tutorial");advance(Phase.TUTORIAL);
                }
                case TUTORIAL -> {if(phaseTicks<20)return;shot(mc,"release_tutorial");mc.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true));advance(Phase.PAUSE);}
                case PAUSE -> {if(phaseTicks<20)return;shot(mc,"release_pause_button");press(mc.screen,"Roblocraft settings");check("pause_settings_opens",mc.screen instanceof RoblocraftSettingsScreen,mc.screen.getTitle().getString());mc.setScreen(new net.minecraft.client.gui.screens.TitleScreen());advance(Phase.TITLE);}
                case TITLE -> {if(phaseTicks<20)return;shot(mc,"release_title_button");press(mc.screen,"Roblocraft settings");check("title_settings_opens",mc.screen instanceof RoblocraftSettingsScreen,mc.screen.getTitle().getString());field(mc.screen,"Roblox Username").setValue("");advance(Phase.TITLE_SETTINGS);}
                case TITLE_SETTINGS -> {if(phaseTicks<25)return;shot(mc,"release_classic_preview");advance(Phase.FINISH);}
                case FINISH -> {
                    if (pendingShots != 0 || phaseTicks < 5) return;
                    if (!MANUAL_LIVE) check("offline_key_never_sent", fixture.keyRequests.get() == 0 && fixture.cdnKey.isEmpty(), fixture.keyRequests.get());
                    finish(mc);
                }
                case DONE -> {}
            }
        } catch (Exception error) {
            AutotestResults.fail("robloxuser", "exception_" + phase, error);
            finish(mc);
        }
    }

    private static void press(Screen screen,String name){screen.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance).map(net.minecraft.client.gui.components.Button.class::cast).filter(b->b.getMessage().getString().equals(name)).findFirst().orElseThrow().onPress();}
    private static void restore() {
        if (restored) return;
        restored = true;
        if (savedUsername != null) AvatarConfig.username(savedUsername);
        AvatarConfig.rig(savedRig);
        UiConfig.uiScale = savedScale;
        if (fixture != null) fixture.close();
    }

    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        mc.setScreen(null);
        if (remote != null) remote.discard();
        if (builderman != null) builderman.discard();
        restore();
        check("configured_username_restored", savedUsername != null && savedUsername.equals(AvatarConfig.robloxUsername), "restored");

        AutotestResults.finish("robloxuser");
        mc.stop();
    }
}
