package com.roblocraft.luau.env;

public abstract class BackpackItem extends Model {
    public String textureId = "";
    public Player equippedPlayer;

    protected BackpackItem(RbxEnv env, ClassDesc cls) { super(env, cls); env.anyTools = true; }

    public Player owner() {
        if (parent instanceof Model m && m.characterPlayer != null) return m.characterPlayer;
        return parent != null && parent.isA("Backpack") && parent.parent instanceof Player p ? p : null;
    }

    public boolean equipped() { return equippedPlayer != null && !destroyed(); }

    public static BackpackItem equipped(Player p) {
        if (p == null) return null;
        if (p.character != null) for (Instance i : p.character.children) if (i instanceof Tool t && t.equipped()) return t;
        Instance bag = p.findFirstChild("Backpack", false);
        if (bag != null) for (Instance i : bag.children) if (i instanceof HopperBin h && h.active) return h;
        return null;
    }

    public static void unequip(Player p, BackpackItem except) {
        if (p == null) return;
        Instance bag = p.findFirstChild("Backpack", false);
        if (p.character != null) for (Instance i : new java.util.ArrayList<>(p.character.children))
            if (i instanceof Tool t && t != except) t.setParent(bag);
        if (bag != null) for (Instance i : new java.util.ArrayList<>(bag.children))
            if (i instanceof HopperBin h && h != except && h.active) h.select(false);
    }

    protected Object mouse(Player p) {
        if (!env.client || p != env.localPlayer) return null;
        if (p.mouse == null) p.mouse = (Mouse) env.create("PlayerMouse");
        return p.mouse;
    }

    @Override protected int memorySize() { return 640; }
    @Override protected void onDestroyed() { if (netId < 0) env.byNet.remove(netId); }
    @Override protected void copyPropertiesTo(Instance copy) {
        super.copyPropertiesTo(copy);
        ((BackpackItem) copy).textureId = textureId;
    }
}
