package com.roblocraft.client;

import com.roblocraft.parts.PhysicsPartEntity;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class ClientEntities {
    private static final ArrayList<PhysicsPartEntity> PARTS = new ArrayList<>();
    private static final ArrayList<PhysicsPartEntity> EFFECT_PARTS = new ArrayList<>();
    private static final CopyOnWriteArrayList<Entity> OTHERS = new CopyOnWriteArrayList<>();
    private static Object level;
    private static List<PhysicsPartEntity> dynamic = new ArrayList<>();
    private static boolean dynamicStale = true;
    private static int version;

    private ClientEntities() { }

    public static List<PhysicsPartEntity> parts() { return PARTS; }

    public static List<PhysicsPartEntity> effectParts() { return EFFECT_PARTS; }

    private static void syncEffect(PhysicsPartEntity part) {
        boolean has = !part.isRemoved() && part.hasEffects();
        int idx = EFFECT_PARTS.indexOf(part);
        if (has) { if (idx < 0) EFFECT_PARTS.add(part); }
        else if (idx >= 0) {
            int last = EFFECT_PARTS.size() - 1;
            if (idx != last) EFFECT_PARTS.set(idx, EFFECT_PARTS.get(last));
            EFFECT_PARTS.remove(last);
        }
    }

    public static List<PhysicsPartEntity> dynamicParts() {
        if (dynamicStale) {
            dynamicStale = false;
            var list = new ArrayList<PhysicsPartEntity>();
            for (int i = 0; i < PARTS.size(); i++) {
                var part = PARTS.get(i);
                if (part.clientStatic == null) list.add(part);
            }
            dynamic = list;
        }
        return dynamic;
    }

    public static void staticChanged() { dynamicStale = true; version++; }

    public static int version() { return version; }

    public static boolean synced(net.minecraft.client.multiplayer.ClientLevel current) { return current != null && level == current && current.getEntityCount() == PARTS.size() + OTHERS.size(); }

    public static List<Entity> others() { return OTHERS; }

    public static <T extends Entity> List<T> nearby(net.minecraft.world.entity.EntityType<T> type, net.minecraft.world.phys.AABB box, java.util.function.Predicate<? super T> filter) {
        ArrayList<T> out = new ArrayList<>();
        for (Entity entity : OTHERS) {
            T match = type.tryCast(entity);
            if (match != null && match.getBoundingBox().intersects(box) && filter.test(match)) out.add(match);
        }
        return out;
    }

    public static void initialize() {
        PhysicsPartEntity.effectChanged = ClientEntities::syncEffect;
        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> add(entity));
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) -> remove(entity));
        ClientTickEvents.START_CLIENT_TICK.register(ClientEntities::audit);
        ClientTickEvents.START_CLIENT_TICK.register(mc->{if(com.roblocraft.parts.PartsTickPolicy.CLIENT&&mc.level!=null){var ticks=((com.roblocraft.mixin.client.PartClientTickAccess)mc.level).roblocraft$partTicks();var list=dynamicParts();for(int i=0;i<list.size();i++){var part=list.get(i);if(part.clientStatic!=null||!part.clientTickActive||part.isRemoved())continue;boolean detach=!part.isPassenger()&&part.getPassengers().isEmpty();if(detach!=part.clientTickDetached){if(detach)ticks.remove(part);else ticks.add(part);part.clientTickDetached=detach;}}}});
        ClientTickEvents.END_CLIENT_TICK.register(mc->{if(com.roblocraft.parts.PartsTickPolicy.CLIENT&&mc.level!=null){var list=dynamicParts();for(int i=0;i<list.size();i++){var part=list.get(i);if(part.clientTickDetached&&!part.isRemoved()&&part.clientStatic==null){part.tickCount++;part.setOldPosAndRot();part.tick();}}}});
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
        com.roblocraft.RobloxServer.modeChanged = id -> { var list = parts(); for (int i = 0; i < list.size(); i++) if (id.equals(list.get(i).bodyOwner())) list.get(i).bodyModeChanged(); };
    }

    private static boolean tracked(PhysicsPartEntity part) {
        int at = part.staticIndex;
        return at >= 0 && at < PARTS.size() && PARTS.get(at) == part;
    }

    private static void add(Entity entity) {
        if (entity instanceof PhysicsPartEntity part) {
            if (tracked(part)) return;
            staticChanged();
            part.staticIndex = PARTS.size();
            PARTS.add(part);
            part.clientLook = ClientParts.of(part.getId());
            if (part.hasEffects()) syncEffect(part);
            com.roblocraft.parts.LargeParts.update(part);
        } else if (!OTHERS.contains(entity)) OTHERS.add(entity);
    }

    private static void remove(Entity entity) {
        if(entity instanceof PhysicsPartEntity part)com.roblocraft.parts.LargeParts.remove(part);
        if (entity instanceof PhysicsPartEntity part) {
            staticChanged();
            if (!EFFECT_PARTS.isEmpty()) EFFECT_PARTS.remove(part);
            if (!tracked(part)) { part.staticIndex = -1; return; }
            int at = part.staticIndex;
            var last = PARTS.remove(PARTS.size() - 1);
            if (last != part) { PARTS.set(at, last); last.staticIndex = at; }
            part.staticIndex = -1;
        } else OTHERS.remove(entity);
    }

    private static void clear() {
        for (var part : PARTS) { part.staticIndex = -1; com.roblocraft.parts.LargeParts.remove(part); }
        PARTS.clear();
        EFFECT_PARTS.clear();
        OTHERS.clear();
        staticChanged();
        level = null;
    }

    private static void audit(Minecraft mc) {
        if (mc.level == null) { if (level != null) clear(); return; }
        if (level == mc.level && mc.level.getEntityCount() == PARTS.size() + OTHERS.size()) return;
        for (var part : PARTS) part.staticIndex = -1;
        PARTS.clear();
        EFFECT_PARTS.clear();
        OTHERS.clear();
        staticChanged();
        level = mc.level;
        for (var entity : mc.level.entitiesForRendering()) add(entity);
    }
}
