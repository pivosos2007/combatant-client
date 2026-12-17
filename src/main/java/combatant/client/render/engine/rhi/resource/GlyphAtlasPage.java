/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import combatant.client.render.engine.Texture;

/**
 * Registry-owned physical glyph texture. Font retirement revokes admission of new pins but
 * preserves already pinned CPU submissions; the registry schedules destruction after their
 * release and a covering frame fence. Page operations that mutate pin counts or ownership
 * belong to the render thread. A page reference alone does not acquire a pin.
 */
public final class GlyphAtlasPage {
    private final GlyphAtlasManager owner;
    private final Texture texture;
    private final int width;
    private final int height;
    private final boolean msdf;
    final long bytes;
    int pins;
    volatile boolean retired;

    GlyphAtlasPage(GlyphAtlasManager owner, Texture texture, int width, int height, boolean msdf) {
        this.owner = owner;
        this.texture = texture;
        this.width = width;
        this.height = height;
        this.msdf = msdf;
        bytes = (long) width * height * (msdf ? 4 : 1);
    }

    /** Borrowed texture; callers must not close it or assume that a retained page reference pins it. */
    public Texture texture() { return texture; }
    public int width() { return width; }
    public int height() { return height; }
    public boolean msdf() { return msdf; }

    /**
     * Tests registry identity and whether that registry is open, including retired pages.
     * This is not a pin-admission or native texture readiness check.
     */
    public boolean belongsTo(GlyphAtlasManager registry) {
        return owner == registry && !owner.isClosed();
    }

    /** True before logical retirement while the owner is open; not a GPU upload completion check. */
    public boolean isLive() {
        return !owner.isClosed() && !retired;
    }

    /** Tests whether any CPU submissions hold pins; it does not identify a particular caller. */
    public boolean isPinned() {
        return !owner.isClosed() && pins > 0;
    }

    /** Ends font ownership idempotently; the registry retains the physical texture until retirement. */
    public void retire() {
        owner.retirePage(this);
    }

    /** Records reported glyph and byte counts for a live page; does not perform an upload. */
    public void recordUpload(int glyphs, int bytes) {
        if (isLive()) owner.onDirtyRectUpload(glyphs, bytes);
    }

    /**
     * Releases exactly one successful registry retain. The shared handle cannot distinguish
     * different callers; unbalanced releases of a registered page throw. After registry teardown
     * or removal, release is ignored. The final pin on a retired page makes it eligible for sealing.
     */
    public void release() {
        owner.releasePage(this);
    }
}
