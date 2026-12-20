/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.RhiSamplerBinding;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.ReadOnlyTableLimits;
import combatant.client.render.engine.rhi.shader.RhiStorageBuffer;
import combatant.client.render.engine.rhi.shader.SampledTextureBinding;
import combatant.client.render.engine.rhi.shader.Std430StructLayout;
import combatant.client.render.engine.rhi.shader.Std430Type;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import combatant.client.render.engine.rhi.shader.StorageBinding;
import combatant.client.render.engine.rhi.shader.StorageBufferDescriptor;
import combatant.client.render.engine.rhi.upload.Blaze3dFrameFence;
import combatant.client.util.logging.DebugLog;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import org.lwjgl.system.MemoryUtil;

/**
 * Frame-scoped, immutable uint32 table ranges shared by graphics consumers. The native path
 * binds a byte range of a read-only SSBO; the fallback exposes the same words in RGBA8 texels.
 * Pages grow on demand and are never overwritten before their submission fence completes.
 * Render-thread only. Uploads must occur outside an active render pass. The first
 * direct upload binds the arena to one advanced shader backend identity and caches
 * its limits. The sampled path uses the current RenderSystem device, which must be
 * the device belonging to that backend. Pages own their buffers or texture/view
 * pairs; the nearest/clamp sampler is borrowed from RenderSystem's sampler cache.
 *
 * <p>Slices and extracted bindings borrow the page for the current epoch. They do
 * not retain the page independently and must not be used to record new work after
 * sealing. The enclosing resource manager supplies the covering submission fence.
 */
public final class ReadOnlyTableArena implements AutoCloseable {
    /** Transport selection policy supplied by the recording consumer. */
    public enum Preference {
        /** Prefer a cached/available storage range; allow sampled fallback when native storage is unavailable. */
        AUTO,
        /** Require a sampled texture, even if a storage range could be allocated. */
        SAMPLED_TEXTURE
    }
    /** Actual representation of a table, which must match the consuming pipeline. */
    public enum Transport {
        /** Read-only uint32 words in a byte-addressed SSBO binding range. */
        STORAGE_BUFFER,
        /** One word per RGBA8_UNORM texel, addressed by a linear texel index. */
        SAMPLED_TEXTURE
    }

    private static final Std430StructLayout WORD_LAYOUT = Std430StructLayout.builder()
            .member("word", Std430Type.UINT).build();
    private static final int INITIAL_BYTES = 64 * 1024;
    private static final long IDLE_BUDGET = 8L * 1024 * 1024;
    private static final int MAX_RETAINED_SCRATCH = 1024 * 1024;
    private final IdentityHashMap<TableEncoder<?>, CachedEncoding> encoded = new IdentityHashMap<>();
    private ByteBuffer encodingScratch;
    private boolean encoding;
    private final ArrayList<Page> active = new ArrayList<>();
    private final ArrayList<Page> idle = new ArrayList<>();
    private final ArrayDeque<Page> retired = new ArrayDeque<>();
    private AdvancedShaderBackend backend;
    private ReadOnlyTableLimits limits;
    private boolean storageUnavailable;
    private String storageUnavailableReason;
    private boolean closed;
    private long epoch;
    private long idleBytes;
    private long reservedGpuBytes;
    private long peakReservedGpuBytes;
    private long storageUploadedBytes;
    private long sampledUploadedBytes;
    private static volatile Runnable uploadObserver;

    /** Installs a frame-scoped observer for completed new table uploads; cache hits are excluded. */
    public static void setUploadObserver(Runnable observer) {
        uploadObserver = observer;
    }

    private static void notifyUpload() {
        Runnable observer = uploadObserver;
        if (observer == null) return;
        try {
            observer.run();
        } catch (RuntimeException | Error ignored) {
            // Diagnostics must never change upload behavior.
        }
    }

    /**
     * Serializes an immutable source into a borrowed native little-endian word buffer.
     * Every requested byte must be written, including padding within the logical table.
     * The destination is reused across calls and is not guaranteed to be cleared.
     * @param <T> immutable source type
     */
    @FunctionalInterface
    public interface TableEncoder<T> {
        /**
         * Encodes the source, advancing the destination position to its original limit.
         * Do not change the limit or byte order, retain the buffer, or reenter upload,
         * seal or close operations. Position validation does not detect unwritten holes.
         * @param source immutable table input
         * @param destination borrowed direct buffer positioned at zero and limited to the requested byte size
         */
        void encode(T source, ByteBuffer destination);
    }

