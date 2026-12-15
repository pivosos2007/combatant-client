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
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiMaterialSpec;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.util.logging.DebugLog;

import java.util.Objects;

/** Native retained material property installed by the document's owner after detached authoring
 * admission. The value carries no GPU lease; texture requests resolve during recording. */
public final class UiRetainedMaterial<T extends UiMaterialSpec.Content> {
    private final UiAssetRegistry registry;
    private final UiMaterialContract.Admission<T> admission;
    private final UiMaterialContract.Instance<T> instance;

    public UiRetainedMaterial(UiAssetRegistry registry, UiMaterialContract.Admission<T> admission,
                              UiMaterialContract.Instance<T> instance) {
        this.registry = Objects.requireNonNull(registry, "document registry");
        this.admission = Objects.requireNonNull(admission, "owner admission");
        this.instance = Objects.requireNonNull(instance, "material instance");
        admission.requireInstance(instance);
        if (instance.requiredInputs().explicitBackdrop())
            throw new IllegalArgumentException("Retained content material cannot own an explicit backdrop");
        if (instance.value() instanceof UiShaderMaterialSpec shader) {
            for (var input : shader.textures()) {
                if (input.isBound()) throw new IllegalArgumentException("Retained material requires deferred texture requests");
            }
        }
    }

    static boolean supportsRoute(UiProps props, boolean primitive, boolean compound, boolean box) {
        return (primitive || compound || box) && props.string("materialMode", "").isBlank();
    }

    private boolean current(UiAssetRegistry document) {
        if (document != registry) return false;
        try {
            admission.requireInstance(instance);
            return true;
        } catch (IllegalArgumentException rejected) {
            return false;
        }
    }

    /** Re-admits the immutable value without reparsing parameters or consulting a global registry. */
    UiMaterialSpec.Content resolve(UiAssetRegistry document, UiAssetTextureAccess access) {
        if (!current(document)) return null;
        var value = instance.value();
        if (!(value instanceof UiShaderMaterialSpec shader) || shader.textures().isEmpty()) return value;
        if (access == null || access.registry() != registry) return null;
        var bound = shader.bindTextures(access);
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
