package com.roblocraft;

import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

public final class ModeStore extends SavedData {
    public static final String NAME = "roblocraft_player_modes";
    public static final SavedData.Factory<ModeStore> FACTORY = new SavedData.Factory<>(ModeStore::new, ModeStore::load, null);
    private final Set<UUID> minecraft;

    private ModeStore() { this(java.util.concurrent.ConcurrentHashMap.newKeySet()); }
    private ModeStore(Set<UUID> minecraft) { this.minecraft = minecraft; }

    private static ModeStore load(CompoundTag tag, HolderLookup.Provider registries) {
        var store = new ModeStore();
        for (Tag entry : tag.getList("minecraft", Tag.TAG_INT_ARRAY)) store.minecraft.add(NbtUtils.loadUUID(entry));
        return store;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var list = new ListTag();
        for (UUID id : minecraft) list.add(NbtUtils.createUUID(id));
        tag.put("minecraft", list);
        return tag;
    }

    public Set<UUID> minecraft() { return minecraft; }
    public void set(UUID id, boolean roblox) { if (roblox ? minecraft.remove(id) : minecraft.add(id)) setDirty(); }
}
