/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import combatant.client.render.engine.Texture;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Resource-owned glyph atlas registry and dirty-upload stats.
 */
public final class GlyphAtlasManager {
    private final Map<Texture, GlyphAtlasPage> pages = new IdentityHashMap<>();
    private int glyphCount;
    private long uploadedBytes;
    private int dirtyUploads;
    private long registeredTextureBytes;

    public void registerPage(Texture texture, boolean msdf) {
        if (texture == null || pages.containsKey(texture)) {
            throw new IllegalArgumentException("Invalid or duplicate glyph atlas texture");
        }
        GlyphAtlasPage page = new GlyphAtlasPage(texture, texture.getWidth(), texture.getHeight(), msdf);
        pages.put(texture, page);
        registeredTextureBytes += textureBytes(page);
    }

    public void unregisterPage(Texture texture) {
        GlyphAtlasPage page = pages.remove(texture);
        if (page != null) registeredTextureBytes -= textureBytes(page);
    }

    public void onDirtyRectUpload(int glyphs, int bytes) {
        glyphCount += Math.max(0, glyphs);
        uploadedBytes += Math.max(0, bytes);
        dirtyUploads++;
    }

    public void clear() {
        pages.clear();
        registeredTextureBytes = 0;
        resetUploadStats();
    }

    void resetUploadStats() {
        glyphCount = 0;
        uploadedBytes = 0;
        dirtyUploads = 0;
    }

    public GlyphAtlasStats stats() {
        return new GlyphAtlasStats(pages.size(), glyphCount, dirtyUploads, uploadedBytes, registeredTextureBytes);
    }

    private static long textureBytes(GlyphAtlasPage page) {
        return (long) page.width() * page.height() * (page.msdf() ? 4 : 1);
    }

    public record GlyphAtlasStats(int pageCount, int glyphCount, int dirtyUploads, long uploadedBytes, long registeredTextureBytes) {
    }
}
