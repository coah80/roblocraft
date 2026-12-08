package com.roblocraft.luau.env;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.roblocraft.luau.env.types.RbxBrickColor;
import com.roblocraft.luau.env.types.RbxCFrame;
import com.roblocraft.luau.env.types.RbxEnum;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.env.types.RbxFont;
import com.roblocraft.luau.env.types.RbxSecurityCapabilities;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.luau.vm.LuaVector;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

final class StubApis {
    private static final double NETWORK_PING = .0003;
    private static final String STATUSES = "_Statuses";

    private StubApis() {}

    static void register(RbxEnv env) {
        ClassDesc instance = env.cls("Instance");
        if (instance != null) instance.alias("isA", "IsA");
        player(env);
        parts(env);
        humanoid(env);
        settings(env);
        gui(env);
        camera(env);
        run(env);
        assets(env);
        market(env);
        users(env);
        groups(env);
        reflection(env);
        misc(env);
    }

    private static void misc(RbxEnv env) {
        ClassDesc localization = env.cls("LocalizationService");
        if (localization != null) localization.method("GetCorescriptLocalizations", (e, s, a) -> a.push(new LuaTable(a.L, 0, 0)));
        ClassDesc text = env.cls("TextService");
        if (text != null) text.yielding("GetTextSizeOffsetAsync", (e, s, a) -> {
            a.need(2);
            if (a.get(1) instanceof String size && !size.trim().matches("-?[0-9.]+")) throw a.fail("Unable to cast string to int");
            Object font = a.get(2);
            if (RbxFont.from(font) == null) throw a.fail("Unable to cast %s to Font", RbxEnumItem.from(font) != null ? "Font" : RbxEnv.typeName(a.L, font));
            return a.push(0.0);
        });
    }

    private static void error(ClassDesc c, String name, String text, boolean yields) {
        if (c != null) c.members.put(name, new ClassDesc.Method(name, (e, s, a) -> { throw a.fail("%s", text); }, yields));
    }

    private static void needing(ClassDesc c, String name, int count, boolean yields) {
        if (!(c != null && c.member(name) instanceof ClassDesc.Method old)) return;
        c.members.put(name, new ClassDesc.Method(name, (e, s, a) -> {
            a.need(count);
            return old.body.call(e, s, a);
        }, yields));
    }

    private static void player(RbxEnv env) {
        ClassDesc c = env.cls("Player");
        c.method("GetNetworkPing", (e, s, a) -> a.push(NETWORK_PING));
        c.method("IsVerified", (e, s, a) -> a.push(Boolean.FALSE));
        c.method("IsBestFriendsWith", (e, s, a) -> {
            a.need(1);
            a.number(1);
            return a.push(Boolean.FALSE);
        });
        c.method("GetCameraState", StubApis::cameraState);
        error(c, "GetData", "Player:GetData() is not yet enabled!", false);
        error(c, "GetFriendsInServerAsync", "Not Implemented", true);
        error(c, "GetFriendsWhoPlayedAsync", "GetFriendsWhoPlayedAsync request failed", true);
        c.yielding("GetFriendsInUniverseAsync", (e, s, a) -> a.push(new LuaTable(a.L, 0, 0)));
        for (String name : new String[] {"AddReplicationFocus", "RemoveReplicationFocus"}) c.method(name, (e, s, a) -> {
            a.need(1);
            if (Instance.from(a.get(1)) == null) throw a.fail("Unable to cast value to Object");
            if (!Boolean.TRUE.equals(PlaceApis.raw(e, e.workspace(), "StreamingEnabled"))) throw a.fail("Workspace.StreamingEnabled is false, cannot %s", name);
            return 0;
        });
        c.method("ClearCharacterAppearance", (e, s, a) -> {
            Model model = ((Player) s).character;
            if (model == null) return 0;
            for (Instance child : new ArrayList<>(model.children()))
                if (child.isA("Accoutrement") || child.isA("Clothing") || child.isA("ShirtGraphic") || child.isA("BodyColors") || child.isA("CharacterMesh")) child.destroy();
            return 0;
        });
        c.method("LoadCharacterAppearance", (e, s, a) -> {
            a.need(1);
            Instance item = Instance.from(a.get(1));
            if (item == null) throw a.fail("Unable to cast value to Object");
            Model model = ((Player) s).character;
            if (model != null) item.setParent(model);
            return 0;
        });
        ClassDesc.MethodBody withDescription = (e, s, a) -> {
            a.need(1);
            Instance description = Instance.from(a.get(1));
            if (description == null) throw a.fail("Unable to cast value to Object");
            if (!description.isA("HumanoidDescription")) throw a.fail("Unable to cast to HumanoidDescription");
            if (s.cls.member("LoadCharacter") instanceof ClassDesc.Method load) load.body.call(e, s, a);
            Humanoid humanoid = ((Player) s).humanoid();
            return humanoid == null ? 0 : HumanoidDescriptions.prepare(e, a, description, "R15".equals(humanoid.rigTypeName()), humanoid);
        };
        c.yielding("LoadCharacterWithHumanoidDescription", withDescription);
        c.yielding("LoadCharacterWithHumanoidDescriptionAsync", withDescription);
        c.yielding("LoadCharacterWithAvatarRulesAsync", (e, s, a) -> s.cls.member("LoadCharacter") instanceof ClassDesc.Method load ? load.body.call(e, s, a) : 0);
    }

