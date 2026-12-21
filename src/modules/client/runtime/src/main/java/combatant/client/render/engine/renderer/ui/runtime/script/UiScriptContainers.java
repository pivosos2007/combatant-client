/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiContainer;
import combatant.client.render.engine.renderer.ui.runtime.core.UiFlow;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiStack;
import combatant.client.render.engine.renderer.ui.runtime.input.UiAnchoredOverlay;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPortalLayer;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiOverlayPlacement;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/** Script-backed container shells and explicit owner-turn portal admission.
 * Presentation stays on the synchronous lane-owned component path; admission is separate. */
public final class UiScriptContainers {
    private static final Set<String> RESERVED = Set.of("key", "containerType", "children", "slots",
            "events", "interactive", "pointerEvents", "disabled", "stateValues", "modifiers");

    private static final Set<String> PORTAL_FIELDS = Set.of("mode", "side", "alignment", "width", "height",
            "gap", "viewportInset", "flip", "minAnchorWidth", "minWidth", "minHeight", "escape", "outsidePrimary");

    private UiScriptContainers() { }

    /** Native ingress for an explicit opening edge from detached authoring data. The host must
     * supply its mounted slot and exact committed anchor/surface; no script key or ID is authority.
     * This is not a render-time callback or automatic reopening on a persistent boolean prop.
     * Malformed declarations throw before acquisition; rejected native admission returns null. */
    public static UiPortalLayer.Portal openPortal(UiAnchoredOverlay slot, UiNode anchor, UiNode surface,
                                                   Object declaration) {
        Objects.requireNonNull(slot);
        return slot.openPortal(anchor, surface, parsePortal(declaration));
    }

    /** Finish a previously captured owner-local opening edge using detached authoring data.
     * The token and exact committed nodes stay on the host; only declaration values cross V8.
     * A malformed completion also consumes its matching edge, never a newer or foreign one. */
    public static UiPortalLayer.Portal completePortal(UiAnchoredOverlay slot, UiAnchoredOverlay.OpeningEdge edge,
                                                       UiNode anchor, UiNode surface, Object declaration) {
        Objects.requireNonNull(slot);
        UiAnchoredOverlay.Opening opening;
        try {
            opening = parsePortal(declaration);
        } catch (IllegalArgumentException malformed) {
            slot.cancelOpening(edge);
            throw malformed;
        }
        return slot.completePortal(edge, anchor, surface, opening);
    }

    private static UiAnchoredOverlay.Opening parsePortal(Object declaration) {
        if (!(declaration instanceof Map<?, ?> fields) || fields.size() != PORTAL_FIELDS.size()) {
            throw new IllegalArgumentException("Portal declaration requires the complete native opening record");
        }
        for (Object key : fields.keySet()) {
            if (!(key instanceof String field) || !PORTAL_FIELDS.contains(field)) {
                throw new IllegalArgumentException("Unknown portal declaration field");
            }
        }
        var mode = switch (portalString(fields, "mode")) {
            case "non-modal" -> UiPortalLayer.Mode.NON_MODAL;
            case "modal" -> UiPortalLayer.Mode.MODAL;
            default -> throw invalidPortalField("mode");
        };
        var side = switch (portalString(fields, "side")) {
            case "top" -> UiOverlayPlacement.Side.TOP;
            case "bottom" -> UiOverlayPlacement.Side.BOTTOM;
            case "left" -> UiOverlayPlacement.Side.LEFT;
            case "right" -> UiOverlayPlacement.Side.RIGHT;
            default -> throw invalidPortalField("side");
        };
        var alignment = switch (portalString(fields, "alignment")) {
            case "start" -> UiOverlayPlacement.Alignment.START;
            case "center" -> UiOverlayPlacement.Alignment.CENTER;
            case "end" -> UiOverlayPlacement.Alignment.END;
            default -> throw invalidPortalField("alignment");
        };
        var placement = new UiOverlayPlacement.Policy(side, alignment,
                portalFloat(fields, "gap", true), portalFloat(fields, "viewportInset", true),
                portalBoolean(fields, "flip"), portalBoolean(fields, "minAnchorWidth"),
                portalFloat(fields, "minWidth", false), portalFloat(fields, "minHeight", false));
        return new UiAnchoredOverlay.Opening(placement, mode,
                portalFloat(fields, "width", false), portalFloat(fields, "height", false),
                new UiPortalLayer.Dismissal(portalBoolean(fields, "escape"), portalBoolean(fields, "outsidePrimary")));
    }

    private static String portalString(Map<?, ?> fields, String key) {
        if (fields.get(key) instanceof String value) return value;
        throw invalidPortalField(key);
    }

    private static boolean portalBoolean(Map<?, ?> fields, String key) {
        if (fields.get(key) instanceof Boolean value) return value;
        throw invalidPortalField(key);
    }

    private static float portalFloat(Map<?, ?> fields, String key, boolean allowZero) {
        if (!(fields.get(key) instanceof Number number)) throw invalidPortalField(key);
        double value = number.doubleValue();
        float narrowed = (float) value;
        if (!Double.isFinite(value) || !Float.isFinite(narrowed) || value < 0
                || !allowZero && narrowed <= 0) throw invalidPortalField(key);
        return narrowed;
    }

    private static IllegalArgumentException invalidPortalField(String key) {
        return new IllegalArgumentException("Invalid portal declaration field: " + key);
    }

    public static <S extends UiContainer.Snapshot> UiContainer<S> panel(
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(context, "script context projection");
        return snapshot -> render(presentation, context.apply(snapshot), snapshot.key(), UiNodeType.PANEL);
    }

    public static <S extends UiFlow.Snapshot> UiFlow<S> flow(
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(context, "script context projection");
        return snapshot -> render(presentation, context.apply(snapshot), snapshot.key(), snapshot.direction().nodeType());
    }

    public static <S extends UiContainer.Snapshot> UiStack<S> stack(
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(context, "script context projection");
        return snapshot -> render(presentation, context.apply(snapshot), snapshot.key(), UiNodeType.STACK);
    }

    private static UiNodeSpec render(UiScriptComponent presentation, UiScriptRenderContext context,
                                     String key, UiNodeType type) {
        Objects.requireNonNull(context, "script context");
        Map<String, Object> props = UiScriptPresentation.authoredProps(context, RESERVED, "container");
        props.put("key", key);
        props.put("containerType", switch (type) {
            case PANEL -> "panel";
            case ROW -> "row";
            case COLUMN -> "column";
            case STACK -> "stack";
            default -> throw new IllegalArgumentException("Unsupported container type: " + type);
        });
        // Child specs can contain native assets and must not be sent across the script boundary.
        return UiScriptPresentation.render(presentation, context, props);
    }
}
