/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.clickgui;

import combatant.client.events.EventHandler;
import combatant.client.features.gui.chat.BetterChatSearch;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.input.InputAction;
import combatant.client.input.InputKeys;
import combatant.client.input.InputModifiers;
import combatant.client.input.event.KeyboardInputEvent;
import combatant.client.input.event.TextInputEvent;
import combatant.client.input.minecraft.CombatantTextInputBridge;
import combatant.client.runtime.RuntimeGate;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;

/** Input bridge for ClickGui screens; the Minecraft mixin only publishes input events. */
// TODO: Route existing Combatant input events to the active UI host/runtime; prevent duplicated screen-level forwarding and preserve gameplay input suppression.
final class ClickGuiInputEvents {
    static final ClickGuiInputEvents INSTANCE = new ClickGuiInputEvents();

    private ClickGuiInputEvents() { }

    private static boolean isClickGuiScreen() {
        Screen screen = ClientScreen.current();
        return screen instanceof ClickGuiScreen
                || screen instanceof ClickGuiPickerScreen
                || screen instanceof ClickGuiEditorScreen;
    }

    @EventHandler(priority = 200)
    public void keyboard(KeyboardInputEvent event) {
        if (event.isCancelled() || !RuntimeGate.canRunClientLogic()) return;
        int key = event.key().physicalKey();
        if (ClientScreen.current() instanceof ChatScreen chat) {
            if (chat.getFocused() == null && !BetterChatSearch.isActive() && !CombatantTextInputBridge.hasOwner()
                    && hudKey(key, event.action(), event.modifiers())) event.cancel();
            return;
        }
        if (!ClickGuiRenderer.isGuiSessionActive() || !isClickGuiScreen()) return;
        if (key == InputKeys.ESCAPE && event.action() == InputAction.PRESS) {
            if (!ClickGuiRenderer.onKey(event.key(), event.action(), event.modifiers())) {
                if (ClientScreen.current() instanceof ClickGuiEditorScreen) ClickGuiRenderer.closeGuiEditor();
                else ClickGuiRenderer.closeFromScreen();
            }
            event.cancel();
            return;
        }
        if (ClickGuiSearch.isActive()) {
            ClickGuiRenderer.onKey(event.key(), event.action(), event.modifiers());
            event.cancel();
        } else if (ClickGuiRenderer.onKey(event.key(), event.action(), event.modifiers())) {
            event.cancel();
        }
    }

    static boolean hudKey(int key, InputAction action, InputModifiers modifiers) {
        if (modifiers.shortcut() || modifiers.alt() || modifiers.superKey()) return false;
        boolean allowed = switch (key) {
            case InputKeys.LEFT, InputKeys.RIGHT, InputKeys.UP, InputKeys.DOWN -> action.isDown();
            case InputKeys.R -> action == InputAction.PRESS;
            default -> false;
        };
        return allowed && DraggableHudElementRegistry.editorKeyPressed(key, modifiers.shift());
    }

    @EventHandler(priority = 200)
    public void text(TextInputEvent event) {
        if (event.isCancelled() || !RuntimeGate.canRunClientLogic()
                || !ClickGuiRenderer.isGuiSessionActive() || !isClickGuiScreen()) return;
        if (ClickGuiRenderer.onText(event.text())) event.cancel();
    }
}
