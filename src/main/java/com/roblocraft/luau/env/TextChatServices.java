package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxColor3;
import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.Closure;
import com.roblocraft.luau.vm.Lua;
import com.roblocraft.luau.vm.LuaState;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;

public final class TextChatServices {
    public interface Show {
        void show(String name, String text, String kind, long userId, boolean bubble);
    }

    public static volatile Show onShow;
    public static volatile java.util.function.Consumer<byte[]> uplink;

    private static final WeakHashMap<RbxEnv, State> STATES = new WeakHashMap<>();

    private static final class State {
        boolean ensured;
        int seq;
        final HashSet<Long> muted = new HashSet<>();
        final HashSet<String> teams = new HashSet<>();
    }

    public static final class View {
        public boolean window = true, input = true, bubbles = true, modern;
        public int textSize = 14, bubbleText = 16, maxBubbles = 3;
        public double bubbleSeconds = 15, maxDistance = 100, minimizeDistance = 40;
        public int windowBg = 0x191B1D, bubbleBg = 0xFAFAFA, bubbleTextColor = 0x393B3D, inputBg = 0x191B1D;
    }

    private TextChatServices() {}

    static State state(RbxEnv env) {
        return STATES.computeIfAbsent(env, k -> new State());
    }

    public static void shutdown(RbxEnv env) {
        STATES.remove(env);
    }

    static void register(RbxEnv env) {
        ClassDesc channel = env.cls("TextChannel");
        if (channel != null) {
            channel.method("DisplaySystemMessage", TextChatServices::displaySystem)
                .method("SendAsync", TextChatServices::send)
                .method("AddUserAsync", TextChatServices::addUser)
                .method("SetDirectChatRequester", (e, s, a) -> 0);
        }
        ClassDesc version = env.cls("TextChatService");
        if (version != null) {
            version.members.put("ChatVersion", new ClassDesc.Property("ChatVersion", "ChatVersion", (e, s) -> {
                Object v = s.gen.get("ChatVersion");
                RbxEnumItem item = v instanceof RbxEnumItem it ? it : RbxEnumItem.get("ChatVersion", e.placeWorld ? "LegacyChatService" : "TextChatService");
                return item.toLua();
            }, null, null, true, true));
            version.readonly("ChatWindowConfiguration", "ChatWindowConfiguration", (e, s) -> Classes.ud(e, named(s, "ChatWindowConfiguration")))
                .readonly("ChatInputBarConfiguration", "ChatInputBarConfiguration", (e, s) -> Classes.ud(e, named(s, "ChatInputBarConfiguration")))
                .readonly("BubbleChatConfiguration", "BubbleChatConfiguration", (e, s) -> Classes.ud(e, named(s, "BubbleChatConfiguration")))
                .readonly("ChannelTabsConfiguration", "ChannelTabsConfiguration", (e, s) -> Classes.ud(e, named(s, "ChannelTabsConfiguration")));
            version.method("DisplayBubble", (e, s, a) -> {
                String text = a.optString(1, "");
                show(e, "", text, "system", 0, true);
                return 0;
            });
            version.yielding("CanUserChatAsync", (e, s, a) -> { a.L.lua_pushboolean(true); return 1; });
            version.yielding("CanUsersChatAsync", (e, s, a) -> { a.L.lua_pushboolean(true); return 1; });
        }
        env.addFrameHook(() -> ensure(env));
    }

    static boolean importProperty(Instance service, String name, Object raw) {
        Object value;
        if (name.equals("ChatVersion")) {
            if (raw instanceof Number n) value = RbxEnumItem.byValue("ChatVersion", n.intValue());
            else if (raw instanceof String text) value = RbxEnumItem.get("ChatVersion", text.substring(text.lastIndexOf('.') + 1));
            else return false;
        } else if ((name.equals("CreateDefaultCommands") || name.equals("CreateDefaultTextChannels")) && raw instanceof Boolean) value = raw;
        else return false;
        if (value != null) { service.gen.put(name, value); service.changed(name); }
        return true;
    }

