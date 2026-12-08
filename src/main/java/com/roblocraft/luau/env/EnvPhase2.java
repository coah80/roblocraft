package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.env.types.RbxRay;
import com.roblocraft.luau.env.types.RbxVector2;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayList;

final class EnvPhase2 {
    private EnvPhase2() {}

    static void register(RbxEnv env) {
        ClassDesc inst = env.cls("Instance");
        ClassDesc svc = env.cls("Instance");
        Remotes.register(env, inst);
        source(env);
        camera(env, inst);
        bags(env, inst, svc);
        input(env);
        actions(env);
        render(env);
        mouse(env);
        env.cls("Player").method("GetMouse", (e, s, a) -> {
            if (!e.client) return a.pushInstance(null);
            if (s != e.localPlayer) throw a.fail("GetMouse can only be called on the local player");
            Player p = (Player) s;
            if (p.mouse == null) p.mouse = (Mouse) e.create("PlayerMouse");
            return a.pushInstance(p.mouse);
        }).property("CameraMaxZoomDistance", "float", (e, s) -> ((Player) s).zoomMax, (e, s, v) -> {
            ((Player) s).zoomMax = Math.max(0.5, (Double) v);
            s.changed("CameraMaxZoomDistance");
            zoom(e);
        }, Conv.FLOAT).property("CameraMinZoomDistance", "float", (e, s) -> ((Player) s).zoomMin, (e, s, v) -> {
            ((Player) s).zoomMin = Math.max(0.5, (Double) v);
            s.changed("CameraMinZoomDistance");
            zoom(e);
        }, Conv.FLOAT);
    }

    static void source(RbxEnv env) {
        env.cls("LuaSourceContainer").property("Source", "string", (e, s) -> ((Script) s).source, (e, s, v) -> {
            Script script = (Script) s;
            String next = (String) v;
            if (next.equals(script.source)) return;
            script.source = next;
            s.changed("Source");
            ScriptRuntime.sourceChanged(script);
        }, Conv.STRING);
        env.cls("BaseScript").members.put("RunContext", new ClassDesc.Property("RunContext", "RunContext",
            (e, s) -> EnumBridge.item(e, "RunContext", ((Script) s).runContext),
            (e, s, v) -> {
                Script script = (Script) s;
                String next = (String) v;
                if (next.equals(script.runContext)) return;
                script.runContext = next;
                s.changed("RunContext");
                ScriptRuntime.contextChanged(script);
            }, (e, p, v) -> EnumBridge.name(e, "RunContext", p, v), true, true));
    }

