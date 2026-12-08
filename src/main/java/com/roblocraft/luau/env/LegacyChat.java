package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxVector2;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.LuaTable;
import com.roblocraft.roblox.RbxModel;
import com.roblocraft.roblox.ServerCoreScripts;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

public final class LegacyChat {
    public interface Sink {
        void message(String speaker, String text, String channel);
        boolean command(String speaker, String command);
    }

    static final String BRIDGE = "RoblocraftChatBridge";
    static final String RUNNER = "RoblocraftChatBridge";
    public static volatile Sink sink;

    private static final WeakHashMap<RbxEnv, State> STATES = new WeakHashMap<>();

    private static final class State {
        boolean installed;
        Instance bridge;
    }

    private LegacyChat() {}

    static State state(RbxEnv env) {
        return STATES.computeIfAbsent(env, k -> new State());
    }

    public static void shutdown(RbxEnv env) {
        STATES.remove(env);
    }

    public static void register(RbxEnv env) {
        ClassDesc chat = env.cls("Chat");
        if (chat != null) {
            chat.yielding("CanUserChatAsync", (e, s, a) -> {
                    double id = a.number(1);
                    if (e.client) {
                        if (e.localPlayer == null || TextChatServices.userId(e.localPlayer) != (long) id) throw a.fail("Must only be called for the local user from local scripts");
                    } else {
                        boolean found = false;
                        if (e.players() != null) for (Player p : e.players().players()) if (TextChatServices.userId(p) == (long) id) found = true;
                        if (!found) throw a.fail("The user must be connected to the current server");
                    }
                    a.L.lua_pushboolean(true);
                    return 1;
                })
                .yielding("CanUsersChatAsync", (e, s, a) -> { a.L.lua_pushboolean(true); return 1; })
                .yielding("CanUsersDirectChatAsync", (e, s, a) -> { a.L.lua_pushboolean(true); return 1; })
                .yielding("FilterStringAsync", (e, s, a) -> a.push(a.string(1)))
                .yielding("FilterStringForBroadcast", (e, s, a) -> a.push(a.string(1)))
                .yielding("GetChatForUserAsync", (e, s, a) -> a.push(a.string(1)))
                .method("RegisterChatCallback", (e, s, a) -> {
                    String type = enumName(a.get(1));
                    if (type == null) throw a.fail("Unable to cast value to Enum.ChatCallbackType");
                    if (!e.client && type.startsWith("OnClient")) throw a.fail("Chat client callbacks can only be set from a local script.");
                    if (s.gen.get("_ChatCallback_" + type) != null) throw a.fail("RegisterChatCallback: A callback is already registered for this ChatCallbackType");
                    if (!(a.get(2) instanceof com.roblocraft.luau.vm.Closure)) throw a.fail("Unable to cast value to function");
                    s.gen.put("_ChatCallback_" + type, a.get(2));
                    return 0;
                })
                .method("Chat", (e, s, a) -> {
                    a.need(2);
                    Instance part = a.instance(1);
                    String message = a.string(2);
                    if (!part.inWorld()) throw a.fail("partOrCharacter must be in the Workspace");
                    RbxSignal chatted = s.event("Chatted");
                    chatted.fire(part.userdata(e), message, a.get(3));
                    return 0;
                })
                .method("SetBubbleChatSettings", (e, s, a) -> {
                    if (!e.client) throw a.fail("SetBubbleChatSettings can only be called from the client");
                    return 0;
                })
                .yielding("InvokeChatCallback", (e, s, a) -> {
                    String type = enumName(a.get(1));
                    Object fn = type == null ? null : s.gen.get("_ChatCallback_" + type);
                    if (!(fn instanceof com.roblocraft.luau.vm.Closure)) return 0;
                    Object[] args = new Object[Math.max(0, a.count() - 1)];
                    for (int i = 0; i < args.length; i++) args[i] = a.get(i + 2);
                    Object[] out = TextChatServices.call(e, fn, args);
                    for (Object value : out) e.L.pushvalueRaw(value);
                    return out.length;
                });
        }
        ClassDesc players = env.cls("Players");
        if (players != null) {
            players.members.put("ClassicChat", new ClassDesc.Property("ClassicChat", "bool",
                (e, s) -> s.gen.getOrDefault("ClassicChat", true),
                (e, s, v) -> { s.gen.put("ClassicChat", v); s.changed("ClassicChat"); }, Conv.BOOL, true, true));
            players.members.put("BubbleChat", new ClassDesc.Property("BubbleChat", "bool",
                (e, s) -> s.gen.getOrDefault("BubbleChat", false),
                (e, s, v) -> { s.gen.put("BubbleChat", v); s.changed("BubbleChat"); }, Conv.BOOL, true, true));
        }
        ClassDesc text = env.cls("TextService");
        if (text != null) {
            text.yielding("GetTextSize", LegacyChat::textSize)
                .yielding("FilterStringAsync", (e, s, a) -> {
                    String body = a.string(1);
                    double from = a.number(2);
                    if (e.client) throw a.fail("Must only be called from server scripts");
                    boolean found = false;
                    if (e.players() != null) for (Player p : e.players().players()) if (TextChatServices.userId(p) == (long) from) found = true;
                    if (!found) throw a.fail("The sender must be connected to the current server");
                    return a.push(filterResult(e, body));
                })
                .yielding("FilterAndTranslateStringAsync", (e, s, a) -> a.push(translatedResult(e, a.string(1))))
                .yielding("GetNonChatStringForBroadcastAsync", (e, s, a) -> a.push(a.string(1)));
        }
    }