    public static void ensure(RbxEnv env) {
        if (env == null || env.closed || env.game == null) return;
        State st = state(env);
        if (st.ensured) { syncTeams(env); return; }
        if (env.client && !env.snapshotReady || env.modelBoot != null || !env.modelJobs.isEmpty() || env.pendingModelReads > 0) return;
        Instance service = env.game.findService("TextChatService");
        if (service == null) return;
        st.ensured = true;
        boolean imported = named(service, "TextChannels") != null || findDescendant(service, "TextChannel") != null;
        if (!service.gen.containsKey("ChatVersion")) {
            String name = imported || !env.placeWorld ? "TextChatService" : "LegacyChatService";
            service.gen.put("ChatVersion", RbxEnumItem.get("ChatVersion", name));
            service.changed("ChatVersion");
        }
        config(env, service, "BubbleChatConfiguration");
        config(env, service, "ChatWindowConfiguration");
        config(env, service, "ChatInputBarConfiguration");
        config(env, service, "ChannelTabsConfiguration");
        if (!modern(env)) return;
        Instance channels = folder(env, service, "TextChannels");
        folder(env, service, "TextChatCommands");
        if (flag(service, "CreateDefaultTextChannels", true)) {
            channel(env, channels, "RBXGeneral");
            channel(env, channels, "RBXSystem");
        }
        if (flag(service, "CreateDefaultCommands", true)) commands(env, service);
        syncTeams(env);
    }

    static void addDefaultSources(RbxEnv env, Player player) {
        Instance service = env.game.findService("TextChatService");
        Instance channels = named(service, "TextChannels");
        if (channels == null) return;
        for (Instance channel : new ArrayList<>(channels.children)) {
            if (channel.isA("TextChannel") && (channel.name.equals("RBXGeneral") || channel.name.equals("RBXSystem"))) {
                Instance source = sourceFor(env, channel, userId(player), player.name);
                if (channel.name.equals("RBXSystem")) source.gen.put("CanSend", false);
            }
        }
    }

    static void syncTeams(RbxEnv env) {
        if (env.client || env.game == null || !modern(env)) return;
        Instance service = env.game.findService("TextChatService");
        if (!flag(service, "CreateDefaultTextChannels", true)) return;
        Instance channels = named(service, "TextChannels"), teams = env.game.findService("Teams");
        if (channels == null || teams == null) return;
        for (Player p : env.players().players()) addDefaultSources(env, p);
        for (Instance channel : new ArrayList<>(channels.children)) if (channel.name.equals("RBXGeneral") || channel.name.equals("RBXSystem")) {
            for (Instance source : new ArrayList<>(channel.children)) if (source.isA("TextSource")) {
                long id = source.gen.get("UserId") instanceof Double value ? value.longValue() : 0;
                boolean present = false;
                for (Player player : env.players().players()) if (userId(player) == id) { present = true; break; }
                if (!present) source.destroy();
            }
        }
        HashSet<String> wanted = new HashSet<>();
        for (Instance child : new ArrayList<>(teams.children)) if (child instanceof Team team) {
            String name = "RBXTeam" + team.teamColor.name;
            wanted.add(name);
            Instance channel = state(env).teams.contains(name) ? named(channels, name) : channel(env, channels, name);
            if (channel == null) continue;
            for (Instance source : new ArrayList<>(channel.children)) if (source.isA("TextSource")) {
                long id = source.gen.get("UserId") instanceof Double value ? value.longValue() : 0;
                boolean member = false;
                for (Player player : env.players().players()) if (userId(player) == id && player.teamColor.number == team.teamColor.number && !player.neutral) { member = true; break; }
                if (!member) source.destroy();
            }
            for (Player player : env.players().players()) if (player.teamColor.number == team.teamColor.number && !player.neutral) sourceFor(env, channel, userId(player), player.name);
        }
        for (Instance child : new ArrayList<>(channels.children)) if (child.name.startsWith("RBXTeam") && !wanted.contains(child.name)) child.destroy();
        state(env).teams.clear();
        state(env).teams.addAll(wanted);
    }

    public static boolean modern(RbxEnv env) {
        if (env == null || env.game == null) return false;
        Instance service = env.game.findService("TextChatService");
        if (service == null) return false;
        Object v = service.gen.get("ChatVersion");
        if (v instanceof RbxEnumItem it) return "TextChatService".equals(it.name);
        return !env.placeWorld;
    }

    public static View view(RbxEnv env) {
        View view = new View();
        view.modern = modern(env);
        if (!view.modern || env.game == null) return view;
        Instance service = env.game.findService("TextChatService");
        if (service == null) return view;
        Instance window = named(service, "ChatWindowConfiguration");
        Instance input = named(service, "ChatInputBarConfiguration");
        Instance bubble = named(service, "BubbleChatConfiguration");
        if (window != null) {
            view.window = boolProp(env, window, "Enabled", true);
            view.textSize = (int) numProp(env, window, "TextSize", 14);
            view.windowBg = colorProp(env, window, "BackgroundColor3", view.windowBg);
        }
        if (input != null) {
            view.input = boolProp(env, input, "Enabled", true);
            view.inputBg = colorProp(env, input, "BackgroundColor3", view.inputBg);
        }
        if (bubble != null) {
            view.bubbles = boolProp(env, bubble, "Enabled", true);
            view.bubbleText = (int) numProp(env, bubble, "TextSize", 16);
            view.maxBubbles = Math.max(1, (int) numProp(env, bubble, "MaxBubbles", 3));
            view.bubbleSeconds = numProp(env, bubble, "BubbleDuration", 15);
            view.maxDistance = numProp(env, bubble, "MaxDistance", 100);
            view.minimizeDistance = numProp(env, bubble, "MinimizeDistance", 40);
            view.bubbleBg = colorProp(env, bubble, "BackgroundColor3", view.bubbleBg);
            view.bubbleTextColor = colorProp(env, bubble, "TextColor3", view.bubbleTextColor);
        }
        return view;
    }

