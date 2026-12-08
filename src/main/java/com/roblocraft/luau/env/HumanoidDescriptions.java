package com.roblocraft.luau.env;

import com.google.gson.JsonElement;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.roblocraft.luau.env.types.RbxBrickColor;
import com.roblocraft.luau.env.types.RbxColor3;
import com.roblocraft.luau.env.types.RbxEnumItem;
import java.util.ArrayList;
import java.util.WeakHashMap;
import com.roblocraft.roblox.*;
import com.roblocraft.client.avatar.R15Rig;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import java.util.concurrent.CompletableFuture;

public final class HumanoidDescriptions {
    static final WeakHashMap<Humanoid, Instance> APPLIED = new WeakHashMap<>();
    static final String[] R6 = {"HumanoidRootPart", "Torso", "Head", "Right Arm", "Left Arm", "Right Leg", "Left Leg"};
    static final float[][] R6_SIZE = {{2, 2, 1}, {2, 2, 1}, {2, 1, 1}, {1, 2, 1}, {1, 2, 1}, {1, 2, 1}, {1, 2, 1}};
    static final String[] R6_COLOR = {null, "TorsoColor", "HeadColor", "RightArmColor", "LeftArmColor", "RightLegColor", "LeftLegColor"};
    static final String[] R15 = {"HumanoidRootPart", "UpperTorso", "LowerTorso", "Head", "RightUpperArm", "RightLowerArm", "RightHand", "LeftUpperArm", "LeftLowerArm", "LeftHand", "RightUpperLeg", "RightLowerLeg", "RightFoot", "LeftUpperLeg", "LeftLowerLeg", "LeftFoot"};
    static final String[] R15_COLOR = {null, "TorsoColor", "TorsoColor", "HeadColor", "RightArmColor", "RightArmColor", "RightArmColor", "LeftArmColor", "LeftArmColor", "LeftArmColor", "RightLegColor", "RightLegColor", "RightLegColor", "LeftLegColor", "LeftLegColor", "LeftLegColor"};
    static final String[] ACCESSORIES = {"HatAccessory", "HairAccessory", "FaceAccessory", "NeckAccessory", "ShouldersAccessory", "FrontAccessory", "BackAccessory", "WaistAccessory"};

    private HumanoidDescriptions() {}

    static void roots(RbxEnv env, java.util.Collection<Object> roots) { for (var entry : APPLIED.entrySet()) if (entry.getKey().env == env && !entry.getKey().destroyed()) roots.add(entry.getValue().userdata(env)); }

    public static void shutdown(RbxEnv env) {
        APPLIED.keySet().removeIf(h -> h.env == env);
    }

    static void register(RbxEnv env) {
        ClassDesc humanoid = env.cls("Humanoid");
        putBoth(humanoid, "ApplyDescriptionAsync", "ApplyDescription", HumanoidDescriptions::apply);
        putBoth(humanoid, "ApplyDescriptionResetAsync", "ApplyDescriptionReset", HumanoidDescriptions::apply);
        put(humanoid, "GetAppliedDescription", HumanoidDescriptions::applied);
        ClassDesc description = env.cls("HumanoidDescription");
        description.method("SetAccessories", HumanoidDescriptions::setAccessories).method("GetAccessories", HumanoidDescriptions::getAccessories);
        for (String name : new String[]{"Emotes", "EquippedEmotes"}) {
            description.method("Set" + name, (e, d, a) -> { d.gen.put("_" + name, MemoryStores.encode(a, a.required(1))); d.event(name + "Changed").fire(); return 0; });
            description.method("Get" + name, (e, d, a) -> a.push(MemoryStores.decode(a, (String)d.gen.getOrDefault("_" + name, "[]"))));
        }
        ClassDesc players = env.cls("Players");
        putBoth(players, "CreateHumanoidModelFromDescriptionAsync", "CreateHumanoidModelFromDescription", HumanoidDescriptions::fromDescription);
        putBoth(players, "CreateHumanoidModelFromUserIdAsync", "CreateHumanoidModelFromUserId", HumanoidDescriptions::fromUser);
        putBoth(players, "GetHumanoidDescriptionFromUserIdAsync", "GetHumanoidDescriptionFromUserId", HumanoidDescriptions::descriptionFromUser);
        putBoth(players, "GetHumanoidDescriptionFromOutfitIdAsync", "GetHumanoidDescriptionFromOutfitId", HumanoidDescriptions::descriptionFromOutfit);
    }

