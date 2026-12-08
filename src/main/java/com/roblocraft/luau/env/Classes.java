package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import com.roblocraft.luau.vm.Userdata;
import java.util.ArrayList;
import java.util.Map;

final class Classes {
    private Classes() {}

    private static final java.util.Map<String,String> NAMES = new java.util.HashMap<>();

    static String defaultName(String className) {
        return NAMES.getOrDefault(className, className);
    }

    static {
        NAMES.put("AnimationGraphDefinition", "Instance");
        NAMES.put("AnimationNodeDefinition", "Instance");
        NAMES.put("AnimationValueNodeDefinition", "Instance");
        NAMES.put("AnimationValueOutputDefinition", "Instance");
        NAMES.put("Annotation", "Instance");
        NAMES.put("AudioSearchParams", "Instance");
        NAMES.put("BinaryStringValue", "Value");
        NAMES.put("BindableEvent", "Event");
        NAMES.put("BindableFunction", "Function");
        NAMES.put("BlockMesh", "Mesh");
        NAMES.put("BloomEffect", "Bloom");
        NAMES.put("BlurEffect", "Blur");
        NAMES.put("BodyColors", "Body Colors");
        NAMES.put("BoolValue", "Value");
        NAMES.put("BrickColorValue", "Value");
        NAMES.put("BubbleChatMessageProperties", "Instance");
        NAMES.put("CFrameValue", "Value");
        NAMES.put("Color3Value", "Value");
        NAMES.put("ColorCorrectionEffect", "ColorCorrection");
        NAMES.put("ColorGradingEffect", "ColorGrading");
        NAMES.put("CompositeValueCurve", "Instance");
        NAMES.put("CornerWedgePart", "CornerWedge");
        NAMES.put("CurveAnimation", "Instance");
        NAMES.put("CylinderMesh", "Mesh");
        NAMES.put("DataStoreGetOptions", "Instance");
        NAMES.put("DataStoreIncrementOptions", "Instance");
        NAMES.put("DataStoreOptions", "Instance");
        NAMES.put("DataStoreSetOptions", "Instance");
        NAMES.put("DepthOfFieldEffect", "DepthOfField");
        NAMES.put("DoubleConstrainedValue", "Value");
        NAMES.put("EulerRotationCurve", "Instance");
        NAMES.put("ExperienceInviteOptions", "Instance");
        NAMES.put("FileMesh", "Mesh");
        NAMES.put("FloatCurve", "Instance");
        NAMES.put("FunctionalTest", "Instance");
        NAMES.put("GeneratedFolder", "Folder");
        NAMES.put("GetTextBoundsParams", "Instance");
        NAMES.put("HiddenSurfaceRemovalAsset", "Instance");
        NAMES.put("Hint", "Message");
        NAMES.put("HumanoidController", "Instance");
        NAMES.put("IntConstrainedValue", "Value");
        NAMES.put("IntValue", "Value");
        NAMES.put("IntersectOperation", "Intersection");
        NAMES.put("MarkerCurve", "Instance");
        NAMES.put("NegateOperation", "NegativePart");
        NAMES.put("NumberPose", "Pose");
        NAMES.put("NumberValue", "Value");
        NAMES.put("ObjectValue", "Value");
        NAMES.put("Pants", "Clothing");
        NAMES.put("PartOperationAsset", "Instance");
        NAMES.put("Plane", "PlaneConstraint");
        NAMES.put("PluginAction", "Instance");
        NAMES.put("RayValue", "Value");
        NAMES.put("ReflectionMetadata", "Instance");
        NAMES.put("ReflectionMetadataCallbacks", "Instance");
        NAMES.put("ReflectionMetadataClass", "Instance");
        NAMES.put("ReflectionMetadataClasses", "Instance");
        NAMES.put("ReflectionMetadataEnum", "Instance");
        NAMES.put("ReflectionMetadataEnumItem", "Instance");
        NAMES.put("ReflectionMetadataEnums", "Instance");
        NAMES.put("ReflectionMetadataEvents", "Instance");
        NAMES.put("ReflectionMetadataFunctions", "Instance");
        NAMES.put("ReflectionMetadataMember", "Instance");
        NAMES.put("ReflectionMetadataProperties", "Instance");
        NAMES.put("ReflectionMetadataYieldFunctions", "Instance");
        NAMES.put("RotationCurve", "Instance");
        NAMES.put("Shirt", "Clothing");
        NAMES.put("ShirtGraphic", "Shirt Graphic");
        NAMES.put("SpecialMesh", "Mesh");
        NAMES.put("StateMachineTransitionDefinition", "Instance");
        NAMES.put("StringValue", "Value");
        NAMES.put("SunRaysEffect", "SunRays");
        NAMES.put("TeleportOptions", "Instance");
        NAMES.put("TextChatMessageProperties", "Instance");
        NAMES.put("TrussPart", "Truss");
        NAMES.put("UnionOperation", "Union");
        NAMES.put("ValueCurve", "Instance");
        NAMES.put("Vector3Curve", "Instance");
        NAMES.put("Vector3Value", "Value");
        NAMES.put("VehicleController", "Instance");
        NAMES.put("VisualizationMode", "Instance");
        NAMES.put("VisualizationModeCategory", "Instance");
        NAMES.put("WedgePart", "Wedge");
        NAMES.put("WorkspaceAnnotation", "Instance");
    }

