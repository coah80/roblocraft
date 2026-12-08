package com.roblocraft.luau.dev;

import com.roblocraft.luau.env.GuiClasses;
import com.roblocraft.luau.env.RbxEnv;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.regex.Pattern;

final class ScriptedInput {
    private static final Pattern LINE = Pattern.compile("frame\\s+(\\d+)\\s+(move|down|up|key|char)\\s+(.*)");
    private final HashMap<Integer, ArrayList<Event>> frames = new HashMap<>();

    private record Event(String action, String value, String state, double x, double y) {}

    static ScriptedInput read(Path file) throws IOException {
        ScriptedInput input = new ScriptedInput();
        int lineNumber = 0;
        for (String line : Files.readAllLines(file)) {
            lineNumber++;
            if (line.isBlank()) continue;
            try {
                var match = LINE.matcher(line.stripLeading());
                if (!match.matches()) throw new IllegalArgumentException("Expected frame <number> move|down|up|key|char <arguments>");
                int frame = Integer.parseInt(match.group(1));
                String action = match.group(2), value = match.group(3);
                String[] words = value.strip().split("\\s+");
                Event event = switch (action) {
                    case "move" -> {
                        if (words.length != 2) throw new IllegalArgumentException("move needs x y");
                        double x = Double.parseDouble(words[0]), y = Double.parseDouble(words[1]);
                        if (!Double.isFinite(x) || !Double.isFinite(y)) throw new IllegalArgumentException("Coordinates must be finite");
                        yield new Event(action, null, "Change", x, y);
                    }
                    case "down", "up" -> {
                        if (words.length != 1 || !words[0].matches("MouseButton[123]")) throw new IllegalArgumentException("Expected MouseButton1, MouseButton2 or MouseButton3");
                        yield new Event(action, words[0], action.equals("down") ? "Begin" : "End", 0, 0);
                    }
                    case "key" -> {
                        if (words.length != 2 || !(words[0].equals("Begin") || words[0].equals("End"))) throw new IllegalArgumentException("key needs Begin|End <KeyCode>");
                        yield new Event(action, words[1], words[0], 0, 0);
                    }
                    case "char" -> {
                        if (value.codePointCount(0, value.length()) != 1) throw new IllegalArgumentException("char needs one character");
                        yield new Event(action, value, null, 0, 0);
                    }
                    default -> throw new IllegalArgumentException("Unknown action " + action);
                };
                input.frames.computeIfAbsent(frame, ignored -> new ArrayList<>()).add(event);
            } catch (IllegalArgumentException e) {
                throw new IOException(file + ":" + lineNumber + ": " + e.getMessage(), e);
            }
        }
        return input;
    }

    void frame(RbxEnv env, int frame) {
        var events = frames.get(frame);
        if (events == null) return;
        for (Event event : events) {
            switch (event.action) {
                case "move" -> env.input.handle(env, "Unknown", "MouseMovement", "Change", event.x, event.y, 0, event.x - env.input.x, event.y - env.input.y, false);
                case "down", "up" -> env.input.handle(env, "Unknown", event.value, event.state, env.input.x, env.input.y, 0, 0, 0, false);
                case "key" -> env.input.handle(env, event.value, "Keyboard", event.state, env.input.x, env.input.y, 0, 0, 0, false);
                case "char" -> {
                    var box = GuiClasses.focusedBox(env);
                    int cp = event.value.codePointAt(0);
                    if (box != null && !box.destroyed() && box.bool("TextEditable") && cp >= 32 && cp != 127) GuiClasses.insertText(box, event.value);
                }
            }
        }
    }
}
