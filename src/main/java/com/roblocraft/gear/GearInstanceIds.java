package com.roblocraft.gear;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class GearInstanceIds {
    private static final UUID NONE=new UUID(0,0);
    private static final Map<UUID,Map<GearKind,UUID>> HELD=new HashMap<>();
    public static UUID id(ItemStack stack){return stack.getItem() instanceof GearItem?GearServer.ensureInstance(stack):NONE;}
    public static UUID id(ServerPlayer p){
        ItemStack stack=GearServer.handStack(p);UUID id=id(stack);
        if(stack.getItem() instanceof GearItem item)HELD.computeIfAbsent(p.getUUID(),u->new java.util.EnumMap<>(GearKind.class)).put(item.kind,id);
        return id;
    }
    public static UUID held(ServerPlayer p,GearKind kind){var held=HELD.get(p.getUUID());return held==null?null:held.get(kind);}
    public static UUID held(ServerPlayer p){var stack=GearServer.handStack(p);return stack.getItem() instanceof GearItem item?held(p,item.kind):null;}
    public static void forget(ServerPlayer p){HELD.remove(p.getUUID());}
    public static Set<UUID> instances(ServerPlayer p,GearKind kind){
        Set<UUID> out=new HashSet<>();
        var inv=p.getInventory();
        for(List<ItemStack> list:List.of(inv.items,inv.armor,inv.offhand))
            for(ItemStack stack:list)
                if(stack.getItem() instanceof GearItem item&&item.kind==kind){
                    UUID id=GearServer.instanceId(stack);
                    if(id!=null)out.add(id);
                }
        return out;
    }
    private GearInstanceIds(){}
}