    static void camera(RbxEnv env, ClassDesc inst) {
        ClassDesc c = env.register(new ClassDesc("Camera", inst, true, false, e -> new Camera(e, e.cls("Camera"))));
        c.property("CFrame", "CFrame", (e, s) -> {
            ((Camera) s).poke();
            return ((Camera) s).cframe.toLua();
        }, (e, s, v) -> {
            Camera cam = (Camera) s;
            cam.cframe = (RbxCFrame) v;
            s.changed("CFrame");
            if ("Scriptable".equals(cam.cameraType)) cam.poke();
        }, PartClasses.CFRAME).property("Focus", "CFrame", (e, s) -> ((Camera) s).focus.toLua(), (e, s, v) -> {
            ((Camera) s).focus = (RbxCFrame) v;
            s.changed("Focus");
        }, PartClasses.CFRAME).property("FieldOfView", "float", (e, s) -> {
            ((Camera) s).poke();
            return ((Camera) s).fov;
        }, (e, s, v) -> {
            Camera cam = (Camera) s;
            cam.fov = Math.max(1, Math.min(120, (Double) v));
            if (!e.applying) cam.fovSet = true;
            s.changed("FieldOfView");
            if (!e.applying) cam.poke();
        }, Conv.FLOAT);
        c.members.put("CameraType", new ClassDesc.Property("CameraType", "CameraType",
            (e, s) -> EnumBridge.item(e, "CameraType", ((Camera) s).cameraType),
            (e, s, v) -> {
                Camera cam = (Camera) s;
                cam.cameraType = (String) v;
                s.changed("CameraType");
                cam.poke();
            }, (e, p, v) -> EnumBridge.name(e, "CameraType", p, v), true, true));
        c.property("CameraSubject", "Instance", (e, s) -> Classes.ud(e, ((Camera) s).subject), (e, s, v) -> {
            ((Camera) s).subject = (Instance) v;
            s.changed("CameraSubject");
            ((Camera) s).poke();
        }, Conv.instance(null)).readonly("ViewportSize", "Vector2", (e, s) -> ((Camera) s).viewport().toLua())
            .property("NearPlaneZ", "float", (e, s) -> e.client && e.game.workspace != null && e.game.workspace.current == s && ((Camera) s).nearZ == -0.5 ? (double) -0.1f : ((Camera) s).nearZ, (e, s, v) -> {
                double z = (Double) v;
                if (z > 0) z = -z;
                ((Camera) s).nearZ = z;
                s.changed("NearPlaneZ");
            }, Conv.FLOAT);
        c.method("GetPivot", (e, s, a) -> { a.L.pushvalueRaw(((Camera) s).cframe.toLua()); return 1; })
            .method("PivotTo", (e, s, a) -> {
                Camera cam = (Camera) s;
                cam.cframe = com.roblocraft.luau.env.types.RbxCFrame.from(a.get(1));
                cam.changed("CFrame");
                return 0;
            })
            .method("ScreenPointToRay", (e, s, a) -> ray(a, (Camera) s, a.optNumber(3, 0), true))
            .method("ViewportPointToRay", (e, s, a) -> ray(a, (Camera) s, a.optNumber(3, 0), false))
            .method("WorldToScreenPoint", (e, s, a) -> project(a, (Camera) s, true))
            .method("WorldToViewportPoint", (e, s, a) -> project(a, (Camera) s, false))
            .method("GetPartsObscuringTarget", (e, s, a) -> {
                a.L.pushvalueRaw(((Camera) s).obscuring(a.get(1), a.get(2)));
                return 1;
            });
        env.cls("Workspace").members.put("CurrentCamera", new ClassDesc.Property("CurrentCamera", "Camera", (e, s) -> Classes.ud(e, ((Workspace) s).current), (e, s, v) -> {
            Camera cam = (Camera) v;
            ((Workspace) s).current = cam;
            s.changed("CurrentCamera");
            if (cam != null) cam.poke();
        }, Conv.instance("Camera"), true, false));
    }

    static int ray(Args a, Camera cam, double depth, boolean screen) {
        cam.poke();
        double y = a.number(2) + (screen && a.env.game.workspace != null && a.env.game.workspace.current == cam ? a.env.guiInset : 0);
        RbxRay ray = cam.viewportRay(a.number(1), y);
        RbxCFrame frame = cam.cframe;
        LuaVector d = ray.direction;
        double facing = -(d.x * frame.r02 + d.y * frame.r12 + d.z * frame.r22);
        double near = cam.nearZ == -0.5 && a.env.client && a.env.game.workspace != null && a.env.game.workspace.current == cam ? 0.1 : -cam.nearZ;
        double travel = depth + (facing > 1e-6 ? near / facing : 0);
        LuaVector o = ray.origin;
        ray = new RbxRay(new LuaVector((float) (o.x + d.x * travel), (float) (o.y + d.y * travel), (float) (o.z + d.z * travel)), d);
        a.L.pushvalueRaw(ray.toLua());
        return 1;
    }

    static int project(Args a, Camera cam, boolean screen) {
        cam.poke();
        Object v = a.required(1);
        LuaVector point = v instanceof LuaVector vec ? vec : null;
        if (point == null) throw a.fail("Unable to cast %s to Vector3", RbxEnv.typeName(a.L, v));
        double[] r = cam.project(point);
        a.L.pushvalueRaw(new LuaVector((float) r[0], (float) (r[1] - (screen && a.env.game.workspace != null && a.env.game.workspace.current == cam ? a.env.guiInset : 0)), (float) r[2]));
        a.L.lua_pushboolean(r[3] != 0);
        return 2;
    }

