/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.text;

import java.lang.foreign.Arena;

/**
 * Owner-thread, operation-local shaping storage. Retains only the most recent exact face/text
 * pair, so measuring a sequence of prefixes does not accumulate all of their glyph data.
 * Replaced or closed entries keep native storage alive only while a borrowed run is open.
 */
final class PrivateTextShapingSession implements AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private Entry latest;
    private boolean closed;

    boolean isOwner() {
        return Thread.currentThread() == owner;
    }

    Entry acquire(OpenTypeShaper face, String text) {
        requireOwner();
        if (closed) throw new IllegalStateException("Private shaping session is closed");
        var previous = latest;
        if (previous != null && previous.face == face && previous.layout.text().equals(text)) return previous;
        var next = Entry.create(face, text);
        latest = next;
        if (previous != null) previous.retire();
        return next;
    }

    private void requireOwner() {
        if (!isOwner()) throw new IllegalStateException("Private shaping session owner required");
    }

    @Override public void close() {
        requireOwner();
        if (closed) return;
        closed = true;
        var previous = latest;
        latest = null;
        if (previous != null) previous.retire();
    }

    static final class Entry implements Runnable {
        private final OpenTypeShaper face;
        private final OpenTypeShaper.Layout layout;
        private final Arena arena;
        private final Thread owner = Thread.currentThread();
        private int readers;
        private boolean retired;

        private Entry(OpenTypeShaper face, OpenTypeShaper.Layout layout, Arena arena) {
            this.face = face;
            this.layout = layout;
            this.arena = arena;
        }

        private static Entry create(OpenTypeShaper face, String text) {
            Arena arena = Arena.ofConfined();
            try {
                return new Entry(face, face.layout(text, bytes -> arena.allocate(bytes, 8)), arena);
            } catch (RuntimeException | Error failure) {
                arena.close();
                throw failure;
            }
        }

        OpenTypeShaper.ShapedRun borrow() {
            requireOwner();
            if (retired) throw new IllegalStateException("Private shaping entry is retired");
            var run = new OpenTypeShaper.ShapedRun(layout, this);
            readers++;
            return run;
        }

        private void requireOwner() {
            if (Thread.currentThread() != owner) throw new IllegalStateException("Private shaping entry owner required");
        }

        private void retire() {
            requireOwner();
            retired = true;
            if (readers == 0) arena.close();
        }

        @Override public void run() {
            requireOwner();
            if (readers == 0) throw new IllegalStateException("Private shaping entry has no active reader");
            if (--readers == 0 && retired) arena.close();
        }
    }
}