    private static int cameraState(RbxEnv e, Instance s, Args a) {
        if (!e.inputActions.serverAuthority()) throw a.fail("GetCameraState requires Server Authority to be enabled");
        Player p = (Player) s;
        LuaTable t = new LuaTable(a.L, 0, 3);
        Camera current = e.client ? e.game.workspace.current : null;
        t.setstr(a.L, "CFrame", (current != null ? current.cframe : p.cameraCFrame).toLua());
        t.setstr(a.L, "FieldOfView", current != null ? current.fov : p.cameraFov);
        t.setstr(a.L, "ViewportSize", (current != null ? current.viewport() : p.cameraViewport).toLua());
        return a.push(t);
    }

    private static LuaVector vector(Args a, int n) {
        Object v = a.get(n);
        if (v instanceof LuaVector out) return out;
        throw a.fail("Unable to cast %s to Vector3", RbxEnv.typeName(a.L, v));
    }

    private static void parts(RbxEnv env) {
        ClassDesc c = env.cls("BasePart");
        c.method("GetVelocityAtPosition", (e, s, a) -> {
            a.need(1);
            LuaVector at = vector(a, 1), center = PartClasses.assemblyCom(e, (BasePart) s), v = ((BasePart) s).velocity, w = ((BasePart) s).angularVelocity;
            double rx = at.x - center.x, ry = at.y - center.y, rz = at.z - center.z;
            return a.push(new LuaVector(v.x + w.y * rz - w.z * ry, v.y + w.z * rx - w.x * rz, v.z + w.x * ry - w.y * rx));
        });
        c.method("TorqueToAngularAcceleration", (e, s, a) -> inertiaCall(e, a, (BasePart) s, false));
        c.method("AngularAccelerationToTorque", (e, s, a) -> inertiaCall(e, a, (BasePart) s, true));
        ClassDesc attachment = env.cls("Attachment");
        if (attachment != null) attachment.method("GetConstraints", (e, s, a) -> {
            ArrayList<Instance> out = new ArrayList<>();
            for (Joints.Link link : e.joints.all) if (link instanceof Constraints.Cn k && (k.att0 == s || k.att1 == s)) out.add(k);
            return Classes.pushList(e, a, out);
        });
        ClassDesc constraint = env.cls("Constraint");
        for (String name : new String[] {"GetDebugAppliedForce", "GetDebugAppliedTorque"}) needing(constraint, name, 1, false);
        ClassDesc body = env.cls("BodyVelocity");
        if (body != null) {
            body.method("GetLastForce", (e, s, a) -> a.push(new LuaVector(0f, 0f, 0f)));
            body.alias("lastForce", "GetLastForce");
        }
    }

    private static double[] partInertia(BasePart p, double m) {
        double x = p.sx, y = p.sy, z = p.sz;
        if ("Ball".equals(p.shape)) {
            double r = Math.min(x, Math.min(y, z)) / 2, i = .4 * m * r * r;
            return new double[] {i, i, i};
        }
        if ("Cylinder".equals(p.shape)) {
            double r = Math.min(y, z) / 2, side = m * (3 * r * r + x * x) / 12;
            return new double[] {.5 * m * r * r, side, side};
        }
        return new double[] {m * (y * y + z * z) / 12, m * (x * x + z * z) / 12, m * (x * x + y * y) / 12};
    }

    private static double[] assemblyInertia(RbxEnv e, BasePart part) {
        var assembly = e.joints.assembly(part);
        LuaVector center = PartClasses.assemblyCom(e, part);
        double[] out = new double[6];
        for (BasePart p : assembly.members) {
            double m = p.massless && p != assembly.root ? 0 : PartClasses.mass(p);
            double[] diagonal = partInertia(p, m);
            RbxCFrame f = p.cframe;
            double[][] axes = {{f.r00, f.r10, f.r20}, {f.r01, f.r11, f.r21}, {f.r02, f.r12, f.r22}};
            for (int k = 0; k < 3; k++) {
                double[] ax = axes[k];
                out[0] += diagonal[k] * ax[0] * ax[0];
                out[1] += diagonal[k] * ax[1] * ax[1];
                out[2] += diagonal[k] * ax[2] * ax[2];
                out[3] += diagonal[k] * ax[0] * ax[1];
                out[4] += diagonal[k] * ax[0] * ax[2];
                out[5] += diagonal[k] * ax[1] * ax[2];
            }
            LuaVector com = PartClasses.worldCenterOfMass(p);
            double dx = com.x - center.x, dy = com.y - center.y, dz = com.z - center.z;
            out[0] += m * (dy * dy + dz * dz);
            out[1] += m * (dx * dx + dz * dz);
            out[2] += m * (dx * dx + dy * dy);
            out[3] -= m * dx * dy;
            out[4] -= m * dx * dz;
            out[5] -= m * dy * dz;
        }
        return out;
    }

    private static double[] timesInertia(double[] i, double x, double y, double z) {
        return new double[] {i[0] * x + i[3] * y + i[4] * z, i[3] * x + i[1] * y + i[5] * z, i[4] * x + i[5] * y + i[2] * z};
    }

