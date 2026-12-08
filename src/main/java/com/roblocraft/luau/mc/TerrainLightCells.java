package com.roblocraft.luau.mc;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

public final class TerrainLightCells extends BlockPos {
    private final long[] sections;
    private final long[][] masks;

    TerrainLightCells(int x, int y, int z, long[] sections, long[][] masks) {
        super(x, y, z);
        this.sections = sections;
        this.masks = masks;
    }

    public void forEachCell(Consumer<BlockPos> sink) {
        var cell = new BlockPos.MutableBlockPos();
        for (int s = 0; s < sections.length; s++) {
            int x = SectionPos.sectionToBlockCoord(SectionPos.x(sections[s])), y = SectionPos.sectionToBlockCoord(SectionPos.y(sections[s])), z = SectionPos.sectionToBlockCoord(SectionPos.z(sections[s]));
            long[] mask = masks[s];
            for (int word = 0; word < mask.length; word++) {
                for (long bits = mask[word]; bits != 0; bits &= bits - 1) {
                    int i = word << 6 | Long.numberOfTrailingZeros(bits);
                    sink.accept(cell.set(x + (i & 15), y + (i >> 8), z + (i >> 4 & 15)));
                }
            }
        }
    }
}
