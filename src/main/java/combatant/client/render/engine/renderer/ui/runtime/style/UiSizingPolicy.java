/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

/**
 * Auto uses the container's default sizing. Fill consumes a definite parent viewport
 * less margins and authored absolute insets, falling back to auto for an indefinite axis.
 * Fit requests intrinsic sizing within the proposal, opting out of implicit root,
 * vector and cross-axis stretch. Explicit flex factors, basis and paired anchors still apply.
 */
public enum UiSizingPolicy {
    AUTO(0), FILL(1), FIT(2);

    private final int code;

    UiSizingPolicy(int code) { this.code = code; }
    int code() { return code; }

    static UiSizingPolicy decode(int code) {
        return switch (code) {
            case 0 -> AUTO;
            case 1 -> FILL;
            case 2 -> FIT;
            default -> throw new IllegalArgumentException("Invalid sizing policy");
        };
    }
}