    private static double[] solveInertia(double[] i, double x, double y, double z) {
        double c00 = i[1] * i[2] - i[5] * i[5], c01 = i[4] * i[5] - i[3] * i[2], c02 = i[3] * i[5] - i[1] * i[4];
        double det = i[0] * c00 + i[3] * c01 + i[4] * c02;
        double c11 = i[0] * i[2] - i[4] * i[4], c12 = i[3] * i[4] - i[0] * i[5], c22 = i[0] * i[1] - i[3] * i[3];
        return new double[] {(c00 * x + c01 * y + c02 * z) / det, (c01 * x + c11 * y + c12 * z) / det, (c02 * x + c12 * y + c22 * z) / det};
    }

    private static int inertiaCall(RbxEnv e, Args a, BasePart part, boolean toTorque) {
        a.need(1);
        LuaVector in = vector(a, 1), spin = a.get(2) == null ? new LuaVector(0f, 0f, 0f) : vector(a, 2);
        if (!part.inWorld() || e.joints.assembly(part).grounded) {
            float fill = toTorque ? Float.POSITIVE_INFINITY : 0f;
            return a.push(new LuaVector(fill, fill, fill));
        }
        double[] i = assemblyInertia(e, part), iw = timesInertia(i, spin.x, spin.y, spin.z);
        double gx = spin.y * iw[2] - spin.z * iw[1], gy = spin.z * iw[0] - spin.x * iw[2], gz = spin.x * iw[1] - spin.y * iw[0];
        double[] out;
        if (toTorque) {
            out = timesInertia(i, in.x, in.y, in.z);
            out = new double[] {out[0] + gx, out[1] + gy, out[2] + gz};
        } else out = solveInertia(i, in.x - gx, in.y - gy, in.z - gz);
        return a.push(new LuaVector((float) out[0], (float) out[1], (float) out[2]));
    }

    @SuppressWarnings("unchecked")
    static final String RIG_STATUS = "m5:rigStatus";

    private static List<Object> statuses(Instance s) {
        return s.gen.get(STATUSES) instanceof List<?> l ? (List<Object>) l : List.of();
    }

    private static boolean addStatus(Instance s, Object status, String event, Object arg) {
        List<Object> have = statuses(s);
        if (!s.gen.containsKey(RIG_STATUS) || have.contains(status)) return false;
        ArrayList<Object> next = new ArrayList<>(have);
        next.add(status);
        s.gen.put(STATUSES, List.copyOf(next));
        s.event(event).fire(arg);
        return true;
    }

    private static boolean removeStatus(Instance s, Object status, String event, Object arg) {
        List<Object> have = statuses(s);
        if (!have.contains(status)) return false;
        ArrayList<Object> next = new ArrayList<>(have);
        next.remove(status);
        s.gen.put(STATUSES, List.copyOf(next));
        s.event(event).fire(arg);
        return true;
    }

    private static RbxEnumItem status(Args a) {
        Object v = a.get(1);
        RbxEnumItem item = v == null ? RbxEnumItem.get("Status", "Poison") : RbxEnumItem.resolve(RbxEnum.get("Status"), v);
        if (item == null) throw a.fail("Unable to cast %s to token", RbxEnv.typeName(a.L, v));
        return item;
    }

    private static void humanoid(RbxEnv env) {
        ClassDesc c = env.cls("Humanoid");
        c.method("AddStatus", (e, s, a) -> {
            RbxEnumItem item = status(a);
            return a.push(addStatus(s, item, "StatusAdded", item.toLua()));
        });
        c.method("RemoveStatus", (e, s, a) -> {
            RbxEnumItem item = status(a);
            return a.push(removeStatus(s, item, "StatusRemoved", item.toLua()));
        });
        c.method("HasStatus", (e, s, a) -> a.push(statuses(s).contains(status(a))));
        c.method("AddCustomStatus", (e, s, a) -> {
            String name = a.string(1);
            return a.push(addStatus(s, name, "CustomStatusAdded", name));
        });
        c.method("RemoveCustomStatus", (e, s, a) -> {
            String name = a.string(1);
            return a.push(removeStatus(s, name, "CustomStatusRemoved", name));
        });
        c.method("HasCustomStatus", (e, s, a) -> a.push(statuses(s).contains(a.string(1))));
        c.method("GetStatuses", (e, s, a) -> {
            List<Object> have = statuses(s);
            LuaTable t = new LuaTable(a.L, have.size(), 0);
            for (int i = 0; i < have.size(); i++) t.setnum(a.L, i + 1, have.get(i) instanceof RbxEnumItem item ? item.toLua() : have.get(i));
            return a.push(t);
        });
        c.method("GetRelativeVelocityAtFloor", (e, s, a) -> {
            BasePart root = ((Humanoid) s).rootPart();
            return a.push(root == null ? new LuaVector(0f, 0f, 0f) : root.velocity);
        });
        c.yielding("PlayEmote", StubApis::playEmote);
        c.yielding("PlayEmoteAsync", StubApis::playEmote);
        c.method("ReplaceBodyPartR15", (e, s, a) -> {
            a.need(2);
            if (!(Instance.from(a.get(2)) instanceof BasePart part)) throw a.fail("Unable to cast value to Object");
            RbxEnumItem which = RbxEnumItem.resolve(RbxEnum.get("BodyPartR15"), a.get(1));
            Instance model = s.parent();
            if (which == null || model == null) return a.push(Boolean.FALSE);
            String name = which.name.equals("RootPart") ? "HumanoidRootPart" : which.name;
            Instance old = model.findFirstChild(name, false);
            if (old == null) return a.push(Boolean.FALSE);
            part.setName(name);
            old.setParent(null);
            part.setParent(model);
            if (s.cls.member("BuildRigFromAttachments") instanceof ClassDesc.Method rebuild) rebuild.body.call(e, s, a);
            return a.push(Boolean.TRUE);
        });
        ClassDesc description = env.cls("HumanoidDescription");
        description.method("AddEmote", (e, s, a) -> {
            a.need(2);
            JsonObject emotes = emotes(s);
            JsonArray ids = emotes.has(a.string(1)) ? emotes.getAsJsonArray(a.string(1)) : new JsonArray();
            ids.add(a.number(2));
            emotes.add(a.string(1), ids);
            s.gen.put("_Emotes", emotes.toString());
            s.event("EmotesChanged").fire();
            return 0;
        });
        description.method("RemoveEmote", (e, s, a) -> {
            a.need(1);
            JsonObject emotes = emotes(s);
            emotes.remove(a.string(1));
            s.gen.put("_Emotes", emotes.toString());
            s.event("EmotesChanged").fire();
            return 0;
        });
    }

