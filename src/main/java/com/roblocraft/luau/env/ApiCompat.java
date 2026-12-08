package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class ApiCompat {
    private ApiCompat() {}

    record ApiProperty(String type, boolean write, boolean norep, String def) {}

    record ApiClass(String name, String superclass, boolean creatable, boolean service, Map<String, ApiProperty> props) {}

    static final Map<String, String> DEFAULTS = Map.ofEntries(
        Map.entry("Sky.SkyboxBackContent", "rbxasset://textures/sky/sky512_bk.tex"),
        Map.entry("Sky.SkyboxDownContent", "rbxasset://textures/sky/sky512_dn.tex"),
        Map.entry("Sky.SkyboxFrontContent", "rbxasset://textures/sky/sky512_ft.tex"),
        Map.entry("Sky.SkyboxLeftContent", "rbxasset://textures/sky/sky512_lf.tex"),
        Map.entry("Sky.SkyboxRightContent", "rbxasset://textures/sky/sky512_rt.tex"),
        Map.entry("Sky.SkyboxUpContent", "rbxasset://textures/sky/sky512_up.tex"),
        Map.entry("Sky.SunTextureContent", "rbxasset://sky/sun.jpg"),
        Map.entry("Sky.MoonTextureContent", "rbxasset://sky/moon.jpg"),
        Map.entry("TriangleMeshPart.MeshSize", "1, 1, 1"),
        Map.entry("TriangleMeshPart.CollisionFidelity", "Box"),
        Map.entry("ImageHandleAdornment.ImageContent", "rbxasset://textures/SurfacesDefault.png"),
        Map.entry("ImageHandleAdornment.Color3", "0.94902, 0.952941, 0.952941"),
        Map.entry("TextChannelWindow.FontFace", "@font:BuilderSansMedium"),
        Map.entry("InputActionLabel.FontFace", "@font:Legacy"),
        Map.entry("BubbleChatMessageProperties.FontFace", "@font:GothamMedium"),
        Map.entry("KeyframeSequence.Loop", "true"),
        Map.entry("AnimationClip.Loop", "true"),
        Map.entry("AnimationClip.Priority", "Action"),
        Map.entry("CurveAnimation.Loop", "true"),
        Map.entry("CurveAnimation.Priority", "Action"),
        Map.entry("AnimationGraphDefinition.Loop", "true"),
        Map.entry("AnimationGraphDefinition.Priority", "Action"),
        Map.entry("ReflectionMetadataItem.Browsable", "true"),
        Map.entry("ReflectionMetadataItem.PropertyOrder", "5000"),
        Map.entry("Skin.SkinColor", "@brick:Cool yellow"),
        Map.entry("Feature.InOut", "Center"),
        Map.entry("Feature.LeftRight", "Center"),
        Map.entry("Feature.TopBottom", "Center"),
        Map.entry("UIDragDetector.SelectionModeDragSpeed", "0, 300, 0, 300"),
        Map.entry("WrapTextureTransfer.UVMinBound", "@vec2:INF, INF"),
        Map.entry("WrapTextureTransfer.UVMaxBound", "@vec2:-INF, -INF"),
        Map.entry("DoubleConstrainedValue.Value", "0"),
        Map.entry("IntConstrainedValue.Value", "0"),
        Map.entry("RayValue.Value", "@ray"),
        Map.entry("CharacterMesh.MeshId", "@int:0"),        Map.entry("CharacterMesh.BaseTextureId", "@int:0"),
        Map.entry("CharacterMesh.OverlayTextureId", "@int:0"),
        Map.entry("GuiObject.TileSize", "1, 0, 1, 0"),
        Map.entry("UIGridLayout.AbsoluteCellSize", "100, 100"),
        Map.entry("AudioDeviceInput.Active", "false"),
        Map.entry("AudioEmitter.SimulationFidelity", "Automatic"),
        Map.entry("AudioListener.SimulationFidelity", "Automatic"),
        Map.entry("PostEffect.Enabled", "true"),
        Map.entry("SoundEffect.Enabled", "true"),
        Map.entry("VectorForce.Force", "1000, 0, 0"),
        Map.entry("LineForce.Magnitude", "1000"),
        Map.entry("LinearVelocity.LineDirection", "1, 0, 0"),
        Map.entry("LinearVelocity.LineVelocity", "-0"),
        Map.entry("AngularVelocity.MaxTorque", "0"),
        Map.entry("AlignPosition.MaxForce", "10000"),
        Map.entry("AlignPosition.Mode", "TwoAttachment"),
        Map.entry("ScrollingFrame.TopImageContent", "rbxasset://textures/ui/Scroll/scroll-top.png"),
        Map.entry("ScrollingFrame.MidImageContent", "rbxasset://textures/ui/Scroll/scroll-middle.png"),
        Map.entry("ScrollingFrame.BottomImageContent", "rbxasset://textures/ui/Scroll/scroll-bottom.png"),
        Map.entry("ParticleEmitter.TextureContent", "rbxasset://textures/particles/sparkles_main.dds"),
        Map.entry("ParticleEmitter2D.TextureContent", "rbxasset://textures/particles/sparkles_main.dds"),
        Map.entry("Debris.MaxItems", "1000"),
        Map.entry("Lighting.LightingStyle", "Soft"),
        Map.entry("Lighting.PrioritizeLightingQuality", "false"),
        Map.entry("Players.PreferredPlayers", "1"),
        Map.entry("Selection.SelectionThickness", "0.02"),
        Map.entry("SoundService.RespectFilteringEnabled", "false"),
        Map.entry("StarterGui.ScreenOrientation", "LandscapeSensor"),
        Map.entry("StarterGui.ShowDevelopmentGui", "true"),
        Map.entry("Stats.MemoryTrackingEnabled", "true"),
        Map.entry("Workspace.AirDensity", "0.0012"),
        Map.entry("Workspace.FallHeightEnabled", "true"),
        Map.entry("Workspace.FilteringEnabled", "true"),
        Map.entry("GuiService.AutoSelectGuiEnabled", "true"),
        Map.entry("GuiService.CoreGuiNavigationEnabled", "true"),
        Map.entry("GuiService.GuiNavigationEnabled", "true"),
        Map.entry("GuiService.TouchControlsEnabled", "true"),
        Map.entry("GuiService.IsWindows", "true"),
        Map.entry("Camera.OrthographicSize", "35"),
        Map.entry("AlignOrientation.MaxTorque", "10000"),
        Map.entry("AlignOrientation.Mode", "TwoAttachment"));

    private static final Map<String, String> CONTENT_TWINS = Map.ofEntries(
        Map.entry("Sky.SkyboxBackContent", "SkyboxBk"),
        Map.entry("Sky.SkyboxDownContent", "SkyboxDn"),
        Map.entry("Sky.SkyboxFrontContent", "SkyboxFt"),
        Map.entry("Sky.SkyboxLeftContent", "SkyboxLf"),
        Map.entry("Sky.SkyboxRightContent", "SkyboxRt"),
        Map.entry("Sky.SkyboxUpContent", "SkyboxUp"),
        Map.entry("Sky.SunTextureContent", "SunTextureId"),
        Map.entry("Sky.MoonTextureContent", "MoonTextureId"),
        Map.entry("Sound.AudioContent", "SoundId"),
        Map.entry("AudioPlayer.AudioContent", "AssetId"));

    static String override(String cls, String prop) {
        return DEFAULTS.get(cls + "." + prop);
    }

    static void register(RbxEnv env) {
        List<String> lines = read();
        List<String> props = new ArrayList<>(), funcs = new ArrayList<>(), events = new ArrayList<>(), callbacks = new ArrayList<>(), aliases = new ArrayList<>();
        List<String[]> classRows = new ArrayList<>();
        for (String line : lines) {
            String[] f = line.split("\t", -1);
            switch (f[0]) {
                case "C" -> classRows.add(f);
                case "P" -> props.add(line);
                case "F" -> funcs.add(line);
                case "E" -> events.add(line);
                case "K" -> callbacks.add(line);
                case "A" -> aliases.add(line);
            }
        }
        for (int pass = 0; ; pass++) {
            int before = env.classes.size();
            for (String[] f : classRows) {
                String name = f[1];
                if (env.classes.containsKey(name)) continue;
                String superName = f[2];
                ClassDesc sup = superName.equals("-") ? null : env.cls(superName);
                if (!superName.equals("-") && sup == null) continue;
                boolean creatable = f.length > 3 && f[3].contains("c");
                boolean service = f.length > 3 && f[3].contains("s");
                env.register(new ClassDesc(name, sup, creatable, service, factory(name, sup, service)));
            }
            if (env.classes.size() == before || pass > 200) break;
        }
        java.util.HashMap<String, String> parents = new java.util.HashMap<>();
        for (String[] f : classRows) parents.put(f[1], f[2]);
        for (String[] f : classRows) {
            ClassDesc c = env.cls(f[1]);
            if (c == null) continue;
            for (String a = f[2]; a != null && !a.equals("-"); a = parents.get(a)) c.alsoIs(a);
        }
        if (env.cls("ShirtGraphic") != null) env.cls("ShirtGraphic").notIs("Clothing");
        if (env.cls("Rotate") != null) env.cls("Rotate").notIs("DynamicRotate");
        List<String[]> contents = new ArrayList<>();
        for (String line : props) {
            String[] f = line.split("\t", -1);
            ClassDesc c = env.cls(f[1]);
            if (c == null) continue;
            Object existing = c.member(f[2]);
            if (existing instanceof ClassDesc.Property p && p.converter != null && f[3].equals("DataType:ContentId") && (p.type.equals("string") || p.type.equals("ContentId")))
                c.members.put(f[2], new ClassDesc.Property(p.name, p.type, p.getter, p.setter, Conv.contentId(f[2], p.converter), p.scriptable, p.replicatesChanged));
            if (existing != null) continue;
            boolean write = f[4].contains("w");
            boolean norep = f[4].contains("n");
            property(env, c, f[2], f[3], f.length > 5 ? unquote(f[5]) : null, write, norep);
            if (f[3].equals("DataType:Content")) contents.add(f);
        }
        for (String[] f : contents) linkContent(env.cls(f[1]), f[2]);
        for (String line : funcs) {
            String[] f = line.split("\t", -1);
            ClassDesc c = env.cls(f[1]);
            if (c == null || c.member(f[2]) != null) continue;
            c.method(f[2], new StubBody(stub(env, f[2], f[3])));
        }
        for (String line : events) {
            String[] f = line.split("\t", -1);
            ClassDesc c = env.cls(f[1]);
            if (c == null || c.member(f[2]) != null) continue;
            c.event(f[2], s -> s.event(f[2]));
        }
        for (String line : callbacks) {
            String[] f = line.split("\t", -1);
            ClassDesc c = env.cls(f[1]);
            if (c == null || c.member(f[2]) != null) continue;
            c.members.put(f[2], new ClassDesc.Property(f[2], "Function", (e, s) -> {
                throw e.error("%s is a callback member of %s; you can only set the callback value, get is not available", f[2], f[1]);
            }, (e, s, v) -> {
                s.gen.put(f[2], v);
            }, (e, p, v) -> v instanceof com.roblocraft.luau.vm.Closure ? v : null, true, false));
        }
        for (String line : aliases) {
            String[] f = line.split("\t", -1);
            ClassDesc c = env.cls(f[1]);
            if (c == null || c.member(f[2]) != null) continue;
            c.alias(f[2], f[3]);
        }
        lateDefaults(env);
    }

    static ClassDesc.Property contentTwin(ClassDesc c, String name) {
        String base = name.endsWith("Content") ? name.substring(0, name.length() - "Content".length()) : name;
        for (String twin : new String[] {CONTENT_TWINS.get(c.name + "." + name), base, base + "Id", base + "ID"})
            if (twin != null && c.member(twin) instanceof ClassDesc.Property p && p.getter != null && (p.type.equals("string") || p.type.equals("ContentId"))) return p;
        return null;
    }

    private static void linkContent(ClassDesc c, String name) {
        if (!(c.member(name) instanceof ClassDesc.Property own)) return;
        ClassDesc.Property twin = contentTwin(c, name);
        if (twin == null) return;
        c.members.put(name, new ClassDesc.Property(name, own.type, (e, s) -> {
            Object text = twin.getter.get(e, s);
            return text instanceof String uri && !uri.isEmpty() ? new RbxContent(RbxEnumItem.get("ContentSourceType", "Uri"), uri, null).toLua() : own.getter.get(e, s);
        }, own.setter == null ? null : (e, s, v) -> {
            own.setter.set(e, s, v);
            if (twin.setter != null) twin.setter.set(e, s, v instanceof RbxContent content && content.uri != null ? content.uri : "");
        }, own.converter, own.scriptable, own.replicatesChanged));
    }

    private record StubBody(ClassDesc.MethodBody body) implements ClassDesc.MethodBody {
        @Override
        public int call(RbxEnv env, Instance self, Args args) {
            return body.call(env, self, args);
        }
    }

    static void bridgeAsync(RbxEnv env) {
        for (ClassDesc c : env.classes.values()) {
            for (var row : new ArrayList<>(c.ownMembers().entrySet())) {
                if (!(row.getValue() instanceof ClassDesc.Method stub) || !(stub.body instanceof StubBody)) continue;
                String name = row.getKey(), other = name.endsWith("Async") ? name.substring(0, name.length() - "Async".length()) : name + "Async";
                if (c.member(other) instanceof ClassDesc.Method real && !(real.body instanceof StubBody)) c.members.put(name, new ClassDesc.Method(name, real.body, real.yields));
            }
        }
    }

    static void lateDefaults(RbxEnv env) {
        NpcClasses.registerWrap(env);
        for (String name : new String[] {"AudioEmitter", "AudioListener"}) {
            ClassDesc c = env.cls(name);
            if (c != null) property(env, c, "SimulationFidelity", "Enum:AudioSimulationFidelity", "Automatic", true, false);
        }
        ClassDesc ih = env.cls("ImageHandleAdornment");
        if (ih != null) property(env, ih, "Color3", "DataType:Color3", "0.94902, 0.952941, 0.952941", true, false);
    }

    static java.util.function.Function<RbxEnv, Instance> factory(String name, ClassDesc sup, boolean service) {
        if (service) return e -> new ServiceInstance(e, e.cls(name));
        if (sup == null || !sup.isA("Instance")) return null;
        if (sup.isA("Pages")) return e -> new DataStores.PageInst(e, e.cls(name), List.of(), 0, 100, (a, item) -> a.push(item));
        if (sup.isA("GuiBase") || sup.isA("UIBase") || sup.isA("BasePlayerGui")) return e -> new GuiClasses.GuiInstance(e, e.cls(name));
        if (sup.isA("BackpackItem")) return e -> new Tool(e, e.cls(name));
        if (sup.isA("PartOperation") || name.equals("PartOperation")) return e -> new CsgPart(e, e.cls(name));
        if (sup.isA("BasePart")) return e -> new BasePart(e, e.cls(name));
        if (Visuals.visual(name, sup)) return e -> new Visuals.Node(e, e.cls(name));
        if (sup.isA("Model")) return e -> new Model(e, e.cls(name));
        if (sup.isA("LuaSourceContainer")) return e -> new Script(e, e.cls(name));
        if (sup.isA("Camera")) return e -> new Camera(e, e.cls(name));
        if (sup.isA("ValueBase")) return e -> new ValueInstance(e, e.cls(name), valueDefault(name));
        if (sup.isA("Attachment") || sup.isA("Light") || sup.isA("ParticleEmitter") || sup.isA("Fire") || sup.isA("Smoke") || sup.isA("Sparkles")
            || sup.isA("Decal") || sup.isA("Texture") || sup.isA("Sound") || sup.isA("SoundGroup") || sup.isA("Animation") || sup.isA("Animator")
            || sup.isA("AnimationController") || sup.isA("AnimationTrack")) return e -> new FxInstance(e, e.cls(name));
        return e -> new Folder(e, e.cls(name));
    }

    static void property(RbxEnv env, ClassDesc c, String name, String type, String def, boolean write, boolean norep) {
        String ov = override(c.name, name);
        if (ov != null) def = ov;
        Object dv = defaultValue(env, type, def);
        String tn = type.substring(type.indexOf(':') + 1);
        boolean single = tn.equals("float");
        boolean isValueProp = "Value".equals(name);
        Object cachedDefault = dv instanceof Instance ? null : luaValue(single ? single(dv) : dv);
        c.members.put(name, new ClassDesc.Property(name, tn, (e, s) -> {
            if (isValueProp && s instanceof ValueInstance vi) {
                Object v = vi.value;
                return v instanceof Instance i ? i.userdata(e) : luaValue(v);
            }
            Object v = s.gen.isEmpty() ? null : s.gen.get(name);
            if (v == null) return dv instanceof Instance i ? i.userdata(e) : cachedDefault;
            return v instanceof Instance i ? i.userdata(e) : luaValue(single ? single(v) : v);
        }, write ? (e, s, v) -> {
            if (s instanceof ValueInstance vi && "Value".equals(name)) {
                vi.setValue(v);
                return;
            }
            s.gen.put(name, v);
            s.changed(name);
            if(s instanceof CsgPart part && name.equals("CollisionFidelity"))e.host.partChanged(part,name);
            if(s instanceof BasePart part && name.equals("Style"))e.host.partChanged(part,name);
        } : null, write ? conv(type) : null, true, !norep));
    }

    static ClassDesc.MethodBody stub(RbxEnv env, String name, String ret) {
        if (ret.equals("DataType:RBXScriptSignal")) return (e, s, a) -> a.push(s.event(name).userdata());
        if (ret.equals("DataType:Variant") || ret.equals("DataType:Function")) return (e, s, a) -> {
            a.L.lua_pushnil();
            return 1;
        };
        if (ret.equals("DataType:Tuple")) return (e, s, a) -> 0;
        if (ret.equals("Group:Array") || ret.equals("Group:Dictionary") || ret.equals("Group:Map")) return (e, s, a) -> a.push(new com.roblocraft.luau.vm.LuaTable(a.L, 0, 0));
        if (ret.equals("Group:Tuple")) return (e, s, a) -> 0;
        if (ret.startsWith("Class:")) {
            ClassDesc pages = env.cls(ret.substring(6));
            if (pages != null && pages.isA("Pages")) return (e, s, a) -> a.pushInstance(new DataStores.PageInst(e, pages, List.of(), 0, 100, (args, item) -> args.push(item)));
        }
        Object out = switch (category(ret)) {
            case "void" -> null;
            case "Group" -> {
                yield null;
            }
            case "Class" -> {
                String tn = ret.substring(6);
                Instance i = env.create(tn);
                if (i == null) {
                    ClassDesc cd = env.cls(tn);
                    if (cd != null && cd.factory != null) i = cd.factory.apply(env);
                }
                yield i == null ? null : i.userdata(env);
            }
            case "Enum" -> luaValue(enumDefault(ret.substring(5), null));
            case "Primitive" -> switch (ret.substring(10)) {
                case "bool" -> Boolean.FALSE;
                case "string" -> "";
                case "float", "double", "int", "int64" -> 0.0;
                default -> null;
            };
            case "DataType" -> switch (ret.substring(9)) {
                case "RBXScriptConnection", "SharedTable" -> stubTable(env);
                case "Vector3" -> new LuaVector(0f, 0f, 0f);
                case "Vector2" -> RbxVector2.ZERO.toLua();
                case "Vector3int16" -> RbxTypes.vector16Value(0, 0, 0);
                case "Vector2int16" -> RbxTypes.vector2int16Value(0, 0);
                case "CFrame" -> RbxCFrame.IDENTITY.toLua();
                case "Color3" -> new RbxColor3(0f, 0f, 0f).toLua();
                case "BrickColor" -> RbxBrickColor.byNumber(RbxBrickColor.DEFAULT_NUMBER).toLua();
                case "Rect" -> new RbxRect(0f, 0f, 0f, 0f).toLua();
                case "NumberRange" -> new RbxNumberRange(0f, 0f).toLua();
                case "Region3" -> new RbxRegion3(new LuaVector(0f, 0f, 0f), new LuaVector(0f, 0f, 0f)).toLua();
                case "Region3int16" -> RbxTypes.region16Value(0, 0, 0, 0, 0, 0);
                case "UDim" -> new RbxUDim(0f, 0).toLua();
                case "UDim2" -> RbxUDim2.ZERO.toLua();
                case "Font" -> new RbxFont("rbxasset://fonts/families/SourceSansPro.json", 400, 0).toLua();
                case "Content" -> new RbxContent(RbxEnumItem.get("ContentSourceType", "None"), null, null).toLua();
                case "ContentId" -> "";
                case "PhysicalProperties" -> null;
                case "Faces" -> RbxTypes.facesValue(0);
                case "Axes" -> RbxTypes.axesValue(0);
                default -> null;
            };
            default -> null;
        };
        return (e, s, a) -> {
            if (out == null) return 0;
            a.L.pushvalueRaw(out);
            return 1;
        };
    }

    static String unquote(String s) {
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1);
        return s.replace("\\\\", "\u0001").replace("\\\"", "\"").replace("\u0001", "\\");
    }

    static String category(String type) {
        int i = type.indexOf(':');
        return i < 0 ? "void" : type.substring(0, i);
    }

    static LuaTable stubTable(RbxEnv env) {
        LuaState L = env.L;
        LuaTable t = new LuaTable(L, 0, 0);
        L.lua_pushcfunction(l -> {
            l.pushvalueRaw(t);
            return 1;
        }, "new");
        Object fn = L.luaA_toobject(-1);
        L.lua_pop(1);
        t.set(L, "new", fn);
        env.pins.add(t);
        return t;
    }

    static ClassDesc.Converter conv(String type) {
        String cat = category(type);
        return switch (cat) {
            case "Primitive" -> primitiveConv(type.substring(type.indexOf(':') + 1));
            case "Enum" -> enumConv(type.substring(type.indexOf(':') + 1));
            case "Class" -> classConv(type.substring(type.indexOf(':') + 1));
            case "DataType" -> datatypeConv(type.substring(type.indexOf(':') + 1));
            case "Group" -> (e, p, v) -> v;
            default -> (e, p, v) -> v;
        };
    }

    static ClassDesc.Converter primitiveConv(String tn) {
        return switch (tn) {
            case "bool" -> Conv.BOOL;
            case "string" -> Conv.STRING;
            case "float", "double" -> Conv.NUMBER;
            case "int", "int64" -> Conv.INT64;
            case "void", "null" -> (e, p, v) -> null;
            default -> Conv.NUMBER;
        };
    }

    static ClassDesc.Converter enumConv(String tn) {
        return (e, p, v) -> {
            RbxEnum en = RbxEnum.get(tn);
            RbxEnumItem it = en == null ? null : RbxEnumItem.resolve(en, v);
            if (it == null) throw Conv.bad(e, p, tn, v);
            return it;
        };
    }

    static ClassDesc.Converter classConv(String tn) {
        return Conv.instance(tn);
    }

    static ClassDesc.Converter datatypeConv(String tn) {
        return switch (tn) {
            case "Vector3" -> Conv.VECTOR3;
            case "Vector2" -> (e, p, v) -> {
                RbxVector2 x = RbxVector2.from(v);
                if (x == null) throw Conv.bad(e, p, "Vector2", v);
                return x;
            };
            case "CFrame" -> PartClasses.CFRAME;
            case "Color3" -> PartClasses.COLOR3;
            case "BrickColor" -> PartClasses.BRICKCOLOR;
            case "UDim" -> (e, p, v) -> {
                RbxUDim x = RbxTypes.from(v, RbxUDim.class);
                if (x == null) throw Conv.bad(e, p, "UDim", v);
                return x;
            };
            case "UDim2" -> (e, p, v) -> {
                RbxUDim2 x = RbxTypes.from(v, RbxUDim2.class);
                if (x == null) throw Conv.bad(e, p, "UDim2", v);
                return x;
            };
            case "Rect" -> (e, p, v) -> {
                RbxRect x = RbxTypes.from(v, RbxRect.class);
                if (x == null) throw Conv.bad(e, p, "Rect", v);
                return x;
            };
            case "NumberRange" -> (e, p, v) -> {
                RbxNumberRange x = RbxTypes.from(v, RbxNumberRange.class);
                if (x == null) throw Conv.bad(e, p, "NumberRange", v);
                return x;
            };
            case "NumberSequence" -> (e, p, v) -> {
                RbxNumberSequence x = RbxTypes.from(v, RbxNumberSequence.class);
                if (x == null) throw Conv.bad(e, p, "NumberSequence", v);
                return x;
            };
            case "ColorSequence" -> (e, p, v) -> {
                RbxColorSequence x = RbxTypes.from(v, RbxColorSequence.class);
                if (x == null) throw Conv.bad(e, p, "ColorSequence", v);
                return x;
            };
            case "NumberSequenceKeypoint" -> (e, p, v) -> {
                RbxNumberSequenceKeypoint x = RbxTypes.from(v, RbxNumberSequenceKeypoint.class);
                if (x == null) throw Conv.bad(e, p, "NumberSequenceKeypoint", v);
                return x;
            };
            case "ColorSequenceKeypoint" -> (e, p, v) -> {
                RbxColorSequenceKeypoint x = RbxTypes.from(v, RbxColorSequenceKeypoint.class);
                if (x == null) throw Conv.bad(e, p, "ColorSequenceKeypoint", v);
                return x;
            };
            case "PhysicalProperties" -> (e, p, v) -> {
                if (v == null) return null;
                RbxPhysicalProperties x = RbxPhysicalProperties.from(v);
                if (x == null) throw Conv.bad(e, p, "PhysicalProperties", v);
                return x;
            };
            case "Region3" -> (e, p, v) -> {
                if (v == null) return null;
                RbxRegion3 x = RbxTypes.from(v, RbxRegion3.class);
                if (x == null) throw Conv.bad(e, p, "Region3", v);
                return x;
            };
            case "Region3int16" -> (e, p, v) -> {
                if (v == null) return null;
                Object x = RbxTypes.region16From(v);
                if (x == null) throw Conv.bad(e, p, "Region3int16", v);
                return x;
            };
            case "Vector3int16" -> (e, p, v) -> {
                Object x = RbxTypes.vector16From(v);
                if (x == null) throw Conv.bad(e, p, "Vector3int16", v);
                return x;
            };
            case "Vector2int16" -> (e, p, v) -> {
                RbxVector2 x = RbxVector2.from(v);
                if (x == null) throw Conv.bad(e, p, "Vector2int16", v);
                return x;
            };
            case "Faces" -> (e, p, v) -> {
                Object x = RbxTypes.flagsFrom(v);
                if (x == null) throw Conv.bad(e, p, "Faces", v);
                return x;
            };
            case "Axes" -> (e, p, v) -> {
                Object x = RbxTypes.flagsFrom(v);
                if (x == null) throw Conv.bad(e, p, "Axes", v);
                return x;
            };
            case "ContentId" -> Conv.CONTENT_ID;
            case "Content" -> (e, p, v) -> {
                if (v instanceof String s) return new RbxContent(RbxEnumItem.get("ContentSourceType", "Uri"), s, null);
                RbxContent x = RbxContent.from(v);
                if (x == null) throw Conv.bad(e, p, "Content", v);
                return x;
            };
            case "SecurityCapabilities" -> (e, p, v) -> {
                RbxSecurityCapabilities x = RbxSecurityCapabilities.from(v);
                if (x == null) throw Conv.bad(e, p, "SecurityCapabilities", v);
                return x;
            };
            case "Font" -> (e, p, v) -> {
                RbxFont x = RbxFont.from(v);
                if (x == null) throw Conv.bad(e, p, "Font", v);
                return x;
            };
            case "OptionalCFrame" -> (e, p, v) -> {
                if (v == null) return null;
                RbxCFrame x = RbxCFrame.from(v);
                if (x == null) throw Conv.bad(e, p, "OptionalCFrame", v);
                return x;
            };
            case "Ray" -> (e, p, v) -> {
                if (v == null) return null;
                RbxRay x = RbxRay.from(v);
                if (x == null) throw Conv.bad(e, p, "Ray", v);
                return x;
            };
            case "RaycastParams" -> (e, p, v) -> {
                if (v == null) return null;
                RbxRaycastParams x = RbxTypes.from(v, RbxRaycastParams.class);
                if (x == null) throw Conv.bad(e, p, "RaycastParams", v);
                return x;
            };
            case "OverlapParams" -> (e, p, v) -> {
                if (v == null) return null;
                RbxOverlapParams x = RbxTypes.from(v, RbxOverlapParams.class);
                if (x == null) throw Conv.bad(e, p, "OverlapParams", v);
                return x;
            };
            case "FloatCurveKey" -> (e, p, v) -> {
                RbxFloatCurveKey x = RbxTypes.from(v, RbxFloatCurveKey.class);
                if (x == null) throw Conv.bad(e, p, "FloatCurveKey", v);
                return x;
            };
            case "RotationCurveKey" -> (e, p, v) -> {
                RbxRotationCurveKey x = RbxTypes.from(v, RbxRotationCurveKey.class);
                if (x == null) throw Conv.bad(e, p, "RotationCurveKey", v);
                return x;
            };
            default -> (e, p, v) -> v;
        };
    }

    static Object defaultValue(RbxEnv env, String type, String def) {
        if (def != null) {
            if (def.startsWith("@font:")) return GuiFonts.enumFont(def.substring(6));
            if (def.startsWith("@brick:")) return RbxBrickColor.byName(def.substring(7));
            if (def.startsWith("@vec2:")) {
                double[] p = parseDoubles(def.substring(6));
                return new RbxVector2(p.length > 0 ? (float) p[0] : 0f, p.length > 1 ? (float) p[1] : 0f);
            }
            if (def.startsWith("@int:")) return parseNumber(def.substring(5));
            if (def.equals("@ray")) return new RbxRay(new LuaVector(0f, 0f, 0f), new LuaVector(0f, 0f, 0f));
        }
        String cat = category(type);
        String tn = type.substring(type.indexOf(':') + 1);
        return switch (cat) {
            case "Primitive" -> parsePrimitive(tn, def);
            case "Enum" -> enumDefault(tn, def);
            case "Class" -> null;
            case "DataType" -> datatypeDefault(tn, def);
            case "Group" -> null;
            default -> null;
        };
    }

    static boolean sentinel(String def) {
        return def != null && def.startsWith("__api_dump_");
    }

    static Object parsePrimitive(String tn, String def) {
        return switch (tn) {
            case "bool" -> "true".equalsIgnoreCase(def) || "1".equals(def);
            case "string" -> sentinel(def) ? "" : def;
            case "float", "double", "int", "int64" -> parseNumber(def);
            case "void", "null" -> null;
            default -> null;
        };
    }

    static Object parseNumber(String def) {
        if (def == null || def.isEmpty()) return 0.0;
        if (def.equals("INF")) return Double.POSITIVE_INFINITY;
        if (def.equals("-INF")) return Double.NEGATIVE_INFINITY;
        if (def.equals("NAN")) return Double.NaN;
        try {
            return Double.parseDouble(def);
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    static Object enumDefault(String tn, String def) {
        RbxEnum e = RbxEnum.get(tn);
        if (e == null) return null;
        RbxEnumItem item = def != null && !def.isEmpty() ? e.item(def) : null;
        if (item == null && !e.items().isEmpty()) item = e.items().get(0);
        return item;
    }

    static Object datatypeDefault(String tn, String def) {
        double[] v = parseDoubles(def);
        return switch (tn) {
            case "Vector3" -> new LuaVector(v.length > 0 ? (float) v[0] : 0f, v.length > 1 ? (float) v[1] : 0f, v.length > 2 ? (float) v[2] : 0f);
            case "Vector2" -> new RbxVector2(v.length > 0 ? (float) v[0] : 0f, v.length > 1 ? (float) v[1] : 0f);
            case "Vector3int16" -> RbxTypes.vector16Value(v.length > 0 ? v[0] : 0, v.length > 1 ? v[1] : 0, v.length > 2 ? v[2] : 0);
            case "Vector2int16" -> new RbxVector2(v.length > 0 ? (float) v[0] : 0f, v.length > 1 ? (float) v[1] : 0f);
            case "CFrame" -> parseCFrame(v);
            case "Color3" -> new RbxColor3(v.length > 0 ? (float) v[0] : 0f, v.length > 1 ? (float) v[1] : 0f, v.length > 2 ? (float) v[2] : 0f);
            case "BrickColor" -> RbxBrickColor.byNumber(v.length > 0 ? (int) v[0] : RbxBrickColor.DEFAULT_NUMBER);
            case "Rect" -> new RbxRect(v.length > 0 ? (float) v[0] : 0f, v.length > 1 ? (float) v[1] : 0f, v.length > 2 ? (float) v[2] : 0f,
                v.length > 3 ? (float) v[3] : 0f);
            case "NumberRange" -> new RbxNumberRange(v.length > 0 ? (float) v[0] : 0f, v.length > 1 ? (float) v[1] : v.length > 0 ? (float) v[0] : 0f);
            case "NumberSequence" -> numberSequence(v);
            case "ColorSequence" -> colorSequence(v);
            case "Region3" -> new RbxRegion3(new LuaVector(v.length > 0 ? (float) v[0] : 0f, v.length > 1 ? (float) v[1] : 0f,
                v.length > 2 ? (float) v[2] : 0f), new LuaVector(v.length > 3 ? (float) v[3] : 0f, v.length > 4 ? (float) v[4] : 0f,
                v.length > 5 ? (float) v[5] : 0f));
            case "Region3int16" -> RbxTypes.region16Value(v.length > 0 ? v[0] : 0, v.length > 1 ? v[1] : 0, v.length > 2 ? v[2] : 0,
                v.length > 3 ? v[3] : 0, v.length > 4 ? v[4] : 0, v.length > 5 ? v[5] : 0);
            case "UDim" -> new RbxUDim(v.length > 0 ? (float) v[0] : 0f, v.length > 1 ? (int) v[1] : 0);
            case "UDim2" -> new RbxUDim2(v.length > 0 ? (float) v[0] : 0f, v.length > 1 ? (int) v[1] : 0, v.length > 2 ? (float) v[2] : 0f,
                v.length > 3 ? (int) v[3] : 0);
            case "Font" -> parseFont(def);
            case "ContentId" -> def == null || sentinel(def) ? "" : def;
            case "SecurityCapabilities" -> RbxSecurityCapabilities.NONE;
            case "Content" -> def == null || def.isEmpty() || sentinel(def) ? RbxContent.NONE
                : new RbxContent(RbxEnumItem.get("ContentSourceType", "Uri"), def, null);
            case "PhysicalProperties" -> v.length >= 5 ? new RbxPhysicalProperties((float) v[0], (float) v[1], (float) v[2], (float) v[3],
                (float) v[4], v.length > 5 ? (float) v[5] : 1f) : null;
            case "Faces" -> RbxTypes.facesValue(v.length > 0 ? (int) v[0] : 0);
            case "Axes" -> RbxTypes.axesValue(v.length > 0 ? (int) v[0] : 0);
            case "Ray" -> new RbxRay(new LuaVector(v.length > 0 ? (float) v[0] : 0f, v.length > 1 ? (float) v[1] : 0f,
                v.length > 2 ? (float) v[2] : 0f), new LuaVector(v.length > 3 ? (float) v[3] : 0f, v.length > 4 ? (float) v[4] : 0f,
                v.length > 5 ? (float) v[5] : 0f));
            case "OptionalCFrame" -> v.length >= 12 ? parseCFrame(v) : null;
            case "UniqueId" -> def;
            case "Tuple", "Dictionary", "Map", "Variant", "Function", "RBXScriptSignal", "RBXScriptConnection", "SharedTable", "Table" -> null;
            default -> null;
        };
    }

    static RbxCFrame parseCFrame(double[] v) {
        if (v.length < 12) return RbxCFrame.IDENTITY;
        return new RbxCFrame((float) v[0], (float) v[1], (float) v[2], (float) v[3], (float) v[4], (float) v[5], (float) v[6], (float) v[7],
            (float) v[8], (float) v[9], (float) v[10], (float) v[11]);
    }

    static RbxFont parseFont(String def) {
        if (def == null || def.isEmpty() || sentinel(def)) return new RbxFont("rbxasset://fonts/families/SourceSansPro.json", 400, 0);
        return new RbxFont(def, 400, 0);
    }

    static double[] parseDoubles(String def) {
        if (def == null || def.isEmpty()) return new double[0];
        if (sentinel(def)) return new double[0];
        String[] parts = def.trim().replace("{", "").replace("}", "").split("[,\\s]+");
        double[] out = new double[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i].trim();
            if (p.equals("INF")) out[i] = Double.POSITIVE_INFINITY;
            else if (p.equals("-INF")) out[i] = Double.NEGATIVE_INFINITY;
            else {
                try {
                    out[i] = Double.parseDouble(p);
                } catch (NumberFormatException e) {
                    out[i] = 0;
                }
            }
        }
        return out;
    }

    static Object luaValue(Object v) {
        if (v == null || v instanceof Boolean || v instanceof Double || v instanceof String || v instanceof LuaVector
            || v instanceof LuaTable || v instanceof Instance) {
            return v instanceof Instance i ? i.userdata(i.env) : v;
        }
        try {
            return RbxTypes.toLua(v);
        } catch (IllegalArgumentException e) {
            return v;
        }
    }

    static Object single(Object v) {
        return v instanceof Double d ? (double) d.floatValue() : v;
    }

    static Object valueDefault(String className) {
        return switch (className) {
            case "DoubleConstrainedValue", "IntConstrainedValue" -> 0.0;
            case "RayValue" -> new RbxRay(new LuaVector(0f, 0f, 0f), new LuaVector(0f, 0f, 0f));
            default -> null;
        };
    }

    static RbxNumberSequence numberSequence(double[] v) {
        if (v.length < 6 || v.length % 3 != 0) return new RbxNumberSequence(v.length > 0 ? (float) v[0] : 0);
        RbxNumberSequenceKeypoint[] keys = new RbxNumberSequenceKeypoint[v.length / 3];
        for (int i = 0; i < keys.length; i++) keys[i] = new RbxNumberSequenceKeypoint((float) v[i * 3], (float) v[i * 3 + 1], (float) v[i * 3 + 2]);
        return new RbxNumberSequence(keys);
    }

    static RbxColorSequence colorSequence(double[] v) {
        if (v.length < 10 || v.length % 5 != 0) return new RbxColorSequence(new RbxColor3(v.length > 0 ? (float) v[0] : 1, v.length > 1 ? (float) v[1] : 1, v.length > 2 ? (float) v[2] : 1));
        RbxColorSequenceKeypoint[] keys = new RbxColorSequenceKeypoint[v.length / 5];
        for (int i = 0; i < keys.length; i++) keys[i] = new RbxColorSequenceKeypoint((float) v[i * 5], new RbxColor3((float) v[i * 5 + 1], (float) v[i * 5 + 2], (float) v[i * 5 + 3]));
        return new RbxColorSequence(keys);
    }

    static List<String> read() {
        try (InputStream in = ApiCompat.class.getResourceAsStream("/assets/roblocraft/luau/apidump.txt")) {
            if (in == null) throw new IllegalStateException("missing apidump.txt resource");
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            List<String> lines = new ArrayList<>();
            for (String line : text.split("\n")) {
                String t = line.strip();
                if (!t.isEmpty()) lines.add(t);
            }
            return lines;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