    static void bags(RbxEnv env, ClassDesc inst, ClassDesc svc) {
        ClassDesc starterScripts = env.register(new ClassDesc("StarterPlayerScripts", inst, false, false, e -> new Bag(e, e.cls("StarterPlayerScripts"))));
        env.register(new ClassDesc("StarterCharacterScripts", starterScripts, false, false, e -> new Bag(e, e.cls("StarterCharacterScripts"))));
        env.register(new ClassDesc("PlayerScripts", inst, false, false, e -> new Bag(e, e.cls("PlayerScripts"))));
        ClassDesc playerGui = env.register(new ClassDesc("BasePlayerGui", inst, false, false, e -> new Bag(e, e.cls("BasePlayerGui"))));
        env.register(new ClassDesc("PlayerGui", playerGui, false, false, e -> new Bag(e, e.cls("PlayerGui"))));
        env.register(new ClassDesc("Backpack", inst, true, false, e -> new Bag(e, e.cls("Backpack"))));
        ClassDesc starter = env.register(new ClassDesc("StarterPlayer", svc, false, true, e -> new StarterPlayer(e, e.cls("StarterPlayer"))));
        PlaceCharacters.register(env, starter);
        starter.property("CameraMaxZoomDistance", "float", (e, s) -> ((StarterPlayer) s).zoomMax, (e, s, v) -> {
            ((StarterPlayer) s).zoomMax = Math.max(0.5, (Double) v);
            s.changed("CameraMaxZoomDistance");
            zoom(e);
        }, Conv.FLOAT).property("CameraMinZoomDistance", "float", (e, s) -> ((StarterPlayer) s).zoomMin, (e, s, v) -> {
            ((StarterPlayer) s).zoomMin = Math.max(0.5, (Double) v);
            s.changed("CameraMinZoomDistance");
            zoom(e);
        }, Conv.FLOAT).property("CharacterWalkSpeed", "float", (e, s) -> ((StarterPlayer) s).walk, (e, s, v) -> {
            ((StarterPlayer) s).walk = Math.max(0, (Double) v);
            s.changed("CharacterWalkSpeed");
        }, Conv.FLOAT).property("CharacterJumpPower", "float", (e, s) -> ((StarterPlayer) s).jump, (e, s, v) -> {
            ((StarterPlayer) s).jump = Math.max(0, (Double) v);
            s.changed("CharacterJumpPower");
        }, Conv.FLOAT);
    }

    static void zoom(RbxEnv env) {
        if (env.view == null || env.localPlayer == null) return;
        double min = env.localPlayer.zoomMin;
        double max = env.localPlayer.zoomMax;
        if (env.game.findService("StarterPlayer") instanceof StarterPlayer starter) {
            min = Math.max(min, starter.zoomMin);
            max = Math.min(max, starter.zoomMax);
        }
        if (max < min) max = min;
        env.view.zoom(min, max);
    }