    public static String submit(RbxEnv env, String text) { return submit(env, text, "ALL", ""); }

    public static String submit(RbxEnv env, String text, String mode, String recipient) {
        if (!modern(env) || text == null || text.isEmpty()) return null;
        ensure(env);
        Instance service = env.game.findService("TextChatService");
        Instance channels = service == null ? null : named(service, "TextChannels");
        Instance general = channels == null ? null : named(channels, "RBXGeneral");
        if (general == null || !env.client) return null;
        Instance command = command(service, text);
        if (command != null) {
            command.event("Triggered").fire(source(env, general), text);
            builtin(env, general, text, command);
            if (!isBuiltin(command) && uplink != null) uplink.accept(packet(general.name, text, userId(env.localPlayer)));
            return "";
        }
        Instance target = general;
        if (mode.equals("TEAM")) target = teamChannel(env, general);
        else if (mode.equals("WHISPER")) {
            Player player = playerNamed(env, recipient);
            if (player == null || player == env.localPlayer) { system(env, "Invalid whisper target."); return ""; }
            target = whisperChannel(env, general, player);
        } else {
            Instance config = named(service, "ChatInputBarConfiguration");
            if (config != null) { Instance selected = Instance.from(read(env, config, "TargetTextChannel")); if (selected != null && serviceOf(selected) == service) target = selected; }
        }
        if (target != null) deliver(env, target, text, "", false);
        return "";
    }

    public record Packet(String channel, String text, String metadata, long userId) {}
    public record Delivery(Player player, byte[] body) {}

    public static Packet parse(byte[] body) {
        if (body == null || body.length == 0 || body.length > 4000) return null;
        try {
            var json = com.google.gson.JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
            Packet packet = new Packet(json.get("channel").getAsString(), json.get("text").getAsString(), json.has("metadata") ? json.get("metadata").getAsString() : "", json.has("userId") ? json.get("userId").getAsLong() : 0);
            if (packet.channel.length() > 128 || packet.text.length() > 200 || packet.metadata.length() > 200 || packet.text.indexOf(0) >= 0) return null;
            return packet;
        } catch (RuntimeException ex) { return null; }
    }

    public static void fromNetwork(RbxEnv env, byte[] body) {
        if (env == null || !env.client) return;
        Packet packet = parse(body);
        if (packet == null) return;
        ensure(env);
        Instance service = env.game.findService("TextChatService"), channels = named(service, "TextChannels");
        Instance target = findChannel(service, packet.channel);
        if (target == null && (packet.channel.startsWith("RBXWhisper:") || packet.channel.startsWith("RBXTeam"))) target = channel(env, channels, packet.channel);
        if (target != null) deliver(env, target, packet.text, packet.metadata, true, packet.userId, false);
    }

