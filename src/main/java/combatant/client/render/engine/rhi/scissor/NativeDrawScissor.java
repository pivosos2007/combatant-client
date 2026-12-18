/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.scissor;

/**
 * Immutable half-open, target-local pixel rectangle with a top-left origin. Coordinates may
 * extend beyond the target and are not scaled UI units. No global clip state is read or changed.
 * @param x left edge in pixels, possibly negative
 * @param y top edge in pixels, possibly negative
 * @param width nonnegative horizontal extent in pixels
 * @param height nonnegative vertical extent in pixels
 */
public record NativeDrawScissor(int x, int y, int width, int height) {
    /** @throws IllegalArgumentException if either extent is negative */
    public NativeDrawScissor {
        if (width < 0 || height < 0) throw new IllegalArgumentException("Negative scissor extent");
    }

    /**
     * Clips both edges to the target bounds using long arithmetic for endpoint addition.
     * Empty intersections retain a zero extent; an unchanged rectangle may be returned by identity.
     * @param targetWidth nonnegative target width in pixels
     * @param targetHeight nonnegative target height in pixels
     * @return the intersection in the same top-left coordinate space
     * @throws IllegalArgumentException if either target extent is negative
     */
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

    /** @return whether either extent is zero, without considering a target */
    public boolean empty() { return width == 0 || height == 0; }

    /**
     * Converts the clipped top edge to the GL bottom-left scissor origin. Does not intersect or
     * validate the rectangle; first clip against the same target to keep the result in bounds.
     * @param targetHeight height of that target in pixels
     * @return bottom edge measured upward from the target bottom
     */
    public int glY(int targetHeight) {
        return targetHeight - y - height;
    }
}
