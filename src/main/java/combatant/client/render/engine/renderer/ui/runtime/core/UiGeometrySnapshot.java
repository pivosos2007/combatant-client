/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.Objects;

/**
 * Immutable logical geometry of one mounted component root after native layout assignment.
 * Document and content bounds use document layout coordinates; parent bounds use the immediate
 * parent border box as origin. No paint scale, projection or GPU readback is applied here.
 *
 * @param documentBounds assigned border box in document logical coordinates
 * @param parentBounds assigned border box translated to the immediate parent border-box origin
 * @param contentBounds content box (document bounds inset by padding) in document logical coordinates
 * @param paddingLeft left padding in logical pixels
 * @param paddingTop top padding in logical pixels
 * @param paddingRight right padding in logical pixels
 * @param paddingBottom bottom padding in logical pixels
 * @param scrollableX whether this node consumes horizontal scroll
 * @param scrollableY whether this node consumes vertical scroll
 * @param scrollX current horizontal scroll offset
 * @param scrollY current vertical scroll offset
 * @param maxScrollX maximum horizontal scroll offset derived from content extent
 * @param maxScrollY maximum vertical scroll offset derived from content extent
 * @param scrollContentWidth content extent used for scrolling on this node
 * @param scrollContentHeight content extent used for scrolling on this node
 */
public record UiGeometrySnapshot(
        UiBounds documentBounds,
        UiBounds parentBounds,
        UiBounds contentBounds,
        float paddingLeft,
        float paddingTop,
        float paddingRight,
        float paddingBottom,
        boolean scrollableX,
        boolean scrollableY,
        float scrollX,
        float scrollY,
        float maxScrollX,
        float maxScrollY,
        float scrollContentWidth,
        float scrollContentHeight
) {
    public UiGeometrySnapshot {
        Objects.requireNonNull(documentBounds, "document bounds");
        Objects.requireNonNull(parentBounds, "parent bounds");
        Objects.requireNonNull(contentBounds, "content bounds");
    }

    /** Bounds in the component's own border-box coordinates. */
    public UiBounds localBounds() {
        return new UiBounds(0.0f, 0.0f, documentBounds.width(), documentBounds.height());
    }

    /** Content box in the component's own border-box coordinates. */
    public UiBounds localContentBounds() {
        return new UiBounds(paddingLeft, paddingTop, contentBounds.width(), contentBounds.height());
    }

    public float viewportWidth() { return contentBounds.width(); }
    public float viewportHeight() { return contentBounds.height(); }

    public double metric(UiComponentIdentity.GeometryMetric metric) {
        Objects.requireNonNull(metric, "geometry metric");
        return switch (metric) {
            case X -> documentBounds.x();
            case Y -> documentBounds.y();
            case WIDTH -> documentBounds.width();
            case HEIGHT -> documentBounds.height();
            case PARENT_X -> parentBounds.x();
            case PARENT_Y -> parentBounds.y();
            case CONTENT_X -> contentBounds.x();
            case CONTENT_Y -> contentBounds.y();
            case CONTENT_WIDTH -> contentBounds.width();
            case CONTENT_HEIGHT -> contentBounds.height();
            case VIEWPORT_WIDTH -> contentBounds.width();
            case VIEWPORT_HEIGHT -> contentBounds.height();
            case SCROLL_X -> scrollX;
            case SCROLL_Y -> scrollY;
            case MAX_SCROLL_X -> maxScrollX;
            case MAX_SCROLL_Y -> maxScrollY;
            case SCROLL_CONTENT_WIDTH -> scrollContentWidth;
            case SCROLL_CONTENT_HEIGHT -> scrollContentHeight;
            case PADDING_LEFT -> paddingLeft;
            case PADDING_TOP -> paddingTop;
            case PADDING_RIGHT -> paddingRight;
            case PADDING_BOTTOM -> paddingBottom;
        };
    }
}
