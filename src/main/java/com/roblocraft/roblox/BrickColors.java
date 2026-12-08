package com.roblocraft.roblox;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class BrickColors {
    private static final Map<Integer,Integer> COLORS=load();
    private static Map<Integer,Integer> load() {
        try(var in=BrickColors.class.getResourceAsStream("/assets/roblocraft/avatar/brickcolors.json")) {
            var json=JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in),StandardCharsets.UTF_8)).getAsJsonObject();
            Map<Integer,Integer> colors=new HashMap<>();
            for(var entry:json.entrySet()) {var a=entry.getValue().getAsJsonArray();colors.put(Integer.parseInt(entry.getKey()),a.get(0).getAsInt()<<16|a.get(1).getAsInt()<<8|a.get(2).getAsInt());}
            return Map.copyOf(colors);
        } catch(IOException e) {throw new UncheckedIOException(e);}
    }
    public static int rgb(int id) {return COLORS.getOrDefault(id,0xa3a2a5);}
    public static int size() {return COLORS.size();}
}