    private static JsonObject emotes(Instance description) {
        try {
            JsonElement parsed = JsonParser.parseString(String.valueOf(description.gen.getOrDefault("_Emotes", "{}")));
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
        } catch (RuntimeException ex) {
            return new JsonObject();
        }
    }

    private static int playEmote(RbxEnv e, Instance s, Args a) {
        a.need(1);
        String name = a.string(1);
        Instance description = ((Humanoid) s).findFirstChild("HumanoidDescription", false);
        if (description == null) description = HumanoidDescriptions.appliedTo((Humanoid) s);
        JsonObject emotes = description == null ? new JsonObject() : emotes(description);
        if (!emotes.has(name) || !emotes.get(name).isJsonArray() || emotes.getAsJsonArray(name).isEmpty()) throw a.fail("No emote exists with name %s", name);
        Instance model = s.parent(), animate = model == null ? null : model.findFirstChild("Animate", false), bindable = animate == null ? null : animate.findFirstChild("PlayEmote", false);
        if (bindable == null || bindable.callback == null) return a.push(Boolean.FALSE);
        Instance animation = e.create("Animation");
        if (animation.cls.member("AnimationId") instanceof ClassDesc.Property id) MetaFile.assign(e, animation, id, "rbxassetid://" + emotes.getAsJsonArray(name).get(0).getAsLong());
        Object[] out = PlatformServices.call(e, bindable.callback, new Object[] {animation.userdata(e)});
        return a.push(out.length > 0 && out[0] instanceof Boolean played ? played : Boolean.FALSE);
    }

    private static void settings(RbxEnv env) {
        ClassDesc options = env.cls("TeleportOptions");
        if (options != null) {
            options.method("GetTeleportData", (e, s, a) -> a.push(s.gen.get("_TeleportData")));
            options.method("SetTeleportData", (e, s, a) -> {
                s.gen.put("_TeleportData", a.get(1));
                return 0;
            });
        }
        ClassDesc user = env.cls("UserGameSettings");
        if (user != null) {
            user.method("InStudioMode", (e, s, a) -> a.push(Boolean.TRUE));
            user.method("GetOnboardingCompleted", (e, s, a) -> a.push(Boolean.TRUE.equals(s.gen.get("onboarding:" + a.string(1)))));
            user.method("SetOnboardingCompleted", (e, s, a) -> {
                s.gen.put("onboarding:" + a.string(1), Boolean.TRUE);
                return 0;
            });
        }
        ClassDesc collections = env.cls("CollectionService");
        if (collections != null) {
            error(collections, "CreateCollection", "Collections are not enabled", false);
            collections.method("GetCollections", (e, s, a) -> {
                throw a.fail("Argument 1 missing or nil");
            });
        }
        ClassDesc content = env.cls("ContentProvider");
        if (content != null) content.method("GetAssetFetchStatusChangedSignal", (e, s, a) -> {
            a.need(1);
            return a.push(s.event("AssetFetchStatusChanged:" + a.string(1)).userdata());
        });
        ClassDesc model = env.cls("DataModel");
        if (model != null) {
            model.method("GetMessage", (e, s, a) -> a.push(""));
            model.method("IsGearTypeAllowed", (e, s, a) -> a.push(Boolean.FALSE));
        }
        ClassDesc sound = env.cls("SoundService");
        if (sound != null) sound.method("GetMixerTime", (e, s, a) -> a.push(e.scheduler.gameTime()));
        ClassDesc locale = env.cls("LocalizationService");
        if (locale != null) {
            locale.yielding("GetTranslatorForPlayerAsync", (e, s, a) -> {
                a.need(1);
                throw a.fail("Publishing the game is required to use GetTranslatorForPlayerAsync API.");
            });
            locale.method("GetTranslatorForPlayer", (e, s, a) -> Localization.translator(e, a, null, "en-us"));
            locale.method("GetTableEntries", (e, s, a) -> {
                LuaTable list = new LuaTable(a.L, 1, 0);
                list.setnum(a.L, 1, new LuaTable(a.L, 0, 0));
                return a.push(list);
            });
        }
    }

