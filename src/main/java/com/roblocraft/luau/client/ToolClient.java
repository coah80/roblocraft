package com.roblocraft.luau.client;

import com.roblocraft.luau.env.BackpackItem;
import com.roblocraft.luau.env.BasePart;
import com.roblocraft.luau.env.HopperBin;
import com.roblocraft.luau.env.Instance;
import com.roblocraft.luau.env.Player;
import com.roblocraft.luau.env.Tool;
import com.roblocraft.luau.env.ToolClasses;
import com.roblocraft.luau.mc.ToolBridge;
import com.roblocraft.luau.mc.ToolPayload;
import java.util.ArrayList;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

public final class ToolClient {
    private static final java.util.HashSet<Integer> OWN=new java.util.HashSet<>();
    public static boolean ownPart(int id){return OWN.contains(id);}
    static Tool down;
    static int selected;
    static int selectedSlot;
    static Instance character;
    static final int[] hotbarOrder=new int[10];
    static final java.util.ArrayDeque<ToolPayload> incoming=new java.util.ArrayDeque<>();
    private ToolClient() {}

    static void initialize() {
        ToolBridge.clientHeld=p->{var e=ClientHost.env;if(e!=null&&e.anyTools)for(Player v:e.players().players())if(v.name().equals(p.getGameProfile().getName()))return BackpackItem.equipped(v);return null;};
        ClientPlayNetworking.registerGlobalReceiver(ToolPayload.TYPE,(p,c)->c.client().execute(()->{if(incoming.size()<512)incoming.add(p);}));
    }
    public static BackpackItem from(ItemStack stack) {
        var e=ClientHost.env;int id=ToolBridge.id(stack);
        return e!=null&&e.byNet.get(id) instanceof BackpackItem b?b:null;
    }
    public static BackpackItem held() { return ClientHost.env==null?null:BackpackItem.equipped(ClientHost.env.localPlayer); }
    public static Tool tool() { return held() instanceof Tool t?t:null; }
    public static void send(BackpackItem b,int action) {
        if(b.netId>0&&b.owner()==ClientHost.env.localPlayer&&ClientPlayNetworking.canSend(ToolPayload.TYPE))ClientPlayNetworking.send(new ToolPayload(b.netId,action));
    }
    public static void select(BackpackItem b,boolean on) {
        if(b==null||b.owner()!=ClientHost.env.localPlayer)return;
        if(b instanceof Tool t) {
            t.setParent(on?ClientHost.env.localPlayer.character:ClientHost.env.localPlayer.findFirstChild("Backpack",false));
        }else if(b instanceof HopperBin h)h.select(on);
    }
    static void equipped(BackpackItem b,Player p,boolean value) {
        var mc=Minecraft.getInstance();
        if(!value&&b instanceof Tool held)unfollow(held);
        if(p!=ClientHost.env.localPlayer||mc.player==null)return;
        if(b instanceof Tool t&&t.handle()!=null&&t.handle().hostHandle instanceof com.roblocraft.parts.PhysicsPartEntity e){e.anchored=value||t.handle().anchored;e.setCanCollide(!value&&t.handle().canCollide);if(e.body!=null){e.body.anchored=e.anchored;e.body.wake();}}
        if(!value) { if(down==b)release();if(b instanceof Tool t&&t.handle()!=null)t.handle().localMask &= ~1;if(ToolBridge.id(mc.player.getInventory().getItem(mc.player.getInventory().selected))==b.netId)com.roblocraft.client.EquipClient.set(true);return; }
        syncHotbar();
        for(int slot=0;slot<36;slot++)if(ToolBridge.id(mc.player.getInventory().getItem(slot))==b.netId){
            if(slot<9)mc.player.getInventory().selected=slot;
            else{int target=mc.player.getInventory().selected;ItemStack old=mc.player.getInventory().getItem(target);mc.player.getInventory().setItem(target,mc.player.getInventory().getItem(slot));mc.player.getInventory().setItem(slot,old);}
            break;
        }
        com.roblocraft.client.EquipClient.set(false);
        selected=b.netId;
        selectedSlot=mc.player.getInventory().selected;
    }
    static void tick() {
        var mc=Minecraft.getInstance();if(mc.player==null||ClientHost.env==null)return;
        var player=ClientHost.env.localPlayer;
        if(player!=null&&character!=player.character){
            release();
            character=player.character;
            selected=ToolBridge.id(mc.player.getInventory().getItem(mc.player.getInventory().selected));
            selectedSlot=mc.player.getInventory().selected;
            resetHotbar();
            if(held()==null&&!inventory().isEmpty())com.roblocraft.client.EquipClient.set(true);
        }
        for(int n=0;n<64&&!incoming.isEmpty();n++)receive(incoming.poll());
        var local=new java.util.HashSet<Integer>();for(BackpackItem b:inventory())if(b.netId<0)local.add(b.netId);
        var present=new java.util.HashSet<Integer>();for(int slot=0;slot<36;slot++){int id=ToolBridge.id(mc.player.getInventory().getItem(slot));if(id<0&&!local.contains(id))mc.player.getInventory().setItem(slot,ItemStack.EMPTY);else if(id<0)present.add(id);}
        for(BackpackItem b:inventory())if(b.netId<0&&!present.contains(b.netId)){int free=mc.player.getInventory().getFreeSlot();if(free<0)break;mc.player.getInventory().setItem(free,ToolBridge.stack(b));}
        BackpackItem b=held();
        int id=ToolBridge.id(mc.player.getInventory().getItem(mc.player.getInventory().selected));
        if(b==null&&id!=0&&selected==0&&!com.roblocraft.EquipState.unequipped(mc.player))com.roblocraft.client.EquipClient.set(true);
        boolean virtual=b instanceof Tool;for(int slot=0;slot<36&&virtual;slot++)if(ToolBridge.id(mc.player.getInventory().getItem(slot))==b.netId)virtual=false;
        if(b!=null&&(com.roblocraft.EquipState.unequipped(mc.player)||id!=b.netId&&id!=selected&&(!virtual||selectedSlot!=mc.player.getInventory().selected)))select(b,false);
        else if(b==null&&id!=0&&id!=selected&&!com.roblocraft.EquipState.unequipped(mc.player)){BackpackItem next=from(mc.player.getInventory().getItem(mc.player.getInventory().selected));if(next!=null)select(next,true);}
        selected=id;
        selectedSlot=mc.player.getInventory().selected;
        if(down!=null&&(mc.screen!=null||!mc.player.isAlive()||!down.equipped()))release();
    }
    public static boolean click() {
        boolean gui=false;
        try{gui=com.roblocraft.client.ui.GuiInput.consumesCurrentPress();}catch(RuntimeException ex){com.roblocraft.Roblocraft.LOGGER.warn("Gui press check failed",ex);}
        Tool t=tool();if(t==null){
            if(gui)return true;
            return false;
        }
        var mc=Minecraft.getInstance();
        if(gui)return true;
        if(mc.screen==null&&!com.roblocraft.client.ClientInput.processed()&&!com.roblocraft.client.ui.CoreGui.overHud(com.roblocraft.client.ui.CoreGui.uiX(mc.mouseHandler.xpos()),com.roblocraft.client.ui.CoreGui.uiY(mc.mouseHandler.ypos()))) {
            if(t.activate(true,false)){down=t;send(t,ToolClasses.INPUT);}
        }
        return true;
    }
    public static void release() { Tool t=down;down=null;if(t!=null)t.deactivate(true); }
    public static boolean drop() {
        Tool t=tool();if(t==null)return false;
        if(t.canBeDropped){if(t.netId<0)t.drop();else send(t,ToolClasses.DROP);}
        return true;
    }
    static void receive(ToolPayload p) {
        var env=ClientHost.env;if(env==null||!(env.byNet.get(p.tool()) instanceof Tool t))return;
        if(p.action()==ToolClasses.SLASH||p.action()==ToolClasses.LUNGE){animation(t,t.equippedPlayer,p.action()==ToolClasses.SLASH?"Slash":"Lunge",false);return;}
        if(p.action()==ToolClasses.ACTIVATE){t.activated=true;t.event("Activated").fire();}else if(p.action()==ToolClasses.DEACTIVATE){t.activated=false;t.event("Deactivated").fire();}
    }
    static AbstractClientPlayer player(Player p) {
        var mc=Minecraft.getInstance();if(p==null||mc.level==null)return null;
        for(var v:mc.level.players())if(v.getGameProfile().getName().equals(p.name()))return v;
        return null;
    }
    static void animation(Tool t,Player p,String name,boolean send) {
        var v=player(p);if(v==null)return;
        com.roblocraft.client.avatar.AvatarClient.playToolAnim(v,name);
        if(send&&p==ClientHost.env.localPlayer&&!t.env.applying)send(t,name.equals("Lunge")?ToolClasses.LUNGE:ToolClasses.SLASH);
    }
    public static boolean holding(AbstractClientPlayer p) {
        var env=ClientHost.env;if(env==null||!env.anyTools)return false;
        for(Player v:env.players().players())if(v.name().equals(p.getGameProfile().getName())&&BackpackItem.equipped(v) instanceof Tool)return true;
        return false;
    }
    static void frame(float partial) {
        var env=ClientHost.env;if(env==null)return;
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        for(Player p:env.players().players()) {
            if(!(BackpackItem.equipped(p) instanceof Tool t)||com.roblocraft.luau.env.Players.customBody(p.character()))continue;
            var v=player(p);BasePart h=t.handle();if(v==null||h==null)continue;
            boolean r15=com.roblocraft.client.avatar.AvatarClient.r15(v);
            Matrix4f hand=r15?com.roblocraft.client.avatar.AvatarClient.definition(v).layout().grip(com.roblocraft.client.avatar.AvatarClient.poses15(v,partial),false):com.roblocraft.client.avatar.R6Rig.grip(com.roblocraft.client.avatar.AvatarClient.poses(v,partial)[2]);
            Matrix4f world=new Matrix4f().translation((float)(net.minecraft.util.Mth.lerp(partial,v.xo,v.getX())/.36),(float)(net.minecraft.util.Mth.lerp(partial,v.yo,v.getY())/.36),(float)(net.minecraft.util.Mth.lerp(partial,v.zo,v.getZ())/.36)).mul(com.roblocraft.client.avatar.VanillaAvatarPose.root(v,partial)).mul(hand).mul(ToolBridge.matrix(t.grip).invert());
            h.setCFrameInternal(ToolBridge.frame(world),true);
            h.localMask |= 1;
            int entity=h.hostHandle instanceof com.roblocraft.parts.PhysicsPartEntity e?e.getId():h.replicatedEntity;
            if(h.hostHandle instanceof com.roblocraft.parts.PhysicsPartEntity e&&e.body!=null){e.body.anchored=true;var at=h.bodyFrame();e.body.position.set(at.x*.36,at.y*.36,at.z*.36);float[] q=h.cframe.quaternion();e.body.orientation.set(q[0],q[1],q[2],q[3]);e.body.refresh();e.setPos(at.x*.36,at.y*.36,at.z*.36);}
            if(entity!=0){var look=com.roblocraft.client.ClientParts.of(entity);if(look==null)look=new com.roblocraft.client.ClientParts.Look();look.mask|=1;var at=h.bodyFrame();look.x=at.x*.36;look.y=at.y*.36;look.z=at.z*.36;float[] q=h.cframe.quaternion();look.rotation.set(q[0],q[1],q[2],q[3]);com.roblocraft.client.ClientParts.put(entity,look);follow(t,h,p==env.localPlayer);}
        }
    }
    private static void follow(Tool t,BasePart h,boolean own) {
        var frames=t.rigidFrames();
        var list=new ArrayList<Instance>();t.descendants(list);
        for(Instance i:list) {
            if(!(i instanceof BasePart d)||d==h)continue;
            var relative=frames.get(d);
            if(relative==null)continue;
            d.setCFrameInternal(h.cframe.mul(relative),true);d.localMask|=1;
            int id=d.hostHandle instanceof com.roblocraft.parts.PhysicsPartEntity e?e.getId():d.replicatedEntity;
            if(id==0)continue;
            var body=d.bodyFrame();
            var look=com.roblocraft.client.ClientParts.of(id);if(look==null)look=new com.roblocraft.client.ClientParts.Look();look.mask|=1;look.x=body.x*.36;look.y=body.y*.36;look.z=body.z*.36;float[] q=body.quaternion();look.rotation.set(q[0],q[1],q[2],q[3]);com.roblocraft.client.ClientParts.put(id,look);
            if(own)OWN.add(id);
        }
    }
    private static void unfollow(Tool t) {
        var list=new ArrayList<Instance>();t.descendants(list);
        for(Instance i:list) {
            if(!(i instanceof BasePart d))continue;
            d.localMask&=~1;
            int id=d.hostHandle instanceof com.roblocraft.parts.PhysicsPartEntity e?e.getId():d.replicatedEntity;
            if(id==0)continue;
            OWN.remove(id);
            var look=com.roblocraft.client.ClientParts.of(id);
            if(look!=null){look.mask&=~1;com.roblocraft.client.ClientParts.put(id,look);}
        }
    }
    public static String icon() {var env=ClientHost.env;return env!=null&&env.localPlayer!=null&&env.localPlayer.mouse!=null?env.localPlayer.mouse.icon:"";}
    public static net.minecraft.resources.ResourceLocation texture(String content){return com.roblocraft.client.LuauFxClient.texture(content);}
    public static boolean itemIcon(ItemStack stack,net.minecraft.world.item.ItemDisplayContext context,com.mojang.blaze3d.vertex.PoseStack pose,net.minecraft.client.renderer.MultiBufferSource buffers,int light) {
        if(context!=net.minecraft.world.item.ItemDisplayContext.GUI)return false;
        BackpackItem b=from(stack);var icon=b==null?null:texture(b.textureId);if(icon==null)return false;
        var v=buffers.getBuffer(net.minecraft.client.renderer.RenderType.entityCutoutNoCull(icon));var p=pose.last();
        v.addVertex(p,-.5f,-.5f,0).setColor(255,255,255,255).setUv(0,1).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p,0,0,1);
        v.addVertex(p,.5f,-.5f,0).setColor(255,255,255,255).setUv(1,1).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p,0,0,1);
        v.addVertex(p,.5f,.5f,0).setColor(255,255,255,255).setUv(1,0).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p,0,0,1);
        v.addVertex(p,-.5f,.5f,0).setColor(255,255,255,255).setUv(0,0).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p,0,0,1);
        return true;
    }
    public static ArrayList<BackpackItem> inventory() {return ClientHost.env==null?new ArrayList<>():ToolClasses.inventory(ClientHost.env.localPlayer);}
    public static void resetHotbar(){java.util.Arrays.fill(hotbarOrder,0);}
    static void syncHotbar(){
        var mc=Minecraft.getInstance();if(mc.player==null)return;
        var present=new java.util.HashSet<Integer>();for(int slot=0;slot<36;slot++){int id=ToolBridge.id(mc.player.getInventory().getItem(slot));if(id!=0)present.add(id);}int carried=ToolBridge.id(mc.player.containerMenu.getCarried());if(carried!=0)present.add(carried);
        for(int i=0;i<10;i++)if(!present.contains(hotbarOrder[i]))hotbarOrder[i]=0;
        for(int slot=0;slot<10;slot++){
            int id=ToolBridge.id(mc.player.getInventory().getItem(slot));if(id==0)continue;
            boolean known=false;for(int old:hotbarOrder)if(old==id)known=true;if(known)continue;
            int target=hotbarOrder[slot]==0?slot:-1;
            if(target<0)for(int i=0;i<10;i++)if(hotbarOrder[i]==0){target=i;break;}
            if(target>=0)hotbarOrder[target]=id;
        }
    }
    public static int hotbarSlot(int key){
        if(key<0||key>=10)return -1;
        syncHotbar();var mc=Minecraft.getInstance();if(mc.player==null)return -1;
        int id=hotbarOrder[key];
        if(id!=0){for(int slot=0;slot<36;slot++)if(ToolBridge.id(mc.player.getInventory().getItem(slot))==id)return slot;return -1;}
        return key<9&&ToolBridge.id(mc.player.getInventory().getItem(key))==0?key:-1;
    }
    public static int hotbarKey(int slot){
        syncHotbar();var mc=Minecraft.getInstance();if(mc.player==null)return slot;
        int id=ToolBridge.id(mc.player.getInventory().getItem(slot));
        if(id!=0)for(int i=0;i<10;i++)if(hotbarOrder[i]==id)return i;
        return slot;
    }
    static void clear() {OWN.clear();down=null;character=null;selected=0;selectedSlot=0;incoming.clear();resetHotbar();}
}
