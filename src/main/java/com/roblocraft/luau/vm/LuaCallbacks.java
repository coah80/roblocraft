package com.roblocraft.luau.vm;

public final class LuaCallbacks {
    public interface Interrupt {
        void call(LuaState L, int gc);
    }

    public interface Panic {
        void call(LuaState L, int errcode);
    }

    public interface UserThread {
        void call(LuaState LP, LuaState L);
    }

    public interface DebugHook {
        void call(LuaState L, LuaDebug ar);
    }

    public interface UserAtom {
        int call(LuaState L, String s);
    }

    public interface UserFinalizer {
        void call(LuaState L, LuaState co);
    }

    public interface StateHook {
        void call(LuaState L);
    }

    public interface DebugProtectedError {
        void call(LuaState L);
    }

    public Object userdata;
    public Interrupt interrupt;
    public Panic panic;
    public UserThread userthread;
    public UserAtom useratom;
    public UserFinalizer userfinalizer;
    public DebugHook debugbreak;
    public DebugHook debugstep;
    public DebugHook debuginterrupt;
    public DebugProtectedError debugprotectederror;
    public StateHook preresume;
    public StateHook postresume;
}
