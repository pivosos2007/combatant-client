/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.svg;

import org.jetbrains.annotations.Nullable;

import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.List;

/**
 * Detached SVG document structure. Group opacity is kept as a boundary, separate from
 * fill, stroke and gradient-stop opacity, so callers can lower it through an isolated group.
 */
sealed interface SvgNode permits SvgNode.Group, SvgNode.Shape {
    record Group(float opacity, List<SvgNode> children) implements SvgNode {
        public Group {
            opacity = Float.isFinite(opacity) ? Math.clamp(opacity, 0f, 1f) : 0f;
            children = List.copyOf(children);
        }

        boolean isolated() {
            return opacity > 0f && opacity < 1f;
        }
    }

    record Shape(Path2D.Double path, AffineTransform transform, SvgStyle style, int windingRule,
                 @Nullable Rectangle2D paintBounds) implements SvgNode {
        public Shape {
            if (!(transform != null)) throw new IllegalArgumentException("SVG shape transform");
            transform = new AffineTransform(transform);
            if (paintBounds != null) paintBounds = new Rectangle2D.Double(
                    paintBounds.getX(), paintBounds.getY(), paintBounds.getWidth(), paintBounds.getHeight());
        }
    }
}
