package com.roblocraft.luau.mc;

import net.minecraft.world.level.Level;
import java.util.WeakHashMap;

public final class WorldGravity {
    private static final WeakHashMap<Level,Double> VALUES=new WeakHashMap<>();
    private WorldGravity() {}
    public static synchronized double get(Level level){return VALUES.getOrDefault(level,196.2);}
    public static synchronized void set(Level level,double value){VALUES.put(level,value);if(level instanceof net.minecraft.server.level.ServerLevel s)com.roblocraft.parts.PhysicsParts.manager(s).world.setGravity(value);}
    public static void player(net.minecraft.world.entity.player.Player p,double value){
        var attr=p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.GRAVITY);if(attr==null)return;
        var id=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("roblocraft","luau_gravity");attr.removeModifier(id);
        if(value!=196.2)attr.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(id,value/196.2-1,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }
}
