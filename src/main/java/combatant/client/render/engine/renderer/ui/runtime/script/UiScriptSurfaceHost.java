/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.runtime.OwnerScope;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Owner-side installation point for the surface grant revision of one cached script document.
 * It binds the existing document owner, runtime and exact linked module; it owns no registry,
 * scheduler or document. Closing the owner retires the runtime and revokes its asset registrations.
 */
public final class UiScriptSurfaceHost {
    private final OwnerScope owner;
    private final CachedUiScriptRuntime cached;
    private final String documentKey;
    private final UiScriptModuleHandle handle;

    private UiScriptSurfaceHost(OwnerScope owner, CachedUiScriptRuntime cached,
                                String documentKey, UiScriptModuleHandle handle) {
        this.owner = owner;
        this.cached = cached;
        this.documentKey = documentKey;
        this.handle = handle;
    }

    /**
     * Opens the owner-side surface binding for a document whose cached runtime belongs to the
     * same active {@link OwnerScope}. The module handle may still be awaiting its first load.
     *
     * @param owner active document owner
     * @param cached owner-scoped cached runtime of the document
     * @param documentKey cached document key
     * @param handle module handle whose current module receives the grants
     * @return owner-bound surface host
     * @throws IllegalStateException if the owner is inactive or the runtime belongs to another owner
     * @throws IllegalArgumentException if the runtime is not owned by the supplied scope
     */
    public static UiScriptSurfaceHost open(OwnerScope owner, CachedUiScriptRuntime cached,
                                           String documentKey, UiScriptModuleHandle handle) {
        Objects.requireNonNull(owner, "document owner");
        Objects.requireNonNull(cached, "cached runtime");
        Objects.requireNonNull(handle, "module handle");
        owner.requireOpen();
        if (!owner.isActive()) throw new IllegalStateException("Surface host owner inactive");
        if (!cached.ownedBy(owner))
            throw new IllegalArgumentException("Surface host requires the document runtime owner");
        return new UiScriptSurfaceHost(owner, cached, documentKey, handle);
    }

    /**
     * Returns the document's existing asset registry for owner-scoped provider registration.
     * Register texture providers before binding the revision that requires them.
     */
    public UiAssetRegistry assets() {
        requireActive();
        return cached.surfaceAssets(documentKey);
    }

    /**
     * Installs or advances the surface grant revision using the handle's current module.
     * A failed bind leaves the previous working revision installed and may be retried; repeating
     * the exact installed revision and grants is a no-op handled by the cached runtime.
     *
     * @param revision positive, strictly increasing grant revision
     * @param grants exact owner-selected keyed surface grants
     * @throws IllegalStateException if the owner retired or the module is not loaded
     * @throws IllegalArgumentException for invalid, stale or changed grants
     */
    public void bind(long revision, Map<List<UiScriptSurfaceTree.Segment>, UiScriptSurfaceTree.Grant> grants) {
        requireActive();
        Objects.requireNonNull(grants, "surface grants");
        var module = handle.module();
        if (module == null) throw new IllegalStateException("Surface document module is not loaded");
        cached.bindSurfaceGrants(documentKey, module, revision, grants);
    }

    /** Whether the owner is still open and active for this host. */
    public boolean isActive() {
        return owner.isActive();
    }

    private void requireActive() {
        owner.requireOpen();
        if (!owner.isActive()) throw new IllegalStateException("Surface host owner inactive");
    }
}
