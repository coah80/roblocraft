package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxInstanceHandle;
import com.roblocraft.luau.vm.LuaState;

public final class HandleWaits {
    private HandleWaits() {}

    public static int await(LuaState thread, RbxInstanceHandle handle) {
        boolean timed = !thread.lua_isnoneornil(1);
        double timeout = timed ? thread.luaL_checknumber(1) : 0;
        if (timed && !(timeout > 0)) thread.luaL_errorPlain("Timeout must be greater than 0");
        Instance found = handle.instance();
        if (found != null) {
            thread.pushvalueRaw(found.userdata(found.env));
            return 1;
        }
        if (!handle.pending()) {
            thread.lua_pushnil();
            return 1;
        }
        RbxEnv env = handle.env();
        poll(env, handle, thread, timed ? env.scheduler.gameTime() + timeout : Double.POSITIVE_INFINITY);
        return thread.lua_yield(0);
    }

    private static void poll(RbxEnv env, RbxInstanceHandle handle, LuaState thread, double due) {
        env.addTimer(env.scheduler.gameTime() + Scheduler.SUBFRAME, () -> {
            if (!Scheduler.resumable(thread)) return;
            Instance found = handle.instance();
            if (found != null || env.scheduler.gameTime() >= due) env.scheduler.resumeWith(thread, new Object[]{found == null ? null : found.userdata(env)});
            else poll(env, handle, thread, due);
        });
    }
}
