package com.roblocraft.f3x;

import java.util.ArrayList;

public final class F3xHistory<T> {
    private final ArrayList<T> records = new ArrayList<>();
    private int cursor;
    public void add(T record) {
        records.subList(cursor, records.size()).clear();
        records.add(record);
        if (records.size() > 100) records.removeFirst();
        cursor = records.size();
    }
    public T undoRecord() { return cursor > 0 ? records.get(cursor - 1) : null; }
    public T redoRecord() { return cursor < records.size() ? records.get(cursor) : null; }
    public void undone() { if (cursor > 0) cursor--; }
    public void redone() { if (cursor < records.size()) cursor++; }
    public int undoCount() { return cursor; }
    public int redoCount() { return records.size() - cursor; }
}