    static void put(ClassDesc c, String name, ClassDesc.MethodBody body) {
        if (c == null) return;
        c.members.put(name, new ClassDesc.Method(name, body, true));
    }

    static void putBoth(ClassDesc c, String name, String alias, ClassDesc.MethodBody body) {
        if (c == null) return;
        ClassDesc.Method method = new ClassDesc.Method(name, body, true);
        c.members.put(name, method);
        c.members.put(alias, method);
    }

    static int fromDescription(RbxEnv env, Instance self, Args a) {
        a.need(2);
        Instance desc = a.instance(1);
        if (!desc.isA("HumanoidDescription")) throw a.fail("Unable to cast to HumanoidDescription");
        return prepare(env, a, desc, r15(a.get(2)), null);
    }

    static int fromUser(RbxEnv env, Instance self, Args a) {
        long id = (long)a.number(1);
        if (id == 0) throw a.fail("Invalid user id");
        if (a.L.lua_isyieldable() == 0) throw a.fail("attempt to yield across metamethod/C-call boundary");
        PlatformServices.State st = PlatformServices.state(env); st.pending++;
        (id < 0 ? java.util.concurrent.CompletableFuture.<String>completedFuture(null) : PlatformServices.httpGet("https://avatar.roblox.com/v1/users/" + id + "/avatar")).whenComplete((json, error) -> env.post(() -> {
            st.pending--;
            if (env.closed) return;
            if (error != null) { env.scheduler.resumeError(a.L, "Unable to retrieve humanoid description"); return; }
            Instance desc = fill(env, json);
            boolean rig15 = json != null && JsonParser.parseString(json).getAsJsonObject().has("playerAvatarType") && JsonParser.parseString(json).getAsJsonObject().get("playerAvatarType").getAsString().equals("R15");
            try { startAppearance(env, a, desc, rig15, null); } catch (RuntimeException ex) { env.scheduler.resumeError(a.L, ex.getMessage()); }
        }));
        return a.L.lua_yield(0);
    }

    static int descriptionFromUser(RbxEnv env, Instance self, Args a) {
        if (a.get(1) instanceof String) throw a.fail("Unable to cast string to User");
        long id = (long) a.number(1);
        if (id < 0) return a.pushInstance(fill(env, null));
        return fetch(env, a, "https://avatar.roblox.com/v1/users/" + id + "/avatar", json -> fill(env, json));
    }

    static int descriptionFromOutfit(RbxEnv env, Instance self, Args a) {
        long id = (long) a.number(1);
        return fetch(env, a, "https://avatar.roblox.com/v3/outfits/" + id + "/details", json -> fillOutfit(env, json));
    }

    static int apply(RbxEnv env, Instance self, Args a) {
        if (!(self instanceof Humanoid humanoid)) return 0;
        Instance desc = a.instance(1);
        if (!desc.isA("HumanoidDescription")) throw a.fail("Unable to cast to HumanoidDescription");
        if (!humanoid.inDataModel()) throw a.fail("Humanoid::ApplyDescription() DataModel was not available");
        return prepare(env, a, desc, "R15".equals(humanoid.rigTypeName()), humanoid);
    }

    static Instance appliedTo(Humanoid humanoid) {
        return APPLIED.get(humanoid);
    }

    static int applied(RbxEnv env, Instance self, Args a) {
        if (!(self instanceof Humanoid humanoid)) return a.pushInstance(null);
        Instance have = APPLIED.get(humanoid);
        if (have == null) for (Instance child : humanoid.children) if (child.isA("HumanoidDescription")) have = child;
        if (have == null) {
            have = env.create("HumanoidDescription");
            if (have != null) APPLIED.put(humanoid, have);
        }
        return a.pushInstance(copyOf(env, have));
    }

    static int prepare(RbxEnv env, Args a, Instance desc, boolean r15, Humanoid humanoid) {
        if (a.L.lua_isyieldable() == 0) throw a.fail("attempt to yield across metamethod/C-call boundary");
        startAppearance(env, a, desc, r15, humanoid);
        return a.L.lua_yield(0);
    }

