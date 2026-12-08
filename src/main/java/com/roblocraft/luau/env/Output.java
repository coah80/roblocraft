package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxEnumItem;
import com.roblocraft.luau.vm.LObject;
import com.roblocraft.luau.vm.LuaDebug;
import com.roblocraft.luau.vm.LuaState;
import com.roblocraft.luau.vm.Userdata;
import java.util.ArrayList;
import java.util.List;

public final class Output {
    public enum Kind { PRINT, INFO, WARNING, ERROR }

    public interface Sink {
        void line(Kind kind, String text, Script source);
    }

    final RbxEnv env;
    final List<Sink> sinks = new ArrayList<>();
    final java.util.ArrayDeque<Object[]> history = new java.util.ArrayDeque<>();

    Output(RbxEnv env) {
        this.env = env;
    }

    public void addSink(Sink sink) {
        sinks.add(sink);
    }

    public void emit(Kind kind, String text, Script source) {
        for (Sink s : sinks) s.line(kind, text, source);
        record(kind, text);
    }

    void record(Kind kind, String text) {
        String[] lines = kind == Kind.ERROR ? text.split("\n") : new String[] {text};
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i], type = messageType(i == 0 ? kind : Kind.INFO);
            synchronized (history) {
                if (history.size() >= 1000) history.pollFirst();
                history.addLast(new Object[] {line, type, System.currentTimeMillis() / 1000.0});
            }
            env.post(() -> fireMessage(line, type));
        }
    }

    static String messageType(Kind kind) {
        return switch (kind) {
            case PRINT -> "MessageOutput";
            case INFO -> "MessageInfo";
            case WARNING -> "MessageWarning";
            case ERROR -> "MessageError";
        };
    }

    void fireMessage(String line, String type) {
        if (env.closed || env.game == null) return;
        Instance log = env.game.findService("LogService");
        RbxSignal signal = log == null ? null : log.eventIfExists("MessageOut");
        if (signal != null) signal.fire(line, RbxEnumItem.get("MessageType", type).toLua());
    }

    void fireError(String message, String stack, Script script) {
        if (env.closed || env.game == null) return;
        Instance context = env.game.findService("ScriptContext");
        RbxSignal signal = context == null ? null : context.eventIfExists("Error");
        if (signal != null) signal.fire(message, stack, script == null ? null : script.userdata(env));
    }

    public void print(String text, Script source) {
        emit(Kind.PRINT, text, source);
    }

    public void warn(String text, Script source) {
        emit(Kind.WARNING, text, source);
    }

    public void error(String text, Script source) {
        emit(Kind.ERROR, text, source);
    }

    public static String describeError(LuaState T, Object err) {
        if (err instanceof String s) return s;
        if (err instanceof Double d) return LObject.num2str(d);
        if (err == null) return "nil";
        if (err instanceof Boolean b) return b ? "true" : "false";
        if (err instanceof Userdata u && u.tag == RbxEnv.TAG_INSTANCE && u.data instanceof Instance i) return i.name();
        return LObject.objtypename(T, err) + ": " + RbxEnv.pointer(err);
    }

    void reportError(LuaState T, Script script) {
        Object err = T.lua_gettop() > 0 ? T.luaA_toobject(-1) : null;
        String message = describeError(T, err);
        StringBuilder sb = new StringBuilder(message);
        StringBuilder stack = new StringBuilder();
        sb.append("\nStack Begin");
        LuaDebug ar = new LuaDebug();
        for (int level = 0; T.lua_getinfo(level, "sln", ar) != 0; level++) {
            if ("C".equals(ar.what)) continue;
            String src = ar.short_src;
            sb.append("\nScript '").append(src).append("', Line ").append(ar.currentline);
            if (ar.name != null) sb.append(" - function ").append(ar.name);
            stack.append(src).append(':').append(ar.currentline);
            if (ar.name != null) stack.append(" function ").append(ar.name);
            stack.append('\n');
        }
        sb.append("\nStack End");
        error(sb.toString(), script);
        String stackText = stack.toString();
        env.post(() -> fireError(message, stackText, script));
    }
}
