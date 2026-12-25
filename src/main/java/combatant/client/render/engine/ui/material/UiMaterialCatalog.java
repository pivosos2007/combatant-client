/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

/** Stateless preset-name ingress for existing UI properties. Each family owns its definitions. */
public final class UiMaterialCatalog {
    private UiMaterialCatalog() {}

    public static UiSurfaceMaterialSpec solid(String name) {
        return UiSurfaceMaterials.preset(name);
    }

    public static UiGlassOpticsSpec glass(String name) {
        return UiGlassMaterials.preset(name);
    }

    public static UiHoneycombMaterialSpec honeycomb(String name) {
        return UiHoneycombMaterials.preset(name);
    }
}
