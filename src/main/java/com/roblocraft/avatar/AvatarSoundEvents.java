package com.roblocraft.avatar;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import java.util.*;

public final class AvatarSoundEvents {
    private static final Map<String,SoundEvent> EVENTS=new HashMap<>();
    public static void initialize() {
        for(String name:List.of("uuhhh","action_jump","action_jump_land","action_falling","action_footsteps_plastic","action_swim","action_get_up","impact_water","splat","swoosh","hit","button","bfsl-minifigfoots1","bfsl-minifigfoots2","swordslash","swordlunge","unsheath","impact_bodyfall")) {
            ResourceLocation id=ResourceLocation.fromNamespaceAndPath("roblocraft",name);EVENTS.put(name,Registry.register(BuiltInRegistries.SOUND_EVENT,id,SoundEvent.createVariableRangeEvent(id)));
        }
    }
    public static SoundEvent get(String name){return EVENTS.get(name);}
}
