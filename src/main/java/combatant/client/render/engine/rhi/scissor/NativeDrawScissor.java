/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.scissor;

/** Immutable target-local pixel rectangle in top-left coordinates, independent of global scissor state. */
public record NativeDrawScissor(int x, int y, int width, int height) {
    public NativeDrawScissor {
        if (width < 0 || height < 0) throw new IllegalArgumentException("Negative scissor extent");
    }

    /** Intersects against the target using wide arithmetic; empty intersections stay empty. */
    public NativeDrawScissor intersectTarget(int targetWidth, int targetHeight) {
        if (targetWidth < 0 || targetHeight < 0) throw new IllegalArgumentException("Negative target extent");
        int left = clamp(x, targetWidth), top = clamp(y, targetHeight);
        int right = clamp((long) x + width, targetWidth), bottom = clamp((long) y + height, targetHeight);
        if (left == x && top == y && right - left == width && bottom - top == height) return this;
        return new NativeDrawScissor(left, top, right - left, bottom - top);
    }

    private static int clamp(long value, int limit) {
        return (int) Math.max(0L, Math.min(value, limit));
    }

    public boolean empty() { return width == 0 || height == 0; }

    /** GL uses a bottom-left origin; call only on the intersection with this target. */
    public int glY(int targetHeight) {
        return targetHeight - y - height;
    }
}
