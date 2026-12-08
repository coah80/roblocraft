package com.roblocraft.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.roblocraft.Roblocraft;
import com.roblocraft.mixin.client.MouseAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.RecipeBookType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class RecipeCapture {
    private static final int SCALE = 3, WIDTH = 1200, HEIGHT = 900;
    private static List<RecipeHolder<CraftingRecipe>> recipes;
    private static volatile Capture pending;
    private static volatile String error;
    private static int ticks, index, settled, waiting;
    private static int savedScale, savedWidth, savedHeight;
    private static boolean bookPrepared;
    private static boolean requested, savedMode, savedFullscreen, savedHideGui;

    private record Capture(ResourceLocation id, int menuId, List<ItemStack> grid, ItemStack result) {}

    static void tick(Minecraft mc) {
        try {
            ticks++;
            if (ticks == 1) {
                savedScale = mc.options.guiScale().get();
                savedWidth = mc.getWindow().getScreenWidth();
                savedHeight = mc.getWindow().getScreenHeight();
                savedFullscreen = mc.getWindow().isFullscreen();
                savedHideGui = mc.options.hideGui;
                savedMode = RobloxPlayerState.INSTANCE.isEnabled();
                if (savedMode) RobloxPlayerState.INSTANCE.toggle();
                if (savedFullscreen) mc.getWindow().toggleFullScreen();
                GLFW.glfwRestoreWindow(mc.getWindow().getWindow());
                GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), WIDTH, HEIGHT);
                mc.resizeDisplay();
            }
            if (ticks == 10) {
                mc.options.guiScale().set(SCALE);
                mc.resizeDisplay();
            }
            mc.options.hideGui = true;
            mc.getToasts().clear();
            GLFW.glfwSetInputMode(mc.getWindow().getWindow(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_HIDDEN);
            ((MouseAccess) mc.mouseHandler).robloxCursorX(-1000);
            ((MouseAccess) mc.mouseHandler).robloxCursorY(-1000);
            if (error != null) throw new IllegalStateException(error);
            if (ticks < 20) return;
            if (!requested) {
                requested = true;
                waiting = settled = 0;
                var uuid = mc.player.getUUID();
                mc.getSingleplayerServer().execute(() -> {
                    try {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(uuid);
                        var level = player.serverLevel();
                        if (recipes == null) {
                            recipes = new ArrayList<>(level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)
                                .stream().filter(r -> r.id().getNamespace().equals("roblocraft"))
                                .sorted(Comparator.comparing(r -> r.id().toString())).toList());
                        }
                        if (index == recipes.size()) {
                            player.closeContainer();
                            player.getInventory().clearContent();
                            player.setGameMode(GameType.SURVIVAL);
                            for (var holder : recipes) {
                                String path = holder.id().getPath();
                                String category = path.equals("roblox_stud") || path.equals("stud_block") ? "building" : path.startsWith("roblox_") ? "misc" : "equipment";
                                var advancement = player.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath("roblocraft", "recipes/" + category + "/" + holder.id().getPath()));
                                if (advancement == null) throw new IllegalStateException("Missing unlock " + holder.id());
                                for (String criterion : advancement.value().criteria().keySet()) player.getAdvancements().revoke(advancement, criterion);
                            }
                            player.resetRecipes(new ArrayList<>(level.getRecipeManager().getRecipes()));
                            player.inventoryMenu.broadcastChanges();
                            var drop = new net.minecraft.world.entity.item.ItemEntity(level, player.getX(), player.getY(), player.getZ(), new ItemStack(net.minecraft.world.item.Items.STICK));
                            drop.setNoPickUpDelay();
                            drop.playerTouch(player);
                            player.inventoryMenu.broadcastChanges();
                            drop.discard();
                            var pos = player.blockPosition().below();
                            level.setBlockAndUpdate(pos, Blocks.CRAFTING_TABLE.defaultBlockState());
                            player.openMenu(new SimpleMenuProvider((id, inventory, p) ->
                                new CraftingMenu(id, inventory, ContainerLevelAccess.create(level, pos)), Component.translatable("container.crafting")));
                            pending = new Capture(ResourceLocation.fromNamespaceAndPath("roblocraft", "recipe-book"), player.containerMenu.containerId, List.of(), ItemStack.EMPTY);
                            return;
                        }
                        var holder = recipes.get(index);
                        var recipe = holder.value();
                        if (!(recipe instanceof ShapedRecipe || recipe instanceof ShapelessRecipe))
                            throw new IllegalStateException("Unsupported capture recipe " + holder.id());
                        player.closeContainer();
                        player.setGameMode(GameType.SURVIVAL);
                        player.getInventory().clearContent();
                        var pos = player.blockPosition().below();
                        level.setBlockAndUpdate(pos, Blocks.CRAFTING_TABLE.defaultBlockState());
                        player.openMenu(new SimpleMenuProvider((id, inventory, p) ->
                            new CraftingMenu(id, inventory, ContainerLevelAccess.create(level, pos)),
                            Component.translatable("container.crafting")));
                        var menu = (CraftingMenu) player.containerMenu;
                        var grid = new ArrayList<ItemStack>();
                        for (int i = 0; i < 9; i++) grid.add(ItemStack.EMPTY);
                        int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : 3;
                        var ingredients = recipe.getIngredients();
                        for (int i = 0; i < ingredients.size(); i++) {
                            var ingredient = ingredients.get(i);
                            if (ingredient.isEmpty()) continue;
                            var choices = ingredient.getItems();
                            if (choices.length == 0) throw new IllegalStateException("Empty ingredient " + holder.id());
                            grid.set(i / width * 3 + i % width, choices[0].copyWithCount(1));
                        }
                        menu.beginPlacingRecipe();
                        for (int i = 0; i < 9; i++) menu.getSlot(i + 1).set(grid.get(i).copy());
                        menu.finishPlacingRecipe(holder);
                        menu.broadcastChanges();
                        pending = new Capture(holder.id(), menu.containerId, grid,
                            recipe.getResultItem(level.registryAccess()).copy());
                    } catch (Exception e) {
                        error = e.toString();
                    }
                });
                return;
            }
            if (++waiting > 200) throw new IllegalStateException("Timed out waiting for crafting result " + index);
            var capture = pending;
            if (capture == null || !(mc.screen instanceof CraftingScreen screen)
                || screen.getMenu().containerId != capture.menuId()) return;
            if (index == recipes.size()) {
                var book = screen.getRecipeBookComponent();
                boolean known = List.of("sword", "slingshot", "paintball_gun", "trowel").stream()
                    .allMatch(id -> mc.player.getRecipeBook().contains(ResourceLocation.fromNamespaceAndPath("roblocraft", id)));
                if (!known) return;
                if (!bookPrepared) {
                    mc.player.getRecipeBook().setFiltering(RecipeBookType.CRAFTING, false);
                    if (!book.isVisible()) book.toggleVisibility();
                    mc.resizeDisplay();
                    int left = (mc.getWindow().getGuiScaledWidth() - 147) / 2 - 86;
                    int top = (mc.getWindow().getGuiScaledHeight() - 166) / 2;
                    book.mouseClicked(left + 30, top + 15, 0);
                    for (char c : "roblocraft:".toCharArray()) book.charTyped(c, 0);
                    bookPrepared = true;
                    settled = 0;
                    return;
                }
                if (++settled < 10 || mc.getOverlay() != null) return;
                AutotestResults.check("recipes", "stick_unlocks_recipe_book", book.isVisible() && known
                    && !mc.player.getRecipeBook().contains(ResourceLocation.fromNamespaceAndPath("roblocraft", "superball")), "picked up one stick, four gear recipes synced to client");
                var directory = mc.gameDirectory.toPath().toAbsolutePath().getParent().resolve("docs/recipes");
                try (var full = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    full.writeToFile(directory.resolve("recipe-book.png"));
                }
                AutotestResults.finish("recipes");
                restore(mc);
                mc.stop();
                return;
            }
            if (screen.getRecipeBookComponent().isVisible()) {
                screen.getRecipeBookComponent().toggleVisibility();
                mc.player.getRecipeBook().setOpen(RecipeBookType.CRAFTING, false);
                mc.resizeDisplay();
                settled = 0;
                return;
            }
            var menu = screen.getMenu();
            boolean matches = ItemStack.matches(menu.getSlot(0).getItem(), capture.result());
            for (int i = 0; i < 9; i++) matches &= ItemStack.matches(menu.getSlot(i + 1).getItem(), capture.grid().get(i));
            if (!matches) { settled = 0; return; }
            if (++settled < 5 || mc.getOverlay() != null) return;
            AutotestResults.check("recipes", capture.id().getPath() + "_crafting_slots", true,
                "recipe=" + capture.id() + " grid=" + capture.grid() + " result=" + menu.getSlot(0).getItem());
            if (mc.getWindow().getGuiScale() != SCALE || mc.getWindow().getWidth() != WIDTH
                || mc.getWindow().getHeight() != HEIGHT) throw new IllegalStateException("Unexpected capture window "
                    + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight() + " scale=" + mc.getWindow().getGuiScale());
            int x = (mc.getWindow().getGuiScaledWidth() - 176) / 2 * SCALE;
            int y = (mc.getWindow().getGuiScaledHeight() - 166) / 2 * SCALE;
            var directory = mc.gameDirectory.toPath().toAbsolutePath().getParent().resolve("docs/recipes");
            Files.createDirectories(directory);
            try (var full = Screenshot.takeScreenshot(mc.getMainRenderTarget());
                 var cropped = new NativeImage(176 * SCALE, 166 * SCALE, false)) {
                for (int py = 0; py < cropped.getHeight(); py++)
                    for (int px = 0; px < cropped.getWidth(); px++)
                        cropped.setPixelRGBA(px, py, full.getPixelRGBA(x + px, y + py));
                cropped.writeToFile(directory.resolve(capture.id().getPath() + ".png"));
            }
            Roblocraft.LOGGER.info("[RoblocraftTest] recipe screenshot={}", capture.id());
            pending = null;
            ++index;
            requested = false;
        } catch (Exception e) {
            AutotestResults.fail("recipes", "capture", e.toString());
            restore(mc);
            mc.stop();
        }
    }

    private static void restore(Minecraft mc) {
        mc.options.guiScale().set(savedScale);
        mc.options.hideGui = savedHideGui;
        GLFW.glfwSetInputMode(mc.getWindow().getWindow(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), savedWidth, savedHeight);
        if (savedFullscreen != mc.getWindow().isFullscreen()) mc.getWindow().toggleFullScreen();
        if (savedMode != RobloxPlayerState.INSTANCE.isEnabled()) RobloxPlayerState.INSTANCE.toggle();
    }
}
