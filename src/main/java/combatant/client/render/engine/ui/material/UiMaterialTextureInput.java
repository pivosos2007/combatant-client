/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetResolver;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiAssetTextureAccess;
import java.util.Map;
import java.util.Objects;

/** A detached provider request, optionally bound to one document's versioned reference.
 * Binding resolves metadata only; presentation acquires the independent GPU lease. */
public final class UiMaterialTextureInput {
    private record Binding(UiAssetTextureAccess access, UiAssetRegistry registry, UiAssetRef expected) {}

    private final Binding binding;
    private final UiProps request;

    /**
     * Captures a detached request for an already resolved, document-owned reference.
     * Optional intrinsic dimensions must be finite nonnegative numbers representable as floats.
     * This constructor does not acquire or validate a GPU lease.
     *
     * @throws IllegalArgumentException if the request or reference is incompatible
     */
    public UiMaterialTextureInput(UiAssetTextureAccess access, UiAssetRef expected, Map<String, Object> request) {
        this(snapshot(request), checkedBinding(access, expected));
    }

    private UiMaterialTextureInput(UiProps request, Binding binding) {
        this.request = request;
        this.binding = binding;
    }

    /** Resource definitions retain only immutable provider request properties. */
    public static UiMaterialTextureInput deferred(Map<String, Object> request) {
        return new UiMaterialTextureInput(snapshot(request), null);
    }

    private static Binding checkedBinding(UiAssetTextureAccess access, UiAssetRef expected) {
        Objects.requireNonNull(access, "texture access");
        var registry = Objects.requireNonNull(access.registry(), "texture registry");
        if (!compatible(expected))
            throw new IllegalArgumentException("Material requires a ready versioned sampled texture with unspecified encoding");
        return new Binding(access, registry, expected);
    }

    private static boolean compatible(UiAssetRef ref) {
        return ref != null && ref.isReady() && ref.generation() > 0 && ref.id() != null && !ref.id().isBlank()
                && (ref.kind() == UiAssetKind.TEXTURE || ref.kind() == UiAssetKind.MEDIA_ARTWORK)
                && ref.colorEncoding() == UiAssetRef.ColorEncoding.UNSPECIFIED
                && Float.isFinite(ref.intrinsicWidth()) && ref.intrinsicWidth() >= 0f
                && Float.isFinite(ref.intrinsicHeight()) && ref.intrinsicHeight() >= 0f;
    }

    private static UiProps snapshot(Map<String, Object> request) {
        var snapshot = Map.copyOf(request);
        for (Object value : snapshot.values()) {
            if (!(value instanceof String || value instanceof Boolean || value instanceof Integer || value instanceof Long
                    || value instanceof Float f && Float.isFinite(f) || value instanceof Double d && Double.isFinite(d)))
                throw new IllegalArgumentException("Material texture request requires detached scalar properties");
        }
        if (!(snapshot.get("assetType") instanceof String type) || type.isBlank()
                || !(snapshot.get("asset") instanceof String id) || id.isBlank())
            throw new IllegalArgumentException("Material texture request requires original assetType and asset");
        validateDimension(snapshot, "intrinsicWidth");
        validateDimension(snapshot, "intrinsicHeight");
        return UiProps.fromDetachedSnapshot(snapshot);
    }

    private static void validateDimension(Map<String, Object> request, String name) {
        if (!request.containsKey(name)) return;
        if (!(request.get(name) instanceof Number n) || !Float.isFinite(n.floatValue()) || n.doubleValue() < 0)
            throw new IllegalArgumentException("Invalid material texture request dimension: " + name);
    }

    public boolean isBound() { return binding != null; }
    public UiProps request() { return request; }

    private Binding requireBinding() {
        if (binding == null) throw new IllegalStateException("Unbound material texture request");
        return binding;
    }
    public UiAssetTextureAccess access() { return requireBinding().access(); }
    public UiAssetRegistry registry() { return requireBinding().registry(); }
    public UiAssetRef expected() { return requireBinding().expected(); }

    /** On the document owner thread, resolve through the same metadata path as ordinary images.
     * Unavailable, unversioned or incompatible references produce no binding. An already bound
     * input is never reinterpreted in a different document or refreshed by a raw ID. */
    public UiMaterialTextureInput bind(UiAssetTextureAccess access) {
        Objects.requireNonNull(access, "texture access");
        return bind(access, Objects.requireNonNull(access.registry(), "texture registry"));
    }

    /** Resolves only within the registry selected by the enclosing material binding operation. */
    UiMaterialTextureInput bind(UiAssetTextureAccess access, UiAssetRegistry registry) {
        return bind(access, registry, null);
    }

    /** Resolves a deferred request against an exact scoped registration on the owner thread.
     * An already bound input cannot borrow this new publication authority; the strict route
     * accepts only an original deferred input. No lease is taken. */
    UiMaterialTextureInput bind(UiAssetTextureAccess access, UiAssetRegistry registry,
                                UiAssetRegistry.Registration registration) {
        if (access.registry() != registry) return null;
        if (binding != null)
            return registration == null && binding.access() == access && binding.registry() == registry ? this : null;
        var expected = new UiAssetResolver(registry).resolveReference(request, registration);
        if (!compatible(expected) || access.registry() != registry
                || registration != null && expected.generation() != registration.generation()) return null;
        return new UiMaterialTextureInput(request, new Binding(access, registry, expected));
    }

    /** Request identity is retained by binding; equal resolved IDs alone are not authorization. */
    boolean sameBinding(UiMaterialTextureInput other) {
        return this == other || other != null && request == other.request
                && binding != null && other.binding != null
                && binding.access() == other.binding.access() && binding.registry() == other.binding.registry()
                && binding.expected().equals(other.binding.expected());
    }
}
