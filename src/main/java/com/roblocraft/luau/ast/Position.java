package com.roblocraft.luau.ast;

public final class Position {
    public static final int MISSING = 0xFFFFFFFF;

    public int line;
    public int column;

    public Position(int line, int column) {
        this.line = line;
        this.column = column;
    }

    public static Position missing() {
        return new Position(MISSING, MISSING);
    }

    public Position copy() {
        return new Position(line, column);
    }

    public boolean hasValue() {
        return line != MISSING || column != MISSING;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Position rhs)) {
            return false;
        }
        return column == rhs.column && line == rhs.line;
    }

    @Override
    public int hashCode() {
        return 31 * line + column;
    }

    public boolean lt(Position rhs) {
        if (line == rhs.line) {
            return Integer.compareUnsigned(column, rhs.column) < 0;
        }
        return Integer.compareUnsigned(line, rhs.line) < 0;
    }

    public boolean gt(Position rhs) {
        if (line == rhs.line) {
            return Integer.compareUnsigned(column, rhs.column) > 0;
        }
        return Integer.compareUnsigned(line, rhs.line) > 0;
    }

    public boolean le(Position rhs) {
        return equals(rhs) || lt(rhs);
    }

    public boolean ge(Position rhs) {
        return equals(rhs) || gt(rhs);
    }

    public void shift(Position start, Position oldEnd, Position newEnd) {
        if (ge(start)) {
            if (Integer.compareUnsigned(line, oldEnd.line) > 0) {
                line += (newEnd.line - oldEnd.line);
            } else {
                line = newEnd.line;
                column += (newEnd.column - oldEnd.column);
            }
        }
    }
}
