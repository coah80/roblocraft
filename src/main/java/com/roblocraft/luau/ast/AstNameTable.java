package com.roblocraft.luau.ast;

import java.util.HashMap;

public final class AstNameTable {
    public static final class NameAndType {
        public final String name;
        public final int type;

        public NameAndType(String name, int type) {
            this.name = name;
            this.type = type;
        }
    }

    private static final class Entry {
        final String value;
        final int type;

        Entry(String value, int type) {
            this.value = value;
            this.type = type;
        }
    }

    private final HashMap<String, Entry> data = new HashMap<>();

    public AstNameTable() {
        for (int i = 0; i < Lexeme.kReserved.length; i++) {
            addStatic(Lexeme.kReserved[i], Lexeme.Type.Reserved_BEGIN + i);
        }
    }

    public String addStatic(String name, int type) {
        data.put(name, new Entry(name, type));
        return name;
    }

    public NameAndType getOrAddWithType(String name, int length) {
        String key = slice(name, length);
        Entry existing = data.get(key);
        if (existing != null) {
            return new NameAndType(existing.value, existing.type);
        }
        int type = !key.isEmpty() && key.charAt(0) == '@' ? Lexeme.Type.Attribute : Lexeme.Type.Name;
        Entry created = new Entry(key, type);
        data.put(key, created);
        return new NameAndType(created.value, created.type);
    }

    public NameAndType getWithType(String name, int length) {
        String key = slice(name, length);
        Entry existing = data.get(key);
        if (existing != null) {
            return new NameAndType(existing.value, existing.type);
        }
        return new NameAndType(null, Lexeme.Type.Name);
    }

    public String getOrAdd(String name, int length) {
        return getOrAddWithType(name, length).name;
    }

    public String getOrAdd(String name) {
        return getOrAddWithType(name, name.length()).name;
    }

    public String get(String name) {
        return getWithType(name, name.length()).name;
    }

    private static String slice(String name, int length) {
        if (name.length() == length) {
            return name;
        }
        return name.substring(0, length);
    }
}
