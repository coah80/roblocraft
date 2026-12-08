package com.roblocraft.parts;

public final class PartsTickPolicy {
    public static final boolean CLIENT=!Boolean.getBoolean("roblocraft.parts.vanillaClientTicks");
    public static final boolean SERVER=!Boolean.getBoolean("roblocraft.parts.vanillaServerTicks");
    public static final boolean TRACKER=!Boolean.getBoolean("roblocraft.parts.vanillaTracker");
    public static final boolean SPAWNER=!Boolean.getBoolean("roblocraft.parts.vanillaSpawner");
    public static final boolean DISTANCE=!Boolean.getBoolean("roblocraft.parts.vanillaDistance");
    private PartsTickPolicy(){}
}
