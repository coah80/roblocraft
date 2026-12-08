package com.roblocraft.f3x;

import com.roblocraft.physics.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import java.util.*;

public final class F3xBlocks {
    public static boolean selectable(BlockState s) {
        var b = s.getBlock();
        return !s.isAir() && !s.hasBlockEntity() && b != Blocks.BEDROCK && b != Blocks.BARRIER
            && b != Blocks.END_PORTAL_FRAME && b != Blocks.END_PORTAL && b != Blocks.NETHER_PORTAL
            && b != Blocks.SPAWNER && !(b instanceof CommandBlock) && b != Blocks.JIGSAW && b != Blocks.STRUCTURE_BLOCK;
    }
    public static DyeColor nearest(int rgb) {
        DyeColor best = DyeColor.WHITE;
        long distance = Long.MAX_VALUE;
        for (var c : DyeColor.values()) {
            int color = c.getTextureDiffuseColor();
            long d = 0;
            for (int shift : new int[]{0, 8, 16}) { long delta = (rgb >> shift & 255) - (color >> shift & 255); d += delta * delta; }
            if (d < distance) { best = c; distance = d; }
        }
        return best;
    }
    private static BlockState colored(DyeColor c, String family) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(c.getName() + "_" + family)).defaultBlockState();
    }
    public static BlockState paint(BlockState s, int rgb) {
        if (!selectable(s) || s.getBlock() instanceof BedBlock || s.getBlock() instanceof CarpetBlock) return s;
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        String family = s.getBlock() instanceof StainedGlassPaneBlock || s.getBlock() == Blocks.GLASS_PANE ? "stained_glass_pane"
            : (s.getBlock() instanceof StainedGlassBlock || s.getBlock() == Blocks.GLASS) ? "stained_glass"
            : id.endsWith("_wool") ? "wool" : id.endsWith("terracotta") ? "terracotta"
            : s.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO) ? "concrete" : null;
        if (family == null) return s;
        var result = colored(nearest(rgb), family);
        for (var property : s.getProperties()) if (result.hasProperty(property)) result = copyProperty(s, result, property);
        return result;
    }
    private static <T extends Comparable<T>> BlockState copyProperty(BlockState a, BlockState b, net.minecraft.world.level.block.state.properties.Property<T> p) { return b.setValue(p, a.getValue(p)); }
    public static BlockState material(Material m, int rgb) {
        return switch (m) {
            case Plastic, SmoothPlastic -> colored(nearest(rgb), "concrete");
            case Wood, WoodPlanks -> Blocks.OAK_PLANKS.defaultBlockState();
            case Brick -> Blocks.BRICKS.defaultBlockState();
            case Cobblestone -> Blocks.COBBLESTONE.defaultBlockState();
            case Concrete -> Blocks.SMOOTH_STONE.defaultBlockState();
            case Metal, DiamondPlate, Foil -> Blocks.IRON_BLOCK.defaultBlockState();
            case Grass -> Blocks.GRASS_BLOCK.defaultBlockState();
            case Ice -> Blocks.ICE.defaultBlockState();
            case Marble -> Blocks.QUARTZ_BLOCK.defaultBlockState();
            case Granite -> Blocks.GRANITE.defaultBlockState();
            case Pebble -> Blocks.GRAVEL.defaultBlockState();
            case Sand -> Blocks.SAND.defaultBlockState();
            case Slate -> Blocks.DEEPSLATE.defaultBlockState();
            case Fabric -> colored(nearest(rgb), "wool");
            case CorrodedMetal -> Blocks.OXIDIZED_COPPER.defaultBlockState();
            case Neon -> Blocks.SEA_LANTERN.defaultBlockState();
            case Glass -> rgb == 0xffffff ? Blocks.GLASS.defaultBlockState() : colored(nearest(rgb), "stained_glass");
            default -> throw new IllegalArgumentException("Unsupported F3X material");
        };
    }
    public static BlockState material(Material m, BlockState source, int fallback) {
        String id=BuiltInRegistries.BLOCK.getKey(source.getBlock()).getPath();
        DyeColor dye=null;
        for(var c:DyeColor.values())if(id.startsWith(c.getName()+"_")){dye=c;break;}
        if(dye==null)return material(m,fallback);
        return switch(m){case Plastic,SmoothPlastic->colored(dye,"concrete");case Fabric->colored(dye,"wool");case Glass->colored(dye,"stained_glass");default->material(m,fallback);};
    }
    public static BlockPos rotate(BlockPos p, double x, double y, double z, int axis, int turns) {
        double[] v = {p.getX() + .5 - x, p.getY() + .5 - y, p.getZ() + .5 - z};
        for (int i = 0; i < Math.floorMod(turns, 4); i++) {
            int a = (axis + 1) % 3, b = (axis + 2) % 3;
            double t = v[a]; v[a] = -v[b]; v[b] = t;
        }
        double[] result = {v[0] + x - .5, v[1] + y - .5, v[2] + z - .5};
        for (double d : result) if (Math.abs(d - Math.rint(d)) > 1e-6) throw new IllegalArgumentException("Region does not align with the block grid at this pivot");
        return new BlockPos((int)Math.rint(result[0]), (int)Math.rint(result[1]), (int)Math.rint(result[2]));
    }
    public static BlockState rotateState(BlockState s, int axis, int turns) {
        if (axis == 1) return s.rotate(switch (Math.floorMod(-turns, 4)) { case 1 -> Rotation.CLOCKWISE_90; case 2 -> Rotation.CLOCKWISE_180; case 3 -> Rotation.COUNTERCLOCKWISE_90; default -> Rotation.NONE; });
        var q = new org.joml.Quaterniond().rotationAxis(Math.floorMod(turns, 4) * Math.PI / 2, axis == 0 ? 1 : 0, 0, axis == 2 ? 1 : 0);
        var next = com.roblocraft.gear.GearRules.placementState(s, q);
        if (next == null) throw new IllegalArgumentException("Block state cannot rotate on that axis");
        return next;
    }
}
