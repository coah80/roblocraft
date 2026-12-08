package com.roblocraft.luau.compiler;

import com.roblocraft.luau.ast.Location;

public class CompileError extends RuntimeException {
    private final Location location;

    public CompileError(Location location, String message) {
        super(message);
        this.location = location == null ? new Location() : location;
    }

    public String what() {
        return getMessage();
    }

    public Location getLocation() {
        return location;
    }

    public static void raise(Location location, String format, Object... args) {
        throw new CompileError(location, formatMessage(format, args));
    }

    private static String formatMessage(String format, Object[] args) {
        if (format == null) {
            return "";
        }
        if (args == null || args.length == 0) {
            return format;
        }
        StringBuilder out = new StringBuilder();
        int arg = 0;
        for (int i = 0; i < format.length(); i++) {
            char c = format.charAt(i);
            if (c == '%' && i + 1 < format.length()) {
                char spec = format.charAt(++i);
                if (spec == '%') {
                    out.append('%');
                } else if (spec == 'd' || spec == 'i' || spec == 'u') {
                    Object value = arg < args.length ? args[arg++] : 0;
                    if (value instanceof Number number) {
                        out.append(number.longValue());
                    } else {
                        out.append(value);
                    }
                } else if (spec == 's') {
                    Object value = arg < args.length ? args[arg++] : "";
                    out.append(value == null ? "" : value.toString());
                } else {
                    out.append('%');
                    out.append(spec);
                }
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
