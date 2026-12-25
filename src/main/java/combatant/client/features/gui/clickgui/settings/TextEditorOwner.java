/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

// TODO: Replace imperative picker detail rendering/input contract with a component content slot and explicit model actions. Preserve specialized item/rule detail support.
public interface TextEditorOwner {
    void applyEditorText(String rawText);

    String getEditorText();

    boolean isSingleLine();
}
