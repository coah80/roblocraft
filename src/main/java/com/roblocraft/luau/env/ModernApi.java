package com.roblocraft.luau.env;

import java.util.Collection;

public final class ModernApi {
    private ModernApi() {}

    public static void install(RbxEnv env) {
        CharacterControllers.install(env);
        ParallelLuau.install(env);
        AudioGraph.install(env);
        EditableAssets.install(env);
    }

    public static void beforeMovers(Joints js) {
        ModernConstraints.step(js);
        CharacterControllers.step(js);
    }

    public static void close(RbxEnv env) {
        ParallelLuau.close(env);
        AudioGraph.close(env);
        ModernConstraints.close(env);
        CharacterControllers.close(env);
        EditableAssets.close(env);
    }

    public static void roots(RbxEnv env, Collection<Object> out) {
        ParallelLuau.roots(env, out);
        AudioGraph.roots(env, out);
    }
}
