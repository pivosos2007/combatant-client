/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import combatant.client.render.engine.Texture;

/** One physical glyph texture; pins belong to resolved CPU submissions. */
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

    public Texture texture() { return texture; }
    public int width() { return width; }
    public int height() { return height; }
    public boolean msdf() { return msdf; }

    /** The registry identity is the backend generation; pages never migrate between registries. */
    public boolean belongsTo(GlyphAtlasManager registry) {
        return owner == registry && !owner.isClosed();
    }

    public boolean isLive() {
        return !owner.isClosed() && !retired;
    }

    public boolean isPinned() {
        return !owner.isClosed() && pins > 0;
    }

    /** Ends font ownership on the registry that allocated this page. */
    public void retire() {
        owner.retirePage(this);
    }

    public void recordUpload(int glyphs, int bytes) {
        if (isLive()) owner.onDirtyRectUpload(glyphs, bytes);
    }

    /** Releases one pin obtained from the registry; the handle itself is shared. */
    public void release() {
        owner.releasePage(this);
    }
}
