package com.roblocraft.mixin.client;

import com.roblocraft.PlaceWorlds;
import com.roblocraft.client.F3xNoticeScreen;
import com.roblocraft.client.place.PlaceImport;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.worldselection.EditWorldScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EditWorldScreen.class)
public abstract class EditWorldScreenMixin {
    @Shadow @Final private LevelStorageSource.LevelStorageAccess levelAccess;

    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/layouts/LinearLayout;addChild(Lnet/minecraft/client/gui/layouts/LayoutElement;)Lnet/minecraft/client/gui/layouts/LayoutElement;",
            ordinal = 10))
    private LayoutElement roblocraft$placeButtons(LinearLayout layout, LayoutElement spacer) {
        Path worldDir = this.levelAccess.getLevelPath(LevelResource.ROOT);
        if (!PlaceWorlds.isPlace(worldDir)) {
            return layout.addChild(spacer);
        }
        Minecraft minecraft = Minecraft.getInstance();
        Button update = Button.builder(Component.literal("Update from file…"), b -> roblocraft$update(minecraft, worldDir))
                .width(196).build();
        Button folder = Button.builder(Component.literal("Open import folder"),
                b -> Util.getPlatform().openPath(PlaceWorlds.importDir(worldDir))).width(196).build();
        LinearLayout row = LinearLayout.horizontal().spacing(8);
        row.addChild(update);
        row.addChild(folder);
        layout.addChild(row);
        return spacer;
    }

    @Unique
    private static void roblocraft$update(Minecraft minecraft, Path worldDir) {
        Path picked;
        try {
            picked = PlaceImport.pickFile();
        } catch (IOException e) {
            minecraft.setScreen(new F3xNoticeScreen(e.getMessage()));
            return;
        }
        if (picked == null) {
            return;
        }
        try {
            Path dir = PlaceWorlds.importDir(worldDir);
            Files.createDirectories(dir);
            try (Stream<Path> files = Files.list(dir)) {
                for (Path path : files.toList()) {
                    if (Files.isRegularFile(path)) {
                        Files.delete(path);
                    }
                }
            }
            String fileName = picked.getFileName().toString();
            Files.copy(picked, dir.resolve(fileName), StandardCopyOption.REPLACE_EXISTING);
            if (PlaceImport.modelFile(fileName)) PlaceImport.writeBaseplate(dir);
            PlaceWorlds.write(worldDir, new PlaceWorlds.Config(fileName, PlaceImport.sha256(Files.readAllBytes(picked)),
                    Instant.now().toString(), PlaceWorlds.modVersion(), PlaceWorlds.anchoredPartCap(worldDir)));
            SystemToast.add(minecraft.getToasts(), SystemToast.SystemToastId.WORLD_BACKUP,
                    Component.literal("Place updated"), Component.literal(fileName));
        } catch (IOException | RuntimeException e) {
            SystemToast.add(minecraft.getToasts(), SystemToast.SystemToastId.WORLD_BACKUP,
                    Component.literal("Could not update the place"), Component.literal(String.valueOf(e.getMessage())));
        }
    }
}
