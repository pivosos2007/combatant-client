/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

public final class UiPathPaint {
    private UiPathAreaFill area;
    private UiPathStrokeLayer glow;
    private UiPathStrokeLayer stroke;

    public UiPathPaint set(UiPathAreaFill area, UiPathStrokeLayer glow, UiPathStrokeLayer stroke) {
        this.area = area;
        this.glow = glow;
        this.stroke = stroke;
        return this;
    }

    public UiPathAreaFill area() { return area; }
    public UiPathStrokeLayer glow() { return glow; }
    public UiPathStrokeLayer stroke() { return stroke; }
}
