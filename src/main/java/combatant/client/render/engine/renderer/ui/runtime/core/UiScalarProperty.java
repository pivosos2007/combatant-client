/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

/** Native scalar destinations with verified consumers. Not an authoring schema or a style parser. */
public enum UiScalarProperty {
    INTRINSIC_WIDTH("intrinsicWidth", UiScalarExpression.Unit.LOGICAL_PX, true),
    INTRINSIC_HEIGHT("intrinsicHeight", UiScalarExpression.Unit.LOGICAL_PX, true),
    RUNTIME_OPACITY("runtimeOpacity", UiScalarExpression.Unit.SCALAR, false);

    private final String property;
    private final UiScalarExpression.Unit unit;
    private final boolean intrinsic;

    UiScalarProperty(String property, UiScalarExpression.Unit unit, boolean intrinsic) {
        this.property = property;
        this.unit = unit;
        this.intrinsic = intrinsic;
    }

    public String property() { return property; }
    public UiScalarExpression.Unit unit() { return unit; }

    void requireTarget(UiNode node) {
        // Reuse the native layout classifier rather than maintaining a second list of leaf kinds.
        if (intrinsic && !UiPropLayoutDependency.affectsLayout(node.type(), property))
            throw new IllegalArgumentException("UI scalar destination " + property + " is not consumed by " + node.type());
    }

    void requireSource(UiComponentIdentity.DoubleValueCell source) {
        if (source.unit() != unit)
            throw new IllegalArgumentException("UI scalar destination " + property + " requires " + unit
                    + ", got " + source.unit());
    }
}
