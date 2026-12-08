package com.roblocraft.luau.ast;

public final class Comment {
    public int type;
    public Location location;

    public Comment(int type, Location location) {
        this.type = type;
        this.location = location;
    }
}
