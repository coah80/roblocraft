package com.roblocraft.roblox;

public interface UsernameState {
    String robloxUsername();
    long robloxUserId();
    void robloxUsername(String username, long userId);
    /** 0 = R6, 1 = R15. */
    int robloxRig();
    /** R15 avatar height in studs, 0 for R6. */
    float robloxHeight();
    void robloxRig(int rig, float height);
    long robloxOutfit();
    long robloxNextOutfit();
    void robloxOutfit(long worn, long next);

    static boolean valid(String username) {
        if (username == null) return false;
        if (username.isEmpty()) return true;
        if (username.length() < 3 || username.length() > 20) return false;
        // Legacy accounts such as david.baszucki carry a dot; Roblox resolves them like any other name, so single inner dots are fine.
        for (int i = 0; i < username.length(); i++) {
            char c = username.charAt(i);
            if (c == '.' && i > 0 && i < username.length() - 1 && username.charAt(i - 1) != '.') continue;
            if (!(c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_')) return false;
        }
        return true;
    }

    final class RateLimit {
        private long lastChange;
        private boolean changed;

        public boolean accept(long now) {
            if (changed && now - lastChange < 10_000_000_000L) return false;
            changed = true;
            lastChange = now;
            return true;
        }
    }
}