    private static void gui(RbxEnv env) {
        ClassDesc c = env.cls("GuiService");
        if (c != null) {
            c.method("GetEmotesMenuOpen", (e, s, a) -> a.push(Boolean.TRUE.equals(s.gen.get("_EmotesMenuOpen"))));
            c.method("SetEmotesMenuOpen", (e, s, a) -> {
                s.gen.put("_EmotesMenuOpen", Boolean.TRUE.equals(a.get(1)));
                return 0;
            });
            c.method("Select", (e, s, a) -> {
                a.need(1);
                Instance target = Instance.from(a.get(1));
                boolean inGui = false;
                for (Instance p = target; p != null && !inGui; p = p.parent()) inGui = p.isA("BasePlayerGui");
                if (!inGui) throw a.fail("Calling GuiService:Select() on an instance that is not a descendant of a BasePlayerGui");
                return 0;
            });
            error(c, "SendNotification", "GuiService:SendNotification is not yet enabled!", false);
            error(c, "DismissNotification", "GuiService:DismissNotification is not yet enabled!", false);
        }
        ClassDesc input = env.cls("UserInputService");
        if (input != null) input.method("IsNavigationGamepad", (e, s, a) -> a.push(Boolean.TRUE));
    }

    private static void camera(RbxEnv env) {
        ClassDesc c = env.cls("Camera");
        c.method("ZoomToExtents", (e, s, a) -> {
            a.need(2);
            RbxCFrame center = RbxCFrame.from(a.get(1));
            LuaVector size = vector(a, 2);
            if (center == null) throw a.fail("Unable to cast %s to CoordinateFrame", RbxEnv.typeName(a.L, a.get(1)));
            double hx = (Math.abs(center.r00) * size.x + Math.abs(center.r01) * size.y + Math.abs(center.r02) * size.z) / 2;
            double hy = (Math.abs(center.r10) * size.x + Math.abs(center.r11) * size.y + Math.abs(center.r12) * size.z) / 2;
            double hz = (Math.abs(center.r20) * size.x + Math.abs(center.r21) * size.y + Math.abs(center.r22) * size.z) / 2;
            double dist = Math.sqrt(hx * hx + hy * hy + hz * hz) / Math.sin(Math.toRadians(((Camera) s).fov / 2));
            RbxCFrame own = ((Camera) s).cframe;
            RbxCFrame placed = new RbxCFrame((float) (center.x + own.r02 * dist), (float) (center.y + own.r12 * dist), (float) (center.z + own.r22 * dist), own.r00, own.r01, own.r02, own.r10, own.r11, own.r12, own.r20, own.r21, own.r22);
            if (s.cls.member("CFrame") instanceof ClassDesc.Property p) MetaFile.assign(e, s, p, placed.toLua());
            return 0;
        });
        c.method("TiltUnits", (e, s, a) -> a.push(Boolean.TRUE));
    }

    private static void run(RbxEnv env) {
        ClassDesc c = env.cls("RunService");
        c.method("BindToAnimation", (e, s, a) -> {
            a.need(1);
            return a.push(((RunService) s).simulation(a.get(2), (int) a.optNumber(3, 2000)).connect(a.get(1), false).userdata());
        });
        error(c, "BindToSimulationParallel", "RunService:BindToSimulationParallel() is not enabled", false);
        error(c, "BindToAnimationParallel", "RunService:BindToAnimationParallel() is not enabled", false);
        ClassDesc provider = env.cls("KeyframeSequenceProvider");
        if (provider != null) {
            error(provider, "GetAnimationsAsync", "HTTP 403", true);
            error(provider, "GetAnimations", "HTTP 403", true);
            if (provider.member("RegisterKeyframeSequence") instanceof ClassDesc.Method register) {
                ClassDesc clips = env.cls("AnimationClipProvider");
                if (clips != null) {
                    clips.members.put("RegisterAnimationClip", new ClassDesc.Method("RegisterAnimationClip", register.body, false));
                    error(clips, "RegisterActiveAnimationClip", "Usage error: RegisterActiveKeyframeSequence can only be used in Solo mode.", false);
                    error(clips, "GetAnimations", "HTTP 403", true);
                    error(clips, "GetAnimationsAsync", "HTTP 403", true);
                    if (provider.member("GetKeyframeSequenceAsync") instanceof ClassDesc.Method get) clips.members.put("GetAnimationClipAsync", new ClassDesc.Method("GetAnimationClipAsync", (e, s, a) -> {
                        if (a.get(1) instanceof Number) throw a.fail("Unable to cast double to ContentId");
                        return get.body.call(e, s, a);
                    }, true));
                }
            }
        }
    }

