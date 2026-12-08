package com.roblocraft.client.roblox;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.EntityType;
import java.util.UUID;

public final class RobloxNames {
    public static String name(UUID player, String fallback) {
        return UsernameClient.displayName(player, fallback);
    }

    public static Component system(Component message) { return rewrite(message, false); }

    private static Component rewrite(Component component, boolean playerArgument) {
        if (playerArgument) {
            UUID id = playerId(component);
            if (id != null) {
                String displayed = name(id, component.getString());
                if (!displayed.equals(component.getString())) return Component.literal(displayed).setStyle(component.getStyle());
            }
        }
        var contents = component.getContents();
        if (contents instanceof TranslatableContents translation) {
            Object[] args = translation.getArgs().clone();
            boolean death = translation.getKey().startsWith("death.");
            for (int i = 0; i < args.length; i++) if (args[i] instanceof Component argument)
                args[i] = rewrite(argument, death && i < 2);
            contents = new TranslatableContents(translation.getKey(), translation.getFallback(), args);
        }
        MutableComponent copy = MutableComponent.create(contents).setStyle(component.getStyle());
        for (Component sibling : component.getSiblings()) copy.append(rewrite(sibling, playerArgument));
        return copy;
    }

    private static UUID playerId(Component component) {
        HoverEvent hover = component.getStyle().getHoverEvent();
        if (hover != null) {
            var entity = hover.getValue(HoverEvent.Action.SHOW_ENTITY);
            if (entity != null) return entity.type == EntityType.PLAYER ? entity.id : null;
        }
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null || !(component.getContents() instanceof net.minecraft.network.chat.contents.PlainTextContents)) return null;
        String text = component.getString();
        for (var info : connection.getOnlinePlayers()) if (info.getProfile().getName().equals(text)) return info.getProfile().getId();
        return null;
    }
}