    static Object ud(RbxEnv env, Instance i) {
        return i == null ? null : i.userdata(env);
    }

    static int pushList(RbxEnv env, Args a, java.util.List<Instance> list) {
        LuaState L = a.L;
        L.lua_createtable(list.size(), 0);
        LuaTable table=(LuaTable)L.luaA_toobject(-1);
        for (int i = 0; i < list.size(); i++) {
            table.setnum(L,i+1,list.get(i).userdata(env));
        }
        return 1;
    }

    static void register(RbxEnv env) {
        ClassDesc object = env.register(new ClassDesc("Object", null, false, false, null));
        object.property("ClassName", "string", (e, s) -> s.cls.name, null, null);
        ClassDesc inst = env.register(new ClassDesc("Instance", object, false, false, e -> new Folder(e, e.cls("Instance"))));
        inst.property("Name", "string", (e, s) -> s.name, (e, s, v) -> s.setName(cleanName((String) v)), Conv.STRING)
            .property("Parent", "Instance", (e, s) -> ud(e, s.parent), (e, s, v) -> {
                if (v != s.parent && lockedService(s)) throw e.error("The Parent property of %s is locked, current parent: %s, new parent %s", s.name, s.parent == null ? "NULL" : s.parent.name, v == null ? "NULL" : ((Instance) v).name);
                s.setParent((Instance) v);
            }, (e, p, v) -> {
                Instance to = Instance.from(v);
                if (v != null && to == null) {
                    LuaState T = e.currentThread();
                    T.luaL_error("invalid argument #3 (Instance expected, got %s)", RbxEnv.typeName(T, v));
                }
                return to;
            })
            .readonly("ClassName", "string", (e, s) -> s.cls.name)
            .property("Archivable", "bool", (e, s) -> s.archivable, (e, s, v) -> {
                s.archivable = (Boolean) v;
                s.changed("Archivable");
            }, Conv.BOOL)
            .method("FindFirstChild", (e, s, a) -> a.pushInstance(s.findFirstChild(a.string(1), a.bool(2, false))))
            .method("FindFirstChildOfClass", (e, s, a) -> {
                String c = a.string(1);
                for (Instance ch : s.children) if (ch.cls.name.equals(c)) return a.pushInstance(ch);
                return a.pushInstance(null);
            })
            .method("FindFirstChildWhichIsA", (e, s, a) -> {
                String c = a.string(1);
                return a.pushInstance(findWhichIsA(s, c, a.bool(2, false)));
            })
            .method("FindFirstAncestor", (e, s, a) -> {
                String n = a.string(1);
                for (Instance p = s.parent; p != null; p = p.parent) if (p.name.equals(n)) return a.pushInstance(p);
                return a.pushInstance(null);
            })
            .method("FindFirstAncestorOfClass", (e, s, a) -> {
                String c = a.string(1);
                for (Instance p = s.parent; p != null; p = p.parent) if (p.cls.name.equals(c)) return a.pushInstance(p);
                return a.pushInstance(null);
            })
            .method("FindFirstAncestorWhichIsA", (e, s, a) -> {
                String c = a.string(1);
                for (Instance p = s.parent; p != null; p = p.parent) if (p.isA(c)) return a.pushInstance(p);
                return a.pushInstance(null);
            })
            .method("FindFirstDescendant", (e, s, a) -> a.pushInstance(s.findFirstChild(a.string(1), true)))
            .yielding("WaitForChild", Classes::waitForChild)
            .method("GetChildren", (e, s, a) -> pushList(e, a, s.children))
            .method("GetDescendants", (e, s, a) -> {
                ArrayList<Instance> out = new ArrayList<>();
                s.descendants(out);
                return pushList(e, a, out);
            })
            .method("IsA", (e, s, a) -> {
                a.L.lua_pushboolean(s.isA(a.string(1)));
                return 1;
            })
            .method("IsDescendantOf", (e, s, a) -> {
                if (a.count() == 0) throw a.fail("Argument 1 missing or nil");
                Instance anc = a.optInstance(1);
                a.L.lua_pushboolean(anc == null || s.isDescendantOf(anc));
                return 1;
            })
            .method("IsAncestorOf", (e, s, a) -> {
                if (a.count() == 0) throw a.fail("Argument 1 missing or nil");
                Instance d = a.optInstance(1);
                a.L.lua_pushboolean(d != null && d.isDescendantOf(s));
                return 1;
            })
            .method("GetActor", (e, s, a) -> {
                for (Instance p = s; p != null; p = p.parent) if (p.isA("Actor")) return a.pushInstance(p);
                return a.pushInstance(null);
            })
            .method("HasTag", (e, s, a) -> {
                a.L.lua_pushboolean(s.tags.contains(a.string(1)));
                return 1;
            })
            .method("AddTag", (e, s, a) -> {
                s.addTag(a.string(1));
                return 0;
            })
            .method("RemoveTag", (e, s, a) -> {
                s.removeTag(a.string(1));
                return 0;
            })
            .method("GetTags", (e, s, a) -> {
                a.L.lua_createtable(s.tags.size(), 0);
                int i = 0;
                for (String t : s.tags) {
                    a.L.lua_pushstring(t);
                    a.L.lua_rawseti(-2, ++i);
                }
                return 1;
            })
            .method("IsPropertyModified", (e, s, a) -> {
                a.L.lua_pushboolean(s.gen.containsKey(a.string(1)));
                return 1;
            })
            .method("ResetPropertyToDefault", (e, s, a) -> {
                s.gen.remove(a.string(1));
                return 0;
            })
            .method("GetStyled", (e, s, a) -> {
                String p = a.string(1);
                Object m = s.cls.member(p);
                if (!(m instanceof ClassDesc.Property prop)) throw a.fail("%s is not a valid member of %s \"%s\"", p, s.cls.name, s.fullName());
                a.L.pushvalueRaw(prop.getter.get(e, s));
                return 1;
            })
            .method("GetStyledPropertyChangedSignal", (e, s, a) -> {
                String p = a.string(1);
                if (!(s.cls.member(p) instanceof ClassDesc.Property)) throw a.fail("%s is not a valid property name.", p);
                a.L.pushvalueRaw(s.propertyChangedSignal(p).userdata());
                return 1;
            })
            .method("QueryDescendants", (e, s, a) -> pushList(e, a, InstanceQuery.run(e, s, a)))
            .method("Destroy", (e, s, a) -> {
                if (lockedService(s)) throw a.fail("The Parent property of %s is locked", s instanceof DataModel ? "Workspace" : s.name);
                s.destroy();
                return 0;
            })
            .method("Remove", (e, s, a) -> {
                if (lockedService(s)) throw a.fail("The Parent property of %s is locked", s instanceof DataModel ? "Workspace" : s.name);
                s.setParent(null);
                ArrayList<Instance> kids = new ArrayList<>(s.children);
                for (int i = kids.size() - 1; i >= 0; i--) kids.get(i).setParent(null);
                return 0;
            })
            .method("Clone", (e, s, a) -> {
                e.checkInstanceRoom(a.L);
                if (s instanceof Terrain) throw a.fail("Cannot Clone() Terrain");
                if (s instanceof RunService || s instanceof Player) return a.pushInstance(null);
                if (s.cls.service || s instanceof DataModel) throw a.fail("%s cannot be cloned", s.name());
                return a.pushInstance(s.cloneInstance());
            })
            .method("ClearAllChildren", (e, s, a) -> {
                s.clearAllChildren();
                return 0;
            })
            .method("GetFullName", (e, s, a) -> {
                a.L.lua_pushstring(s.fullName());
                return 1;
            })
            .method("GetPropertyChangedSignal", (e, s, a) -> {
                String p = a.string(1);
                if (!(s.cls.member(p) instanceof ClassDesc.Property)) throw a.fail("%s is not a valid property name.", p);
                a.L.pushvalueRaw(s.propertyChangedSignal(p).userdata());
                return 1;
            })
            .method("GetAttribute", (e, s, a) -> a.push(s.getAttribute(a.string(1))))
            .method("SetAttribute", AttributeRules::set)
            .method("GetAttributes", (e, s, a) -> {
                a.L.lua_createtable(0, s.attributes.size());
                for (Map.Entry<String, Object> en : s.attributes.entrySet()) {
                    a.L.pushvalueRaw(en.getValue());
                    a.L.lua_setfield(-2, en.getKey());
                }
                return 1;
            })
            .method("GetAttributeChangedSignal", (e, s, a) -> {
                a.L.pushvalueRaw(s.attributeChangedSignal(a.string(1)).userdata());
                return 1;
            })
            .event("Changed", s -> s.event("Changed"))
            .event("ChildAdded", s -> s.event("ChildAdded"))
            .event("ChildRemoved", s -> s.event("ChildRemoved"))
            .event("DescendantAdded", s -> s.event("DescendantAdded"))
            .event("DescendantRemoving", s -> s.event("DescendantRemoving"))
            .event("AncestryChanged", s -> s.event("AncestryChanged"))
            .event("AttributeChanged", s -> s.event("AttributeChanged"))
            .event("Destroying", s -> s.event("Destroying"));
        inst.alias("findFirstChild", "FindFirstChild").alias("getChildren", "GetChildren").alias("children", "GetChildren")
            .alias("isA", "IsA").alias("clone", "Clone").alias("destroy", "Destroy").alias("remove", "Remove")
            .alias("isDescendantOf", "IsDescendantOf").alias("className", "ClassName").alias("archivable", "Archivable");

        ClassDesc svc = env.register(new ClassDesc("ServiceProvider", inst, false, false, null));
        svc.method("GetService", (e, s, a) -> {
            String n = a.string(1);
            if (a.get(1) instanceof Double || !Services.known(e, n)) throw a.fail("'%s' is not a valid Service name", n);
            String bad = Services.createError(e, s, n);
            if (bad != null) throw a.fail("%s", bad);
            return a.pushInstance(Services.reachable(e, n) ? ((DataModel) s).service(n) : null);
        }).method("FindService", (e, s, a) -> {
            String n = a.string(1);
            if (a.get(1) instanceof Double || !Services.known(e, n)) throw a.fail("'%s' is not a valid Service name", n);
            return a.pushInstance(Services.reachable(e, n) ? ((DataModel) s).findService(n) : null);
        })
            .alias("getService", "GetService").alias("service", "GetService");

        ClassDesc dm = env.register(new ClassDesc("DataModel", svc, false, false, e -> new DataModel(e, e.cls("DataModel"))));
        dm.readonly("Workspace", "Object", (e, s) -> ud(e, ((DataModel) s).workspace))
            .readonly("PlaceId", "int64", (e, s) -> 0.0)
            .readonly("GameId", "int64", (e, s) -> 0.0)
            .readonly("JobId", "string", (e, s) -> e.client ? "00000000-0000-0000-0000-000000000000" : "")
            .readonly("CreatorId", "int64", (e, s) -> 0.0)
            .method("IsLoaded", (e, s, a) -> {
                a.L.lua_pushboolean(e.client && e.snapshotReady);
                return 1;
            })
            .method("BindToClose", (e, s, a) -> {
                Object f = a.required(1);
                if (!(f instanceof com.roblocraft.luau.vm.Closure)) throw a.fail("Unable to cast %s to Function", RbxEnv.typeName(a.L, f));
                if (e.client) throw a.fail("BindToClose can only be called on the server.");
                e.closeCallbacks.add(f);
                return 0;
            })
            .method("GetObjects", (e, s, a) -> {
                throw a.fail("The current identity (2) cannot GetObjects (lacking permission 5)");
            });
        dm.readonly("lighting", "Instance", (e, s) -> ud(e, ((DataModel) s).service("Lighting")))
            .readonly("RunService", "Instance", (e, s) -> ud(e, ((DataModel) s).service("RunService")));
        dm.members.put("OnClose", new ClassDesc.Property("OnClose", "Function", (e, s) -> s.gen.get("OnClose"), (e, s, v) -> {
            Object old = v == null ? s.gen.remove("OnClose") : s.gen.put("OnClose", v);
            if (old != null) e.closeCallbacks.remove(old);
            if (v != null) e.closeCallbacks.add(v);
        }, null, true, false));
        dm.alias("workspace", "Workspace");

        ClassDesc model = env.register(new ClassDesc("Model", env.register(new ClassDesc("PVInstance", inst, false, false, null)), true, false,
            e -> new Model(e, e.cls("Model"))));
        model.property("PrimaryPart", "BasePart", (e, s) -> ud(e, ((Model) s).primaryPart), (e, s, v) -> {
            ((Model) s).primaryPart = (Instance) v;
            s.changed("PrimaryPart");
        }, Conv.instance("BasePart", "Model"));
        model.derived("WorldPivot", "CFrame", (e, s) -> ModelMethods.worldPivot((Model) s).toLua(), (e, s, v) -> {
            ((Model) s).worldPivot = (com.roblocraft.luau.env.types.RbxCFrame) v;
            s.changed("WorldPivotData");
        }, PartClasses.CFRAME);
        model.members.put("WorldPivotData", new ClassDesc.Property("WorldPivotData", "OptionalCFrame", (e, s) -> { var p = ((Model) s).worldPivot; return p == null ? null : p.toLua(); }, (e, s, v) -> ((Model) s).worldPivot = (com.roblocraft.luau.env.types.RbxCFrame) v, (e, p, v) -> v == null ? null : com.roblocraft.luau.env.types.RbxCFrame.from(v), false, true));
        model.members.put("ScaleFactor", new ClassDesc.Property("ScaleFactor", "float", (e, s) -> ((Model) s).scale, (e, s, v) -> ((Model) s).scale = (Double) v, Conv.NUMBER, false, true));
        ModelMethods.register(env, model);

        ClassDesc worldRoot = env.register(new ClassDesc("WorldRoot", model, false, false, null));
        ClassDesc ws = env.register(new ClassDesc("Workspace", worldRoot, false, true, e -> new Workspace(e, e.cls("Workspace"))));
        ws.property("Gravity", "float", (e, s) -> ((Workspace) s).gravity, (e, s, v) -> {
            ((Workspace) s).gravity = (Double) v;
            e.host.gravityChanged((Double) v);
            s.changed("Gravity");
        }, Conv.FLOAT).property("FallenPartsDestroyHeight", "float", (e, s) -> ((Workspace) s).fallenPartsDestroyHeight, (e, s, v) -> {
            ((Workspace) s).fallenPartsDestroyHeight = (Double) v;
            s.changed("FallenPartsDestroyHeight");
        }, Conv.FLOAT).method("GetServerTimeNow", (e, s, a) -> {
            java.time.Instant now = java.time.Instant.now();
            a.L.lua_pushnumber(now.getEpochSecond() + now.getNano() / 1e9);
            return 1;
        }).property("DistributedGameTime", "double", (e, s) -> e.scheduler.gameTime(), null, null);
        ws.members.put("SignalBehavior", new ClassDesc.Property("SignalBehavior", "SignalBehavior",
            (e, s) -> EnumBridge.item(e, "SignalBehavior", ((Workspace) s).signalBehavior),
            (e, s, v) -> {
                ((Workspace) s).signalBehavior = (String) v;
                s.changed("SignalBehavior");
            }, (e, p, v) -> EnumBridge.name(e, "SignalBehavior", p, v), true, true));

        for (String name : new String[] {"ServerScriptService", "ServerStorage", "ReplicatedStorage", "ReplicatedFirst", "StarterGui",
            "StarterPack", "Teams", "SoundService", "Chat", "HttpService", "TweenService", "CollectionService", "TextService",
            "UserInputService", "ContextActionService", "MarketplaceService", "PhysicsService", "ProximityPromptService", "TestService",
            "LogService", "DataStoreService", "PathfindingService", "PointsService"}) {
            env.register(new ClassDesc(name, inst, name.equals("ProximityPromptService") || name.equals("TestService"), true, e -> new ServiceInstance(e, e.cls(name))));
        }
        ClassDesc lighting = env.register(new ClassDesc("Lighting", inst, false, true, e -> new Lighting(e, e.cls("Lighting"))));
        lighting.property("ClockTime", "float", (e, s) -> ((Lighting) s).hours, (e, s, v) -> ((Lighting) s).setHours((Double) v < 0 || (Double) v >= 24 ? 0 : (Double) v), Conv.FLOAT);
        lighting.property("TimeOfDay", "string", (e, s) -> Lighting.format(((Lighting) s).hours), (e, s, v) -> {
            if (((String) v).isEmpty()) throw e.error("invalid string position");
            Double h = Lighting.parse((String) v);
            if (h == null) throw e.error("bad lexical cast: source type value could not be interpreted as target");
            ((Lighting) s).setHours(h);
        }, Conv.STRING);
        lighting.members.put("Technology", new ClassDesc.Property("Technology", "Technology",
            (e, s) -> {
                Object v = s.gen.get("Technology");
                return (v instanceof RbxEnumItem it ? it : RbxEnumItem.get("Technology", "Compatibility")).toLua();
            }, (e, s, v) -> {
                s.gen.put("Technology", v);
                s.changed("Technology");
            }, PartClasses.enumConv("Technology"), true, true));
        lighting.method("GetMinutesAfterMidnight", (e, s, a) -> {
            a.L.lua_pushnumber(((Lighting) s).hours * 60.0);
            return 1;
        }).method("SetMinutesAfterMidnight", (e, s, a) -> {
            if (a.get(1) instanceof String text && com.roblocraft.luau.vm.LObject.str2num(text) == null) throw a.fail("Unable to cast string to double");
            ((Lighting) s).setHours(a.number(1) / 60.0);
            return 0;
        });
        ClassDesc sss = env.cls("ServerScriptService");
        sss.property("LoadStringEnabled", "bool", (e, s) -> e.loadStringEnabled, (e, s, v) -> {
            e.loadStringEnabled = (Boolean) v;
            s.changed("LoadStringEnabled");
        }, Conv.BOOL);
        HttpLib.register(env, env.cls("HttpService"));
        CollectionLib.register(env, env.cls("CollectionService"));

        ClassDesc run = env.register(new ClassDesc("RunService", inst, false, true, e -> new RunService(e, e.cls("RunService"))));
        run.event("Heartbeat", s -> s.event("Heartbeat")).event("Stepped", s -> s.event("Stepped"))
            .event("PreSimulation", s -> s.event("PreSimulation")).event("PostSimulation", s -> s.event("PostSimulation"))
            .event("RenderStepped", s -> s.event("RenderStepped"))
            .method("IsServer", (e, s, a) -> {
                a.L.lua_pushboolean(!e.client);
                return 1;
            }).method("IsClient", (e, s, a) -> {
                a.L.lua_pushboolean(e.client);
                return 1;
            }).method("IsStudio", (e, s, a) -> {
                a.L.lua_pushboolean(true);
                return 1;
            }).method("IsRunning", (e, s, a) -> {
                a.L.lua_pushboolean(true);
                return 1;
            }).method("IsRunMode", (e, s, a) -> {
                a.L.lua_pushboolean(false);
                return 1;
            });

        ClassDesc debris = env.register(new ClassDesc("Debris", inst, false, true, e -> new Debris(e, e.cls("Debris"))));
        debris.method("AddItem", (e, s, a) -> {
            Instance item = a.instance(1);
            if (a.get(2) instanceof String life) {
                try { Double.parseDouble(life.trim()); } catch (NumberFormatException ex) { throw a.fail("Unable to cast string to double"); }
            }
            ((Debris) s).addItem(item, a.optNumber(2, 10));
            return 0;
        });
        debris.alias("addItem", "AddItem");

        ClassDesc points = env.cls("PointsService");
        points.method("AwardPoints", (e, s, a) -> {
            double userId = a.number(1);
            double amount = a.number(2);
            a.L.lua_pushnumber(userId);
            a.L.lua_pushnumber(0);
            a.L.lua_pushnumber(amount);
            return 3;
        }).method("GetPointBalance", (e, s, a) -> {
            a.number(1);
            a.L.lua_pushnumber(0);
            return 1;
        }).method("GetAwardablePoints", (e, s, a) -> {
            a.L.lua_pushnumber(2147483647);
            return 1;
        }).event("PointsAwarded", s -> s.event("PointsAwarded"));

        env.register(new ClassDesc("Folder", inst, true, false, e -> new Folder(e, e.cls("Folder"))));
        env.register(new ClassDesc("Configuration", inst, true, false, e -> new Folder(e, e.cls("Configuration"))));

        ClassDesc baseScript = env.register(new ClassDesc("LuaSourceContainer", inst, false, false, null));
        ClassDesc bs = env.register(new ClassDesc("BaseScript", baseScript, false, false, null));
        bs.property("Disabled", "bool", (e, s) -> ((Script) s).disabled, (e, s, v) -> ((Script) s).setDisabled((Boolean) v), Conv.BOOL)
            .property("Enabled", "bool", (e, s) -> !((Script) s).disabled, (e, s, v) -> ((Script) s).setDisabled(!(Boolean) v), Conv.BOOL);
        ClassDesc serverScript = env.register(new ClassDesc("Script", bs, true, false, e -> new Script(e, e.cls("Script"))));
        env.register(new ClassDesc("LocalScript", serverScript, true, false, e -> new Script(e, e.cls("LocalScript"))));
        env.register(new ClassDesc("ModuleScript", baseScript, true, false, e -> new Script(e, e.cls("ModuleScript"))));

        ClassDesc valueBase = env.register(new ClassDesc("ValueBase", inst, false, false, null));
        ValueInstance.register(env, valueBase, "IntValue", "int64", Conv.ROUNDED_INT64, 0.0);
        ValueInstance.register(env, valueBase, "NumberValue", "double", Conv.NUMBER, 0.0);
        ValueInstance.register(env, valueBase, "StringValue", "string", Conv.STRING, "");
        ValueInstance.register(env, valueBase, "BoolValue", "bool", Conv.BOOL, Boolean.FALSE);
        ValueInstance.register(env, valueBase, "ObjectValue", "Instance", Conv.instance(null), null);
        ValueInstance.register(env, valueBase, "Vector3Value", "Vector3", Conv.VECTOR3, new LuaVector(0f, 0f, 0f));
        TypeBridge.registerValueTypes(env, valueBase);

        ClassDesc bev = env.register(new ClassDesc("BindableEvent", inst, true, false, e -> new Folder(e, e.cls("BindableEvent"))));
        bev.event("Event", s -> s.event("Event")).method("Fire", (e, s, a) -> {
            Object[] args = Calls.copyArgs(a);
            s.event("Event").fire(args);
            return 0;
        });
        ClassDesc bfn = env.register(new ClassDesc("BindableFunction", inst, true, false, e -> new Folder(e, e.cls("BindableFunction"))));
        bfn.members.put("OnInvoke", new ClassDesc.Property("OnInvoke", "Function", (e, s) -> {
            throw e.error("OnInvoke is a callback member of BindableFunction; you can only set the callback value, get is not available");
        }, (e, s, v) -> {
            s.callback = v;
            if (v != null) Calls.flush(e, s);
        }, (e, p, v) -> v instanceof com.roblocraft.luau.vm.Closure ? v : null, true, false));
        bfn.yielding("Invoke", (e, s, a) -> {
            Object[] args = Calls.copyArgs(a);
            if (s.callback == null) return Calls.enqueue(e, s, args, a.L);
            return Calls.invoke(e, s.callback, args, a.L);
        });

        Players.register(env, inst);
        PartClasses.register(env, inst);
        HumanoidClasses.register(env, inst);
        DataStores.register(env);
        TeamsService.register(env);
        Inserts.register(env);
        Pathfinding.register(env);
        Terrain.register(env);
        WorldEffects.register(env);
        Seats.register(env);
        CollisionGroups.register(env);
        ws.method("GetRealPhysicsFPS",(e,s,a)->a.push(e.host.physicsFps())).method("GetNumAwakeParts",(e,s,a)->a.push((double)e.host.awakeParts()));
        SpatialQueries.register(env, worldRoot);
        Tweens.register(env);
        FxClasses.register(env);
        EnvPhase2.register(env);
        GuiClasses.register(env);
        GuiClasses.services(env);
        GuiClasses.playerGui(env);
        GuiClasses.content(env);
        GuiCore.register(env);
        NpcClasses.register(env, inst);
        ToolClasses.register(env);
        Joints.register(env, inst);
        InputActions.classes(env);
        ApiCompat.register(env);
        LegacyChat.register(env);
        Visuals.register(env);
        Interactions.register(env);
        TextChatServices.register(env);
        PlatformServices.register(env);
        HumanoidDescriptions.register(env);
        ModernApi.install(env);
        PlaceApis.register(env);
        InputActions.members(env);
        AvatarCatalog.register(env);
        EncodingApi.register(env);
        CurveApi.register(env);
        StubApis.register(env);
        ApiCompat.bridgeAsync(env);
        Capabilities.apply(env);
    }

