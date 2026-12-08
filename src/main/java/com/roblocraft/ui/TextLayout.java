package com.roblocraft.ui;

public final class TextLayout {
    public enum XAlign { LEFT, CENTER, RIGHT }
    public enum YAlign { TOP, CENTER, BOTTOM }
    public record Placement(float x, float y, float baseline) {}
    public static int ascender(int size) { return Math.round(984f * (size + 1) / 1257); }
    public static float emSize(int size) { return (size + 1) * 1000f / 1257; }
    public static Placement place(float x, float y, float w, float h, int size, int lines,
                                  int textWidth, XAlign xa, YAlign ya) {
        int height = size * lines;
        float ax = Math.round(x + (xa == XAlign.CENTER ? w / 2 : xa == XAlign.RIGHT ? w : 0));
        float ay = Math.round(y + (ya == YAlign.CENTER ? h / 2 : ya == YAlign.BOTTOM ? h : 0));
        float left = ax - (xa == XAlign.CENTER ? textWidth / 2 : xa == XAlign.RIGHT ? textWidth : 0);
        float top = ay - (ya == YAlign.CENTER ? height / 2 : ya == YAlign.BOTTOM ? height : 0);
        float baseline = top + ascender(size);
        return new Placement(left, baseline - 7, baseline);
    }
}
