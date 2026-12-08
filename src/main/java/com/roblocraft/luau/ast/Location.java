package com.roblocraft.luau.ast;

public final class Location {
    public Position begin;
    public Position end;

    public Location() {
        begin = new Position(0, 0);
        end = new Position(0, 0);
    }

    public Location(Position begin, Position end) {
        this.begin = begin.copy();
        this.end = end.copy();
    }

    public Location(Position begin, int length) {
        this.begin = begin.copy();
        this.end = new Position(begin.line, begin.column + length);
    }

    public Location(Location begin, Location end) {
        this.begin = begin.begin.copy();
        this.end = end.end.copy();
    }

    public Location copy() {
        return new Location(begin, end);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Location rhs)) {
            return false;
        }
        return begin.equals(rhs.begin) && end.equals(rhs.end);
    }

    @Override
    public int hashCode() {
        return 31 * begin.hashCode() + end.hashCode();
    }

    public boolean encloses(Location l) {
        return begin.le(l.begin) && end.ge(l.end);
    }

    public boolean overlaps(Location l) {
        return (begin.le(l.begin) && end.ge(l.begin)) || (begin.le(l.end) && end.ge(l.end)) || (begin.ge(l.begin) && end.le(l.end));
    }

    public boolean contains(Position p) {
        return begin.le(p) && p.lt(end);
    }

    public boolean containsClosed(Position p) {
        return begin.le(p) && p.le(end);
    }

    public void extend(Location other) {
        if (other.begin.lt(begin)) {
            begin = other.begin.copy();
        }
        if (other.end.gt(end)) {
            end = other.end.copy();
        }
    }

    public void shift(Position start, Position oldEnd, Position newEnd) {
        begin.shift(start, oldEnd, newEnd);
        end.shift(start, oldEnd, newEnd);
    }
}
