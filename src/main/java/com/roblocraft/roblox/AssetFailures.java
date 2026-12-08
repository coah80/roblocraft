package com.roblocraft.roblox;

import java.util.Locale;

public final class AssetFailures {
    private AssetFailures() {}

    private static final String REFUSED = "User is not authorized to access Asset.";
    private static final java.util.Set<String> refused = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static int refused() { return refused.size(); }
    public static void forgetRefused() { refused.clear(); }

    public static String reason(String kind, Throwable failure) {
        Throwable cause = failure;
        while (cause != null) {
            if (cause instanceof AvatarHttp.HttpError http) return http.reason!=null?http.reason:switch (http.status) {
                case 401, 403 -> REFUSED;
                case 404, 410 -> "Asset does not exist";
                default -> "HttpError: " + http.status;
            };
            if (cause.getCause() == null) break;
            cause = cause.getCause();
        }
        String message = cause == null || cause.getMessage() == null ? "" : cause.getMessage();
        String lower = message.toLowerCase(Locale.ROOT);
        if (lower.contains("invalid") && lower.contains("id")) return "Invalid asset id";
        if (cause instanceof java.net.SocketTimeoutException || cause instanceof java.net.ConnectException || cause instanceof java.net.UnknownHostException)
            return kind.equals("sound") ? "Unable to download sound data" : "Network error";
        if (lower.contains("unsupported") || lower.contains("invalid") || lower.contains("no image") || lower.contains("not an animation"))
            return "Asset type does not match requested type";
        return kind.equals("sound") ? "Unable to download sound data" : kind.equals("animation") ? "Animation failed to load" : "Unable to load asset";
    }

    public static String message(String kind, String content, Throwable failure) {
        String prefix = kind.equals("animation") ? "Failed to load animation with sanitized ID " : "Failed to load " + kind + " ";
        String reason = reason(kind, failure);
        if (reason.equals(REFUSED)) refused.add(kind + " " + content);
        return prefix + content + ": " + reason;
    }
}