    public static List<Delivery> route(RbxEnv env, Player sender, Packet request) {
        ensure(env);
        if (!modern(env) || env.client || sender == null || !env.players().players().contains(sender) || request == null) return List.of();
        long senderId = userId(sender);
        Instance service = env.game.findService("TextChatService"), channels = named(service, "TextChannels");
        Instance target = findChannel(service, request.channel);
        Player whisper = null;
        boolean team = request.channel.startsWith("RBXTeam");
        if (team) {
            if (sender.neutral || !request.channel.equals(teamName(sender))) return List.of();
            target = channel(env, channels, request.channel);
        } else if (request.channel.startsWith("RBXWhisper:")) {
            String[] ids = request.channel.substring("RBXWhisper:".length()).split("_", -1);
            if (ids.length != 2) return List.of();
            try {
                long lo = Long.parseLong(ids[0]), hi = Long.parseLong(ids[1]);
                if (lo >= hi || senderId != lo && senderId != hi) return List.of();
                long other = senderId == lo ? hi : lo;
                for (Player player : env.players().players()) if (userId(player) == other) whisper = player;
            } catch (NumberFormatException ex) { return List.of(); }
            if (whisper == null) return List.of();
            target = channel(env, channels, request.channel);
        }
        if (target == null || target.name.equals("RBXSystem")) return List.of();
        boolean general = target.name.equals("RBXGeneral");
        Instance source = findSource(target, senderId);
        if (source == null && (general || team || whisper != null)) source = sourceFor(env, target, senderId, nameFor(env, senderId));
        if (source == null || !flag(source, "CanSend", true)) return List.of();
        Instance command = command(service, request.text);
        if (command != null) {
            command.event("Triggered").fire(source, request.text);
            return List.of();
        }
        Instance message = message(env, target, source, escape(request.text), request.metadata, "Success");
        ArrayList<Delivery> deliveries = new ArrayList<>();
        for (Player receiver : env.players().players()) {
            if (team && (receiver.neutral || receiver.teamColor.number != sender.teamColor.number) || whisper != null && receiver != sender && receiver != whisper) continue;
            Instance recipient = findSource(target, userId(receiver));
            if (recipient == null && (general || team || whisper != null)) recipient = sourceFor(env, target, userId(receiver), nameFor(env, userId(receiver)));
            if (recipient == null || !should(env, target, message, recipient)) continue;
            byte[] body = packet(target.name, request.text, senderId, request.metadata);
            if (body != null) deliveries.add(new Delivery(receiver, body));
        }
        return deliveries;
    }

    static long userId(Player player) { return player.host == null ? player.userId : player.host.userId(); }
    static String teamName(Player player) { return "RBXTeam" + player.teamColor.name; }
    static Instance findChannel(Instance service, String name) {
        if (service == null) return null;
        for (Instance child : service.children) {
            if (child.isA("TextChannel") && child.name.equals(name)) return child;
            Instance found = findChannel(child, name); if (found != null) return found;
        }
        return null;
    }
    static Instance findSource(Instance channel, long id) {
        for (Instance child : channel.children) if (child.isA("TextSource") && child.gen.get("UserId") instanceof Double value && value.longValue() == id) return child;
        return null;
    }

    static int displaySystem(RbxEnv env, Instance self, Args a) {
        Instance service = serviceOf(self);
        if (service == null) throw a.fail("DisplaySystemMessage error: TextChannel not a descendant of TextChatService");
        if (!env.client) throw a.fail("TextChannel:DisplaySystemMessage can only be called on the client.");
        String text = a.optString(1, "");
        String metadata = a.optString(2, "");
        Instance message = message(env, self, null, text, metadata, "Success");
        incoming(env, service, self, message);
        boolean styled = "RBXSystem".equals(self.name);
        String plain = str(message, "Text");
        if (styled) { message.gen.put("Text", systemText(plain)); message.changed("Text"); }
        self.event("MessageReceived").fire(message);
        service.event("MessageReceived").fire(message);
        show(env, "", str(message, "Text"), "system", 0, false);
        if (styled) { message.gen.put("Text", plain); message.changed("Text"); }
        return a.pushInstance(message);
    }

    static int send(RbxEnv env, Instance self, Args a) {
        if (!env.client) throw a.fail("TextChannel:SendAsync can only be called on the client.");
        Instance service = serviceOf(self);
        if (service == null) throw a.fail("SendAsync error: TextChannel not a descendant of TextChatService");
        String text = a.string(1);
        if (text.length() > 200) {
            Instance failed = message(env, self, source(env, self), text, a.optString(2, ""), "MessageTooLong");
            return a.pushInstance(failed);
        }
        String metadata = a.optString(2, "");
        Instance command = command(service, text);
        Instance source = source(env, self);
        if (command != null) {
            command.event("Triggered").fire(source, text);
            builtin(env, self, text, command);
            if (!isBuiltin(command) && uplink != null) uplink.accept(packet(self.name, text, userId(env.localPlayer), metadata));
            return a.pushInstance(message(env, self, source, text, metadata, "Success"));
        }
        return a.pushInstance(deliver(env, self, text, metadata, false));
    }

    static int addUser(RbxEnv env, Instance self, Args a) {
        if (env.client) throw a.fail("TextChannel:AddUserAsync can only be called on the server.");
        long userId = (long) a.number(1);
        Instance source = sourceFor(env, self, userId, nameFor(env, userId));
        return a.pushInstance(source);
    }

    static Instance deliver(RbxEnv env, Instance channel, String text, String metadata, boolean network) {
        long userId = env.localPlayer == null ? 0 : env.localPlayer.host == null ? env.localPlayer.userId : env.localPlayer.host.userId();
        return deliver(env, channel, text, metadata, network, userId, true);
    }

