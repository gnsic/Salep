package com.salep.editor;

import java.util.ArrayDeque;

final class History {
    private final ArrayDeque<Project> past = new ArrayDeque<>(), future = new ArrayDeque<>();

    boolean canUndo() { return !past.isEmpty(); }
    boolean canRedo() { return !future.isEmpty(); }

    void commit(Project before) {
        if (past.size() == 40) past.removeFirst();
        past.addLast(before);
        future.clear();
    }

    Project undo(Project current) {
        if (!canUndo()) return current;
        future.addLast(current);
        return past.removeLast();
    }

    Project redo(Project current) {
        if (!canRedo()) return current;
        past.addLast(current);
        return future.removeLast();
    }

    void clear() {
        past.clear();
        future.clear();
    }
}