    /**
     * Interns an immutable source by source and encoder identity for this frame, with at most one
     * range per actual transport. The byte size must be identical across transport requests.
     * AUTO prefers an existing storage range, or attempts storage if creation and the
     * cached limits permit it. An existing sampled range can satisfy AUTO when storage
     * is unavailable. An explicit sampled request never returns a storage slice.
     * Alternate transports may encode the same immutable source separately.
     *
     * <p>The encoder must fill and advance the destination by exactly {@code bytes}
     * without changing its limit or byte order. A failed encoding or upload is not
     * cached as a successful slice; an upload may nevertheless reserve page capacity.
     *
     * @param <T> source type
     * @param backend owner backend for the current arena generation
     * @param preference requested transport policy
     * @param source non-null immutable source; identity, not equality, is the cache key
     * @param bytes positive multiple of four giving the encoded word stream size
     * @param encoder non-null identity-keyed encoder
     * @return borrowed frame slice in the actual transport
     * @throws IllegalArgumentException if the input, size, byte order, backend identity
     *         or transport capacity is invalid
     * @throws IllegalStateException if the arena is closed, encoding is reentrant or
     *         the encoder does not finish at the requested limit
     */
    public <T> Slice uploadImmutable(AdvancedShaderBackend backend, Preference preference,
                                     T source, int bytes, TableEncoder<T> encoder) {
        if (closed) throw new IllegalStateException("Table arena is closed");
        if (backend == null || preference == null || source == null || encoder == null
                || bytes <= 0 || (bytes & 3) != 0 || ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN)
            throw new IllegalArgumentException("Invalid immutable table source");
        if (this.backend != null && this.backend != backend)
            throw new IllegalArgumentException("Table arena belongs to another RHI generation");
        if (encoding) throw new IllegalStateException("Reentrant immutable table encoding");
        CachedEncoding cache = encoded.get(encoder);
        boolean automatic = preference == Preference.AUTO;
        Slice preferred = cache == null ? null : (automatic ? cache.storage : cache.sampled).get(source);
        if (preferred != null) return requireCached(preferred, backend, bytes);
        Slice alternate = cache == null ? null : (automatic ? cache.sampled : cache.storage).get(source);
        if (alternate != null) requireCached(alternate, backend, bytes);
        Slice sampled = automatic ? alternate : null;
        ReadOnlyTableLimits available = limits != null ? limits : backend.readOnlyTableLimits();
        boolean tryStorage = automatic && !storageUnavailable && available.supportsStorage(bytes);
        if (!tryStorage && sampled != null) {
            warnStorageFallback(backend, available, bytes);
            return sampled;
        }
        long maxDimension = available.maxTextureDimension();
        if (!tryStorage && (long) bytes / 4 > maxDimension * maxDimension)
            throw new IllegalArgumentException("Immutable table exceeds available transport capacity");
        ensureEncodingScratch(bytes);
        try {
            encodingScratch.clear().limit(bytes);
            encodingScratch.order(ByteOrder.LITTLE_ENDIAN);
            encoding = true;
            try {
                encoder.encode(source, encodingScratch);
            } finally {
                encoding = false;
            }
            if (encodingScratch.position() != bytes || encodingScratch.limit() != bytes)
                throw new IllegalStateException("Immutable table encoder wrote an incorrect range");
            encodingScratch.flip();
            Slice uploaded = upload(backend, preference, encodingScratch, sampled);
            if (cache == null) {
                cache = new CachedEncoding();
                encoded.put(encoder, cache);
            }
            cache.map(uploaded.transport()).put(source, uploaded);
            return uploaded;
        } catch (RuntimeException | Error failure) {
            if (encodingScratch != null && encodingScratch.capacity() > MAX_RETAINED_SCRATCH) releaseEncodingScratch();
            throw failure;
        }
    }

