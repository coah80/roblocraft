package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import java.util.*;

final class DialogInteractions {
    static final int OPEN=11, CHOICE=12, CLOSE=13;
    final Interactions runtime;
    final RbxEnv env;
    final IdentityHashMap<Instance,Bubble> bubbles=new IdentityHashMap<>();
    final IdentityHashMap<Player,Instance> sessions=new IdentityHashMap<>();
    final IdentityHashMap<Player,Instance> nodes=new IdentityHashMap<>();
    Instance active,node;
    GuiClasses.GuiInstance pressed;
    record Bubble(GuiClasses.GuiInstance root,IdentityHashMap<GuiClasses.GuiInstance,Instance> buttons){}
    DialogInteractions(Interactions runtime){this.runtime=runtime;env=runtime.env;}
    static void register(RbxEnv e){e.cls("Dialog").method("GetCurrentPlayers",(env,s,a)->{
        ArrayList<Instance> list=new ArrayList<>();
        if(env.client&&env.interactions.dialogs.active==s)list.add(env.localPlayer);
        for(var en:env.interactions.dialogs.sessions.entrySet())if(en.getValue()==s)list.add(en.getKey());
        return Classes.pushList(env,a,list);
    });}
    boolean valid(Instance dialog,Player player){return !dialog.destroyed()&&dialog.isDescendantOf(env.workspace())&&Interactions.distance(Interactions.playerPosition(player),Interactions.position(dialog.parent()))<=Interactions.number(dialog,"ConversationDistance");}
    void step(){
        if(!env.client){for(var en:new ArrayList<>(sessions.entrySet()))if(!valid(en.getValue(),en.getKey()))close(en.getKey());return;}
        HashSet<Instance> visible=new HashSet<>();
        for(Instance i:new ArrayList<>(runtime.worldDialogs))if(valid(i,env.localPlayer)){
            visible.add(i);
            if(!bubbles.containsKey(i))draw(i);
            if(active==null&&Interactions.number(i,"TriggerDistance")>0&&Interactions.distance(Interactions.playerPosition(env.localPlayer),Interactions.position(i.parent()))<=Interactions.number(i,"TriggerDistance"))open(i);
        }
        for(Instance i:new ArrayList<>(bubbles.keySet()))if(!visible.contains(i)){bubbles.remove(i).root.destroy();if(active==i)leave();}
        if(active!=null&&!valid(active,env.localPlayer))leave();
    }
    void draw(Instance dialog){
        Bubble previous=bubbles.remove(dialog);if(previous!=null)previous.root.destroy();
        var pg=env.localPlayer.findFirstChild("PlayerGui",false);
        var root=PromptUi.gui(env,"BillboardGui","Dialog",pg);
        root.set("Adornee",dialog.parent());root.set("AlwaysOnTop",true);root.set("Active",true);root.set("StudsOffset",new com.roblocraft.luau.vm.LuaVector(0,3,0));
        Object offset=Interactions.value(dialog,"TriggerOffset");if(offset!=null)root.set("StudsOffsetWorldSpace",offset);
        var buttons=new IdentityHashMap<GuiClasses.GuiInstance,Instance>();
        if(active!=dialog){
            root.set("Size",PromptUi.offset(48,48));
            var button=PromptUi.gui(env,"TextButton","Talk",root);button.set("Size",new RbxUDim2(1,0,1,0));button.set("Text",switch(Interactions.text(dialog,"Purpose")){case "Quest"->"!";case "Shop"->"$";default->"?";});button.set("TextSize",28.0);button.set("TextColor3",new RbxColor3(1,1,1));button.set("BackgroundColor3",tone(dialog));buttons.put(button,dialog);
        }else{
            Instance current=node==null?dialog:node;
            ArrayList<Instance> choices=new ArrayList<>();for(Instance c:current.children())if(c.isA("DialogChoice"))choices.add(c);
            boolean goodbye=Interactions.bool(current,"GoodbyeChoiceActive");
            root.set("Size",PromptUi.offset(300,74+choices.size()*30+(goodbye?30:0)));
            var panel=PromptUi.gui(env,"Frame","Bubble",root);panel.set("Size",new RbxUDim2(1,0,1,0));panel.set("BackgroundColor3",new RbxColor3(.95f,.95f,.95f));panel.set("BackgroundTransparency",.05);
            var corner=PromptUi.gui(env,"UICorner","Corner",panel);corner.set("CornerRadius",new RbxUDim(0,8));
            var accent=PromptUi.gui(env,"Frame","Tone",panel);accent.set("Size",new RbxUDim2(1,0,0,5));accent.set("BackgroundColor3",tone(dialog));
            var text=PromptUi.label(env,"Prompt",panel,10,10,280,54,18);text.set("TextColor3",new RbxColor3(.1f,.1f,.1f));text.set("TextWrapped",true);text.set("Text",Interactions.text(current,current==dialog?"InitialPrompt":"ResponseDialog"));
            int y=70,index=1;
            for(Instance choice:choices){var button=choiceButton(panel,index+". "+Interactions.text(choice,"UserDialog"),y);buttons.put(button,choice);y+=30;index++;}
            if(goodbye){String bye=Interactions.text(current,"GoodbyeDialog");var button=choiceButton(panel,bye.isEmpty()?"Goodbye!":bye,y);buttons.put(button,null);}
        }
        bubbles.put(dialog,new Bubble(root,buttons));
    }
    RbxColor3 tone(Instance dialog){return switch(Interactions.text(dialog,"Tone")){case "Friendly"->new RbxColor3(.2f,.65f,.3f);case "Enemy"->new RbxColor3(.75f,.2f,.2f);default->new RbxColor3(.2f,.45f,.75f);};}
    GuiClasses.GuiInstance choiceButton(Instance parent,String text,int y){var b=PromptUi.gui(env,"TextButton","Choice",parent);b.set("Position",PromptUi.offset(10,y));b.set("Size",PromptUi.offset(280,28));b.set("BackgroundTransparency",.8);b.set("BackgroundColor3",new RbxColor3(.3f,.3f,.3f));b.set("Text",text);b.set("TextSize",17.0);b.set("Font",RbxEnumItem.get("Font","SourceSans"));b.set("TextXAlignment",RbxEnumItem.get("TextXAlignment","Left"));return b;}
    void send(Instance dialog,int action,Object... args){if(env.net!=null&&dialog.netId>0)env.net.interaction(dialog,action,args);}
    void open(Instance dialog){if(Interactions.bool(dialog,"InUse")&&Interactions.text(dialog,"BehaviorType").equals("SinglePlayer"))return;if(active!=null)leave();active=dialog;node=dialog;send(dialog,OPEN);if(env.net==null)Interactions.set(dialog,"InUse",true);draw(dialog);}
    void leave(){if(active==null)return;Instance old=active;send(old,CLOSE);if(env.net==null)Interactions.set(old,"InUse",false);active=null;node=null;if(bubbles.containsKey(old))draw(old);}
    boolean input(InputObject input){
        if(!"MouseButton1".equals(input.kind))return false;
        GuiClasses.GuiInstance top=null;for(var g:GuiClasses.underAll(env,input.position.x,input.position.y))if(g.isA("GuiButton")){top=g;break;}
        if("Begin".equals(input.state)){for(Bubble b:bubbles.values())if(b.buttons.containsKey(top)){pressed=top;return true;}}
        if("End".equals(input.state)&&pressed!=null){var down=pressed;pressed=null;if(top!=down)return true;for(var en:new ArrayList<>(bubbles.entrySet()))if(en.getValue().buttons.containsKey(down)){
            Instance choice=en.getValue().buttons.get(down);if(choice==null){leave();return true;}if(choice.isA("Dialog")){open(choice);return true;}
            Interactions.fire(active,"DialogChoiceSelected",env.localPlayer,choice);send(active,CHOICE,choice);node=choice;draw(active);return true;
        }}return false;
    }
    void close(Player player){Instance dialog=sessions.remove(player);nodes.remove(player);if(dialog!=null&&!sessions.containsValue(dialog))Interactions.set(dialog,"InUse",false);}
    boolean receive(Player p,Instance dialog,int action,Object[] args){
        if(!dialog.isA("Dialog"))return false;
        if(action==CLOSE){if(sessions.get(p)!=dialog)return false;close(p);return true;}
        if(!valid(dialog,p))return false;
        if(action==OPEN){if(Interactions.text(dialog,"BehaviorType").equals("SinglePlayer")&&sessions.containsValue(dialog)&&sessions.get(p)!=dialog)return false;close(p);sessions.put(p,dialog);nodes.put(p,dialog);Interactions.set(dialog,"InUse",true);return true;}
        if(action==CHOICE&&sessions.get(p)==dialog&&args.length==1){Instance choice=args[0] instanceof Instance i?i:Instance.from(args[0]);if(choice==null||!choice.isA("DialogChoice")||choice.parent()!=nodes.get(p))return false;nodes.put(p,choice);return true;}
        return false;
    }
}
