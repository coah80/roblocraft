package com.roblocraft.luau.mc;

public final class LuauWorldConfig {
    public static boolean terrainEdits=true, explosionCraters=true;
    public static boolean assetRequire=true;
    private LuauWorldConfig() {}
    public static boolean spawnProtected(net.minecraft.server.level.ServerLevel level,net.minecraft.core.BlockPos pos){
        var server=level.getServer();int radius=server.getSpawnProtectionRadius();
        if(!server.isDedicatedServer()||level.dimension()!=net.minecraft.world.level.Level.OVERWORLD||radius<=0||server.getPlayerList().getOps().isEmpty())return false;
        var spawn=level.getSharedSpawnPos();return Math.max(Math.abs(pos.getX()-spawn.getX()),Math.abs(pos.getZ()-spawn.getZ()))<=radius;
    }
    public static void load(){
        assetRequire=true;
        var path=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("roblocraft.json");
        try{if(java.nio.file.Files.exists(path)){var json=com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(path)).getAsJsonObject();terrainEdits=!json.has("luauTerrainEdits")||json.get("luauTerrainEdits").getAsBoolean();explosionCraters=!json.has("luauExplosionCraters")||json.get("luauExplosionCraters").getAsBoolean();assetRequire=!json.has("luauAssetRequire")||json.get("luauAssetRequire").getAsBoolean();}}
        catch(Exception e){com.roblocraft.Roblocraft.LOGGER.warn("Could not read Luau world configuration");}
    }
}
