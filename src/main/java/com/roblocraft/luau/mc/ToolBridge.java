package com.roblocraft.luau.mc;

import com.mojang.serialization.Codec;
import com.roblocraft.EquipState;
import com.roblocraft.gear.GearKind;
import com.roblocraft.gear.GearServer;
import com.roblocraft.luau.env.BackpackItem;
import com.roblocraft.luau.env.BasePart;
import com.roblocraft.luau.env.HopperBin;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.Player;
import com.roblocraft.luau.env.Snap;
import com.roblocraft.luau.env.Tool;
import com.roblocraft.luau.env.ToolClasses;
import com.roblocraft.luau.env.types.RbxCFrame;
import java.util.HashSet;
import java.util.IdentityHashMap;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

public final class ToolBridge {
    public static Item ITEM;
    public static DataComponentType<Integer> ID;
    static final IdentityHashMap<Player,Rate> rates = new IdentityHashMap<>();
    static final IdentityHashMap<Player,Integer> selections = new IdentityHashMap<>();
    static final IdentityHashMap<Player,Integer> selectedSlots = new IdentityHashMap<>();
    static final IdentityHashMap<Player,Instance> characters = new IdentityHashMap<>();
    static final IdentityHashMap<Player,com.roblocraft.client.avatar.AvatarAnimator> animators = new IdentityHashMap<>();
    public static java.util.function.Function<net.minecraft.world.entity.player.Player,BackpackItem> clientHeld = p -> null;
    static final java.util.ArrayDeque<Event> outgoing = new java.util.ArrayDeque<>();
    record Event(BackpackItem tool,ServerPlayer player,int action,long tick,boolean all,boolean skipSender) {}
    private ToolBridge() {}
    static final class Rate { long window, sendWindow; int count, animations, sends; boolean warned; }

