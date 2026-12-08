package com.roblocraft.client.gear;

import com.roblocraft.gear.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;
import java.util.*;

public final class GearClientState {
    public enum CursorKind { ARROW,ARROW_READY,ARROW_FAR,GUN,GUN_WAIT,DRAG,GRAB_ROTATE,CLONE,CLONE_OVER,HAMMER,HAMMER_OVER }
    private static final Map<Integer,GearStatePayload> STATES=new HashMap<>();
    private static final Map<UUID,GearStatePayload> LOCAL=new HashMap<>();
    private static final Map<Integer,Map<GearKind,GearStatePayload>> KINDS=new HashMap<>();
    private static final long[] READY=new long[GearKind.values().length];
    private static final long[] HOTBAR_READY=new long[GearKind.values().length];
    private static final Map<GearItem,Long> COOLDOWNS=new HashMap<>();
    private static net.minecraft.world.item.ItemCooldowns cooldowns;
    public static boolean down;
    private static long swordWait;
    public static void clicked(GearKind kind){var level=Minecraft.getInstance().level;if(kind==GearKind.SWORD&&level!=null)swordWait=level.getGameTime()+10;}
    public static boolean dragging(){var state=dragState();return down&&state!=null&&state.dragging();}
    public static boolean held(){var state=dragState();return down&&state!=null&&state.part()>=0;}
    private static GearStatePayload dragState(){
        var mc=Minecraft.getInstance();if(mc.player==null)return null;
        var own=local(GearClient.downInstance());return own!=null?own:STATES.get(mc.player.getId());
    }
    private static GearStatePayload kindState(int player,GearKind kind){var states=KINDS.get(player);return states==null?null:states.get(kind);}
    public static com.roblocraft.parts.PhysicsPartEntity heldPart(){
        var mc=Minecraft.getInstance();var state=dragState();
        return down&&state!=null&&state.part()>=0&&mc.level!=null&&mc.level.getEntity(state.part()) instanceof com.roblocraft.parts.PhysicsPartEntity part&&!part.isRemoved()?part:null;
    }
    public static GearStatePayload local(UUID id){return id==null?null:LOCAL.get(id);}
    public static void receive(GearStatePayload p){
        if(p.gear()<0||p.gear()>=GearKind.values().length)return;
        STATES.put(p.player(),p);KINDS.computeIfAbsent(p.player(),id->new EnumMap<>(GearKind.class)).put(GearKind.values()[p.gear()],p);var mc=Minecraft.getInstance();
        if(mc.player!=null&&mc.level!=null&&p.player()==mc.player.getId()&&p.gear()==GearKind.SWORD.ordinal()&&p.animation()!=0)swordWait=mc.level.getGameTime()+10;
        if(p.instance()!=null)LOCAL.put(p.instance(),p);
        if(mc.player!=null&&p.player()==mc.player.getId()){
            if(p.instance()==null)READY[p.gear()]=p.ready();
            var kind=GearKind.values()[p.gear()];var behavior=GearBehaviors.get(kind);
            if(p.instance()==null||behavior==null||!behavior.perInstanceCooldown())HOTBAR_READY[p.gear()]=p.ready();
            syncCooldowns();
        }
        if(mc.level!=null&&mc.level.getEntity(p.player()) instanceof net.minecraft.client.player.AbstractClientPlayer player&&p.animation()!=0)
            com.roblocraft.client.avatar.AvatarClient.playToolAnim(player,p.animation()==2?"Lunge":"Slash");
    }
    public static boolean hop(int player){
        var state=kindState(player,GearKind.SWORD);var level=Minecraft.getInstance().level;
        return state!=null&&state.gear()==GearKind.SWORD.ordinal()&&level!=null&&level.getGameTime()<state.lunge()+10;
    }
    public static void syncCooldowns(){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||!GearClient.mcMode(mc)){clearCooldowns();return;}
        var current=mc.player.getCooldowns();
        if(cooldowns!=current){clearCooldowns();cooldowns=current;}
        var ready=new HashMap<GearItem,Long>();
        for(int slot=0;slot<10;slot++){
            var stack=slot<9?mc.player.getInventory().getItem(slot):mc.player.getOffhandItem();
            if(!(stack.getItem() instanceof GearItem item))continue;
            var behavior=GearBehaviors.get(item.kind);long until=HOTBAR_READY[item.kind.ordinal()];
            if(behavior!=null&&behavior.perInstanceCooldown()){
                var state=local(GearServer.instanceId(stack));
                if(state!=null&&state.gear()==item.kind.ordinal())until=state.ready();
            }
            ready.merge(item,until,Math::max);
        }
        var held=mc.player.getMainHandItem();
        if(held.getItem() instanceof GearItem item){
            var behavior=GearBehaviors.get(item.kind);
            if(behavior!=null&&behavior.perInstanceCooldown()){
                var state=local(GearServer.instanceId(held));
                ready.put(item,state!=null&&state.gear()==item.kind.ordinal()?state.ready():HOTBAR_READY[item.kind.ordinal()]);
            }else ready.put(item,HOTBAR_READY[item.kind.ordinal()]);
        }
        for(var item:new HashSet<>(COOLDOWNS.keySet()))if(!ready.containsKey(item)){cooldowns.removeCooldown(item);COOLDOWNS.remove(item);}
        long now=mc.level.getGameTime();
        for(var entry:ready.entrySet()){
            var item=entry.getKey();long until=entry.getValue()>now?entry.getValue():0;
            if(COOLDOWNS.getOrDefault(item,0L)==until)continue;
            if(until>now){cooldowns.addCooldown(item,(int)Math.min(Integer.MAX_VALUE,until-now));COOLDOWNS.put(item,until);}
            else{cooldowns.removeCooldown(item);COOLDOWNS.remove(item);}
        }
    }
    private static void clearCooldowns(){
        if(cooldowns!=null)for(var item:COOLDOWNS.keySet())cooldowns.removeCooldown(item);
        COOLDOWNS.clear();cooldowns=null;
    }
    public static long lunge(GearKind kind,int player){
        var state=kindState(player,kind);
        return state!=null&&state.gear()==kind.ordinal()?state.lunge():-100;
    }
    public static boolean out(int player){
        var mc=Minecraft.getInstance();var entity=mc.level==null?null:mc.level.getEntity(player);
        var kind=entity instanceof net.minecraft.world.entity.player.Player p&&p.getMainHandItem().getItem() instanceof GearItem item?item.kind:null;
        var state=kind==null?null:kindState(player,kind);var level=mc.level;
        return state!=null&&level!=null&&level.getGameTime()>=state.lunge()+5&&level.getGameTime()<state.lunge()+20;
    }
    public static boolean enabled(GearKind kind,int player){var level=Minecraft.getInstance().level;var state=kindState(player,kind);return level!=null&&(state==null||state.gear()!=kind.ordinal()||level.getGameTime()>=state.ready());}
    public static boolean enabled(GearKind kind){
        var mc=Minecraft.getInstance();if(mc.level==null)return false;
        var held=mc.player==null?null:local(GearServer.instanceId(GearHands.stack(mc.player,GearHands.slot(mc.player,kind))));
        if(held!=null&&held.gear()==kind.ordinal())return mc.level.getGameTime()>=held.ready();
        return mc.level.getGameTime()>=READY[kind.ordinal()];
    }
    public static CursorKind cursorKind(){
        var mc=Minecraft.getInstance();if(mc.player==null||!GearServer.holding(mc.player))return CursorKind.ARROW;
        var kind=((GearItem)mc.player.getMainHandItem().getItem()).kind;
        boolean valid=kind.buildTool()&&GearClient.valid(kind),over=mc.hitResult!=null&&mc.hitResult.getType()!=HitResult.Type.MISS;
        var custom=GearClientBehaviors.get(kind);var own=custom==null?null:custom.cursor();if(own!=null)return own;
        return switch(kind){
            case GRAB->held()?dragging()?CursorKind.GRAB_ROTATE:CursorKind.DRAG:valid?CursorKind.DRAG:over?CursorKind.ARROW_READY:CursorKind.ARROW_FAR;
            case CLONE->held()?dragging()?CursorKind.GRAB_ROTATE:CursorKind.DRAG:valid?CursorKind.CLONE_OVER:CursorKind.CLONE;
            case HAMMER->valid?CursorKind.HAMMER_OVER:CursorKind.HAMMER;
            case TIMEBOMB->enabled(kind)?CursorKind.ARROW_READY:CursorKind.ARROW_FAR;
            case SWORD->mc.level.getGameTime()<swordWait?CursorKind.GUN_WAIT:CursorKind.GUN;
            default->enabled(kind)?CursorKind.GUN:CursorKind.GUN_WAIT;
        };
    }
    public static void clear(){clearCooldowns();STATES.clear();LOCAL.clear();KINDS.clear();Arrays.fill(READY,0);Arrays.fill(HOTBAR_READY,0);down=false;swordWait=0;}
}