    static Instance deliver(RbxEnv env, Instance channel, String text, String metadata, boolean network, long userId, boolean uplinkSend) {
        Instance service = serviceOf(channel);
        if (service == null) return null;
        if (state(env).muted.contains(userId)) return message(env, channel, sourceFor(env, channel, userId, nameFor(env, userId)), text, metadata, "InvalidTextChannelPermissions");
        Instance source = sourceFor(env, channel, userId, nameFor(env, userId));
        if (source.gen.get("CanSend") instanceof Boolean b && !b) return message(env, channel, source, text, metadata, "InvalidTextChannelPermissions");
        if (env.client && !network && uplinkSend && uplink != null) {
            Instance pending = message(env, channel, source, escape(text), metadata, "Sending");
            if (userId != 0) { pending.gen.put("PrefixText", nameFor(env, userId) + ":"); pending.changed("PrefixText"); }
            incoming(env, service, channel, pending);
            service.event("SendingMessage").fire(pending);
            byte[] bytes = packet(channel.name, text, userId, metadata);
            if (bytes != null) uplink.accept(bytes);
            return pending;
        }
        String filtered = text == null ? "" : text;
        Instance message = message(env, channel, source, escape(filtered), metadata, "Success");
        if (userId != 0) {
            message.gen.put("PrefixText", nameFor(env, userId) + ":");
            message.changed("PrefixText");
        }
        incoming(env, service, channel, message);
        if (!env.client && !should(env, channel, message, source)) {
            message.gen.put("Status", RbxEnumItem.get("TextChatMessageStatus", "InvalidTextChannelPermissions"));
            return message;
        }
        boolean bubble = "RBXGeneral".equals(channel.name) || channel.name.startsWith("RBXTeam");
        String kind = channel.name.startsWith("RBXWhisper") ? "whisper" : channel.name.startsWith("RBXTeam") ? "team" : "normal";
        String prefix = str(message, "PrefixText");
        if (!prefix.isEmpty()) {
            message.gen.put("PrefixText", "<font color=\"#" + String.format("%06x", speakerColor(env, userId) & 0xFFFFFF) + "\">" + decorated(kind, prefix) + "</font>");
            message.changed("PrefixText");
        }
        channel.event("MessageReceived").fire(message);
        service.event("MessageReceived").fire(message);
        show(env, str(message, "PrefixText"), str(message, "Text"), kind, userId, bubble);
        if (env.client && uplinkSend && uplink != null && !network) {
            byte[] bytes = packet(channel.name, str(message, "Text"), userId);
            if (bytes != null) uplink.accept(bytes);
        }
        return message;
    }

