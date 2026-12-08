package com.roblocraft.luau.env;

class Model extends Instance {
    Instance primaryPart;
    Player characterPlayer;
    boolean dismantling;
    com.roblocraft.luau.env.types.RbxCFrame worldPivot;
    double scale = 1;

    Model(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }
    @Override protected void removedChild(Instance child){
        if(!dismantling&&characterPlayer!=null&&child instanceof BasePart p&&p.name().equals("Head")){Humanoid h=characterPlayer.humanoid();if(h!=null&&h.requiresNeck)h.setHealth(0);}
        if(characterPlayer==null||Players.customBody(this))for(Instance c:children)if(c instanceof Humanoid h){h.rigDirty=true;break;}
        if(!env.client&&child instanceof Humanoid)env.host.npcRigReleased(this);
    }

    @Override protected void addedChild(Instance child){
        if(!env.client&&characterPlayer!=null&&(child.className().equals("Accessory")||child.className().equals("Hat")))NpcClasses.ensureAccessories(env,this);
        if(characterPlayer==null||Players.customBody(this))for(Instance c:children)if(c instanceof Humanoid h){h.rigDirty=true;break;}
    }

    @Override
    protected void copyPropertiesTo(Instance copy) {
        ((Model) copy).primaryPart = primaryPart;
        ((Model) copy).worldPivot = worldPivot;
        ((Model) copy).scale = scale;
    }

    @Override
    protected void remapReferences(java.util.Map<Instance, Instance> map) {
        Instance mapped = map.get(primaryPart);
        if (mapped != null) primaryPart = mapped;
    }

    @Override
    protected void traceExtra(java.util.function.Consumer<Object> marker) {
        if (primaryPart != null) marker.accept(primaryPart.userdata(env));
    }
}

final class Workspace extends Model {
    String signalBehavior = "Default";
    double gravity = 196.2;
    double fallenPartsDestroyHeight = -500;
    Terrain terrain;
    Camera current;

    Workspace(RbxEnv env, ClassDesc cls) {
        super(env, cls);
        inWorldFlag = true;
    }

    boolean deferredSignals(String signalName) {
        if (signalBehavior.equals("Deferred")) return true;
        if (signalBehavior.equals("AncestryDeferred")) return ANCESTRY.contains(signalName);
        return false;
    }

    static final java.util.Set<String> ANCESTRY = java.util.Set.of("ChildAdded", "ChildRemoved", "DescendantAdded", "DescendantRemoving", "AncestryChanged");
}
