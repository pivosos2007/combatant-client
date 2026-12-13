/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;

// TODO: Track pointer capture, active gestures, focused controls and ownership centrally. Remove stale references to unmounted or disabled nodes and reset transient state at screen teardown.
public final class UiInputState {
    private UiNode hoveredNode;
    private UiNode pressedNode;
    private int pressedButton = -1;
    private UiNode focusedNode;
    private UiNode scrollOwner;
    private UiNode scrollbarHoverNode;

    public UiNode hoveredNode() {
        return hoveredNode;
    }

    public UiNode pressedNode() {
        return pressedNode;
    }

    public int pressedButton() {
        return pressedButton;
    }

    public UiNode focusedNode() {
        return focusedNode;
    }

    public UiNode scrollOwner() {
        return scrollOwner;
    }

    public UiNode scrollbarHoverNode() { return scrollbarHoverNode; }

    public void setHoveredNode(UiNode hoveredNode) {
        this.hoveredNode = hoveredNode;
    }

    public void setPressedNode(UiNode pressedNode) {
        this.pressedNode = pressedNode;
    }

    public void setPressedButton(int pressedButton) {
        this.pressedButton = pressedButton;
    }

    public void setFocusedNode(UiNode focusedNode) {
        this.focusedNode = focusedNode;
    }

    public void setScrollOwner(UiNode scrollOwner) {
        this.scrollOwner = scrollOwner;
    }

    public void setScrollbarHoverNode(UiNode node) { this.scrollbarHoverNode = node; }
}
