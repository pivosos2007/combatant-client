/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry.CapturedAction;

// TODO: Track pointer capture, active gestures, focused controls and ownership centrally. Remove stale references to unmounted or disabled nodes and reset transient state at screen teardown.
public final class UiInputState {
    private UiNode hoveredNode;
    private UiNode pressedNode;
    private int pressedButton = -1;
    private UiNode focusedNode;
    private UiNode scrollOwner;
    private UiNode scrollbarHoverNode;
    private String pressedAction;
    private CapturedAction pressedRegistration;
    private boolean scrollbarPressed;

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
        if (this.pressedNode != null) {
            this.pressedNode.state().setActive(false);
            this.pressedNode.state().endRipple(System.nanoTime());
        }
        this.pressedNode = pressedNode;
        pressedButton = -1;
        pressedAction = null;
        pressedRegistration = null;
    }

    public void setPressedButton(int pressedButton) {
        this.pressedButton = pressedButton;
    }

    void beginPress(UiNode node, int button, String action, CapturedAction registration) {
        setPressedNode(node);
        pressedButton = button;
        pressedAction = action;
        pressedRegistration = registration;
    }

    String pressedAction() { return pressedAction; }
    CapturedAction pressedRegistration() { return pressedRegistration; }

    public void setFocusedNode(UiNode focusedNode) {
        this.focusedNode = focusedNode;
    }

    public void setScrollOwner(UiNode scrollOwner) {
        if (this.scrollOwner != null) {
            this.scrollOwner.state().setScrollbarDragging(false);
            this.scrollOwner.state().setScrollbarDragGrab(0f);
        }
        this.scrollOwner = scrollOwner;
        scrollbarPressed = false;
    }

    void beginScrollbarPress(UiNode owner) {
        setScrollOwner(owner);
        scrollbarPressed = true;
    }

    boolean scrollbarPressed() { return scrollbarPressed; }

    public void setScrollbarHoverNode(UiNode node) { this.scrollbarHoverNode = node; }
}
