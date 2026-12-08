package com.roblocraft.luau.env;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.roblocraft.client.avatar.R15Rig;
import com.roblocraft.client.avatar.R6Rig;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxNumberRange;
import com.roblocraft.roblox.AvatarPipeline;
import java.util.Map;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class PlaceCharacters {
    private PlaceCharacters() {}

    static void register(RbxEnv env, ClassDesc starter) {
        ApiCompat.property(env, starter, "GameSettingsAvatar", "Enum:GameAvatarType", "R15", true, false);
        ApiCompat.property(env, starter, "GameSettingsR15Collision", "Enum:R15CollisionType", "OuterBox", true, false);
        for (String name : new String[]{"Head", "Height", "Width", "BodyType", "Proportion"}) {
            float min = switch (name) { case "Head" -> .95f; case "Height" -> .9f; case "Width" -> .7f; default -> 0; };
            float max = name.equals("Height") ? 1.05f : 1;
            String key = "GameSettingsScaleRange" + name;
            starter.property(key, "NumberRange", (e,s) -> s.gen.getOrDefault(key, new RbxNumberRange(min,max).toLua()),
                (e,s,v) -> { s.gen.put(key, ((RbxNumberRange)v).toLua()); s.changed(key); },
                (e,p,v) -> { var range=RbxNumberRange.from(v); if(range==null)throw Conv.bad(e,p,"NumberRange",v);return range; });
        }
        for (String slot : SLOTS) ApiCompat.property(env, starter, "GameSettingsAssetID" + slot, "Primitive:int64", "0", true, false);
        ApiCompat.property(env, starter, "AllowCustomAnimations", "Primitive:bool", "true", true, false);
    }

    static final String[] SLOTS = {"Face","Head","LeftArm","LeftLeg","Pants","RightArm","RightLeg","Shirt","TeeShirt","Torso"};
    static final int[] TYPES = {18,17,29,30,12,28,31,11,2,27};

    public static String rig(Player player) {
        if (player.character != null && player.character.getAttribute("_HumanoidRig") instanceof String name) return name;
        if (!player.env.placeWorld) return player.host == null ? "R6" : player.host.rigType();
        Instance starter = player.env.game.service("StarterPlayer");
        var item=com.roblocraft.luau.env.types.RbxEnumItem.from(TextChatServices.read(player.env, starter, "GameSettingsAvatar"));
        String choice=item==null?"R15":item.name;
        if (choice.equals("R6")) return "R6";
        if (choice.equals("PlayerChoice") && player.host != null && player.host.userId() > 0) return player.host.rigType();
        return "R15";
    }

    static JsonObject settings(Player player, JsonObject input) {
        JsonObject result = input.deepCopy();
        Instance starter = player.env.game.service("StarterPlayer");
        JsonObject scales = result.has("scales") ? result.getAsJsonObject("scales") : new JsonObject();
        for (String name : new String[]{"Head","Height","Width","BodyType","Proportion"}) {
            String key = Character.toLowerCase(name.charAt(0)) + name.substring(1);
            double fallback = name.equals("BodyType") || name.equals("Proportion") ? 0 : 1;
            double value = scales.has(key) ? scales.get(key).getAsDouble() : fallback;
            RbxNumberRange range = RbxNumberRange.from(TextChatServices.read(player.env, starter, "GameSettingsScaleRange"+name));
            if (range != null) value = Math.clamp(value, range.min, range.max);
            scales.addProperty(key,value);
        }
        if (!scales.has("depth")) scales.addProperty("depth", 1);
        result.add("scales",scales);
        JsonArray assets = result.has("assets") ? result.getAsJsonArray("assets") : new JsonArray();
        if(Boolean.FALSE.equals(TextChatServices.read(player.env,starter,"AllowCustomAnimations")))for(int i=assets.size()-1;i>=0;i--){
            int type=assets.get(i).getAsJsonObject().getAsJsonObject("assetType").get("id").getAsInt();
            if(type==48||type==50||type==51||type==52||type==53||type==54||type==55||type==61)assets.remove(i);
        }
        if (!loadAppearance(player)) { assets=new JsonArray();result.remove("bodyColors"); }
        else for (int i=0;i<SLOTS.length;i++) {
            Object raw=TextChatServices.read(player.env,starter,"GameSettingsAssetID"+SLOTS[i]);
            long id=raw instanceof Number n?n.longValue():0;
            if(id<=0)continue;
            int type=TYPES[i];
            for(int j=assets.size()-1;j>=0;j--)if(assets.get(j).getAsJsonObject().getAsJsonObject("assetType").get("id").getAsInt()==type)assets.remove(j);
            JsonObject asset=new JsonObject(),kind=new JsonObject();asset.addProperty("id",id);kind.addProperty("id",type);asset.add("assetType",kind);assets.add(asset);
        }
        result.add("assets",assets);
        return result;
    }

    private static JsonObject plain(JsonObject input) {
        JsonObject result = input.deepCopy();
        JsonObject scales = result.has("scales") ? result.getAsJsonObject("scales") : new JsonObject();
        for (String key : new String[]{"head","height","width","bodyType","proportion"}) scales.addProperty(key, scales.has(key) ? scales.get(key).getAsDouble() : key.equals("bodyType") || key.equals("proportion") ? 0 : 1);
        if (!scales.has("depth")) scales.addProperty("depth", 1);
        result.add("scales", scales);
        result.add("assets", result.has("assets") ? result.getAsJsonArray("assets") : new JsonArray());
        return result;
    }
    static void prepare(Player player, Model model) {
        if (!player.env.placeWorld) return;
        if (player.host != null) player.host.wearNextOutfit();
        JsonObject base=new JsonObject();
        base.add("assets",new JsonArray());
        JsonObject metadata=settings(player,base);
        model.setAttribute("_HumanoidRig",rig(player));
        model.setAttribute("_HumanoidAvatar",metadata.toString());
        if("R15".equals(model.getAttribute("_HumanoidRig"))){player.characterLayout = layout(metadata);rest(player);}
    }

    static R15Rig.Layout layout(JsonObject metadata) {
        JsonObject scales=metadata.getAsJsonObject("scales");
        return R15Rig.layout(new R15Rig.Override[15],scales.get("width").getAsFloat(),scales.get("height").getAsFloat(),scales.get("depth").getAsFloat(),scales.get("head").getAsFloat());
    }

    static void appearance(Player player, Model model) {
        if (!player.env.placeWorld) return;
        RbxEnv env=player.env;
        long user=player.host==null?player.userId:player.host.userId();
        Object appearance=TextChatServices.read(env,player,"CharacterAppearanceId");
        long outfit=player.host==null?0:player.host.outfitId();
        boolean borrowed=appearance instanceof Number other&&other.longValue()>0&&other.longValue()!=user;
        if(appearance instanceof Number n && n.longValue()>0&&n.longValue()!=user){user=n.longValue();outfit=0;}
        long owner=borrowed||outfit>0?0:user;
        if (!loadAppearance(player)) return;
        if (user<=0) { finish(player,model); return; }
        String key=rig(player)+":"+user+":"+outfit;
        if(key.equals(player.appearanceKey))wear(player,model,player.appearanceMetadata,player.appearanceRig,player.appearanceTemplates);
        PlatformServices.httpGet(outfit>0?"https://avatar.roblox.com/v3/outfits/"+outfit+"/details":"https://avatar.roblox.com/v1/users/"+user+"/avatar").whenComplete((json,error)->env.post(()->{
            if(env.closed||model.destroyed()||player.character!=model)return;
            if(error!=null){env.output.warn("Unable to retrieve humanoid description",null);return;}
            JsonObject source=AvatarPipeline.outfitMetadata(com.google.gson.JsonParser.parseString(json).getAsJsonObject());
            JsonObject metadata=settings(player,source);
            if(owner>0&&metadata.equals(plain(source)))metadata.addProperty("owner",owner);
            String text=metadata.toString();
            if(player.appearanceLoaded&&text.equals(model.getAttribute("_HumanoidAvatar")))return;
            model.setAttribute("_HumanoidAvatar",text);
            boolean r15="R15".equals(model.getAttribute("_HumanoidRig"));
            try {
                java.util.concurrent.CompletableFuture.supplyAsync(()->{
                    try{return HumanoidDescriptions.dressed(env,metadata,r15);}
                    catch(java.io.IOException ex){throw new java.util.concurrent.CompletionException(ex);}
                },com.roblocraft.luau.mc.FxAssets.EXECUTOR).whenComplete((built,failure)->env.post(()->{
                    if(env.closed||model.destroyed()||player.character!=model)return;
                    if(failure!=null){env.output.warn("Unable to load humanoid appearance: "+com.roblocraft.roblox.AssetFailures.reason("model",failure),null);return;}
                    player.appearanceKey=key;player.appearanceMetadata=text;player.appearanceRig=r15?built.avatar().r15():null;player.appearanceTemplates=built.templates();
                    wear(player,model,text,player.appearanceRig,player.appearanceTemplates);
                }));
            }catch(java.util.concurrent.RejectedExecutionException ex){env.output.warn("Too many pending avatar requests",null);}
        }));
    }

    private static void wear(Player player,Model model,String metadata,com.roblocraft.roblox.R15Data data,Map<Integer,String> templates) {
        model.setAttribute("_HumanoidAvatar",metadata);
        if(data!=null){player.characterLayout=data.layout();rest(player);resize(player,model);animations(player.env,model,data);}
        values(player,model,player.humanoid());
        HumanoidDescriptions.wearing(player.env,model,player.humanoid(),metadata,templates);
        finish(player,model);
    }

    static void applied(Player player,Model model,com.roblocraft.roblox.R15Data data) {
        player.characterLayout=data.layout();rest(player);resize(player,model);
    }

    static void animations(RbxEnv env,Model model,com.roblocraft.roblox.R15Data data) {
        Instance animate=model.findFirstChild(CharacterDefaults.ANIMATE,false);
        if(animate==null||data==null)return;
        data.animations().forEach((slot,entries)->animation(env,animate,slot,entries));
        if(data.mood()>0)animation(env,animate,"mood",java.util.List.of(new com.roblocraft.client.avatar.AnimationSets.Entry(data.mood(),1)));
    }

    private static void animation(RbxEnv env,Instance animate,String slot,java.util.List<com.roblocraft.client.avatar.AnimationSets.Entry> entries) {
        Instance config=animate.findFirstChild(slot,false);
        if(config==null)return;
        java.util.List<Instance> old=new java.util.ArrayList<>();
        for(Instance child:config.children)if(child.isA("Animation"))old.add(child);
        for(int i=0;i<entries.size();i++){
            var entry=entries.get(i);
            Instance made=env.create("Animation");
            made.setName(i<old.size()?old.get(i).name():"Animation"+(i+1));
            HumanoidDescriptions.setProp(env,made,"AnimationId","rbxassetid://"+entry.id());
            if(entry.weight()!=1){Instance weight=env.create("NumberValue");weight.setName("Weight");HumanoidDescriptions.setProp(env,weight,"Value",(double)entry.weight());weight.setParent(made);}
            made.setParent(config);
        }
        for(Instance child:old)child.destroy();
    }

    public static void identityChanged(Player player) {
        player.changed("UserId");
        player.changed("DisplayName");
        if(player.character!=null)appearance(player,player.character);
    }

    static void finish(Player player,Model model) {
        if(player.appearanceLoaded)return;
        player.appearanceLoaded=true;
        RbxSignal signal=player.eventIfExists("CharacterAppearanceLoaded");
        if(signal!=null)signal.fire(model);
    }

    static void replicatedCharacter(Player player) {
        player.appearanceLoaded = false;
        if (player.character != null) finish(player, player.character);
    }

    static boolean loadAppearance(Player player) {
        return !Boolean.FALSE.equals(TextChatServices.read(player.env,player.env.game.service("StarterPlayer"),"LoadCharacterAppearance"))
            && !Boolean.FALSE.equals(TextChatServices.read(player.env,player,"CanLoadCharacterAppearance"));
    }

    static void resize(Player player, Model model) {
        R15Rig.Layout layout=player.characterLayout;
        if(layout==null)return;
        model.setAttribute("_CharacterHeight",(double)layout.height);
        for(Instance child:model.children)if(child instanceof BasePart part){
            int index=R15Rig.index(part.name());if(index<0)continue;
            part.sx=layout.sizes[index][0];part.sy=layout.sizes[index][1];part.sz=layout.sizes[index][2];part.changed("Size");
            attachments(player.env,part,layout,index);
        }
        for(int i=0;i<15;i++){
            BasePart part=CharacterJoints.part(model,R15Rig.NAMES[i]),parent=CharacterJoints.part(model,R15Rig.NAMES[R15Rig.PARENT[i]]);
            CharacterJoints.joint(player.env,part,R15Rig.JOINTS[i],parent,part,HumanoidDescriptions.frame(layout.c0[i]),HumanoidDescriptions.frame(layout.c1[i]));
        }
        Humanoid h=player.humanoid();if(h!=null){h.hipHeight=h.defaultHipHeight=layout.hipHeight;h.changed("HipHeight");}
        if(player.host!=null)player.host.appearanceChanged();
    }

    static BasePart build(Player player, Model model, Humanoid humanoid) {
        RbxEnv env=player.env;
        R15Rig.Layout layout=player.characterLayout==null?R15Rig.DEFAULT:player.characterLayout;
        player.characterLayout=layout;
        rest(player);
        model.setAttribute("_HumanoidRig","R15");
        model.setAttribute("_CharacterHeight",(double)layout.height);
        BasePart[] parts=new BasePart[16];
        for(int i=0;i<16;i++){
            BasePart part=(BasePart)env.create("Part");part.name=R15Rig.NAMES[i];part.characterOwner=player;part.characterLimb=i;
            part.sx=layout.sizes[i][0];part.sy=layout.sizes[i][1];part.sz=layout.sizes[i][2];part.transparency=i==15?1:0;part.canCollide=i!=15;
            part.setParent(model);parts[i]=part;
            attachments(env,part,layout,i);
        }
        for(int i=0;i<15;i++)CharacterJoints.joint(env,parts[i],R15Rig.JOINTS[i],parts[R15Rig.PARENT[i]],parts[i],HumanoidDescriptions.frame(layout.c0[i]),HumanoidDescriptions.frame(layout.c1[i]));
        humanoid.hipHeight=humanoid.defaultHipHeight=layout.hipHeight;
        return parts[15];
    }

    static void attachments(RbxEnv env,BasePart part,R15Rig.Layout layout,int index){
        for(var entry:layout.attachments[index].entrySet()){
            Instance attachment=part.findFirstChild(entry.getKey(),false);
            if(attachment==null){attachment=env.create("Attachment");attachment.setName(entry.getKey());attachment.setParent(part);}
            HumanoidDescriptions.setProp(env,attachment,"CFrame",HumanoidDescriptions.frame(entry.getValue()).toLua());
        }
    }

    static void values(Player player,Model model,Humanoid h){
        if(!player.env.placeWorld||h==null)return;
        JsonObject metadata=com.google.gson.JsonParser.parseString((String)model.getAttribute("_HumanoidAvatar")).getAsJsonObject();
        JsonObject scales=metadata.getAsJsonObject("scales");
        if(player.characterLayout!=null)for(String field:new String[]{"Height","Width","Depth","Head","BodyType","Proportion"}){
            String key=Character.toLowerCase(field.charAt(0))+field.substring(1);
            String name=field.equals("Head")||field.equals("BodyType")?field+"Scale":"Body"+field+"Scale";
            Instance value=h.findFirstChild(name,false);if(value==null){value=player.env.create("NumberValue");value.setName(name);value.setParent(h);}
            HumanoidDescriptions.setProp(player.env,value,"Value",scales.get(key).getAsDouble());
        }
        if(!loadAppearance(player))return;
        Instance body=model.findFirstChild("Body Colors",false);
        if(body==null){body=player.env.create("BodyColors");body.setName("Body Colors");body.setParent(model);}
        String[] fields={"Head","Torso","RightArm","LeftArm","RightLeg","LeftLeg"};
        JsonObject colors=metadata.has("bodyColors")?metadata.getAsJsonObject("bodyColors"):new JsonObject(),rgb=metadata.has("bodyColorsRgb")?metadata.getAsJsonObject("bodyColorsRgb"):new JsonObject();
        for(String field:fields){String key=Character.toLowerCase(field.charAt(0))+field.substring(1)+"ColorId";int id=rgb.has(key)?com.roblocraft.luau.env.types.RbxBrickColor.nearest(com.roblocraft.luau.env.types.RbxColor3.fromRgbInt(rgb.get(key).getAsInt())).number:colors.has(key)?colors.get(key).getAsInt():194;HumanoidDescriptions.setProp(player.env,body,field+"Color",com.roblocraft.luau.env.types.RbxBrickColor.byNumber(id).toLua());}
    }

    public static final Map<String,R6Rig.Pose> R15_HOLD=Map.of(
        "RightUpperArm",new R6Rig.Pose(new Vector3f(0,.02f,0),new Quaternionf().rotationX((float)Math.toRadians(79.23)),1),
        "RightLowerArm",new R6Rig.Pose(new Vector3f(0,-.07f,0),new Quaternionf().rotationX((float)Math.toRadians(12.802)),1),
        "RightHand",new R6Rig.Pose(new Vector3f(0,-.005f,0),new Quaternionf(),1));
    private static final RbxCFrame R6_HOLD=r6Hold((float)Math.toRadians(88.574));

    private static RbxCFrame r6Hold(float a){
        float c=(float)Math.cos(a),s=(float)Math.sin(a);
        return new RbxCFrame(1.5f,.5f-.5f*c,-.5f*s,1,0,0,0,c,-s,0,s,c);
    }

    static boolean holding(Model model){
        for(Instance child:model.children)if(child instanceof Tool tool&&tool.handle()!=null)return true;
        return false;
    }

    static RbxCFrame offset(Player player, BasePart part, boolean holding) {
        if (player.characterLayout == null) {
            if(holding&&part.characterLimb==3)return R6_HOLD;
            float[] v=Players.LIMB_OFFSET[Math.max(0,Math.min(Players.LIMB_OFFSET.length-1,part.characterLimb))];
            return new RbxCFrame(v[0],v[1],v[2]);
        }
        int index=R15Rig.index(part.name());
        if(index<0||index==15)return RbxCFrame.IDENTITY;
        return holding?player.characterHold[index]:player.characterRest[index];
    }

    public static void syncLayout(Player player,R15Rig.Layout layout) {
        if(player.characterLayout==layout)return;
        player.characterLayout=layout;
        if(layout!=null)rest(player);
        else if(player.characterRest!=null){player.env.L.global.charge(-15*64L);player.characterRest=null;}
    }

    static void rest(Player player) {
        var frames=player.characterLayout.pose(Map.of(),0);
        var held=player.characterLayout.pose(R15_HOLD,0);
        player.characterHold=new RbxCFrame[15];
        for(int i=0;i<15;i++)player.characterHold[i]=HumanoidDescriptions.frame(R15Rig.toCFrame(held[i]));
        if(player.characterRest==null)player.env.L.global.charge(15*64L);
        player.characterRest=new RbxCFrame[15];
        for(int i=0;i<15;i++)player.characterRest[i]=HumanoidDescriptions.frame(R15Rig.toCFrame(frames[i]));
        if(player.ud!=null)player.ud.len=player.memorySize();
    }
}