    private static void assets(RbxEnv env) {
        ClassDesc c = env.cls("AssetService");
        if (c == null) return;
        ClassDesc insert = env.cls("InsertService");
        if (insert != null && insert.member("LoadAsset") instanceof ClassDesc.Method load) c.members.put("LoadAssetAsync", new ClassDesc.Method("LoadAssetAsync", (e, s, a) -> {
            a.need(1);
            return load.body.call(e, s, a);
        }, true));
        error(c, "SavePlaceAsync", "Game:SavePlace placeID is not valid!", true);
        c.yielding("CreatePlaceAsync", (e, s, a) -> {
            throw a.fail("%s", e.client ? "CreatePlaceAsync can only be called from a server script, aborting create function" : "CreatePlaceAsync called on a Place with id <= 0, place should be opened with Edit button to access CreatePlace");
        });
        c.yielding("GetAudioMetadataAsync", (e, s, a) -> {
            a.need(1);
            if (!(a.get(1) instanceof LuaTable ids)) throw a.fail("Unable to cast %s to Array", RbxEnv.typeName(a.L, a.get(1)));
            LuaTable out = new LuaTable(a.L, ids.getn(), 0);
            for (int i = 1; i <= ids.getn(); i++) {
                LuaTable row = new LuaTable(a.L, 0, 1);
                row.setstr(a.L, "AssetId", ids.getnum(i) instanceof Number id ? Long.toString(id.longValue()) : ids.getnum(i));
                out.setnum(a.L, i, row);
            }
            return a.push(out);
        });
    }

    private static void market(RbxEnv env) {
        ClassDesc c = env.cls("MarketplaceService");
        if (c != null) {
            error(c, "GetPassOwnershipAsync", "MarketplaceService:GetPassOwnershipAsync() is not enabled", true);
            error(c, "GetUserSubscriptionStatusAsync", "Invalid SubscriptionId", true);
            error(c, "GetUserSubscriptionDetailsAsync", "Invalid SubscriptionId", true);
            error(c, "GetUserSubscriptionPaymentHistoryAsync", "Invalid SubscriptionId", true);
            error(c, "GetRobloxSubscriptionDetailsAsync", "SubscriptionRequest::listAvailableSubscriptionProductsAsync failed because: HTTP 403 (Forbidden)", true);
            for (String name : new String[] {"CanUsersTransferRobuxAsync", "BindReceiptHandler"}) needing(c, name, 2, true);
            for (String name : new String[] {"RankProductsAsync", "RecommendTopProductsAsync"}) needing(c, name, 1, true);
            c.yielding("GetUsersPriceLevelsAsync", (e, s, a) -> {
                if (e.client) throw a.fail("MarketplaceService:GetUsersPriceLevelsAsync() can only be called on the server");
                a.need(1);
                if (!(a.get(1) instanceof LuaTable ids)) throw a.fail("Unable to cast %s to Array", RbxEnv.typeName(a.L, a.get(1)));
                LuaTable out = new LuaTable(a.L, ids.getn(), 0);
                for (int i = 1; i <= ids.getn(); i++) {
                    LuaTable row = new LuaTable(a.L, 0, 2);
                    row.setstr(a.L, "PriceLevel", 1000.0);
                    row.setstr(a.L, "UserId", ids.getnum(i));
                    out.setnum(a.L, i, row);
                }
                return a.push(out);
            });
        }
        ClassDesc badges = env.cls("BadgeService");
        if (badges != null) {
            needing(badges, "GetUserBadgesAsync", 2, true);
            badges.method("IsLegal", (e, s, a) -> a.push(Boolean.TRUE));
            badges.yielding("IsDisabled", (e, s, a) -> {
                if (e.client) return a.push(Boolean.TRUE);
                throw a.fail("badgeId is invalid or does not exist.");
            });
        }
    }

    private static void users(RbxEnv env) {
        ClassDesc c = env.cls("UserService");
        if (c != null) {
            c.yielding("GetUserInfosByUserIdsAsync", StubApis::userInfos);
            c.yielding("GetUserFromGlobalUserIdAsync", (e, s, a) -> {
                throw a.fail("%s", e.client ? "UserService: GetUserFromGlobalUserIdAsync can only be called from the server" : "UserService: GetUserFromGlobalUserIdAsync requires a valid universeId");
            });
        }
        ClassDesc players = env.cls("Players");
        players.yielding("GetFriendsAsync", (e, s, a) -> {
            a.need(1);
            if (a.get(1) instanceof String) throw a.fail("Unable to cast string to User");
            a.number(1);
            return a.pushInstance(new DataStores.PageInst(e, e.cls("FriendPages"), List.of(), 0, 50, (args, item) -> args.push(item)));
        });
        players.yielding("GetCharacterAppearanceInfoAsync", StubApis::appearanceInfo);
    }

    private static int userInfos(RbxEnv e, Instance s, Args a) {
        a.need(1);
        if (!(a.get(1) instanceof LuaTable ids)) throw a.fail("Unable to cast %s to Array", RbxEnv.typeName(a.L, a.get(1)));
        JsonArray wanted = new JsonArray();
        ArrayList<Long> order = new ArrayList<>();
        for (int i = 1; i <= ids.getn(); i++) {
            if (!(ids.getnum(i) instanceof Double id)) throw a.fail("UserService: invalid userId(s) given. Please make sure they are of number type");
            wanted.add(id.longValue());
            order.add(id.longValue());
        }
        if (order.isEmpty()) return a.push(new LuaTable(a.L, 0, 0));
        JsonObject body = new JsonObject();
        body.add("userIds", wanted);
        body.addProperty("excludeBannedUsers", false);
        return PlatformServices.remotePost(e, a, "https://users.roblox.com/v1/users", body.toString(), json -> userRows(a, json, order), () -> new LuaTable(a.L, 0, 0));
    }