    /** AUTO only: explicit sampled consumers do not represent a degraded transport. */
    private void warnStorageFallback(AdvancedShaderBackend backend, ReadOnlyTableLimits available, int bytes) {
        String key = "rhi.read-only-table." + backend.getClass().getName();
        if (storageUnavailable) {
            DebugLog.warnOnce(key + ".storage-unavailable",
                    "[RHI] Read-only table AUTO -> sampled texture: storage page unsupported ({})",
                    storageUnavailableReason != null ? storageUnavailableReason : "backend supplied no reason");
        } else if (available.maxStorageRange() == 0) {
            DebugLog.warnOnce(key + ".no-storage",
                    "[RHI] Read-only table AUTO -> sampled texture: backend exposes no graphics storage range");
        } else if (!available.supportsStorage(bytes)) {
            DebugLog.warnOnce(key + ".range-limit",
                    "[RHI] Read-only table AUTO -> sampled texture: requested {} bytes exceeds storage range limit {} bytes",
                    bytes, available.maxStorageRange());
        }
    }

    private static Slice requireCached(Slice slice, AdvancedShaderBackend backend, int bytes) {
        if (slice.wordCount() != bytes / 4)
            throw new IllegalArgumentException("Immutable table source changed size within a frame");
        slice.requireBackend(backend);
        return slice;
    }

    /** Grows arena-owned CPU-native encoding storage; replacement frees the previous allocation. */
    private void ensureEncodingScratch(int bytes) {
        if (encodingScratch != null && encodingScratch.capacity() >= bytes) return;
        int capacity = Math.toIntExact(grow(bytes, 256, Integer.MAX_VALUE & ~3L));
        ByteBuffer replacement = MemoryUtil.memAlloc(capacity).order(ByteOrder.LITTLE_ENDIAN);
        releaseEncodingScratch();
        encodingScratch = replacement;
    }

    private void releaseEncodingScratch() {
        if (encodingScratch != null) {
            MemoryUtil.memFree(encodingScratch);
            encodingScratch = null;
        }
    }

    private static final class CachedEncoding {
        final IdentityHashMap<Object, Slice> storage = new IdentityHashMap<>();
        final IdentityHashMap<Object, Slice> sampled = new IdentityHashMap<>();

        IdentityHashMap<Object, Slice> map(Transport transport) {
            return transport == Transport.STORAGE_BUFFER ? storage : sampled;
        }
    }

    /**
     * Uploads a nonempty direct little-endian stream of uint32 words without changing the
     * source position. The caller retains source ownership. On the first upload the
     * arena captures the backend identity and its reported limits.
     *
     * <p>AUTO selects storage if its reported range admits the payload and storage
     * creation has not been disabled. Unsupported storage creation latches sampled
     * fallback for this arena; other failures propagate rather than silently changing
     * transport. This method records the upload, not GPU completion.
     *
     * @param backend owner backend, identical to the initially bound backend on later calls
     * @param preference requested transport policy
     * @param source nonempty direct little-endian byte range; remaining bytes must be divisible by four
     * @return borrowed slice valid through the current recording epoch
     * @throws IllegalArgumentException for invalid input, backend identity, word representation
     *         or transport capacity
     * @throws IllegalStateException if closed, or called during an immutable encoding
     */
    public Slice upload(AdvancedShaderBackend backend, Preference preference, ByteBuffer source) {
        return upload(backend, preference, source, null);
    }

    /**
     * Reserves page capacity before recording either upload. Failed writes leave the
     * reservation occupied but do not increment completed payload counters or publish
     * a new slice. A previously encoded sampled slice may satisfy an AUTO fallback.
     */
    private Slice upload(AdvancedShaderBackend backend, Preference preference, ByteBuffer source, Slice sampledFallback) {
        if (closed) throw new IllegalStateException("Table arena is closed");
        if (encoding) throw new IllegalStateException("Upload during immutable table encoding");
        if (backend == null || preference == null || source == null || !source.isDirect()
                || ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN
                || source.order() != ByteOrder.LITTLE_ENDIAN
                || source.remaining() == 0 || (source.remaining() & 3) != 0)
            throw new IllegalArgumentException("Expected a nonempty direct little-endian uint32 stream");
        if (this.backend != null && this.backend != backend)
            throw new IllegalArgumentException("Table arena belongs to another RHI generation");
        if (limits == null) {
            limits = backend.readOnlyTableLimits();
            this.backend = backend;
        }
        int bytes = source.remaining();
        if (preference == Preference.AUTO && !storageUnavailable && limits.supportsStorage(bytes)) {
            Page page = acquireStorage(bytes);
            if (page != null) {
                long offset = align(page.cursor, limits.storageOffsetAlignment());
                page.cursor = Math.addExact(offset, bytes);
                page.storage.upload(source.duplicate(), offset);
                page.payloadBytes += bytes;
                storageUploadedBytes += bytes;
                notifyUpload();
                return new Slice(this, page, epoch, offset, bytes / 4);
            }
        }
        if (preference == Preference.AUTO) warnStorageFallback(backend, limits, bytes);
        if (sampledFallback != null) {
            sampledFallback.requireBackend(backend);
            return sampledFallback;
        }
        int words = bytes / 4;
        Page page = acquireTexture(words);
        int row = Math.toIntExact(page.cursor);
        int rows = ceilDiv(words, page.width);
        page.cursor += rows;
        uploadTexture(page, row, words, source.duplicate());
        page.payloadBytes += bytes;
        sampledUploadedBytes += bytes;
        notifyUpload();
        return new Slice(this, page, epoch, (long) row * page.width, words);
    }