    static void startAppearance(RbxEnv env, Args a, Instance desc, boolean r15, Humanoid humanoid) {
        PlatformServices.State st = PlatformServices.state(env);
        if (st.pending >= 32) throw a.fail("Too many pending avatar requests");
        Instance snapshot = copyOf(env, desc);
        JsonObject metadata = metadata(snapshot);
        env.pins.add(snapshot.userdata(env));
        st.pending++;
        try {
        CompletableFuture.supplyAsync(() -> {
            try { return dressed(env, metadata, r15); }
            catch (java.io.IOException ex) { throw new java.util.concurrent.CompletionException(ex); }
        }, com.roblocraft.luau.mc.FxAssets.EXECUTOR).whenComplete((built, error) -> env.post(() -> {
            st.pending--;
            try {
            if (env.closed || a.L.status != com.roblocraft.luau.vm.Lua.LUA_YIELD) { snapshot.destroy(); return; }
            if (error != null) { env.pins.remove(snapshot.userdata(env)); snapshot.destroy(); env.scheduler.resumeError(a.L, "Unable to load humanoid appearance: " + error.getMessage()); return; }
            if (humanoid != null && (humanoid.destroyed() || !(humanoid.parent instanceof Model))) { env.pins.remove(snapshot.userdata(env)); snapshot.destroy(); env.scheduler.resumeError(a.L, "Humanoid has been destroyed"); return; }
            Model model = humanoid == null ? build(env, snapshot, r15, built) : (Model)humanoid.parent;
            Humanoid target = humanoid == null ? (Humanoid)model.findFirstChild("Humanoid", false) : humanoid;
            if (humanoid != null) { dress(env, model, snapshot, r15, built); if (r15) { PlaceCharacters.animations(env, model, built.avatar().r15()); if (model.characterPlayer != null && !Players.customBody(model)) PlaceCharacters.applied(model.characterPlayer, model, built.avatar().r15()); } }
            Instance old = APPLIED.put(target, snapshot); if (old != null && old != snapshot) old.destroy();
            target.gen.put("_AppliedDescription", snapshot); snapshot.setParent(target);
            model.setAttribute("_HumanoidAvatar", metadata.toString()); model.setAttribute("_HumanoidRig", r15 ? "R15" : "R6");
            env.pins.remove(snapshot.userdata(env));
            target.rigDirty = true;
            target.event("ApplyDescriptionFinished").fire(copyOf(env, snapshot));
            env.scheduler.resumeWith(a.L, humanoid == null ? new Object[]{model.userdata(env)} : new Object[0]);
            } catch (RuntimeException ex) { env.scheduler.resumeError(a.L, "Unable to apply humanoid description: " + ex.getMessage()); }
            finally { env.pins.remove(snapshot.userdata(env)); }
        }));
        } catch (java.util.concurrent.RejectedExecutionException ex) { st.pending--; env.pins.remove(snapshot.userdata(env)); snapshot.destroy(); throw a.fail("Too many pending avatar requests"); }
    }

    record Dressed(BuiltAvatar avatar, java.util.Map<Integer, String> templates) {}

    static Dressed dressed(RbxEnv env, JsonObject metadata, boolean r15) throws java.io.IOException {
        AvatarPipeline pipeline = new AvatarPipeline(new AvatarHttp(), new AvatarCache(env.assetGameDirectory), Inserts.key(env));
        return new Dressed(pipeline.buildDescription(0, metadata, r15), pipeline.clothingTemplates(metadata));
    }

    static Model build(RbxEnv env, Instance desc, boolean r15, Dressed built) {
        Model model = (Model)env.create("Model"); model.setName("Player");
        Humanoid humanoid = (Humanoid)env.create("Humanoid"); humanoid.setParent(model);
        humanoid.gen.put(StubApis.RIG_STATUS, Boolean.TRUE);
        env.create("Animator").setParent(humanoid);
        dress(env, model, desc, r15, built);
        return model;
    }

    static void clothing(RbxEnv env, Model model, java.util.Map<Integer, String> templates) {
        for (Instance child : new ArrayList<>(model.children)) if (child.isA("Shirt") || child.isA("Pants") || child.isA("ShirtGraphic")) child.destroy();
        wear(env, model, "Shirt", "Shirt", "ShirtTemplate", templates.get(11));
        wear(env, model, "Pants", "Pants", "PantsTemplate", templates.get(12));
        wear(env, model, "ShirtGraphic", "Shirt Graphic", "Graphic", templates.get(2));
    }

