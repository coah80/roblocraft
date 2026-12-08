package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.env.types.RbxFont;
import com.roblocraft.luau.env.types.RbxVector2;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

final class PlaceApis {
    private PlaceApis() {}

    private static final String[] PAD_ITEMS = {"ButtonStart","ButtonA","ButtonSelect","ButtonB","ButtonX","ButtonY","ButtonL1","ButtonR1","ButtonL2","ButtonR2","ButtonL3","ButtonUp","ButtonR3","ButtonLeft","DPadUp","DPadDown","DPadLeft","DPadRight","Thumbstick1","Thumbstick2","ButtonCenter","ButtonBack","ButtonDown","ButtonRight"};
    private static final Set<String> PAD_IMAGES = Set.of("ButtonX","ButtonY","ButtonA","ButtonB","ButtonR1","ButtonL1","ButtonR2","ButtonL2","ButtonR3","ButtonL3","ButtonStart","ButtonSelect","DPadLeft","DPadRight","DPadUp","DPadDown","Thumbstick1","Thumbstick2","ButtonCenter","ButtonBack","ButtonUp","ButtonDown","ButtonLeft","ButtonRight");
    private static final Map<String, String> KEY_STRINGS = new HashMap<>();
    private static final Map<String, Boolean> FLAGS = Map.of("UserAnimateScaleRun",true,"UserAnimationSpeedDampening",true,"UserEmoteToRunThresholdChange",true,"UserFixBubbleChatText",true,"UserNoUpdateOnLoop",true,"UserPlayEmoteByIdAnimTrackReturn2",true,"UserPreventOldBubbleChatOverlap",true,"UserShouldLocalizeGameChatBubble",true,"UserRoactBubbleChatBeta",false,"UserNoCameraClickToMove",true);
    private static final Set<String> NO_FLAG = Set.of("UserAdjustHumanoidRootPartToHipPosition","UserAllowDisableCustomAnims2","UserPreloadAnimations");
    static {
        KEY_STRINGS.put("Space", " ");
        for (char c = 'A'; c <= 'Z'; c++) KEY_STRINGS.put(String.valueOf(c), String.valueOf(c));
        String[] digits = {"Zero","One","Two","Three","Four","Five","Six","Seven","Eight","Nine"};
        for (int i = 0; i < 10; i++) KEY_STRINGS.put(digits[i], String.valueOf(i));
        String[] pairs = {"QuotedDouble","'","Hash","3","Dollar","4","Percent","5","Ampersand","7","Quote","'","LeftParenthesis","9","RightParenthesis","0","Asterisk","8","Plus","=","Comma",",","Minus","-","Period",".","Slash","/","Colon",";","Semicolon",";","LessThan",",","Equals","=","GreaterThan",".","Question","/","At","2","LeftBracket","[","BackSlash","\\","RightBracket","]","Caret","6","Underscore","-","Backquote","`","LeftCurly","[","Pipe","\\","RightCurly","]","Tilde","`","KeypadMinus","-","KeypadPlus","+","Print","*"};
        for (int i = 0; i < pairs.length; i += 2) KEY_STRINGS.put(pairs[i], pairs[i + 1]);
        for (String name : new String[] {"ButtonX","ButtonY","ButtonA","ButtonB","ButtonR1","ButtonL1","ButtonR2","ButtonL2","ButtonR3","ButtonL3","ButtonStart","ButtonSelect","DPadLeft","DPadRight","DPadUp","DPadDown","Thumbstick1","Thumbstick2"}) KEY_STRINGS.put(name, name);
    }

    private static void on(RbxEnv env, String cls, String name, ClassDesc.MethodBody body) {
        ClassDesc c = env.cls(cls);
        if (c != null) c.method(name, body);
    }

    static Object raw(RbxEnv e, Instance i, String name) {
        return i.cls.member(name) instanceof ClassDesc.Property p && p.getter != null ? p.getter.get(e, i) : null;
    }

    private static void set(RbxEnv e, Instance i, String name, Object value) {
        if (i.cls.member(name) instanceof ClassDesc.Property p) MetaFile.assign(e, i, p, value);
    }