    /**
     * Acquires an append-only storage page or records that native storage creation is unsupported.
     * Reclamation and other failures propagate without changing transport availability.
     *
     * @param bytes required payload size in bytes, positive and word-aligned
     * @return an active page with sufficient aligned capacity, or {@code null} if the backend
     *         rejects storage-buffer creation as unsupported
     */
    private Page acquireStorage(int bytes) {
        for (int i = active.size() - 1; i >= 0; i--) {
            Page page = active.get(i);
            if (page.storage != null && align(page.cursor, limits.storageOffsetAlignment()) <= page.capacityBytes - bytes)
                return page;
        }
        reclaim(4);
        for (int i = 0; i < idle.size(); i++) {
            Page page = idle.get(i);
            if (page.storage != null && page.capacityBytes >= bytes) return activateIdle(i);
        }
        long max = Math.min(limits.maxStorageRange(), Integer.MAX_VALUE & ~3L) & ~3L;
        int capacity = Math.toIntExact(grow(bytes, INITIAL_BYTES, max));
        var descriptor = StorageBufferDescriptor.appendOnly("RHI.readOnlyTable", WORD_LAYOUT, capacity / 4);
        RhiStorageBuffer buffer;
        try {
            buffer = backend.createStorageBuffer(descriptor);
        } catch (UnsupportedOperationException unsupported) {
            // Reclaim can also throw this exception; only creation may degrade the transport.
            storageUnavailable = true;
            storageUnavailableReason = unsupported.getMessage();
            return null;
        }
        Page page = new Page(buffer, capacity);
        registerNewPage(page);
        return page;
    }

