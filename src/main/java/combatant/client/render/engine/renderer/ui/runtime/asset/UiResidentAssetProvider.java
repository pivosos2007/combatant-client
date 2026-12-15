/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.asset;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.FrameLifecycle;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiAssetTextureAccess;
import combatant.client.render.engine.renderer.ui.runtime.render.UiScopedAssetTextureAccess;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.rhi.resource.RhiResidentTexture;
import combatant.client.render.engine.rhi.resource.RhiSamplerFallback;
import combatant.client.render.engine.rhi.resource.RhiSamplerSpec;
import combatant.client.render.engine.rhi.resource.RhiTextureCopyPlan;
import combatant.client.render.engine.rhi.resource.SamplerCache;
import combatant.client.runtime.OwnerScope;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Objects;

/**
 * Owner-scoped collection of logical sampled assets of one registered kind. Each exact ID
 * has its own metadata and immutable residency. Revisions are unique within the registration,
 * including after removal and reinsertion of an ID. Resolution and acquisition never copy
 * or upload a texture. All operations are confined to the registration's owner thread.
 */
public final class UiResidentAssetProvider implements UiScopedAssetTextureAccess.Provider, AutoCloseable {
    private record Publication(UiAssetRef reference, RhiResidentTexture resident) {}

    private final Thread thread = Thread.currentThread();
    private final String type;
    private final UiAssetKind kind;
    private final HashMap<String, Publication> publications = new HashMap<>();
    // Refresh tokens are not drawable publications: the old publication and its pins stay current.
    private final HashMap<String, UiAssetRef> refreshes = new HashMap<>();
    private final IdentityHashMap<RhiResidentTexture, Boolean> residents = new IdentityHashMap<>();
    private UiAssetRegistry.Registration registration;
    private long revision;
    private boolean closed;

    private UiResidentAssetProvider(String type, UiAssetKind kind) {
        this.type = type;
        this.kind = kind;
    }

    /**
     * Registers an empty collection owned by the registration. Unregistering the type, clearing
     * the registry, closing this provider or closing the owner retires the collection once.
     * Declare each asset with {@link #unavailable} before publishing residency.
     */
    public static UiResidentAssetProvider register(UiAssetRegistry registry, OwnerScope owner,
            String type, UiAssetKind kind) {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(owner, "owner").requireOpen();
        if (type == null || type.isBlank())
            throw new IllegalArgumentException("Resident asset requires a type");
        if (kind != UiAssetKind.TEXTURE && kind != UiAssetKind.MEDIA_ARTWORK)
            throw new IllegalArgumentException("Resident asset requires a sampled color kind");
        var provider = new UiResidentAssetProvider(UiAssetRegistry.normalize(type), kind);
        provider.registration = registry.registerScoped(type, kind, owner, provider, provider::close);
        return provider;
    }

    /**
     * Publishes a new immutable resident for a declared ID and transfers its ownership after
     * validation. The resident must not be owned by any other publication or owner. The
     * preceding resident of this ID is retired after the new publication becomes visible;
     * outstanding independent borrows keep its handles alive. A retirement failure after this point does
     * not roll back ownership of the new resident. Validation failure leaves ownership unchanged.
     * Must run on the registration's owner thread and the render thread, with a resident
     * belonging to the current resource manager. {@code expected} must be the exact current
     * reference returned by this provider or its current refresh token, not a reconstructed
     * or foreign reference. A successful replacement supersedes any pending refresh.
     * Returns the replacement reference for a subsequent synchronous update.
     */
    public UiAssetRef publish(UiAssetRef expected, RhiResidentTexture resident, float width, float height,
                              UiAssetRef.Sampling sampling) {
        requireRegistered();
        requireCurrent(expected);
        String id = expected.id();
        RenderSystem.assertOnRenderThread();
        Objects.requireNonNull(resident, "resident");
        Objects.requireNonNull(sampling, "sampling");
        requireDimensions(width, height);
        if (residents.containsKey(resident) || !resident.isCurrent()
                || resident.resources() != CombatantRenderSystem.resources()
                || resident.format() != GpuFormat.RGBA8_UNORM
                || !UiAssetTextureAccess.acceptsNativeSampling(sampling, resident.sampling()))
            throw new IllegalArgumentException("Incompatible or already published resident texture");
        requireRegistered();
        requireCurrent(expected);
        var next = reference(id, UiAssetRef.Availability.READY, width, height, sampling);
        replace(new Publication(next, resident));
        return next;
    }

