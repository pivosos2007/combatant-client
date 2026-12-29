/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application;

import combatant.client.features.gui.application.port.SettingEditPort;
import combatant.client.features.gui.application.port.SettingQueryPort;
import combatant.client.features.gui.domain.EditOutcome;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.domain.ModuleSnapshot;

import java.util.Objects;
import java.util.Optional;

/** Changes one module's activation through the authoritative model and persistence ports. */
public final class ToggleModuleUseCase {

    private final SettingQueryPort query;
    private final SettingEditPort editor;

    public ToggleModuleUseCase(SettingQueryPort query, SettingEditPort editor) {
        this.query = Objects.requireNonNull(query, "query");
        this.editor = Objects.requireNonNull(editor, "editor");
    }

    public EditReceipt toggleListVisibility(String id) {
        var current = query.module(id);
        if (current.isEmpty() || !current.get().descriptor().listed()) {
            return EditReceipt.invalid(GuiProblem.of("gui.module.missing", id));
        }
        return editor.setModuleListed(id, !current.get().shownInModuleList());
    }

    public EditReceipt setEnabled(String moduleId, boolean enabled) {
        if (moduleId == null || moduleId.isBlank()) {
            return EditReceipt.invalid(GuiProblem.of("gui.module.id_invalid"));
        }
        String normalized = moduleId.trim();
        final Optional<ModuleSnapshot> current;
        try {
            current = query.module(normalized);
        } catch (RuntimeException failure) {
            return EditReceipt.failed(GuiProblem.of("gui.module.lookup_failed"), null);
        }
        if (current == null || current.isEmpty()) {
            return EditReceipt.invalid(GuiProblem.of("gui.module.missing", normalized));
        }
        ModuleSnapshot module = current.get();
        if (!module.available()) {
            return EditReceipt.prohibited(module.unavailableReason() != null
                    ? module.unavailableReason() : GuiProblem.of("gui.module.unavailable", normalized));
        }
        if (module.enabled() == enabled) return EditReceipt.unchanged();
        final EditReceipt result;
        try {
            result = editor.setModuleEnabled(normalized, enabled);
        } catch (RuntimeException failure) {
            return EditReceipt.failed(GuiProblem.of("gui.module.edit_exception", normalized), null);
        }
        if (result == null) {
            return EditReceipt.failed(GuiProblem.of("gui.module.null_receipt", normalized), null);
        }
        if (result.outcome() != EditOutcome.APPLIED) return result;
        try {
            editor.persistModule(normalized);
        } catch (RuntimeException failure) {
            return EditReceipt.failedAfterChange(GuiProblem.of("gui.module.persist_failed", normalized), null);
        }
        return result;
    }
}
