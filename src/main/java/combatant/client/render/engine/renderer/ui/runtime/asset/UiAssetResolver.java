/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.asset;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;

/**
 * Resolves UI assets from node properties, consulting registered providers before built-in kinds.
 * Missing asset IDs return {@code null}; unspecified intrinsic dimensions default to 16 units.
 */
public final class UiAssetResolver {
    private final UiAssetRegistry registry;

    public UiAssetResolver() {
        this(null);
    }

    public UiAssetResolver(UiAssetRegistry registry) {
        this.registry = registry;
    }

    private static float number(Object value, float fallback) {
        float parsed = fallback;
        if (value instanceof Number n) parsed = n.floatValue();
        if (value instanceof String s) {
            try {
                parsed = Float.parseFloat(s);
            } catch (NumberFormatException ignored) {
            }
        }
        return UiAssetRegistry.validDimension(parsed) ? parsed : fallback;
    }

    /** Drawable reference for the existing renderer; unavailable resources emit no draw. */
    public UiAssetRef resolve(UiProps props) {
        UiAssetRef ref = resolveReference(props);
        return ref != null && ref.isReady() ? ref : null;
    }

    /** Includes pending/absent/failed metadata for layout and resource invalidation consumers. */
    public UiAssetRef resolveReference(UiProps props) {
        return resolveReference(props, null);
    }

    /**
     * Resolves metadata for the exact owner-selected registration, without legacy or built-in fallback.
     * A null registration retains the ordinary resolver contract; a non-null one requires the
     * original registry and request. Does not acquire a GPU lease.
     *
     * @param props original detached provider request
     * @param expected exact registration, or null for ordinary resolution
     * @return metadata or null if missing, foreign or replaced
     */
    public UiAssetRef resolveReference(UiProps props, UiAssetRegistry.Registration expected) {
        if (props == null) return null;
        String type = props.string("assetType", props.string("kind", "texture"));
        String id = props.string("asset", props.string("id", ""));
        if (id.isBlank()) return null;
        float width = number(props.get("intrinsicWidth"), 16.0f);
        float height = number(props.get("intrinsicHeight"), width);
        if (expected != null)
            return registry == null ? null : registry.resolveScoped(expected, props, type, id, width, height);
        if (registry != null) {
            UiAssetRef dynamic = registry.resolve(props, type, id, width, height);
            if (dynamic != null) return dynamic;
        }
        UiAssetKind kind = switch (UiAssetRegistry.normalize(type)) {
            case "gui-sprite", "sprite" -> UiAssetKind.GUI_SPRITE;
            case "svg" -> UiAssetKind.SVG;
            case "player-head", "head" -> UiAssetKind.PLAYER_HEAD;
            case "media", "media-artwork" -> UiAssetKind.MEDIA_ARTWORK;
            case "item" -> UiAssetKind.ITEM;
            default -> UiAssetKind.TEXTURE;
        };
        return new UiAssetRef(kind, id, width, height);
    }
}
