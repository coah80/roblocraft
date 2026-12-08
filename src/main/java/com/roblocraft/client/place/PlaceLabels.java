package com.roblocraft.client.place;

import com.roblocraft.PlaceWorlds;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.storage.LevelSummary;

public final class PlaceLabels {
    private static final Map<String, Boolean> CACHE = new ConcurrentHashMap<>();

    private PlaceLabels() {
    }

    public static boolean isPlace(LevelSummary summary) {
        return CACHE.computeIfAbsent(summary.getLevelId(), PlaceLabels::scan);
    }

    public static void clear() {
        CACHE.clear();
    }

    private static boolean scan(String levelId) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.getLevelSource() == null) {
            return false;
        }
        try {
            Path worldDir = minecraft.getLevelSource().getLevelPath(levelId);
            return PlaceWorlds.isPlace(worldDir);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