    static String enumName(Object value) {
        Object raw = value instanceof com.roblocraft.luau.vm.Userdata u ? u.data : value;
        return raw instanceof com.roblocraft.luau.env.types.RbxEnumItem item ? item.name : null;
    }

    static int textSize(RbxEnv env, Instance self, Args a) {
        a.need(4);
        String text = a.string(1);
        if (a.get(2) instanceof String wrong && com.roblocraft.luau.vm.LObject.str2num(wrong) == null) throw a.fail("Unable to cast string to int");
        double size = a.number(2);
        RbxVector2 frame = RbxVector2.from(a.get(4));
        double[] measured = PlaceApis.measure(env, text, size, a.get(3), frame == null ? 0 : frame.x);
        if (measured != null) {
            a.L.pushvalueRaw(new RbxVector2((float) measured[0], (float) measured[1]).toLua());
            return 1;
        }
        double[] estimated = PlaceApis.estimate(text, size, a.get(3), frame == null ? 0 : frame.x);
        a.L.pushvalueRaw(new RbxVector2((float) estimated[0], (float) estimated[1]).toLua());
        return 1;
    }

    static LuaTable filterResult(RbxEnv env, String message) {
        LuaTable t = new LuaTable(env.L, 0, 3);
        function(env, t, "GetChatForUserAsync", message);
        function(env, t, "GetNonChatStringForBroadcastAsync", message);
        function(env, t, "GetNonChatStringForUserAsync", message);
        env.pins.add(t);
        return t;
    }

    static LuaTable translatedResult(RbxEnv env, String message) {
        LuaTable t = new LuaTable(env.L, 0, 4);
        function(env, t, "GetChatForUserAsync", message);
        function(env, t, "GetNonChatStringForBroadcastAsync", message);
        function(env, t, "GetSourceText", message);
        t.setstr(env.L, "SourceLanguage", "en");
        env.pins.add(t);
        return t;
    }

    static void function(RbxEnv env, LuaTable table, String name, String result) {
        env.L.lua_pushcfunction(l -> {
            l.pushvalueRaw(result);
            return 1;
        }, name);
        Object fn = env.L.luaA_toobject(-1);
        env.L.lua_pop(1);
        table.set(env.L, name, fn);
    }

    public static boolean active(RbxEnv env) {
        if (env == null || env.game == null || env.client || !env.placeWorld) return false;
        Instance chat = env.game.findService("Chat");
        if (chat == null) return false;
        if (chat.gen.get("LoadDefaultChat") instanceof Boolean b && !b) return false;
        return !TextChatServices.modern(env);
    }

    public static boolean installed(RbxEnv env) {
        State st = STATES.get(env);
        return st != null && st.installed;
    }

    public static boolean clientActive(RbxEnv env) {
        if (env == null || env.closed || !env.client || !env.placeWorld || env.localPlayer == null) return false;
        Instance chat = env.game.findService("Chat");
        if (chat == null) return false;
        if (chat.gen.get("LoadDefaultChat") instanceof Boolean b && !b) return false;
        if (chat.findFirstChild("ChatScript", false) == null) return false;
        return !TextChatServices.modern(env);
    }

