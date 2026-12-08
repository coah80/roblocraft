package com.roblocraft.roblox;

import java.net.URI;

public final class ContentIds {
    private static final java.util.Set<String> WEB=java.util.Set.of("roblox.com","www.roblox.com","assetgame.roblox.com","www.roblox.qq.com","assetgame.roblox.qq.com","www.s.robloxdev.cn","assetgame.s.robloxdev.cn");
    private static final java.util.Set<String> DELIVERY=java.util.Set.of("assetdelivery.roblox.com","assetdelivery.roblox.qq.com","assetdelivery.s.robloxdev.cn");
    private ContentIds() {}

    public static long id(Object value) {
        if (value instanceof Number n) {
            double d = n.doubleValue();
            return Double.isFinite(d) && d > 0 && d == n.longValue() ? n.longValue() : 0;
        }
        if (!(value instanceof String text)) return 0;
        String s = text.trim();
        try {
            if (s.regionMatches(true, 0, "rbxassetid://", 0, 13)) {
                s = s.substring(13);
                int query=s.indexOf('?'),parameters=s.indexOf('&');
                int end=query<0?parameters:parameters<0?query:Math.min(query,parameters);
                if(end>=0)s=s.substring(0,end);
                while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
                return number(s);
            }
            long bare = number(s);
            if (bare > 0) return bare;
            URI uri = URI.create(s);
            if (!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())) return 0;
            String host = uri.getHost(), path = uri.getPath() == null ? null : uri.getPath().replaceAll("/{2,}", "/");
            String normalized=host==null?"":host.toLowerCase(java.util.Locale.ROOT);
            boolean web = WEB.contains(normalized);
            boolean delivery = DELIVERY.contains(normalized);
            if (path == null || !(web && (path.equalsIgnoreCase("/asset") || path.equalsIgnoreCase("/asset/"))
                || delivery && (path.equalsIgnoreCase("/v1/asset") || path.equalsIgnoreCase("/v1/asset/")))) return 0;
            if (uri.getQuery() != null) for (String pair : uri.getQuery().split("&")) {
                int split = pair.indexOf('=');
                if (split > 0 && pair.substring(0, split).equalsIgnoreCase("id")) return number(pair.substring(split + 1));
            }
        } catch (IllegalArgumentException ignored) {}
        return 0;
    }

    private static long number(String s) {
        if (s.isEmpty()) return 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) < '0' || s.charAt(i) > '9') return 0;
        try { return Math.max(0, Long.parseLong(s)); } catch (NumberFormatException ignored) { return 0; }
    }
}
