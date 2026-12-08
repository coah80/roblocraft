package com.roblocraft.luau.vm;

public final class LightUserdata {
    public final Object p;
    public final int tag;

    public LightUserdata(Object p, int tag) {
        this.p = p;
        this.tag = tag;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof LightUserdata other)) return false;
        return tag == other.tag && (p == other.p || (p != null && p instanceof Long && p.equals(other.p)));
    }

    @Override
    public int hashCode() {
        return (p instanceof Long l ? Long.hashCode(l) : System.identityHashCode(p)) ^ tag;
    }
}