    static void input(RbxEnv env) {
        ClassDesc inst = env.cls("Instance");
        env.register(new ClassDesc("InputObject", inst, false, false, e -> new InputObject(e, e.cls("InputObject"))));
        ClassDesc obj = env.cls("InputObject");
        obj.readonly("KeyCode", "KeyCode", (e, s) -> EnumBridge.item(e, "KeyCode", ((InputObject) s).key))
            .readonly("UserInputType", "UserInputType", (e, s) -> EnumBridge.item(e, "UserInputType", ((InputObject) s).kind))
            .readonly("UserInputState", "UserInputState", (e, s) -> EnumBridge.item(e, "UserInputState", ((InputObject) s).state))
            .readonly("Position", "Vector3", (e, s) -> ((InputObject) s).position)
            .readonly("Delta", "Vector3", (e, s) -> ((InputObject) s).delta);
        ClassDesc uis = env.cls("UserInputService");
        uis.event("InputBegan", s -> s.event("InputBegan")).event("InputChanged", s -> s.event("InputChanged"))
            .event("InputEnded", s -> s.event("InputEnded")).event("JumpRequest", s -> s.event("JumpRequest"))
            .event("TextBoxFocused", s -> s.event("TextBoxFocused")).event("TextBoxFocusReleased", s -> s.event("TextBoxFocusReleased"))
            .event("WindowFocused", s -> s.event("WindowFocused")).event("WindowFocusReleased", s -> s.event("WindowFocusReleased"));
        uis.method("IsKeyDown", (e, s, a) -> {
            a.L.lua_pushboolean(Boolean.TRUE.equals(e.input.keys.get(enumArg(a, "KeyCode"))));
            return 1;
        }).method("IsMouseButtonPressed", (e, s, a) -> {
            a.L.lua_pushboolean(Boolean.TRUE.equals(e.input.buttons.get(enumArg(a, "UserInputType"))));
            return 1;
        }).method("GetMouseButtonsPressed", (e, s, a) -> {
            ArrayList<InputObject> down = new ArrayList<>();
            for (var en : e.input.buttons.entrySet()) if (Boolean.TRUE.equals(en.getValue())) {
                InputObject o = (InputObject) e.create("InputObject");
                o.kind = en.getKey();
                o.state = "Begin";
                down.add(o);
            }
            a.L.lua_createtable(down.size(), 0);
            for (int i = 0; i < down.size(); i++) {
                a.L.pushvalueRaw(down.get(i).userdata(e));
                a.L.lua_rawseti(-2, i + 1);
            }
            return 1;
        }).method("GetSupportedGamepadKeyCodes", (e, s, a) -> {
            a.L.lua_createtable(0, 0);
            return 1;
        }).method("GetDeviceAcceleration", (e, s, a) -> device(e, a, "GetDeviceAcceleration", false))
            .method("GetDeviceGravity", (e, s, a) -> device(e, a, "GetDeviceGravity", false))
            .method("GetDeviceRotation", (e, s, a) -> device(e, a, "GetDeviceRotation", true))
            .method("GetKeysPressed", (e, s, a) -> {
            ArrayList<InputObject> down = new ArrayList<>();
            for (var en : e.input.keys.entrySet()) if (Boolean.TRUE.equals(en.getValue())) {
                InputObject o = (InputObject) e.create("InputObject");
                o.key = en.getKey();
                o.kind = "Keyboard";
                o.state = "Begin";
                down.add(o);
            }
            a.L.lua_createtable(down.size(), 0);
            for (int i = 0; i < down.size(); i++) {
                a.L.pushvalueRaw(down.get(i).userdata(e));
                a.L.lua_rawseti(-2, i + 1);
            }
            return 1;
        }).method("GetMouseLocation", (e, s, a) -> {
            a.L.pushvalueRaw(new RbxVector2((float) e.input.x, (float) e.input.y).toLua());
            return 1;
        }).method("GetMouseDelta", (e, s, a) -> {
            a.L.pushvalueRaw(new RbxVector2((float) (e.input.frameDx * e.input.sensitivity), (float) (e.input.frameDy * e.input.sensitivity)).toLua());
            return 1;
        }).method("GetFocusedTextBox", (e, s, a) -> {
            GuiClasses.GuiInstance f=GuiClasses.focusedBox(e);
            if(f==null||f.destroyed())a.L.lua_pushnil();
            else a.L.pushvalueRaw(f.userdata(e));
            return 1;
        });
        uis.members.put("MouseBehavior", new ClassDesc.Property("MouseBehavior", "MouseBehavior",
            (e, s) -> EnumBridge.item(e, "MouseBehavior", e.input.behavior),
            (e, s, v) -> {
                e.input.behavior = (String) v;
                e.input.hintBehavior = "Default".equals(e.input.behavior);
                s.changed("MouseBehavior");
                cursor(e);
            }, (e, p, v) -> EnumBridge.name(e, "MouseBehavior", p, v), true, true));
        uis.property("MouseIconEnabled", "bool", (e, s) -> e.input.icon, (e, s, v) -> {
            e.input.icon = (Boolean) v;
            e.input.hintIcon = e.input.icon;
            s.changed("MouseIconEnabled");
            cursor(e);
        }, Conv.BOOL).readonly("MouseEnabled", "bool", (e, s) -> true).readonly("KeyboardEnabled", "bool", (e, s) -> true)
            .readonly("TouchEnabled", "bool", (e, s) -> false).readonly("GamepadEnabled", "bool", (e, s) -> e.view != null && e.view.gamepad())
            .property("MouseDeltaSensitivity", "float", (e, s) -> e.input.sensitivity, (e, s, v) -> {
                e.input.sensitivity = Math.max(0, (Double) v);
                s.changed("MouseDeltaSensitivity");
            }, Conv.FLOAT);
    }

    static void cursor(RbxEnv env) {
        if (env.view != null) env.view.cursor(env.input.behavior, env.input.icon);
    }

    static int device(RbxEnv env, Args a, String name, boolean rotation) {
        if (!env.client) throw a.fail("%s data can only be used from local scripts", name);
        InputObject o = (InputObject) env.create("InputObject");
        o.state = "Change";
        a.L.pushvalueRaw(o.userdata(env));
        if (!rotation) return 1;
        a.L.pushvalueRaw(com.roblocraft.luau.env.types.RbxCFrame.IDENTITY.toLua());
        return 2;
    }

    static String enumArg(Args a, String enumName) {
        Object v = a.get(1);
        if (v == null) throw a.fail("Argument 1 missing or nil");
        RbxEnumItem item = RbxEnumItem.resolve(com.roblocraft.luau.env.types.RbxEnum.get(enumName), v);
        if (item != null) return item.name;
        RbxEnumItem other = RbxEnumItem.from(v);
        throw a.fail("Unable to cast %s to %s", other != null ? other.enumName : RbxEnv.typeName(a.L, v), enumName);
    }

