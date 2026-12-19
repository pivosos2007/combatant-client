/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import combatant.client.render.engine.Texture;
import combatant.client.render.engine.rhi.upload.Blaze3dFrameFence;

import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Render-thread atlas registry. Retired textures remain resident until all ordered
 * CPU submissions release their pins and the subsequent shared frame fence completes.
 */
public final class GlyphAtlasManager {
    private final Map<Texture, GlyphAtlasPage> pages = new IdentityHashMap<>();
    private ArrayDeque<GlyphAtlasPage> pending = new ArrayDeque<>();
    private final ArrayDeque<RetiredFrame> sealed = new ArrayDeque<>();
    private volatile boolean closed;
    private int glyphCount;
    private long uploadedBytes;
    private int dirtyUploads;
    private long registeredTextureBytes;
    private int retiredPages;
    private long retiredTextureBytes;
    private long pinnedTextureBytes;

    private record RetiredFrame(Blaze3dFrameFence fence, ArrayDeque<GlyphAtlasPage> pages) {}

    public GlyphAtlasPage registerPage(Texture texture, boolean msdf) {
        if (closed) throw new IllegalStateException("Glyph atlas registry is closed");
        if (texture == null || pages.containsKey(texture)) {
            throw new IllegalArgumentException("Invalid or duplicate glyph atlas texture");
        }
        GlyphAtlasPage page = new GlyphAtlasPage(this, texture, texture.getWidth(), texture.getHeight(), msdf);
        pages.put(texture, page);
        registeredTextureBytes += page.bytes;
        return page;
    }

    public void unregisterPage(Texture texture) {
        GlyphAtlasPage page = pages.remove(texture);
        if (page != null) registeredTextureBytes -= page.bytes;
    }

    public boolean isClosed() { return closed; }

    /** Pins a registered live page without allocating a separate lease object. */
    public GlyphAtlasPage retainPage(GlyphAtlasPage page) {
        if (page == null || !page.belongsTo(this) || !page.isLive() || pages.get(page.texture()) != page) return null;
        if (page.pins++ == 0) pinnedTextureBytes += page.bytes;
        return page;
    }

    void releasePage(GlyphAtlasPage page) {
        if (closed || pages.get(page.texture()) != page) return;
        if (page.pins <= 0) throw new IllegalStateException("Unbalanced glyph atlas pin");
        if (--page.pins == 0) {
            pinnedTextureBytes -= page.bytes;
            if (page.retired) pending.addLast(page);
        }
    }

    /** Ends font ownership; queued glyph geometry may continue using the physical texture. */
    void retirePage(GlyphAtlasPage page) {
        if (closed || pages.get(page.texture()) != page) return;
        if (page.retired) return;
        page.retired = true;
        retiredPages++;
        retiredTextureBytes += page.bytes;
        if (page.pins == 0) pending.addLast(page);
    }

    public boolean hasPendingRetirements() {
        return !pending.isEmpty();
    }

    /** Called after the final submission of the presented frame. */
    public void sealRetirements(Blaze3dFrameFence fence) {
        if (pending.isEmpty()) return;
        sealed.addLast(new RetiredFrame(fence.retain(), pending));
        pending = new ArrayDeque<>();
    }

    /** Polls without waiting, closing at most the supplied number of physical textures. */
    public void drainRetirements(int budget) {
        while (budget > 0 && !sealed.isEmpty()) {
            RetiredFrame frame = sealed.peekFirst();
            if (!frame.fence().isCompleted()) return;
            GlyphAtlasPage page = frame.pages().peekFirst();
            if (page == null) {
                sealed.removeFirst();
                frame.fence().release();
                continue;
            }
            page.texture().close();
            frame.pages().removeFirst();
            pages.remove(page.texture());
            registeredTextureBytes -= page.bytes;
            retiredPages--;
            retiredTextureBytes -= page.bytes;
            budget--;
            if (frame.pages().isEmpty()) {
                sealed.removeFirst();
                frame.fence().release();
            }
        }
    }

    public void onDirtyRectUpload(int glyphs, int bytes) {
        glyphCount += Math.max(0, glyphs);
        uploadedBytes += Math.max(0, bytes);
        dirtyUploads++;
    }

    /** Backend teardown only; the caller owns device/submission shutdown ordering. */
    public void clear() {
        if (closed) return;
        closed = true;
        RuntimeException failure = null;
        try {
            for (GlyphAtlasPage page : pages.values()) {
                try {
                    page.texture().close();
                } catch (RuntimeException error) {
                    if (failure == null) failure = error;
                    else failure.addSuppressed(error);
                }
            }
        } finally {
            for (RetiredFrame frame : sealed) frame.fence().release();
            sealed.clear();
            pending.clear();
            pages.clear();
            registeredTextureBytes = retiredTextureBytes = pinnedTextureBytes = 0;
            retiredPages = 0;
            resetUploadStats();
        }
        if (failure != null) throw failure;
    }

    void resetUploadStats() {
        glyphCount = 0;
        uploadedBytes = 0;
        dirtyUploads = 0;
    }

    public GlyphAtlasStats stats() {
        return new GlyphAtlasStats(pages.size() - retiredPages, glyphCount, dirtyUploads, uploadedBytes,
                registeredTextureBytes - retiredTextureBytes, retiredPages, retiredTextureBytes, pinnedTextureBytes);
    }

    public record GlyphAtlasStats(int pageCount, int glyphCount, int dirtyUploads, long uploadedBytes,
                                  long registeredTextureBytes, int retiredPages, long retiredTextureBytes,
                                  long pinnedTextureBytes) {
        public long physicalTextureBytes() {
            return registeredTextureBytes + retiredTextureBytes;
        }
    }
}
