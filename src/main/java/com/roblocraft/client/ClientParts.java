package com.roblocraft.client;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.joml.Quaternionf;

public final class ClientParts {
    static final Int2ObjectOpenHashMap<Look> LOOKS = new Int2ObjectOpenHashMap<>();
    static final int POSE = 1, COLOR = 4, TINT = 12, BATCHED = POSE | TINT, FADE = 32;

    private ClientParts() {}

    public static Look of(int id) {
        return LOOKS.isEmpty() ? null : LOOKS.get(id);
    }

    public static Look of(com.roblocraft.parts.PhysicsPartEntity part) {
        return (Look) part.clientLook;
    }

    public static void put(int id, Look look) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        com.roblocraft.parts.PhysicsPartEntity part = level != null && level.getEntity(id) instanceof com.roblocraft.parts.PhysicsPartEntity found ? found : null;
        if (look == null || look.mask == 0) {
            LOOKS.remove(id);
            if (part != null) part.clientLook = null;
        } else {
            LOOKS.put(id, look);
            if (part != null) {
                part.clientLook = look;
                part.clientPlainUntil = 0;
                if ((!look.tintOnly() || !(part.clientStatic instanceof MeshInstances.Entry)) && !(look.batched() && part.clientFlow instanceof MeshInstances.Entry)) StaticParts.demote(part);
            }
        }
    }

    public static void clear() {
        if (!LOOKS.isEmpty()) {
            var parts = ClientEntities.parts();
            for (int i = 0, n = parts.size(); i < n; i++) parts.get(i).clientLook = null;
            LOOKS.clear();
        }
    }

    public static final class Look {
        public int mask;
        public float sx, sy, sz, r, g, b, transparency, fade;
        public String material = "Plastic";
        public double x, y, z;
        public Quaternionf rotation = new Quaternionf();
        public boolean tintOnly() { return (mask & ~TINT) == 0; }
        public boolean posed() { return (mask & POSE) != 0; }
        public boolean batched() { return (mask & ~BATCHED) == 0; }
    }
}