    static void initialize() {
        ID=Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,ResourceLocation.fromNamespaceAndPath("roblocraft","luau_tool_id"),DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
        ITEM=Registry.register(BuiltInRegistries.ITEM,ResourceLocation.fromNamespaceAndPath("roblocraft","luau_tool"),new LuauToolItem());
        PayloadTypeRegistry.playC2S().register(ToolPayload.TYPE,ToolPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(ToolPayload.TYPE,ToolPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(ToolPayload.TYPE,(p,c)->request(c.player(),p));
    }

    public static int id(ItemStack stack) { return ID==null?0:stack.getOrDefault(ID,0); }
    public static BackpackItem held(net.minecraft.world.entity.player.Player p){return p.level().isClientSide?clientHeld.apply(p):BackpackItem.equipped(LuauServer.players.get(p.getUUID()));}
    public static GearKind kind(HopperBin bin) { return switch(bin.binType){case "Grab"->GearKind.GRAB;case "Clone"->GearKind.CLONE;case "Hammer"->GearKind.HAMMER;default->null;}; }
    static String displayName(Instance tool){String name=LuauServer.decode(tool.name());return name.length()>256?name.substring(0,256):name;}
    public static ItemStack stack(BackpackItem tool) {
        GearKind kind=tool instanceof HopperBin h?kind(h):null;
        ItemStack stack=kind==null?new ItemStack(ITEM):GearServer.freshStack(kind);
        stack.set(ID,tool.netId);stack.set(DataComponents.CUSTOM_NAME,Component.literal(displayName(tool)));
        return stack;
    }

    static void resendParent(ServerPlayer sp,Instance i){
        if(i==null||i.netId==0)return;
        var slot=ReplicaBus.slots.get(sp.getUUID());
        if(slot==null||!slot.known.contains(i.netId)||slot.created.contains(i))return;
        slot.parents.add(i);
    }

    static void request(ServerPlayer sp,ToolPayload payload) {
        Player p=LuauServer.players.get(sp.getUUID());
        if(p==null)return;
        int action=payload.action();
        Rate r=rates.computeIfAbsent(p,x->new Rate());long now=System.nanoTime();
        if(now-r.window>=1_000_000_000L){r.window=now;r.count=0;r.animations=0;}
        if(++r.count>60)return;
        Instance i=p.env.byNet.get(payload.tool());
        if(!sp.isAlive()||p.character()==null||sp.serverLevel()!=LuauServer.host.level){if(action==ToolClasses.EQUIP)resendParent(sp,i);return;}
        if(!(i instanceof BackpackItem b)||b.owner()!=p||!ToolClasses.inventory(p).contains(b)){if(action==ToolClasses.EQUIP)resendParent(sp,i);return;}
        if(action==ToolClasses.EQUIP||action>=100&&action<136){
            if(action>=100){materialize(sp,b);int at=-1;for(int slot=0;slot<36;slot++)if(id(sp.getInventory().getItem(slot))==b.netId){at=slot;break;}if(at>=0){int target=action-100;ItemStack other=sp.getInventory().getItem(target);sp.getInventory().setItem(target,sp.getInventory().getItem(at));sp.getInventory().setItem(at,other);sp.containerMenu.broadcastChanges();}return;}
            if(b instanceof Tool t)t.setParent(p.character());else if(b instanceof HopperBin h)h.select(true);
            return;
        }
        if(!b.equipped()||b.equippedPlayer!=p)return;
        if(action==ToolClasses.UNEQUIP){BackpackItem.unequip(p,null);return;}
        if(!(b instanceof Tool t))return;
        if(action==ToolClasses.DROP){t.drop();return;}
        if(action==ToolClasses.DEACTIVATE){t.deactivate(false);return;}
        if(action!=ToolClasses.ACTIVATE&&action!=ToolClasses.INPUT&&action!=ToolClasses.SLASH&&action!=ToolClasses.LUNGE)return;
        if(action==ToolClasses.SLASH||action==ToolClasses.LUNGE){if(++r.animations<=60)animation(t,p,action==ToolClasses.SLASH?"Slash":"Lunge",true);return;}
        t.activate(action==ToolClasses.INPUT,false);
    }

    static void sync() {
        for(var entry:LuauServer.players.entrySet()) {
            Player p=entry.getValue();var host=LuauServer.hosts.get(entry.getKey());if(host==null)continue;
            ServerPlayer sp=host.player;var inventory=sp.getInventory();
            if(characters.get(p)!=p.character()){
                characters.put(p,p.character());
                selections.remove(p);
                selectedSlots.remove(p);
                if(BackpackItem.equipped(p)==null&&!ToolClasses.inventory(p).isEmpty())((EquipState)sp).robloxUnequipped(true);
            }
            int before=id(inventory.getItem(inventory.selected));
            var tools=ToolClasses.inventory(p);HashSet<Integer> wanted=new HashSet<>();HashSet<Integer> present=new HashSet<>();
            for(BackpackItem b:tools){Snap.assign(p.env,b);wanted.add(b.netId);}
            int carried=id(sp.containerMenu.getCarried());if(wanted.contains(carried))present.add(carried);
            for(int slot=0;slot<36;slot++) {
                ItemStack s=inventory.getItem(slot);int id=id(s);if(id==0)continue;
                Instance found=p.env.byNet.get(id);Item expected=found instanceof HopperBin h&&kind(h)!=null?GearServer.ITEMS.get(kind(h)):ITEM;
                if(!wanted.contains(id)||!present.add(id)||s.getItem()!=expected)inventory.setItem(slot,ItemStack.EMPTY);
                else if(found!=null){
                    String want=displayName(found);Component cur=s.get(DataComponents.CUSTOM_NAME);
                    if(cur==null||!cur.getString().equals(want))s.set(DataComponents.CUSTOM_NAME,Component.literal(want));
                }
            }
            for(BackpackItem b:tools)if(!present.contains(b.netId)) {
                int slot=inventory.getFreeSlot();if(slot<0)break;
                inventory.setItem(slot,stack(b));present.add(b.netId);
            }
            int selected=id(inventory.getItem(inventory.selected));
            int oldSlot=selectedSlots.getOrDefault(p,inventory.selected);selectedSlots.put(p,inventory.selected);
            int previous=selections.getOrDefault(p,-1);selections.put(p,selected);if((previous<0||before==0)&&selected>0&&BackpackItem.equipped(p)==null)((EquipState)sp).robloxUnequipped(true);
            BackpackItem held=BackpackItem.equipped(p);
            boolean virtual=held instanceof Tool&&tools.contains(held)&&!present.contains(held.netId);
            if(held!=null&&(EquipState.unequipped(sp)||selected!=held.netId&&(!virtual||oldSlot!=inventory.selected)&&(selected!=previous||!inventory.getItem(inventory.selected).isEmpty())))BackpackItem.unequip(p,null);
            else if(held==null&&selected>0&&selected!=previous&&!EquipState.unequipped(sp)&&p.env.byNet.get(selected) instanceof BackpackItem b&&b.owner()==p) {
                if(b instanceof Tool t)t.setParent(p.character());else if(b instanceof HopperBin h)h.select(true);
            }
        }
        rates.keySet().removeIf(p->p.parent()==null||p.env.closed);
        selections.keySet().removeIf(p->p.parent()==null||p.env.closed);
        selectedSlots.keySet().removeIf(p->p.parent()==null||p.env.closed);
        characters.keySet().removeIf(p->p.parent()==null||p.env.closed);
        animators.keySet().removeIf(p->p.parent()==null||p.env.closed);
    }

    static void equipped(BackpackItem b,Player p,boolean equipped) {
        if(p==null||!(p.host instanceof McPlayerHost host))return;
        ServerPlayer sp=host.player;var inventory=sp.getInventory();
        Snap.assign(p.env,b);
        if(equipped) {
            materialize(sp,b);
            boolean selected=false;
            for(int slot=0;slot<9;slot++)if(id(inventory.getItem(slot))==b.netId){inventory.selected=slot;selected=true;break;}
            if(!selected)for(int slot=9;slot<36;slot++)if(id(inventory.getItem(slot))==b.netId){ItemStack old=inventory.getItem(inventory.selected);inventory.setItem(inventory.selected,inventory.getItem(slot));inventory.setItem(slot,old);selected=true;break;}
            if(!selected){int slot=inventory.getFreeSlot();if(slot>=0){inventory.setItem(slot,stack(b));if(slot<9)inventory.selected=slot;else{ItemStack old=inventory.getItem(inventory.selected);inventory.setItem(inventory.selected,inventory.getItem(slot));inventory.setItem(slot,old);}}}
            ((EquipState)sp).robloxUnequipped(false);
            sp.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(inventory.selected));
            selections.put(p,b.netId);
            selectedSlots.put(p,inventory.selected);
        } else if(id(inventory.getItem(inventory.selected))==b.netId)((EquipState)sp).robloxUnequipped(true);
        if(b instanceof Tool t) {
            BasePart h=t.handle();if(h!=null)kinematic(h,equipped);
            if(equipped)frame(t,p);
        }
        sp.containerMenu.broadcastChanges();
    }

    static void materialize(ServerPlayer sp,BackpackItem b) {
        var inventory=sp.getInventory();for(int slot=0;slot<36;slot++)if(id(inventory.getItem(slot))==b.netId)return;
        int free=inventory.getFreeSlot();if(free<0)for(int slot=35;slot>=0;slot--)if(id(inventory.getItem(slot))!=0){free=slot;break;}
        if(free>=0)inventory.setItem(free,stack(b));
    }

    static void kinematic(BasePart p,boolean value) {
        if(!(p.hostHandle instanceof com.roblocraft.parts.PhysicsPartEntity e))return;
        e.anchored=value||p.anchored;e.setCanCollide(!value&&p.canCollide);
        if(e.body!=null){e.body.anchored=e.anchored;e.stopMotion();e.body.wake();}
    }

    static void action(BackpackItem b,int action) {
        Player p=b.equippedPlayer;
        if(p==null||!(p.host instanceof McPlayerHost host)||!ServerPlayNetworking.canSend(host.player,ToolPayload.TYPE))return;
        Rate rate=rates.computeIfAbsent(p,x->new Rate());long now=System.nanoTime();if(now-rate.sendWindow>=1_000_000_000L){rate.sendWindow=now;rate.sends=0;rate.warned=false;}
        if(++rate.sends>240){if(!rate.warned){rate.warned=true;b.env.output.warn("Tool event replication limit reached",b.env.currentScript());}return;}
        if(outgoing.size()<512)outgoing.add(new Event(b,host.player,action,host.player.serverLevel().getGameTime(),false,false));
        else if(!rate.warned){rate.warned=true;b.env.output.warn("Tool event replication limit reached",b.env.currentScript());}
    }

    static void animation(Tool t,Player p,String name) {
        animation(t,p,name,false);
    }

    static void animation(Tool t,Player p,String name,boolean skipSender) {
        if(!(p.host instanceof McPlayerHost host))return;
        GearServer.state(host.player).animator.playToolAnim(name);
        if(outgoing.size()<512)outgoing.add(new Event(t,host.player,name.equals("Lunge")?ToolClasses.LUNGE:ToolClasses.SLASH,host.player.serverLevel().getGameTime(),true,skipSender));
    }

    static void flush() {
        for(int n=outgoing.size();n>0;n--){Event e=outgoing.poll();if(e.tool.destroyed()||e.tool.env.closed)continue;if(e.tick>=e.player.serverLevel().getGameTime()){outgoing.add(e);continue;}var packet=new ToolPayload(e.tool.netId,e.action);if(!e.skipSender&&ServerPlayNetworking.canSend(e.player,ToolPayload.TYPE))ServerPlayNetworking.send(e.player,packet);if(e.all)for(ServerPlayer viewer:PlayerLookup.tracking(e.player))if(ServerPlayNetworking.canSend(viewer,ToolPayload.TYPE))ServerPlayNetworking.send(viewer,packet);}
    }

    public static Matrix4f matrix(RbxCFrame c) { return new Matrix4f(c.r00,c.r10,c.r20,0,c.r01,c.r11,c.r21,0,c.r02,c.r12,c.r22,0,c.x,c.y,c.z,1); }
    public static RbxCFrame frame(Matrix4f m) { return new RbxCFrame(m.m30(),m.m31(),m.m32(),m.m00(),m.m10(),m.m20(),m.m01(),m.m11(),m.m21(),m.m02(),m.m12(),m.m22()); }

    static void frame(Tool t,Player p) {
        BasePart h=t.handle();if(h==null||!(p.host instanceof McPlayerHost host))return;
        var sp=host.player;
        double[] feet=host.feetStuds();
        Matrix4f root=new Matrix4f().translation((float)feet[0],(float)feet[1],(float)feet[2]).rotateY((float)host.yaw());
        Matrix4f hand;
        if(host.rigType().equals("R15")){
            var layout=p.characterLayout==null?com.roblocraft.client.avatar.R15Rig.DEFAULT:p.characterLayout;
            Matrix4f[] poses=layout.pose(com.roblocraft.luau.env.PlaceCharacters.R15_HOLD,layout.rootHeight);
            Instance right=((Instance)p.character()).findFirstChild("RightHand",false);if(right instanceof BasePart limb)limb.setCFrameInternal(frame(new Matrix4f(root).mul(poses[com.roblocraft.client.avatar.R15Rig.RIGHT_HAND])),true);
            hand=root.mul(layout.grip(poses,false)).mul(matrix(t.grip).invert());
        }else{
            var motion=sp.onGround()?com.roblocraft.humanoid.HumanoidController.State.Running:sp.getDeltaMovement().y>0?com.roblocraft.humanoid.HumanoidController.State.Jumping:com.roblocraft.humanoid.HumanoidController.State.Freefall;
            var animator=animators.computeIfAbsent(p,k->new com.roblocraft.client.avatar.AvatarAnimator(sp.getUUID().getLeastSignificantBits()));
            var pose=animator.update(motion,(float)(sp.getDeltaMovement().horizontalDistance()*20/.36),true,.05f);
            Matrix4f arm=com.roblocraft.client.avatar.R6Rig.pose(pose)[2];
            Instance right=((Instance)p.character()).findFirstChild("Right Arm",false);if(right instanceof BasePart limb)limb.setCFrameInternal(frame(new Matrix4f(root).mul(arm)),true);
            hand=root.mul(com.roblocraft.client.avatar.R6Rig.grip(arm)).mul(matrix(t.grip).invert());
        }
        kinematic(h,true);h.setCFrame(frame(hand));
    }

    static void dropped(Tool t,Player p) {
        BasePart h=t.handle();if(h!=null)kinematic(h,false);
        if(!(p.host instanceof McPlayerHost host))return;
        var inventory=host.player.getInventory();for(int slot=0;slot<36;slot++)if(id(inventory.getItem(slot))==t.netId)inventory.setItem(slot,ItemStack.EMPTY);
        host.player.containerMenu.broadcastChanges();
    }

    public static boolean drop(ServerPlayer sp) {
        Player p=LuauServer.players.get(sp.getUUID());BackpackItem b=BackpackItem.equipped(p);
        if(!(b instanceof Tool t))return false;
        t.drop();return true;
    }

    static void clear() { rates.clear();selections.clear();selectedSlots.clear();characters.clear();animators.clear();outgoing.clear(); }
}
