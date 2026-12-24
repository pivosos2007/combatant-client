/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetResolver;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class UiScriptAssetViews {
    private UiScriptAssetViews() { }

    /**
     * Resolve on the registry owner thread before publishing a detached source snapshot.
     * Null denotes no reference. The result describes the resolved ID, which can differ
     * from the request ID. Keep the original request for subsequent renderer resolution.
     * Re-resolve when the producer's resource metadata changes; this method owns no lease.
     */
    public static Map<String, Object> snapshot(UiAssetResolver resolver, UiProps request) {
        return snapshot(Objects.requireNonNull(resolver).resolveReference(request));
    }

    /** Projects an already resolved reference without consulting the registry again. */
    public static Map<String, Object> snapshot(UiAssetRef reference) {
        if (reference == null) return null;
        if (reference.kind() == null || reference.id() == null || reference.id().isBlank()
                || !validDimension(reference.intrinsicWidth()) || !validDimension(reference.intrinsicHeight())) {
            throw new IllegalArgumentException("Invalid asset metadata");
        }
        return Map.of("kind", token(reference.kind()), "id", reference.id(),
                "intrinsicWidth", reference.intrinsicWidth(), "intrinsicHeight", reference.intrinsicHeight(),
                "availability", token(reference.availability()), "generation", reference.generation(),
                "revision", reference.revision(), "sampling", token(reference.sampling()),
                "colorEncoding", token(reference.colorEncoding()));
    }

    private static boolean validDimension(float size) {
        return Float.isFinite(size) && size >= 0.0f;
    }

    private static String token(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