    static final int[] ARIAL_ADVANCE = {278, 278, 355, 556, 556, 889, 667, 191, 333, 333, 389, 584, 278, 333, 278, 278, 556, 556, 556, 556, 556, 556, 556, 556, 556, 556, 278, 278, 584, 584, 584, 556, 1015, 667, 667, 722, 722, 667, 611, 778, 722, 278, 500, 667, 556, 833, 722, 778, 667, 778, 722, 667, 611, 722, 667, 944, 667, 667, 611, 278, 278, 278, 469, 556, 333, 556, 556, 500, 556, 556, 278, 556, 556, 222, 222, 500, 222, 833, 556, 556, 556, 556, 333, 500, 278, 556, 500, 722, 500, 500, 500, 334, 260, 334, 584};

    static double advanceOf(String text, double scale) {
        double out = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            out += (c >= 32 && c < 127 ? ARIAL_ADVANCE[c - 32] : 556) * scale;
        }
        return out;
    }

    static double[] estimate(String text, double size, Object font, double width) {
        String fontName = String.valueOf(LegacyChat.enumName(font));
        double scale = size * (fontName.startsWith("SourceSans") ? .81 : .897) / 1000;
        double widest = 0;
        int lines = 0;
        for (String paragraph : text.split("\n", -1)) {
            StringBuilder line = new StringBuilder();
            for (String word : paragraph.split(" ", -1)) {
                String next = line.length() == 0 ? word : line + " " + word;
                if (width > 0 && line.length() > 0 && advanceOf(next, scale) > width) {
                    widest = Math.max(widest, advanceOf(line.toString(), scale));
                    lines++;
                    line = new StringBuilder(word);
                } else line = new StringBuilder(next);
            }
            widest = Math.max(widest, advanceOf(line.toString(), scale));
            lines++;
        }
        return new double[] {Math.ceil(widest - 1e-6), lines * size};
    }

    static double[] measure(RbxEnv e, String text, double size, Object font, double width) {
        if (text.isEmpty()) return new double[] {0, size};
        if (!e.client) return null;
        GuiClasses.GuiInstance g = (GuiClasses.GuiInstance) e.create("TextLabel");
        set(e, g, "Text", text);
        set(e, g, "TextSize", size);
        if (RbxEnumItem.from(font) != null) set(e, g, "Font", font);
        else if (RbxFont.from(font) != null) set(e, g, "FontFace", font);
        boolean wrap = width > 0;
        set(e, g, "TextWrapped", wrap);
        g.absW = wrap ? width : 1e6;
        g.absH = 1e6;
        e.host.shapeGui(g);
        double[] out = {Math.ceil(g.textW), Math.ceil(g.textH)};
        g.destroy();
        return out[0] == 0 && out[1] == 0 && !text.isEmpty() ? null : out;
    }

    private static int direction(Instance s, Args a, boolean sun) {
        double theta = (((Lighting) s).hours - 12) / 24 * 2 * Math.PI, tilt = Math.toRadians(Visuals.number(s, "GeographicLatitude", 41.7333) - 23.5);
        double x = -Math.sin(theta) * Math.cos(tilt), y = Math.cos(theta) * Math.cos(tilt), z = Math.sin(tilt);
        a.L.lua_pushvector(sun ? (float) x : (float) -x, sun ? (float) y : (float) -y, (float) z);
        return 1;
    }

    static void register(RbxEnv env) {
        input(env);
        settings(env);
        run(env);
        text(env);
        world(env);
        humanoid(env);
    }

    private static void input(RbxEnv env) {
        on(env, "UserInputService", "GetLastInputType", (e, s, a) -> a.push(EnumBridge.item(e, "UserInputType", e.input.lastType)));
        on(env, "UserInputService", "GetStringForKeyCode", (e, s, a) -> a.push(e.client ? KEY_STRINGS.getOrDefault(EnvPhase2.code(a.get(1)), "") : EnvPhase2.code(a.get(1))));
        on(env, "HapticService", "GetMotor", (e, s, a) -> 0);
        on(env, "UserInputService", "GetImageForKeyCode", (e, s, a) -> {
            String key = EnvPhase2.code(a.get(1));
            return a.push(PAD_IMAGES.contains(key) ? "rbxasset://textures/ui/Controls/DefaultController/" + key + "@2x.png" : "");
        });
        on(env, "UserInputService", "GetGamepadState", (e, s, a) -> {
            String kind = EnvPhase2.code(a.get(1));
            a.L.lua_createtable(PAD_ITEMS.length, 0);
            for (int i = 0; i < PAD_ITEMS.length; i++) {
                InputObject o = (InputObject) e.create("InputObject");
                o.key = PAD_ITEMS[i];
                o.kind = kind;
                o.state = "End";
                a.L.pushvalueRaw(o.userdata(e));
                a.L.lua_rawseti(-2, i + 1);
            }
            return 1;
        });
        on(env, "UserInputService", "GetGamepadConnected", (e, s, a) -> {
            a.L.lua_pushboolean("Gamepad1".equals(EnvPhase2.code(a.get(1))) && e.view != null && e.view.gamepad());
            return 1;
        });
        on(env, "UserInputService", "GetConnectedGamepads", (e, s, a) -> {
            boolean pad = e.view != null && e.view.gamepad();
            a.L.lua_createtable(pad ? 1 : 0, 0);
            if (pad) { a.L.pushvalueRaw(RbxEnumItem.get("UserInputType", "Gamepad1").toLua()); a.L.lua_rawseti(-2, 1); }
            return 1;
        });
        on(env, "UserInputService", "GetNavigationGamepads", (e, s, a) -> {
            a.L.lua_createtable(8, 0);
            for (int i = 1; i <= 8; i++) { a.L.pushvalueRaw(RbxEnumItem.get("UserInputType", "Gamepad" + i).toLua()); a.L.lua_rawseti(-2, i); }
            return 1;
        });
        on(env, "InputObject", "IsModifierKeyDown", (e, s, a) -> {
            RbxEnumItem item = RbxEnumItem.from(a.get(1));
            String name = item == null ? "" : item.name.equals("Ctrl") ? "Control" : item.name;
            a.L.lua_pushboolean(Boolean.TRUE.equals(e.input.keys.get("Left" + name)) || Boolean.TRUE.equals(e.input.keys.get("Right" + name)));
            return 1;
        });
    }

    private static void settings(RbxEnv env) {
        on(env, "UserSettings", "IsUserFeatureEnabled", (e, s, a) -> {
            String name = a.string(1);
            if (NO_FLAG.contains(name) || !name.startsWith("User")) throw a.fail("Flag %s does not exist", name);
            a.L.lua_pushboolean(Boolean.TRUE.equals(FLAGS.get(name)));
            return 1;
        });
        on(env, "UserSettings", "Reset", (e, s, a) -> 0);
        on(env, "UserGameSettings", "GetCameraYInvertValue", (e, s, a) -> a.push(1.0));
    }

    private static void run(RbxEnv env) {
        on(env, "RunService", "BindToSimulation", (e, s, a) -> a.push(((RunService) s).simulation(a.get(2), (int) a.optNumber(3, 2000)).connect(a.required(1), false).userdata()));
        on(env, "RunService", "SetPredictionMode", (e, s, a) -> 0);
        on(env, "RunService", "GetPredictionStatus", (e, s, a) -> a.push(RbxEnumItem.get("PredictionStatus", e.client ? "None" : "Authoritative").toLua()));
        on(env, "Player", "Move", (e, s, a) -> {
            Humanoid h = ((Player) s).humanoid();
            return h == null ? 0 : ((ClassDesc.Method) e.cls("Humanoid").member("Move")).body.call(e, h, a);
        });
    }

    private static void text(RbxEnv env) {
        ClassDesc service = env.cls("TextService");
        if (service != null) service.yielding("GetTextBoundsAsync", (e, s, a) -> {
            Instance params = a.instance(1);
            String text = raw(e, params, "Text") instanceof String t ? t : "";
            double size = raw(e, params, "Size") instanceof Number n ? n.doubleValue() : 14;
            double width = raw(e, params, "Width") instanceof Number n ? n.doubleValue() : 0;
            double[] bounds = measure(e, text, size, raw(e, params, "Font"), width);
            if (bounds == null) bounds = estimate(text, size, null, 0);
            return a.push(new RbxVector2((float) bounds[0], (float) bounds[1]).toLua());
        });
    }

    private static void world(RbxEnv env) {
        on(env, "Workspace", "GetPhysicsThrottling", (e, s, a) -> a.push(100.0));
        on(env, "Workspace", "PGSIsEnabled", (e, s, a) -> a.push(true));
        on(env, "Model", "GetPersistentPlayers", (e, s, a) -> {
            a.L.lua_createtable(0, 0);
            return 1;
        });
        on(env, "Model", "AddPersistentPlayer", (e, s, a) -> {
            if (a.get(1) == null) throw a.fail("PersistentPerPlayer player not specified.");
            a.instance(1);
            return 0;
        });
        on(env, "Model", "RemovePersistentPlayer", (e, s, a) -> {
            if (a.get(1) != null) a.instance(1);
            return 0;
        });
        on(env, "Camera", "Interpolate", (e, s, a) -> {
            Camera cam = (Camera) s;
            if (!"Scriptable".equals(cam.cameraType)) throw a.fail("Attempted to use interpolation with a camera mode other than scriptable.");
            RbxCFrame to = RbxCFrame.from(a.required(1)), focus = RbxCFrame.from(a.required(2));
            double duration = a.number(3);
            if (to == null || focus == null) throw a.fail("Unable to cast %s to CoordinateFrame", RbxEnv.typeName(a.L, to == null ? a.get(1) : a.get(2)));
            e.addTimer(e.scheduler.gameTime() + Math.max(0, duration), () -> {
                cam.cframe = to;
                cam.focus = focus;
                cam.changed("CFrame");
                cam.changed("Focus");
                cam.event("InterpolationFinished").fire();
            });
            return 0;
        });
        on(env, "WorldRoot", "BulkMoveTo", (e, s, a) -> {
            a.need(2);
            if (!(a.required(1) instanceof LuaTable parts) || !(a.required(2) instanceof LuaTable frames)) throw a.fail("Unable to cast value to Objects");
            int count = parts.getn(), other = frames.getn();
            if (count != other) throw a.fail("Length of part list (%d) and length of CFrame list (%d) do not match.", count, other);
            RbxEnumItem mode = RbxEnumItem.from(a.get(3));
            boolean only = mode != null && mode.name.equals("FireCFrameChanged");
            ArrayList<BasePart> list = new ArrayList<>(count);
            ArrayList<RbxCFrame> targets = new ArrayList<>(count);
            for (int i = 1; i <= count; i++) {
                if (!(Instance.from(parts.getnum(i)) instanceof BasePart p)) throw a.fail("Unable to cast value to Objects");
                RbxCFrame c = RbxCFrame.from(frames.getnum(i));
                if (c == null) throw a.fail("Unable to cast value to CoordinateFrame");
                list.add(p);
                targets.add(c);
            }
            for (int i = 0; i < count; i++) {
                BasePart p = list.get(i);
                if (!ModelMethods.mover(e, p)) continue;
                p.cframeOnly = only;
                try { p.setCFrame(targets.get(i)); } finally { p.cframeOnly = false; }
            }
            return 0;
        });
        on(env, "InsertService", "Insert", (e, s, a) -> { a.instance(1).setParent(e.workspace()); return 0; });
        on(env, "Lighting", "GetMoonPhase", (e, s, a) -> a.push(.75));
        clamp(env, "Atmosphere", "Density", 0, 1);
        clamp(env, "Atmosphere", "Offset", 0, 1);
        clamp(env, "Atmosphere", "Glare", 0, 10);
        clamp(env, "Atmosphere", "Haze", 0, 10);
        clamp(env, "Lighting", "EnvironmentDiffuseScale", 0, 1);
        clamp(env, "Lighting", "EnvironmentSpecularScale", 0, 1);
        on(env, "Lighting", "GetSunDirection", (e, s, a) -> direction(s, a, true));
        on(env, "Lighting", "GetMoonDirection", (e, s, a) -> direction(s, a, false));
        ClassDesc.MethodBody render = (e, s, a) -> a.push(raw(e, s, "CFrame"));
        on(env, "BasePart", "GetRenderCFrame", render);
        on(env, "Camera", "GetRenderCFrame", render);
    }

    private static void clamp(RbxEnv env, String cls, String prop, double lo, double hi) {
        ClassDesc c = env.cls(cls);
        if (c == null || !(c.member(prop) instanceof ClassDesc.Property p)) return;
        ClassDesc.Property q = new ClassDesc.Property(p.name, p.type, p.getter, p.setter, (e, pr, v) -> {
            Object o = p.converter == null ? v : p.converter.convert(e, pr, v);
            return o instanceof Double d ? (Object) Math.clamp(d, lo, hi) : o;
        }, p.scriptable, p.replicatesChanged);
        c.members.put(prop, q);
    }

    private static void humanoid(RbxEnv env) {
        on(env, "Humanoid", "GetLimb", (e, s, a) -> {
            a.need(1);
            Instance p = a.instance(1);
            String limb = p.parent != s.parent || s.parent == null ? "Unknown" : switch (p.name()) {
                case "Head" -> "Head";
                case "Torso", "UpperTorso", "LowerTorso" -> "Torso";
                case "Left Arm", "LeftUpperArm", "LeftLowerArm", "LeftHand" -> "LeftArm";
                case "Right Arm", "RightUpperArm", "RightLowerArm", "RightHand" -> "RightArm";
                case "Left Leg", "LeftUpperLeg", "LeftLowerLeg", "LeftFoot" -> "LeftLeg";
                case "Right Leg", "RightUpperLeg", "RightLowerLeg", "RightFoot" -> "RightLeg";
                default -> "Unknown";
            };
            return a.push(RbxEnumItem.get("Limb", limb).toLua());
        });
        on(env, "Humanoid", "GetBodyPartR15", (e, s, a) -> {
            a.need(1);
            Instance p = a.instance(1);
            RbxEnumItem item = p.parent != s.parent || s.parent == null ? null : com.roblocraft.luau.env.types.RbxEnum.get("BodyPartR15").item(p.name().equals("HumanoidRootPart") ? "RootPart" : p.name());
            return a.push((item == null ? RbxEnumItem.get("BodyPartR15", "Unknown") : item).toLua());
        });
        on(env, "Humanoid", "BuildRigFromAttachments", (e, s, a) -> {
            Instance model = s.parent();
            if (model == null || !(model.findFirstChild("HumanoidRootPart", false) instanceof BasePart root)) throw a.fail("Humanoid has no HumanoidRootPart.");
            java.util.ArrayDeque<BasePart> queue = new java.util.ArrayDeque<>();
            java.util.HashSet<BasePart> seen = new java.util.HashSet<>();
            queue.add(root);
            seen.add(root);
            while (!queue.isEmpty()) {
                BasePart part = queue.poll();
                for (Instance att : new ArrayList<>(part.children())) {
                    if (!att.isA("Attachment") || !att.name().endsWith("RigAttachment")) continue;
                    String joint = att.name().substring(0, att.name().length() - "RigAttachment".length());
                    for (Instance other : new ArrayList<>(model.children())) {
                        if (!(other instanceof BasePart child) || seen.contains(child)) continue;
                        Instance match = child.findFirstChild(att.name(), false);
                        if (match == null || !match.isA("Attachment")) continue;
                        Instance old = child.findFirstChild(joint, false);
                        if (old != null && old.isA("Motor6D")) old.destroy();
                        Instance motor = e.create("Motor6D");
                        motor.setName(joint);
                        set(e, motor, "Part0", part.userdata(e));
                        set(e, motor, "Part1", child.userdata(e));
                        set(e, motor, "C0", raw(e, att, "CFrame"));
                        set(e, motor, "C1", raw(e, match, "CFrame"));
                        motor.setParent(child);
                        seen.add(child);
                        queue.add(child);
                    }
                }
            }
            ((Humanoid) s).rigDirty = true;
            return 0;
        });
        on(env, "Humanoid", "GetAccessories", (e, s, a) -> {
            ArrayList<Instance> out = new ArrayList<>();
            if (s.parent() != null) for (Instance c : s.parent().children()) if (c.isA("Accoutrement")) out.add(c);
            return Classes.pushList(e, a, out);
        });
        on(env, "Humanoid", "AddAccessory", (e, s, a) -> {
            a.need(1);
            Instance model = s.parent();
            if (model == null) return 0;
            a.instance(1).setParent(model);
            NpcClasses.ensureAccessories(e, model);
            return 0;
        });
        on(env, "Humanoid", "RemoveAccessories", (e, s, a) -> {
            if (s.parent() != null) for (Instance c : new ArrayList<>(s.parent().children())) if (c.isA("Accoutrement")) c.destroy();
            return 0;
        });
        on(env, "Humanoid", "GetMoveVelocity", (e, s, a) -> {
            Humanoid h = (Humanoid) s;
            float k = (float) h.walkSpeed;
            return a.push(new LuaVector(h.moveDirection.x * k, h.moveDirection.y * k, h.moveDirection.z * k));
        });
        ClassDesc.MethodBody track = (e, s, a) -> {
            String id = a.string(1);
            FxInstance f = s.isA("Animator") ? (FxInstance) s : FxClasses.animator(s);
            for (FxInstance t : f.tracks) if ((t.playing || t.stopping) && t.animation != null && id.equals(t.animation.value("AnimationId"))) return a.pushInstance(t);
            return a.pushInstance(null);
        };
        on(env, "Animator", "GetTrackByAnimationId", track);
        on(env, "AnimationController", "GetTrackByAnimationId", track);
    }
}
