package com.roblocraft.client.gear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.roblocraft.client.avatar.ObjMesh;
import com.roblocraft.client.gear.impl.ClassicSwordClientGear;
import com.roblocraft.gear.GearItem;
import com.roblocraft.gear.GearKind;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class McHeldGear {
    private static final float STUD = .36f;
    public static boolean raw;
    public static final float[] FIRST = {0, 0, 0, 0, 0, 0, 1}, THIRD = {0, 0, 0, 0, 0, 0, 1};
    private static final ItemTransform FIRST_HANDHELD_RIGHT = transform(0, -90, 25, 1.13f, 3.2f, 1.13f, .68f);
    private static final ItemTransform THIRD_HANDHELD_RIGHT = transform(0, -90, 55, 0, 4, .5f, .85f);
    private static final ItemTransform THIRD_ITEM = transform(0, 0, 0, 0, 3, 1, .55f);
    private static final Map<GearKind, Shape> SHAPES = new EnumMap<>(GearKind.class);
    private static final Map<GearKind, Shape> FIRST_SHAPES = new EnumMap<>(GearKind.class);

    private static final Map<GearKind, float[]> BOUNDS = new EnumMap<>(GearKind.class);
    private static final float GROUND_LONG = .8f, GROUND_COMPACT = .45f, GROUND_FLOOR = -.125f;

    private enum HoldStyle { BLADE, GUN, COMPACT }

    private record Shape(Quaternionf rotation, Vector3f center, float extent) {}

    private static ItemTransform transform(float x, float y, float z, float tx, float ty, float tz, float scale) {
        return new ItemTransform(new Vector3f(x, y, z), new Vector3f(tx, ty, tz).div(16), new Vector3f(scale));
    }

    private static HoldStyle style(GearKind kind) {
        return switch (kind) {
            case SWORD, DARKHEART, ILLUMINA, VENOMSHANK, TROWEL -> HoldStyle.BLADE;
            case ROCKET_LAUNCHER, PAINTBALL_GUN, HYPERLASER_GUN, SLINGSHOT, GRAPPLE_HOOK -> HoldStyle.GUN;
            case SUPERBALL, TIMEBOMB, GRAVITY_COIL, SPEED_COIL, FUSE_BOMB, DANCE_POTION,
                SUBSPACE_TRIPMINE, BLOXY_COLA, PIZZA, WITCHES_BREW, TURKEY_LEG, TACO, CAKE,
                CHEEZBURGER, CHOCOLATE_MILK, HOT_CHOCOLATE, ICE_CREAM -> HoldStyle.COMPACT;
            case GRAB, CLONE, HAMMER, MOVE -> throw new IllegalArgumentException(kind.id);
        };
    }

    public static boolean dropped(ItemStack stack, ItemDisplayContext context) {
        return context == ItemDisplayContext.GROUND && stack.getItem() instanceof GearItem gear && !gear.kind.buildTool() && (gear.kind == GearKind.SUPERBALL || !gear.kind.mesh.isEmpty());
    }

    private static float[] bounds(GearKind kind) {
        return BOUNDS.computeIfAbsent(kind, k -> {
            float[] v = ObjMesh.get("gear/" + (k == GearKind.SUPERBALL ? "sphere" : k.mesh)).vertices();
            float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (int i = 0; i + 2 < v.length; i += 8)
                for (int a = 0; a < 3; a++) {
                    float c = v[i + a] * k.scale;
                    b[a] = Math.min(b[a], c);
                    b[a + 3] = Math.max(b[a + 3], c);
                }
            return b;
        });
    }

    public static void renderDropped(ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light) {
        var kind = ((GearItem) stack.getItem()).kind;
        float[] b = bounds(kind);
        float ex = b[3] - b[0], ey = b[4] - b[1], ez = b[5] - b[2];
        float longest = Math.max(.01f, Math.max(ex, Math.max(ey, ez)));
        float second = ex + ey + ez - longest - Math.min(ex, Math.min(ey, ez));
        float s = Math.max(STUD, (longest > second * 1.45f ? GROUND_LONG : GROUND_COMPACT) / longest);
        pose.pushPose();
        pose.translate(0, GROUND_FLOOR, 0);
        pose.scale(s, s, s);
        pose.translate(-(b[0] + b[3]) / 2, -b[1], -(b[2] + b[5]) / 2);
        GearRenderer.ground(stack, pose, buffers, light);
        pose.popPose();
    }

    public static boolean handles(ItemStack stack, ItemDisplayContext context) {
        if (!(stack.getItem() instanceof GearItem gear) || gear.kind.buildTool()) return false;
        return switch (context) {
            case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> true;
            default -> false;
        };
    }

    private static Shape shape(GearKind kind) {
        return SHAPES.computeIfAbsent(kind, McHeldGear::measure);
    }

    private static Shape firstShape(GearKind kind) {
        return FIRST_SHAPES.computeIfAbsent(kind, k -> measure(k, switch (k) {
            case PIZZA -> align(new Vector3f(-1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(-.8f, .6f, -.2f), new Vector3f(0, 0, 1));
            case HOT_CHOCOLATE -> new Quaternionf().rotateY((float) Math.toRadians(-145)).rotateX(-(float) Math.PI / 2);
            case TIMEBOMB -> new Quaternionf().rotateX(-(float) Math.PI / 2);
            default -> orientation(k);
        }));
    }

    private static Quaternionf orientation(GearKind kind) {
        return switch (style(kind)) {
            case BLADE -> align(kind == GearKind.TROWEL ? new Vector3f(0, 1, 0) : new Vector3f(0, 0, 1), kind == GearKind.TROWEL ? new Vector3f(0, 0, 1) : new Vector3f(0, 1, 0), new Vector3f(1, 1, 0), new Vector3f(0, 0, 1));
            case GUN -> switch (kind) {
                case ROCKET_LAUNCHER -> align(new Vector3f(-1, 0, 0), new Vector3f(0, 0, -1), new Vector3f(0, 0, -1), new Vector3f(0, 1, 0));
                case PAINTBALL_GUN -> align(new Vector3f(0, -1, 0), new Vector3f(0, 0, -1), new Vector3f(0, 0, -1), new Vector3f(0, 1, 0));
                default -> new Quaternionf();
            };
            case COMPACT -> switch (kind) {
                case PIZZA, GRAVITY_COIL, SPEED_COIL -> new Quaternionf().rotateX((float) Math.PI / 2);
                case ICE_CREAM -> new Quaternionf().rotateX(-(float) Math.PI / 2);
                case TACO -> new Quaternionf().rotateY((float) Math.PI / 2);
                default -> new Quaternionf();
            };
        };
    }

    private static Vector3f meshScale(GearKind kind) {
        var custom = GearClientBehaviors.get(kind);
        var scale = custom instanceof ClassicSwordClientGear sword ? sword.heldScale() : new Vector3f(kind.scale);
        if (kind == GearKind.SWORD || com.roblocraft.gear.impl.ClassicSwordGear.family(kind)) scale.x *= 1.7f;
        return scale;
    }

    private static Shape measure(GearKind kind) {
        return measure(kind, orientation(kind));
    }

    private static Shape measure(GearKind kind, Quaternionf rotation) {
        float[] v = ObjMesh.get("gear/" + (kind == GearKind.SUPERBALL ? "sphere" : kind.mesh)).vertices();
        var scale = meshScale(kind);
        var min = new Vector3f(Float.MAX_VALUE);
        var max = new Vector3f(-Float.MAX_VALUE);
        var p = new Vector3f();
        for (int i = 0; i + 2 < v.length; i += 8) {
            rotation.transform(p.set(v[i], v[i + 1], v[i + 2]).mul(scale));
            min.min(p);
            max.max(p);
        }
        var size = new Vector3f(max).sub(min);
        return new Shape(rotation, new Vector3f(min).add(max).mul(.5f), Math.max(.1f, Math.max(size.x, Math.max(size.y, size.z))));
    }

    private static Vector3f gunHandle(GearKind kind) {
        var point = switch (kind) {
            case ROCKET_LAUNCHER -> new Vector3f(1, 0, .5f);
            case PAINTBALL_GUN -> new Vector3f(0, 1.6f, 1.1f);
            case HYPERLASER_GUN -> new Vector3f(0, -.5f, 1.1f);
            case GRAPPLE_HOOK -> new Vector3f(0, -.9f, 2.35f);
            case SLINGSHOT -> new Vector3f(0, -.9f, 0);
            default -> throw new IllegalArgumentException(kind.id);
        };
        return orientation(kind).transform(point.mul(meshScale(kind)));
    }

    private static Quaternionf align(Vector3f from, Vector3f fromUp, Vector3f to, Vector3f toUp) {
        var direction = new Vector3f(to).normalize();
        var rotation = new Quaternionf().rotationTo(from, direction);
        var up = rotation.transform(new Vector3f(fromUp));
        up.sub(new Vector3f(direction).mul(up.dot(direction))).normalize();
        var targetUp = new Vector3f(toUp);
        targetUp.sub(new Vector3f(direction).mul(targetUp.dot(direction))).normalize();
        float roll = (float) Math.atan2(direction.dot(new Vector3f(up).cross(targetUp)), up.dot(targetUp));
        return new Quaternionf().rotationAxis(roll, direction).mul(rotation);
    }

    public static boolean armCoil(LivingEntity entity, ItemStack stack) {
        return GearClient.mcMode(entity.getId()) && stack.getItem() instanceof GearItem gear
            && (gear.kind == GearKind.GRAVITY_COIL || gear.kind == GearKind.SPEED_COIL);
    }

    public static void renderArmCoil(LivingEntity entity, ItemStack stack, boolean left, float centerX, PoseStack pose, MultiBufferSource buffers, int light) {
        var kind = ((GearItem) stack.getItem()).kind;
        float[] b = bounds(kind);
        pose.pushPose();
        pose.translate(left ? -centerX : centerX, .4f, 0);
        pose.mulPose(new Quaternionf().rotateX((float) Math.PI / 2));
        pose.scale(left ? -.29f : .29f, .29f, .18f);
        pose.translate(-(b[0] + b[3]) / 2, -(b[1] + b[4]) / 2, -(b[2] + b[5]) / 2);
        GearRenderer.held(stack, entity.getId(), pose, buffers, light);
        pose.popPose();
    }

    public static void render(LivingEntity entity, ItemStack stack, ItemDisplayContext context, boolean left, PoseStack pose, MultiBufferSource buffers, int light) {
        var kind = ((GearItem) stack.getItem()).kind;
        boolean first = context == ItemDisplayContext.FIRST_PERSON_LEFT_HAND || context == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        float[] t = first ? FIRST : THIRD;
        var shape = first ? firstShape(kind) : shape(kind);
        var style = style(kind);
        float side = left ? -1 : 1;
        pose.pushPose();
        if (first) HeldTuning.apply(kind, left, pose);
        pose.translate(side * t[3], t[4], t[5]);
        pose.mulPose(new Quaternionf().rotateYXZ((float) Math.toRadians(side * t[1]), (float) Math.toRadians(t[0]), (float) Math.toRadians(side * t[2])));
        pose.scale(side * t[6], t[6], t[6]);
        switch (style) {
            case BLADE -> {
                boolean lunge = (kind == GearKind.SWORD || com.roblocraft.gear.impl.ClassicSwordGear.family(kind)) && GearClientState.out(entity.getId());
                if (lunge) {
                    if (first) pose.translate(.08f, -.1f, -.12f);
                    var forward = first ? new Vector3f(-.22f, .08f, -1) : new Vector3f(0, 1, 0);
                    var up = first ? new Vector3f(0, 1, 0) : new Vector3f(0, 0, 1);
                    pose.mulPose(align(new Vector3f(1, 1, 0).normalize(), new Vector3f(0, 0, 1), forward, up));
                    float s = (first ? .68f : .85f) * .84f / shape.extent;
                    pose.scale(s, s, s);
                    var handle = shape.rotation.transform(kind.grip(false).getTranslation(new Vector3f()).mul(meshScale(kind)));
                    pose.translate(-handle.x, -handle.y, -handle.z);
                } else {
                    if (first) pose.translate(-.02f, .12f, 0);
                    var display = first ? FIRST_HANDHELD_RIGHT : THIRD_HANDHELD_RIGHT;
                    display.apply(false, pose);
                    float s = .84f / shape.extent;
                    pose.scale(s, s, s);
                    pose.translate(-shape.center.x, -shape.center.y, -shape.center.z);
                }
            }
            case GUN -> {
                if (first) {
                    pose.translate(.12f, -.12f, -.12f);
                    if (!raw) pose.mulPose(align(new Vector3f(0, 0, -1), new Vector3f(0, 1, 0), new Vector3f(-.22f, .08f, -1), new Vector3f(0, 1, 0)));
                } else {
                    if (!raw) pose.mulPose(align(new Vector3f(0, 0, -1), new Vector3f(0, 1, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1)));
                }
                float s = (first ? kind == GearKind.SLINGSHOT ? .6f : kind == GearKind.ROCKET_LAUNCHER || kind == GearKind.PAINTBALL_GUN ? 1.3f : .9f : .9f) / shape.extent;
                pose.scale(s, s, s);
                var handle = gunHandle(kind);
                pose.translate(-handle.x, -handle.y, -handle.z);
            }
            case COMPACT -> {
                boolean upright = first && (kind == GearKind.TIMEBOMB || kind == GearKind.HOT_CHOCOLATE || kind == GearKind.PIZZA || kind == GearKind.CAKE);
                if (upright) pose.translate(-.1f, .22f, -.12f);
                else (first ? FIRST_HANDHELD_RIGHT : THIRD_ITEM).apply(false, pose);
                float s = (upright ? kind == GearKind.PIZZA ? .52f : .44f : .65f) / shape.extent;
                pose.scale(s, s, s);
                pose.translate(-shape.center.x, -shape.center.y, -shape.center.z);
            }
        }
        if (!raw) pose.mulPose(shape.rotation);
        if (kind == GearKind.SWORD || com.roblocraft.gear.impl.ClassicSwordGear.family(kind)) pose.scale(1.7f, 1, 1);
        boolean hand = com.roblocraft.client.avatar.VertexLighting.flatHandLighting;
        try {
            com.roblocraft.client.avatar.VertexLighting.flatHandLighting = first && style == HoldStyle.BLADE;
            GearRenderer.held(stack, entity.getId(), pose, buffers, light);
        } finally {
            com.roblocraft.client.avatar.VertexLighting.flatHandLighting = hand;
            pose.popPose();
        }
    }
}