    static String escape(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static String systemText(String text) {
        return "<font color='#d4d4d4' weight='600' size=\"12\">" + text + "</font>";
    }

    static String decorated(String kind, String prefix) {
        if (kind.equals("team")) return "[Team] " + prefix;
        if (!kind.equals("whisper")) return prefix;
        return prefix.endsWith(":") ? "[From " + prefix.substring(0, prefix.length() - 1) + "]:" : "[From " + prefix + "]";
    }

    static int speakerColor(RbxEnv env, long userId) {
        if (env.players() != null) for (Player p : env.players().players()) if (userId(p) == userId) return p.neutral ? com.roblocraft.ui.UiMath.nameColor(p.name) : p.teamColor.rgb;
        return com.roblocraft.ui.UiMath.nameColor(nameFor(env, userId));
    }

    static void incoming(RbxEnv env, Instance service, Instance channel, Instance message) {
        apply(message, callback(env, service, "OnIncomingMessage", message));
        apply(message, callback(env, channel, "OnIncomingMessage", message));
    }

    static boolean should(RbxEnv env, Instance channel, Instance message, Instance target) {
        Object fn = channel.gen.get("ShouldDeliverCallback");
        if (!(fn instanceof Closure)) return true;
        Object[] out = call(env, fn, new Object[] {message.userdata(env), target.userdata(env)});
        if (out.length == 0 || out[0] == null) return false;
        return !com.roblocraft.luau.vm.LObject.isfalse(out[0]);
    }

    static Instance callback(RbxEnv env, Instance owner, String name, Instance message) {
        Object fn = owner.gen.get(name);
        if (!(fn instanceof Closure)) return null;
        Object[] out = call(env, fn, new Object[] {message.userdata(env)});
        if (out.length == 0) return null;
        Instance props = Instance.from(out[0]);
        return props != null && props.isA("TextChatMessageProperties") ? props : null;
    }

    static void apply(Instance message, Instance props) {
        if (props == null) return;
        copyText(props, message, "PrefixText");
        copyText(props, message, "Text");
        copyText(props, message, "Translation");
    }

    static void copyText(Instance from, Instance to, String name) {
        Object v = from.gen.get(name);
        if (v instanceof String s && !s.isEmpty()) {
            to.gen.put(name, s);
            to.changed(name);
        }
    }

    static Object[] call(RbxEnv env, Object fn, Object[] args) {
        Object[] box = new Object[1];
        LuaState worker = env.scheduler.newThread(env.currentScript());
        worker.pushvalueRaw(fn);
        for (Object arg : args) worker.pushvalueRaw(arg);
        env.scheduler.onComplete(worker, (thread, status) -> {
            if (status != Lua.LUA_OK) return;
            int n = thread.lua_gettop();
            Object[] out = new Object[n];
            for (int i = 0; i < n; i++) out[i] = thread.luaA_toobject(i + 1);
            box[0] = out;
        });
        env.scheduler.resume(worker, args.length);
        if (box[0] == null) env.scheduler.cancel(worker);
        return box[0] instanceof Object[] out ? out : new Object[0];
    }

    static Instance message(RbxEnv env, Instance channel, Instance source, String text, String metadata, String status) {
        Instance message = env.create("TextChatMessage");
        if (message == null) return channel;
        State st = state(env);
        message.setName("Message");
        message.gen.put("Text", text == null ? "" : text);
        message.gen.put("Metadata", metadata == null ? "" : metadata);
        message.gen.put("PrefixText", "");
        message.gen.put("Translation", "");
        message.gen.put("MessageId", Integer.toString(++st.seq));
        message.gen.put("Status", RbxEnumItem.get("TextChatMessageStatus", status));
        message.gen.put("Timestamp", new com.roblocraft.luau.env.types.RbxDateTime(System.currentTimeMillis()).toLua());
        if (source != null) message.gen.put("TextSource", source);
        message.gen.put("TextChannel", channel);
        return message;
    }

    public static byte[] packet(String channel, String text, long userId) { return packet(channel, text, userId, ""); }
    public static byte[] packet(String channel, String text, long userId, String metadata) {
        var json = new com.google.gson.JsonObject();
        json.addProperty("channel", channel); json.addProperty("text", text); json.addProperty("userId", userId); json.addProperty("metadata", metadata);
        byte[] bytes = json.toString().getBytes(StandardCharsets.UTF_8);
        return bytes.length > 4000 ? null : bytes;
    }
    public static String text(byte[] body) { Packet packet = parse(body); return packet == null ? null : packet.text; }

    static Instance source(RbxEnv env, Instance channel) {
        long id = 0;
        String name = "";
        if (env.localPlayer != null) {
            id = env.localPlayer.host == null ? env.localPlayer.userId : env.localPlayer.host.userId();
            name = env.localPlayer.host == null ? env.localPlayer.displayName : env.localPlayer.host.displayName();
            if (name == null || name.isEmpty()) name = env.localPlayer.name;
        }
        return sourceFor(env, channel, id, name);
    }

    static Instance sourceFor(RbxEnv env, Instance channel, long userId, String name) {
        for (Instance child : channel.children) {
            if (!child.isA("TextSource")) continue;
            Object id = child.gen.get("UserId");
            if (id instanceof Double d && d.longValue() == userId) return child;
        }
        Instance source = env.create("TextSource");
        if (source == null) return channel;
        source.setName(name == null || name.isEmpty() ? Long.toString(userId) : name);
        source.gen.put("UserId", (double) userId);
        source.gen.put("CanSend", true);
        source.setParent(channel);
        return source;
    }

    static String nameFor(RbxEnv env, long userId) {
        if (env.players() != null) for (Player p : env.players().players()) {
            long id = p.host == null ? p.userId : p.host.userId();
            if (id == userId) {
                String display = p.host == null ? p.displayName : p.host.displayName();
                return display == null || display.isEmpty() ? p.name : display;
            }
        }
        return userId == 0 ? "" : Long.toString(userId);
    }

    static boolean isBuiltin(Instance command) { return java.util.Set.of("RBXHelpCommand", "RBXConsoleCommand", "RBXMuteCommand", "RBXUnmuteCommand", "RBXTeamCommand", "RBXWhisperCommand", "RBXEmoteCommand", "RBXClearCommand", "RBXVersionCommand").contains(command.name); }

    static void builtin(RbxEnv env, Instance channel, String text, Instance command) {
        String rest = rest(text, str(command, "PrimaryAlias"), str(command, "SecondaryAlias"));
        String name = command.name.toLowerCase(Locale.ROOT);
        if (name.equals("rbxclearcommand")) { env.host.clearChat(); return; }
        if (name.equals("rbxversioncommand")) { system(env, "TextChatService"); return; }
        if (name.equals("rbxhelpcommand")) {
            system(env, "Commands: /clear /console /emote /help /mute /team /unmute /version /whisper");
            return;
        }
        if (name.equals("rbxconsolecommand")) {
            env.host.openDeveloperConsole();
            return;
        }
        if (name.equals("rbxunmutecommand")) {
            Player target = playerNamed(env, rest);
            if (target != null) state(env).muted.remove(target.host == null ? target.userId : target.host.userId());
            system(env, target == null ? "Usage: /unmute player" : "Unmuted " + target.name);
            return;
        }
        if (name.equals("rbxmutecommand")) {
            Player target = playerNamed(env, rest);
            if (target != null) state(env).muted.add(target.host == null ? target.userId : target.host.userId());
            system(env, target == null ? "Usage: /mute player" : "Muted " + target.name);
            return;
        }
        if (name.equals("rbxteamcommand")) {
            Instance team = teamChannel(env, channel);
            if (team != null) { env.host.chatTarget("TEAM", ""); if (!rest.isEmpty()) deliver(env, team, rest, "", false); }
            return;
        }
        if (name.equals("rbxwhispercommand")) {
            int space = rest.indexOf(' ');
            String who = space < 0 ? rest : rest.substring(0, space);
            String body = space < 0 ? "" : rest.substring(space + 1).trim();
            Player target = playerNamed(env, who);
            if (target == null || target == env.localPlayer) {
                system(env, "Usage: /whisper player message");
                return;
            }
            Instance whisper = whisperChannel(env, channel, target);
            if (whisper != null) { env.host.chatTarget("WHISPER", target.name); if (!body.isEmpty()) deliver(env, whisper, body, "", false); }
            return;
        }
        if (name.equals("rbxemotecommand")) env.host.playEmote(rest);
    }

    static void system(RbxEnv env, String text) {
        Instance service = env.game.findService("TextChatService");
        Instance channels = service == null ? null : named(service, "TextChannels");
        Instance system = channels == null ? null : named(channels, "RBXSystem");
        String styled = systemText(text);
        if (system != null && env.client) {
            Instance message = message(env, system, null, styled, "", "Success");
            system.event("MessageReceived").fire(message);
            service.event("MessageReceived").fire(message);
        }
        show(env, "", styled, "system", 0, false);
    }

    static Instance teamChannel(RbxEnv env, Instance any) {
        Instance service = serviceOf(any);
        Instance channels = service == null ? null : named(service, "TextChannels");
        if (channels == null) return null;
        if (env.localPlayer == null || env.localPlayer.neutral) { system(env, "You are not on a team."); return null; }
        String name = teamName(env.localPlayer);
        return channel(env, channels, name);
    }

    static Instance whisperChannel(RbxEnv env, Instance any, Player target) {
        Instance service = serviceOf(any);
        Instance channels = service == null ? null : named(service, "TextChannels");
        if (channels == null || env.localPlayer == null) return null;
        long a = env.localPlayer.host == null ? env.localPlayer.userId : env.localPlayer.host.userId();
        long b = target.host == null ? target.userId : target.host.userId();
        long lo = Math.min(a, b), hi = Math.max(a, b);
        return channel(env, channels, "RBXWhisper:" + lo + "_" + hi);
    }

    static Player playerNamed(RbxEnv env, String name) {
        if (name == null || name.isBlank() || env.players() == null) return null;
        String want = name.trim();
        for (Player p : env.players().players()) if (p.name.equalsIgnoreCase(want) || (p.displayName != null && p.displayName.equalsIgnoreCase(want))) return p;
        return null;
    }

    static String rest(String text, String primary, String secondary) {
        String alias = aliasOf(text, primary, secondary);
        if (alias == null) return "";
        String rest = text.substring(alias.length()).trim();
        return rest;
    }

    static Instance command(Instance service, String text) {
        ArrayList<Instance> found = new ArrayList<>();
        collect(service, "TextChatCommand", found);
        found.sort(Comparator.comparingInt((Instance c) -> Math.max(str(c, "PrimaryAlias").length(), str(c, "SecondaryAlias").length())).reversed());
        for (Instance command : found) {
            if (!flag(command, "Enabled", true)) continue;
            if (aliasOf(text, str(command, "PrimaryAlias"), str(command, "SecondaryAlias")) != null) return command;
        }
        return null;
    }

    static String aliasOf(String text, String primary, String secondary) {
        if (hits(text, primary)) return primary;
        if (hits(text, secondary)) return secondary;
        return null;
    }

    static boolean hits(String text, String alias) {
        if (text == null || alias == null || alias.isEmpty()) return false;
        if (text.equalsIgnoreCase(alias)) return true;
        return text.length() > alias.length() && text.regionMatches(true, 0, alias, 0, alias.length()) && text.charAt(alias.length()) == ' ';
    }

    static void commands(RbxEnv env, Instance service) {
        Instance folder = folder(env, service, "TextChatCommands");
        command(env, folder, "RBXClearCommand", "/clear", "/cls");
        command(env, folder, "RBXVersionCommand", "/version", "/v");
        command(env, folder, "RBXTeamCommand", "/team", "/t");
        command(env, folder, "RBXWhisperCommand", "/whisper", "/w");
        command(env, folder, "RBXMuteCommand", "/mute", "/m");
        command(env, folder, "RBXUnmuteCommand", "/unmute", "/um");
        command(env, folder, "RBXHelpCommand", "/help", "/?");
        command(env, folder, "RBXConsoleCommand", "/console", "");
        command(env, folder, "RBXEmoteCommand", "/emote", "/e");
    }

    static void command(RbxEnv env, Instance folder, String name, String primary, String secondary) {
        if (named(folder, name) != null) return;
        Instance command = env.create("TextChatCommand");
        if (command == null) return;
        command.setName(name);
        command.gen.put("PrimaryAlias", primary);
        command.gen.put("SecondaryAlias", secondary);
        command.gen.put("Enabled", true);
        command.gen.put("AutocompleteVisible", true);
        command.setParent(folder);
    }

    static Instance channel(RbxEnv env, Instance folder, String name) {
        Instance have = named(folder, name);
        if (have != null) return have;
        Instance channel = env.create("TextChannel");
        if (channel == null) return null;
        channel.setName(name);
        channel.setParent(folder);
        return channel;
    }

    static Instance folder(RbxEnv env, Instance parent, String name) {
        Instance have = named(parent, name);
        if (have != null) return have;
        Instance folder = env.create("Folder");
        folder.setName(name);
        folder.setParent(parent);
        return folder;
    }

    static Instance config(RbxEnv env, Instance parent, String className) {
        Instance have = named(parent, className);
        if (have != null) return have;
        for (Instance child : parent.children) if (child.isA(className)) return child;
        Instance made = env.create(className);
        if (made == null) return null;
        made.setName(className);
        made.setParent(parent);
        return made;
    }

    static Instance serviceOf(Instance channel) {
        for (Instance p = channel; p != null; p = p.parent) if (p.isA("TextChatService")) return p;
        return null;
    }

    static Instance named(Instance parent, String name) {
        return parent == null ? null : parent.findFirstChild(name, false);
    }

    static Instance findDescendant(Instance root, String className) {
        for (Instance child : root.children) {
            if (child.isA(className)) return child;
            Instance nested = findDescendant(child, className);
            if (nested != null) return nested;
        }
        return null;
    }

    static void collect(Instance root, String className, List<Instance> out) {
        if (root == null) return;
        for (Instance child : root.children) {
            if (child.isA(className)) out.add(child);
            collect(child, className, out);
        }
    }

    static boolean flag(Instance s, String name, boolean def) {
        Object v = s.gen.get(name);
        return v instanceof Boolean b ? b : def;
    }

    static String str(Instance s, String name) {
        Object v = s.gen.get(name);
        return v instanceof String text ? text : "";
    }

    static void show(RbxEnv env, String name, String text, String kind, long userId, boolean bubble) {
        if (!env.client || onShow == null || text == null) return;
        View view = view(env);
        if (!view.modern) return;
        if ("system".equals(kind) || view.window) onShow.show(name, text, kind, userId, bubble && view.bubbles);
    }

    static boolean boolProp(RbxEnv env, Instance s, String name, boolean def) {
        Object v = read(env, s, name);
        if (v instanceof Boolean b) return b;
        return def;
    }

    static double numProp(RbxEnv env, Instance s, String name, double def) {
        Object v = read(env, s, name);
        if (v instanceof Double d && Double.isFinite(d)) return d;
        return def;
    }

    static int colorProp(RbxEnv env, Instance s, String name, int fallback) {
        RbxColor3 color = RbxColor3.from(read(env, s, name));
        if (color == null) return fallback;
        int r = Math.clamp(Math.round(color.r * 255f), 0, 255);
        int g = Math.clamp(Math.round(color.g * 255f), 0, 255);
        int b = Math.clamp(Math.round(color.b * 255f), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    public static Object read(RbxEnv env, Instance s, String name) {
        Object member = s.cls.member(name);
        if (member instanceof ClassDesc.Property property && property.getter != null) return property.getter.get(env, s);
        return s.gen.get(name);
    }
}
