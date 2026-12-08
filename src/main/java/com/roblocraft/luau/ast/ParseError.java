package com.roblocraft.luau.ast;

public class ParseError extends RuntimeException {
    public final Location location;

    public ParseError(Location location, String message) {
        super(message);
        this.location = location;
    }

    public String what() {
        return getMessage();
    }

    public Location getLocation() {
        return location;
    }

    public static void raise(Location location, String message) {
        throw new ParseError(location, message);
    }
}
