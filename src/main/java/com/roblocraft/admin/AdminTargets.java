package com.roblocraft.admin;

import java.util.*;
import java.util.random.RandomGenerator;

public final class AdminTargets {
    public record Target(UUID id, String name, String display, int power) {}
    public static List<Target> parse(String text, Target issuer, List<Target> players, RandomGenerator random) {
        var result = new LinkedHashSet<Target>();
        if (text.isBlank()) return List.of(issuer);
        for (String token : text.toLowerCase(Locale.ROOT).split(",")) {
            token = token.trim();
            switch (token) {
                case "me" -> result.add(issuer);
                case "all" -> result.addAll(players);
                case "others" -> players.stream().filter(p -> !p.id().equals(issuer.id())).forEach(result::add);
                case "random" -> { if (!players.isEmpty()) result.add(players.get(random.nextInt(players.size()))); }
                default -> {
                    if (!token.isEmpty()) for (var p : players)
                        if (p.name().toLowerCase(Locale.ROOT).startsWith(token) || p.display().toLowerCase(Locale.ROOT).startsWith(token)) result.add(p);
                }
            }
        }
        return List.copyOf(result);
    }
    public static boolean allowed(String command, Target issuer, Target target) {
        int required = (command.equals("btools") || command.equals("btools2")) ? 3 : 2;
        return issuer.power() >= required && (issuer.id().equals(target.id()) || issuer.power() >= target.power());
    }
}