    private static LuaTable userRows(Args a, String json, List<Long> order) {
        LuaTable out = new LuaTable(a.L, order.size(), 0);
        try {
            int next = 1;
            JsonArray data = JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("data");
            for (long wanted : order) for (JsonElement element : data) {
                JsonObject row = element.getAsJsonObject();
                if (row.get("id").getAsLong() != wanted) continue;
                LuaTable info = new LuaTable(a.L, 0, 4);
                info.setstr(a.L, "Id", (double) wanted);
                info.setstr(a.L, "Username", PlatformServices.luaText(row.get("name").getAsString()));
                info.setstr(a.L, "DisplayName", PlatformServices.luaText(row.get("displayName").getAsString()));
                info.setstr(a.L, "HasVerifiedBadge", row.has("hasVerifiedBadge") && row.get("hasVerifiedBadge").getAsBoolean());
                out.setnum(a.L, next++, info);
                break;
            }
        } catch (RuntimeException ignored) {}
        return out;
    }

    private static int appearanceInfo(RbxEnv e, Instance s, Args a) {
        a.need(1);
        if (a.get(1) instanceof String) throw a.fail("Unable to cast string to User");
        long id = (long) a.number(1);
        return PlatformServices.remoteTable(e, a, "https://avatar.roblox.com/v1/users/" + id + "/avatar", json -> appearanceTable(a, json), () -> new LuaTable(a.L, 0, 0));
    }