    static String code(Object v) {
        RbxEnumItem item = RbxEnumItem.from(v);
        if (item != null) return item.name;
        return v instanceof String s ? s : "Unknown";
    }

    static void actions(RbxEnv env) {
        ClassDesc cas = env.cls("ContextActionService");
        cas.method("BindAction", (e, s, a) -> bind(e, a, 2000, 4))
            .method("BindActionAtPriority", (e, s, a) -> bind(e, a, (int) a.number(4), 5))
            .method("UnbindAction", (e, s, a) -> {
                String name = a.string(1);
                e.input.actions.removeIf(b -> b.name.equals(name));
                return 0;
            }).method("UnbindAllActions", (e, s, a) -> {
                e.input.actions.clear();
                return 0;
            }).method("GetAllBoundActionInfo", (e, s, a) -> {
                a.L.lua_createtable(0, e.input.actions.size());
                for (InputHub.Bound b : e.input.actions) {
                    actionInfo(e, a, b);
                    a.L.lua_setfield(-2, b.name);
                }
                return 1;
            }).method("GetBoundActionInfo", (e, s, a) -> {
                String name = a.string(1);
                for (InputHub.Bound b : e.input.actions) if (b.name.equals(name)) {
                    actionInfo(e, a, b);
                    return 1;
                }
                a.L.lua_createtable(0, 0);
                return 1;
            }).method("SetTitle", (e, s, a) -> actionText(e, a, 0))
            .method("SetDescription", (e, s, a) -> actionText(e, a, 1))
            .method("SetImage", (e, s, a) -> actionText(e, a, 2))
            .method("SetPosition", (e, s, a) -> 0)
            .method("GetButton", (e, s, a) -> {
                a.L.lua_pushnil();
                return 1;
            });
    }

    static int actionText(RbxEnv env, Args a, int field) {
        String name = a.string(1);
        String value = a.string(2);
        for (InputHub.Bound b : env.input.actions) if (b.name.equals(name)) {
            if (field == 0) b.title = value;
            else if (field == 1) b.description = value;
            else b.image = value;
        }
        return 0;
    }

    static void actionInfo(RbxEnv env, Args a, InputHub.Bound b) {
        a.L.lua_createtable(0, 6);
        a.L.lua_pushnumber(b.priority);
        a.L.lua_setfield(-2, "priorityLevel");
        int stack = b.priority == 2000 ? 13 : 1;
        for (InputHub.Bound o : env.input.actions) if (o != b && o.priority == b.priority && o.order < b.order) stack++;
        a.L.lua_pushnumber(stack);
        a.L.lua_setfield(-2, "stackOrder");
        if (b.title != null) {
            a.L.lua_pushstring(b.title);
            a.L.lua_setfield(-2, "title");
        }
        if (b.description != null) {
            a.L.lua_pushstring(b.description);
            a.L.lua_setfield(-2, "description");
        }
        if (b.image != null) {
            a.L.lua_pushstring(b.image);
            a.L.lua_setfield(-2, "image");
        }
        if (b.keys.isEmpty() && b.types.isEmpty()) return;
        a.L.lua_createtable(b.keys.size() + b.types.size(), 0);
        int n = 1;
        for (String k : b.keys) {
            a.L.pushvalueRaw(RbxEnumItem.get("KeyCode", k).toLua());
            a.L.lua_rawseti(-2, n++);
        }
        for (String t : b.types) {
            a.L.pushvalueRaw(RbxEnumItem.get("UserInputType", t).toLua());
            a.L.lua_rawseti(-2, n++);
        }
        a.L.lua_setfield(-2, "inputTypes");
    }

    static int bind(RbxEnv env, Args a, int priority, int from) {
        a.need(3);
        String name = a.string(1);
        Object fn = a.required(2);
        if (!(fn instanceof com.roblocraft.luau.vm.Closure)) throw a.fail("Unable to cast %s to Function", RbxEnv.typeName(a.L, fn));
        if (!env.client) throw a.fail("ContextActionService:BindAction can only be called from a local script");
        boolean touch = a.bool(3, false);
        ArrayList<String> keys = new ArrayList<>();
        ArrayList<String> types = new ArrayList<>();
        for (int i = from; i <= a.count(); i++) {
            Object v = a.get(i);
            RbxEnumItem item = RbxEnumItem.from(v);
            if (item == null && v instanceof String text) {
                RbxEnumItem key = com.roblocraft.luau.env.types.RbxEnum.get("KeyCode").item(text.toUpperCase(java.util.Locale.ROOT));
                if (key != null) keys.add(key.name);
                continue;
            }
            if (item != null && "KeyCode".equals(item.enumName)) keys.add(item.name);
            else if (item != null && "UserInputType".equals(item.enumName)) types.add(item.name);
            else throw a.fail("ContextActionService:BindAction called with an invalid hotkey (should be either Enum.KeyCode, Enum.UserInputType or string)");
        }
        if (env.input.bind(env, name, fn, touch, priority, keys, types) == null)
            throw a.fail("ContextActionService action limit reached");
        return 0;
    }

