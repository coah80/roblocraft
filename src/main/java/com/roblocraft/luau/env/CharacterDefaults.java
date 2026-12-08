package com.roblocraft.luau.env;

import com.roblocraft.roblox.BuiltinContent;
import com.roblocraft.roblox.RbxModel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

final class CharacterDefaults {
    static final String HEALTH = "Health";
    static final String ANIMATE = "Animate";
    static final String SOUNDS = "RbxCharacterSounds";
    private static volatile boolean warnedAnimate;

    private CharacterDefaults() {}

    static void insert(RbxEnv env, Model character, String rig) {
        if (env == null || character == null || character.destroyed()) return;
        if (character.findFirstChild(HEALTH, false) == null) {
            Instance health = health(env);
            if (health != null) health.setParent(character);
        }
        if (character.findFirstChild(ANIMATE, false) == null) {
            Instance animate = animate(env, rig);
            if (animate != null) animate.setParent(character);
        }
    }

    static void sounds(RbxEnv env, Instance scripts) {
        if (scripts.findFirstChild(SOUNDS, false) != null) return;
        byte[][] sources = com.roblocraft.roblox.CharacterSoundScripts.get();
        if (sources == null) return;
        Script sounds = (Script) env.create("LocalScript");
        sounds.setName(SOUNDS);
        sounds.source = new String(sources[0], StandardCharsets.ISO_8859_1);
        Script binding = (Script) env.create("ModuleScript");
        binding.setName("AtomicBinding");
        binding.source = new String(sources[1], StandardCharsets.ISO_8859_1);
        binding.setParent(sounds);
        sounds.setParent(scripts);
    }

    private static Instance health(RbxEnv env) {
        byte[] bytes = BuiltinContent.get(BuiltinContent.HEALTH);
        if (bytes == null) return null;
        try {
            List<RbxModel.Node> roots = RbxModel.parse(bytes);
            RbxModel.Node node = roots.isEmpty() ? null : roots.get(0);
            if (node == null) return null;
            Instance made = env.create("Script");
            if (made == null) return null;
            Script script = (Script) made;
            script.setName(HEALTH);
            Object source = node.properties.get("Source");
            if (source instanceof String text) script.source = ModelFiles.vmBytes(text);
            Object disabled = node.properties.get("Disabled");
            script.disabled = Boolean.TRUE.equals(disabled);
            return script;
        } catch (IOException e) {
            env.output.warn("Default Health script could not be read", null);
            return null;
        }
    }

    private static Instance animate(RbxEnv env, String rig) {
        boolean r15 = "R15".equals(rig);
        if (!r15) {
            byte[] bytes = BuiltinContent.get(BuiltinContent.ANIMATE_R6);
            if (bytes == null) return null;
            try {
                List<RbxModel.Node> roots = RbxModel.parse(bytes);
                RbxModel.Node node = roots.isEmpty() ? null : roots.get(0);
                if (node == null) return null;
                Instance built = build(env, node, true);
                if (built == null) return null;
                normalize(built);
                return built;
            } catch (IOException e) {
                warn(env);
                return null;
            }
        }
        byte[] source = BuiltinContent.get(BuiltinContent.ANIMATE_R15);
        byte[] children = BuiltinContent.get(BuiltinContent.ANIMATE_R15_CHILDREN);
        if (source == null || children == null) {
            warn(env);
            return null;
        }
        Instance made = env.create("LocalScript");
        if (made == null) return null;
        Script animate = (Script) made;
        animate.setName(ANIMATE);
        animate.source = new String(source, StandardCharsets.ISO_8859_1);
        try {
            List<RbxModel.Node> roots = RbxModel.parse(children);
            if (!roots.isEmpty()) for (RbxModel.Node child : roots.get(0).children) {
                Instance built = build(env, child, true);
                if (built != null) built.setParent(animate);
            }
        } catch (IOException e) {
            animate.destroy();
            warn(env);
            return null;
        }
        if (animate.findFirstChild("mood", false) == null) {
            Instance mood = env.create("StringValue");
            Instance track = env.create("Animation");
            if (mood != null && track != null) {
                mood.setName("mood");
                track.setName("Animation1");
                HumanoidDescriptions.setProp(env, track, "AnimationId", "http://www.roblox.com/asset/?id=14366558676");
                track.setParent(mood);
                mood.setParent(animate);
            }
        }
        normalize(animate);
        return animate;
    }

    private static Instance build(RbxEnv env, RbxModel.Node node, boolean root) {
        String className = node.className;
        if (root && "Script".equals(className)) className = "LocalScript";
        Instance inst = env.create(className);
        if (inst == null) return null;
        Object name = node.properties.get("Name");
        if (name instanceof String text) inst.setName(text);
        for (var entry : node.properties.entrySet()) {
            String key = entry.getKey();
            if (key.equals("Name")) continue;
            if (key.equals("Source") && inst instanceof Script script) {
                Object value = entry.getValue();
                script.source = value instanceof String text ? ModelFiles.vmBytes(text) : "";
                continue;
            }
            if (key.equals("Disabled") && inst instanceof Script script) {
                script.disabled = Boolean.TRUE.equals(entry.getValue());
                continue;
            }
            Object member = inst.cls.member(key);
            if (!(member instanceof ClassDesc.Property property) || property.setter == null) continue;
            Object lua = ModelFiles.luaValue(property, entry.getValue());
            if (lua != null) ModelFiles.assign(env, inst, property, lua);
        }
        for (RbxModel.Node child : node.children) {
            Instance built = build(env, child, false);
            if (built != null) built.setParent(inst);
        }
        return inst;
    }

    private static void normalize(Instance animate) {
        Instance scale = animate.findFirstChild("ScaleDampeningPercent", false);
        if (scale != null) HumanoidDescriptions.setProp(scale.env, scale, "Value", 1.0);
    }

    private static void warn(RbxEnv env) {
        if (warnedAnimate) return;
        warnedAnimate = true;
        env.output.warn("Default Animate script is not available from Roblox content", null);
    }
}
