/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import combatant.client.render.engine.Texture;
import combatant.client.render.engine.rhi.upload.Blaze3dFrameFence;
import combatant.client.util.logging.DebugLog;

import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Render-thread registry and retirement owner for glyph atlas textures.
 *
 * <p>Each page binds one texture to its originating registry. Logical retirement revokes new
 * pin admissions while pinned CPU submissions keep the texture resident. Unpinned retired pages
 * are sealed behind a retained shared frame fence and closed in submission order only after that
 * fence reports completion. Construction, pin changes and retirement queue mutations are confined
 * to the render thread; {@link GlyphAtlasPage} readiness predicates only observe the volatile
 * closed and retired flags and do not synchronize pin counts.</p>
 *
 * <p>Payload byte estimates assume one byte per pixel for bitmap pages and four bytes per pixel
 * for MSDF pages; the registry neither inspects the texture format nor reserves device memory.
 * {@link #clear()} is a terminal teardown that closes every registered texture, including pinned,
 * pending and sealed pages, and releases retained fence references without waiting for the GPU.</p>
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

    /**
     * Registers a texture as a new live atlas page.
     *
     * @param texture non-null texture not already registered; its current extent is sampled for
     *                the page and payload estimate
     * @param msdf whether the page stores four-byte MSDF pixels instead of one-byte coverage
     * @return the new unpinned, unretired page owned by this registry
     * @throws IllegalStateException if the registry has been closed by {@link #clear()}
     * @throws IllegalArgumentException if the texture is null or already registered
     */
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

    /**
     * Detaches a live, unretired page from this registry without closing its texture.
     *
     * <p>The caller becomes responsible for destroying the texture after all existing pins and
     * submissions have finished, or for closing it immediately when the page was never published.
     * A detached page no longer accepts pins or releases, and later registration of the same
     * texture creates an independent page. Unregistering a retired or pinned page is not supported:
     * it bypasses deferred destruction and pending/sealed entries retain their reference.</p>
     *
     * @param texture texture whose live page is detached; null or an unregistered texture is ignored
     */
    public void unregisterPage(Texture texture) {
        GlyphAtlasPage page = pages.get(texture);
        if (page == null || page.retired) return;
        pages.remove(texture);
        registeredTextureBytes -= page.bytes;
    }

    /** @return whether terminal teardown has permanently closed this registry */
    public boolean isClosed() { return closed; }

    /**
     * Acquires one pin on a live, currently registered page of this registry without allocating
     * a separate lease object. Pins do not check native texture readiness or device state; every
     * successful call must be paired with one {@link GlyphAtlasPage#release()}.
     *
     * @param page candidate page
     * @return the same page when it belongs to this open registry, is live and is still registered;
     *         null for null, foreign, closed, retired or detached pages
     */
    public GlyphAtlasPage retainPage(GlyphAtlasPage page) {
        if (page == null || !page.belongsTo(this) || !page.isLive() || pages.get(page.texture()) != page) return null;
        if (page.pins++ == 0) pinnedTextureBytes += page.bytes;
        return page;
    }

    /**
     * Releases one pin registered by {@link #retainPage(GlyphAtlasPage)}. Releases for pages
     * detached from this registry or after terminal teardown are ignored; the final pin on a
     * logically retired page moves it to the pending batch for the next seal.
     *
     * @throws IllegalStateException for an unbalanced release of a currently registered page
     */
    void releasePage(GlyphAtlasPage page) {
        if (closed || pages.get(page.texture()) != page) return;
        if (page.pins <= 0) throw new IllegalStateException("Unbalanced glyph atlas pin");
        if (--page.pins == 0) {
            pinnedTextureBytes -= page.bytes;
            if (page.retired) pending.addLast(page);
        }
    }

    /**
     * Ends font ownership idempotently. The page immediately rejects new pins; queued glyph
     * geometry may continue using the physical texture. An unpinned page enters the pending batch
     * immediately, while a pinned page enters it when its final pin is released.
     */
    void retirePage(GlyphAtlasPage page) {
        if (closed || pages.get(page.texture()) != page) return;
        if (page.retired) return;
        page.retired = true;
        retiredPages++;
        retiredTextureBytes += page.bytes;
        if (page.pins == 0) pending.addLast(page);
    }

    /**
     * Returns whether unsealed retired pages wait for {@link #sealRetirements(Blaze3dFrameFence)}.
     * Sealed batches already holding a fence reference are not reported here.
     */
    public boolean hasPendingRetirements() {
        return !pending.isEmpty();
    }

    /**
     * Associates the pending retired pages with one retained reference to the submission fence
     * covering their last GPU use. An empty pending batch has no effect and does not retain the fence.
     *
     * @param fence live shared frame fence; nullable only when the pending batch is empty
     * @throws NullPointerException if the pending batch is nonempty and the fence is null
     * @throws IllegalStateException if the pending batch is nonempty and the fence has no live reference
     */
    public void sealRetirements(Blaze3dFrameFence fence) {
        if (pending.isEmpty()) return;
        sealed.addLast(new RetiredFrame(fence.retain(), pending));
        pending = new ArrayDeque<>();
    }

    /**
     * Polls sealed batches without waiting and closes at most {@code budget} physical textures in
     * submission order, stopping at the first incomplete fence. A texture close failure is logged;
     * its page bookkeeping is still removed and the failed cleanup is not retried, so later pages
     * and frames can drain. Fence release failure propagates after removing the completed batch.
     *
     * @param budget maximum number of texture close attempts; nonpositive values do nothing
     */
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
            try {
                page.texture().close();
            } catch (RuntimeException failure) {
                DebugLog.warnOnChange(
                        "combatant.rhi.glyph.atlas.close.failed",
                        failure.getClass().getSimpleName() + "|" + failure.getMessage(),
                        "[CombatantRHI] failed to destroy glyph atlas texture: {}: {}",
                        failure.getClass().getSimpleName(),
                        failure.getMessage()
                );
            }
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

    /**
     * Records reported glyph and byte counts for diagnostic statistics without performing an
     * upload. Negative arguments are clamped to zero for the byte and glyph totals; every call
     * increments the dirty-upload counter.
     *
     * @param glyphs reported glyph count
     * @param bytes reported uploaded byte count
     */
    public void onDirtyRectUpload(int glyphs, int bytes) {
        glyphCount += Math.max(0, glyphs);
        uploadedBytes += Math.max(0, bytes);
        dirtyUploads++;
    }

    /**
     * Terminal teardown for backend shutdown; the caller owns device and submission shutdown
     * ordering. Attempts to close every registered texture and release every retained sealed
     * fence reference even if earlier cleanups fail, then clears all bookkeeping. Resource close
     * errors take precedence; fence errors are attached as suppressed, or the first fence error is
     * reported when no texture failed. Repeated calls after successful teardown do nothing.
     *
     * @throws RuntimeException if a texture or fence cleanup failed
     * @throws Error if an error was raised while cleaning up
     */
    public void clear() {
        if (closed) return;
        closed = true;
        Throwable failure = null;
        try {
            for (GlyphAtlasPage page : pages.values()) {
                try {
                    page.texture().close();
                } catch (RuntimeException | Error error) {
                    failure = mergeFailure(failure, error);
                }
            }
        } finally {
            while (!sealed.isEmpty()) {
                RetiredFrame frame = sealed.removeFirst();
                try {
                    frame.fence().release();
                } catch (RuntimeException | Error error) {
                    failure = mergeFailure(failure, error);
                }
            }
            pending.clear();
            pages.clear();
            registeredTextureBytes = retiredTextureBytes = pinnedTextureBytes = 0;
            retiredPages = 0;
            resetUploadStats();
        }
        if (failure instanceof Error error) throw error;
        if (failure instanceof RuntimeException runtime) throw runtime;
    }

    /** Preserves the first failure at the highest severity without self-suppression. */
    private static Throwable mergeFailure(Throwable failure, Throwable next) {
        if (failure == null) return next;
        if (failure == next) return failure;
        if (next instanceof Error && !(failure instanceof Error)) {
            next.addSuppressed(failure);
            return next;
        }
        failure.addSuppressed(next);
        return failure;
    }

    /** Resets per-page-range upload statistics without changing page registrations. */
    void resetUploadStats() {
        glyphCount = 0;
        uploadedBytes = 0;
        dirtyUploads = 0;
    }

    /**
     * Captures a point-in-time snapshot of page counts and upload estimates. Physical byte counts
     * include registered textures awaiting deferred destruction; they are payload estimates, not
     * measured GPU memory.
     *
     * @return detached statistics snapshot
     */
    public GlyphAtlasStats stats() {
        return new GlyphAtlasStats(pages.size() - retiredPages, glyphCount, dirtyUploads, uploadedBytes,
                registeredTextureBytes - retiredTextureBytes, retiredPages, retiredTextureBytes, pinnedTextureBytes);
    }

    /**
     * Point-in-time glyph atlas counters and payload estimates.
     *
     * @param pageCount live, unretired registered pages
     * @param glyphCount cumulative reported glyphs since upload statistics reset
     * @param dirtyUploads cumulative reported dirty uploads since upload statistics reset
     * @param uploadedBytes cumulative reported uploaded bytes since upload statistics reset
     * @param registeredTextureBytes estimated payload of live unretired pages
     * @param retiredPages logically retired pages still awaiting physical destruction
     * @param retiredTextureBytes estimated payload of retired pages awaiting destruction
     * @param pinnedTextureBytes estimated payload of live pages currently pinned
     */
    public record GlyphAtlasStats(int pageCount, int glyphCount, int dirtyUploads, long uploadedBytes,
                                  long registeredTextureBytes, int retiredPages, long retiredTextureBytes,
                                  long pinnedTextureBytes) {
        /** @return estimated payload of live and retired pages still resident in this registry */
        public long physicalTextureBytes() {
            return registeredTextureBytes + retiredTextureBytes;
        }
    }
}
