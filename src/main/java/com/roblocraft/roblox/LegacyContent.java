package com.roblocraft.roblox;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public final class LegacyContent {
    private static final Map<String, Long> IDS = load();

    private LegacyContent() {}

    private static Map<String, Long> load() {
        Map<String, Long> ids = new HashMap<>();
        try (InputStream in = LegacyContent.class.getResourceAsStream("/assets/roblocraft/luau/legacy-content.txt")) {
            if (in == null) throw new IllegalStateException("missing legacy-content.txt resource");
            BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                int tab = line.indexOf('\t');
                if (tab > 0) ids.put(line.substring(0, tab), Long.parseLong(line.substring(tab + 1)));
            }
        } catch (IOException e) {
            throw new IllegalStateException("legacy-content.txt unreadable", e);
        }
        return ids;
    }

    public static long id(String normalizedContent) {
        return IDS.getOrDefault(normalizedContent, 0L);
    }
}