    private static void wear(RbxEnv env, Model model, String className, String name, String property, String template) {
        if (template == null) return;
        Instance item = env.create(className);
        item.setName(name);
        setProp(env, item, property, template);
        item.setParent(model);
    }

    static void wearing(RbxEnv env, Model model, Humanoid humanoid, String metadata, java.util.Map<Integer, String> templates) {
        clothing(env, model, templates);
        if (humanoid == null) return;
        Instance desc = fill(env, metadata);
        Instance old = APPLIED.put(humanoid, desc);
        if (old != null && old != desc) old.destroy();
        desc.setParent(humanoid);
    }

    static void dress(RbxEnv env, Model model, Instance desc, boolean r15, Dressed built) {
        for (Instance child : new ArrayList<>(model.children)) if (child.isA("Accessory") || child.isA("BodyColors")) child.destroy();
        Humanoid humanoid = (Humanoid)model.findFirstChild("Humanoid", false);
        if (model.characterPlayer == null || Players.customBody(model)) {
            BasePart oldRoot = CharacterJoints.part(model, "HumanoidRootPart");
            RbxCFrame origin = oldRoot == null ? RbxCFrame.IDENTITY : oldRoot.cframe;
            if (r15) {
                R15Rig.Layout layout = built.avatar().r15().layout();
                org.joml.Matrix4f[] rest = layout.pose(java.util.Map.of(), 0);
                BasePart[] parts = new BasePart[16];
                for (int i = 0; i < 16; i++) {
                    BasePart part = CharacterJoints.part(model, R15Rig.NAMES[i]); if (part == null) { part = (BasePart)env.create("Part"); part.setName(R15Rig.NAMES[i]); }
                    part.sx = layout.sizes[i][0]; part.sy = layout.sizes[i][1]; part.sz = layout.sizes[i][2];
                    part.cframe = origin.mul(i == 15 ? RbxCFrame.IDENTITY : frame(R15Rig.toCFrame(rest[i])));
                    part.transparency = i == 15 ? 1 : 0; part.canCollide = i != 15; part.setParent(model); part.changed("Size"); part.changed("CFrame"); parts[i] = part;
                    for (var attachment : layout.attachments[i].entrySet()) {
                        Instance att = part.findFirstChild(attachment.getKey(), false); if (att == null) { att = env.create("Attachment"); att.setName(attachment.getKey()); } setProp(env, att, "CFrame", frame(attachment.getValue()).toLua()); att.setParent(part);
                    }
                }
                for (int i = 0; i < 15; i++) CharacterJoints.joint(env, parts[i], R15Rig.JOINTS[i], parts[R15Rig.PARENT[i]], parts[i], frame(layout.c0[i]), frame(layout.c1[i]));
                model.primaryPart = parts[15]; humanoid.hipHeight = layout.hipHeight;
            } else {
                for (int i = 0; i < R6.length; i++) {
                    BasePart part = CharacterJoints.part(model, R6[i]); if (part == null) { part = (BasePart)env.create("Part"); part.setName(R6[i]); }
                    part.sx = R6_SIZE[i][0]; part.sy = R6_SIZE[i][1]; part.sz = R6_SIZE[i][2];
                    float[] offset = Players.LIMB_OFFSET[i]; part.cframe = origin.mul(new RbxCFrame(offset[0], offset[1], offset[2]));
                    part.transparency = i == 0 ? 1 : 0; part.canCollide = i != 0; part.setParent(model); part.changed("Size"); part.changed("CFrame");
                    if (i == 2) model.primaryPart = part;
                }
                CharacterJoints.create(env, model, false);
            }
        }
        clothing(env, model, built.templates());
        String[] colors = {"HeadColor", "TorsoColor", "LeftArmColor", "RightArmColor", "LeftLegColor", "RightLegColor"};
        Instance body = env.create("BodyColors");
        for (String name : colors) setProp(env, body, name + "3", color(desc, name).toLua());
        body.setParent(model);
        for (Instance child : model.children) if (child instanceof BasePart part) {
            String field = part.name.contains("Head") ? "HeadColor" : part.name.contains("Torso") ? "TorsoColor" : part.name.startsWith("Left") ? part.name.contains("Arm") || part.name.contains("Hand") ? "LeftArmColor" : "LeftLegColor" : "RightArmColor";
            if (part.name.startsWith("Right") && (part.name.contains("Leg") || part.name.contains("Foot"))) field = "RightLegColor";
            part.color = color(desc, field); part.changed("Color");
        }
        for (String field : new String[]{"HeightScale", "WidthScale", "DepthScale", "HeadScale", "BodyTypeScale", "ProportionScale"}) {
            String name = field.equals("HeadScale") || field.equals("BodyTypeScale") ? field : "Body" + field;
            Instance value = humanoid.findFirstChild(name, false);
            if (value == null) { value = env.create("NumberValue"); value.setName(name); value.setParent(humanoid); }
            setProp(env, value, "Value", TextChatServices.read(env, desc, field));
        }
        humanoid.rigDirty = true;
    }

