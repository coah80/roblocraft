package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import java.util.*;

final class PromptUi {
    final Interactions runtime;
    final Instance prompt;
    final GuiClasses.GuiInstance root, panel, button, action, object, key;
    final ArrayList<GuiClasses.GuiInstance> ring = new ArrayList<>();
    final boolean modern;
    PromptUi(Interactions runtime, Instance prompt) {
        this.runtime = runtime;
        this.prompt = prompt;
        RbxEnv e = prompt.env;
        modern = e.view.modernPrompts();
        root = gui(e, "BillboardGui", "ProximityPrompt", e.localPlayer.findFirstChild("PlayerGui", false));
        root.set("Adornee", prompt.parent());
        root.set("AlwaysOnTop", true);
        root.set("Active", true);
        root.set("ResetOnSpawn", false);
        root.set("Size", offset(250,72));
        root.set("ZIndexBehavior", RbxEnumItem.get("ZIndexBehavior","Sibling"));
        panel = gui(e,"Frame","PromptFrame",root);
        panel.set("Size",new RbxUDim2(1,0,1,0));
        panel.set("BackgroundColor3",new RbxColor3(.07f,.07f,.07f));
        panel.set("BackgroundTransparency",modern ? .2 : .35);
        if(modern) {
            var corner=gui(e,"UICorner","Corner",panel);
            corner.set("CornerRadius",new RbxUDim(0,8));
        }
        key=label(e,"Key",panel,10,12,48,48,modern?14:22);
        key.set("TextXAlignment",RbxEnumItem.get("TextXAlignment","Center"));
        key.set("BackgroundTransparency",.6);
        key.set("BackgroundColor3",new RbxColor3(.25f,.25f,.25f));
        var corner=gui(e,"UICorner","KeyCorner",key);
        corner.set("CornerRadius",new RbxUDim(0,modern?8:3));
        object=label(e,"ObjectText",panel,72,10,168,20,14);
        object.set("TextColor3",new RbxColor3(.7f,.7f,.7f));
        action=label(e,"ActionText",panel,72,30,168,30,19);
        if(modern)for(var label:List.of(key,action,object))label.set("Font",RbxEnumItem.get("Font","BuilderSansMedium"));
        button=gui(e,"TextButton","ClickablePrompt",root);
        button.set("Size",new RbxUDim2(1,0,1,0));
        button.set("BackgroundTransparency",1.0);
        button.set("Text","");
        button.set("AutoButtonColor",false);
        for(int i=0;i<48;i++) {
            double angle=i*Math.PI*2/48-Math.PI/2;
            var segment=gui(e,"Frame","Progress"+i,panel);
            segment.set("Position",offset(33+Math.cos(angle)*28,35+Math.sin(angle)*28));
            segment.set("Size",offset(4,4));
            segment.set("BackgroundColor3",new RbxColor3(1,1,1));
            segment.set("Visible",false);
            ring.add(segment);
        }
        update(0);
    }
    static GuiClasses.GuiInstance gui(RbxEnv e,String cls,String name,Instance parent) {
        var g=(GuiClasses.GuiInstance)e.create(cls);
        g.setName(name);
        if(g.isA("GuiObject"))g.set("BorderSizePixel",0.0);
        g.setParent(parent);
        return g;
    }
    static RbxUDim2 offset(double x,double y) { return new RbxUDim2(0,(int)Math.round(x),0,(int)Math.round(y)); }
    static GuiClasses.GuiInstance label(RbxEnv e,String name,Instance parent,int x,int y,int w,int h,int size) {
        var g=gui(e,"TextLabel",name,parent);
        g.set("Position",offset(x,y));g.set("Size",offset(w,h));
        g.set("BackgroundTransparency",1.0);g.set("TextColor3",new RbxColor3(1,1,1));
        g.set("TextSize",(double)size);g.set("Font",RbxEnumItem.get("Font","SourceSansSemibold"));
        g.set("TextXAlignment",RbxEnumItem.get("TextXAlignment","Left"));
        return g;
    }
    void update(double progress) {
        boolean hold=runtime.holds.containsKey(prompt);
        action.set("Text",Interactions.text(prompt,"ActionText"));
        object.set("Text",Interactions.text(prompt,"ObjectText"));
        boolean hasObject=!Interactions.text(prompt,"ObjectText").isEmpty();
        object.set("Visible",hasObject);
        action.set("Position",offset(72,hasObject?30:21));
        action.set("AutoLocalize",Interactions.bool(prompt,"AutoLocalize"));
        object.set("AutoLocalize",Interactions.bool(prompt,"AutoLocalize"));
        action.set("RootLocalizationTable",Interactions.ref(prompt,"RootLocalizationTable"));
        object.set("RootLocalizationTable",Interactions.ref(prompt,"RootLocalizationTable"));
        String code=Interactions.text(prompt,"Gamepad".equals(runtime.inputType)?"GamepadKeyCode":"KeyboardKeyCode");
        key.set("Text",code.startsWith("Button")?code.substring(6):switch(code){case "LeftControl","RightControl"->"Ctrl";case "LeftShift","RightShift"->"Shift";case "LeftAlt","RightAlt"->"Alt";case "PageUp"->"PgUp";case "PageDown"->"PgDn";default->code;});
        button.set("Visible",Interactions.bool(prompt,"ClickablePrompt"));
        GuiLayout.ensure(prompt.env,action);
        int width=Math.clamp((int)Math.ceil(Math.max(action.textW,object.textW))+96,72,1000);
        root.set("Size",offset(width,72));
        action.set("Size",offset(Math.max(0,width-82),30));
        object.set("Size",offset(Math.max(0,width-82),20));
        Object offset=Interactions.value(prompt,"UIOffset");
        if(offset instanceof RbxVector2 v)root.set("SizeOffset",new RbxVector2(v.x/width,v.y/72));
        root.set("Adornee",prompt.parent());
        action.set("TextTransparency",modern&&hold?1.0:0.0);
        object.set("TextTransparency",modern&&hold?1.0:0.0);
        panel.set("BackgroundTransparency",modern?(hold?1.0:.2):.35);
        for(int i=0;i<ring.size();i++)ring.get(i).set("Visible",hold&&i<progress*ring.size());
    }
    void destroy() { root.destroy(); }
}
