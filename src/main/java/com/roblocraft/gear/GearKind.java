package com.roblocraft.gear;

import org.joml.Matrix4f;

public enum GearKind {
    SWORD("sword",0,"sword","SwordTexture",1),
    ROCKET_LAUNCHER("rocket_launcher",140,"rocketlauncher","rocketlaunchertex",.75f),
    SLINGSHOT("slingshot",4,"slingshot","SlingshotTexture",.5f),
    SUPERBALL("superball",40,"","",1),
    PAINTBALL_GUN("paintball_gun",10,"paintballgun","PaintballGunTex128",1),
    TROWEL("trowel",110,"trowel","TrowelTexture",1),
    TIMEBOMB("timebomb",120,"timebomb","bombtex",1),
    GRAB("grab",0,"","",1), CLONE("clone",0,"","",1), HAMMER("hammer",0,"","",1),
    MOVE("move",0,"","",1),
    GRAVITY_COIL("gravity_coil",0,"gravity_coil_handle","gravity_coil_handle",.7f),
    SPEED_COIL("speed_coil",0,"speed_coil_handle","speed_coil_handle",.7f),
    FUSE_BOMB("fuse_bomb",60,"fuse_bomb_handle","fuse_bomb_handle",2),
    DANCE_POTION("dance_potion",0,"dance_potion_handle","dance_potion_handle",1),
    SUBSPACE_TRIPMINE("subspace_tripmine",60,"subspace_tripmine_handle","subspace_tripmine_handle",.7f),
    DARKHEART("darkheart",0,"darkheart_handle","darkheart_handle",1),
    ILLUMINA("illumina",0,"illumina_handle","illumina_handle",1),
    VENOMSHANK("venomshank",0,"venomshank_handle","venomshank_handle",1.5f),
    HYPERLASER_GUN("hyperlaser_gun",27,"hyperlaser_gun_handle","hyperlaser_gun_handle",.65f),
    GRAPPLE_HOOK("grapple_hook",40,"grapple_hook_handle","grapple_hook_handle",.4f),
    BLOXY_COLA("bloxy_cola",0,"bloxy_cola_handle","bloxy_cola_handle",1.2f),
    PIZZA("pizza",0,"pizza_handle","pizza_handle",1),
    WITCHES_BREW("witches_brew",0,"witches_brew_handle","witches_brew_handle",1.2f),
    TURKEY_LEG("turkey_leg",0,"turkey_leg_handle","turkey_leg_handle",1.5f),
    TACO("taco",0,"taco_handle","taco_handle",.7f),
    CAKE("cake",0,"cake_handle","cake_handle",1),
    CHEEZBURGER("cheezburger",0,"cheezburger_handle","cheezburger_handle",1),
    CHOCOLATE_MILK("chocolate_milk",0,"chocolate_milk_handle","chocolate_milk_handle",1.2f),
    HOT_CHOCOLATE("hot_chocolate",0,"hot_chocolate_handle","hot_chocolate_handle",1.4f),
    ICE_CREAM("ice_cream",0,"ice_cream_handle","ice_cream_handle",.5f);
    public final String id,mesh,texture;
    public final int cooldown;
    public final float scale;
    GearKind(String id,int cooldown,String mesh,String texture,float scale){this.id=id;this.cooldown=cooldown;this.mesh=mesh;this.texture=texture;this.scale=scale;}
    public boolean canBeDropped(){return !buildTool();}
    public boolean buildTool(){return this==GRAB||this==CLONE||this==HAMMER||this==MOVE;}
    public boolean defaultGear(){return this==SWORD||this==ROCKET_LAUNCHER||this==SLINGSHOT||this==SUPERBALL||this==PAINTBALL_GUN||this==TROWEL||this==TIMEBOMB;}
    public Matrix4f grip(boolean lunge) {return grip(lunge,com.roblocraft.DoomspireRule.remote());}
    public Matrix4f grip(boolean lunge,boolean doomspire) {
        var behavior=GearBehaviors.get(this);Matrix4f own=behavior==null?null:behavior.grip(lunge);if(own!=null)return own;
        return switch(this) {
            case SWORD -> lunge?matrix(0,0,-1.5f,0,-1,0,-1,0,0,0,0,-1):matrix(0,0,-1.5f,0,1,0,0,0,1,1,0,0);
            case ROCKET_LAUNCHER -> doomspire?matrix(1,-.667f,.25f,0,0,-1,0,1,0,1,0,0):matrix(-1,-.75f,.25f,0,0,-1,0,1,0,1,0,0);
            case SLINGSHOT -> new Matrix4f().translation(0,-.7f,0);
            case PAINTBALL_GUN -> matrix(0,.4f,.5f,1,0,0,0,0,-1,0,1,0);
            case TROWEL -> new Matrix4f().translation(0,-1.3f,0);
            case TIMEBOMB -> matrix(0,0,0,1,0,0,0,0,1,0,-1,0);
            default -> new Matrix4f();
        };
    }
    private static Matrix4f matrix(float x,float y,float z,float rx,float ry,float rz,float ux,float uy,float uz,float fx,float fy,float fz){
        return new Matrix4f(rx,ry,rz,0,ux,uy,uz,0,fx,fy,fz,0,x,y,z,1);
    }
}