    static RbxCFrame frame(float[] v) { return new RbxCFrame(v[0],v[1],v[2],v[3],v[4],v[5],v[6],v[7],v[8],v[9],v[10],v[11]); }

    static final String[] SLOT_NAMES = {"GraphicTShirt", "Shirt", "Pants", "Face", "Head", "Torso", "RightArm", "LeftArm", "LeftLeg", "RightLeg", "ClimbAnimation", "FallAnimation", "IdleAnimation", "JumpAnimation", "RunAnimation", "SwimAnimation", "WalkAnimation", "MoodAnimation"};
    static final int[] SLOT_TYPES = {2,11,12,18,79,27,28,29,30,31,48,50,51,52,53,54,55,78};
    static final String[] COLOR_NAMES = {"HeadColor", "TorsoColor", "RightArmColor", "LeftArmColor", "RightLegColor", "LeftLegColor"};
    static final String[] BODY_KEYS = {"headColorId", "torsoColorId", "rightArmColorId", "leftArmColorId", "rightLegColorId", "leftLegColorId"};
    static JsonObject metadata(Instance desc) {
        JsonObject json = new JsonObject(), colors = new JsonObject(), rgb = new JsonObject(), scales = new JsonObject();
        for (int i = 0; i < COLOR_NAMES.length; i++) {
            RbxColor3 color = color(desc, COLOR_NAMES[i]); colors.addProperty(BODY_KEYS[i], RbxBrickColor.nearest(color).number);
            rgb.addProperty(BODY_KEYS[i], (Math.round(color.r * 255) << 16) | (Math.round(color.g * 255) << 8) | Math.round(color.b * 255));
        }
        for (String field : new String[]{"Height", "Width", "Depth", "Head", "BodyType", "Proportion"}) scales.addProperty(Character.toLowerCase(field.charAt(0)) + field.substring(1), number(desc, field + "Scale", 1));
        json.add("bodyColors", colors); json.add("bodyColorsRgb", rgb); json.add("scales", scales);
        com.google.gson.JsonArray assets = new com.google.gson.JsonArray();
        for (int i = 0; i < SLOT_NAMES.length; i++) addAsset(assets, asset(desc, SLOT_NAMES[i]), SLOT_TYPES[i], null);
        int[] types = {8,41,42,43,44,45,46,47};
        for (int i = 0; i < ACCESSORIES.length; i++) for (String id : text(desc, ACCESSORIES[i]).split(",")) try { addAsset(assets, Long.parseLong(id.trim()), types[i], null); } catch (NumberFormatException ignored) {}
        JsonArray layered = JsonParser.parseString((String)desc.gen.getOrDefault("_Accessories", "[]")).getAsJsonArray();
        for (JsonElement element : layered) {
            JsonObject row = element.getAsJsonObject();
            String kind = row.get("AccessoryType").getAsString();
            int type = switch (kind) { case "TShirt" -> 64; case "Shirt" -> 65; case "Pants" -> 66; case "Jacket" -> 67; case "Sweater" -> 68; case "Shorts" -> 69; case "LeftShoe" -> 70; case "RightShoe" -> 71; case "DressSkirt" -> 72; case "Hair" -> 41; case "Face" -> 42; case "Neck" -> 43; case "Shoulder" -> 44; case "Front" -> 45; case "Back" -> 46; case "Waist" -> 47; default -> 8; };
            JsonObject meta = new JsonObject(); if (row.has("Order")) meta.add("order", row.get("Order")); if (row.has("Puffiness")) meta.add("puffiness", row.get("Puffiness"));
            addAsset(assets, row.get("AssetId").getAsLong(), type, meta);
        }
        if (assets.size() > 128) throw new IllegalArgumentException("Too many avatar assets");
        json.add("assets", assets); return json;
    }
    static void addAsset(JsonArray list, long id, int type, JsonObject meta) {
        if (id <= 0) return;
        JsonObject asset = new JsonObject(), kind = new JsonObject(); asset.addProperty("id", id); kind.addProperty("id", type); asset.add("assetType", kind); if (meta != null) asset.add("meta", meta); list.add(asset);
    }
    static double number(Instance desc, String name, double fallback) { Object value = TextChatServices.read(desc.env, desc, name); return value instanceof Double d ? d : fallback; }
    static int setAccessories(RbxEnv env, Instance desc, Args a) {
        if (!(a.required(1) instanceof LuaTable input)) throw a.fail("Unable to cast to Array");
        if (input.getn() > 128) throw a.fail("Too many accessories");
        JsonArray rows = new JsonArray();
        boolean includeRigid = a.bool(2, false);
        if (includeRigid) for (String field : ACCESSORIES) desc.gen.put(field, "");
        String[] rigidTypes = {"Hat", "Hair", "Face", "Neck", "Shoulder", "Front", "Back", "Waist"};
        for (int i = 1; i <= input.getn(); i++) {
            if (!(input.getnum(i) instanceof LuaTable row)) throw a.fail("Invalid accessory description");
            Object id = row.getstr("AssetId"); RbxEnumItem type = RbxEnumItem.from(row.getstr("AccessoryType"));
            if (!(id instanceof Double asset) || asset <= 0 || type == null || !type.enumName.equals("AccessoryType")) throw a.fail("Invalid accessory description");
            if (!Boolean.TRUE.equals(row.getstr("IsLayered"))) {
                if (!includeRigid) continue;
                for (int k = 0; k < rigidTypes.length; k++) if (rigidTypes[k].equals(type.name)) {
                    String have = text(desc, ACCESSORIES[k]);
                    desc.gen.put(ACCESSORIES[k], (have.isEmpty() ? "" : have + ",") + (long) (double) asset);
                }
                continue;
            }
            JsonObject object = new JsonObject(); object.addProperty("AssetId", asset); object.addProperty("AccessoryType", type.name);
            object.addProperty("IsLayered", true);
            if (row.getstr("Order") instanceof Double order) object.addProperty("Order", order);
            if (row.getstr("Puffiness") instanceof Double puff) object.addProperty("Puffiness", puff);
            rows.add(object);
        }
        desc.gen.put("_Accessories", rows.toString()); return 0;
    }
    static int getAccessories(RbxEnv env, Instance desc, Args a) {
        boolean includeRigid = a.bool(1, false);
        JsonArray rows = JsonParser.parseString((String)desc.gen.getOrDefault("_Accessories", "[]")).getAsJsonArray();
        LuaTable output = new LuaTable(a.L, 0, 0); a.push(output); int index = 0;
        for (JsonElement element : rows) {
            JsonObject entry = element.getAsJsonObject(); LuaTable row = new LuaTable(a.L, 0, 5); output.setnum(a.L, ++index, row);
            row.setstr(a.L, "AssetId", entry.get("AssetId").getAsDouble()); row.setstr(a.L, "AccessoryType", RbxEnumItem.get("AccessoryType", entry.get("AccessoryType").getAsString()).toLua());
            row.setstr(a.L, "IsLayered", entry.get("IsLayered").getAsBoolean());
            if (entry.has("Order")) row.setstr(a.L, "Order", entry.get("Order").getAsDouble()); if (entry.has("Puffiness")) row.setstr(a.L, "Puffiness", entry.get("Puffiness").getAsDouble());
        }
        if (includeRigid) {
            String[] types = {"Hat", "Hair", "Face", "Neck", "Shoulder", "Front", "Back", "Waist"};
            for (int i = 0; i < ACCESSORIES.length; i++) for (String id : text(desc, ACCESSORIES[i]).split(",")) try {
                long asset = Long.parseLong(id.trim()); if (asset <= 0) continue;
                LuaTable row = new LuaTable(a.L, 0, 6); output.setnum(a.L, ++index, row); row.setstr(a.L, "AssetId", (double)asset); row.setstr(a.L, "AccessoryType", RbxEnumItem.get("AccessoryType", types[i]).toLua()); row.setstr(a.L, "IsLayered", false); row.setstr(a.L, "Position", new LuaVector(0f, 0f, 0f)); row.setstr(a.L, "Rotation", new LuaVector(0f, 0f, 0f)); row.setstr(a.L, "Scale", new LuaVector(1f, 1f, 1f));
            } catch (NumberFormatException ignored) {}
        }
        return 1;
    }

