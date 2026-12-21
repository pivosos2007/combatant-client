/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiMaterialEncoder;
import combatant.client.render.engine.renderer.ui.primitive.UiMaterialComponent;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiMaterialSpec;
import combatant.client.render.engine.ui.material.UiMaterialTextureInput;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.util.logging.DebugLog;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Native retained material property installed by the document's owner after detached authoring
 * admission. The value carries no GPU lease; texture requests resolve during recording. */
public final class UiRetainedMaterial<T extends UiMaterialSpec.Content> {
    private final UiAssetRegistry registry;
    private final UiMaterialContract.Admission<T> admission;
    private final UiMaterialContract.Instance<T> instance;
    private final ResourceGrants resourceGrants;

    public UiRetainedMaterial(UiAssetRegistry registry, UiMaterialContract.Admission<T> admission,
                              UiMaterialContract.Instance<T> instance) {
        this(registry, admission, instance, null);
    }

    /**
     * Installs a material using the exact resource grants captured for its document revision.
     * The grant is a borrowed registration vector, not a resident texture or GPU pin.
     * The legacy synchronous path may omit it; the deferred keyed surface path must supply it.
     *
     * @param registry exact document asset registry
     * @param admission exact owner material authority
     * @param instance validated immutable CPU instance
     * @param resourceGrants resource authority for this definition and its original texture requests,
     *                       or null for the existing synchronous route
     * @throws IllegalArgumentException for foreign, stale or incompatible material/resource authority
     */
    public UiRetainedMaterial(UiAssetRegistry registry, UiMaterialContract.Admission<T> admission,
                              UiMaterialContract.Instance<T> instance, ResourceGrants resourceGrants) {
        this.registry = Objects.requireNonNull(registry, "document registry");
        this.admission = Objects.requireNonNull(admission, "owner admission");
        this.instance = Objects.requireNonNull(instance, "material instance");
        this.resourceGrants = resourceGrants;
        admission.requireInstance(instance);
        if (instance.requiredInputs().explicitBackdrop())
            throw new IllegalArgumentException("Retained content material cannot own an explicit backdrop");
        if (instance.value() instanceof UiShaderMaterialSpec shader) {
            for (var input : shader.textures()) {
                if (input.isBound()) throw new IllegalArgumentException("Retained material requires deferred texture requests");
            }
        }
        if (resourceGrants != null && !resourceGrants.admits(registry, admission, instance.value()))
            throw new IllegalArgumentException("Stale or foreign material resource grants");
    }

    /**
     * Exact CPU-side resource authority captured before a deferred surface revision is dispatched.
     * Retains only existing scoped registration identities and the family-owned deferred inputs.
     * Content versions may advance within a live registration; replacement requires a new
     * owner surface revision. No provider metadata, GPU allocation or pin is acquired here.
     */
    public static final class ResourceGrants {
        private final UiAssetRegistry registry;
        private final UiMaterialContract.Admission<?> admission;
        private final List<UiMaterialTextureInput> inputs;
        private final List<UiAssetRegistry.Registration> registrations;

        private ResourceGrants(UiAssetRegistry registry, UiMaterialContract.Admission<?> admission,
                               List<UiMaterialTextureInput> inputs,
                               List<UiAssetRegistry.Registration> registrations) {
            this.registry = registry;
            this.admission = admission;
            this.inputs = inputs;
            this.registrations = List.copyOf(registrations);
        }

        /**
         * Captures the scoped native texture providers for the exact material definition on
         * the registry owner thread. Pending content is legal, but an absent registration,
         * legacy provider or unsupported kind is not a resource grant.
         *
         * @param registry exact document registry
         * @param admission exact material authority for the prospective revision
         * @return immutable owner-local resource grant
         * @throws IllegalArgumentException if a required resource registration is not admitted
         */
        public static ResourceGrants capture(UiAssetRegistry registry, UiMaterialContract.Admission<?> admission) {
            Objects.requireNonNull(registry, "document registry");
            var value = Objects.requireNonNull(admission, "owner admission").requireCurrent().defaults();
            var inputs = value instanceof UiShaderMaterialSpec shader ? shader.textures()
                    : List.<UiMaterialTextureInput>of();
            var registrations = new ArrayList<UiAssetRegistry.Registration>(inputs.size());
            for (var input : inputs) {
                if (input.isBound()) throw new IllegalArgumentException("Material resource grant requires a deferred request");
                var registration = registration(registry, input);
                if (registration == null)
                    throw new IllegalArgumentException("Material texture requires an active scoped native provider");
                registrations.add(registration);
            }
            var grants = new ResourceGrants(registry, admission, inputs, registrations);
            admission.requireCurrent();
            if (!grants.admits(registry, admission, value))
                throw new IllegalArgumentException("Material resource authority changed during capture");
            return grants;
        }

