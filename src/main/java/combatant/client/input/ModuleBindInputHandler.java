/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.input;

import combatant.client.events.EventHandler;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleActivationSource;
import combatant.client.features.module.ModuleManager;
import combatant.client.features.module.ModuleStateEvents;
import combatant.client.features.module.RuntimeControlModule;
import combatant.client.input.event.InputButtonEvent;
import combatant.client.runtime.RuntimeGate;
import combatant.client.runtime.error.FailureIsolation;

public enum ModuleBindInputHandler {
    INSTANCE;

    @EventHandler
    private void onInput(InputButtonEvent event) {
        if (event.action() != InputAction.PRESS
                || !CombatantInput.bindings().hasPendingGamePress()
                || ClickGuiRenderer.isBlockingModuleKeybinds()) return;
        dispatchModuleKeybinds();
    }

    private void dispatchModuleKeybinds() {
        if (!RuntimeGate.canRunModules() || !CombatantInput.bindings().hasPendingGamePress()) return;
        boolean soundAlreadyPlayed = ModuleStateEvents.isToggleSoundSuppressed();
        Module[] snapshot = ModuleManager.getModules().toArray(Module[]::new);
        for (Module module : snapshot) {
            if (module instanceof RuntimeControlModule) continue;
            if (!module.toggleBind().isPressedOnce()) continue;
            try {
                if (soundAlreadyPlayed) {
                    ModuleStateEvents.runWithToggleSoundSuppressed(
                            () -> module.toggle(ModuleActivationSource.KEYBIND));
                } else {
                    module.toggle(ModuleActivationSource.KEYBIND);
                }
            } catch (RuntimeException e) {
                FailureIsolation.reportModule(module, "keybind", e);
            }
            soundAlreadyPlayed = true;
        }
    }
}
