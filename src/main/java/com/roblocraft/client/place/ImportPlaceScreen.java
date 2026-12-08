package com.roblocraft.client.place;

import com.roblocraft.client.ui.UiStyle;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelStorageSource;

public abstract class ImportPlaceScreen extends Screen {
    protected final Screen parent;
    protected final Path file;
    protected final String fileName;

    private volatile PlaceImport.Parsed parsed;
    private volatile String error;
    private volatile boolean ready;
    private boolean parsing;
    private boolean creating;

    protected ImportPlaceScreen(Screen parent, Path file) {
        super(Component.literal("Import Roblox place"));
        this.parent = parent;
        this.file = file;
        this.fileName = file.getFileName().toString();
    }

    public static void open(Screen parent, Path file) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.setScreen(UiStyle.roblox() ? new RobloxImportScreen(parent, file) : new VanillaImportScreen(parent, file));
    }

    @Override
    protected void init() {
        if (!this.ready && this.error == null && !this.parsing) {
            startParse();
        }
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    protected void draw(GuiGraphics g, int mx, int my, float partial) {
    }

    protected boolean ready() {
        return this.ready;
    }

    protected String error() {
        return this.error;
    }

    protected boolean creating() {
        return this.creating;
    }

    protected String defaultName() {
        if (this.parsed != null && this.parsed.name() != null) {
            return this.parsed.name();
        }
        String stem = this.fileName;
        int dot = stem.lastIndexOf('.');
        return dot > 0 ? stem.substring(0, dot) : stem;
    }

    protected void createWorld(String name) {
        if (this.creating || !this.ready || this.parsed == null) {
            return;
        }
        this.creating = true;
        refresh();
        String requested = name == null || name.isBlank() ? defaultName() : name;
        String failure = PlaceImport.create(Minecraft.getInstance(), this.parent, this.file, this.parsed,
                worldId(requested), this.fileName);
        if (failure == null) {
            return;
        }
        this.error = failure;
        this.creating = false;
        refresh();
    }

    private static String worldId(String name) {
        String base = name.trim();
        base = base.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1F]", "_");
        base = base.replaceAll("[. ]+$", "");
        LevelStorageSource source = Minecraft.getInstance().getLevelSource();
        if (base.isEmpty() || (!source.levelExists(base) && !source.isNewLevelIdAcceptable(base))) {
            base = "Place";
        }
        if (!source.levelExists(base)) {
            return base;
        }
        int n = 2;
        while (source.levelExists(base + " " + n)) {
            n++;
        }
        return base + " " + n;
    }

    private void startParse() {
        this.parsing = true;
        Thread thread = new Thread(this::parseNow, "roblocraft-place-import");
        thread.setDaemon(true);
        thread.start();
    }

    private void parseNow() {
        try {
            this.parsed = PlaceImport.parse(this.file);
            this.ready = true;
        } catch (Throwable t) {
            this.error = t.getMessage() == null ? "Could not read " + this.fileName : t.getMessage();
        }
        refresh();
    }

    private void refresh() {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.execute(() -> {
            if (minecraft.screen == this) {
                rebuildWidgets();
            }
        });
    }
}
