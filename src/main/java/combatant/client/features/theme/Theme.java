/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.theme;

import java.util.List;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.RenderWarpStack;

// TODO: Expose existing theme values and variants to scoped UI semantic tokens without introducing a second mutable theme model or changing persisted theme semantics.
public enum Theme {
    ;

    public static Themes.Theme theme() {
        return Themes.theme();
    }

    public static Themes.ThemeEntry currentEntry() {
        return Themes.currentEntry();
    }

    public static String currentId() {
        return Themes.currentId();
    }

    public static List<Themes.ThemeEntry> themes() {
        return Themes.themes();
    }

    public static List<Themes.ThemeEntry> customThemes() {
        return Themes.customThemes();
    }

    public static boolean isCustomTheme(String id) {
        return Themes.isCustomTheme(id);
    }

    public static String uniqueCustomId(String name) {
        return Themes.uniqueCustomId(name);
    }

    public static Themes.ThemeEntry saveCustomTheme(Themes.ThemeEntry entry, boolean select) {
        return Themes.saveCustomTheme(entry, select);
    }

    public static Themes.ThemeEntry saveCustomTheme(Themes.ThemeEntry entry) {
        return Themes.saveCustomTheme(entry);
    }

    public static boolean deleteCustomTheme(String id) {
        return Themes.deleteCustomTheme(id);
    }

    public static Themes.ThemeEntry createCustomTheme(String name, Themes.ThemeEntry base, boolean select) {
        return Themes.createCustomTheme(name, base, select);
    }

    public static void setTheme(String id) {
        Themes.setTheme(id);
    }

    public static void setTheme(Themes.Theme theme) {
        Themes.setTheme(theme);
    }

    /** Returns the saved target palette, never an intermediate display sample. */
    public static Themes.ThemeEntry targetEntry() { return Themes.targetEntry(); }

    public static float legacyWeight() { return Themes.legacyWeight(); }

    /** Samples the displayed palette at a point in the active viewport's logical coordinates. */
    public static Scope at(float x, float y) {
        var viewport = ViewportContext.current();
        var warp = RenderWarpStack.current();
        return atNormalized((float) warp.mapX(x, y) / Math.max(1f, viewport.width()),
                (float) warp.mapY(x, y) / Math.max(1f, viewport.height()));
    }

    /** Coordinates are fractions of the full screen; close the scope after the synchronous draw submission. */
    public static Scope atNormalized(float x, float y) { return Themes.scope(x, y); }

    public interface Scope extends AutoCloseable {
        @Override void close();
    }

    /** Selects a theme from a pointer in Combatant logical HUD coordinates. */
    public static void setTheme(String id, float x, float y) {
        var viewport = ViewportContext.capture(ViewportContext.ProjectionMode.LOGICAL);
        Themes.setTheme(id, x / Math.max(1f, viewport.width()), y / Math.max(1f, viewport.height()),
                (float) Math.max(1, viewport.framebufferWidth()) / Math.max(1, viewport.framebufferHeight()));
    }

    static float viewportAspect() {
        var viewport = ViewportContext.capture(ViewportContext.ProjectionMode.LOGICAL);
        return (float) Math.max(1, viewport.framebufferWidth()) / Math.max(1, viewport.framebufferHeight());
    }

    public static Themes.Theme classic() {
        return Themes.classic();
    }
}
