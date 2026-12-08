package com.roblocraft.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.inventory.ClickType;
import org.lwjgl.glfw.GLFW;
import java.util.*;

import com.roblocraft.ui.TextLayout;
import com.roblocraft.ui.TextLayout.XAlign;
import com.roblocraft.ui.TextLayout.YAlign;

public final class BackpackScreen extends RobloxScreen {
    private String search="";
    private boolean searching,boxDown,caretShown;
    private int caret,origin=-1;
    private int lastSlot=-1,scrollRows;
    private long lastRelease,caretSwap;
    private String armed;
    public int visibleItems(){return entries().size();}
    public BackpackScreen(){super("Backpack");}
    public boolean isPauseScreen(){return false;}
    private int left(){return UiDraw.width()/2-327;}
    private int top(){return UiDraw.height()-390;}
    /** Backpack.lua search(): unique lower-cased words, hits = occurrences of each in the item name; only items with hits stay, most hits first, packed from the first cell. Empty text shows every cell. */
    private List<Integer> entries(){
        List<Integer> all=new ArrayList<>();for(int i=9;i<36;i++)if(!UiStyle.modern()||!stack(i).isEmpty())all.add(i);var present=new HashSet<Integer>();for(int i=0;i<36;i++)present.add(com.roblocraft.luau.mc.ToolBridge.id(minecraft.player.getInventory().getItem(i)));present.add(com.roblocraft.luau.mc.ToolBridge.id(minecraft.player.inventoryMenu.getCarried()));for(var tool:com.roblocraft.luau.client.ToolClient.inventory())if(!present.contains(tool.netId))all.add(1000+Math.abs(tool.netId));
        Set<String> terms=new LinkedHashSet<>();for(String word:search.toLowerCase(Locale.ROOT).split("\\s+"))if(!word.isEmpty())terms.add(word);
        if(terms.isEmpty())return all;
        Map<Integer,Integer> hits=new HashMap<>();
        for(int i:all){var item=stack(i);if(item.isEmpty())continue;String name=item.getHoverName().getString().toLowerCase(Locale.ROOT);int count=0;for(String term:terms)for(int at=name.indexOf(term);at>=0;at=name.indexOf(term,at+term.length()))count++;if(count>0)hits.put(i,count);}
        List<Integer> result=new ArrayList<>(hits.keySet());result.sort(Comparator.<Integer>comparingInt(i->-hits.get(i)).thenComparingInt(i->i));return result;
    }
    private int slotAt(double x,double y){int lx=(int)x-left()-5;int rowY=(int)y-(top()+45);if(lx<0||lx>=10*65||lx%65>=60)return -1;if(y>=UiDraw.height()-65&&y<UiDraw.height()-5)return lx<9*65?36+lx/65:-1;if(rowY<0||rowY>=260||rowY%65>=60)return -1;int index=(rowY/65+scrollRows)*10+lx/65;var slots=entries();return index<slots.size()?slots.get(index):-1;}
    private net.minecraft.world.item.ItemStack stack(int index){if(index<1000)return minecraft.player.getInventory().getItem(index);for(var b:com.roblocraft.luau.client.ToolClient.inventory())if(Math.abs(b.netId)==index-1000)return com.roblocraft.luau.mc.ToolBridge.stack(b);return net.minecraft.world.item.ItemStack.EMPTY;}
    private void click(int slot,int button,ClickType type){com.roblocraft.luau.client.ToolClient.resetHotbar();minecraft.gameMode.handleInventoryMouseClick(minecraft.player.inventoryMenu.containerId,slot,button,type,minecraft.player);}
    public boolean mouseScrolled(double x,double y,double dx,double dy){scrollRows=Math.clamp(scrollRows-(int)Math.signum(dy),0,Math.max(0,(entries().size()+9)/10-4));return true;}
    private int caretAt(double x){int ox=left()+460,index=0;while(index<search.length()){int a=UiDraw.width(search.substring(0,index),24,false),b=UiDraw.width(search.substring(0,index+1),24,false);if(x-ox<a+(b-a)*2/3.0)return index;index++;}return search.length();}
    private void focus(){if(!searching){searching=true;caret=search.length();caretShown=false;caretSwap=System.nanoTime();}}
    private void reset(){search="";caret=0;searching=false;}
    private void outline(GuiGraphics g,int x,int y,int c){UiDraw.fill(g,x-2,y-2,x+62,y,c);UiDraw.fill(g,x-2,y+60,x+62,y+62,c);UiDraw.fill(g,x-2,y,x,y+60,c);UiDraw.fill(g,x+60,y,x+62,y+60,c);}
    public void render(GuiGraphics g,int mx,int my,float partial){
        UiDraw.begin(g);int x=left(),y=top(),h=UiDraw.height();double cx=px(mx),cy=py(my);
        UiDraw.fill(g,x,y,x+655,y+320,0x801F1F1F);UiDraw.fill(g,x+460,y+5,x+650,y+35,0xD95E5E5E);
        long now=System.nanoTime();if(searching&&now-caretSwap>300_000_000L){caretShown=!caretShown;caretSwap=now;}
        String shown=search.isEmpty()&&!searching?(UiStyle.modern()?"Search":"   Search"):search;CoreGui.clip(g,x+460,y+5,x+650,y+35);UiDraw.flatText(g,shown,x+460,y+5,190,30,24,-1,false,XAlign.LEFT,YAlign.CENTER);
        if(searching&&caretShown){var pos=TextLayout.place(x+460,y+5,190,30,24,1,UiDraw.width(shown,24,false),XAlign.LEFT,YAlign.CENTER);int lineTop=Math.round(pos.baseline()-TextLayout.ascender(24)),cx0=x+460+UiDraw.width(search.substring(0,caret),24,false);UiDraw.fill(g,cx0,lineTop,cx0+1,lineTop+24,0xFFFFFFFF);}
        CoreGui.unclip(g);
        if(!search.isEmpty()){UiDraw.fill(g,x+620,y+10,x+640,y+30,0xFF5E5E5E);UiDraw.flatText(g,"x",x+620,y+10,20,20,24,0xFF5A8EE9,true,XAlign.CENTER,YAlign.BOTTOM);}
        var inventory=minecraft.player.getInventory();var entries=entries();net.minecraft.world.item.ItemStack hover=net.minecraft.world.item.ItemStack.EMPTY;int hx=0,hy=0;
        scrollRows=Math.clamp(scrollRows,0,Math.max(0,(entries.size()+9)/10-4));for(int i=scrollRows*10;i<Math.min(entries.size(),(scrollRows+4)*10);i++){int index=entries.get(i),sx=x+5+(i%10)*65,sy=y+45+(i/10-scrollRows)*65;var stack=stack(index);UiDraw.slot(g,stack,-1,sx,sy,true,com.roblocraft.luau.client.ToolClient.from(stack)!=null&&com.roblocraft.luau.client.ToolClient.from(stack).equipped());if(in(cx,cy,sx,sy,60,60)){hover=stack;hx=sx;hy=sy;}}
        for(int i=0;i<9;i++){int sx=x+5+i*65;var stack=inventory.getItem(i);UiDraw.slot(g,stack,i,sx,h-65,true,inventory.selected==i&&!com.roblocraft.EquipState.unequipped(minecraft.player));if(in(cx,cy,sx,h-65,60,60)){hover=stack;hx=sx;hy=h-65;}}
        UiDraw.fill(g,x+5+9*65,h-65,x+5+9*65+60,h-5,0x801F1F1F);if(UiStyle.modern())UiDraw.flatText(g,"0",x+5+9*65,h-65,9,9,14,0xFFFFFFFF,false,XAlign.CENTER,YAlign.CENTER);
        var carried=minecraft.player.inventoryMenu.getCarried();
        if(!carried.isEmpty()){int dx=(int)cx-30,dy=(int)cy-30;outline(g,dx,dy,0xFFFFFFFF);UiDraw.slot(g,carried,-1,dx,dy,true,false);}
        else if(!hover.isEmpty())CoreGui.tooltip(g,hover,hx,hy);
        UiDraw.end(g);
    }
    public boolean mouseClicked(double mx,double my,int button){
        double x=px(mx),y=py(my);
        if(y<CoreGui.inset()){armed=CoreGui.target((int)x,(int)y);return true;}
        if(!search.isEmpty()&&in(x,y,left()+620,top()+10,20,20)){reset();return true;}
        if(in(x,y,left()+460,top()+5,190,30)){focus();boxDown=true;return true;}
        searching=false;int slot=slotAt(x,y);if(slot<0)return true;if(hasShiftDown()&&slot<1000){click(slot,0,ClickType.QUICK_MOVE);return true;}origin=slot;if(slot<1000)click(slot,button==1?1:0,ClickType.PICKUP);return true;}
    public boolean mouseReleased(double mx,double my,int button){
        double x=px(mx),y=py(my);
        if(armed!=null){String t=armed;armed=null;if(t.equals(CoreGui.target((int)x,(int)y))){if(t.equals("pack")){if(origin<0)onClose();}else CoreGui.fire(t);}return true;}
        if(boxDown){boxDown=false;if(searching&&in(x,y,left()+460,top()+5,190,30))caret=caretAt(x);return true;}
        if(origin>=0){int target=slotAt(x,y);if(target<0&&origin>=36&&origin<45&&UiStyle.modern()&&in(x,y,left(),top(),655,320))for(int i=9;i<36&&target<0;i++)if(stack(i).isEmpty())target=i;if(target<0&&in(x,y,left(),UiDraw.height()-70,655,70)){double best=Double.MAX_VALUE;for(int i=0;i<9;i++){double d=Math.abs(x-(left()+5+i*65+30));if(d<best){best=d;target=36+i;}}}
            if(origin>=1000){var b=com.roblocraft.luau.client.ToolClient.from(stack(origin));if(b!=null){if(target>=36&&target<45)com.roblocraft.luau.client.ToolClient.send(b,100+target-36);else if(target>=9&&target<36)com.roblocraft.luau.client.ToolClient.send(b,100+target);else com.roblocraft.luau.client.ToolClient.select(b,!b.equipped());}origin=-1;return true;}if(target>=1000)target=origin;click(target<0?origin:target,button==1?1:0,ClickType.PICKUP);if(target==origin&&target>=9&&target<36&&lastSlot==target&&System.nanoTime()-lastRelease<500_000_000L){for(int i=0;i<9;i++)if(minecraft.player.getInventory().getItem(i).isEmpty()){click(target,i,ClickType.SWAP);break;}}lastSlot=target;lastRelease=System.nanoTime();if(!minecraft.player.inventoryMenu.getCarried().isEmpty()&&target!=origin)click(origin,0,ClickType.PICKUP);origin=-1;}
        return true;}
    /** TextBox::doKey TYPE_CHARACTER: only printable ASCII is inserted, at the caret. */
    public boolean charTyped(char c,int mods){if(searching&&c>=0x20&&c<=0x7E){search=search.substring(0,caret)+c+search.substring(caret);caret++;}return true;}
    private static boolean space(char c){return c==' '||c=='\t'||c=='\n';}
    /** TextBox::doKey: Left/Right/Delete/Backspace, Ctrl+Backspace deletes a word counted back from the character at the caret, Ctrl+V pastes at the caret. */
    private void edit(int key,int mods){
        switch(key){
            case GLFW.GLFW_KEY_LEFT->{if(caret>0)caret--;}
            case GLFW.GLFW_KEY_RIGHT->{if(caret<search.length())caret++;}
            case GLFW.GLFW_KEY_DELETE->{if(caret<search.length())search=search.substring(0,caret)+search.substring(caret+1);}
            case GLFW.GLFW_KEY_BACKSPACE->{
                if((mods&GLFW.GLFW_MOD_CONTROL)!=0){int i=Math.min(search.length()-1,caret);while(i>=0&&space(search.charAt(i)))i--;while(i>=0&&!space(search.charAt(i)))i--;if(i<0){search=search.substring(caret);caret=0;}else if(i!=caret){search=search.substring(0,i)+search.substring(caret);caret=i;}}
                else if(caret>0){search=search.substring(0,caret-1)+search.substring(caret);caret--;}}
            case GLFW.GLFW_KEY_V->{if(mods==GLFW.GLFW_MOD_CONTROL){String paste=minecraft.keyboardHandler.getClipboard().replaceAll("[\\r\\n]","");search=search.substring(0,caret)+paste+search.substring(caret);caret+=paste.length();}}
            default->{}
        }
    }
    public boolean keyPressed(int key,int scan,int mods){
        if(key==GLFW.GLFW_KEY_ESCAPE){if(searching)reset();else onClose();return true;}
        if(searching){if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER)searching=false;else edit(key,mods);return true;}
        if(key==GLFW.GLFW_KEY_GRAVE_ACCENT){if(origin<0)onClose();return true;}
        if(key>=GLFW.GLFW_KEY_1&&key<=GLFW.GLFW_KEY_9){CoreGui.pressSlot(key-GLFW.GLFW_KEY_1);return true;}
        var o=minecraft.options;for(var m:new net.minecraft.client.KeyMapping[]{o.keyUp,o.keyDown,o.keyLeft,o.keyRight,o.keyJump})if(m.matches(key,scan))m.setDown(true);
        return true;}
    public boolean keyReleased(int key,int scan,int mods){var o=minecraft.options;for(var m:new net.minecraft.client.KeyMapping[]{o.keyUp,o.keyDown,o.keyLeft,o.keyRight,o.keyJump})if(m.matches(key,scan))m.setDown(false);return true;}
    public void onClose(){if(origin>=0&&!minecraft.player.inventoryMenu.getCarried().isEmpty())click(origin,0,ClickType.PICKUP);super.onClose();}
}