    public static void install(RbxEnv env) {
        if (!active(env) || installed(env)) return;
        State st = state(env);
        st.installed = true;
        byte[] data = ServerCoreScripts.get();
        if (data == null) {
            env.output.warn("Legacy chat scripts are unavailable; using the native chat", null);
            return;
        }
        List<RbxModel.Node> roots;
        try {
            roots = RbxModel.parse(data);
        } catch (IOException | RuntimeException e) {
            env.output.warn("Legacy chat scripts could not be read", null);
            return;
        }
        boolean suppress = env.suppressScriptStart;
        env.suppressScriptStart = true;
        try {
            try {
                build(env, roots);
            } catch (RuntimeException e) {
                env.output.warn("Legacy chat tree failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), null);
            }
            try {
                bridge(env, st);
            } catch (RuntimeException e) {
                env.output.warn("Legacy chat bridge failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), null);
            }
        } finally {
            env.suppressScriptStart = suppress;
        }
    }

    static void build(RbxEnv env, List<RbxModel.Node> roots) {
        Instance core = env.game.service("CoreGui");
        Instance chat = env.game.findService("Chat");
        Instance sss = env.game.findService("ServerScriptService");
        Instance starter = env.game.findService("StarterPlayer");
        if (core == null || chat == null || sss == null) return;
        Instance robloxGui = core.findFirstChild("RobloxGui", false);
        if (robloxGui == null) {
            robloxGui = folder(env, "RobloxGui", core);
        }
        Instance modules = robloxGui.findFirstChild("Modules", false);
        if (modules == null) {
            ModelFiles.buildTree(env, roots, robloxGui);
            modules = robloxGui.findFirstChild("Modules", false);
        }
        Instance server = modules == null ? null : child(modules, "Server");
        Instance clientChat = server == null ? null : child(server, "ClientChat");
        Instance serverChat = server == null ? null : child(server, "ServerChat");

        if (chat.findFirstChild("ChatLocalization", false) == null) {
            Instance table = env.create("LocalizationTable");
            if (table != null) {
                table.setName("ChatLocalization");
                table.gen.put("SourceLocaleId", "en-us");
                table.setParent(chat);
            }
        }

        Instance runner = chat.findFirstChild("ChatServiceRunner", false);
        if (runner == null && serverChat != null) {
            runner = script(env, child(serverChat, "ChatServiceRunner"), "Script", "ChatServiceRunner", chat);
            if (runner != null) for (String name : new String[] {"ChatService", "ChatChannel", "Speaker", "Util"})
                module(env, child(serverChat, name), name, runner);
        }

        if (chat.findFirstChild("ChatModules", false) == null) {
            Instance modulesFolder = folder(env, "ChatModules", chat);
            Instance insert = env.create("BoolValue");
            if (insert != null) {
                insert.setName("InsertDefaultModules");
                if (insert instanceof ValueInstance value) value.setValue(true);
                insert.setParent(modulesFolder);
            }
        }
        Instance chatModules = chat.findFirstChild("ChatModules", false);
        if (chatModules != null && bool(chatModules, "InsertDefaultModules", false) && serverChat != null) {
            Instance defaults = child(serverChat, "DefaultChatModules");
            Instance utility = chatModules.findFirstChild("Utility", false);
            if (utility == null) utility = folder(env, "Utility", chatModules);
            if (defaults != null) {
                for (Instance m : new ArrayList<>(defaults.children)) {
                    if (m.isA("Folder") || chatModules.findFirstChild(m.name, false) != null) continue;
                    module(env, m, m.name, chatModules);
                }
                Instance defaultUtility = child(defaults, "Utility");
                if (defaultUtility != null) for (Instance m : new ArrayList<>(defaultUtility.children)) {
                    if (utility.findFirstChild(m.name, false) != null) continue;
                    module(env, m, m.name, utility);
                }
            }
        }

        if (runner != null && sss.findFirstChild("ChatServiceRunner", false) == null) {
            Instance clone = runner.cloneInstance();
            if (clone != null) clone.setParent(sss);
        }

        Instance chatScript = chat.findFirstChild("ChatScript", false);
        if (chatScript == null && clientChat != null) {
            chatScript = script(env, child(clientChat, "ChatScript"), "LocalScript", "ChatScript", chat);
            if (chatScript != null) {
                Instance main = module(env, child(clientChat, "ChatMain"), "ChatMain", chatScript);
                if (main != null) {
                    for (String name : new String[] {"ChannelsBar", "ChatBar", "ChatChannel", "MessageLogDisplay", "ChatWindow", "MessageLabelCreator",
                        "CommandProcessor", "ChannelsTab", "MessageSender", "CurveUtil"})
                        module(env, child(clientChat, name), name, main);
                    module(env, child(child(modules, "Common"), "ObjectPool"), "ObjectPool", main);
                }
            }
        }
        if (chat.findFirstChild("BubbleChat", false) == null && clientChat != null) {
            Instance bubble = child(clientChat, "BubbleChat");
            script(env, bubble == null ? null : child(bubble, "BubbleChat"), "LocalScript", "BubbleChat", chat);
        }

        Instance clientModules = chat.findFirstChild("ClientChatModules", false);
        if (clientModules == null && clientChat != null) {
            clientModules = folder(env, "ClientChatModules", chat);
            Instance defaults = child(clientChat, "DefaultClientChatModules");
            if (defaults != null) {
                for (String name : new String[] {"ChatSettings", "ChatConstants", "ChatLocalization"})
                    module(env, child(defaults, name), name, clientModules);
                defaultsFolder(env, child(defaults, "MessageCreatorModules"), clientModules);
                defaultsFolder(env, child(defaults, "CommandModules"), clientModules);
            }
        }

        Instance starterScripts = starter == null ? null : starter.findFirstChild("StarterPlayerScripts", false);
        if (starterScripts != null && chatScript != null && starterScripts.findFirstChild("ChatScript", false) == null) {
            Instance clone = chatScript.cloneInstance();
            if (clone != null) clone.setParent(starterScripts);
        }
        if (starterScripts != null && starterScripts.findFirstChild("BubbleChat", false) == null) {
            Instance bubble = chat.findFirstChild("BubbleChat", false);
            if (bubble != null) {
                Instance clone = bubble.cloneInstance();
                if (clone != null) clone.setParent(starterScripts);
            }
        }
    }

    static void defaultsFolder(RbxEnv env, Instance source, Instance parent) {
        if (source == null || parent == null) return;
        Instance folder = folder(env, source.name, parent);
        Instance insert = env.create("BoolValue");
        if (insert != null) {
            insert.setName("InsertDefaultModules");
            if (insert instanceof ValueInstance value) value.setValue(true);
            insert.setParent(folder);
        }
        for (Instance m : new ArrayList<>(source.children)) {
            if (m.isA("Folder") || folder.findFirstChild(m.name, false) != null) continue;
            module(env, m, m.name, folder);
        }
    }

    static void global(LuaState L, String name, com.roblocraft.luau.vm.LuaCFunction fn) {
        L.lua_setreadonly(com.roblocraft.luau.vm.Lua.LUA_GLOBALSINDEX, false);
        L.lua_setsafeenv(com.roblocraft.luau.vm.Lua.LUA_GLOBALSINDEX, false);
        L.lua_pushcfunction(fn, name);
        L.lua_setglobal(name);
        L.lua_setsafeenv(com.roblocraft.luau.vm.Lua.LUA_GLOBALSINDEX, true);
        L.lua_setreadonly(com.roblocraft.luau.vm.Lua.LUA_GLOBALSINDEX, true);
    }

    static void bridge(RbxEnv env, State st) {
        Instance storage = env.game.findService("ServerStorage");
        Instance sss = env.game.findService("ServerScriptService");
        if (storage == null || sss == null) return;
        Instance event = env.create("BindableEvent");
        if (event == null) return;
        event.setName(BRIDGE);
        event.setParent(storage);
        st.bridge = event;
        global(env.L, "__roblocraftChatIn", L -> {
            String speaker = L.lua_tostring(1);
            String text = L.lua_tostring(2);
            String channel = L.lua_tostring(3);
            Sink s = sink;
            if (s != null && speaker != null && text != null) s.message(decode(speaker), decode(text), channel == null ? "" : decode(channel));
            return 0;
        });
        global(env.L, "__roblocraftChatCommand", L -> {
            String speaker = L.lua_tostring(1);
            String command = L.lua_tostring(2);
            Sink s = sink;
            boolean handled = s != null && speaker != null && command != null && s.command(decode(speaker), decode(command));
            L.lua_pushboolean(handled);
            return 1;
        });
        Script script = (Script) env.create("Script");
        if (script == null) return;
        script.setName(RUNNER);
        script.source = code();
        script.setParent(sss);
    }

    static String code() {
        return "local storage = game:GetService(\"ServerStorage\")\n"
            + "local bridge = storage:WaitForChild(\"" + BRIDGE + "\")\n"
            + "local runner = game:GetService(\"ServerScriptService\"):WaitForChild(\"ChatServiceRunner\")\n"
            + "local service = require(runner:WaitForChild(\"ChatService\"))\n"
            + "local sending = false\n"
            + "service:RegisterFilterMessageFunction(\"RoblocraftChatBridge\", function(speakerName, messageObj, channel)\n"
            + "  if sending then return end\n"
            + "  if type(messageObj) ~= \"table\" or type(messageObj.Message) ~= \"string\" then return end\n"
            + "  __roblocraftChatIn(speakerName, messageObj.Message, channel)\n"
            + "end, 0)\n"
            + "service:RegisterProcessCommandsFunction(\"RoblocraftChatBridge\", function(speakerName, message, channel)\n"
            + "  if type(message) == \"string\" and string.sub(message, 1, 1) == \"/\" then\n"
            + "    return __roblocraftChatCommand(speakerName, message)\n"
            + "  end\n"
            + "  return false\n"
            + "end, 0)\n"
            + "bridge.Event:Connect(function(playerName, text, channel)\n"
            + "  sending = true\n"
            + "  local ok, err = pcall(function()\n"
            + "    local speaker = service:GetSpeaker(playerName)\n"
            + "    if speaker then speaker:SayMessage(text, channel or \"All\") end\n"
            + "  end)\n"
            + "  sending = false\n"
            + "  if not ok then warn(\"Roblocraft chat bridge: \" .. tostring(err)) end\n"
            + "end)\n";
    }

    public static void system(RbxEnv env, String text) {
        Object connections = connections(env);
        if (!(connections instanceof LuaTable table)) return;
        if (!(table.get("SetCore") instanceof LuaTable set)) return;
        if (!(set.get("ChatMakeSystemMessage") instanceof Instance event) || !event.isA("BindableEvent")) return;
        LuaTable value = new LuaTable(env.L, 0, 1);
        value.setstr(env.L, "Text", encode(text));
        env.pins.add(value);
        event.event("Event").fire(value);
    }

    public static void say(RbxEnv env, String playerName, String text, String channel) {        State st = STATES.get(env);
        if (st == null || st.bridge == null || st.bridge.destroyed()) return;
        st.bridge.event("Event").fire(encode(playerName), encode(text), encode(channel));
    }

    static String encode(String text) {
        return text == null ? "" : new String(text.getBytes(java.nio.charset.StandardCharsets.UTF_8), java.nio.charset.StandardCharsets.ISO_8859_1);
    }

    static String decode(String text) {
        return text == null ? "" : new String(text.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1), java.nio.charset.StandardCharsets.UTF_8);
    }

    static Instance child(Instance parent, String name) {
        return parent == null ? null : parent.findFirstChild(name, false);
    }

    static Instance folder(RbxEnv env, String name, Instance parent) {
        Instance found = child(parent, name);
        if (found != null) return found;
        Instance made = env.create("Folder");
        if (made != null) {
            made.setName(name);
            made.setParent(parent);
        }
        return made;
    }

    static Script script(RbxEnv env, Instance source, String className, String name, Instance parent) {
        if (!(source instanceof Script from)) return null;
        Script made = (Script) env.create(className);
        if (made == null) return null;
        made.setName(name);
        made.source = from.source;
        made.setParent(parent);
        return made;
    }

    static Script module(RbxEnv env, Instance source, String name, Instance parent) {
        return script(env, source, "ModuleScript", name, parent);
    }

    static boolean bool(Instance instance, String name, boolean fallback) {
        if (instance == null) return fallback;
        Instance value = instance.findFirstChild(name, false);
        if (value == null) return fallback;
        if (value instanceof ValueInstance flag) return flag.value() instanceof Boolean b ? b : fallback;
        Object raw = value.gen.get("Value");
        return raw instanceof Boolean b ? b : fallback;
    }

    public static Object connections(RbxEnv env) {
        if (env == null) return null;
        return env.coreValues.get("CoreGuiChatConnections");
    }

    public static Object chatWindow(RbxEnv env) {
        Object connections = connections(env);
        if (!(connections instanceof LuaTable table)) return null;
        Object window = table.get("ChatWindow");
        return window instanceof LuaTable ? window : null;
    }

    public static boolean toggle(RbxEnv env) {
        return invoke(env, "ToggleVisibility", null) != null;
    }

    public static boolean focus(RbxEnv env) {
        return invoke(env, "FocusChatBar", null) != null;
    }

    public static Object visibility(RbxEnv env) {
        Object[] out = invoke(env, "GetVisibility", null);
        return out == null || out.length == 0 ? null : out[0];
    }

    static Object[] invoke(RbxEnv env, String name, Object[] extra) {
        Object window = chatWindow(env);
        if (!(window instanceof LuaTable table)) return null;
        Object entry = table.get(name);
        Object[] args = extra == null ? new Object[0] : extra;
        try {
            if (entry instanceof Instance inst) {
                if (inst.isA("BindableEvent")) {
                    inst.event("Event").fire(args);
                    return new Object[0];
                }
                if (inst.isA("BindableFunction") && inst.callback != null) return TextChatServices.call(env, inst.callback, args);
                return null;
            }
            if (entry instanceof com.roblocraft.luau.vm.Closure) return TextChatServices.call(env, entry, args);
        } catch (RuntimeException e) {
            return null;
        }
        return null;
    }
}