    static Instance fill(RbxEnv env, String json) {
        Instance desc = env.create("HumanoidDescription");
        if (desc == null || json == null) return desc;
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            JsonObject avatar = root.has("bodyColors") ? root : root.has("outfit") && root.get("outfit").isJsonObject() ? root.getAsJsonObject("outfit") : root;
            if (avatar.has("bodyColors") && avatar.get("bodyColors").isJsonObject()) {
                JsonObject body = avatar.getAsJsonObject("bodyColors");
                paint(desc, "HeadColor", body, "headColorId");
                paint(desc, "TorsoColor", body, "torsoColorId");
                paint(desc, "LeftArmColor", body, "leftArmColorId");
                paint(desc, "RightArmColor", body, "rightArmColorId");
                paint(desc, "LeftLegColor", body, "leftLegColorId");
                paint(desc, "RightLegColor", body, "rightLegColorId");
            }
            if (avatar.has("bodyColorsRgb") && avatar.get("bodyColorsRgb").isJsonObject()) {
                JsonObject rgb = avatar.getAsJsonObject("bodyColorsRgb");
                for (int i = 0; i < COLOR_NAMES.length; i++) if (rgb.has(BODY_KEYS[i])) desc.gen.put(COLOR_NAMES[i], RbxColor3.fromRgbInt(rgb.get(BODY_KEYS[i]).getAsInt()));
            }
            if (avatar.has("scales") && avatar.get("scales").isJsonObject()) {
                JsonObject scales = avatar.getAsJsonObject("scales");
                scale(desc, "HeightScale", scales, "height");
                scale(desc, "WidthScale", scales, "width");
                scale(desc, "DepthScale", scales, "depth");
                scale(desc, "HeadScale", scales, "head");
                scale(desc, "ProportionScale", scales, "proportion");
                scale(desc, "BodyTypeScale", scales, "bodyType");
            }
            if (avatar.has("assets") && avatar.get("assets").isJsonArray()) {
                for (JsonElement row : avatar.getAsJsonArray("assets")) {
                    if (!row.isJsonObject()) continue;
                    JsonObject asset = row.getAsJsonObject();
                    long id = asset.has("id") ? asset.get("id").getAsLong() : asset.has("assetId") ? asset.get("assetId").getAsLong() : 0;
                    int type = 0;
                    if (asset.has("assetType") && asset.get("assetType").isJsonObject() && asset.getAsJsonObject("assetType").has("id"))
                        type = asset.getAsJsonObject("assetType").get("id").getAsInt();
                    switch (type) {
                        case 11 -> desc.gen.put("Shirt", (double) id);
                        case 12 -> desc.gen.put("Pants", (double) id);
                        case 2 -> desc.gen.put("GraphicTShirt", (double) id);
                        case 18 -> desc.gen.put("Face", (double) id);
                        case 17, 79 -> desc.gen.put("Head", (double) id);
                        case 8 -> append(desc, "HatAccessory", id);
                        case 41 -> append(desc, "HairAccessory", id);
                        case 42 -> append(desc, "FaceAccessory", id);
                        case 43 -> append(desc, "NeckAccessory", id);
                        case 44 -> append(desc, "ShouldersAccessory", id);
                        case 45 -> append(desc, "FrontAccessory", id);
                        case 46 -> append(desc, "BackAccessory", id);
                        case 47 -> append(desc, "WaistAccessory", id);
                        default -> {
                            for (int i = 0; i < SLOT_TYPES.length; i++) if (SLOT_TYPES[i] == type) desc.gen.put(SLOT_NAMES[i], (double)id);
                            if (type >= 64 && type <= 72) {
                                String kind = switch(type) { case 64 -> "TShirt"; case 65 -> "Shirt"; case 66 -> "Pants"; case 67 -> "Jacket"; case 68 -> "Sweater"; case 69 -> "Shorts"; case 70 -> "LeftShoe"; case 71 -> "RightShoe"; default -> "DressSkirt"; };
                                JsonArray rows = JsonParser.parseString((String)desc.gen.getOrDefault("_Accessories", "[]")).getAsJsonArray();
                                JsonObject meta = asset.has("meta") && asset.get("meta").isJsonObject() ? asset.getAsJsonObject("meta") : new JsonObject();
                                JsonObject rowData = new JsonObject(); rowData.addProperty("AssetId", id); rowData.addProperty("AccessoryType", kind); rowData.addProperty("IsLayered", true); rowData.addProperty("Order", meta.has("order") ? meta.get("order").getAsInt() : rows.size() + 1); if (meta.has("puffiness")) rowData.add("Puffiness", meta.get("puffiness")); rows.add(rowData); desc.gen.put("_Accessories", rows.toString());
                            }
                        }
                    }
                }
            }
        } catch (RuntimeException ignored) {}
        return desc;
    }

    static Instance fillOutfit(RbxEnv env, String json) {
        try { return fill(env, AvatarPipeline.outfitMetadata(JsonParser.parseString(json).getAsJsonObject()).toString()); }
        catch (RuntimeException ex) { return fill(env, json); }
    }

    static void paint(Instance desc, String prop, JsonObject body, String key) {
        if (!body.has(key) || body.get(key).isJsonNull()) return;
        desc.gen.put(prop, RbxBrickColor.byNumber(body.get(key).getAsInt()).color);
    }

    static void scale(Instance desc, String prop, JsonObject scales, String key) {
        if (!scales.has(key) || scales.get(key).isJsonNull()) return;
        desc.gen.put(prop, scales.get(key).getAsDouble());
    }

    static void append(Instance desc, String prop, long id) {
        String have = text(desc, prop);
        desc.gen.put(prop, have.isEmpty() ? Long.toString(id) : have + "," + id);
    }

    static int fetch(RbxEnv env, Args a, String url, java.util.function.Function<String, Object> ok) {
        if (a.L.lua_isyieldable() == 0) return a.pushInstance(fill(env, null));
        PlatformServices.State st = PlatformServices.state(env);
        st.pending++;
        var thread = a.L;
        PlatformServices.httpGet(url).whenComplete((body, error) -> env.post(() -> {
            st.pending--;
            if (env.closed) return;
            if (error != null) { env.scheduler.resumeError(a.L, "Unable to retrieve humanoid description"); return; }
            Object value = ok.apply(body);
            env.scheduler.resumeWith(thread, new Object[] {value instanceof Instance i ? i.userdata(env) : value});
        }));
        return thread.lua_yield(0);
    }

    static Instance copyOf(RbxEnv env, Instance desc) {
        if (desc == null) return env.create("HumanoidDescription");
        Instance copy = desc.cloneInstance();
        return copy == null ? env.create("HumanoidDescription") : copy;
    }

    static boolean r15(Object value) {
        RbxEnumItem item = RbxEnumItem.from(value); return item != null && "R15".equals(item.name);
    }

    static RbxColor3 color(Instance desc, String name) {
        Object value = desc == null ? null : TextChatServices.read(desc.env, desc, name);
        if (value instanceof RbxColor3 color) return color;
        RbxColor3 parsed = RbxColor3.from(value);
        return parsed == null ? new RbxColor3(0, 0, 0) : parsed;
    }

    static long asset(Instance desc, String name) {
        Object value = desc == null ? null : desc.gen.get(name);
        return value instanceof Double d ? d.longValue() : 0;
    }

    static String text(Instance desc, String name) {
        Object value = desc == null ? null : desc.gen.get(name);
        return value instanceof String s ? s : "";
    }

    static void setProp(RbxEnv env, Instance inst, String name, Object value) {
        Object member = inst.cls.member(name);
        if (member instanceof ClassDesc.Property property && property.setter != null) {
            try {
                Object converted = property.converter == null ? value : property.converter.convert(env, name, value);
                property.setter.set(env, inst, converted);
                return;
            } catch (RuntimeException ignored) {}
        }
        inst.gen.put(name, value);
    }
}