    /**
     * Copies a prepared source region or mip pyramid into independently owned residency and
     * publishes it for a declared ID once per source revision. The source pin is consumed on every exit, including
     * rejected publication; the existing RHI copy path retains it until its submission fence.
     * The previous publication survives preparation failure unless the owner itself changes it.
     * An already committed replacement remains owned if retiring its predecessor fails.
     * Requires the owner/render thread, a recording frame and no open render pass.
     * The caller supplies initialized levels; no color conversion or mip generation is implied.
     * A stale expected reference is rejected before reading the source; success returns the
     * replacement reference.
     */
    public UiAssetRef publishCopy(UiAssetRef expected, String label, RhiResidentTexture.SourceBorrow source, RhiTextureCopyPlan plan,
                            RhiSamplerSpec spec, RhiSamplerFallback.Policy policy,
                            float width, float height, UiAssetRef.Sampling sampling) {
        return publishCopy(expected, label, source, plan, spec, policy, width, height, sampling, false);
    }

    /**
     * Copies one initialized base-level region into a standalone image and explicitly requests
     * native generation of its mip pyramid before publication. {@code plan} must contain exactly
     * one level. Generation filters stored channels; use {@link #publishCopy} for prepared mips
     * requiring color-space-aware, premultiplied-alpha or other custom reduction. Unsupported
     * generation is rejected unless {@link RhiSamplerFallback.Reason#UNINITIALIZED_MIPS} is
     * permitted, in which case only the initialized base level is retained. The source pin is
     * consumed on every exit. The same owner, frame, publication and effective sampling checks
     * as the prepared copy apply, including on failure. No generation occurs during resolution
     * or drawing.
     *
     * @return the new publication reference, after successful native preparation
     */
    public UiAssetRef publishGeneratedCopy(UiAssetRef expected, String label, RhiResidentTexture.SourceBorrow source,
                            RhiTextureCopyPlan plan, RhiSamplerSpec spec, RhiSamplerFallback.Policy policy,
                            float width, float height, UiAssetRef.Sampling sampling) {
        return publishCopy(expected, label, source, plan, spec, policy, width, height, sampling, true);
    }

