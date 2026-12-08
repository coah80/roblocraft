package com.roblocraft.roblox.relay;

import java.io.IOException;

/** A bundle that is malformed or over a limit; the message names the first rule it broke. */
public final class BundleException extends IOException {
    public BundleException(String message) { super(message); }
}
