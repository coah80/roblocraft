package com.roblocraft.luau.env;

import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class GuiMarkup {
    private static final Set<String> TAGS = Set.of("b", "i", "u", "s", "br", "font", "stroke", "uppercase", "uc", "smallcaps", "sc", "mark");
    private static final Map<String, String> ENTITIES = Map.of("&lt;", "<", "&gt;", ">", "&quot;", "\"", "&apos;", "'", "&amp;", "&");
    private static final Pattern TAG = Pattern.compile("</?([A-Za-z]+)(\\s[^<>]*)?/?>");

    private GuiMarkup() {}

    public static String plain(String raw) {
        java.util.ArrayDeque<String> open = new java.util.ArrayDeque<>();
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); ) {
            char c = raw.charAt(i);
            if (c == '<') {
                int end = raw.indexOf('>', i);
                if (end > 0) {
                    String tag = raw.substring(i, end + 1);
                    var m = TAG.matcher(tag);
                    if (m.matches() && TAGS.contains(m.group(1).toLowerCase(java.util.Locale.ROOT))) {
                        String name = m.group(1).toLowerCase(java.util.Locale.ROOT);
                        if (name.equals("br")) out.append('\n');
                        else if (tag.startsWith("</")) {
                            if (!name.equals(open.peek())) return raw;
                            open.pop();
                        } else if (!tag.endsWith("/>")) open.push(name);
                        i = end + 1;
                        continue;
                    }
                }
            } else if (c == '&') {
                int end = raw.indexOf(';', i);
                String entity = end > 0 ? ENTITIES.get(raw.substring(i, end + 1)) : null;
                if (entity != null) {
                    out.append(entity);
                    i = end + 1;
                    continue;
                }
            }
            out.append(c);
            i++;
        }
        return open.isEmpty() ? out.toString() : raw;
    }
}