    static void render(RbxEnv env) {
        ClassDesc run = env.cls("RunService");
        run.method("BindToRenderStep", (e, s, a) -> {
            a.need(3);
            if (!e.client) throw a.fail("BindToRenderStep can only be called from the client");
            String name = a.string(1);
            int priority = (int) a.number(2);
            Object fn = a.required(3);
            if (!(fn instanceof com.roblocraft.luau.vm.Closure)) throw a.fail("Unable to cast to function");
            boolean replace = false;
            for (RbxEnv.RenderStep old : e.renderSteps) if (old.name.equals(name)) replace = true;
            if (!replace && e.renderSteps.size() >= 256) throw a.fail("RunService render step limit reached");
            e.renderSteps.removeIf(step -> step.name.equals(name));
            RbxEnv.RenderStep step = new RbxEnv.RenderStep();
            step.name = name;
            step.priority = priority;
            step.order = e.input.actionOrder++;
            step.fn = fn;
            step.owner = e.currentScript();
            e.renderSteps.add(step);
            e.renderSteps.sort((p, q) -> p.priority != q.priority ? Integer.compare(p.priority, q.priority) : Long.compare(p.order, q.order));
            return 0;
        }).method("UnbindFromRenderStep", (e, s, a) -> {
            String name = a.string(1);
            boolean removed = e.renderSteps.removeIf(step -> step.name.equals(name));
            if (!removed) e.output.warn(name + " is not bound", e.currentScript());
            return 0;
        });
    }

    static void mouse(RbxEnv env) {
        ClassDesc inst = env.cls("Instance");
        ClassDesc c = env.register(new ClassDesc("Mouse", inst, false, false, e -> new Mouse(e, e.cls("Mouse"))));
        env.register(new ClassDesc("PlayerMouse", c, false, false, e -> new Mouse(e, e.cls("PlayerMouse"))));
        c.readonly("Hit", "CFrame", (e, s) -> ((Mouse) s).pick().hit.toLua())
            .readonly("Target", "Instance", (e, s) -> Classes.ud(e, ((Mouse) s).pick().target))
            .property("TargetFilter", "Instance", (e, s) -> Classes.ud(e, ((Mouse) s).targetFilter), (e, s, v) -> {
                ((Mouse) s).targetFilter = (Instance) v;
                s.changed("TargetFilter");
            }, Conv.instance(null))
            .readonly("TargetSurface", "NormalId", (e, s) -> EnumBridge.item(e, "NormalId", ((Mouse) s).pick().surface))
            .readonly("Origin", "CFrame", (e, s) -> ((Mouse) s).pick().origin.toLua())
            .readonly("UnitRay", "Ray", (e, s) -> ((Mouse) s).pick().unit.toLua())
            .readonly("X", "int", (e, s) -> mousePick((Mouse) s).x)
            .readonly("Y", "int", (e, s) -> mousePick((Mouse) s).y - (e.client ? e.guiInset : 0))
            .readonly("ViewSizeX", "int", (e, s) -> mousePick((Mouse) s).viewX)
            .readonly("ViewSizeY", "int", (e, s) -> mousePick((Mouse) s).viewY)
            .property("Icon", "string", (e, s) -> ((Mouse) s).icon, (e, s, v) -> {
                ((Mouse) s).icon = (String) v;
                s.changed("Icon");
            }, Conv.STRING);
        for (String ev : new String[] {"Button1Down", "Button1Up", "Button2Down", "Button2Up", "Move", "WheelForward", "WheelBackward", "Idle", "KeyDown", "KeyUp"})
            c.event(ev, s -> s.event(ev));
    }

    static Mouse.Pick mousePick(Mouse m) {
        if (m.env.view != null) {
            Mouse.Pick c = m.env.view.mouseCursor();
            if (c != null) return c;
        }
        return m.pick();
    }

}
