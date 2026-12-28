/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiLayerClip;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;

/**
 * Admission predicate for isolated translucent retained layers.
 *
 * <p>The shared compositor draws an isolated source using unclipped, source-independent
 * draws only. Scene capture (backdrop blur, liquid glass, climate/refraction, scene-lit
 * materials), item and image batches, clipped layer subtrees, and live native editor paint
 * cannot be replayed into that source.
 * Translucent layers whose subtree contains one of these features fall back to direct ordered
 * painting with the layer alpha folded into content alpha; callers receive a one-time diagnostic
 * in development.</p>
 */
final class UiLayerSupport {
    private UiLayerSupport() { }

    /**
     * Reports whether a layer subtree requires a capability the isolated source compositor
     * cannot replay.
     *
     * @param root layer root node
     * @return true when the layer must paint directly instead of through an isolated composite
     */
    static boolean requiresDirectFallback(UiNode root) {
        if (root == null) return false;
        if (root.type() == UiNodeType.ITEM || root.type() == UiNodeType.IMAGE) return true;
        UiStyle style = root.style();
        UiProps props = root.props();
        // Isolated direct lowering only accepts one stable scissor/analytic state. Any clipped
        // layer subtree (including rounded layer clips) can change that state per draw.
        if (style.clip() || style.overflow().clips() || style.layerClip() != UiLayerClip.NONE) return true;
        if (style.blur() || style.liquidGlass()) return true;
        if (props.containsKey("backdropBlur") || props.containsKey("blurMask")
                || props.containsKey("backgroundMaterial") || props.containsKey("borderPaint")
                || props.containsKey("material" ) || props.containsKey("materialMode")
                || props.bool("materialSceneLighting", false)) return true;
        for (int i = 0, size = root.children().size(); i < size; i++) {
            if (requiresDirectFallback(root.children().get(i))) return true;
        }
        return false;
    }

    /**
     * Reports whether a subtree contains the specific live node painted by an external editor
     * host, which cannot be replayed from an isolated source recording.
     *
     * @param root subtree root
     * @param target editor paint node, or null when no editor is active
     * @return true when {@code target} is {@code root} or one of its descendants
     */
    static boolean containsNode(UiNode root, UiNode target) {
        if (root == null || target == null) return false;
        if (root == target) return true;
        for (int i = 0, size = root.children().size(); i < size; i++) {
            if (containsNode(root.children().get(i), target)) return true;
        }
        return false;
    }
}