    private static LuaTable appearanceTable(Args a, String json) {
        LuaTable out = new LuaTable(a.L, 0, 8);
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            for (String key : new String[] {"assets", "bodyColors", "scales", "emotes", "playerAvatarType", "defaultShirtApplied", "defaultPantsApplied"})
                if (root.has(key)) out.setstr(a.L, key, PlatformServices.jsonValue(a.L, root.get(key)));
            if (root.has("bodyColors")) out.setstr(a.L, "bodyColor3s", bodyColor3s(a, root.getAsJsonObject("bodyColors")));
        } catch (RuntimeException ignored) {}
        return out;
    }

    private static LuaTable bodyColor3s(Args a, JsonObject ids) {
        LuaTable out = new LuaTable(a.L, 0, 6);
        for (Map.Entry<String, JsonElement> row : ids.entrySet()) {
            if (!row.getKey().endsWith("ColorId")) continue;
            String part = row.getKey().substring(0, row.getKey().length() - "ColorId".length());
            out.setstr(a.L, part + "Color3", RbxBrickColor.byNumber(row.getValue().getAsInt()).color.toLua());
        }
        return out;
    }

    private static void groups(RbxEnv env) {
        ClassDesc c = env.cls("GroupService");
        if (c == null) return;
        for (String[] kind : new String[][] {{"GetAlliesAsync", "allies"}, {"GetEnemiesAsync", "enemies"}}) c.yielding(kind[0], (e, s, a) -> {
            a.need(1);
            long id = (long) a.number(1);
            return relatedGroups(e, a, id, kind[1]);
        });
        needing(c, "GetRolesInGroupAsync", 2, true);
        ClassDesc.MethodBody prompt = (e, s, a) -> {
            a.need(1);
            if (!e.client) throw a.fail("GroupService:PromptJoinAsync: Must be called on the client.");
            return 0;
        };
        c.yielding("PromptJoinAsync", prompt);
    }

    private static int relatedGroups(RbxEnv e, Args a, long id, String kind) {
        String url = "https://groups.roblox.com/v1/groups/" + id + "/relationships/" + kind + "?model.startRowIndex=0&model.maxRows=100";
        ClassDesc pages = e.cls("StandardPages");
        return PlatformServices.remoteTable(e, a, url, json -> {
            ArrayList<Object> rows = new ArrayList<>();
            try {
                for (JsonElement row : JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("relatedGroups")) rows.add(PlatformServices.groupTable(a.L, row.getAsJsonObject().get("id").getAsLong(), row.toString(), null));
            } catch (RuntimeException ignored) {}
            return new DataStores.PageInst(e, pages, rows, 0, 20, (args, item) -> args.push(item)).userdata(e);
        }, () -> new DataStores.PageInst(e, pages, List.of(), 0, 20, (args, item) -> args.push(item)).userdata(e));
    }

    private static TreeMap<String, Object> membersOf(ClassDesc c, Class<?> kind) {
        TreeMap<String, Object> out = new TreeMap<>();
        for (ClassDesc at = c; at != null; at = at.superclass)
            for (Map.Entry<String, Object> row : at.ownMembers().entrySet())
                if (kind.isInstance(row.getValue()) && Character.isUpperCase(row.getKey().charAt(0))) out.putIfAbsent(row.getKey(), at.name);
        return out;
    }

    private static LuaTable typeRow(Args a, String type) {
        LuaTable row = new LuaTable(a.L, 0, 3);
        String lower = type == null ? "void" : type.toLowerCase(Locale.ROOT);
        if (type != null && RbxEnum.get(type) != null) {
            row.setstr(a.L, "EngineType", "Enum");
            row.setstr(a.L, "EnumType", type);
            row.setstr(a.L, "ScriptType", "EnumItem");
            return row;
        }
        row.setstr(a.L, "EngineType", type == null ? "void" : type);
        row.setstr(a.L, "ScriptType", switch (lower) {
            case "float", "double", "int", "int64", "number" -> "number";
            case "bool" -> "boolean";
            case "string" -> "string";
            default -> type == null ? "nil" : type;
        });
        return row;
    }

    private static LuaTable classRow(RbxEnv e, Args a, ClassDesc c) {
        LuaTable row = new LuaTable(a.L, 0, 6), display = new LuaTable(a.L, 0, 1), permits = new LuaTable(a.L, 0, 1), subclasses = new LuaTable(a.L, 0, 0);
        display.setstr(a.L, "Category", "General");
        if (c.service) permits.setstr(a.L, "GetService", RbxSecurityCapabilities.NONE.toLua());
        else if (c.creatable) permits.setstr(a.L, "New", (isPart(c) ? new RbxSecurityCapabilities(List.of("Basic")) : RbxSecurityCapabilities.NONE).toLua());
        row.setstr(a.L, "Name", c.name);
        if (c.superclass != null) row.setstr(a.L, "Superclass", c.superclass.name);
        row.setstr(a.L, "Display", display);
        row.setstr(a.L, "Permits", permits);
        row.setstr(a.L, "Serialized", c.creatable);
        int n = 1;
        TreeMap<String, ClassDesc> sorted = new TreeMap<>();
        for (ClassDesc other : e.classes.values()) if (other.superclass == c) sorted.put(other.name, other);
        for (String name : sorted.keySet()) subclasses.setnum(a.L, n++, name);
        if (n > 1) row.setstr(a.L, "Subclasses", subclasses);
        return row;
    }

    private static boolean isPart(ClassDesc c) {
        for (ClassDesc at = c; at != null; at = at.superclass) if (at.name.equals("BasePart")) return true;
        return false;
    }

    private static void reflection(RbxEnv env) {
        ClassDesc c = env.cls("ReflectionService");
        if (c == null) return;
        c.method("GetClass", (e, s, a) -> {
            if (a.get(1) == null) throw a.fail("Argument 2 missing or nil");
            ClassDesc found = e.cls(a.string(1));
            if (found == null) {
                a.L.lua_pushnil();
                return 1;
            }
            return a.push(classRow(e, a, found));
        });
        c.method("GetClasses", (e, s, a) -> {
            ArrayList<ClassDesc> all = new ArrayList<>(e.classes.values());
            all.sort(java.util.Comparator.comparing(d -> d.name));
            LuaTable out = new LuaTable(a.L, all.size(), 0);
            for (int i = 0; i < all.size(); i++) out.setnum(a.L, i + 1, classRow(e, a, all.get(i)));
            return a.push(out);
        });
        c.method("GetPropertiesOfClass", (e, s, a) -> members(e, a, ClassDesc.Property.class, (row, name, owner, cls) -> {
            ClassDesc.Property p = (ClassDesc.Property) cls.member(name);
            LuaTable permits = new LuaTable(a.L, 0, 2), display = new LuaTable(a.L, 0, 1);
            display.setstr(a.L, "Category", "Data");
            permits.setstr(a.L, "Read", RbxSecurityCapabilities.NONE.toLua());
            if (p.setter != null) permits.setstr(a.L, "Write", RbxSecurityCapabilities.NONE.toLua());
            row.setstr(a.L, "Display", display);
            row.setstr(a.L, "Permits", permits);
            row.setstr(a.L, "Serialized", p.setter != null);
            row.setstr(a.L, "Type", typeRow(a, p.type));
        }));
        c.method("GetMethodsOfClass", (e, s, a) -> members(e, a, ClassDesc.Method.class, (row, name, owner, cls) -> {
            LuaTable permits = new LuaTable(a.L, 0, 1);
            permits.setstr(a.L, "Call", RbxSecurityCapabilities.NONE.toLua());
            row.setstr(a.L, "Display", new LuaTable(a.L, 0, 0));
            row.setstr(a.L, "Permits", permits);
            row.setstr(a.L, "Parameters", new LuaTable(a.L, 0, 0));
        }));
        c.method("GetEventsOfClass", (e, s, a) -> members(e, a, ClassDesc.Event.class, (row, name, owner, cls) -> {
            LuaTable permits = new LuaTable(a.L, 0, 1);
            permits.setstr(a.L, "Listen", RbxSecurityCapabilities.NONE.toLua());
            row.setstr(a.L, "Display", new LuaTable(a.L, 0, 0));
            row.setstr(a.L, "Permits", permits);
            row.setstr(a.L, "Parameters", new LuaTable(a.L, 0, 0));
        }));
    }

    private interface MemberRow {
        void fill(LuaTable row, String name, String owner, ClassDesc cls);
    }

    private static int members(RbxEnv e, Args a, Class<?> kind, MemberRow fill) {
        if (a.get(1) == null) throw a.fail("Argument 2 missing or nil");
        ClassDesc found = e.cls(a.string(1));
        if (found == null) {
            a.L.lua_pushnil();
            return 1;
        }
        TreeMap<String, Object> all = membersOf(found, kind);
        LuaTable out = new LuaTable(a.L, all.size(), 0);
        int i = 1;
        for (Map.Entry<String, Object> row : all.entrySet()) {
            LuaTable item = new LuaTable(a.L, 0, 6);
            item.setstr(a.L, "Name", row.getKey());
            item.setstr(a.L, "Owner", row.getValue());
            fill.fill(item, row.getKey(), String.valueOf(row.getValue()), found);
            out.setnum(a.L, i++, item);
        }
        return a.push(out);
    }
}