    private UiAssetRef publishCopy(UiAssetRef expected, String label, RhiResidentTexture.SourceBorrow source,
                            RhiTextureCopyPlan plan, RhiSamplerSpec spec, RhiSamplerFallback.Policy policy,
                            float width, float height, UiAssetRef.Sampling sampling, boolean generateMipmaps) {
        Objects.requireNonNull(source, "source");
        boolean copyOwnsSource = false;
        RhiResidentTexture next = null;
        try {
            requireRegistered();
            Publication previous = requireCurrent(expected);
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(plan, "plan");
            if (generateMipmaps && plan.mipLevels() != 1)
                throw new IllegalArgumentException("Generated resident copy requires exactly one source level");
            Objects.requireNonNull(spec, "spec");
            Objects.requireNonNull(policy, "policy");
            Objects.requireNonNull(sampling, "sampling");
            requireDimensions(width, height);
            if (!UiAssetTextureAccess.acceptsNativeSampling(sampling, spec))
                throw new IllegalArgumentException("Incompatible requested resident sampling");
            Math.incrementExact(revision);
            RenderSystem.assertOnRenderThread();
            var resources = CombatantRenderSystem.resources();
            if (resources == null || CombatantRenderSystem.lifecycle() != FrameLifecycle.RECORDING)
                throw new IllegalStateException("Resident source copy requires frame recording");
            long frame = resources.frameId();
            if (source.resources() != resources || !source.isCurrent())
                throw new IllegalStateException("Stale or foreign source texture pin");
            var view = source.view();
            if (view == null || view.isClosed() || view.texture().isClosed()
                    || view.texture().getFormat() != GpuFormat.RGBA8_UNORM)
                throw new IllegalArgumentException("Unsupported retained color copy source");
            if (!registered() || !current(expected, previous) || resources != CombatantRenderSystem.resources()
                    || frame != resources.frameId() || CombatantRenderSystem.lifecycle() != FrameLifecycle.RECORDING)
                throw new IllegalStateException("Resident publication or frame changed before source copy");

            copyOwnsSource = true;
            next = generateMipmaps ? RhiResidentTexture.copyGenerated(label, source, plan, spec, policy)
                    : RhiResidentTexture.copy(label, source, plan, spec, policy);
            if (!registered() || !current(expected, previous) || resources != CombatantRenderSystem.resources()
                    || frame != resources.frameId() || CombatantRenderSystem.lifecycle() != FrameLifecycle.RECORDING)
                throw new IllegalStateException("Resident publication or frame changed during source copy");
            // Validate effective native sampling after RHI capability negotiation as well.
            return publish(expected, next, width, height, sampling);
        } catch (RuntimeException | Error failure) {
            try {
                if (!copyOwnsSource) source.close();
                else if (next != null && !residents.containsKey(next)) next.close();
            } catch (RuntimeException | Error cleanup) {
                if (cleanup != failure) failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    /** The initialized image levels and negotiated sampler state of one resident publication. */
    public record SamplingStatus(int initializedMipLevels, RhiSamplerFallback.Resolution resolution,
                                 boolean generationDegraded) {}

    /**
     * Returns detached native sampling metadata for the exact current READY publication, or null
     * for an unavailable, stale or foreign reference. The generation-degraded flag reports a
     * permitted native generation fallback even when the initial sampler disables mipmapping.
     * Does not acquire a pin, initialize the backend, or guarantee future GPU admission.
     */
    public SamplingStatus samplingStatus(UiAssetRef expected) {
        checkThread();
        if (!registered() || expected == null || !expected.isReady()) return null;
        var publication = publications.get(expected.id());
        if (publication == null || publication.reference() != expected || publication.resident() == null) return null;
        var resident = publication.resident();
        if (!resident.isCurrent()) return null;
        return new SamplingStatus(resident.initializedMipLevels(), resident.samplingResolution(),
                resident.mipChain() == SamplerCache.MipChain.BASE_LEVEL_ONLY);
    }

    /**
     * Rebinds sampling of an existing ready asset without copying its image or generating mipmaps.
     * Intrinsic dimensions and initialized image levels are unchanged. Identical requests whose
     * effective fallback is still permitted reuse the existing binding and revision. Otherwise
     * a new independent binding is published and the old one is retired through its outstanding pins.
     * Requires the owner/render thread and an active recording frame. A rejected request leaves
     * the previous publication unchanged; failure retiring it after publication does not undo the
     * replacement. An actual replacement supersedes an outstanding refresh; an identical
     * request does not. Returns the actual requested/effective native sampling and fallback reasons.
     */
    public RhiSamplerFallback.Resolution resample(String id, RhiSamplerSpec spec,
            RhiSamplerFallback.Policy policy, UiAssetRef.Sampling sampling) {
        requireRegistered();
        Publication previous = requirePublication(id);
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(sampling, "sampling");
        if (!UiAssetTextureAccess.acceptsNativeSampling(sampling, spec))
            throw new IllegalArgumentException("Incompatible requested resident sampling");
        RhiResidentTexture resident = previous.resident();
        if (resident == null) throw new IllegalStateException("Asset has no resident image: " + id);
        RenderSystem.assertOnRenderThread();
        if (CombatantRenderSystem.lifecycle() != FrameLifecycle.RECORDING)
            throw new IllegalStateException("Resident sampling requires frame recording");
        var resources = CombatantRenderSystem.resources();
        if (resources == null || resident.resources() != resources || !resident.isCurrent())
            throw new IllegalStateException("Stale or foreign resident image");
        long frame = resources.frameId();
        var resolution = resident.samplingResolution();
        if (previous.reference().sampling() == sampling && resolution.requested().equals(spec)
                && policy.allowed().containsAll(resolution.reasons())
                && UiAssetTextureAccess.acceptsNativeSampling(sampling, resolution.effective())) return resolution;
        Math.incrementExact(revision);

        RhiResidentTexture next = resident.shareWithSampling(spec, policy);
        try {
            if (!registered() || publications.get(id) != previous || resources != CombatantRenderSystem.resources()
                    || frame != resources.frameId() || CombatantRenderSystem.lifecycle() != FrameLifecycle.RECORDING)
                throw new IllegalStateException("Resident publication or frame changed during sampling preparation");
            var effective = next.samplingResolution();
            publish(previous.reference(), next, previous.reference().intrinsicWidth(),
                    previous.reference().intrinsicHeight(), sampling);
            return effective;
        } catch (RuntimeException | Error failure) {
            try {
                if (!residents.containsKey(next)) next.close();
            } catch (RuntimeException | Error cleanup) {
                if (cleanup != failure) failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    /**
     * Declares or updates unavailable metadata for an exact ID, retiring only its preceding resident.
     * Returns the current reference; identical unavailable metadata is not a new load attempt.
     * Use {@link #beginLoad} to supersede an earlier asynchronous attempt even when metadata matches.
     */
    public UiAssetRef unavailable(String id, UiAssetRef.Availability availability, float width, float height) {
        requireRegistered();
        requireId(id);
        Objects.requireNonNull(availability, "availability");
        if (availability == UiAssetRef.Availability.READY)
            throw new IllegalArgumentException("Ready publication requires a resident texture");
        requireDimensions(width, height);
        var previous = publications.get(id);
        if (previous != null && previous.resident() == null && previous.reference().availability() == availability
                && previous.reference().intrinsicWidth() == width && previous.reference().intrinsicHeight() == height)
            return previous.reference();
        return setUnavailable(id, availability, width, height);
    }

    /**
     * Starts a new asynchronous load, replacing any previous publication with fresh pending
     * metadata and retiring its resident. Capture the returned reference before dispatching
     * work; complete on the owner thread using that exact object, not the latest resolved ID.
     * Even identical dimensions create a new revision, invalidating older completions.
     */
    public UiAssetRef beginLoad(String id, float width, float height) {
        requireRegistered();
        requireId(id);
        requireDimensions(width, height);
        return setUnavailable(id, UiAssetRef.Availability.PENDING, width, height);
    }

    /**
     * Starts a load while retaining a previously published READY image and its metadata.
     * If no READY image exists, behaves as {@link #beginLoad}. Otherwise the returned pending
     * reference is a completion token only: resolution and acquisition still see the previous
     * publication, including its dimensions and revision, until a successful replacement.
     * A later refresh, explicit publication, removal or unavailability supersedes the token.
     * Failure leaves the previous READY publication unchanged. No GPU work is performed here.
     */
    public UiAssetRef beginRefresh(String id, float width, float height) {
        requireRegistered();
        requireId(id);
        requireDimensions(width, height);
        var previous = publications.get(id);
        if (previous == null || previous.resident() == null) return beginLoad(id, width, height);
        var token = reference(id, UiAssetRef.Availability.PENDING, width, height, UiAssetRef.Sampling.DEFAULT);
        refreshes.put(id, token);
        revision = token.revision();
        return token;
    }

    /**
     * Tests a load/refresh token on the owner thread before preparing a decoded result for GPU
     * publication. This is not a GPU lease or a reservation: publication revalidates the token.
     * Returns false for stale, foreign, completed or retired attempts.
     */
    public boolean canCompleteLoad(UiAssetRef expected) {
        checkThread();
        if (!registered() || expected == null || expected.availability() != UiAssetRef.Availability.PENDING)
            return false;
        var previous = publications.get(expected.id());
        return previous != null && current(expected, previous);
    }

    /**
     * Fails the exact current load. A refresh failure retains the preceding READY publication;
     * a load without a retained image publishes FAILED metadata. Returns false for stale,
     * foreign, completed or retired attempts. No GPU work is performed.
     */
    public boolean failLoad(UiAssetRef expected) {
        if (!canCompleteLoad(expected)) return false;
        if (refreshes.get(expected.id()) == expected) {
            refreshes.remove(expected.id());
        } else {
            setUnavailable(expected.id(), UiAssetRef.Availability.FAILED,
                    expected.intrinsicWidth(), expected.intrinsicHeight());
        }
        return true;
    }

    private UiAssetRef setUnavailable(String id, UiAssetRef.Availability availability, float width, float height) {
        var next = reference(id, availability, width, height, UiAssetRef.Sampling.DEFAULT);
        replace(new Publication(next, null));
        return next;
    }

    /**
     * Removes metadata and retires the resident for this ID. Returns false if not declared.
     * A later declaration receives a fresh revision; no per-ID tombstone is retained.
     */
    public boolean remove(String id) {
        requireRegistered();
        requireId(id);
        var previous = publications.get(id);
        if (previous == null) return false;
        if (previous.resident() != null) RenderSystem.assertOnRenderThread();
        publications.remove(id);
        refreshes.remove(id);
        retire(previous);
        return true;
    }

    private UiAssetRef reference(String id, UiAssetRef.Availability availability, float width, float height,
                                 UiAssetRef.Sampling sampling) {
        return new UiAssetRef(kind, id, width, height, availability, registration.generation(),
                Math.incrementExact(revision), sampling, UiAssetRef.ColorEncoding.UNSPECIFIED);
    }

    private void replace(Publication next) {
        var previous = publications.get(next.reference().id());
        if (previous != null && previous.resident() != null) RenderSystem.assertOnRenderThread();
        publications.put(next.reference().id(), next);
        refreshes.remove(next.reference().id());
        revision = next.reference().revision();
        if (next.resident() != null) residents.put(next.resident(), Boolean.TRUE);
        if (previous != null) retire(previous);
    }

    private void retire(Publication previous) {
        if (previous.resident() == null) return;
        residents.remove(previous.resident());
        previous.resident().close();
    }

    @Override public UiAssetRef resolve(UiProps props, String type, String id, float width, float height) {
        checkThread();
        if (!registered() || !matches(type)) return null;
        var publication = publications.get(id);
        return publication == null ? null : publication.reference();
    }

    /** Invoked by the document's scoped acquisition adapter after owner admission. */
    @Override public UiAssetTextureAccess.Lease acquire(UiProps request, UiAssetRef expected,
                                                       RenderResourceManager resources) {
        checkThread();
        if (!registered() || request == null || resources == null || !matches(
                request.string("assetType", request.string("kind", "texture")))) return null;
        String id = request.string("asset", request.string("id", ""));
        Publication captured = publications.get(id);
        // The resolver preserves this provider's versioned reference; equal metadata from a
        // different registry is not acquisition authority.
        if (captured == null || captured.reference() != expected || captured.resident() == null) return null;
        return UiAssetTextureAccess.borrowResident(captured.reference(), captured.resident(), resources,
                () -> registered() && publications.get(id) == captured);
    }

    private boolean matches(String type) {
        return type != null && this.type.equals(UiAssetRegistry.normalize(type));
    }

    private static void requireId(String id) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Missing resident asset ID");
    }

    private Publication requirePublication(String id) {
        requireId(id);
        var publication = publications.get(id);
        if (publication == null) throw new IllegalArgumentException("Undeclared resident asset: " + id);
        return publication;
    }

    private Publication requireCurrent(UiAssetRef expected) {
        Objects.requireNonNull(expected, "expected");
        var publication = publications.get(expected.id());
        if (publication == null || !current(expected, publication))
            throw new IllegalStateException("Stale or foreign resident publication: " + expected.id());
        return publication;
    }

    private boolean current(UiAssetRef expected, Publication publication) {
        return publications.get(expected.id()) == publication
                && (publication.reference() == expected || refreshes.get(expected.id()) == expected);
    }

    private boolean registered() { return !closed && registration.isRegistered(); }

    private void requireRegistered() {
        checkThread();
        if (!registered()) throw new IllegalStateException("Resident asset registration retired");
    }

    private static void requireDimensions(float width, float height) {
        if (!UiAssetRegistry.validDimension(width) || !UiAssetRegistry.validDimension(height))
            throw new IllegalArgumentException("Invalid resident asset dimensions");
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Resident asset owner thread required");
    }

    /** Retires every resident even if releasing one of them fails. */
    @Override public void close() {
        checkThread();
        if (closed) return;
        if (!residents.isEmpty()) RenderSystem.assertOnRenderThread();
        closed = true;
        publications.clear();
        refreshes.clear();
        Throwable failure = null;
        try { registration.close(); }
        catch (RuntimeException | Error error) { failure = error; }
        for (var resident : residents.keySet()) {
            try { resident.close(); }
            catch (RuntimeException | Error error) {
                if (failure == null) failure = error;
                else if (failure != error) failure.addSuppressed(error);
            }
        }
        residents.clear();
        if (failure instanceof RuntimeException error) throw error;
        if (failure instanceof Error error) throw error;
    }
}