        /** Rechecks this revision's original resource authority without resolving metadata or pins. */
        public boolean isCurrent() {
            try {
                return admits(registry, admission, admission.requireCurrent().defaults());
            } catch (IllegalArgumentException rejected) {
                return false;
            }
        }

        private static UiAssetRegistry.Registration registration(UiAssetRegistry registry, UiMaterialTextureInput input) {
            var registration = registry.scopedRegistration(input.request().string("assetType", ""),
                    UiScopedAssetTextureAccess.Provider.class);
            return registration != null && (registration.kind() == UiAssetKind.TEXTURE
                    || registration.kind() == UiAssetKind.MEDIA_ARTWORK) ? registration : null;
        }

        /**
         * Revalidates exact request identities and registrations, without calling provider
         * metadata or acquiring pins. A factory that changes texture selection cannot use
         * the default family's resource grant to authorize the changed inputs.
         */
        private boolean admits(UiAssetRegistry registry, UiMaterialContract.Admission<?> admission, Object value) {
            if (this.registry != registry || this.admission != admission) return false;
            var actual = value instanceof UiShaderMaterialSpec shader ? shader.textures()
                    : List.<UiMaterialTextureInput>of();
            if (actual.size() != inputs.size()) return false;
            for (int i = 0; i < inputs.size(); i++) {
                if (actual.get(i) != inputs.get(i)
                        || registration(registry, actual.get(i)) != registrations.get(i)) return false;
            }
            return true;
        }
    }

    static boolean supportsRoute(UiProps props, boolean primitive, boolean compound, boolean box) {
        return (primitive || compound || box) && props.string("materialMode", "").isBlank();
    }

    private boolean current(UiAssetRegistry document) {
        if (document != registry) return false;
        try {
            admission.requireInstance(instance);
            return resourceGrants == null || resourceGrants.admits(document, admission, instance.value());
        } catch (IllegalArgumentException rejected) {
            return false;
        }
    }

    /**
     * Rechecks the exact owner admission and its input policy for native publication.
     * The owner must supply read-only admission callbacks; this acquires no texture lease.
     */
    public boolean admitsPublication(UiAssetRegistry document) {
        return current(document);
    }

    /** Re-admits the immutable value without reparsing parameters or consulting a global registry. */
    UiMaterialSpec.Content resolve(UiAssetRegistry document, UiAssetTextureAccess access) {
        if (!current(document)) return null;
        var value = instance.value();
        if (!(value instanceof UiShaderMaterialSpec shader) || shader.textures().isEmpty()) return value;
        if (access == null || access.registry() != registry
                || resourceGrants != null && !(access instanceof UiScopedAssetTextureAccess)) return null;
        var bound = resourceGrants == null ? shader.bindTextures(access)
                : shader.bindTextures(access, resourceGrants.registrations);
        // Metadata callbacks may retire the material owner or replace the document access.
        return bound != null && current(document) && access.registry() == registry ? bound : null;
    }

    void draw(UiDrawContext renderer, UiShape geometry, UiPaint paint,
              UiAssetRegistry document, UiAssetTextureAccess access) {
        var value = resolve(document, access);
        if (value == null) {
            reject("Stale or foreign material owner, or unavailable texture binding");
            return;
        }
        String reason = UiMaterialEncoder.rejection(geometry, paint, value);
        if (reason != null) {
            reject(reason);
            return;
        }
        if (!current(document) || (value instanceof UiShaderMaterialSpec shader && !shader.textures().isEmpty()
                && (access == null || access.registry() != registry))) {
            reject("Material authority changed before recording");
            return;
        }
        renderer.submit(UiMaterialComponent.materialPrimitive(geometry, paint, value));
    }

    void reject(String reason) {
        DebugLog.warnOnce("ui.material.retained.rejected." + instance.definition().key().id() + "." + reason,
                "[UI] Material {} not drawn: {}", instance.definition().key().id(), reason);
    }
}
