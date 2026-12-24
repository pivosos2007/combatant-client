/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;

import java.util.Objects;

/**
 * Classifies changes to resolved style inputs consumed by layout measurement and assignment.
 * Overflow participates in layout; independent clip and marquee flags do not participate in this
 * comparison. Text-specific style inputs are compared only for TEXT nodes. This classifier
 * does not resolve style, inspect props, compare font generations or mutate invalidation flags.
 */
public final class UiStyleLayoutDependency {
    private UiStyleLayoutDependency() { }

    /**
     * Compares non-null resolved styles for the same node type; identical references short-circuit.
     * Float-valued fields use exact Float.compare semantics, not an epsilon. Keep this dependency
     * set synchronized with layout and text measurement when extending resolved style.
     * @return whether any classified layout input differs; false does not imply identical paint
     */
    public static boolean requiresLayout(UiNodeType type, UiStyle a, UiStyle b) {
        if (a == b) return false;
        if (!Objects.equals(a.width(), b.width()) || !Objects.equals(a.height(), b.height())
                || !Objects.equals(a.minWidth(), b.minWidth()) || !Objects.equals(a.minHeight(), b.minHeight())
                || !Objects.equals(a.maxWidth(), b.maxWidth()) || !Objects.equals(a.maxHeight(), b.maxHeight())
                || different(a.paddingLeft(), b.paddingLeft()) || different(a.paddingTop(), b.paddingTop())
                || different(a.paddingRight(), b.paddingRight()) || different(a.paddingBottom(), b.paddingBottom())
                || different(a.marginLeft(), b.marginLeft()) || different(a.marginTop(), b.marginTop())
                || different(a.marginRight(), b.marginRight()) || different(a.marginBottom(), b.marginBottom())
                || different(a.gap(), b.gap()) || different(a.lineGap(), b.lineGap())
                || different(a.grow(), b.grow()) || different(a.shrink(), b.shrink())
                || !a.flexBasis().equals(b.flexBasis()) || !a.relativeSizing().equals(b.relativeSizing())
                || different(a.aspectRatio(), b.aspectRatio())
                || a.widthPolicy() != b.widthPolicy() || a.heightPolicy() != b.heightPolicy()
                || !Objects.equals(a.grid(), b.grid()) || !a.gridPlacement().equals(b.gridPlacement())
                || a.display() != b.display() || a.flexDirection() != b.flexDirection()
                || a.flexWrap() != b.flexWrap()
                || a.absolute() != b.absolute() || !Objects.equals(a.offsetX(), b.offsetX())
                || !Objects.equals(a.offsetY(), b.offsetY()) || !Objects.equals(a.offsetRight(), b.offsetRight())
                || !Objects.equals(a.offsetBottom(), b.offsetBottom())
                || a.align() != b.align() || a.alignSelf() != b.alignSelf()
                || a.alignContent() != b.alignContent() || a.justify() != b.justify()
                || a.overflow() != b.overflow()) return true;
        return type == UiNodeType.TEXT && (!Objects.equals(a.font(), b.font()) || a.fontRole() != b.fontRole()
                || different(a.fontSize(), b.fontSize()) || !Objects.equals(a.lineHeight(), b.lineHeight())
                || a.textShadow() != b.textShadow() || !Objects.equals(a.textBackend(), b.textBackend())
                || different(a.maxTextWidth(), b.maxTextWidth()) || a.ellipsis() != b.ellipsis()
                || !Objects.equals(a.whiteSpace(), b.whiteSpace()) || !Objects.equals(a.overflowWrap(), b.overflowWrap())
                || a.maxLines() != b.maxLines() || !Objects.equals(a.textOverflow(), b.textOverflow()));
    }

    private static boolean different(float a, float b) {
        return Float.compare(a, b) != 0;
    }
}