    /**
     * Finds or allocates sampled page space in whole rows. Texture dimensions are
     * bounded by the reported texture limit and the linear int texel-index range.
     * Each RGBA8_UNORM texel stores four source bytes; partial final rows leave the
     * unused texels outside the table's valid logical word range.
     *
     * @param words positive number of uint32 words
     * @return active page with sufficient remaining rows
     */
    private Page acquireTexture(int words) {
        int max = limits.maxTextureDimension();
        if (max <= 0 || (long) words > (long) max * max)
            throw new IllegalArgumentException("Runtime table exceeds available sampled texture extent: " + words + " words");
        for (int i = active.size() - 1; i >= 0; i--) {
            Page page = active.get(i);
            if (page.texture != null && page.cursor + ceilDiv(words, page.width) <= page.height) return page;
        }
        reclaim(4);
        for (int i = 0; i < idle.size(); i++) {
            Page page = idle.get(i);
            if (page.texture != null && ceilDiv(words, page.width) <= page.height) return activateIdle(i);
        }
        int width = Math.max(Math.min(256, max), ceilDiv(words, max));
        int maxRows = Math.min(max, Integer.MAX_VALUE / width);
        int rows = Math.toIntExact(grow(ceilDiv(words, width), Math.max(1, INITIAL_BYTES / 4 / width), maxRows));
        GpuTexture texture = RenderSystem.getDevice().createTexture("RHI.readOnlyTable",
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA8_UNORM, width, rows, 1, 1);
        GpuTextureView view = null;
        try {
            view = RenderSystem.getDevice().createTextureView(texture);
            GpuSampler sampler = RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE,
                    AddressMode.CLAMP_TO_EDGE, FilterMode.NEAREST, FilterMode.NEAREST, false);
            Page page = new Page(texture, view, sampler, width, rows);
            registerNewPage(page);
            return page;
        } catch (RuntimeException | Error failure) {
            rollbackTexture(texture, view, failure);
            throw failure;
        }
    }

    /**
     * Releases a sampled page's unpublished resources after allocation or setup fails.
     * Attempts the view before the texture, even when the first close fails. Cleanup
     * failures are attached to the original failure, which the caller must propagate.
     * A failed native close is not retried here; the handle may already be invalid.
     *
     * @param texture the allocated texture, not yet published to the arena
     * @param view the allocated view, or {@code null} if view creation failed
     * @param failure the original allocation or setup failure
     */
    static void rollbackTexture(GpuTexture texture, GpuTextureView view, Throwable failure) {
        if (view != null) {
            try {
                view.close();
            } catch (RuntimeException | Error closeFailure) {
                appendFailure(failure, closeFailure);
            }
        }
        try {
            texture.close();
        } catch (RuntimeException | Error closeFailure) {
            appendFailure(failure, closeFailure);
        }
    }

    private static Throwable appendFailure(Throwable failure, Throwable next) {
        if (failure == null) return next;
        if (failure != next) failure.addSuppressed(next);
        return failure;
    }

    /**
     * Records contiguous full rows followed by the optional partial final row.
     * Uploads the raw little-endian bytes without CPU color conversion. The view and
     * sampler expose the RGBA8_UNORM representation; the shader must decode the words
     * and respect the slice's word count.
     * @param page sampled page borrowed for the upload
     * @param row starting row in texels
     * @param words logical word count
     * @param source duplicate view of the word payload; its position and limit may be changed
     */
    private static void uploadTexture(Page page, int row, int words, ByteBuffer source) {
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        int fullRows = words / page.width;
        int tail = words % page.width;
        int end = source.limit();
        if (fullRows != 0) {
            int split = Math.addExact(source.position(), Math.multiplyExact(fullRows * page.width, 4));
            source.limit(split);
            encoder.writeToTexture(page.texture, source.slice(), 0, 0, 0, row, page.width, fullRows);
            source.limit(end).position(split);
        }
        if (tail != 0) encoder.writeToTexture(page.texture, source.slice(), 0, 0, 0, row + fullRows, tail, 1);
    }

    private void registerNewPage(Page page) {
        active.add(page);
        reservedGpuBytes += page.capacityBytes;
        peakReservedGpuBytes = Math.max(peakReservedGpuBytes, reservedGpuBytes);
    }

    /** Returns a completed idle page to active use with reset reservation and payload counters. */
    private Page activateIdle(int index) {
        Page page = idle.remove(index);
        idleBytes -= page.capacityBytes;
        page.cursor = 0;
        page.payloadBytes = 0;
        active.add(page);
        return page;
    }

    /** Returns whether unsealed pages remain, including reservations from failed uploads. */
    public boolean hasActivePages() { return !active.isEmpty(); }

    /**
     * Transfers active pages to the retired queue behind the frame's shared fence and
     * invalidates the current frame's slices. An empty arena does not retain the fence.
     * If fence acquisition is refused, the active pages, queue and slice epoch are unchanged.
     * The caller must complete retirement with a valid fence before further frame uploads.
     *
     * @param fence the live fence covering the last GPU use of every active page
     * @throws IllegalArgumentException if active pages exist and the fence is null
     * @throws IllegalStateException if encoding is in progress or the fence has no live reference
     * @throws ArithmeticException if retaining the required references would overflow
     */
    public void seal(Blaze3dFrameFence fence) {
        if (encoding) throw new IllegalStateException("Frame seal during immutable table encoding");
        if (active.isEmpty()) return;
        if (fence == null) throw new IllegalArgumentException("Frame fence is required");
        // Reserve all references before publishing any page or changing the epoch.
        fence.retain(active.size());
        for (int i = 0; i < active.size(); i++) {
            Page page = active.get(i);
            page.fence = fence;
            page.fenceCompleted = false;
            retired.addLast(page);
        }
        active.clear();
        epoch++;
        encoded.clear();
        if (encodingScratch != null && encodingScratch.capacity() > MAX_RETAINED_SCRATCH) releaseEncodingScratch();
    }

    /**
     * Reclaims completed pages in FIFO order without waiting for GPU completion.
     * A failed fence release retains the page and retries cleanup without polling that fence again.
     * A failed resource eviction retains its capacity in the retired queue and prevents reuse;
     * later reclamation reports that failure instead of retrying an unsafe native close.
     * The idle budget is independent of the maximum live table size.
     *
     * @param budget maximum number of pages to process; nonpositive values do nothing
     * @throws RuntimeException if fence or resource cleanup fails, or a previous eviction failed
     */
    public void reclaim(int budget) {
        while (budget-- > 0 && !retired.isEmpty()) {
            Page page = retired.peekFirst();
            page.requireNoFailedEviction();
            if (!page.releaseCompletedFence()) return;
            if (page.capacityBytes <= IDLE_BUDGET - idleBytes) {
                idle.add(page);
                idleBytes += page.capacityBytes;
            } else {
                try {
                    page.close();
                } catch (RuntimeException | Error failure) {
                    // Native close can invalidate its handle before throwing. Do not retry
                    // destruction or let a later change in the idle budget admit this page.
                    page.evictionFailure = failure;
                    throw failure;
                }
                reservedGpuBytes -= page.capacityBytes;
            }
            retired.removeFirst();
        }
    }

    /**
     * Page capacity in logical GPU bytes (excluding driver allocation overhead). Retired pages
     * remain unavailable for reuse until reclaimed, even if their fence has already signaled.
     * A failed eviction remains charged at its original logical capacity until arena teardown;
     * this accounting does not prove that the native allocation still exists.
     * Occupied bytes include alignment, row padding and abandoned reservations after failed uploads.
     */
    public record TransportMemory(long activeReservedBytes, long retiredReservedBytes, long reusableBytes,
                                  long activePayloadBytes, long retiredPayloadBytes,
                                  long activeOccupiedBytes, long retiredOccupiedBytes) {
        public long reservedBytes() { return activeReservedBytes + retiredReservedBytes + reusableBytes; }
        public long pinnedBytes() { return activeReservedBytes + retiredReservedBytes; }
        public long payloadBytes() { return activePayloadBytes + retiredPayloadBytes; }
        public long occupiedBytes() { return activeOccupiedBytes + retiredOccupiedBytes; }
    }

    /**
     * Arena memory and upload accounting, excluding native driver overhead.
     * Scratch is CPU-native memory, not GPU page capacity.
     * @param storage accounting for SSBO pages
     * @param sampled accounting for RGBA8 sampled pages
     * @param encodingScratchBytes allocated CPU scratch capacity in bytes
     * @param peakReservedGpuBytes lifetime high-water mark of logical GPU page capacity
     * @param storageUploadedBytes cumulative successfully uploaded logical SSBO payload bytes
     * @param sampledUploadedBytes cumulative successfully uploaded logical sampled payload bytes
     */
    public record MemorySnapshot(TransportMemory storage, TransportMemory sampled, long encodingScratchBytes,
                                 long peakReservedGpuBytes, long storageUploadedBytes, long sampledUploadedBytes) {
        public long reservedGpuBytes() { return storage.reservedBytes() + sampled.reservedBytes(); }
    }

    /** Render-thread snapshot; does not poll fences, reclaim pages or submit GPU work. */
    public MemorySnapshot memorySnapshot() {
        return new MemorySnapshot(memoryFor(true), memoryFor(false),
                encodingScratch == null ? 0 : encodingScratch.capacity(), peakReservedGpuBytes,
                storageUploadedBytes, sampledUploadedBytes);
    }

    private TransportMemory memoryFor(boolean storage) {
        long activeReserved = 0, retiredReserved = 0, reusable = 0;
        long activePayload = 0, retiredPayload = 0, activeOccupied = 0, retiredOccupied = 0;
        for (Page page : active) {
            if ((page.storage != null) != storage) continue;
            activeReserved += page.capacityBytes;
            activePayload += page.payloadBytes;
            activeOccupied += page.occupiedBytes();
        }
        for (Page page : retired) {
            if ((page.storage != null) != storage) continue;
            retiredReserved += page.capacityBytes;
            retiredPayload += page.payloadBytes;
            retiredOccupied += page.occupiedBytes();
        }
        for (Page page : idle) {
            if ((page.storage != null) == storage) reusable += page.capacityBytes;
        }
        return new TransportMemory(activeReserved, retiredReserved, reusable,
                activePayload, retiredPayload, activeOccupied, retiredOccupied);
    }

    public long storageUploadedBytes() { return storageUploadedBytes; }
    public long sampledUploadedBytes() { return sampledUploadedBytes; }
    public int activePages() { return active.size(); }
    public int retiredPages() { return retired.size(); }
    public long idleBytes() { return idleBytes; }

    /**
     * Terminates this arena after the device owner finishes or retires outstanding submissions.
     * Attempts every tracked page, reports cleanup failures and clears the arena's accounting;
     * an earlier failed eviction is reported without another native destruction attempt.
     * A failed terminal close does not leave a reusable arena or a general resource retry queue.
     */
    @Override
    public void close() {
        if (closed) return;
        if (encoding) throw new IllegalStateException("Arena close during immutable table encoding");
        closed = true;
        epoch++;
        encoded.clear();
        releaseEncodingScratch();
        Throwable failure = closePages(active, null);
        failure = closePages(idle, failure);
        failure = closePages(retired, failure);
        active.clear();
        idle.clear();
        retired.clear();
        idleBytes = 0;
        reservedGpuBytes = 0;
        if (failure instanceof RuntimeException exception) throw exception;
        if (failure instanceof Error error) throw error;
    }

    private static Throwable closePages(Iterable<Page> pages, Throwable failure) {
        for (Page page : pages) {
            try {
                page.close();
            } catch (RuntimeException | Error closeFailure) {
                if (failure == null) failure = closeFailure;
                else if (failure != closeFailure) failure.addSuppressed(closeFailure);
            }
        }
        return failure;
    }

    /**
     * Chooses capacity by doubling the initial size up to the configured upper bound.
     * All three quantities use the same units (bytes or rows).
     * @return capacity at least required and no greater than max
     */
    static long grow(long required, long initial, long max) {
        if (required <= 0 || initial <= 0 || required > max)
            throw new IllegalArgumentException("Table capacity exceeds device limit");
        long size = Math.min(initial, max);
        while (size < required) size = size <= max / 2 ? size * 2 : max;
        return size;
    }

    static long align(long value, int alignment) {
        // SSBO offset alignment is hardware-defined; do not assume power-of-two.
        long rest = value % alignment;
        return rest == 0 ? value : Math.addExact(value, alignment - rest);
    }

    private static int ceilDiv(int n, int d) { return 1 + (n - 1) / d; }

    /**
     * An independently owned storage buffer or sampled texture/view pair. Cursor units
     * are bytes for storage and rows for sampled pages. Payload counts successful writes;
     * occupied space includes alignment, row padding and abandoned reservations.
     * A retired page holds one retained reference to its covering fence until reclamation.
     */
    private static final class Page implements AutoCloseable {
        final RhiStorageBuffer storage;
        final GpuTexture texture;
        final GpuTextureView view;
        final GpuSampler sampler;
        final int width, height;
        final long capacityBytes;
        long cursor;
        long payloadBytes;
        Blaze3dFrameFence fence;
        boolean fenceCompleted;
        Throwable evictionFailure;

        long occupiedBytes() { return storage != null ? cursor : cursor * width * 4; }

        Page(RhiStorageBuffer storage, int capacityBytes) {
            this.storage = storage;
            this.capacityBytes = capacityBytes;
            texture = null;
            view = null;
            sampler = null;
            width = height = 0;
        }

        Page(GpuTexture texture, GpuTextureView view, GpuSampler sampler, int width, int height) {
            storage = null;
            this.texture = texture;
            this.view = view;
            this.sampler = sampler;
            this.width = width;
            this.height = height;
            capacityBytes = (long) width * height * 4;
        }

        /** Rejects a page whose native destruction failed and may have had partial effects. */
        void requireNoFailedEviction() {
            if (evictionFailure != null)
                throw new IllegalStateException("Read-only table page eviction previously failed", evictionFailure);
        }

        /**
         * Releases a completed page's fence reference. Positive completion is recorded before
         * release, since a failed final release leaves the shared wrapper without a live reference.
         *
         * @return whether the page no longer owns a fence reference
         */
        boolean releaseCompletedFence() {
            if (fence == null) return true;
            if (!fenceCompleted) {
                if (!fence.isCompleted()) return false;
                fenceCompleted = true;
            }
            fence.release();
            fence = null;
            return true;
        }

        /**
         * Attempts all owned native resources and the fence reference, preserving the first
         * failure. The cached sampler is borrowed and is not closed by this page.
         */
        @Override public void close() {
            requireNoFailedEviction();
            Throwable failure = null;
            try {
                if (storage != null) storage.close();
                else view.close();
            } catch (RuntimeException | Error closeFailure) {
                failure = closeFailure;
            }
            if (texture != null) {
                try {
                    texture.close();
                } catch (RuntimeException | Error closeFailure) {
                    failure = appendFailure(failure, closeFailure);
                }
            }
            if (fence != null) {
                try {
                    fence.release();
                    fence = null;
                } catch (RuntimeException | Error closeFailure) {
                    failure = appendFailure(failure, closeFailure);
                }
            }
            if (failure instanceof RuntimeException exception) throw exception;
            if (failure instanceof Error error) throw error;
        }
    }

    /**
     * Borrowed frame table range. Storage offsets are bytes; sampled offsets are
     * linear texel indices. The epoch guards binding extraction, not commands or
     * previously extracted bindings. A recorded command must use a pipeline matching
     * the actual transport and must respect the logical word count.
     */
    public static final class Slice {
        private final ReadOnlyTableArena owner;
        private final Page page;
        private final long epoch;
        private final long offset;
        private final int words;

        private Slice(ReadOnlyTableArena owner, Page page, long epoch, long offset, int words) {
            this.owner = owner;
            this.page = page;
            this.epoch = epoch;
            this.offset = offset;
            this.words = words;
        }

        private void requireLive() {
            if (owner.closed || epoch != owner.epoch) throw new IllegalStateException("Read-only table belongs to a completed frame");
        }

        /** Checks the frame epoch and backend identity before extracting GPU bindings. */
        public void requireBackend(AdvancedShaderBackend backend) {
            requireLive();
            if (backend == null || backend != owner.backend)
                throw new IllegalArgumentException("Read-only table belongs to another RHI generation");
        }

        /** Returns the actual transport; this metadata accessor does not check the epoch. */
        public Transport transport() { return page.storage != null ? Transport.STORAGE_BUFFER : Transport.SAMPLED_TEXTURE; }
        /** Returns the logical uint32 count, excluding any padding; does not check the epoch. */
        public int wordCount() { return words; }

        /**
         * Extracts a borrowed read-only SSBO binding for the slice's exact logical byte range.
         * @param binding shader storage binding index
         * @return nonowning binding; it does not retain the page or check GPU completion
         * @throws IllegalStateException if the epoch has expired or the transport is sampled
         * @throws IllegalArgumentException if the binding index is negative
         */
        public StorageBinding storageBinding(int binding) {
            requireLive();
            if (page.storage == null) throw new IllegalStateException("Table uses the sampled transport");
            return new StorageBinding(binding, page.storage, offset, (long) words * 4, StorageAccess.READ_ONLY);
        }

        /**
         * Returns the zero-based linear texel index of the first word in the sampled page.
         * The consuming shader must derive 2D coordinates from the texture width.
         * @throws IllegalStateException if the epoch has expired or the transport is storage
         */
        public int firstTexel() {
            requireLive();
            if (page.texture == null) throw new IllegalStateException("Table uses the storage transport");
            return Math.toIntExact(offset);
        }

        /**
         * Extracts the borrowed texture view and cached nearest sampler for a native binding.
         * The view covers the page, not just this table; supply firstTexel and wordCount
         * separately to the consumer.
         * @param binding native sampled-resource binding index
         * @return nonowning sampled binding
         * @throws IllegalStateException if the epoch has expired or the transport is storage
         * @throws IllegalArgumentException if the binding index is negative
         */
        public SampledTextureBinding sampledBinding(int binding) {
            firstTexel();
            return new SampledTextureBinding(binding, page.view, page.sampler);
        }

        /**
         * Extracts the same borrowed page view and sampler for a named RHI sampler slot.
         * @param name consuming pipeline's sampler name
         * @return nonowning binding; the caller must supply the table's logical range
         * @throws IllegalStateException if the epoch has expired or the transport is storage
         */
        public RhiSamplerBinding samplerBinding(String name) {
            firstTexel();
            return new RhiSamplerBinding(name, page.view, page.sampler);
        }
    }
}
