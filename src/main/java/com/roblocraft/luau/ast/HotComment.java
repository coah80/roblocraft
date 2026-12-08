package com.roblocraft.luau.ast;

public final class HotComment {
    public boolean header;
    public Location location;
    public String content;

    public HotComment(boolean header, Location location, String content) {
        this.header = header;
        this.location = location;
        this.content = content;
    }
}
