package com.roblocraft.roblox;

import java.util.Locale;

public final class ContentPaths {
    private ContentPaths() {}

    public static String normalize(String content) {
        if(content==null)return "";
        String path=content.trim().replace('\\','/');
        if(!path.regionMatches(true,0,"rbxasset:",0,9))return content;
        return "rbxasset://"+path.substring(9).replaceAll("/+","/").replaceFirst("^/","").toLowerCase(Locale.ROOT);
    }
}