    static boolean lockedService(Instance s) {
        return s instanceof DataModel || s.cls.service;
    }

    static Instance findWhichIsA(Instance s, String c, boolean recursive) {
        for (Instance ch : s.children) if (ch.isA(c)) return ch;
        if (recursive) {
            for (Instance ch : s.children) {
                Instance r = findWhichIsA(ch, c, true);
                if (r != null) return r;
            }
        }
        return null;
    }

    static String cleanName(String n) {
        int end = n.indexOf(0);
        if (end >= 0) n = n.substring(0, end);
        return n.length() > 100 ? n.substring(0, 100) : n;
    }

    static int waitForChild(RbxEnv env, Instance s, Args a) {
        String name = a.string(1);
        Instance c = s.findFirstChild(name, false);
        if (c != null) return a.pushInstance(c);
        LuaState L = a.L;
        if (L.lua_isyieldable() == 0) throw a.fail("attempt to yield across metamethod/C-call boundary");
        double timeout = a.get(2) instanceof Double given ? given : -1;
        if (a.get(2) instanceof Double given && !(given > 0)) throw a.fail("illegal argument #2 (timeOut must be greater than 0)");
        ChildWait w = new ChildWait(name, L);
        s.childWaits.add(w);
        if (timeout >= 0) {
            env.addTimer(env.scheduler.gameTime() + timeout, () -> {
                if (w.done) return;
                w.done = true;
                s.childWaits.remove(w);
                env.scheduler.resumeWith(L, new Object[] {null});
            });
        } else {
            env.addTimer(env.scheduler.gameTime() + 5, () -> {
                if (w.done) return;
                String target = s instanceof DataModel ? "game" : s.fullName();
                env.output.warn("Infinite yield possible on '" + target + ":WaitForChild(\"" + name + "\")'", env.scheduler.scriptOf(L));
            });
        }
        return L.lua_yield(0);
    }

    static final class ChildWait {
        final String name;
        final LuaState thread;
        boolean done;

        ChildWait(String name, LuaState thread) {
            this.name = name;
            this.thread = thread;
        }
    }
}
